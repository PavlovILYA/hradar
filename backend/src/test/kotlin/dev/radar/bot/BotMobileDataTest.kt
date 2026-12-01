package dev.radar.bot

import dev.radar.research.*
import dev.radar.sources.*
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import kotlin.test.*
import org.drinkless.tdlib.TdApi

class BotMobileDataTest {
    @Test fun ownerGrantIsExplicitScopedAndNeverInheritedByGuest() = runBlocking {
        Repositories(Files.createTempDirectory("bot-mobile").resolve("db")).use { repo ->
            val source = repo.saveSource(TelegramSource(chatId = 7, type = SourceType.PRIVATE, title = "Synthetic private"))
            val rule = repo.saveTemplate(SearchTemplate(name = "Java", required = listOf("java"), telegramQuery = "java"))
            val state = repo.configureLocalSubscription(source, rule, null, true, 10, 1)
            repo.configureBot(123, setOf(7, 8))
            repo.saveBotAccess(123, 7, "owner", "Synthetic Owner", null)
            repo.saveBotAccess(123, 8, "guest", "Synthetic Guest", null)
            repo.registerBotRecipient(123, 7, 7, 1000)
            repo.registerBotRecipient(123, 8, 8, 1000)
            val matching = MatchingService()
            val subscriptions = SubscriptionService(repo, matching)
            val reader = SourceReadService(repo, execute = { error("No Telegram reads") })
            val mobile = BotMobileData(repo, NotificationService(repo, matching), reader,
                OwnerWorkflowService(repo, { _, _, _ -> error("No activation") }),
                RecruiterService(repo, RecruiterSearchPort { error("No public search") }), subscriptions)
            val message = ResearchMessage(11, 7, 2000000000, "Synthetic java", source.title, null, sourceKey = source.key)
            repo.commitLocalMonitoring(state, source, rule, state, listOf(message), matching)
            assertTrue(mobile.matches(123, 7, Long.MAX_VALUE, false).items.isEmpty())
            repo.configureBotContent(123, 7, setOf(source.key), true)
            assertEquals(source.key, mobile.sources(123, 7).single().key)
            assertTrue(mobile.sources(123, 8).isEmpty())
            val item = mobile.matches(123, 7, Long.MAX_VALUE, false).items.single()
            assertNull(mobile.match(123, 8, item.id))
            assertFailsWith<IllegalArgumentException> { mobile.read(123, 8, item.id) }
            mobile.save(123, 7, item.message)
            assertEquals(1, mobile.saved(123, 7, Long.MAX_VALUE).items.size)
            assertTrue(mobile.saved(123, 8, Long.MAX_VALUE).items.isEmpty())
            assertEquals(0, repo.botDeliveryCounts(123).pending) // no historical backfill
            repo.commitLocalMonitoring(state, source, rule, state, listOf(message.copy(id = 12)), matching)
            repo.commitLocalMonitoring(state, source, rule, state, listOf(message.copy(id = 12)), matching)
            assertEquals(1, repo.botDeliveryCounts(123).pending)
            assertEquals(7, repo.nextBotDelivery(123, Long.MAX_VALUE)?.userId)
            assertTrue(repo.botContentPermitted(7, source.key))
            assertFalse(repo.botContentPermitted(8, source.key))
            repo.configureBotContent(123, 7, emptySet(), false)
            assertFalse(repo.botContentPermitted(7, source.key))
            assertTrue(mobile.matches(123, 7, Long.MAX_VALUE, false).items.isEmpty())
            assertTrue(mobile.saved(123, 7, Long.MAX_VALUE).items.isEmpty())
        }
    }
    @Test fun selectedTelegramSearchUsesSavedScopeBoundedCursorAndNoLinkOrDocumentExport() = runBlocking {
        Repositories(Files.createTempDirectory("bot-selected-search").resolve("db")).use { repo ->
            val source=repo.saveSource(TelegramSource(chatId=7,type=SourceType.PRIVATE,title="Synthetic private"))
            repo.configureBot(123,setOf(7,8));repo.saveBotAccess(123,7,"owner","Synthetic",null)
            repo.registerBotRecipient(123,7,7,1);repo.registerBotRecipient(123,8,8,1)
            repo.configureBotContent(123,7,setOf(source.key),false)
            val calls=mutableListOf<TdApi.Function<*>>()
            val reader=SourceReadService(repo,execute={ fn ->
                calls.add(fn)
                when(fn) {
                    is TdApi.GetChat -> TdApi.Chat().apply { id=7;title="Synthetic private";type=TdApi.ChatTypePrivate(7) }
                    is TdApi.GetUser -> TdApi.User().apply { id=7;type=TdApi.UserTypeRegular() }
                    is TdApi.SearchChatMessages -> TdApi.FoundChatMessages().apply {
                        nextFromMessageId=if(fn.fromMessageId==0L) 9 else 0
                        messages=arrayOf(TdApi.Message().apply { id=if(fn.fromMessageId==0L) 10 else 8;chatId=7;date=2000000000
                            content=TdApi.MessageText().apply { text=TdApi.FormattedText("Synthetic Java resume post",emptyArray()) } })
                    }
                    else -> error("Unexpected scoped RPC ${fn.javaClass.simpleName}")
                }
            })
            val match=MatchingService();val mobile=BotMobileData(repo,NotificationService(repo,match),reader,
                OwnerWorkflowService(repo,{_,_,_-> error("No activation")}),RecruiterService(repo,RecruiterSearchPort { error("No public search") }),SubscriptionService(repo,match))
            val first=mobile.search(123,7,source.key,"java","telegram","")
            assertEquals(source.key,first.messages.single().sourceKey)
            assertNull(first.messages.single().attachments)
            assertTrue(first.cursor.isNotBlank())
            val second=mobile.search(123,7,source.key,"java","telegram",first.cursor)
            assertEquals(8,second.messages.single().id)
            assertEquals("",second.cursor)
            assertTrue(calls.filterIsInstance<TdApi.SearchChatMessages>().all { it.chatId==7L && it.limit<=10 })
            assertTrue(calls.none { it is TdApi.GetMessageLink || it is TdApi.DownloadFile })
            val count=calls.size
            assertFailsWith<IllegalArgumentException> { mobile.search(123,8,source.key,"java","telegram","") }
            assertEquals(count,calls.size)
        }
    }

    @Test fun queuedOwnerNotificationsPauseBeforeConsentWithoutBlockingMenuReplies() {
        Repositories(Files.createTempDirectory("bot-consent-queue").resolve("db")).use { repo ->
            repo.saveChannel(MonitoredChannel(-1001,"synthetic_channel","Synthetic channel"))
            val source=repo.sources().single()
            repo.configureBot(123,setOf(7));repo.saveBotAccess(123,7,"owner","Synthetic",null)
            repo.registerBotRecipient(123,7,7,1)
            repo.enqueueBot(123,"match:old",7,7,BotPayload("Synthetic queued match",channelId=-1001,messageId=1))
            repo.enqueueBot(123,"update:menu",7,7,BotPayload("Synthetic menu reply"))
            repo.configureBotContent(123,7,emptySet(),false)
            val reply=repo.nextBotDelivery(123,Long.MAX_VALUE)!!
            assertEquals("Synthetic menu reply",reply.payload.text)
            assertEquals(2,repo.botDeliveryCounts(123).pending)
            repo.confirmBotDelivery(reply.id,19)
            assertNull(repo.nextBotDelivery(123,Long.MAX_VALUE))
            assertEquals(1,repo.botDeliveryCounts(123).pending)
            repo.configureBotContent(123,7,setOf(source.key),true)
            val queued=repo.nextBotDelivery(123,Long.MAX_VALUE)!!
            assertEquals("match:old",queued.eventKey)
            assertTrue(repo.botOwnerNotificationPermitted(7,queued.payload))
        }
    }

    @Test fun activeRuleWithPausedLocalScopesCanActuallyResumeTracking(): Unit = runBlocking {
        Repositories(Files.createTempDirectory("bot-paused-scope").resolve("db")).use { repo ->
            val source=repo.saveSource(TelegramSource(chatId=7,type=SourceType.PRIVATE,title="Synthetic private"))
            val rule=repo.saveTemplate(SearchTemplate(name="Java",required=listOf("java"),telegramQuery="java",sourceMode="chats",sourceKeys=listOf(source.key),active=true,subscribed=true))
            repo.configureLocalSubscription(source,rule,null,false)
            repo.configureBot(123,setOf(7));repo.saveBotAccess(123,7,"owner","Synthetic",null)
            repo.registerBotRecipient(123,7,7,1);repo.configureBotContent(123,7,setOf(source.key),false)
            val matching=MatchingService()
            val mobile=BotMobileData(repo,NotificationService(repo,matching),SourceReadService(repo,execute={error("No RPC")}),
                OwnerWorkflowService(repo,{_,_,_->SourceMessagePage(emptyList())}),RecruiterService(repo,RecruiterSearchPort { error("No public search") }),SubscriptionService(repo,matching))
            assertEquals(BotMobileData.TrackingState.STOPPED,mobile.trackingState(rule))
            mobile.setTracking(123,7,rule.id,true)
            assertEquals(BotMobileData.TrackingState.ACTIVE,mobile.trackingState(rule))
            assertTrue(repo.localSubscriptions().single().enabled)
            val current=repo.localSubscriptions().single()
            mobile.setTracking(123,7,rule.id,true)
            assertEquals(current,repo.localSubscriptions().single())
        }
    }

}
