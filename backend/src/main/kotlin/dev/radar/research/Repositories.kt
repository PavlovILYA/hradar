package dev.radar.research

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.sql.Connection
import java.sql.DriverManager
import java.util.UUID
import dev.radar.history.*
import dev.radar.bot.*
import dev.radar.telegram.TelegramMessage
import dev.radar.sources.*
import dev.radar.documents.*

/** All JDBC work is serialized, and invoked on Dispatchers.IO by services/routes. */
class Repositories(path: Path) : AutoCloseable {
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    private val db: Connection
    private var botPolicyId: Long? = null
    private var botAllowedUsers: Set<Long> = emptySet()
    private var botContentOwner: Long? = null
    private var botContentSources: Set<String> = emptySet()
    private var botContentDelivery = false
    init {
        Files.createDirectories(path.toAbsolutePath().parent)
        db = DriverManager.getConnection("jdbc:sqlite:${path.toAbsolutePath()}")
        try {
        Files.setPosixFilePermissions(path.toAbsolutePath(), PosixFilePermissions.fromString("rw-------"))
        db.createStatement().use { s ->
            s.execute("PRAGMA foreign_keys=ON")
            s.execute("PRAGMA busy_timeout=5000")
            s.execute("PRAGMA journal_mode=WAL")
            val version = s.executeQuery("PRAGMA user_version").use { it.next(); it.getInt(1) }
            check(version <= 14) { "Database schema is newer than this application" }
            if (version == 0) transaction {
                s.execute("CREATE TABLE monitored_channels(id INTEGER PRIMARY KEY, username TEXT NOT NULL UNIQUE COLLATE NOCASE, data TEXT NOT NULL)")
                s.execute("CREATE TABLE search_templates(id TEXT PRIMARY KEY, data TEXT NOT NULL)")
                s.execute("CREATE TABLE template_sources(template_id TEXT NOT NULL REFERENCES search_templates(id) ON DELETE CASCADE, channel_id INTEGER NOT NULL REFERENCES monitored_channels(id) ON DELETE CASCADE, PRIMARY KEY(template_id,channel_id))")
                s.execute("CREATE TABLE matched_messages(id TEXT PRIMARY KEY, template_id TEXT NOT NULL REFERENCES search_templates(id) ON DELETE CASCADE, channel_id INTEGER NOT NULL, message_id INTEGER NOT NULL, data TEXT NOT NULL, UNIQUE(template_id,channel_id,message_id))")
                s.execute("CREATE TABLE notifications(id TEXT PRIMARY KEY REFERENCES matched_messages(id) ON DELETE CASCADE, is_read INTEGER NOT NULL DEFAULT 0, created_at INTEGER NOT NULL)")
                s.execute("CREATE TABLE monitoring_state(channel_id INTEGER PRIMARY KEY REFERENCES monitored_channels(id) ON DELETE CASCADE, data TEXT NOT NULL)")
                s.execute("PRAGMA user_version=1")
            }
            if (version < 2) transaction {
                s.execute("CREATE TABLE history_sync(channel_id INTEGER PRIMARY KEY, username TEXT NOT NULL UNIQUE COLLATE NOCASE, status TEXT NOT NULL CHECK(status IN ('IDLE','RUNNING','COMPLETED','FAILED')), data TEXT NOT NULL)")
                s.execute("CREATE TABLE imported_messages(channel_id INTEGER NOT NULL, message_id INTEGER NOT NULL, date INTEGER NOT NULL, text TEXT, normalized_text TEXT NOT NULL, PRIMARY KEY(channel_id,message_id))")
                s.execute("PRAGMA user_version=2")
            }
            if (version < 3) transaction {
                s.execute("ALTER TABLE history_sync RENAME TO history_sync_v2")
                s.execute("CREATE TABLE history_sync(channel_id INTEGER PRIMARY KEY, username TEXT NOT NULL UNIQUE COLLATE NOCASE, status TEXT NOT NULL CHECK(status IN ('IDLE','RUNNING','COMPLETED','FAILED','PAUSED')), data TEXT NOT NULL)")
                s.execute("INSERT INTO history_sync SELECT * FROM history_sync_v2")
                s.execute("DROP TABLE history_sync_v2")
                s.execute("PRAGMA user_version=3")
            }
            if (version < 4) transaction {
                s.execute("CREATE TABLE mcp_settings(id INTEGER PRIMARY KEY CHECK(id=1), enabled INTEGER NOT NULL DEFAULT 0)")
                s.execute("INSERT INTO mcp_settings VALUES(1,0)")
                s.execute("CREATE TABLE mcp_sources(channel_id INTEGER PRIMARY KEY, username TEXT NOT NULL, title TEXT NOT NULL)")
                s.execute("CREATE TABLE mcp_audit(id INTEGER PRIMARY KEY AUTOINCREMENT, called_at INTEGER NOT NULL, tool TEXT NOT NULL, result_code TEXT NOT NULL, duration_ms INTEGER NOT NULL)")
                s.execute("PRAGMA user_version=4")
            }
            if (version < 5) transaction {
                s.execute("CREATE TABLE bot_recipients(bot_id INTEGER NOT NULL,user_id INTEGER NOT NULL,chat_id INTEGER NOT NULL,registered_since INTEGER NOT NULL,active INTEGER NOT NULL DEFAULT 1,PRIMARY KEY(bot_id,user_id),CHECK(user_id=chat_id AND user_id>0))")
                s.execute("CREATE TABLE bot_state(bot_id INTEGER PRIMARY KEY,next_offset INTEGER NOT NULL DEFAULT 0,poll_retry_at INTEGER NOT NULL DEFAULT 0,send_retry_at INTEGER NOT NULL DEFAULT 0,rate_retry_at INTEGER NOT NULL DEFAULT 0)")
                s.execute("CREATE TABLE bot_outbox(id INTEGER PRIMARY KEY AUTOINCREMENT,bot_id INTEGER NOT NULL,event_key TEXT NOT NULL,user_id INTEGER NOT NULL,chat_id INTEGER NOT NULL,payload TEXT NOT NULL,state TEXT NOT NULL DEFAULT 'PENDING' CHECK(state IN ('PENDING','SENT','FAILED','CANCELLED')),attempts INTEGER NOT NULL DEFAULT 0,next_attempt_at INTEGER NOT NULL DEFAULT 0,last_error TEXT,sent_message_id INTEGER,UNIQUE(bot_id,event_key,user_id))")
                s.execute("CREATE INDEX bot_outbox_due ON bot_outbox(bot_id,state,next_attempt_at,id)")
                s.execute("PRAGMA user_version=5")
            }
            if (version < 6) transaction {
                s.execute("CREATE TABLE bot_publish_permission(bot_id INTEGER NOT NULL,user_id INTEGER NOT NULL,PRIMARY KEY(bot_id,user_id))")
                s.execute("CREATE TABLE bot_publish_request(id TEXT PRIMARY KEY,bot_id INTEGER NOT NULL,user_id INTEGER NOT NULL,match_ids TEXT NOT NULL,expires_at INTEGER NOT NULL,state TEXT NOT NULL DEFAULT 'PENDING' CHECK(state IN ('PENDING','CONFIRMED','CANCELLED')))")
                s.execute("CREATE INDEX bot_publish_expiry ON bot_publish_request(bot_id,user_id,expires_at)")
                s.execute("PRAGMA user_version=6")
            }
            if (version < 7) transaction {
                s.execute("CREATE TABLE bot_workspace(bot_id INTEGER NOT NULL,user_id INTEGER NOT NULL,data TEXT NOT NULL,expires_at INTEGER NOT NULL,PRIMARY KEY(bot_id,user_id))")
                s.execute("CREATE TABLE publication_decisions(sequence INTEGER PRIMARY KEY AUTOINCREMENT,id TEXT NOT NULL UNIQUE,bot_id INTEGER NOT NULL,user_id INTEGER NOT NULL,channel_id INTEGER NOT NULL,message_id INTEGER NOT NULL,status TEXT NOT NULL CHECK(status IN ('SAVED','REJECTED','REMOVED','VIEWED')),data TEXT NOT NULL,updated_at INTEGER NOT NULL,UNIQUE(bot_id,user_id,channel_id,message_id))")
                s.execute("CREATE INDEX publication_review ON publication_decisions(bot_id,user_id,status,sequence)")
                s.execute("ALTER TABLE matched_messages ADD COLUMN message_date INTEGER NOT NULL DEFAULT 0")
                rows("SELECT id,data FROM matched_messages") { it.getString(1) to json.decodeFromString<NotificationRecord>(it.getString(2)).message.date }.forEach { (id, date) -> update("UPDATE matched_messages SET message_date=? WHERE id=?", date, id) }
                s.execute("CREATE INDEX matches_date ON matched_messages(message_date)")
                s.execute("PRAGMA user_version=7")
            }
            if (version < 8) transaction {
                s.execute("CREATE TABLE IF NOT EXISTS recruitment_projects(id TEXT PRIMARY KEY,status TEXT NOT NULL CHECK(status IN ('ACTIVE','ARCHIVED')),name TEXT NOT NULL,data TEXT NOT NULL,created_at INTEGER NOT NULL,updated_at INTEGER NOT NULL)")
                s.execute("CREATE TABLE IF NOT EXISTS recruitment_templates(project_id TEXT NOT NULL REFERENCES recruitment_projects(id) ON DELETE CASCADE,template_id TEXT NOT NULL REFERENCES search_templates(id) ON DELETE CASCADE,PRIMARY KEY(project_id,template_id))")
                s.execute("CREATE TABLE IF NOT EXISTS recruitment_cards(id TEXT PRIMARY KEY,project_id TEXT NOT NULL REFERENCES recruitment_projects(id) ON DELETE CASCADE,channel_id INTEGER NOT NULL,message_id INTEGER NOT NULL,stage TEXT NOT NULL CHECK(stage IN ('NEW','INTERESTING','CONTACTED','IN_PROGRESS','REJECTED')),interest INTEGER NOT NULL CHECK(interest BETWEEN 0 AND 5),normalized_text TEXT NOT NULL,normalized_notes TEXT NOT NULL,data TEXT NOT NULL,created_at INTEGER NOT NULL,updated_at INTEGER NOT NULL,UNIQUE(project_id,channel_id,message_id))")
                s.execute("CREATE INDEX IF NOT EXISTS recruitment_board ON recruitment_cards(project_id,stage,updated_at,id)")
                s.execute("CREATE INDEX IF NOT EXISTS recruitment_source ON recruitment_cards(project_id,channel_id)")
                s.execute("CREATE INDEX IF NOT EXISTS recruitment_project_status ON recruitment_projects(status,updated_at,id)")
                s.execute("CREATE TABLE IF NOT EXISTS recruitment_publications(channel_id INTEGER NOT NULL,message_id INTEGER NOT NULL,data TEXT NOT NULL,PRIMARY KEY(channel_id,message_id))")
                s.execute("PRAGMA user_version=8")
            }
            if (version < 9) transaction {
                s.execute("CREATE TABLE bot_access(bot_id INTEGER NOT NULL,user_id INTEGER NOT NULL,role TEXT NOT NULL CHECK(role IN ('owner','guest')),name TEXT NOT NULL,username TEXT,PRIMARY KEY(bot_id,user_id))")
                s.execute("CREATE TABLE bot_invitations(id TEXT PRIMARY KEY,bot_id INTEGER NOT NULL,token_hash TEXT NOT NULL UNIQUE,expires_at INTEGER NOT NULL,used_at INTEGER,recalled_at INTEGER)")
                s.execute("CREATE INDEX bot_invitations_open ON bot_invitations(bot_id,expires_at) WHERE used_at IS NULL AND recalled_at IS NULL")
                s.execute("PRAGMA user_version=9")
            }
            if (version < 10) transaction {
                s.execute("CREATE TABLE telegram_sources(source_key TEXT PRIMARY KEY,chat_id INTEGER NOT NULL,scope_kind TEXT NOT NULL CHECK(scope_kind IN ('CHAT','FORUM_TOPIC','MESSAGE_THREAD')),scope_id INTEGER NOT NULL,legacy_channel_id INTEGER UNIQUE REFERENCES monitored_channels(id) ON DELETE CASCADE,data TEXT NOT NULL,UNIQUE(chat_id,scope_kind,scope_id))")
                channels().forEach { channel -> saveSource(legacySource(channel)) }
                s.execute("PRAGMA user_version=10")
            }
            if (version < 11) transaction {
                s.execute("CREATE TABLE local_publications(chat_id INTEGER NOT NULL,message_id INTEGER NOT NULL,date INTEGER NOT NULL,normalized_text TEXT NOT NULL,data TEXT NOT NULL,PRIMARY KEY(chat_id,message_id))")
                s.execute("CREATE TABLE local_source_membership(source_key TEXT NOT NULL REFERENCES telegram_sources(source_key) ON DELETE CASCADE,chat_id INTEGER NOT NULL,message_id INTEGER NOT NULL,PRIMARY KEY(source_key,chat_id,message_id),FOREIGN KEY(chat_id,message_id) REFERENCES local_publications(chat_id,message_id) ON DELETE CASCADE)")
                s.execute("CREATE TABLE local_source_sync(source_key TEXT PRIMARY KEY REFERENCES telegram_sources(source_key) ON DELETE CASCADE,data TEXT NOT NULL)")
                s.execute("CREATE TABLE local_project_publications(project_id TEXT NOT NULL REFERENCES recruitment_projects(id) ON DELETE CASCADE,source_key TEXT NOT NULL REFERENCES telegram_sources(source_key) ON DELETE CASCADE,chat_id INTEGER NOT NULL,message_id INTEGER NOT NULL,PRIMARY KEY(project_id,source_key,chat_id,message_id),FOREIGN KEY(chat_id,message_id) REFERENCES local_publications(chat_id,message_id) ON DELETE CASCADE)")
                s.execute("PRAGMA user_version=11")
            }
            if (version < 12) transaction {
                s.execute("CREATE TABLE local_subscriptions(id TEXT PRIMARY KEY,source_key TEXT NOT NULL REFERENCES telegram_sources(source_key) ON DELETE CASCADE,template_id TEXT NOT NULL REFERENCES search_templates(id) ON DELETE CASCADE,data TEXT NOT NULL,UNIQUE(source_key,template_id))")
                s.execute("CREATE TABLE local_matches(sequence INTEGER PRIMARY KEY AUTOINCREMENT,id TEXT NOT NULL UNIQUE,template_id TEXT NOT NULL REFERENCES search_templates(id) ON DELETE CASCADE,chat_id INTEGER NOT NULL,message_id INTEGER NOT NULL,data TEXT NOT NULL,is_read INTEGER NOT NULL DEFAULT 0,UNIQUE(template_id,chat_id,message_id))")
                s.execute("CREATE INDEX local_matches_unread ON local_matches(is_read,sequence)")
                s.execute("CREATE TABLE local_monitoring_limits(id INTEGER PRIMARY KEY CHECK(id=1),retry_at INTEGER NOT NULL)")
                s.execute("INSERT INTO local_monitoring_limits VALUES(1,0)")
                s.execute("PRAGMA user_version=12")
            }

            if (version < 13) transaction {
                s.execute("CREATE TABLE owner_inbox(sequence INTEGER PRIMARY KEY AUTOINCREMENT,id TEXT NOT NULL UNIQUE,template_id TEXT NOT NULL REFERENCES search_templates(id) ON DELETE CASCADE,chat_id INTEGER NOT NULL,message_id INTEGER NOT NULL,data TEXT NOT NULL,is_read INTEGER NOT NULL,detected_at INTEGER NOT NULL,delivery TEXT NOT NULL DEFAULT 'NONE',UNIQUE(template_id,chat_id,message_id))")
                s.execute("CREATE INDEX owner_inbox_unread ON owner_inbox(is_read,sequence)")
                s.execute("CREATE TABLE desktop_preferences(id INTEGER PRIMARY KEY CHECK(id=1),data TEXT NOT NULL)")
                update("INSERT INTO desktop_preferences VALUES(1,?)", json.encodeToString(DesktopPreferences()))
                s.execute("CREATE TABLE owner_bookmarks(sequence INTEGER PRIMARY KEY AUTOINCREMENT,id TEXT NOT NULL UNIQUE,chat_id INTEGER NOT NULL,message_id INTEGER NOT NULL,data TEXT NOT NULL,updated_at INTEGER NOT NULL,UNIQUE(chat_id,message_id))")
                s.execute("CREATE TABLE search_cache(cache_key TEXT PRIMARY KEY,data TEXT NOT NULL,fetched_at INTEGER NOT NULL)")
                // Backfill raw records without reinterpreting or rewriting legacy archive bytes.
                s.execute("INSERT INTO owner_inbox(id,template_id,chat_id,message_id,data,is_read,detected_at) SELECT m.id,m.template_id,m.channel_id,m.message_id,m.data,n.is_read,n.created_at FROM matched_messages m JOIN notifications n ON n.id=m.id ORDER BY n.rowid")
                s.execute("INSERT INTO owner_inbox(id,template_id,chat_id,message_id,data,is_read,detected_at) SELECT id,template_id,chat_id,message_id,data,is_read,0 FROM local_matches WHERE 1 ORDER BY sequence ON CONFLICT(template_id,chat_id,message_id) DO UPDATE SET is_read=MAX(owner_inbox.is_read,excluded.is_read)")
                s.execute("PRAGMA user_version=13")
            }

            if (version < 14) transaction {
                s.execute("CREATE TABLE documents(id TEXT PRIMARY KEY,source_key TEXT NOT NULL,message_id INTEGER NOT NULL,file_id INTEGER NOT NULL,remote_id TEXT NOT NULL,hash TEXT,data TEXT NOT NULL,text TEXT NOT NULL DEFAULT '',UNIQUE(source_key,message_id,remote_id))")
                s.execute("CREATE INDEX documents_hash ON documents(hash)")
                s.execute("CREATE VIRTUAL TABLE document_fts USING fts5(id UNINDEXED,file_name,text,tokenize='unicode61')")
                s.execute("PRAGMA user_version=14")
            }

        } } catch (ex: Throwable) { db.close(); throw ex }
    }
    private fun <T> transaction(block: () -> T): T {
        db.autoCommit = false
        try { val result = block(); db.commit(); return result }
        catch (ex: Throwable) { db.rollback(); throw ex }
        finally { db.autoCommit = true }
    }
    private fun <T> atomic(block: () -> T): T = if (db.autoCommit) transaction(block) else block()
    private fun update(sql: String, vararg args: Any?): Int = db.prepareStatement(sql).use { s ->
        args.forEachIndexed { i, value -> s.setObject(i + 1, value) }; s.executeUpdate()
    }
    private fun <T> rows(sql: String, args: List<Any?> = emptyList(), read: (java.sql.ResultSet) -> T): List<T> = db.prepareStatement(sql).use { s ->
        args.forEachIndexed { i, value -> s.setObject(i + 1, value) }
        s.executeQuery().use { r -> buildList { while (r.next()) add(read(r)) } }
    }
    private fun legacySource(channel: MonitoredChannel) = TelegramSource(chatId = channel.id, type = SourceType.CHANNEL,
        title = channel.title, username = channel.username, isPublic = true, access = SourceAccess.UNKNOWN, legacyChannel = true)
    @Synchronized fun sources(): List<TelegramSource> {
        val subscriptions = templates().filter { it.active && it.subscribed && it.sourceMode !in setOf("global", "chats") }
        return rows("SELECT data FROM telegram_sources ORDER BY rowid") { json.decodeFromString<TelegramSource>(it.getString(1)) }.map { source ->
            source.copy(monitoringEnabled = source.legacyChannel && subscriptions.any { it.sourceMode == "all" || source.chatId in it.sources })
        }
    }
    @Synchronized fun saveSource(input: TelegramSource): TelegramSource = atomic {
        input.scope.validate()
        require(input.scope.kind != ScopeKind.MESSAGE_THREAD ||
            (input.threadAnchorChatId != null && input.threadAnchorChatId != 0L && input.threadAnchorMessageId != null && input.threadAnchorMessageId > 0)) { "Для ветки нужен подтверждённый Telegram якорь" }
        require(input.scope.kind != ScopeKind.FORUM_TOPIC || (input.type == SourceType.SUPERGROUP && input.isForum)) { "Тема должна принадлежать форумной супергруппе" }
        require(!input.isPublic || (input.type in setOf(SourceType.CHANNEL, SourceType.SUPERGROUP) && !input.username.isNullOrBlank())) { "Некорректная публичность источника" }
        require(input.chatId != 0L && input.title.length <= 256 && (input.username?.length ?: 0) <= 32) { "Некорректный источник" }
        val old = rows("SELECT data FROM telegram_sources WHERE chat_id=? AND scope_kind=? AND scope_id=?", listOf(input.chatId, input.scope.kind.name, input.scope.nativeId())) { json.decodeFromString<TelegramSource>(it.getString(1)) }.firstOrNull()
        require(old != null || rows("SELECT COUNT(*) FROM telegram_sources") { it.getInt(1) }.single() < 500) { "Каталог поддерживает до 500 выбранных областей" }
        require(old?.legacyChannel != true || (input.type == SourceType.CHANNEL && input.isPublic && !input.username.isNullOrBlank())) { "Источник больше не публичный. Отключите старый публичный источник перед добавлением в локальный каталог" }
        val source = input.copy(key = old?.key ?: UUID.randomUUID().toString(), legacyChannel = input.legacyChannel || old?.legacyChannel == true, monitoringEnabled = false)
        update("INSERT INTO telegram_sources VALUES(?,?,?,?,?,?) ON CONFLICT(chat_id,scope_kind,scope_id) DO UPDATE SET legacy_channel_id=excluded.legacy_channel_id,data=excluded.data", source.key, source.chatId, source.scope.kind.name, source.scope.nativeId(), if (source.legacyChannel) source.chatId else null, json.encodeToString(source))
        source
    }
    @Synchronized fun refreshSource(key: String, input: TelegramSource): TelegramSource = atomic {
        val existing = rows("SELECT data FROM telegram_sources WHERE source_key=?", listOf(key)) { json.decodeFromString<TelegramSource>(it.getString(1)) }.firstOrNull() ?: throw ResourceNotFound()
        require(existing.chatId == input.chatId && existing.scope == input.scope) { "Telegram вернул другую область" }
        saveSource(input)
    }
    @Synchronized fun deleteSource(key: String): Boolean = atomic {
        val source = rows("SELECT data FROM telegram_sources WHERE source_key=?", listOf(key)) { json.decodeFromString<TelegramSource>(it.getString(1)) }.firstOrNull() ?: return@atomic false
        if (source.legacyChannel) deleteChannel(source.chatId) else update("DELETE FROM telegram_sources WHERE source_key=?", key) > 0
    }
    @Synchronized fun channels(): List<MonitoredChannel> = rows("SELECT data FROM monitored_channels ORDER BY username") { json.decodeFromString<MonitoredChannel>(it.getString(1)) }
    @Synchronized fun saveChannel(channel: MonitoredChannel): MonitoredChannel {
        require(channels().size < 10 || channels().any { it.id == channel.id }) { "MVP поддерживает до 10 отслеживаемых источников" }
        atomic {
            update("INSERT INTO monitored_channels VALUES(?,?,?) ON CONFLICT(id) DO UPDATE SET username=excluded.username,data=excluded.data", channel.id, channel.username, json.encodeToString(channel))
            saveSource(legacySource(channel))
        }
        return channel
    }
    @Synchronized fun deleteChannel(id: Long): Boolean = atomic {
        // Keep template JSON and normalized sources consistent, pausing empty selected templates.
        templates().filter { id in it.sources }.forEach { t ->
            val remaining = t.sources - id
            saveTemplate(t.copy(sources = remaining, subscribed = t.subscribed && remaining.isNotEmpty(), active = t.active && (t.sourceMode != "selected" || remaining.isNotEmpty())))
        }
        update("DELETE FROM monitored_channels WHERE id=?", id) > 0
    }
    @Synchronized fun templates(): List<SearchTemplate> = rows("SELECT data FROM search_templates ORDER BY rowid") { json.decodeFromString<SearchTemplate>(it.getString(1)) }
    @Synchronized fun template(id: String): SearchTemplate? = templates().find { it.id == id }
    @Synchronized fun saveTemplate(template: SearchTemplate): SearchTemplate {
        val previous = this.template(template.id)
        val since = if (template.active && template.subscribed && (previous == null || !previous.active || !previous.subscribed)) (System.currentTimeMillis() / 1000).toInt() else previous?.subscriptionSince ?: 0
        val saved = template.copy(id = template.id.ifEmpty { UUID.randomUUID().toString() }, subscriptionSince = since)
        require(saved.sources.all { id -> channels().any { it.id == id } }) { "Источник не сохранён" }
        // Reentrant synchronized calls are intentional. Do not nest JDBC transactions.
        fun write() {
            update("INSERT INTO search_templates VALUES(?,?) ON CONFLICT(id) DO UPDATE SET data=excluded.data", saved.id, json.encodeToString(saved))
            update("DELETE FROM template_sources WHERE template_id=?", saved.id)
            saved.sources.forEach { update("INSERT INTO template_sources VALUES(?,?)", saved.id, it) }
        }
        if (db.autoCommit) transaction { write() } else write()
        return saved
    }
    @Synchronized fun deleteTemplate(id: String): Boolean = update("DELETE FROM search_templates WHERE id=?", id) > 0
    @Synchronized fun recordMatch(template: SearchTemplate, message: ResearchMessage, monitoring: MatchingService? = null): Boolean = transaction {
        val current = this.template(template.id) ?: return@transaction false
        if (current.sourceMode == "chats") return@transaction false
        val effectiveTemplate = if (monitoring == null) {
            if (current != template) return@transaction false
            template
        } else {
            // Recheck live rules and source permission in the same transaction as the
            // notification/outbox write. UI edits/removal may race the worker's snapshot.
            if (!current.active || !current.subscribed || current.sourceMode in setOf("global", "chats") ||
                message.date < current.subscriptionSince || channels().none { it.id == message.channelId } ||
                current.sourceMode == "selected" && message.channelId !in current.sources) return@transaction false
            current
        }
        val evidence = if (monitoring == null) message else {
            val explanation = monitoring.check(effectiveTemplate, message.text)
            if (!explanation.matches) return@transaction false
            message.copy(explanation = explanation)
        }
        val record = NotificationRecord(UUID.randomUUID().toString(), effectiveTemplate.id, effectiveTemplate.name, evidence)
        val inserted = update("INSERT INTO matched_messages(id,template_id,channel_id,message_id,data,message_date) VALUES(?,?,?,?,?,?) ON CONFLICT(template_id,channel_id,message_id) DO NOTHING", record.id, template.id, message.channelId, message.id, json.encodeToString(record), message.date)
        if (inserted > 0) {
            update("INSERT INTO notifications VALUES(?,0,?)", record.id, System.currentTimeMillis())
            projectInbox(record, monitoring != null)
            val botId = botPolicyId
            if (botId != null && effectiveTemplate.notificationsEnabled) {
                val payload = inboxPayload(record).let { it.copy(buttons = listOf(listOf(BotButton("Просмотреть", "match:${record.id}"))) + it.buttons) }
                rows("SELECT user_id,chat_id FROM bot_recipients WHERE bot_id=? AND active=1 AND registered_since<=?", listOf(botId, message.date)) { it.getLong(1) to it.getLong(2) }
                    .filter { it.first in botAllowedUsers && publicationStatus(botId, it.first, message.channelId, message.id) != "REJECTED" }.forEach { (userId, chatId) ->
                        if (botOwner(botId,userId)) {
                            val key = sources().firstOrNull { it.chatId==message.channelId && it.scope.kind==ScopeKind.CHAT && botContentPermitted(userId,it.key) }?.key
                            if(botContentDelivery && key!=null) enqueueBot(botId,"match:${record.id}",userId,chatId,
                                payload.copy(sourceKey=key,needsLink=false,buttons=listOf(listOf(BotButton("Открыть публикацию","i:open:${record.id}"),BotButton("Прочитано","i:read:${record.id}")),listOf(BotButton("Сохранить","i:save:${record.id}"),BotButton("Меню","i:home")))))
                        } else enqueueBot(botId, "match:${record.id}", userId, chatId, payload)
                    }
            }
        }
        inserted > 0
    }
    @Synchronized fun notifications(limit: Int = 50, before: Long = Long.MAX_VALUE): List<NotificationRecord> = rows("SELECT m.data,n.is_read,n.rowid FROM notifications n JOIN matched_messages m ON m.id=n.id WHERE n.rowid<? ORDER BY n.rowid DESC LIMIT ?", listOf(before, limit)) {
        json.decodeFromString<NotificationRecord>(it.getString(1)).copy(read = it.getInt(2) == 1, sequence = it.getLong(3))
    }
    @Synchronized fun recentMatches(limit: Int, before: Long = Long.MAX_VALUE, sources: Set<Long>? = null, botId: Long? = null, user: Long? = null, unreadOnly: Boolean = false): List<NotificationRecord> {
        require(limit in 1..50 && before > 0)
        if (sources != null && sources.isEmpty()) return emptyList()
        val scope = sources?.let { " AND m.channel_id IN (${it.joinToString(",") { "?" }})" }.orEmpty() + if (botId != null && user != null) " AND NOT EXISTS(SELECT 1 FROM publication_decisions d WHERE d.bot_id=? AND d.user_id=? AND d.channel_id=m.channel_id AND d.message_id=m.message_id AND d.status='REJECTED')" else ""
        return rows("SELECT m.data,n.is_read,n.rowid FROM notifications n JOIN matched_messages m ON m.id=n.id WHERE n.rowid<?$scope${if(unreadOnly) " AND n.is_read=0" else ""} ORDER BY n.rowid DESC LIMIT ?", listOf(before) + sources.orEmpty().toList() + (if (botId != null && user != null) listOf(botId, user) else emptyList()) + limit) {
            json.decodeFromString<NotificationRecord>(it.getString(1)).copy(read = it.getInt(2) == 1, sequence = it.getLong(3))
        }
    }
    @Synchronized fun botPublicUnread(botId: Long,user: Long,sources: Set<Long>): Int {
        if(sources.isEmpty()) return 0
        return rows("SELECT COUNT(*) FROM notifications n JOIN matched_messages m ON m.id=n.id WHERE n.is_read=0 AND m.channel_id IN (${sources.joinToString(",") { "?" }}) AND NOT EXISTS(SELECT 1 FROM publication_decisions d WHERE d.bot_id=? AND d.user_id=? AND d.channel_id=m.channel_id AND d.message_id=m.message_id AND d.status='REJECTED')",sources.toList()+listOf(botId,user)) { it.getInt(1) }.single()
    }
    @Synchronized fun newerMatch(sequence: Long, botId: Long? = null, user: Long? = null): NotificationRecord? {
        val scope = if (botId != null && user != null) " AND NOT EXISTS(SELECT 1 FROM publication_decisions d WHERE d.bot_id=? AND d.user_id=? AND d.channel_id=m.channel_id AND d.message_id=m.message_id AND d.status='REJECTED')" else ""
        val args = listOf<Any?>(sequence) + if (botId != null && user != null) listOf(botId, user) else emptyList()
        return rows("SELECT m.data,n.is_read,n.rowid FROM notifications n JOIN matched_messages m ON m.id=n.id WHERE n.rowid>?$scope ORDER BY n.rowid ASC LIMIT 1", args) {
            json.decodeFromString<NotificationRecord>(it.getString(1)).copy(read = it.getInt(2) == 1, sequence = it.getLong(3))
        }.firstOrNull()
    }
    @Synchronized fun match(id: String): NotificationRecord? = rows("SELECT m.data,n.is_read,n.rowid FROM notifications n JOIN matched_messages m ON m.id=n.id WHERE m.id=?", listOf(id)) {
        json.decodeFromString<NotificationRecord>(it.getString(1)).copy(read = it.getInt(2) == 1, sequence = it.getLong(3))
    }.firstOrNull()
    @Synchronized fun allowBotPublish(botId: Long, user: Long, enabled: Boolean): Unit = atomic {
        require(botId == botPolicyId && user in botAllowedUsers && botRegistered(botId, user))
        if (enabled) update("INSERT OR IGNORE INTO bot_publish_permission VALUES(?,?)", botId, user)
        else {
            update("DELETE FROM bot_publish_permission WHERE bot_id=? AND user_id=?", botId, user)
            update("UPDATE bot_publish_request SET state='CANCELLED' WHERE bot_id=? AND user_id=? AND state='PENDING'", botId, user)
            update("UPDATE bot_outbox SET state='CANCELLED',payload='' WHERE bot_id=? AND user_id=? AND event_key LIKE 'publish:%' AND state='PENDING'", botId, user)
        }
    }
    @Synchronized fun botPublishPermitted(user: Long): Boolean = botPolicyId?.let { publishAllowed(it, user) } == true
    private fun publishAllowed(botId: Long, user: Long) = botId == botPolicyId && user in botAllowedUsers && botRegistered(botId, user) &&
        rows("SELECT 1 FROM bot_publish_permission WHERE bot_id=? AND user_id=?", listOf(botId, user)) { true }.isNotEmpty()
    @Synchronized fun requestBotPublish(user: Long, ids: List<String>, now: Long): String = transaction {
        val botId = botPolicyId ?: throw IllegalArgumentException()
        require(publishAllowed(botId, user))
        require(ids.size in 1..10 && ids.distinct().size == ids.size)
        val allowed = mcpSources().map { it.id }.toSet()
        require(mcpEnabled() && ids.all { match(it)?.message?.channelId in allowed })
        // Bound requests and preview spam; excerpts are shown only to the consenting recipient.
        require(rows("SELECT COUNT(*) FROM bot_publish_request WHERE bot_id=? AND user_id=? AND expires_at>?", listOf(botId, user, now)) { it.getInt(1) }.single() < 3)
        update("DELETE FROM bot_publish_request WHERE expires_at<=?", now)
        val id = UUID.randomUUID().toString()
        update("INSERT INTO bot_publish_request(id,bot_id,user_id,match_ids,expires_at) VALUES(?,?,?,?,?)", id, botId, user, json.encodeToString(ids), now + 600_000)
        enqueueBot(botId, "publish:preview:$id", user, user, BotPayload("Агент запросил публикацию ${ids.size} совпадений в этот личный чат. Подтверждение действует 10 минут.\n\n" + ids.mapIndexed { index, matchId ->
            val record = match(matchId)!!
            "${index + 1}. ${record.message.title.take(80)} · ${record.templateName.take(60)}\n${record.message.text.orEmpty().replace(Regex("\\s+"), " ").take(120)}"
        }.joinToString("\n\n"), ids.mapIndexed { i, matchId -> listOf(BotButton("Просмотреть ${i + 1}", "review:$matchId")) } + listOf(listOf(BotButton("Подтвердить", "publish:$id"), BotButton("Отмена", "reject:$id"))), publishRequestId = id))
        id
    }
    @Synchronized fun confirmBotPublish(botId: Long, user: Long, id: String, accept: Boolean, now: Long): Boolean = atomic {
        val ids = rows("SELECT match_ids FROM bot_publish_request WHERE id=? AND bot_id=? AND user_id=? AND state='PENDING' AND expires_at>?", listOf(id, botId, user, now)) { json.decodeFromString<List<String>>(it.getString(1)) }.firstOrNull() ?: return@atomic false
        val records = ids.mapNotNull(::match)
        val sources = mcpSources().map { it.id }.toSet()
        val valid = accept && publishAllowed(botId, user) && mcpEnabled() && records.size == ids.size && records.all { it.message.channelId in sources }
        update("UPDATE bot_publish_request SET state=? WHERE id=?", if (valid) "CONFIRMED" else "CANCELLED", id)
        if (valid) records.forEach { record -> enqueueBot(botId, "publish:result:$id:${record.id}", user, user, dev.radar.bot.inboxPayload(record).copy(mcpSourceId = record.message.channelId)) }
        valid
    }
    @Synchronized fun workspace(botId: Long, user: Long, now: Long): BotWorkspace? = rows("SELECT data FROM bot_workspace WHERE bot_id=? AND user_id=? AND expires_at>?", listOf(botId, user, now)) { json.decodeFromString<BotWorkspace>(it.getString(1)) }.firstOrNull()
    @Synchronized fun saveWorkspace(botId: Long, user: Long, state: BotWorkspace?, now: Long) {
        require(botId == botPolicyId && user in botAllowedUsers && botRegistered(botId, user))
        update("DELETE FROM bot_workspace WHERE expires_at<=?", now)
        if (state == null) update("DELETE FROM bot_workspace WHERE bot_id=? AND user_id=?", botId, user)
        else {
            require(state.messages.size <= 50)
            update("INSERT INTO bot_workspace VALUES(?,?,?,?) ON CONFLICT(bot_id,user_id) DO UPDATE SET data=excluded.data,expires_at=excluded.expires_at", botId, user, json.encodeToString(state), now + 3_600_000)
        }
    }
    @Synchronized fun botMenuCurrent(botId: Long, user: Long, nonce: String, now: Long): Boolean =
        botId == botPolicyId && user in botAllowedUsers && botRegistered(botId, user) &&
            workspace(botId, user, now)?.let { state -> state.kind == "menu" && state.nonce == nonce && (state.menuOwner==null || state.menuOwner==botOwner(botId,user)) &&
                state.menuScopeKeys.all { key -> if (botOwner(botId,user)) botContentPermitted(user,key)
                    else sources().any { it.key==key && it.legacyChannel && it.isPublic && !it.protectedContent && it.access!=SourceAccess.UNAVAILABLE } } } == true
    @Synchronized fun botMenuMessageId(botId: Long, user: Long): Long? =
        rows("SELECT data FROM bot_workspace WHERE bot_id=? AND user_id=?",listOf(botId,user)) { json.decodeFromString<BotWorkspace>(it.getString(1)).menuMessageId }.firstOrNull()
    @Synchronized fun confirmBotMenuDelivery(botId: Long, user: Long, nonce: String, messageId: Long, now: Long) {
        if (!botMenuCurrent(botId, user, nonce, now)) return
        val state = workspace(botId, user, now) ?: return
        saveWorkspace(botId, user, state.copy(menuMessageId = messageId), now)
    }
    @Synchronized internal fun completeBotMenu(botId: Long, user: Long, nonce: String, now: Long,
        render: () -> BotPayload?) = atomic {
        if (!botMenuCurrent(botId, user, nonce, now)) return@atomic
        val payload = render() ?: return@atomic
        enqueueBot(botId, "menu:${payload.menuNonce}", user, user, payload)
    }
    @Synchronized fun publicationStatus(botId: Long, user: Long, channel: Long, message: Long): String? = rows("SELECT status FROM publication_decisions WHERE bot_id=? AND user_id=? AND channel_id=? AND message_id=?", listOf(botId, user, channel, message)) { it.getString(1) }.firstOrNull()
    @Synchronized fun decidePublication(botId: Long, user: Long, message: ResearchMessage, status: String) {
        require(botId == botPolicyId && user in botAllowedUsers && botRegistered(botId, user))
        require(status in setOf("SAVED", "REJECTED", "REMOVED", "VIEWED") && message.channelId < 0 && message.id > 0)
        require(channels().any { it.id == message.channelId } || (status in setOf("REMOVED", "REJECTED") && publicationStatus(botId, user, message.channelId, message.id) != null)) { "Источник больше не сохранён" }
        update("INSERT INTO publication_decisions(id,bot_id,user_id,channel_id,message_id,status,data,updated_at) VALUES(?,?,?,?,?,?,?,?) ON CONFLICT(bot_id,user_id,channel_id,message_id) DO UPDATE SET status=excluded.status,data=excluded.data,updated_at=excluded.updated_at", UUID.randomUUID().toString(), botId, user, message.channelId, message.id, status, json.encodeToString(message.copy(text = message.text?.take(4000), link = verifiedTelegramLink(message.link))), System.currentTimeMillis())
    }
    @Synchronized fun rememberPublicationLink(botId: Long, user: Long, channel: Long, message: Long, link: String) = atomic {
        val original = verifiedTelegramLink(link) ?: return@atomic
        val record = rows("SELECT id,data FROM publication_decisions WHERE bot_id=? AND user_id=? AND channel_id=? AND message_id=?", listOf(botId, user, channel, message)) { it.getString(1) to json.decodeFromString<ResearchMessage>(it.getString(2)) }.firstOrNull()
        record?.let { update("UPDATE publication_decisions SET data=? WHERE id=?", json.encodeToString(it.second.copy(link = original)), it.first) }
        val state = rows("SELECT data FROM bot_workspace WHERE bot_id=? AND user_id=?", listOf(botId, user)) { json.decodeFromString<BotWorkspace>(it.getString(1)) }.firstOrNull()
        if (state != null && state.messages.any { it.channelId == channel && it.id == message }) {
            update("UPDATE bot_workspace SET data=? WHERE bot_id=? AND user_id=?", json.encodeToString(state.copy(messages = state.messages.map { if (it.channelId == channel && it.id == message) it.copy(link = original) else it })), botId, user)
        }
    }
    @Synchronized fun savedResult(id: String): SavedResult? = rows("SELECT id,status,data,sequence,updated_at FROM publication_decisions WHERE id=?", listOf(id)) { SavedResult(it.getString(1), it.getString(2), json.decodeFromString(it.getString(3)), it.getLong(4), it.getLong(5)) }.firstOrNull()
    @Synchronized fun savedResults(limit: Int = 25, before: Long = Long.MAX_VALUE, botId: Long? = null, user: Long? = null, sources: Set<Long>? = null, status: String? = null): SavedResultsPage {
        require(limit in 1..50 && before > 0 && (status == null || status in setOf("SAVED", "REJECTED", "REMOVED", "VIEWED")))
        if (sources != null && sources.isEmpty()) return SavedResultsPage(emptyList())
        val conditions = mutableListOf("sequence<?"); val args = mutableListOf<Any?>(before)
        botId?.let { conditions.add("bot_id=?"); args.add(it) }; user?.let { conditions.add("user_id=?"); args.add(it) }
        sources?.let { conditions.add("channel_id IN (${it.joinToString(",") { "?" }})"); args.addAll(it) }
        status?.let { conditions.add("status=?"); args.add(it) }
        args.add(limit + 1)
        val page = rows("SELECT id,status,data,sequence,updated_at FROM publication_decisions WHERE ${conditions.joinToString(" AND ")} ORDER BY sequence DESC LIMIT ?", args) { SavedResult(it.getString(1), it.getString(2), json.decodeFromString(it.getString(3)), it.getLong(4), it.getLong(5)) }
        return SavedResultsPage(page.take(limit), page.take(limit).lastOrNull()?.sequence?.takeIf { page.size > limit })
    }
    @Synchronized fun matchDigest(since: Int, until: Int, limit: Int = 10, before: Long = Long.MAX_VALUE, botId: Long? = null, user: Long? = null): MatchDigest {
        require(limit in 1..50 && since >= 0 && until > since && before > 0)
        val filter = "m.message_date>=? AND m.message_date<?" + if (botId != null && user != null) " AND NOT EXISTS(SELECT 1 FROM publication_decisions d WHERE d.bot_id=? AND d.user_id=? AND d.channel_id=m.channel_id AND d.message_id=m.message_id AND d.status='REJECTED')" else ""
        val args = listOf<Any?>(since, until) + if (botId != null && user != null) listOf(botId, user) else emptyList()
        val counts = rows("SELECT COUNT(*),COALESCE(SUM(CASE WHEN n.is_read=0 THEN 1 ELSE 0 END),0) FROM notifications n JOIN matched_messages m ON m.id=n.id WHERE $filter", args) { it.getInt(1) to it.getInt(2) }.single()
        val page = rows("SELECT m.data,n.is_read,n.rowid FROM notifications n JOIN matched_messages m ON m.id=n.id WHERE $filter AND n.rowid<? ORDER BY n.rowid DESC LIMIT ?", args + listOf(before, limit + 1)) { json.decodeFromString<NotificationRecord>(it.getString(1)).copy(read = it.getInt(2) == 1, sequence = it.getLong(3)) }
        return MatchDigest(counts.first, counts.second, page.take(limit), page.take(limit).lastOrNull()?.sequence?.takeIf { page.size > limit })
    }
    @Synchronized fun unreadByChannel(): Map<Long, Int> = rows("SELECT m.channel_id,COUNT(*) FROM notifications n JOIN matched_messages m ON m.id=n.id WHERE n.is_read=0 GROUP BY m.channel_id") { it.getLong(1) to it.getInt(2) }.toMap()
    @Synchronized fun unreadCount(): Int = rows("SELECT COUNT(*) FROM notifications WHERE is_read=0") { it.getInt(1) }.single()
    @Synchronized fun markRead(id: String): Boolean = atomic {
        val record = rows("SELECT template_id,channel_id,message_id FROM matched_messages WHERE id=?", listOf(id)) { Triple(it.getString(1),it.getLong(2),it.getLong(3)) }.firstOrNull() ?: return@atomic false
        readInboxIdentity(record.first, record.second, record.third)
        true
    }
    @Synchronized fun markAllRead() = atomic {
        update("UPDATE owner_inbox SET is_read=1 WHERE (template_id,chat_id,message_id) IN (SELECT template_id,channel_id,message_id FROM matched_messages)")
        update("UPDATE local_matches SET is_read=1 WHERE (template_id,chat_id,message_id) IN (SELECT template_id,channel_id,message_id FROM matched_messages)")
        update("UPDATE notifications SET is_read=1"); Unit
    }
    @Synchronized fun state(channelId: Long): MonitoringState? = rows("SELECT data FROM monitoring_state WHERE channel_id=?", listOf(channelId)) { json.decodeFromString<MonitoringState>(it.getString(1)) }.firstOrNull()
    @Synchronized fun saveState(state: MonitoringState) {
        // A source can disappear while an IO operation is suspended. Late checkpoints
        // must neither recreate it nor kill the polling worker with a foreign-key error.
        update("INSERT INTO monitoring_state SELECT ?,? WHERE EXISTS(SELECT 1 FROM monitored_channels WHERE id=?) ON CONFLICT(channel_id) DO UPDATE SET data=excluded.data",
            state.channelId, json.encodeToString(state), state.channelId)
    }

    @Synchronized fun historySyncs(): List<HistorySyncRecord> = rows("SELECT data FROM history_sync ORDER BY username") { json.decodeFromString<HistorySyncRecord>(it.getString(1)) }
    @Synchronized fun historySync(channelId: Long): HistorySyncRecord? = rows("SELECT data FROM history_sync WHERE channel_id=?", listOf(channelId)) { json.decodeFromString<HistorySyncRecord>(it.getString(1)) }.firstOrNull()
    @Synchronized fun historySyncByUsername(username: String): HistorySyncRecord? = rows("SELECT data FROM history_sync WHERE username=?", listOf(username)) { json.decodeFromString<HistorySyncRecord>(it.getString(1)) }.firstOrNull()
    private fun writeHistoryState(state: HistorySyncRecord) {
        update("INSERT INTO history_sync VALUES(?,?,?,?) ON CONFLICT(channel_id) DO UPDATE SET username=excluded.username,status=excluded.status,data=excluded.data", state.channelId, state.username, state.status.name, json.encodeToString(state))
    }
    @Synchronized fun beginHistorySync(channel: MonitoredChannel, maxMessages: Int? = 1000): HistorySyncRecord {
        require(maxMessages == null || maxMessages in setOf(1000, 5000, 10000)) { "Лимит: 1000, 5000, 10000 или null для всей истории" }
        val old = historySync(channel.id)
        if (old?.status in setOf(SyncStatus.RUNNING, SyncStatus.COMPLETED)) return old!!
        val state = (old ?: HistorySyncRecord(channel.id, channel.username, channel.title)).copy(status = SyncStatus.RUNNING, retryCount = 0, error = null, maxMessages = maxMessages, pauseReason = null, updatedAt = System.currentTimeMillis())
        writeHistoryState(state)
        return state
    }
    @Synchronized fun saveHistoryPage(state: HistorySyncRecord, messages: List<TelegramMessage>): HistorySyncRecord = transaction {
        val normalize = MatchingService()
        db.prepareStatement("INSERT INTO imported_messages VALUES(?,?,?,?,?) ON CONFLICT(channel_id,message_id) DO UPDATE SET date=excluded.date,text=excluded.text,normalized_text=excluded.normalized_text").use { s ->
            messages.forEach { message ->
                require(message.channelId == state.channelId) { "History channel mismatch" }
                s.setLong(1, message.channelId); s.setLong(2, message.id); s.setInt(3, message.date); s.setString(4, message.text); s.setString(5, normalize.normalize(message.text.orEmpty())); s.addBatch()
            }
            s.executeBatch()
        }
        val count = rows("SELECT COUNT(*) FROM imported_messages WHERE channel_id=?", listOf(state.channelId)) { it.getInt(1) }.single()
        state.copy(messageCount = count, updatedAt = System.currentTimeMillis()).also(::writeHistoryState)
    }
    /** One aggregate query for the selected sources; never loads the archive. */
    @Synchronized fun recruitmentArchiveSize(sources: List<Long>): Long {
        if (sources.isEmpty()) return 0
        return rows("SELECT COUNT(*) FROM imported_messages WHERE channel_id IN (${sources.joinToString(",") { "?" }})", sources) { it.getLong(1) }.single()
    }
    /** A bounded batch lookup, independent of the number of cards on the board. */
    @Synchronized fun recruitmentAddedKeys(projectId: String, messages: List<ResearchMessage>): List<String> {
        require(messages.size <= 10)
        if (messages.isEmpty()) return emptyList()
        val clauses = messages.joinToString(" OR ") { "(channel_id=? AND message_id=?)" }
        val args = listOf<Any>(projectId) + messages.flatMap { listOf(it.channelId, it.id) }
        return rows("SELECT channel_id,message_id FROM recruitment_cards WHERE project_id=? AND ($clauses)", args) { "${it.getLong(1)}:${it.getLong(2)}" }
    }
    @Synchronized fun historyMessages(channelId: Long, limit: Int, before: Long?, query: String): HistoryPage {
        require(limit in 1..100)
        val normalized = MatchingService().normalize(query)
        val total = rows("SELECT COUNT(*) FROM imported_messages WHERE channel_id=? AND instr(normalized_text,?)>0", listOf(channelId, normalized)) { it.getInt(1) }.single()
        val page = rows("SELECT message_id,date,text FROM imported_messages WHERE channel_id=? AND message_id<? AND instr(normalized_text,?)>0 ORDER BY message_id DESC LIMIT ?", listOf(channelId, before ?: Long.MAX_VALUE, normalized, limit + 1)) { TelegramMessage(it.getLong(1), it.getInt(2), it.getString(3), channelId) }
        val messages = page.take(limit)
        return HistoryPage(messages, messages.lastOrNull()?.id?.takeIf { page.size > limit }, total, query)
    }
    // Owner-local archive only. Public Bot/MCP/Recruiter adapters never query these tables.
    private fun selectedSource(key: String): TelegramSource = sources().firstOrNull { it.key == key } ?: throw ResourceNotFound()
    private fun sourceContains(source: TelegramSource, message: ResearchMessage): Boolean = message.channelId == source.chatId &&
        when (source.scope.kind) {
            ScopeKind.CHAT -> true
            ScopeKind.FORUM_TOPIC -> source.scope.forumTopicId == message.forumTopicId
            ScopeKind.MESSAGE_THREAD -> source.scope.messageThreadId == message.messageThreadId
        }
    private fun sourceMessage(source: TelegramSource, message: ResearchMessage) = message.copy(
        sourceKey = source.key, title = source.title, username = source.username, scopeTitle = source.scopeTitle)
    private fun writeLocalPublication(message: ResearchMessage) {
        require(message.id > 0 && message.channelId != 0L)
        update("INSERT INTO local_publications VALUES(?,?,?,?,?) ON CONFLICT(chat_id,message_id) DO UPDATE SET date=excluded.date,normalized_text=excluded.normalized_text,data=excluded.data",
            message.channelId, message.id, message.date, MatchingService().normalize(message.text.orEmpty()), json.encodeToString(message))
        // A native move between forum topics changes scope membership while retaining
        // publication identity. Never expose its new body through an old selected topic.
        val incompatible = "SELECT source_key FROM telegram_sources WHERE chat_id=? AND ((scope_kind='FORUM_TOPIC' AND (? IS NULL OR scope_id!=?)) OR (scope_kind='MESSAGE_THREAD' AND (? IS NULL OR scope_id!=?)))"
        val affectedKeys = rows("SELECT source_key FROM local_source_membership WHERE chat_id=? AND message_id=? AND source_key IN ($incompatible)",
            listOf(message.channelId, message.id, message.channelId, message.forumTopicId, message.forumTopicId, message.messageThreadId, message.messageThreadId)) { it.getString(1) }
        update("DELETE FROM local_source_membership WHERE chat_id=? AND message_id=? AND source_key IN ($incompatible)",
            message.channelId, message.id, message.channelId, message.forumTopicId, message.forumTopicId, message.messageThreadId, message.messageThreadId)
        update("DELETE FROM local_project_publications WHERE chat_id=? AND message_id=? AND source_key IN ($incompatible)",
            message.channelId, message.id, message.channelId, message.forumTopicId, message.forumTopicId, message.messageThreadId, message.messageThreadId)
        affectedKeys.forEach { key -> sourceSync(key)?.let { state ->
            val count = rows("SELECT COUNT(*) FROM local_source_membership WHERE source_key=?", listOf(key)) { it.getInt(1) }.single()
            writeSourceState(state.copy(messageCount = count, updatedAt = System.currentTimeMillis()))
        } }
    }
    @Synchronized fun sourceSync(key: String): SourceSyncRecord? = rows("SELECT data FROM local_source_sync WHERE source_key=?", listOf(key)) { json.decodeFromString<SourceSyncRecord>(it.getString(1)) }.firstOrNull()
    @Synchronized fun sourceSyncs(): List<SourceSyncRecord> = rows("SELECT data FROM local_source_sync ORDER BY source_key") { json.decodeFromString<SourceSyncRecord>(it.getString(1)) }
    private fun writeSourceState(state: SourceSyncRecord) {
        update("INSERT INTO local_source_sync VALUES(?,?) ON CONFLICT(source_key) DO UPDATE SET data=excluded.data", state.sourceKey, json.encodeToString(state))
    }
    @Synchronized fun beginSourceSync(key: String, maxMessages: Int? = 1000): SourceSyncRecord = atomic {
        require(maxMessages == null || maxMessages in setOf(1000, 5000, 10000)) { "Лимит: 1000, 5000, 10000 или вся история" }
        val source = selectedSource(key)
        val old = sourceSync(key)
        if (old?.status == SyncStatus.RUNNING || old?.status == SyncStatus.COMPLETED) return@atomic old
        val state = (old ?: SourceSyncRecord(key, source.chatId, source.title)).copy(
            status = SyncStatus.RUNNING, retryCount = 0, error = null, maxMessages = maxMessages, pauseReason = null,
            // An explicit resume never evades Telegram's durable flood-wait deadline.
            updatedAt = System.currentTimeMillis())
        writeSourceState(state)
        state
    }
    @Synchronized fun saveSourcePage(state: SourceSyncRecord, messages: List<ResearchMessage>): SourceSyncRecord = atomic {
        val source = sources().firstOrNull { it.key == state.sourceKey }
            ?: return@atomic state.copy(status = SyncStatus.FAILED, error = "Источник удалён")
        require(state.channelId == source.chatId && messages.size <= 100)
        messages.forEach { message ->
            require(sourceContains(source, message)) { "Сообщение не принадлежит выбранной области" }
            writeLocalPublication(message)
            update("INSERT OR IGNORE INTO local_source_membership VALUES(?,?,?)", source.key, message.channelId, message.id)
        }
        val count = rows("SELECT COUNT(*) FROM local_source_membership WHERE source_key=?", listOf(source.key)) { it.getInt(1) }.single()
        state.copy(messageCount = count, updatedAt = System.currentTimeMillis()).also(::writeSourceState)
    }
    @Synchronized fun sourceArchive(key: String, limit: Int = 50, before: Long? = null, query: String = ""): SourceArchivePage {
        require(limit in 1..100 && (before == null || before > 0) && query.length <= 256)
        val source = selectedSource(key)
        val normalized = MatchingService().normalize(query)
        val localFrom = "local_publications p JOIN local_source_membership m ON p.chat_id=m.chat_id AND p.message_id=m.message_id"
        val localWhere = "m.source_key=? AND instr(p.normalized_text,?)>0"
        val args = listOf(key, normalized)
        val countLocal = rows("SELECT COUNT(*) FROM $localFrom WHERE $localWhere", args) { it.getInt(1) }.single()
        val local = rows("SELECT p.data FROM $localFrom WHERE $localWhere AND p.message_id<? ORDER BY p.message_id DESC LIMIT ?", args + listOf(before ?: Long.MAX_VALUE, limit + 1)) { json.decodeFromString<ResearchMessage>(it.getString(1)) }
        // Existing public archives are read in place. Local copies take precedence by publication identity.
        val legacyWhere = "i.channel_id=? AND instr(i.normalized_text,?)>0 AND NOT EXISTS(SELECT 1 FROM local_source_membership m WHERE m.source_key=? AND m.chat_id=i.channel_id AND m.message_id=i.message_id)"
        val legacyArgs = listOf(source.chatId, normalized, key)
        val legacy = if (source.legacyChannel && source.scope.kind == ScopeKind.CHAT) rows("SELECT i.message_id,i.date,i.text FROM imported_messages i WHERE $legacyWhere AND i.message_id<? ORDER BY i.message_id DESC LIMIT ?", legacyArgs + listOf(before ?: Long.MAX_VALUE, limit + 1)) {
            ResearchMessage(it.getLong(1), source.chatId, it.getInt(2), it.getString(3), source.title, source.username)
        } else emptyList()
        val countLegacy = if (source.legacyChannel && source.scope.kind == ScopeKind.CHAT) rows("SELECT COUNT(*) FROM imported_messages i WHERE $legacyWhere", legacyArgs) { it.getInt(1) }.single() else 0
        val combined = (local + legacy).sortedByDescending { it.id }
        val messages = combined.take(limit).map { sourceMessage(source, it) }
        return SourceArchivePage(messages, messages.lastOrNull()?.id?.takeIf { combined.size > limit }, countLocal + countLegacy, query)
    }
    private fun projectSourceKeys(project: RecruitmentProject): Set<String> = project.criteria.sourceKeys.toSet() +
        sources().filter { it.legacyChannel && it.chatId in project.criteria.sources }.map { it.key }
    @Synchronized fun rememberLocalProjectResults(project: RecruitmentProject, messages: List<ResearchMessage>) = atomic {
        require(project(project.id) == project) { "Проект изменился" }
        messages.forEach { message ->
            val key = message.sourceKey ?: throw IllegalArgumentException("Не указан источник")
            require(key in projectSourceKeys(project)) { "Источник не выбран в проекте" }
            val source = selectedSource(key)
            require(sourceContains(source, message)) { "Сообщение не принадлежит выбранной области" }
            writeLocalPublication(message)
            update("INSERT OR IGNORE INTO local_project_publications VALUES(?,?,?,?)", project.id, key, message.channelId, message.id)
        }
    }
    @Synchronized fun localProjectPublication(project: RecruitmentProject, chat: Long, message: Long, sourceKey: String? = null): ResearchMessage? {
        val evidence = rows("SELECT e.source_key,p.data FROM local_project_publications e JOIN local_publications p ON p.chat_id=e.chat_id AND p.message_id=e.message_id WHERE e.project_id=? AND e.chat_id=? AND e.message_id=?", listOf(project.id, chat, message)) {
            it.getString(1) to json.decodeFromString<ResearchMessage>(it.getString(2))
        }
        val existing = evidence.firstNotNullOfOrNull { (key, publication) ->
            sources().firstOrNull { it.key == key && (sourceKey == null || sourceKey == key) && key in projectSourceKeys(project) && sourceContains(it, publication) }?.let { sourceMessage(it, publication) }
        }
        if (existing != null) return existing
        val allowed = sources().filter { it.key in projectSourceKeys(project) && (sourceKey == null || it.key == sourceKey) && it.chatId == chat }
        if (allowed.isEmpty()) return null
        fun eligible(publication: ResearchMessage): ResearchMessage? = allowed.firstOrNull {
            publication.id == message && publication.sourceKey == it.key && sourceContains(it, publication)
        }?.let { sourceMessage(it, publication) }
        // Only owner evidence can cross screens. Another project's local search results stay isolated.
        rows("SELECT data FROM owner_inbox WHERE template_id IN (SELECT id FROM search_templates) AND chat_id=? AND message_id=?", listOf(chat, message)) {
            json.decodeFromString<NotificationRecord>(it.getString(1)).message
        }.firstNotNullOfOrNull(::eligible)?.let { return it }
        rows("SELECT data FROM owner_bookmarks WHERE chat_id=? AND message_id=?", listOf(chat, message)) {
            json.decodeFromString<ResearchMessage>(it.getString(1))
        }.firstNotNullOfOrNull(::eligible)?.let { return it }
        // Cache is already capped at 50 pages of 100 excerpts and retains its 24-hour read TTL.
        return rows("SELECT data FROM search_cache WHERE fetched_at>=? ORDER BY fetched_at DESC LIMIT 50", listOf(System.currentTimeMillis() - 86_400_000)) {
            json.decodeFromString<SearchPage>(it.getString(1))
        }.firstNotNullOfOrNull { page -> page.messages.firstNotNullOfOrNull(::eligible) }
    }
    @Synchronized fun saveOwnerTemplate(input: SearchTemplate, previous: SearchTemplate?, subscriptions: List<LocalSubscription>, observations: List<SubscriptionObservation>): SearchTemplate = atomic {
        require(template(input.id) == previous && localSubscriptions().filter { it.templateId == input.id } == subscriptions) { "Шаблон изменился; обновите страницу" }
        require(observations.all { sameLocalSource(it.source) }) { "Чат изменился; повторите действие" }
        val saved = saveValidatedTemplate(input, MatchingService(), previous != null)
        val enabled = saved.active && saved.subscribed
        for (old in subscriptions.filter { saved.sourceMode == "chats" && it.sourceKey !in saved.sourceKeys }) {
            val source = sources().firstOrNull { it.key == old.sourceKey } ?: continue
            configureLocalSubscription(source, saved, old, false)
        }
        for (item in observations) {
            if (saved.sourceMode != "chats") continue
            if (item.previous == null && !enabled) continue
            if (item.previous?.enabled == enabled) continue
            configureLocalSubscription(item.source, saved, item.previous, enabled, item.head, item.since)
        }
        saved
    }
    @Synchronized fun localMonitoringRetryAt(): Long = rows("SELECT retry_at FROM local_monitoring_limits WHERE id=1") { it.getLong(1) }.single()
    @Synchronized fun deferLocalMonitoring(at: Long) { require(at >= 0); update("UPDATE local_monitoring_limits SET retry_at=MAX(retry_at,?) WHERE id=1", at) }
    @Synchronized fun localSubscriptions(sourceKey: String? = null): List<LocalSubscription> =
        rows("SELECT data FROM local_subscriptions" + if (sourceKey == null) " ORDER BY rowid" else " WHERE source_key=? ORDER BY rowid",
            if (sourceKey == null) emptyList() else listOf(sourceKey)) { json.decodeFromString<LocalSubscription>(it.getString(1)) }
    @Synchronized fun localSubscription(id: String): LocalSubscription? = rows("SELECT data FROM local_subscriptions WHERE id=?", listOf(id)) { json.decodeFromString<LocalSubscription>(it.getString(1)) }.firstOrNull()
    private fun sameLocalSource(expected: TelegramSource): Boolean = sources().firstOrNull { it.key == expected.key }
        ?.copy(monitoringEnabled = false) == expected.copy(monitoringEnabled = false)
    @Synchronized fun configureLocalSubscription(source: TelegramSource, template: SearchTemplate, expected: LocalSubscription?,
        enabled: Boolean, head: Long? = null, sinceDate: Int = 0): LocalSubscription = atomic {
        require(sameLocalSource(source) && this.template(template.id) == template) { "Источник или правило изменились; повторите действие" }
        val current = localSubscriptions(source.key).firstOrNull { it.templateId == template.id }
        require(current == expected) { "Настройка мониторинга изменена; обновите страницу" }
        require(!enabled || template.active) { "Правило приостановлено" }
        val initial = expected == null || expected.sinceDate == 0
        require(!enabled || !initial || head != null && head >= 0 && sinceDate > 0)
        val state = (expected ?: LocalSubscription(UUID.randomUUID().toString(), source.key, template.id, false)).copy(
            enabled = enabled, checkpoint = if (enabled && initial) head!! else expected?.checkpoint ?: 0,
            sinceDate = if (enabled && initial) sinceDate else expected?.sinceDate ?: 0,
            status = if (!enabled) "paused" else if (expected?.rateLimited == true) "rate_limited" else "active",
            error = null, generation = (expected?.generation ?: 0) + 1)
        update("INSERT INTO local_subscriptions VALUES(?,?,?,?) ON CONFLICT(id) DO UPDATE SET data=excluded.data", state.id, source.key, template.id, json.encodeToString(state))
        state
    }
    /** Match, checkpoint and explicitly permitted Bot outbox event commit together. */
    @Synchronized fun commitLocalMonitoring(expected: LocalSubscription, source: TelegramSource, template: SearchTemplate,
        next: LocalSubscription, messages: List<ResearchMessage>, matching: MatchingService): Boolean = atomic {
        if (!expected.enabled || localSubscription(expected.id) != expected || !sameLocalSource(source) || this.template(template.id) != template || !template.active) return@atomic false
        require(next.id == expected.id && next.sourceKey == expected.sourceKey && next.templateId == expected.templateId && next.generation == expected.generation && next.enabled == expected.enabled)
        require(source.key == expected.sourceKey && template.id == expected.templateId && messages.size <= 100)
        for (message in messages) {
            require(message.sourceKey == source.key && message.id > 0 && sourceContains(source, message)) { "Сообщение не принадлежит выбранному источнику" }
            if (message.id <= expected.checkpoint || message.date < expected.sinceDate || message.availability != "available") continue
            val explanation = matching.check(template, message.text)
            if (!explanation.matches) continue
            val publication = sourceMessage(source, message.copy(explanation = explanation))
            writeLocalPublication(publication)
            val id = UUID.nameUUIDFromBytes("local:${template.id}:${message.channelId}:${message.id}".toByteArray()).toString()
            val record = LocalMatch(id, template.id, template.name, publication)
            val fresh = projectInbox(NotificationRecord(id, template.id, template.name, publication), true)
            val botId = botPolicyId
            val recipient = botContentOwner
            if (fresh && botId != null && recipient != null && botContentDelivery && template.notificationsEnabled &&
                botContentPermitted(recipient, source.key) &&
                rows("SELECT registered_since FROM bot_recipients WHERE bot_id=? AND user_id=? AND active=1", listOf(botId, recipient)) { it.getLong(1) }.firstOrNull()?.let { message.date >= it } == true) {
                val payload = inboxPayload(NotificationRecord(id, template.id, template.name, publication)).copy(
                    sourceKey = source.key, needsLink = false,
                    buttons = listOf(listOf(BotButton("Открыть", "i:open:$id"), BotButton("Прочитано", "i:read:$id")),
                        listOf(BotButton("Сохранить", "i:save:$id"), BotButton("Меню", "i:home"))))
                enqueueBot(botId, "local-match:$id", recipient, recipient, payload)
            }
            update("INSERT INTO local_matches(id,template_id,chat_id,message_id,data) VALUES(?,?,?,?,?) ON CONFLICT(template_id,chat_id,message_id) DO UPDATE SET data=excluded.data",
                id, template.id, message.channelId, message.id, json.encodeToString(record))
        }
        update("UPDATE local_subscriptions SET data=? WHERE id=?", json.encodeToString(next), next.id)
        true
    }
    /** Owner-local projection only. Public adapter queries deliberately keep their old tables. */
    private fun projectInbox(record: NotificationRecord, live: Boolean, at: Long = System.currentTimeMillis()): Boolean {
        val prefs = desktopPreferences()
        val deliver = live && prefs.enabled && template(record.templateId)?.notificationsEnabled != false
        val inserted = update("INSERT INTO owner_inbox(id,template_id,chat_id,message_id,data,is_read,detected_at,delivery) VALUES(?,?,?,?,?,?,?,?) ON CONFLICT(template_id,chat_id,message_id) DO NOTHING",
            record.id, record.templateId, record.message.channelId, record.message.id, json.encodeToString(record), record.read, at, if (deliver) "PENDING" else "NONE")
        if (record.read) readInboxIdentity(record.templateId, record.message.channelId, record.message.id)
        return inserted > 0
    }
    @Synchronized fun inboxPage(limit: Int, before: Long): NotificationPage {
        require(limit in 1..100 && before > 0)
        val items = rows("SELECT data,is_read,sequence,detected_at FROM owner_inbox WHERE sequence<? ORDER BY sequence DESC LIMIT ?", listOf(before, limit + 1)) {
            json.decodeFromString<NotificationRecord>(it.getString(1)).copy(read = it.getInt(2) != 0, sequence = it.getLong(3), detectedAt = it.getLong(4))
        }
        return NotificationPage(items.take(limit), inboxUnread(), items.take(limit).lastOrNull()?.sequence?.takeIf { items.size > limit })
    }
    @Synchronized fun inboxItem(id: String): NotificationRecord? = rows("SELECT data,is_read,sequence,detected_at FROM owner_inbox WHERE id=?", listOf(id)) {
        json.decodeFromString<NotificationRecord>(it.getString(1)).copy(read = it.getInt(2) != 0, sequence = it.getLong(3), detectedAt = it.getLong(4))
    }.firstOrNull()
    @Synchronized fun inboxUnread(): Int = rows("SELECT COUNT(*) FROM owner_inbox WHERE is_read=0") { it.getInt(1) }.single()
    @Synchronized fun inboxByChat(): Map<Long, Int> = rows("SELECT chat_id,COUNT(*) FROM owner_inbox WHERE is_read=0 GROUP BY chat_id") { it.getLong(1) to it.getInt(2) }.toMap()
    @Synchronized fun inboxRevision(): Long = rows("SELECT COALESCE(MAX(sequence),0) FROM owner_inbox") { it.getLong(1) }.single()
    private fun readInboxIdentity(rule: String, chat: Long, message: Long) {
        update("UPDATE owner_inbox SET is_read=1 WHERE template_id=? AND chat_id=? AND message_id=?", rule, chat, message)
        update("UPDATE local_matches SET is_read=1 WHERE template_id=? AND chat_id=? AND message_id=?", rule, chat, message)
        update("UPDATE notifications SET is_read=1 WHERE id IN (SELECT id FROM matched_messages WHERE template_id=? AND channel_id=? AND message_id=?)", rule, chat, message)
    }
    @Synchronized fun readInbox(id: String? = null): Boolean = atomic {
        if (id == null) {
            update("UPDATE owner_inbox SET is_read=1"); update("UPDATE local_matches SET is_read=1"); update("UPDATE notifications SET is_read=1"); return@atomic true
        }
        val targets = inboxItem(id)?.let { listOf(Triple(it.templateId, it.message.channelId, it.message.id)) } ?: return@atomic false
        for ((rule, chat, message) in targets) readInboxIdentity(rule, chat, message)
        true
    }
    @Synchronized fun desktopPreferences(): DesktopPreferences = rows("SELECT data FROM desktop_preferences WHERE id=1") { json.decodeFromString<DesktopPreferences>(it.getString(1)) }.single()
    @Synchronized fun saveDesktopPreferences(value: DesktopPreferences): DesktopPreferences = atomic {
        update("UPDATE desktop_preferences SET data=? WHERE id=1", json.encodeToString(value))
        if (!value.enabled) update("UPDATE owner_inbox SET delivery='CANCELLED' WHERE delivery='PENDING'")
        value
    }
    /** Claim before side effect: at-most-once attempt across tabs/restarts; a crash may lose a popup. */
    @Synchronized fun claimDesktopDeliveries(): List<DesktopDelivery> = atomic {
        val prefs = desktopPreferences()
        if (!prefs.enabled) return@atomic emptyList()
        rows("SELECT id,data,detected_at FROM owner_inbox WHERE delivery='PENDING' ORDER BY sequence LIMIT 5") {
            Triple(it.getString(1), json.decodeFromString<NotificationRecord>(it.getString(2)), it.getLong(3))
        }.mapNotNull { (id, item, at) ->
            update("UPDATE owner_inbox SET delivery='CLAIMED' WHERE id=?", id)
            if (template(item.templateId)?.notificationsEnabled == false || System.currentTimeMillis() - at > 300_000) null
            else DesktopDelivery(id, if (prefs.hidePreview) "Новое совпадение" else item.templateName,
                if (prefs.hidePreview) "Откройте hradar для просмотра" else item.message.text.orEmpty().replace(Regex("\\s+"), " ").take(160))
        }
    }
    @Synchronized fun cacheSearch(key: String, page: SearchPage, at: Long = System.currentTimeMillis()) {
        require(key.length in 1..128 && page.messages.size <= 100)
        update("DELETE FROM search_cache WHERE fetched_at<?", at - 86_400_000)
        update("INSERT INTO search_cache VALUES(?,?,?) ON CONFLICT(cache_key) DO UPDATE SET data=excluded.data,fetched_at=excluded.fetched_at", key,
            json.encodeToString(page.copy(messages = page.messages.map { it.copy(text = it.text?.take(4000)) })), at)
        update("DELETE FROM search_cache WHERE cache_key NOT IN (SELECT cache_key FROM search_cache ORDER BY fetched_at DESC,rowid DESC LIMIT 50)")
    }
    @Synchronized fun cachedSearch(key: String, now: Long = System.currentTimeMillis()): CachedSearchPage? = rows("SELECT data,fetched_at FROM search_cache WHERE cache_key=? AND fetched_at>=?", listOf(key, now - 86_400_000)) {
        CachedSearchPage(json.decodeFromString<SearchPage>(it.getString(1)), it.getLong(2))
    }.firstOrNull()
    @Synchronized fun saveOwnerBookmark(message: ResearchMessage) {
        require(message.id > 0 && message.channelId != 0L && message.sourceKey != null && message.availability == "available")
        val publication = message.copy(text = message.text?.take(4000))
        update("INSERT INTO owner_bookmarks(id,chat_id,message_id,data,updated_at) VALUES(?,?,?,?,?) ON CONFLICT(chat_id,message_id) DO UPDATE SET data=excluded.data,updated_at=excluded.updated_at",
            UUID.randomUUID().toString(), message.channelId, message.id, json.encodeToString(publication), System.currentTimeMillis())
    }
    @Synchronized fun ownerBookmarks(limit: Int, before: Long): SavedResultsPage {
        require(limit in 1..100 && before > 0)
        val items = rows("SELECT id,data,sequence,updated_at FROM owner_bookmarks WHERE sequence<? ORDER BY sequence DESC LIMIT ?", listOf(before, limit + 1)) {
            SavedResult(it.getString(1), "SAVED", json.decodeFromString<ResearchMessage>(it.getString(2)), it.getLong(3), it.getLong(4))
        }
        return SavedResultsPage(items.take(limit), items.take(limit).lastOrNull()?.sequence?.takeIf { items.size > limit })
    }
    @Synchronized fun removeOwnerBookmark(id: String): Boolean = update("DELETE FROM owner_bookmarks WHERE id=?", id) > 0
    @Synchronized fun clearSearchCache() { update("DELETE FROM search_cache") }

    @Synchronized fun localMatches(limit: Int = 50, before: Long = Long.MAX_VALUE): LocalMatchPage {
        require(limit in 1..100 && before > 0)
        val records = rows("SELECT data,is_read,sequence FROM local_matches WHERE sequence<? ORDER BY sequence DESC LIMIT ?", listOf(before, limit + 1)) {
            json.decodeFromString<LocalMatch>(it.getString(1)).copy(read = it.getInt(2) != 0, sequence = it.getLong(3))
        }
        val page = records.take(limit)
        val unread = rows("SELECT COUNT(*) FROM local_matches WHERE is_read=0") { it.getInt(1) }.single()
        return LocalMatchPage(page, unread, page.lastOrNull()?.sequence?.takeIf { records.size > limit })
    }
    @Synchronized fun markLocalRead(id: String): Boolean = atomic {
        val record = rows("SELECT template_id,chat_id,message_id FROM local_matches WHERE id=?", listOf(id)) { Triple(it.getString(1),it.getLong(2),it.getLong(3)) }.firstOrNull() ?: return@atomic false
        readInboxIdentity(record.first, record.second, record.third)
        true
    }
    @Synchronized fun markAllLocalRead() = atomic {
        update("UPDATE owner_inbox SET is_read=1 WHERE (template_id,chat_id,message_id) IN (SELECT template_id,chat_id,message_id FROM local_matches)")
        update("UPDATE notifications SET is_read=1 WHERE id IN (SELECT m.id FROM matched_messages m JOIN local_matches l ON m.template_id=l.template_id AND m.channel_id=l.chat_id AND m.message_id=l.message_id)")
        update("UPDATE local_matches SET is_read=1"); Unit
    }
    @Synchronized fun mcpEnabled(): Boolean = rows("SELECT enabled FROM mcp_settings WHERE id=1") { it.getInt(1) != 0 }.single()
    private fun cancelAgentPublications() {
        update("UPDATE bot_publish_request SET state='CANCELLED' WHERE state='PENDING'")
        update("UPDATE bot_outbox SET state='CANCELLED',payload='' WHERE event_key LIKE 'publish:%' AND state='PENDING'")
    }
    @Synchronized fun setMcpEnabled(enabled: Boolean) = transaction {
        update("UPDATE mcp_settings SET enabled=? WHERE id=1", if (enabled) 1 else 0)
        if (!enabled) cancelAgentPublications()
    }
    @Synchronized fun mcpSources(): List<MonitoredChannel> = rows("SELECT channel_id,username,title FROM mcp_sources ORDER BY channel_id") { MonitoredChannel(it.getLong(1), it.getString(2), it.getString(3)) }
    @Synchronized fun allowMcpSource(channel: MonitoredChannel) { require(channel.id < 0 && channel.username.matches(Regex("[a-zA-Z0-9_]{5,32}"))); update("INSERT INTO mcp_sources VALUES(?,?,?) ON CONFLICT(channel_id) DO UPDATE SET username=excluded.username,title=excluded.title", channel.id, channel.username, channel.title) }
    @Synchronized fun revokeMcpSource(id: Long) = transaction {
        update("DELETE FROM mcp_sources WHERE channel_id=?", id)
        cancelAgentPublications()
    }
    @Synchronized fun auditMcp(tool: String, code: String, duration: Long) {
        update("INSERT INTO mcp_audit(called_at,tool,result_code,duration_ms) VALUES(?,?,?,?)", System.currentTimeMillis(), tool, code, duration)
        update("DELETE FROM mcp_audit WHERE id NOT IN (SELECT id FROM mcp_audit ORDER BY id DESC LIMIT 500)")
    }

    @Synchronized fun saveValidatedTemplate(template: SearchTemplate, matching: MatchingService, mustExist: Boolean): SearchTemplate {
        if (mustExist && this.template(template.id) == null) throw ResourceNotFound()
        return saveTemplate(matching.validate(template))
    }
    @Synchronized fun setSubscriptionActive(id: String, active: Boolean, matching: MatchingService): SearchTemplate {
        val template = template(id) ?: throw ResourceNotFound()
        require(template.subscribed && template.sourceMode != "global") { "Это не подписка на мониторинг" }
        return saveTemplate(matching.validate(template.copy(active = active)))
    }
    @Synchronized fun botActorAllowed(botId: Long, user: Long): Boolean = botId == botPolicyId && user in botAllowedUsers && botRegistered(botId, user)
    @Synchronized fun botOwner(botId: Long, user: Long): Boolean = botId == botPolicyId && user in botAllowedUsers &&
        rows("SELECT 1 FROM bot_access WHERE bot_id=? AND user_id=? AND role='owner'", listOf(botId, user)) { true }.isNotEmpty()
    /** Profile settings own these grants. Invitation/registration never creates content permission. */
    @Synchronized fun configureBotContent(botId: Long?, owner: Long?, sourceKeys: Set<String>, deliveryEnabled: Boolean) = atomic {
        val changed = botContentOwner != owner || botContentSources != sourceKeys || botContentDelivery != deliveryEnabled
        botContentOwner = owner
        botContentSources = sourceKeys.toSet()
        botContentDelivery = deliveryEnabled
        if (changed && botId != null) {
            // Aggregate menus contain titles too; invalidate their state and queued renderings.
            rows("SELECT user_id,data FROM bot_workspace WHERE bot_id=?", listOf(botId)) {
                it.getLong(1) to json.decodeFromString<BotWorkspace>(it.getString(2))
            }.forEach { (user, previous) ->
                val reset = BotWorkspace(UUID.randomUUID().toString().replace("-", "").take(12), "menu", step="home",menuMessageId=previous.menuMessageId)
                update("UPDATE bot_workspace SET data=? WHERE bot_id=? AND user_id=?",json.encodeToString(reset),botId,user)
            }
            update("UPDATE bot_outbox SET state='CANCELLED',payload='' WHERE bot_id=? AND state='PENDING' AND json_extract(payload,'$.menuNonce') IS NOT NULL", botId)
        }
        if (botId != null) rows("SELECT id,user_id,payload,event_key FROM bot_outbox WHERE bot_id=? AND state='PENDING'", listOf(botId)) {
            arrayOf(it.getLong(1), it.getLong(2), it.getString(3), it.getString(4))
        }.forEach { row ->
            val payload = json.decodeFromString<BotPayload>(row[2] as String)
            if (payload.sourceKey != null && (!botPayloadSourcePermitted(row[1] as Long, payload.sourceKey) ||
                    !deliveryEnabled && (row[3] as String).startsWith("local-match:"))) cancelBotDelivery(row[0] as Long)
        }
    }
    @Synchronized fun botContentPermitted(user: Long, sourceKey: String): Boolean {
        val id = botPolicyId ?: return false
        return user == botContentOwner && botOwner(id, user) && botRegistered(id, user) && sourceKey in botContentSources &&
            sources().any { it.key == sourceKey && !it.protectedContent && it.access != SourceAccess.UNAVAILABLE }
    }
    @Synchronized fun botOwnerNotificationPermitted(user: Long,payload: BotPayload): Boolean = botContentDelivery &&
        (payload.sourceKey?.let { botContentPermitted(user,it) } ?: sources().any {
            it.chatId==payload.channelId && it.scope.kind==ScopeKind.CHAT && botContentPermitted(user,it.key)
        })
    @Synchronized fun botPayloadSourcePermitted(user: Long,key: String): Boolean {
        val bot = botPolicyId ?: return false
        if(botOwner(bot,user)) return botContentPermitted(user,key)
        return botActorAllowed(bot,user) && sources().any {
            it.key==key && it.legacyChannel && it.isPublic && !it.protectedContent && it.access!=SourceAccess.UNAVAILABLE
        }
    }
    private fun botSourceFilter(sources: List<TelegramSource>, dataColumn: String, chatColumn: String, nested: Boolean): Pair<String, List<Any?>> {
        if (sources.isEmpty()) return "0" to emptyList()
        val prefix = if (nested) "$.message" else "$"
        val publicChats = sources.filter { it.legacyChannel && it.scope.kind == ScopeKind.CHAT }.map { it.chatId }
        val keys = sources.map { it.key }
        val scope = "json_extract($dataColumn,'$prefix.sourceKey') IN (${keys.joinToString(",") { "?" }})"
        val legacy = if (publicChats.isEmpty()) "" else " OR (json_extract($dataColumn,'$prefix.sourceKey') IS NULL AND $chatColumn IN (${publicChats.joinToString(",") { "?" }}))"
        return "($scope$legacy)" to (keys + publicChats)
    }
    /** SQL scope applies before paging/counting, so neither counts nor sparse pages leak other chats. */
    @Synchronized fun botScopedInbox(sources: List<TelegramSource>, before: Long, unreadOnly: Boolean): NotificationPage {
        require(before > 0)
        val (scope, args) = botSourceFilter(sources, "data", "chat_id", true)
        val unread = rows("SELECT COUNT(*) FROM owner_inbox WHERE $scope AND is_read=0", args) { it.getInt(1) }.single()
        val items = rows("SELECT data,is_read,sequence,detected_at FROM owner_inbox WHERE $scope AND sequence<?${if (unreadOnly) " AND is_read=0" else ""} ORDER BY sequence DESC LIMIT 11", args + before) {
            json.decodeFromString<NotificationRecord>(it.getString(1)).copy(read = it.getInt(2) != 0, sequence = it.getLong(3), detectedAt = it.getLong(4))
        }
        return NotificationPage(items.take(10), unread, items.take(10).lastOrNull()?.sequence?.takeIf { items.size > 10 })
    }
    @Synchronized fun botScopedBookmarks(sources: List<TelegramSource>, before: Long): SavedResultsPage {
        require(before > 0)
        val (scope, args) = botSourceFilter(sources, "data", "chat_id", false)
        val items = rows("SELECT id,data,sequence,updated_at FROM owner_bookmarks WHERE $scope AND sequence<? ORDER BY sequence DESC LIMIT 11", args + before) {
            SavedResult(it.getString(1), "SAVED", json.decodeFromString(it.getString(2)), it.getLong(3), it.getLong(4))
        }
        return SavedResultsPage(items.take(10), items.take(10).lastOrNull()?.sequence?.takeIf { items.size > 10 })
    }
    @Synchronized fun configureBot(botId: Long?, allowed: Set<Long>) {
        botPolicyId = botId; botAllowedUsers = allowed.toSet()
        if (botId != null) {
            update("INSERT INTO bot_state(bot_id) VALUES(?) ON CONFLICT DO NOTHING", botId)
            rows("SELECT DISTINCT user_id FROM bot_outbox WHERE bot_id=? AND state='PENDING'", listOf(botId)) { it.getLong(1) }
                .filter { it !in allowed }.forEach { update("UPDATE bot_outbox SET state='CANCELLED',payload='' WHERE bot_id=? AND user_id=? AND state='PENDING'", botId, it) }
            rows("SELECT user_id FROM bot_recipients WHERE bot_id=? AND active=1", listOf(botId)) { it.getLong(1) }
                .filter { it !in allowed }.forEach { update("UPDATE bot_recipients SET active=0 WHERE bot_id=? AND user_id=?", botId, it); update("DELETE FROM bot_workspace WHERE bot_id=? AND user_id=?", botId, it); update("DELETE FROM bot_publish_permission WHERE bot_id=? AND user_id=?", botId, it); update("UPDATE bot_publish_request SET state='CANCELLED' WHERE bot_id=? AND user_id=? AND state='PENDING'", botId, it) }
        }
    }
    @Synchronized fun botAccessUsers(botId: Long): List<BotAccessUser> = rows("SELECT user_id,role,name,username FROM bot_access WHERE bot_id=? ORDER BY role DESC,user_id", listOf(botId)) {
        BotAccessUser(it.getLong(1), it.getString(3), it.getString(4), it.getString(2), botRegistered(botId, it.getLong(1)))
    }
    @Synchronized fun saveBotAccess(botId: Long, userId: Long, role: String, name: String, username: String?) {
        require(botId > 0 && userId > 0 && role in setOf("owner", "guest"))
        update("INSERT INTO bot_access(bot_id,user_id,role,name,username) VALUES(?,?,?,?,?) ON CONFLICT(bot_id,user_id) DO UPDATE SET role=excluded.role,name=excluded.name,username=excluded.username", botId, userId, role, name.take(100), username?.take(32))
    }
    @Synchronized fun replaceBotOwner(botId: Long, userId: Long, name: String, username: String?) = transaction {
        require(botId > 0 && userId > 0)
        update("DELETE FROM bot_access WHERE bot_id=? AND role='owner' AND user_id<>?", botId, userId)
        saveBotAccess(botId, userId, "owner", name, username)
    }
    @Synchronized fun removeBotAccess(botId: Long, userId: Long) {
        update("DELETE FROM bot_access WHERE bot_id=? AND user_id=? AND role='guest'", botId, userId)
    }
    @Synchronized fun createBotInvitation(id: String, botId: Long, hash: String, expiresAt: Long) {
        update("INSERT INTO bot_invitations(id,bot_id,token_hash,expires_at) VALUES(?,?,?,?)", id, botId, hash, expiresAt)
    }
    @Synchronized fun botInvitations(botId: Long, now: Long): List<BotInvitation> = rows("SELECT id,expires_at FROM bot_invitations WHERE bot_id=? AND expires_at>? AND used_at IS NULL AND recalled_at IS NULL ORDER BY expires_at", listOf(botId, now)) { BotInvitation(it.getString(1), it.getLong(2)) }
    @Synchronized fun recallBotInvitation(botId: Long, id: String, now: Long): Boolean = update("UPDATE bot_invitations SET recalled_at=? WHERE id=? AND bot_id=? AND used_at IS NULL AND recalled_at IS NULL", now, id, botId) == 1
    /** Claim, grant, /start registration, acknowledgement and update cursor are one SQLite transaction. */
    @Synchronized fun acceptBotInvitation(botId: Long, updateId: Long, hash: String, userId: Long, chatId: Long, name: String, username: String?, now: Long): Boolean = transaction {
        if (botPolicyId != botId || userId <= 0 || userId != chatId || updateId < botOffset(botId)) return@transaction false
        if (rows("SELECT COUNT(*) FROM bot_access WHERE bot_id=?", listOf(botId)) { it.getInt(1) }.single() >= 100) return@transaction false
        if (update("UPDATE bot_invitations SET used_at=? WHERE token_hash=? AND bot_id=? AND expires_at>? AND used_at IS NULL AND recalled_at IS NULL", now, hash, botId, now) != 1) return@transaction false
        saveBotAccess(botId, userId, "guest", name, username)
        update("INSERT INTO bot_recipients VALUES(?,?,?,?,1) ON CONFLICT(bot_id,user_id) DO UPDATE SET active=1,chat_id=excluded.chat_id", botId, userId, chatId, now / 1000)
        update("INSERT INTO bot_outbox(bot_id,event_key,user_id,chat_id,payload) VALUES(?,?,?,?,?) ON CONFLICT(bot_id,event_key,user_id) DO NOTHING", botId, "update:$updateId", userId, chatId, json.encodeToString(BotPayload("hradar подключён. Доступ открыт; используйте /help для списка команд.")))
        update("UPDATE bot_state SET next_offset=? WHERE bot_id=?", updateId + 1, botId)
        true
    }
    /** Command mutation, its reply and polling cursor commit together; replay cannot reapply pause/resume. */
    @Synchronized fun handleBotUpdate(botId: Long, updateId: Long, handle: () -> Unit): Boolean = transaction {
        if (updateId < botOffset(botId)) return@transaction false
        handle()
        update("UPDATE bot_state SET next_offset=? WHERE bot_id=?", updateId + 1, botId)
        true
    }
    @Synchronized fun registerBotRecipient(botId: Long, userId: Long, chatId: Long, now: Long) {
        require(botId == botPolicyId && userId in botAllowedUsers && userId == chatId && userId > 0)
        update("INSERT INTO bot_recipients VALUES(?,?,?,?,1) ON CONFLICT(bot_id,user_id) DO UPDATE SET chat_id=excluded.chat_id,registered_since=CASE WHEN active=0 THEN excluded.registered_since ELSE registered_since END,active=1", botId, userId, chatId, now / 1000)
    }
    @Synchronized fun stopBotRecipient(botId: Long, userId: Long) {
        update("DELETE FROM bot_publish_permission WHERE bot_id=? AND user_id=?", botId, userId)
        update("UPDATE bot_publish_request SET state='CANCELLED' WHERE bot_id=? AND user_id=? AND state='PENDING'", botId, userId)
        update("UPDATE bot_recipients SET active=0 WHERE bot_id=? AND user_id=?", botId, userId)
        update("UPDATE bot_outbox SET state='CANCELLED',payload='' WHERE bot_id=? AND user_id=? AND state='PENDING'", botId, userId)
    }
    @Synchronized fun botRegistered(botId: Long, userId: Long): Boolean = rows("SELECT active FROM bot_recipients WHERE bot_id=? AND user_id=?", listOf(botId, userId)) { it.getInt(1) == 1 }.firstOrNull() == true
    @Synchronized fun botRegisteredCount(botId: Long): Int = rows("SELECT COUNT(*) FROM bot_recipients WHERE bot_id=? AND active=1", listOf(botId)) { it.getInt(1) }.single()
    @Synchronized fun botOffset(botId: Long): Long = rows("SELECT next_offset FROM bot_state WHERE bot_id=?", listOf(botId)) { it.getLong(1) }.firstOrNull() ?: 0
    @Synchronized fun botRateRetryAt(botId: Long): Long = rows("SELECT rate_retry_at FROM bot_state WHERE bot_id=?", listOf(botId)) { it.getLong(1) }.firstOrNull() ?: 0
    @Synchronized fun setBotRateRetryAt(botId: Long, at: Long) { update("UPDATE bot_state SET rate_retry_at=MAX(rate_retry_at,?) WHERE bot_id=?", at, botId) }
    @Synchronized fun botRetryAt(botId: Long, polling: Boolean): Long = rows("SELECT ${if (polling) "poll_retry_at" else "send_retry_at"} FROM bot_state WHERE bot_id=?", listOf(botId)) { it.getLong(1) }.firstOrNull() ?: 0
    @Synchronized fun setBotRetryAt(botId: Long, polling: Boolean, at: Long) { update("UPDATE bot_state SET ${if (polling) "poll_retry_at" else "send_retry_at"}=? WHERE bot_id=?", at, botId) }
    @Synchronized fun enqueueBot(botId: Long, key: String, userId: Long, chatId: Long, payload: BotPayload) {
        require(botId == botPolicyId && userId in botAllowedUsers && chatId == userId)
        update("INSERT INTO bot_outbox(bot_id,event_key,user_id,chat_id,payload) VALUES(?,?,?,?,?) ON CONFLICT(bot_id,event_key,user_id) DO NOTHING", botId, key, userId, chatId, json.encodeToString(payload))
    }
    @Synchronized fun replaceBotUpdateReply(botId: Long, updateId: Long, user: Long, payload: BotPayload) = atomic {
        require(botActorAllowed(botId,user))
        if (update("UPDATE bot_outbox SET payload=? WHERE bot_id=? AND user_id=? AND event_key=? AND state='PENDING'",json.encodeToString(payload),botId,user,"update:$updateId") == 0)
            enqueueBot(botId,"invite-menu:$updateId",user,user,payload)
    }
    @Synchronized fun nextBotDelivery(botId: Long, now: Long): BotOutboxItem? = rows("SELECT o.id,o.user_id,o.chat_id,o.payload,o.attempts,o.event_key FROM bot_outbox o JOIN bot_recipients r ON r.bot_id=o.bot_id AND r.user_id=o.user_id WHERE o.bot_id=? AND o.state='PENDING' AND o.next_attempt_at<=? AND r.active=1 AND NOT (?=0 AND (o.event_key LIKE 'match:%' OR o.event_key LIKE 'local-match:%') AND EXISTS(SELECT 1 FROM bot_access a WHERE a.bot_id=o.bot_id AND a.user_id=o.user_id AND a.role='owner')) ORDER BY o.id LIMIT 1", listOf(botId, now, botContentDelivery)) { BotOutboxItem(it.getLong(1), it.getLong(2), it.getLong(3), json.decodeFromString<BotPayload>(it.getString(4)), it.getInt(5),it.getString(6)) }.firstOrNull()
    @Synchronized fun botDeliveryPending(id: Long): Boolean = rows("SELECT 1 FROM bot_outbox WHERE id=? AND state='PENDING'", listOf(id)) { true }.isNotEmpty()
    @Synchronized fun publishPreviewValid(botId: Long, user: Long, request: String, now: Long): Boolean =
        publishAllowed(botId, user) && mcpEnabled() && rows("SELECT 1 FROM bot_publish_request WHERE id=? AND bot_id=? AND user_id=? AND state='PENDING' AND expires_at>?", listOf(request, botId, user, now)) { true }.isNotEmpty()
    @Synchronized fun cancelBotDelivery(id: Long) { update("UPDATE bot_outbox SET state='CANCELLED',payload='' WHERE id=? AND state='PENDING'", id) }
    @Synchronized fun prepareBotDelivery(id: Long, payload: BotPayload) { update("UPDATE bot_outbox SET payload=? WHERE id=? AND state='PENDING'", json.encodeToString(payload), id) }
    @Synchronized fun confirmBotDelivery(id: Long, messageId: Long) { update("UPDATE bot_outbox SET state='SENT',sent_message_id=?,payload='',last_error=NULL WHERE id=? AND state='PENDING'", messageId, id) }
    @Synchronized fun retryBotDelivery(id: Long, at: Long, code: String, permanent: Boolean) {
        update("UPDATE bot_outbox SET state=?,attempts=attempts+1,next_attempt_at=?,last_error=? WHERE id=? AND state='PENDING'", if (permanent) "FAILED" else "PENDING", at, code, id)
    }
    @Synchronized fun botDeliveryCounts(botId: Long): BotDeliveryCounts {
        val counts = rows("SELECT state,COUNT(*) FROM bot_outbox WHERE bot_id=? GROUP BY state", listOf(botId)) { it.getString(1) to it.getInt(2) }.toMap()
        return BotDeliveryCounts(counts["PENDING"] ?: 0, counts["SENT"] ?: 0, counts["FAILED"] ?: 0)
    }

    @Synchronized fun recruitmentSubscribe(id: String, expected: RecruitmentProject, subscriptions: SubscriptionService, rule: SearchTemplate): SearchTemplate = atomic {
        require(project(id) == expected) { "Проект изменился" }
        val template = subscriptions.save(rule)
        writeProject(expected.criteria.copy(templateIds = (expected.criteria.templateIds + template.id).distinct()), id)
        template
    }
    @Synchronized fun project(id: String): RecruitmentProject? = rows("SELECT data FROM recruitment_projects WHERE id=?", listOf(id)) { json.decodeFromString<RecruitmentProject>(it.getString(1)) }.firstOrNull()?.let {
        it.copy(criteria = it.criteria.copy(templateIds = rows("SELECT template_id FROM recruitment_templates WHERE project_id=? ORDER BY template_id", listOf(id)) { r -> r.getString(1) }))
    }
    @Synchronized fun projects(limit: Int, offset: Int, status: ProjectStatus?, query: String): ProjectPage {
        val where = "(? IS NULL OR status=?) AND instr(name,?)>0"
        val args = listOf(status?.name, status?.name, MatchingService().normalize(query))
        val total = rows("SELECT COUNT(*) FROM recruitment_projects WHERE $where", args) { it.getInt(1) }.single()
        val page = rows("SELECT data FROM recruitment_projects WHERE $where ORDER BY updated_at DESC,id LIMIT ? OFFSET ?", args + listOf(limit, offset)) { json.decodeFromString<RecruitmentProject>(it.getString(1)) }
        // Resolve live links in one bounded batch: cascaded template deletion must not
        // leave stale IDs in list DTOs that cannot subsequently be saved.
        val links = if (page.isEmpty()) emptyMap() else rows(
            "SELECT project_id,template_id FROM recruitment_templates WHERE project_id IN (${page.joinToString(",") { "?" }}) ORDER BY template_id",
            page.map { it.id }) { it.getString(1) to it.getString(2) }.groupBy({ it.first }, { it.second })
        return ProjectPage(page.map { it.copy(criteria = it.criteria.copy(templateIds = links[it.id].orEmpty())) }, total)
    }
    @Synchronized fun writeProject(input: ProjectInput, id: String? = null): RecruitmentProject = atomic {
        val old = id?.let { project(it) ?: throw ResourceNotFound() }
        require(input.sources.all { source -> channels().any { it.id == source } } && input.sourceKeys.all { key -> sources().any { it.key == key } }) { "Источник не сохранён" }
        require(input.templateIds.all { template(it) != null }) { "Шаблон не найден" }
        template(recruitmentSubscriptionId(id ?: ""))?.let { owned ->
            val active = input.status == ProjectStatus.ACTIVE && input.sourceKeys.isEmpty()
            saveValidatedTemplate(owned.copy(name = input.name, required = input.required, any = emptyList(), excluded = input.excluded, telegramQuery = input.required.firstOrNull() ?: input.name, sources = if (input.sourceKeys.isNotEmpty() && input.sources.isEmpty()) owned.sources else input.sources, active = active && owned.active, subscribed = input.sourceKeys.isEmpty() && owned.subscribed), MatchingService(), true)
        }
        val now = System.currentTimeMillis()
        val value = RecruitmentProject(id ?: UUID.randomUUID().toString(), input, old?.createdAt ?: now, now)
        update("INSERT INTO recruitment_projects VALUES(?,?,?,?,?,?) ON CONFLICT(id) DO UPDATE SET status=excluded.status,name=excluded.name,data=excluded.data,updated_at=excluded.updated_at", value.id, input.status.name, MatchingService().normalize(input.name), json.encodeToString(value), value.createdAt, now)
        update("DELETE FROM recruitment_templates WHERE project_id=?", value.id)
        input.templateIds.forEach { update("INSERT INTO recruitment_templates VALUES(?,?)", value.id, it) }
        value
    }
    @Synchronized fun deleteProject(id: String): Boolean = atomic {
        val deleted = update("DELETE FROM recruitment_projects WHERE id=?", id) > 0
        if (deleted) {
            val ownedId = recruitmentSubscriptionId(id)
            val linkedElsewhere = rows("SELECT 1 FROM recruitment_templates WHERE template_id=? LIMIT 1", listOf(ownedId)) { true }.isNotEmpty()
            if (!linkedElsewhere) template(ownedId)?.let { saveTemplate(it.copy(active = false)) }
        }
        deleted
    }
    @Synchronized fun recruitmentCard(projectId: String, id: String): RecruitmentCard? = rows("SELECT data FROM recruitment_cards WHERE project_id=? AND id=?", listOf(projectId, id)) { json.decodeFromString<RecruitmentCard>(it.getString(1)) }.firstOrNull()
    @Synchronized fun addRecruitmentCard(projectId: String, message: ResearchMessage, classification: Classification, expected: RecruitmentProject? = null): RecruitmentCard = atomic {
        val project = project(projectId) ?: throw ResourceNotFound()
        require(expected == null || project == expected) { "Проект изменился. Повторите добавление" }
        require(project.criteria.status == ProjectStatus.ACTIVE) { "Проект архивирован" }
        require((message.channelId in project.criteria.sources && channels().any { it.id == message.channelId }) ||
            localProjectPublication(project, message.channelId, message.id) != null) { "Источник не разрешён в проекте" }
        val now = System.currentTimeMillis()
        val card = RecruitmentCard(UUID.randomUUID().toString(), projectId, message, classification = classification, createdAt = now, updatedAt = now)
        update("INSERT INTO recruitment_cards VALUES(?,?,?,?,?,?,?,?,?,?,?) ON CONFLICT(project_id,channel_id,message_id) DO NOTHING", card.id, projectId, message.channelId, message.id, card.stage.name, 0, MatchingService().normalize(message.text.orEmpty()), "", json.encodeToString(card), now, now)
        rows("SELECT data FROM recruitment_cards WHERE project_id=? AND channel_id=? AND message_id=?", listOf(projectId, message.channelId, message.id)) { json.decodeFromString<RecruitmentCard>(it.getString(1)) }.single()
    }
    @Synchronized fun updateRecruitmentCard(projectId: String, id: String, input: CardUpdate): RecruitmentCard = atomic {
        val project = project(projectId) ?: throw ResourceNotFound()
        require(project.criteria.status == ProjectStatus.ACTIVE) { "Проект архивирован" }
        val old = recruitmentCard(projectId, id) ?: throw ResourceNotFound()
        val card = old.copy(stage = input.stage, notes = input.notes, interest = input.interest, manualKind = input.manualKind, updatedAt = System.currentTimeMillis())
        update("UPDATE recruitment_cards SET stage=?,interest=?,normalized_notes=?,data=?,updated_at=? WHERE project_id=? AND id=?", card.stage.name, card.interest, MatchingService().normalize(card.notes), json.encodeToString(card), card.updatedAt, projectId, id)
        card
    }
    @Synchronized fun deleteRecruitmentCard(projectId: String, id: String): Boolean = atomic {
        val p = project(projectId) ?: throw ResourceNotFound()
        require(p.criteria.status == ProjectStatus.ACTIVE) { "Проект архивирован" }
        update("DELETE FROM recruitment_cards WHERE project_id=? AND id=?", projectId, id) > 0
    }
    @Synchronized fun recruitmentCards(projectId: String, limit: Int, offset: Int, stage: RecruitmentStage?, source: Long?, query: String, technology: String, sort: String): CardPage {
        project(projectId) ?: throw ResourceNotFound()
        val where = "project_id=? AND (? IS NULL OR stage=?) AND (? IS NULL OR channel_id=?) AND instr(normalized_text || ' ' || normalized_notes,?)>0 AND instr(normalized_text,?)>0"
        val args = listOf(projectId, stage?.name, stage?.name, source, source, MatchingService().normalize(query), MatchingService().normalize(technology))
        val total = rows("SELECT COUNT(*) FROM recruitment_cards WHERE $where", args) { it.getInt(1) }.single()
        val order = when(sort) { "interest" -> "interest DESC,updated_at DESC"; "oldest" -> "created_at ASC"; else -> "updated_at DESC" }
        val cards = rows("SELECT data FROM recruitment_cards WHERE $where ORDER BY $order,id LIMIT ? OFFSET ?", args + listOf(limit, offset)) { json.decodeFromString<RecruitmentCard>(it.getString(1)) }
        return CardPage(cards, total)
    }
    @Synchronized fun recruitmentMatches(projectId: String, sources: List<Long>, limit: Int, before: Long): ProjectMatchesPage {
        if (sources.isEmpty()) return ProjectMatchesPage(emptyList())
        val scope = sources.joinToString(",") { "?" }
        // Deduplicate before applying the cursor: otherwise an older notification for
        // another linked template resurfaces the same publication on a later page.
        val page = rows("""WITH publications AS (
            SELECT MAX(n.rowid) AS sequence FROM notifications n
            JOIN matched_messages m ON m.id=n.id JOIN recruitment_templates t ON t.template_id=m.template_id
            WHERE t.project_id=? AND m.channel_id IN ($scope) GROUP BY m.channel_id,m.message_id
        ) SELECT m.data,p.sequence FROM publications p JOIN notifications n ON n.rowid=p.sequence
          JOIN matched_messages m ON m.id=n.id WHERE p.sequence<? ORDER BY p.sequence DESC LIMIT ?""",
            listOf(projectId) + sources + listOf(before, limit + 1)) { json.decodeFromString<NotificationRecord>(it.getString(1)).message to it.getLong(2) }
        return ProjectMatchesPage(page.take(limit).map { it.first }, page.take(limit).lastOrNull()?.second?.takeIf { page.size > limit })
    }
    @Synchronized fun recruitmentStatistics(projectId: String): ProjectStatistics {
        project(projectId) ?: throw ResourceNotFound()
        val counts = rows("SELECT stage,COUNT(*) FROM recruitment_cards WHERE project_id=? GROUP BY stage", listOf(projectId)) { RecruitmentStage.valueOf(it.getString(1)) to it.getInt(2) }.toMap()
        return ProjectStatistics(counts.values.sum(), RecruitmentStage.entries.associateWith { counts[it] ?: 0 })
    }
    @Synchronized fun rememberRecruitmentResults(project: RecruitmentProject, messages: List<ResearchMessage>) = atomic {
        require(project(project.id) == project) { "Критерии изменились" }
        require(messages.size <= 10 && messages.all { it.channelId in project.criteria.sources && it.id > 0 })
        messages.forEach { update("INSERT INTO recruitment_publications VALUES(?,?,?) ON CONFLICT(channel_id,message_id) DO UPDATE SET data=excluded.data", it.channelId, it.id, json.encodeToString(it)) }
    }
    /** Resolve only existing local evidence, never accept user-supplied publication text. */
    @Synchronized fun recruitmentPublication(channelId: Long, messageId: Long): ResearchMessage? {
        val channel = channels().find { it.id == channelId } ?: return null
        val archived = rows("SELECT date,text FROM imported_messages WHERE channel_id=? AND message_id=?", listOf(channelId, messageId)) { ResearchMessage(messageId, channelId, it.getInt(1), it.getString(2), channel.title, channel.username) }.firstOrNull()
        val saved = rows("SELECT data FROM publication_decisions WHERE channel_id=? AND message_id=? ORDER BY sequence DESC LIMIT 1", listOf(channelId, messageId)) { json.decodeFromString<ResearchMessage>(it.getString(1)) }.firstOrNull()
        val matched = rows("SELECT data FROM matched_messages WHERE channel_id=? AND message_id=? LIMIT 1", listOf(channelId, messageId)) { json.decodeFromString<NotificationRecord>(it.getString(1)).message }.firstOrNull()
        val found = rows("SELECT data FROM recruitment_publications WHERE channel_id=? AND message_id=?", listOf(channelId, messageId)) { json.decodeFromString<ResearchMessage>(it.getString(1)) }.firstOrNull()
        return archived?.copy(link = saved?.link ?: matched?.link ?: found?.link) ?: saved ?: matched ?: found
    }
    @Synchronized internal fun document(id: String): StoredDocument? = rows("SELECT data,file_id,remote_id,hash,text FROM documents WHERE id=?", listOf(id)) {
        StoredDocument(json.decodeFromString<DocumentRecord>(it.getString(1)), it.getInt(2), it.getString(3), it.getString(4), it.getString(5))
    }.firstOrNull()
    @Synchronized internal fun documentReference(source: String, message: Long, remote: String): StoredDocument? =
        rows("SELECT id FROM documents WHERE source_key=? AND message_id=? AND remote_id=?", listOf(source,message,remote)) { it.getString(1) }.firstOrNull()?.let(::document)
    @Synchronized internal fun saveDocument(value: StoredDocument) = atomic {
        val r = value.record
        update("INSERT INTO documents(id,source_key,message_id,file_id,remote_id,hash,data,text) VALUES(?,?,?,?,?,?,?,?) ON CONFLICT(id) DO UPDATE SET file_id=excluded.file_id,hash=excluded.hash,data=excluded.data,text=excluded.text", r.id,r.message.sourceKey,r.message.id,value.fileId,value.remoteId,value.hash,json.encodeToString(r),value.text.take(200_000))
        update("DELETE FROM document_fts WHERE id=?",r.id)
        if (r.hasFile) update("INSERT INTO document_fts(id,file_name,text) VALUES(?,?,?)",r.id,r.fileName,value.text.take(200_000))
    }
    @Synchronized internal fun documentIds(): List<String> = rows("SELECT id FROM documents ORDER BY rowid DESC") { it.getString(1) }
    @Synchronized fun documents(limit: Int, offset: Int, sourceKey: String? = null): DocumentList {
        val args = listOf(sourceKey,sourceKey)
        val total = rows("SELECT COUNT(*) FROM documents WHERE (? IS NULL OR source_key=?)",args) { it.getInt(1) }.single()
        val items = rows("SELECT data FROM documents WHERE (? IS NULL OR source_key=?) ORDER BY rowid DESC LIMIT ? OFFSET ?",args + listOf(limit,offset)) { json.decodeFromString<DocumentRecord>(it.getString(1)) }
        return DocumentList(items,total,documentBytes())
    }
    @Synchronized internal fun documentCount(): Int = rows("SELECT COUNT(*) FROM documents") { it.getInt(1) }.single()
    @Synchronized internal fun documentTextChars(excluding: String): Long = rows("SELECT COALESCE(SUM(length(text)),0) FROM documents WHERE id<>?",listOf(excluding)) { it.getLong(1) }.single()
    @Synchronized internal fun reusableDocument(remote: String): StoredDocument? = rows("SELECT id FROM documents WHERE remote_id=? AND hash IS NOT NULL ORDER BY rowid LIMIT 1",listOf(remote)) { it.getString(1) }.firstOrNull()?.let(::document)
    @Synchronized fun documentBytes(): Long = rows("SELECT data FROM documents WHERE hash IS NOT NULL GROUP BY hash") { json.decodeFromString<DocumentRecord>(it.getString(1)).size }.sum()
    @Synchronized fun searchDocuments(query: String, limit: Int, offset: Int): DocumentSearch {
        val words = Regex("[\\p{L}\\p{N}_]+").findAll(query).map { "\"${it.value}\"" }.toList()
        if (words.isEmpty()) return DocumentSearch(emptyList(),0)
        val q = words.joinToString(" AND ")
        val total = rows("SELECT COUNT(*) FROM document_fts WHERE document_fts MATCH ?",listOf(q)) { it.getInt(1) }.single()
        val hits = rows("SELECT d.data,snippet(document_fts,2,'','',' … ',32) FROM document_fts JOIN documents d ON d.id=document_fts.id WHERE document_fts MATCH ? ORDER BY rank,d.id LIMIT ? OFFSET ?",listOf(q,limit,offset)) { DocumentHit(json.decodeFromString<DocumentRecord>(it.getString(1)),it.getString(2)) }
        return DocumentSearch(hits,total)
    }
    @Synchronized override fun close() { db.close() }
}
