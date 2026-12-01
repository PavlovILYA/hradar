package dev.radar.bot

import dev.radar.desktop.RuntimePaths
import dev.radar.research.*
import dev.radar.sources.*
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import kotlin.test.*

class BotContentSettingsTest {
    private class Gateway : BotGateway {
        override suspend fun identity() = BotIdentity(123, "synthetic_bot")
        override suspend fun updates(offset: Long) = emptyList<BotUpdate>()
        override suspend fun send(chatId: Long, payload: BotPayload) = 1L
        override suspend fun answerCallback(id: String, text: String) {}
        override fun close() {}
    }
    @Test fun contentConsentPersistsAndDifferentBotOrOwnerCannotInheritIt() = runBlocking {
        val paths = RuntimePaths(Files.createTempDirectory("bot-content-settings")); paths.prepare()
        Repositories(paths.database).use { repo ->
            val source = repo.saveSource(TelegramSource(chatId = 7, type = SourceType.PRIVATE, title = "Synthetic source"))
            val protected = repo.saveSource(TelegramSource(chatId = 9, type = SourceType.PRIVATE, title = "Synthetic protected", protectedContent = true))
            var ownerId = 7L
            fun settings() = BotSettingsService(paths, repo, SubscriptionService(repo, MatchingService()),
                { BotAccessUser(ownerId, "Synthetic owner", role = "owner") }, { error("No lookup") }, { "ready" },
                gatewayFactory = { Gateway() }, legacyConfig = BotConfig.fromEnvironment { null })
            settings().use { service ->
                service.connect("123:synthetic"); service.enable(true)
                assertTrue(service.status().contentSources.isEmpty())
                assertFalse(service.status().deliveryEnabled)
                assertEquals(listOf(source.key), service.status().availableContentSources.map { it.key })
                assertFailsWith<IllegalArgumentException> { service.contentAccess(listOf(protected.key), true) }
                assertFailsWith<IllegalArgumentException> { service.contentAccess(listOf("missing"), true) }
                service.contentAccess(listOf(source.key), true)
                assertEquals(source.key, service.status().contentSources.single().key)
                assertTrue(service.status().deliveryEnabled)
            }
            settings().use { service ->
                assertEquals(source.key, service.status().contentSources.single().key)
                ownerId = 8
                assertFailsWith<IllegalArgumentException> { service.contentAccess(listOf(source.key), true) }
                service.enable(true)
                assertTrue(service.status().contentSources.isEmpty())
                assertFalse(service.status().deliveryEnabled)
            }
        }
    }
}
