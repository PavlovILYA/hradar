package dev.radar.bot

import dev.radar.research.*
import dev.radar.sources.*
import kotlinx.coroutines.*
import java.nio.file.Files
import kotlin.test.*

class BotMenuTest {
    private class Fixture : AutoCloseable {
        val repo = Repositories(Files.createTempDirectory("bot-menu").resolve("db"))
        val matching = MatchingService()
        val subscriptions = SubscriptionService(repo, matching)
        val source = repo.saveSource(TelegramSource(chatId = 7, type = SourceType.PRIVATE, title = "Synthetic selected chat"))
        val mobile = BotMobileData(repo, NotificationService(repo, matching), SourceReadService(repo, execute = { error("No Telegram RPC") }),
            OwnerWorkflowService(repo, { _, _, _ -> SourceMessagePage(emptyList()) }),
            RecruiterService(repo, RecruiterSearchPort { error("No public search") }), subscriptions)
        val menu = BotMenuService(repo, mobile)
        init {
            repo.configureBot(123, setOf(7,8)); repo.saveBotAccess(123,7,"owner","Synthetic",null)
            repo.saveBotAccess(123,8,"guest","Synthetic guest",null)
            repo.registerBotRecipient(123,7,7,System.currentTimeMillis()); repo.registerBotRecipient(123,8,8,System.currentTimeMillis())
            repo.configureBotContent(123,7,setOf(source.key),true)
        }
        suspend fun start(user:Long=7): BotPayload {
            val result = menu.prepare(123,user,"/start",null)!!
            val payload = menu.apply(123,user,result)!!
            repo.confirmBotMenuDelivery(123,user,result.state.nonce,19,System.currentTimeMillis())
            return payload
        }
        override fun close() { repo.close() }
    }
    @Test fun startHasRealSectionsAndCallbackReplacesSameMenu() = runBlocking {
        Fixture().use { f ->
            val home = f.start()
            val button = home.buttons.flatten().first { it.text == "Поиск" }
            val callback = BotCallback("test",7,BotChat(7,"private"),button.callback,messageId=19)
            val next = f.menu.prepare(123,7,null,callback)!!
            val payload = f.menu.apply(123,7,next)!!
            assertEquals(19,payload.editMessageId)
            assertContains(payload.text,"Введите")
            assertNotEquals(home.menuNonce,payload.menuNonce)
            assertNull(f.menu.apply(123,7,f.menu.prepare(123,7,null,callback)!!))
            assertTrue(payload.buttons.flatten().any { it.text == "Отмена" })
        }
    }
    @Test fun wrongMessageAndGuestCannotUseOwnerMenuOrGuessPublication() = runBlocking {
        Fixture().use { f ->
            val home=f.start()
            val callback=home.buttons.flatten().first().callback
            assertNull(f.menu.apply(123,7,f.menu.prepare(123,7,null,BotCallback("bad",7,BotChat(7,"private"),callback,messageId=20))!!))
            assertNull(f.menu.apply(123,8,f.menu.prepare(123,8,null,BotCallback("bad",8,BotChat(8,"private"),callback,messageId=19))!!))
            assertNull(f.menu.apply(123,8,f.menu.prepare(123,8,null,BotCallback("guess",8,BotChat(8,"private"),"i:open:missing",messageId=99))!!))
        }
    }
    @Test fun startResetsInputAndOldKeysAfterReopenRemainInvalid() = runBlocking {
        Fixture().use { f ->
            val home=f.start();val search=home.buttons.flatten().first { it.text=="Поиск" }.callback
            f.menu.apply(123,7,f.menu.prepare(123,7,null,BotCallback("search",7,BotChat(7,"private"),search,messageId=19))!!)
            val prompt=f.repo.workspace(123,7,System.currentTimeMillis())!!
            assertEquals("query",prompt.step)
            val replacement=f.start()
            assertEquals(19,replacement.editMessageId)
            assertNull(f.menu.apply(123,7,f.menu.prepare(123,7,null,BotCallback("old",7,BotChat(7,"private"),search,messageId=19))!!))
            assertEquals("home",f.repo.workspace(123,7,System.currentTimeMillis())!!.step)
        }
    }
    @Test fun archiveSearchRunsOutsidePollingAndCancelPreventsLateResults() = runBlocking {
        Fixture().use { f ->
            val home = f.start()
            suspend fun click(payload: BotPayload, label: String): Pair<MenuTransition,BotPayload> {
                val button=payload.buttons.flatten().first { it.text==label }
                val transition=f.menu.prepare(123,7,null,BotCallback(label,7,BotChat(7,"private"),button.callback,messageId=19))!!
                return transition to f.menu.apply(123,7,transition)!!
            }
            val prompt=click(home,"Поиск").second
            assertContains(prompt.text,"Введите")
            val mode=f.menu.apply(123,7,f.menu.prepare(123,7,"java",null)!!)!!
            val sources=click(mode,"Локальный архив").second
            val pending=click(sources,"Synthetic selected chat")
            class Queue : CoroutineDispatcher() {
                val actions=java.util.ArrayDeque<Runnable>()
                override fun dispatch(context:kotlin.coroutines.CoroutineContext, block:Runnable) { actions.add(block) }
                fun run() { while(actions.isNotEmpty()) actions.removeFirst().run() }
            }
            val queue=Queue();val scope=CoroutineScope(SupervisorJob()+queue)
            f.menu.schedule(123,7,pending.first,scope)
            click(pending.second,"Отмена")
            queue.run()
            assertEquals("home",f.repo.workspace(123,7,System.currentTimeMillis())!!.step)
            assertEquals(0,f.repo.botDeliveryCounts(123).pending)
            scope.cancel();queue.run()
            // Same bounded request can finish normally on another attempt.
            val again=click(f.start(),"Поиск").second
            assertContains(again.text,"Введите")
            val modes=f.menu.apply(123,7,f.menu.prepare(123,7,"java",null)!!)!!
            val sourceList=click(modes,"Локальный архив").second
            val work=click(sourceList,"Synthetic selected chat")
            val active=CoroutineScope(SupervisorJob()+Dispatchers.Default)
            f.menu.schedule(123,7,work.first,active)
            withTimeout(3000) { while(f.repo.workspace(123,7,System.currentTimeMillis())?.step!="results") delay(10) }
            assertEquals(1,f.repo.botDeliveryCounts(123).pending)
            active.coroutineContext[Job]!!.cancelAndJoin()
        }
    }
    @Test fun grantRevocationAndProtectedSourceInvalidatePreparedMenu() = runBlocking {
        Fixture().use { f ->
            val home=f.start()
            assertTrue(f.repo.botMenuCurrent(123,7,home.menuNonce!!,System.currentTimeMillis()))
            f.repo.configureBotContent(123,7,emptySet(),false)
            assertFalse(f.repo.botMenuCurrent(123,7,home.menuNonce,System.currentTimeMillis()))
            val reconnected=f.start()
            assertEquals(19,reconnected.editMessageId)
            f.repo.configureBotContent(123,7,setOf(f.source.key),true)
            val current=f.start()
            f.repo.refreshSource(f.source.key,f.source.copy(protectedContent=true))
            assertFalse(f.repo.botMenuCurrent(123,7,current.menuNonce!!,System.currentTimeMillis()))
        }
    }

    @Test fun inboxActionsShareReadStateAndOwnerBookmarksAndRejectReplay() = runBlocking {
        Fixture().use { f ->
            val template=f.repo.saveTemplate(SearchTemplate(name="Java",required=listOf("java"),telegramQuery="java"))
            val sub=f.repo.configureLocalSubscription(f.source,template,null,true,10,1)
            f.repo.commitLocalMonitoring(sub,f.source,template,sub,listOf(ResearchMessage(11,7,2000000000,"Synthetic java",f.source.title,null,sourceKey=f.source.key)),f.matching)
            suspend fun click(payload:BotPayload,label:String):BotPayload {
                val b=payload.buttons.flatten().first { it.text.contains(label) }
                return f.menu.apply(123,7,f.menu.prepare(123,7,null,BotCallback(label,7,BotChat(7,"private"),b.callback,messageId=19))!!)!!
            }
            val list=click(f.start(),"Совпадения")
            val details=click(list,"Java")
            val read=click(details,"Отметить прочитанным")
            assertEquals(0,NotificationService(f.repo,f.matching).summary().unread)
            val saveButton=read.buttons.flatten().first { it.text=="Сохранить" }
            click(read,"Сохранить")
            assertEquals(1,f.repo.ownerBookmarks(10,Long.MAX_VALUE).items.size)
            assertNull(f.menu.apply(123,7,f.menu.prepare(123,7,null,BotCallback("duplicate",7,BotChat(7,"private"),saveButton.callback,messageId=19))!!))
            assertEquals(1,f.repo.ownerBookmarks(10,Long.MAX_VALUE).items.size)
        }
    }
    @Test fun trackingConfirmationUsesSharedRulesAndIdempotentActivation() = runBlocking {
        Fixture().use { f ->
            val template=f.repo.saveTemplate(SearchTemplate(name="Java",required=listOf("java"),telegramQuery="java",sourceMode="chats",sourceKeys=listOf(f.source.key),active=false,subscribed=true))
            f.repo.configureLocalSubscription(f.source,template,null,false,10,1)
            suspend fun click(payload:BotPayload,label:String):Pair<MenuTransition,BotPayload> {
                val b=payload.buttons.flatten().first { it.text.contains(label) }
                val t=f.menu.prepare(123,7,null,BotCallback(label,7,BotChat(7,"private"),b.callback,messageId=19))!!
                return t to f.menu.apply(123,7,t)!!
            }
            val list=click(f.start(),"Сохранённые поиски").second
            val details=click(list,"Java").second
            val confirmation=click(details,"Следить за новыми").second
            assertFalse(f.repo.template(template.id)!!.active)
            val accepted=click(confirmation,"Подтвердить")
            val scope=CoroutineScope(SupervisorJob()+Dispatchers.Default)
            f.menu.schedule(123,7,accepted.first,scope)
            withTimeout(3000) { while(f.repo.workspace(123,7,System.currentTimeMillis())?.step=="working") delay(10) }
            assertEquals("template",f.repo.workspace(123,7,System.currentTimeMillis())!!.step)
            assertTrue(f.repo.template(template.id)!!.active)
            val current=f.repo.localSubscriptions().single()
            f.mobile.setTracking(123,7,template.id,true)
            assertEquals(current,f.repo.localSubscriptions().single())
            assertFailsWith<IllegalArgumentException> { f.mobile.setTracking(123,8,template.id,false) }
            scope.coroutineContext[Job]!!.cancelAndJoin()
        }
    }

    @Test fun pollingStartAndInlineNavigationUseOneMenuAndIgnoreUnknownSender() = runBlocking {
        Fixture().use { f ->
            f.repo.stopBotRecipient(123,7)
            var updates=emptyList<BotUpdate>();val sent=mutableListOf<BotPayload>();val answers=mutableListOf<String>()
            var clock=System.currentTimeMillis()
            val api=object:BotGateway {
                override suspend fun identity()=BotIdentity(123,"synthetic_bot")
                override suspend fun updates(offset:Long)=updates
                override suspend fun send(chatId:Long,payload:BotPayload):Long { sent.add(payload);return payload.editMessageId ?: 100L }
                override suspend fun answerCallback(id:String,text:String) { answers.add(id) }
            }
            BotService(BotConfig.managed("123:synthetic",setOf(7,8),true),f.repo,f.subscriptions,{"ready"},
                gatewayFactory={api},now={clock},menu=f.menu).use { service ->
                updates=listOf(BotUpdate(1,message=BotMessage(9,BotChat(9,"private"),"/start")))
                service.pollOnce();service.deliverOnce();assertTrue(sent.isEmpty())
                updates=listOf(BotUpdate(2,message=BotMessage(7,BotChat(7,"private"),"/start")))
                service.pollOnce();service.deliverOnce()
                val home=sent.single();assertTrue(home.buttons.flatten().any { it.text=="Поиск" })
                assertEquals(100L,f.repo.botMenuMessageId(123,7))
                val search=home.buttons.flatten().first { it.text=="Поиск" }.callback
                updates=listOf(BotUpdate(3,callback=BotCallback("search",7,BotChat(7,"private"),search,messageId=100)))
                clock+=2000;service.pollOnce();service.deliverOnce()
                assertEquals(2,sent.size);assertEquals(100L,sent.last().editMessageId)
                assertContains(sent.last().text,"Введите")
                service.pollOnce();clock+=2000;service.deliverOnce();assertEquals(2,sent.size)
                updates=listOf(BotUpdate(4,callback=BotCallback("guest",8,BotChat(8,"private"),search,messageId=100)))
                service.pollOnce();service.deliverOnce();assertEquals(2,sent.size)
                assertTrue("search" in answers)
            }
        }
    }

    @Test fun cachedOwnerResultsCannotBeRenderedAfterSourceBecomesProtected() = runBlocking {
        Fixture().use { f ->
            val state=BotWorkspace("old-owner","menu",step="result",menuMessageId=19,menuOwner=true,
                menuScopeKeys=listOf(f.source.key),messages=listOf(ResearchMessage(11,7,2000000000,"SYNTHETIC_FORBIDDEN_OWNER",f.source.title,null,sourceKey=f.source.key)))
            f.repo.saveWorkspace(123,7,state,System.currentTimeMillis())
            f.repo.refreshSource(f.source.key,f.source.copy(protectedContent=true))
            val transition=f.menu.prepare(123,7,null,BotCallback("old",7,BotChat(7,"private"),"m:old-owner:results",messageId=19))!!
            assertNull(f.menu.apply(123,7,transition))
        }
    }
    @Test fun cachedGuestCardCannotBeExportedAfterPublicSourceIsRemoved() = runBlocking {
        Fixture().use { f ->
            f.repo.saveChannel(MonitoredChannel(-1001,"synthetic_channel","Synthetic channel"))
            val source=f.mobile.sources(123,8).single()
            val state=BotWorkspace("old-guest","menu",step="results",menuMessageId=19,menuOwner=false,
                menuScopeKeys=listOf(source.key),messages=listOf(ResearchMessage(11,-1001,2000000000,"SYNTHETIC_FORBIDDEN_GUEST",source.title,source.username,sourceKey=source.key)))
            f.repo.saveWorkspace(123,8,state,System.currentTimeMillis())
            f.repo.deleteChannel(-1001)
            val transition=f.menu.prepare(123,8,null,BotCallback("old",8,BotChat(8,"private"),"m:old-guest:result:0",messageId=19))!!
            assertNull(f.menu.apply(123,8,transition))
        }
    }

    @Test fun cachedStatusResetDoesNotCarryFormerPrivateMessagesIntoNewScope() = runBlocking {
        Fixture().use { f ->
            val state=BotWorkspace("old-owner","menu",step="result",menuMessageId=19,menuOwner=true,
                menuScopeKeys=listOf(f.source.key),messages=listOf(ResearchMessage(11,7,2000000000,"SYNTHETIC_OLD_SCOPE",f.source.title,null,sourceKey=f.source.key)))
            f.repo.saveWorkspace(123,7,state,System.currentTimeMillis())
            f.repo.refreshSource(f.source.key,f.source.copy(protectedContent=true))
            val reset=f.menu.apply(123,7,f.menu.prepare(123,7,"/status",null)!!)!!
            assertFalse(reset.text.contains("SYNTHETIC_OLD_SCOPE"))
            val result=f.menu.prepare(123,7,null,BotCallback("forged",7,BotChat(7,"private"),"m:${reset.menuNonce}:results",messageId=19))!!
            val payload=f.menu.apply(123,7,result)
            assertFalse(payload?.text.orEmpty().contains("SYNTHETIC_OLD_SCOPE"))
            assertTrue(f.repo.workspace(123,7,System.currentTimeMillis())!!.messages.isEmpty())
        }
    }

}
