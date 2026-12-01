package dev.radar.bot

import dev.radar.research.*
import dev.radar.telegram.TelegramRequestException
import kotlinx.coroutines.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

internal data class MenuTransition(
    val state: BotWorkspace, val payload: BotPayload?, val previousNonce: String?,
    val scopes: Set<String>, val readId: String? = null, val saved: ResearchMessage? = null,
    val work: String? = null,
)

/** Presentation state only. Business reads/mutations remain in actor-scoped shared services. */
class BotMenuService(private val repo: Repositories, private val data: BotMobileData,
    private val now: () -> Long = System::currentTimeMillis) {
    private val jobs = mutableMapOf<Pair<Long,Long>, Job>()
    private fun nonce() = UUID.randomUUID().toString().replace("-", "").take(12)
    private fun button(label: String, action: String) = BotButton(label, action)
    private fun nav(back: String = "home") = listOf(listOf(button("Назад", back), button("Главное меню", "home")))
    private fun ignored(old: BotWorkspace?, scopes: Set<String>) = MenuTransition(old ?: BotWorkspace(nonce(),"menu"),null,old?.nonce,scopes)
    private fun finish(old: BotWorkspace?, state: BotWorkspace, scopes: Set<String>, text: String,
        rows: List<List<BotButton>> = emptyList(), source: String? = null, read: String? = null,
        saved: ResearchMessage? = null, work: String? = null): MenuTransition {
        val next=state.copy(nonce=nonce(),kind="menu",menuMessageId=state.menuMessageId ?: old?.menuMessageId)
        val buttons=rows.map { row -> row.map { b -> if(b.url!=null) b else b.copy(callback="m:${next.nonce}:${b.callback}") } }
        require(buttons.flatten().all { it.url!=null || it.callback.toByteArray().size<=64 })
        return MenuTransition(next,BotPayload(text.take(3400),buttons,editMessageId=next.menuMessageId,menuNonce=next.nonce,sourceKey=source),old?.nonce,scopes,read,saved,work)
    }
    internal suspend fun prepare(bot:Long,user:Long,raw:String?,callback:BotCallback?):MenuTransition? {
        val old=repo.workspace(bot,user,now())
        val scopes=data.sources(bot,user).map { it.key }.toSet()
        // A scope/role change invalidates both callbacks and every cached publication.
        val reusable = old?.kind=="menu" && repo.botMenuCurrent(bot,user,old.nonce,now())
        var state=old?.takeIf { reusable } ?: BotWorkspace(nonce(),"menu",step="home",
            menuMessageId=old?.menuMessageId ?: repo.botMenuMessageId(bot,user))
        var action=""
        var argument=""
        if(callback!=null) {
            val parts=callback.data.orEmpty().split(':',limit=4)
            if(parts.firstOrNull() in setOf("publish","reject","review")) return null // Separate explicit MCP approval flow.
            if(parts.firstOrNull() in setOf("match","read")) {
                action="notice"; argument="${if(parts[0]=="read") "read" else "open"}:${parts.getOrNull(1).orEmpty()}"
            } else if(parts.firstOrNull()=="i") {
                action=if(parts.getOrNull(1)=="home") "home" else "notice"
                argument=parts.drop(1).joinToString(":")
            } else {
                if(parts.size !in 3..4 || parts[0]!="m" || !reusable || old==null || parts[1]!=old.nonce ||
                    old.menuMessageId==null || callback.messageId!=old.menuMessageId) return ignored(old,scopes)
                action=parts[2]; argument=parts.getOrNull(3).orEmpty()
            }
        } else if(raw?.startsWith('/')==true) {
            val command=raw.substringBefore(' ').substringBefore('\n').substringBefore('@')
            action=when(command) {
                "/start","/help","/menu","/cancel" -> "home"
                "/matches","/digest" -> "matches"
                "/find" -> "search"
                "/saved" -> "saved"
                "/subscriptions","/watch","/pause","/resume" -> "templates"
                "/status" -> "status"
                else -> return null
            }
            if(command=="/find") argument=raw.substringAfter(' ',"").trim()
        } else if(raw!=null) {
            if(old?.kind!="menu") return null
            if(state.step!="query") return finish(old,state,scopes,"Выберите действие кнопками меню. Для поиска сначала нажмите «Поиск».",nav())
            if(raw.trim().length !in 1..256) return finish(old,state,scopes,"Введите слово или фразу: от 1 до 256 символов.",listOf(listOf(button("Отмена","home"))))
            state=state.copy(query=raw.trim(),step="mode",pages=0,cursor="",messages=emptyList())
            action="mode"
        } else return null
        try {
            when(action) {
                "home" -> return home(bot,user,old,scopes)
                "overview" -> {
                    val inbox=data.matches(bot,user,Long.MAX_VALUE,false); val rules=data.templates(bot,user)
                    return finish(old,state.copy(step="overview"),scopes,"Обзор разрешённых данных\nНепрочитанных совпадений: ${inbox.unread}\nСохранённых поисков: ${rules.size}\nСледят за новыми: ${data.trackingStates(rules).values.count { it == BotMobileData.TrackingState.ACTIVE }}\nДоступных областей: ${scopes.size}",listOf(listOf(button("Обновить","overview")))+nav())
                }
                "status" -> return finish(old,state.copy(step="status"),scopes,"hradar · мобильное рабочее пространство\n${if(data.isOwner(bot,user)) "Владелец активного профиля" else "Приглашённый пользователь: публичные разрешённые источники"}\nДоступных областей: ${scopes.size}\nРазрешения и доставка настраиваются в hradar → Telegram Bot. Пока hradar остановлен, бот и мониторинг не работают. Файлы документов через бота не передаются.",nav())
                "matches","unread" -> {
                    state=state.copy(step="matches",mode=if(action=="unread") "unread" else "all",cursor="",menuBack=emptyList())
                    return matches(bot,user,old,state,scopes)
                }
                "match" -> {
                    val id=state.menuRefs.getOrNull(argument.toIntOrNull() ?: -1) ?: return ignored(old,scopes)
                    return match(bot,user,old,state.copy(name=id,step="match"),scopes)
                }
                "notice" -> {
                    val p=argument.split(':',limit=2); val id=p.getOrNull(1) ?: return ignored(old,scopes)
                    if(data.match(bot,user,id)==null) return ignored(old,scopes)
                    return match(bot,user,old,state.copy(name=id,step="match"),scopes,p[0])
                }
                "read","saveMatch" -> { require(state.step=="match"); return match(bot,user,old,state,scopes,if(action=="read") "read" else "save") }
                "saved" -> return saved(bot,user,old,state.copy(step="saved",cursor="",menuBack=emptyList()),scopes)
                "savedCard" -> {
                    val index=argument.toIntOrNull() ?: -1; require(state.step=="saved" && index in state.messages.indices)
                    return card(bot,user,old,state.copy(step="savedCard",index=index),scopes)
                }
                "templates" -> return templates(bot,user,old,state.copy(step="templates",menuPage=0),scopes)
                "template" -> {
                    val id=state.menuRefs.getOrNull(argument.toIntOrNull() ?: -1) ?: return ignored(old,scopes)
                    return template(bot,user,old,state.copy(step="template",name=id),scopes)
                }
                "tracking" -> {
                    require(data.isOwner(bot,user) && state.step=="template")
                    val t=data.templates(bot,user).firstOrNull { it.id==state.name } ?: return ignored(old,scopes)
                    return finish(old,state.copy(step="confirm",mode=if(data.trackingState(t) == BotMobileData.TrackingState.ACTIVE) "off" else "on"),scopes,"${if(data.trackingState(t) == BotMobileData.TrackingState.ACTIVE) "Остановить" else "Включить"} отслеживание «${t.name.take(100)}»? Изменение общее с веб-интерфейсом hradar.",listOf(listOf(button("Подтвердить","confirm")),listOf(button("Отмена","templateBack")))+nav())
                }
                "confirm" -> {
                    require(data.isOwner(bot,user) && state.step=="confirm")
                    return finish(old,state.copy(step="working"),scopes,"Изменяем отслеживание…",listOf(listOf(button("Отмена","home"))),work="tracking")
                }
                "templateBack" -> return template(bot,user,old,state.copy(step="template"),scopes)
                "search" -> {
                    state=state.copy(step="query",query="",cursor="",pages=0,messages=emptyList())
                    if(argument.isNotBlank()) { require(argument.length<=256); state=state.copy(step="mode",query=argument); return modes(old,state,scopes) }
                    return finish(old,state,scopes,"Введите слово или фразу для поиска (до 256 символов). Будем искать только в выбранной разрешённой области.",listOf(listOf(button("Отмена","home"))))
                }
                "mode" -> return modes(old,state,scopes)
                "telegram","archive" -> { require(state.step=="mode"); return sources(bot,user,old,state.copy(step="sources",mode=action,menuPage=0),scopes) }
                "source" -> {
                    require(state.step=="sources")
                    val key=state.menuRefs.getOrNull(argument.toIntOrNull() ?: -1) ?: return ignored(old,scopes)
                    return finish(old,state.copy(step="working",selectedKey=key,pages=0,cursor=""),scopes,"Ищем в выбранной области…",listOf(listOf(button("Отмена","home"))),source=key,work="search")
                }
                "more" -> {
                    require(state.step=="results" && state.cursor.isNotEmpty() && state.pages<5)
                    return finish(old,state.copy(step="working"),scopes,"Продолжаем поиск…",listOf(listOf(button("Отмена","home"))),source=state.selectedKey,work="search")
                }
                "retry" -> {
                    require(state.selectedKey!=null)
                    if (state.retryAt>now()) return finish(old,state,scopes,"Повторите через ${(state.retryAt-now()+999)/1000} сек.",listOf(listOf(button("Повторить","retry")))+nav())
                    return finish(old,state.copy(step="working"),scopes,"Повторяем поиск…",listOf(listOf(button("Отмена","home"))),source=state.selectedKey,work="search")
                }
                "result" -> {
                    val index=argument.toIntOrNull() ?: -1; require(state.step=="results" && index in state.messages.indices)
                    return card(bot,user,old,state.copy(step="result",index=index),scopes)
                }
                "saveCard" -> { require(state.step in setOf("result","savedCard")); return card(bot,user,old,state,scopes,true) }
                "results" -> return results(bot,user,old,state.copy(step="results"),scopes)
                "nextPage","previousPage" -> {
                    require(state.step in setOf("matches","saved"))
                    if(action=="nextPage") { require(state.menuNext.isNotEmpty() && state.menuBack.size<100);state=state.copy(menuBack=state.menuBack+state.cursor,cursor=state.menuNext) }
                    else { require(state.menuBack.isNotEmpty());state=state.copy(cursor=state.menuBack.last(),menuBack=state.menuBack.dropLast(1)) }
                    return if(state.step=="matches") matches(bot,user,old,state,scopes) else saved(bot,user,old,state,scopes)
                }
                "page" -> {
                    val delta=argument.toIntOrNull() ?: 0;require(delta in setOf(-1,1));val page=(state.menuPage+delta).coerceIn(0,100)
                    return if(state.step=="sources") sources(bot,user,old,state.copy(menuPage=page),scopes) else if(state.step=="templates") templates(bot,user,old,state.copy(menuPage=page),scopes) else ignored(old,scopes)
                }
            }
        } catch(ex:CancellationException) { throw ex }
        catch(_:Exception) { return finish(old,state.copy(step="home"),scopes,"Действие недоступно: данные или разрешения изменились. Обновите меню.",nav()) }
        return ignored(old,scopes)
    }
    private fun home(bot:Long,user:Long,old:BotWorkspace?,scopes:Set<String>) = finish(old,BotWorkspace(nonce(),"menu",step="home",menuMessageId=old?.menuMessageId ?: repo.botMenuMessageId(bot,user)),scopes,
        "hradar · главное меню\nВыберите действие. Доступны только разрешённые области активного профиля.${if(scopes.isEmpty()) "\nВладелец: разрешите области в hradar → Telegram Bot, чтобы видеть свои совпадения и искать публикации." else ""}",
        listOf(listOf(button("Обзор","overview"),button("Совпадения","matches")),listOf(button("Поиск","search"),button("Сохранённые поиски","templates")),listOf(button("Сохранённые публикации","saved")),listOf(button("Настройки и состояние","status"))))
    private fun modes(old:BotWorkspace?,s:BotWorkspace,scopes:Set<String>) = finish(old,s.copy(step="mode"),scopes,"Запрос: ${s.query}\nГде искать? Документы не индексируются и не передаются через бота.",listOf(listOf(button("Сообщения Telegram","telegram")),listOf(button("Локальный архив","archive")))+nav())
    private fun pageButtons(page:Int,hasMore:Boolean)= listOf(buildList { if(page>0)add(button("← Ранее","page:-1"));if(hasMore)add(button("Далее →","page:1")) }).filter { it.isNotEmpty() }
    private fun sources(bot:Long,user:Long,old:BotWorkspace?,s:BotWorkspace,scopes:Set<String>):MenuTransition {
        val all=data.sources(bot,user);val page=all.drop(s.menuPage*8).take(8)
        val rows=page.mapIndexed { i,v -> listOf(button(v.title.take(30)+v.scopeTitle?.let { " · ${it.take(25)}" }.orEmpty(),"source:$i")) }
        return finish(old,s.copy(menuRefs=page.map { it.key }),scopes,if(all.isEmpty()) "Нет разрешённых сохранённых областей. Настройте доступ в hradar → Telegram Bot." else "${if(s.mode=="archive") "Локальный архив: только ранее сохранённая история" else "Сообщения Telegram: выбранная область"}\nВыберите чат или тему для запроса «${s.query}».",rows+pageButtons(s.menuPage,(s.menuPage+1)*8<all.size)+nav("mode"))
    }
    private fun cursorButtons(s:BotWorkspace)=listOf(buildList { if(s.menuBack.isNotEmpty())add(button("← Новее","previousPage"));if(s.menuNext.isNotEmpty())add(button("Ранее →","nextPage")) }).filter { it.isNotEmpty() }
    private fun matches(bot:Long,user:Long,old:BotWorkspace?,s:BotWorkspace,scopes:Set<String>):MenuTransition {
        val p=data.matches(bot,user,s.cursor.toLongOrNull() ?: Long.MAX_VALUE,s.mode=="unread")
        val n=s.copy(menuRefs=p.items.map { it.id },menuNext=p.cursor?.toString().orEmpty())
        return finish(old,n,scopes,"${if(s.mode=="unread") "Непрочитанные" else "Последние"} совпадения · непрочитанных: ${p.unread}\n${if(p.items.isEmpty()) "Пока нет доступных совпадений." else "Выберите публикацию."}",p.items.mapIndexed { i,v -> listOf(button("${if(v.read) "✓" else "●"} ${v.templateName.take(28)} · ${v.message.title.take(25)}","match:$i")) }+cursorButtons(n)+listOf(listOf(button("Все","matches"),button("Непрочитанные","unread")),listOf(button("Обновить",if(s.mode=="unread") "unread" else "matches")))+nav())
    }
    private fun text(m:ResearchMessage)="${m.title.take(120)}${m.scopeTitle?.let { " · ${it.take(80)}" }.orEmpty()}\n${DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm").withZone(ZoneId.systemDefault()).format(Instant.ofEpochSecond(m.date.toLong()))}\n\n${m.text?.take(2600) ?: "Публикация без текста"}"
    private fun original(m:ResearchMessage)=verifiedTelegramLink(m.link)?.let { listOf(listOf(BotButton("Открыть в Telegram",url=it))) }.orEmpty()
    private fun match(bot:Long,user:Long,old:BotWorkspace?,s:BotWorkspace,scopes:Set<String>,operation:String="open"):MenuTransition {
        val item=data.match(bot,user,s.name) ?: return finish(old,s,scopes,"Совпадение больше недоступно.",nav("matches"))
        val read=operation=="read" && data.isOwner(bot,user);val save=operation=="save"
        val rows=buildList { if(data.isOwner(bot,user) && !item.read && !read)add(button("Отметить прочитанным","read"));if(!save)add(button("Сохранить","saveMatch")) }
        return finish(old,s,scopes,text(item.message)+(if(read || item.read) "\n\nПрочитано" else "")+(if(save) "\nСохранено" else ""),listOf(rows).filter { it.isNotEmpty() }+original(item.message)+nav("matches"),item.message.sourceKey,item.id.takeIf { read },item.message.takeIf { save })
    }
    private fun saved(bot:Long,user:Long,old:BotWorkspace?,s:BotWorkspace,scopes:Set<String>):MenuTransition {
        val p=data.saved(bot,user,s.cursor.toLongOrNull() ?: Long.MAX_VALUE);val n=s.copy(messages=p.items.map { it.message },menuNext=p.nextCursor?.toString().orEmpty())
        return finish(old,n,scopes,if(p.items.isEmpty()) "Сохранённых публикаций пока нет." else "Сохранённые публикации",p.items.mapIndexed { i,v -> listOf(button(v.message.title.take(55),"savedCard:$i")) }+cursorButtons(n)+nav())
    }
    private fun card(bot:Long,user:Long,old:BotWorkspace?,s:BotWorkspace,scopes:Set<String>,save:Boolean=false):MenuTransition {
        val m=s.messages.getOrNull(s.index) ?: return ignored(old,scopes)
        require(data.canView(bot,user,m)) { "Публикация недоступна" }
        return finish(old,s,scopes,text(m)+(if(save) "\n\nСохранено" else ""),(if(!save && s.step!="savedCard") listOf(listOf(button("Сохранить","saveCard"))) else emptyList())+original(m)+nav(if(s.step=="savedCard") "saved" else "results"),m.sourceKey,saved=m.takeIf { save })
    }
    private fun templates(bot:Long,user:Long,old:BotWorkspace?,s:BotWorkspace,scopes:Set<String>):MenuTransition {
        val all=data.templates(bot,user);val p=all.drop(s.menuPage*8).take(8);val states=data.trackingStates(p)
        return finish(old,s.copy(menuRefs=p.map { it.id }),scopes,if(all.isEmpty()) "Нет сохранённых поисков в разрешённых областях. Создайте поиск в hradar." else "Сохранённые поиски · ${all.size}",p.mapIndexed { i,t -> listOf(button("${states.getValue(t.id).marker} ${t.name.take(50)}","template:$i")) }+pageButtons(s.menuPage,(s.menuPage+1)*8<all.size)+nav())
    }
    private fun template(bot:Long,user:Long,old:BotWorkspace?,s:BotWorkspace,scopes:Set<String>):MenuTransition {
        val t=data.templates(bot,user).firstOrNull { it.id==s.name } ?: return ignored(old,scopes)
        return finish(old,s.copy(step="template"),scopes,"${t.name.take(100)}\nЗапрос: ${t.telegramQuery.take(300)}\nAND: ${t.required.joinToString(", ").take(250).ifBlank { "—" }}\nOR: ${t.any.joinToString(", ").take(250).ifBlank { "—" }}\nNOT: ${t.excluded.joinToString(", ").take(250).ifBlank { "—" }}\nОтслеживание: ${data.trackingState(t).label}",(if(data.isOwner(bot,user)) listOf(listOf(button(if(data.trackingState(t) == BotMobileData.TrackingState.ACTIVE) "Остановить отслеживание" else "Следить за новыми","tracking"))) else emptyList())+nav("templates"))
    }
    private fun results(bot:Long,user:Long,old:BotWorkspace?,s:BotWorkspace,scopes:Set<String>):MenuTransition {
        require(s.messages.all { data.canView(bot,user,it) }) { "Доступ к публикациям изменился" }
        return finish(old,s,scopes,"${if(s.mode=="archive") "Локальный архив" else "Сообщения Telegram"} · «${s.query}»\nНайдено на странице: ${s.messages.size}\n${s.notice.orEmpty()}",s.messages.mapIndexed { i,m -> listOf(button("${m.title.take(25)} · ${m.text?.take(30).orEmpty()}","result:$i")) }+(if(s.cursor.isNotEmpty() && s.pages<5) listOf(listOf(button("Продолжить поиск","more"))) else emptyList())+nav("search"))
    }
    internal fun apply(bot:Long,user:Long,t:MenuTransition,completion:Boolean=false):BotPayload? {
        if(t.payload==null) return null
        val current=repo.workspace(bot,user,now())
        if(current?.nonce!=t.previousNonce || data.sources(bot,user).map { it.key }.toSet()!=t.scopes) return null
        if(!completion) synchronized(jobs) { jobs.remove(bot to user)?.cancel() }
        t.readId?.let { data.read(bot,user,it) };t.saved?.let { data.save(bot,user,it) }
        val state=t.state.copy(menuMessageId=current?.menuMessageId ?: t.state.menuMessageId,menuScopeKeys=t.scopes.toList(),menuOwner=data.isOwner(bot,user))
        repo.saveWorkspace(bot,user,state,now())
        return t.payload.copy(editMessageId=state.menuMessageId)
    }
    internal fun schedule(bot:Long,user:Long,t:MenuTransition,scope:CoroutineScope) {
        if(t.work==null) return
        val key=bot to user
        val job=scope.launch(start=CoroutineStart.LAZY) {
            try {
                val result=try {
                    if(t.work=="tracking") {
                        withTimeout(25_000) { data.setTracking(bot,user,t.state.name,t.state.mode=="on") }
                        template(bot,user,t.state,t.state.copy(step="template"),t.scopes)
                    } else {
                        val p=withTimeout(25_000) { data.search(bot,user,t.state.selectedKey!!,t.state.query,t.state.mode,t.state.cursor) }
                        if (p.state=="rate_limited" && p.messages.isEmpty()) {
                            finish(t.state,t.state.copy(step="retry",retryAt=maxOf(repo.localMonitoringRetryAt(),now()+1000)),t.scopes,
                                p.notice ?: "Telegram ограничил запросы. Повторите позже.",listOf(listOf(button("Повторить","retry")))+nav())
                        } else results(bot,user,t.state,t.state.copy(step="results",messages=p.messages,cursor=p.cursor,pages=t.state.pages+1,
                            notice=p.notice ?: "Доступны частичные результаты".takeIf { p.state!="ok" }),t.scopes)
                    }
                } catch(_:TimeoutCancellationException) {
                    currentCoroutineContext().ensureActive()
                    finish(t.state,t.state.copy(step="retry"),t.scopes,"Запрос не успел завершиться. Повторите позже.",(if(t.work=="search") listOf(listOf(button("Повторить","retry"))) else emptyList())+nav(if(t.work=="tracking") "templateBack" else "home"))
                } catch(ex:CancellationException) { throw ex }
                catch(ex:TelegramRequestException) {
                    val wait=if(ex.code==429 || ex.reason.startsWith("FLOOD_WAIT")) Regex("(\\d+)").find(ex.reason)?.value?.toLongOrNull()?.coerceIn(1,86400) ?: 60 else 5
                    finish(t.state,t.state.copy(step="retry",retryAt=now()+wait*1000),t.scopes,"Telegram временно ограничил запрос. Повторите через $wait сек.",(if(t.work=="search") listOf(listOf(button("Повторить","retry"))) else emptyList())+nav(if(t.work=="tracking") "templateBack" else "home"))
                } catch(_:Exception) { finish(t.state,t.state.copy(step="home"),t.scopes,"Операция недоступна: проверьте соединение и разрешения в hradar.",nav()) }
                repo.completeBotMenu(bot,user,t.state.nonce,now()) { apply(bot,user,result,completion=true) }
            } finally { val ownJob=currentCoroutineContext()[Job]; synchronized(jobs) { if(jobs[key]===ownJob) jobs.remove(key) } }
        }
        synchronized(jobs) { jobs.put(key,job)?.cancel() };job.start()
    }
}
