package dev.radar.bot

import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import java.net.URI
import java.net.UnknownHostException
import java.net.http.HttpConnectTimeoutException
import java.net.http.HttpTimeoutException
import java.nio.channels.UnresolvedAddressException
import javax.net.ssl.SSLException
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Whitelisted protocol outcomes only; never retain descriptions or original exceptions. */
enum class BotApiReason { GENERAL, EDIT_NOT_MODIFIED, EDIT_NOT_FOUND, EDIT_NOT_EDITABLE, WEBHOOK_CONFLICT, POLL_CONFLICT }
class BotApiException(val code: Int = 0, val retryAfterSeconds: Long? = null,
    val category: BotFailureCategory = if (code == 0) BotFailureCategory.NETWORK else BotFailureCategory.API,
    val operation: BotOperation? = null, val reason: BotApiReason = BotApiReason.GENERAL,
) : RuntimeException("Bot API request failed ($code)")

internal fun botTransportFailure(error: Throwable, operation: BotOperation): BotApiException {
    val causes = generateSequence(error) { it.cause }.take(8).toList()
    val category = when {
        causes.any { it is UnknownHostException || it is UnresolvedAddressException } -> BotFailureCategory.DNS
        causes.any { it is SSLException } -> BotFailureCategory.TLS
        causes.any { it is HttpConnectTimeoutException } -> BotFailureCategory.CONNECT_TIMEOUT
        causes.any { it is HttpTimeoutException } -> BotFailureCategory.REQUEST_TIMEOUT
        else -> BotFailureCategory.NETWORK
    }
    return BotApiException(category = category, operation = operation)
}
internal fun BotApiException.failure(fallback: BotOperation, at: Long, retryAt: Long = 0): BotFailure {
    val op = operation ?: fallback
    val action = when (op) {
        BotOperation.GET_ME -> "Проверка бота"
        BotOperation.POLL -> "Получение команд"
        BotOperation.SEND -> "Доставка сообщения"
        BotOperation.CALLBACK -> "Подтверждение кнопки"
    }
    val detail = when {
        reason == BotApiReason.WEBHOOK_CONFLICT -> "для бота активен webhook. Отключите прежнюю интеграцию в её настройках"
        code == 401 -> "Telegram отклонил токен. Проверьте подключение в настройках бота"
        code == 409 -> "другое подключение получает команды этого бота. Остановите прежний экземпляр"
        code == 429 -> "Telegram ограничил запросы. Дождитесь окончания паузы"
        code == 403 -> "Telegram запретил запрос. Получателю нужно открыть бота и проверить блокировку"
        category == BotFailureCategory.DNS -> "не удалось определить адрес Telegram. Проверьте DNS и сеть"
        category == BotFailureCategory.TLS -> "не удалось установить защищённое соединение с Telegram. Проверьте сеть и системное время"
        category == BotFailureCategory.CONNECT_TIMEOUT -> "истекло время подключения к Telegram. Проверьте сеть или VPN"
        category == BotFailureCategory.REQUEST_TIMEOUT -> "Telegram не ответил вовремя. Повторим после паузы"
        category == BotFailureCategory.NETWORK -> "соединение с Telegram прервано. Проверьте сеть или VPN"
        category == BotFailureCategory.INVALID_RESPONSE -> "Telegram вернул неожиданный ответ. Повторите проверку позже"
        category == BotFailureCategory.LOCAL -> "локальная операция недоступна. Проверьте состояние профиля и бота"
        code == 400 -> "Telegram отклонил запрос. Проверьте настройки получателя"
        else -> "Telegram временно недоступен. Повторим после паузы"
    }
    return BotFailure(op, category, code, at, retryAt, "$action: $detail")
}
internal fun decodeBotResponse(status: Int, bytes: ByteArray): JsonElement {
    if (bytes.size > 2 * 1024 * 1024) throw BotApiException(category = BotFailureCategory.INVALID_RESPONSE)
    val envelope = try { Json.parseToJsonElement(String(bytes, Charsets.UTF_8)).jsonObject } catch (_: Exception) { throw BotApiException(status, category = if (status in 200..299) BotFailureCategory.INVALID_RESPONSE else BotFailureCategory.HTTP) }
    if (status !in 200..299 || (envelope["ok"] as? JsonPrimitive)?.booleanOrNull != true) {
        val code = (envelope["error_code"] as? JsonPrimitive)?.intOrNull ?: status
        val retry = ((envelope["parameters"] as? JsonObject)?.get("retry_after") as? JsonPrimitive)?.longOrNull?.takeIf { it > 0 }?.coerceAtMost(Int.MAX_VALUE.toLong())
        val description = (envelope["description"] as? JsonPrimitive)?.contentOrNull?.take(240)?.lowercase().orEmpty()
        val reason = when {
            code == 400 && description.startsWith("bad request: message is not modified") -> BotApiReason.EDIT_NOT_MODIFIED
            code == 400 && description == "bad request: message to edit not found" -> BotApiReason.EDIT_NOT_FOUND
            code == 400 && description == "bad request: message can't be edited" -> BotApiReason.EDIT_NOT_EDITABLE
            code == 409 && description.startsWith("conflict: can't use getupdates method while webhook is active") -> BotApiReason.WEBHOOK_CONFLICT
            code == 409 -> BotApiReason.POLL_CONFLICT
            else -> BotApiReason.GENERAL
        }
        throw BotApiException(code, retry, category = if (envelope["error_code"] == null) BotFailureCategory.HTTP else BotFailureCategory.API, reason = reason)
    }
    return envelope["result"] ?: throw BotApiException(category = BotFailureCategory.INVALID_RESPONSE)
}
internal fun decodeBotIdentity(result: JsonElement): BotIdentity {
    val user = result.jsonObject
    return BotIdentity(user.getValue("id").jsonPrimitive.long, user.getValue("username").jsonPrimitive.content,
        user["first_name"]?.jsonPrimitive?.contentOrNull.orEmpty())
}
interface BotGateway : AutoCloseable {
    suspend fun identity(): BotIdentity
    suspend fun updates(offset: Long): List<BotUpdate>
    suspend fun send(chatId: Long, payload: BotPayload): Long
    suspend fun answerCallback(id: String, text: String)
    suspend fun clearMarkup(chatId: Long, messageId: Long) {}
    override fun close() {}
}

class HttpsBotGateway(private val token: String) : BotGateway {
    private val client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NEVER).build()
    private suspend fun call(method: String, args: JsonObject, polling: Boolean = false): JsonElement {
        val operation = when (method) {
            "getMe" -> BotOperation.GET_ME
            "getUpdates" -> BotOperation.POLL
            "answerCallbackQuery" -> BotOperation.CALLBACK
            else -> BotOperation.SEND
        }
        try {
            val request = HttpRequest.newBuilder(URI("https://api.telegram.org/bot$token/$method"))
                .timeout(Duration.ofSeconds(if (polling) 45 else 15))
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(args.toString())).build()
            val response = suspendCancellableCoroutine<HttpResponse<ByteArray>> { continuation ->
                val future = client.sendAsync(request, HttpResponse.BodyHandlers.ofByteArray())
                continuation.invokeOnCancellation { future.cancel(true) }
                future.whenComplete { result, error ->
                    if (error != null) continuation.resumeWithException(botTransportFailure(error, operation))
                    else continuation.resume(result)
                }
            }
            return withContext(Dispatchers.IO) {
                decodeBotResponse(response.statusCode(), response.body())
            }
        } catch (ex: CancellationException) { throw ex }
        catch (ex: BotApiException) { throw BotApiException(ex.code, ex.retryAfterSeconds, ex.category, operation, ex.reason) }
        catch (ex: Exception) { throw botTransportFailure(ex, operation) }
    }
    private inline fun <T> decode(operation: BotOperation, block: () -> T): T = try { block() }
    catch (ex: CancellationException) { throw ex }
    catch (ex: BotApiException) { throw ex }
    catch (_: Exception) { throw BotApiException(category = BotFailureCategory.INVALID_RESPONSE, operation = operation) }
    override suspend fun identity(): BotIdentity = decode(BotOperation.GET_ME) {
        decodeBotIdentity(call("getMe", buildJsonObject {}))
    }
    override suspend fun updates(offset: Long): List<BotUpdate> = decode(BotOperation.POLL) {
        val result = call("getUpdates", buildJsonObject {
            put("offset", offset); put("timeout", 30); put("limit", 50)
            put("allowed_updates", buildJsonArray { add("message"); add("callback_query") })
        }, polling = true).jsonArray
        result.mapNotNull { element ->
            val update = element.jsonObject
            val id = update["update_id"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null
            fun chat(value: JsonObject?) = value?.let { BotChat(it.getValue("id").jsonPrimitive.long, it.getValue("type").jsonPrimitive.content) }
            val message = update["message"]?.jsonObject?.let { m ->
                val from = m["from"]?.jsonObject ?: return@let null
                BotMessage(from.getValue("id").jsonPrimitive.long, chat(m["chat"]?.jsonObject) ?: return@let null, m["text"]?.jsonPrimitive?.contentOrNull, from["is_bot"]?.jsonPrimitive?.booleanOrNull ?: false, from["first_name"]?.jsonPrimitive?.contentOrNull.orEmpty(), from["username"]?.jsonPrimitive?.contentOrNull)
            }
            val callback = update["callback_query"]?.jsonObject?.let { c ->
                val from = c.getValue("from").jsonObject
                BotCallback(c.getValue("id").jsonPrimitive.content, from.getValue("id").jsonPrimitive.long, chat(c["message"]?.jsonObject?.get("chat")?.jsonObject), c["data"]?.jsonPrimitive?.contentOrNull, from["is_bot"]?.jsonPrimitive?.booleanOrNull ?: false, c["message"]?.jsonObject?.get("message_id")?.jsonPrimitive?.longOrNull?.takeIf { it > 0 })
            }
            BotUpdate(id, message, callback)
        }
    }
    override suspend fun send(chatId: Long, payload: BotPayload): Long = decode(BotOperation.SEND) { call(if (payload.editMessageId == null) "sendMessage" else "editMessageText", buildJsonObject {
        payload.editMessageId?.let { put("message_id", it) }
        put("chat_id", chatId); put("text", payload.text.take(3500))
        put("link_preview_options", buildJsonObject { put("is_disabled", true) })
        if (payload.buttons.isNotEmpty() || payload.editMessageId != null) put("reply_markup", buildJsonObject { put("inline_keyboard", buildJsonArray {
            payload.buttons.forEach { row -> add(buildJsonArray { row.forEach { b -> add(buildJsonObject { put("text", b.text); if (b.url != null) put("url", verifiedTelegramLink(b.url) ?: throw BotApiException(400)) else put("callback_data", b.callback) }) } }) }
        }) })
    }).jsonObject.getValue("message_id").jsonPrimitive.long }
    override suspend fun answerCallback(id: String, text: String) { call("answerCallbackQuery", buildJsonObject { put("callback_query_id", id); put("text", text.take(150)) }) }
    override suspend fun clearMarkup(chatId: Long, messageId: Long) {
        call("editMessageReplyMarkup", buildJsonObject {
            put("chat_id", chatId); put("message_id", messageId)
            put("reply_markup", buildJsonObject { put("inline_keyboard", buildJsonArray {}) })
        })
    }
    override fun close() { client.shutdownNow() }
}
