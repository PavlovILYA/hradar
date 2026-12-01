package dev.radar.bot

import dev.radar.research.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicBoolean

/** Optional independent transport; one polling worker and one persistent-outbox worker. */
class BotService(
    private val config: BotConfig, private val repo: Repositories, subscriptions: SubscriptionService,
    statusText: () -> String,
    private val link: suspend (Long, Long) -> String? = { _, _ -> null },
    private val now: () -> Long = System::currentTimeMillis,
    gatewayFactory: (String) -> BotGateway = ::HttpsBotGateway,
    workspace: BotWorkspaceService? = null,
    menu: BotMenuService? = null,
) : AutoCloseable {
    private val gateway = config.token?.let(gatewayFactory)
    private val botId = config.botId
    private val job = SupervisorJob()
    private val scope = CoroutineScope(job + Dispatchers.IO + CoroutineExceptionHandler { _, _ ->
        fail(BotApiException(category=BotFailureCategory.LOCAL),BotOperation.POLL)
    })
    private val handler = BotUpdateHandler(config, repo, subscriptions, statusText, now, workspace, menu, workScope = scope)
    private val started = AtomicBoolean()
    private val closed = AtomicBoolean()
    private var transportClosed = false
    private val identityLock = Mutex()
    private val deliveryLock = Mutex()
    private val pollingLock = Mutex()
    private var identity: BotIdentity? = null
    @Volatile private var state = if (config.enabled) "starting" else config.state
    @Volatile private var notice: String? = config.notice
    @Volatile private var fatal = false
    @Volatile private var lastPollAt = 0L
    @Volatile private var lastIdentityAt = 0L
    @Volatile private var lastSendAt = 0L
    @Volatile private var lastFailure: BotFailure? = null
    private var pollFailures = 0
    init { repo.configureBot(botId.takeIf { config.enabled }, config.allowedUsers) }
    fun setAllowedUsers(ids: Set<Long>) { config.updateAllowedUsers(ids) }
    fun status(): BotStatus = BotStatus(state, notice, config.allowedUsers.size,
        botId?.let(repo::botRegisteredCount) ?: 0, botId?.let(repo::botDeliveryCounts) ?: BotDeliveryCounts(),
        botId?.let { maxOf(repo.botRetryAt(it, true), repo.botRetryAt(it, false), repo.botRateRetryAt(it)) } ?: 0, lastPollAt, lastFailure, lastIdentityAt, lastSendAt,
        botId?.let { maxOf(repo.botRetryAt(it, true), repo.botRateRetryAt(it)) } ?: 0,
        botId?.let { maxOf(repo.botRetryAt(it, false), repo.botRateRetryAt(it)) } ?: 0)
    fun start() {
        if (!config.enabled || gateway == null || closed.get() || !started.compareAndSet(false, true)) return
        scope.launch { while (isActive) { guarded(BotOperation.POLL) { pollOnce() }; delay(1000) } }
        scope.launch { while (isActive) { guarded(BotOperation.SEND) { deliverOnce() }; delay(1100) } }
    }
    private suspend fun guarded(operation: BotOperation, action: suspend () -> Unit) {
        try { action() }
        catch (ex: CancellationException) { throw ex }
        catch (_: Exception) {
            fail(BotApiException(category = BotFailureCategory.LOCAL), operation)
            delay(5000)
        }
    }
    private suspend fun verifiedIdentity(force: Boolean = false): BotIdentity = identityLock.withLock {
        check(!closed.get())
        if (!force) identity?.let { return@withLock it }
        gateway!!.identity().also {
            if (it.id != botId) throw BotApiException(401, operation = BotOperation.GET_ME)
            identity = it; lastIdentityAt = now()
        }
    }
    /** Uses this service's transport for getMe only; never polls, registers or sends. */
    suspend fun probe(): BotProbeResult {
        val at = now()
        if (gateway == null || closed.get()) return BotProbeResult(false, at,
            failure = BotApiException(category = BotFailureCategory.LOCAL).failure(BotOperation.GET_ME, at))
        return try {
            val checked = withTimeout(20_000) { verifiedIdentity(force = true) }
            val wasFatal = fatal
            fatal = false; pollFailures = 0
            botId?.let { repo.setBotRetryAt(it, true, 0) }
            if (lastFailure?.operation == BotOperation.GET_ME || wasFatal) {
                lastFailure = null; notice = null
                state = if (config.enabled) "starting" else config.state
            }
            BotProbeResult(true, now(), checked)
        } catch (_: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            probeFailure(BotApiException(category = BotFailureCategory.REQUEST_TIMEOUT, operation = BotOperation.GET_ME))
        } catch (ex: CancellationException) { throw ex }
        catch (ex: BotApiException) { probeFailure(ex) }
        catch (_: Exception) { probeFailure(BotApiException(category = BotFailureCategory.LOCAL, operation = BotOperation.GET_ME)) }
    }
    private fun probeFailure(error: BotApiException): BotProbeResult {
        fail(error, BotOperation.GET_ME)
        if (!config.enabled) state = config.state
        return BotProbeResult(false, now(), failure = lastFailure)
    }
    private fun retryDelay(error: BotApiException, attempts: Int): Long = error.retryAfterSeconds?.times(1000)
        ?: (2000L * (1L shl attempts.coerceIn(0, 7))).coerceAtMost(300_000)
    private fun fail(error: BotApiException, operation: BotOperation, retryAt: Long = 0) {
        state = "error"
        lastFailure = error.failure(operation, now(), retryAt)
        notice = lastFailure?.message
        if (error.code == 429) botId?.let { repo.setBotRateRetryAt(it, now() + retryDelay(error, 0)) }
        if (error.code == 401) fatal = true
    }
    private suspend fun acknowledge(update: BotUpdate, api: BotGateway) {
        val callback = update.callback ?: return
        if (callback.isBot || callback.userId !in config.allowedUsers || callback.chat?.type != "private" || callback.chat.id != callback.userId) return
        if (repo.botRateRetryAt(botId!!) > now()) return
        val menuNonce = callback.data?.takeIf { it.startsWith("m:") }?.split(':',limit=4)?.getOrNull(1)
        val stale = menuNonce != null && (!repo.botMenuCurrent(botId,callback.userId,menuNonce,now()) ||
            repo.botMenuMessageId(botId,callback.userId) != callback.messageId)
        try { api.answerCallback(callback.id, if(stale) "Меню устарело. Откройте /start." else "Обрабатываем…") }
        catch (ex: CancellationException) { throw ex }
        catch (ex: BotApiException) {
            // Expired acknowledgement must not undo the command or its queued reply.
            if (ex.code != 400) fail(ex, BotOperation.CALLBACK, if (ex.code == 429) now() + retryDelay(ex, 0) else 0)
        }
    }
    internal suspend fun pollOnce() = pollingLock.withLock {
        if (!config.enabled || closed.get()) return@withLock
        val api = gateway ?: return@withLock
        val id = botId ?: return@withLock
        if (fatal || maxOf(repo.botRetryAt(id, true), repo.botRateRetryAt(id)) > now()) return@withLock
        try {
            val bot = verifiedIdentity()
            val updates = api.updates(repo.botOffset(id))
            for (update in updates.sortedBy { it.id }) {
                currentCoroutineContext().ensureActive()
                acknowledge(update, api)
                if (fatal) break
                handler.handle(update, bot.username)
            }
            lastPollAt = now(); pollFailures = 0; repo.setBotRetryAt(id, true, 0)
            if (!fatal && maxOf(repo.botRetryAt(id, false), repo.botRateRetryAt(id)) <= now()) { state = "running"; notice = null }
        } catch (ex: CancellationException) { throw ex }
        catch (ex: BotApiException) {
            val retryAt = now() + retryDelay(ex, pollFailures++)
            fail(ex, BotOperation.POLL, retryAt); repo.setBotRetryAt(id, true, retryAt)
        }
    }
    private fun deliveryPermitted(item: BotOutboxItem): Boolean {
        val payload = item.payload
        if (!repo.botDeliveryPending(item.id)) return false
        if (repo.botOwner(botId!!,item.userId) && (item.eventKey.startsWith("match:") || item.eventKey.startsWith("local-match:")) &&
            !repo.botOwnerNotificationPermitted(item.userId,payload)) return false
        if (payload.menuNonce != null && !repo.botMenuCurrent(botId!!, item.userId, payload.menuNonce, now())) return false
        if (payload.sourceKey != null && !repo.botPayloadSourcePermitted(item.userId, payload.sourceKey)) return false
        if (payload.publishRequestId != null && !repo.publishPreviewValid(botId!!, item.userId, payload.publishRequestId, now())) return false
        return payload.mcpSourceId == null || (repo.botPublishPermitted(item.userId) && repo.mcpEnabled() && repo.mcpSources().any { it.id == payload.mcpSourceId })
    }
    internal suspend fun deliverOnce() = deliveryLock.withLock {
        if (!config.enabled || closed.get()) return@withLock
        val api = gateway ?: return@withLock
        val id = botId ?: return@withLock
        if (fatal || maxOf(repo.botRetryAt(id, false), repo.botRateRetryAt(id)) > now() || repo.botRetryAt(id, true) > now() && identity == null) return@withLock
        val item = repo.nextBotDelivery(id, now()) ?: return@withLock
        if (item.userId !in config.allowedUsers || item.chatId != item.userId) return@withLock
        if (!deliveryPermitted(item)) { repo.cancelBotDelivery(item.id); return@withLock }
        try {
            verifiedIdentity()
            var payload = item.payload
            if (payload.needsLink && payload.channelId != null && payload.messageId != null) {
                val original = try { withTimeout(5000) { verifiedTelegramLink(link(payload.channelId!!, payload.messageId!!)) } }
                catch (_: TimeoutCancellationException) { null }
                catch (ex: CancellationException) { throw ex }
                catch (_: Exception) { null }
                payload = payload.copy(buttons = payload.buttons + (original?.let { listOf(listOf(BotButton("Оригинал", url = it))) } ?: emptyList()), text = payload.text + (original?.let { "\n\n$it" } ?: ""), needsLink = false)
                repo.prepareBotDelivery(item.id, payload)
                if (original != null) repo.rememberPublicationLink(id, item.userId, payload.channelId!!, payload.messageId!!, original)
            }
            currentCoroutineContext().ensureActive()
            if (!deliveryPermitted(item)) { repo.cancelBotDelivery(item.id); return@withLock }
            val sentId = try { api.send(item.chatId, payload) }
            catch (ex: BotApiException) {
                val previous = payload.editMessageId ?: throw ex
                when (ex.reason) {
                    BotApiReason.EDIT_NOT_MODIFIED -> previous
                    BotApiReason.EDIT_NOT_FOUND, BotApiReason.EDIT_NOT_EDITABLE -> {
                        if (!deliveryPermitted(item)) { repo.cancelBotDelivery(item.id); return@withLock }
                        try { api.clearMarkup(item.chatId, previous) }
                        catch (cancelled: CancellationException) { throw cancelled }
                        catch (clearError: BotApiException) { if (clearError.code in setOf(401, 429)) throw clearError }
                        if (!deliveryPermitted(item)) { repo.cancelBotDelivery(item.id); return@withLock }
                        api.send(item.chatId, payload.copy(editMessageId = null))
                    }
                    else -> throw ex
                }
            }
            payload.menuNonce?.let { repo.confirmBotMenuDelivery(id, item.userId, it, sentId, now()) }
            // Crash after send success but before this commit can redeliver (Bot API has no idempotency key).
            repo.confirmBotDelivery(item.id, sentId)
            lastSendAt = now()
            repo.setBotRetryAt(id, false, now() + 1100)
        } catch (ex: CancellationException) { throw ex }
        catch (ex: BotApiException) {
            val at = now() + retryDelay(ex, item.attempts)
            fail(ex, BotOperation.SEND, at)
            repo.retryBotDelivery(item.id, at, "BOT_${ex.code}", ex.code in setOf(400, 403))
            if (ex.code in setOf(429, 401)) repo.setBotRetryAt(id, false, at)
        }
    }
    @Synchronized override fun close() {
        closed.set(true)
        job.cancel()
        try {
            if (!transportClosed) { gateway?.close(); transportClosed = true }
            check(runBlocking { withTimeoutOrNull(5_000) { job.join(); true } } == true) {
                "Не удалось завершить подключение бота. Перезапустите профиль."
            }
            state = "disabled"
            notice = null
        } catch (error: Exception) {
            fail(BotApiException(category=BotFailureCategory.LOCAL),BotOperation.POLL)
            throw IllegalStateException("Не удалось завершить подключение бота. Перезапустите профиль.")
        }
    }
}
