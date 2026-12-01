package dev.radar.bot

import dev.radar.research.*
import kotlinx.coroutines.*
import java.nio.file.Files
import kotlin.test.*

class BotTransportServiceTest {
    private class Gateway : BotGateway {
        var updates = emptyList<BotUpdate>()
        var sendFailure: BotApiException? = null
        val sends=mutableListOf<BotPayload>()
        var clears=0
        var pollCalls=0
        var identityCalls=0
        var identityFailure:BotApiException?=null
        var onAnswer: () -> Unit = {}
        override suspend fun identity():BotIdentity { identityCalls++; identityFailure?.let { throw it }; return BotIdentity(123,"synthetic_bot") }
        override suspend fun updates(offset: Long):List<BotUpdate> { pollCalls++;return updates }
        override suspend fun send(chatId: Long, payload: BotPayload): Long {
            sends.add(payload);sendFailure?.let { sendFailure=null;throw it };return 23
        }
        override suspend fun clearMarkup(chatId:Long,messageId:Long) { clears++ }
        override suspend fun answerCallback(id: String, text: String) { onAnswer() }
    }
    private fun config() = BotConfig.managed("123:synthetic", setOf(7), true)
    @Test fun editNotModifiedConfirmsQueuedDeliveryWithoutNewMessage() = runBlocking {
        Repositories(Files.createTempDirectory("bot-edit-test").resolve("test.sqlite")).use { repo ->
            val gateway = Gateway()
            val service = BotService(config(), repo, SubscriptionService(repo, MatchingService()), { "ready" }, gatewayFactory = { gateway })
            service.use {
                repo.registerBotRecipient(123, 7, 7, 1)
                repo.enqueueBot(123, "synthetic-edit", 7, 7, BotPayload("Synthetic menu", editMessageId = 19))
                gateway.sendFailure = assertFailsWith<BotApiException> {
                    decodeBotResponse(400, """{"ok":false,"error_code":400,"description":"Bad Request: message is not modified: synthetic sensitive text"}""".toByteArray())
                }
                service.deliverOnce()
                assertEquals(1, service.status().delivery.sent)
                assertEquals(0, service.status().delivery.failed)
            }
        }
    }
    @Test fun allowedPrivateCallbackIsAcknowledgedBeforeCommandCommit() = runBlocking {
        Repositories(Files.createTempDirectory("bot-callback-test").resolve("test.sqlite")).use { repo ->
            val gateway = Gateway()
            BotService(config(), repo, SubscriptionService(repo, MatchingService()), { "ready" }, gatewayFactory = { gateway }).use { service ->
                repo.registerBotRecipient(123, 7, 7, 1)
                gateway.updates = listOf(BotUpdate(3, callback = BotCallback("synthetic-callback", 7, BotChat(7, "private"), "unknown", messageId = 19)))
                var beforeCommit = false
                gateway.onAnswer = { beforeCommit = repo.botOffset(123) < 4 }
                service.pollOnce()
                assertTrue(beforeCommit)
                assertEquals(4, repo.botOffset(123))
            }
        }
    }
    @Test fun missingEditCreatesOneReplacementAndRemembersNewMenuId() = runBlocking {
        Repositories(Files.createTempDirectory("bot-fallback").resolve("db")).use { repo ->
            val gateway=Gateway()
            BotService(config(),repo,SubscriptionService(repo,MatchingService()),{"ready"},gatewayFactory={gateway}).use { service ->
                repo.registerBotRecipient(123,7,7,1)
                repo.saveWorkspace(123,7,BotWorkspace("nonce","menu",menuMessageId=19),System.currentTimeMillis())
                repo.enqueueBot(123,"fallback",7,7,BotPayload("Synthetic menu",editMessageId=19,menuNonce="nonce"))
                gateway.sendFailure=BotApiException(400,reason=BotApiReason.EDIT_NOT_FOUND)
                service.deliverOnce()
                assertEquals(2,gateway.sends.size)
                assertEquals(19,gateway.sends.first().editMessageId)
                assertNull(gateway.sends.last().editMessageId)
                assertEquals(1,gateway.clears)
                assertEquals(1,service.status().delivery.sent)
                assertEquals(23,repo.botMenuMessageId(123,7))
            }
        }
    }
    @Test fun disabledSavedConnectionProbeDoesNotPollSendOrClaimRunning() = runBlocking {
        Repositories(Files.createTempDirectory("bot-probe").resolve("db")).use { repo ->
            val gateway=Gateway()
            BotService(BotConfig.managed("123:synthetic",setOf(7),false),repo,SubscriptionService(repo,MatchingService()),{"ready"},gatewayFactory={gateway}).use { service ->
                service.start();service.pollOnce();service.deliverOnce()
                val result=service.probe()
                assertTrue(result.ok);assertEquals(1,gateway.identityCalls)
                assertEquals(0,gateway.pollCalls);assertTrue(gateway.sends.isEmpty())
                assertEquals(0,service.status().lastPollAt);assertEquals("disabled",service.status().state)
                gateway.identityFailure=BotApiException(category=BotFailureCategory.TLS,operation=BotOperation.GET_ME)
                assertEquals(BotFailureCategory.TLS,service.probe().failure!!.category)
                assertEquals(0,gateway.pollCalls)
            }
        }
    }
    @Test fun revokedMenuDoesNotSendAndDoesNotDeleteRecruiterData() = runBlocking {
        Repositories(Files.createTempDirectory("bot-menu-revoke").resolve("db")).use { repo ->
            val gateway=Gateway()
            BotService(config(),repo,SubscriptionService(repo,MatchingService()),{"ready"},gatewayFactory={gateway}).use { service ->
                repo.registerBotRecipient(123,7,7,1)
                repo.saveWorkspace(123,7,BotWorkspace("current","menu"),System.currentTimeMillis())
                repo.enqueueBot(123,"old",7,7,BotPayload("Must not export",menuNonce="old"))
                service.deliverOnce()
                assertTrue(gateway.sends.isEmpty())
                assertEquals("current",repo.workspace(123,7,System.currentTimeMillis())!!.nonce)
                assertEquals(0,service.status().delivery.pending)
            }
        }
    }

    @Test fun failedTeardownCannotBeTreatedAsAcknowledgedOnSecondClose(): Unit = runBlocking {
        Repositories(Files.createTempDirectory("bot-close-ack").resolve("db")).use { repo ->
            val entered=CompletableDeferred<Unit>();val release=CompletableDeferred<Unit>()
            val gateway=object:BotGateway {
                override suspend fun identity()=BotIdentity(123,"synthetic_bot")
                override suspend fun updates(offset:Long):List<BotUpdate> = withContext(NonCancellable) {
                    entered.complete(Unit);release.await();emptyList()
                }
                override suspend fun send(chatId:Long,payload:BotPayload)=1L
                override suspend fun answerCallback(id:String,text:String) {}
            }
            val service=BotService(config(),repo,SubscriptionService(repo,MatchingService()),{"ready"},gatewayFactory={gateway})
            service.start();withTimeout(3000) { entered.await() }
            try {
                assertFailsWith<IllegalStateException> { service.close() }
                assertFailsWith<IllegalStateException> { service.close() }
            } finally { release.complete(Unit);service.close() }
        }
    }

}
