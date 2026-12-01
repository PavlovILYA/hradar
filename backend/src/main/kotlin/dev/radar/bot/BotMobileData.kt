package dev.radar.bot

import dev.radar.research.*
import dev.radar.sources.*

/** Actor-scoped mobile adapter. Owner-local data never becomes a guest or MCP grant. */
class BotMobileData(
    private val repo: Repositories,
    private val notifications: NotificationService,
    private val reader: SourceReadService,
    private val workflow: OwnerWorkflowService,
    private val recruiter: RecruiterService,
    private val subscriptions: SubscriptionService,
) {
    fun isOwner(botId: Long, user: Long): Boolean = repo.botOwner(botId, user)
    private fun actor(botId: Long, user: Long) { require(repo.botActorAllowed(botId, user)) { "Начните с /start" } }
    fun sources(botId: Long, user: Long): List<TelegramSource> {
        actor(botId, user)
        return repo.sources().filter { source ->
            !source.protectedContent && source.access != SourceAccess.UNAVAILABLE &&
                if (isOwner(botId, user)) repo.botContentPermitted(user, source.key)
                else source.legacyChannel && source.isPublic && repo.channels().any { it.id == source.chatId }
        }
    }
    private fun source(botId: Long, user: Long, key: String) = sources(botId, user).firstOrNull { it.key == key }
        ?: throw IllegalArgumentException("Источник недоступен. Проверьте доступ в hradar")
    private fun accepts(source: TelegramSource, message: ResearchMessage) = source.chatId == message.channelId &&
        (message.sourceKey == source.key || message.sourceKey == null && source.legacyChannel && source.scope.kind == ScopeKind.CHAT) &&
        when (source.scope.kind) {
            ScopeKind.CHAT -> true
            ScopeKind.FORUM_TOPIC -> source.scope.forumTopicId == message.forumTopicId
            ScopeKind.MESSAGE_THREAD -> source.scope.messageThreadId == message.messageThreadId
        }
    private fun safe(message: ResearchMessage, source: TelegramSource) = message.copy(sourceKey = source.key,
        text = message.text?.take(4000), link = verifiedTelegramLink(message.link), attachments = null)
    fun canView(botId: Long,user: Long,message: ResearchMessage): Boolean = message.availability=="available" &&
        sources(botId,user).any { accepts(it,message) }
    fun matches(botId: Long, user: Long, before: Long, unreadOnly: Boolean): NotificationPage {
        val allowed = sources(botId, user)
        if (isOwner(botId, user)) {
            val page = repo.botScopedInbox(allowed, before, unreadOnly)
            return page.copy(items = page.items.mapNotNull { item -> allowed.firstOrNull { accepts(it, item.message) }?.let { item.copy(message = safe(item.message, it)) } })
        }
        val page = repo.recentMatches(11, before, allowed.map { it.chatId }.toSet(), botId, user, unreadOnly)
        val items = page.take(10).filter { !unreadOnly || !it.read }.mapNotNull { item -> allowed.firstOrNull { accepts(it, item.message) }?.let { item.copy(message = safe(item.message, it)) } }
        return NotificationPage(items, repo.botPublicUnread(botId,user,allowed.map { it.chatId }.toSet()), page.take(10).lastOrNull()?.sequence?.takeIf { page.size > 10 })
    }
    fun match(botId: Long, user: Long, id: String): NotificationRecord? {
        val allowed = sources(botId, user)
        val item = if (isOwner(botId, user)) repo.inboxItem(id) else repo.match(id)
        item ?: return null
        if (!isOwner(botId, user) && repo.publicationStatus(botId, user, item.message.channelId, item.message.id) == "REJECTED") return null
        val source = allowed.firstOrNull { accepts(it, item.message) } ?: return null
        return item.copy(message = safe(item.message, source))
    }
    fun read(botId: Long, user: Long, id: String) {
        require(isOwner(botId, user)) { "Только владелец меняет общую прочитанность" }
        require(match(botId, user, id) != null) { "Совпадение недоступно" }
        notifications.read(id)
    }
    fun saved(botId: Long, user: Long, before: Long): SavedResultsPage {
        val allowed = sources(botId, user)
        val page = if (isOwner(botId, user)) repo.botScopedBookmarks(allowed, before) else recruiter.saved(botId, user, before)
        return page.copy(items = page.items.mapNotNull { item -> allowed.firstOrNull { accepts(it, item.message) }?.let { item.copy(message = safe(item.message, it)) } })
    }
    fun save(botId: Long, user: Long, message: ResearchMessage) {
        val allowed = sources(botId, user).firstOrNull { accepts(it, message) } ?: throw IllegalArgumentException("Источник недоступен")
        require(message.availability == "available" && message.id > 0)
        val publication = safe(message, allowed)
        if (isOwner(botId, user)) repo.saveOwnerBookmark(publication) else recruiter.decide(botId, user, publication, "SAVED")
    }
    private fun templateSources(template: SearchTemplate): Set<String> = when (template.sourceMode) {
        "chats" -> template.sourceKeys.toSet()
        "all" -> repo.sources().filter { it.legacyChannel }.map { it.key }.toSet()
        "selected" -> repo.sources().filter { it.legacyChannel && it.chatId in template.sources }.map { it.key }.toSet()
        else -> emptySet()
    }
    fun templates(botId: Long, user: Long): List<SearchTemplate> {
        val allowed = sources(botId, user).map { it.key }.toSet()
        return subscriptions.list().filter { template ->
            val keys = templateSources(template)
            keys.isNotEmpty() && allowed.containsAll(keys) && (isOwner(botId, user) || template.sourceMode != "chats")
        }
    }
    enum class TrackingState(val label: String, val marker: String) {
        STOPPED("остановлено", "○"), PARTIAL("включено частично", "◐"), ACTIVE("включено", "●")
    }
    fun trackingStates(templates: List<SearchTemplate>): Map<String, TrackingState> {
        val local = repo.localSubscriptions().groupBy { it.templateId }
        return templates.associate { template ->
            val state = if (!template.active || !template.subscribed) TrackingState.STOPPED
            else if (template.sourceMode != "chats") TrackingState.ACTIVE
            else {
                val keys = template.sourceKeys.toSet()
                val enabled = local[template.id].orEmpty().filter { it.enabled }.map { it.sourceKey }.toSet()
                when {
                    keys.isNotEmpty() && enabled.containsAll(keys) -> TrackingState.ACTIVE
                    keys.any { it in enabled } -> TrackingState.PARTIAL
                    else -> TrackingState.STOPPED
                }
            }
            template.id to state
        }
    }
    fun trackingState(template: SearchTemplate) = trackingStates(listOf(template)).getValue(template.id)
    suspend fun setTracking(botId: Long, user: Long, id: String, enabled: Boolean) {
        require(isOwner(botId, user)) { "Только владелец управляет мониторингом" }
        val template = templates(botId, user).firstOrNull { it.id == id } ?: throw IllegalArgumentException("Шаблон недоступен")
        if (template.sourceMode != "chats" && template.active == enabled && (!enabled || template.subscribed)) return
        if (template.sourceMode == "chats") workflow.save(template.copy(active = enabled, subscribed = true)) { require(isOwner(botId,user) && templates(botId,user).any { it == template }) { "Доступ к источникам изменился" } }
        else synchronized(repo) {
            require(isOwner(botId,user) && templates(botId,user).any { it == template }) { "Доступ к поиску изменился" }
            subscriptions.save(template.copy(active=enabled, subscribed=true),mustExist=true)
        }
        require(templates(botId, user).any { it.id == id }) { "Доступ к источникам изменился" }
    }
    suspend fun search(botId: Long, user: Long, key: String, query: String, mode: String, cursor: String): SearchPage {
        require(query.trim().length in 1..256 && mode in setOf("telegram", "archive"))
        val selected = source(botId, user, key)
        val result = if (!isOwner(botId, user)) recruiter.find(query, mode, listOf(selected.chatId), cursor, 10, withLinks = false)
        else if (mode == "telegram") reader.search(SearchRequest(mode = "sources", query = query, sourceKeys = listOf(key), cursor = cursor, limit = 10, withLinks = false))
        else {
            require(cursor.isEmpty() || cursor.toLongOrNull()?.let { it > 0 } == true) { "Некорректный курсор" }
            val page = repo.sourceArchive(key, 10, cursor.toLongOrNull(), query)
            SearchPage(page.messages, page.nextCursor?.toString().orEmpty(), notice = "Локальный архив SQLite, без импорта истории")
        }
        require(source(botId, user, key) == selected) { "Доступ к источнику изменился" }
        require(result.messages.size <= 10 && result.messages.all { accepts(selected, it) })
        return result.copy(messages = result.messages.map { safe(it, selected) })
    }
}
