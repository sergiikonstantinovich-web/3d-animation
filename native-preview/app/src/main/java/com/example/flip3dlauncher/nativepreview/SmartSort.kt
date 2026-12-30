package com.example.flip3dlauncher.nativepreview

import org.json.JSONObject
import java.util.Locale
import java.util.UUID

/** Entirely local heuristic; no app names or packages leave the device. */
internal data class SmartApp(val id:String,val label:String,val platformCategory:Int=-1)
internal enum class SmartCategory(val title:String){
    FINANCE("Финансы"), CRYPTO("Крипто"), AI("AI"), SPORT("Спорт"),
    COMMUNICATION("Общение"), SHOPPING("Покупки"), TRANSPORT("Транспорт"),
    WORK("Работа"), PHOTO("Фото и дизайн"), MUSIC("Музыка"), VIDEO("Видео"),
    GAMES("Игры"), NEWS("Новости"), LEARNING("Обучение"), FOOD("Еда"),
    HEALTH("Здоровье"), TOOLS("Инструменты"), OTHER("Прочее")
}

internal object AppClassifier {
    private val separator=Regex("[^\\p{L}\\p{N}]+")
    private fun words(s:String)=s.lowercase(Locale.ROOT).replace('ё','е').split(separator).filter{it.isNotEmpty()}
    private fun matches(tokens:Set<String>,exact:String,stems:String=""):Boolean{
        val names=exact.split('|').filter{it.isNotEmpty()}
        if(names.any{it in tokens})return true
        val prefixes=stems.split('|').filter{it.isNotEmpty()}
        return tokens.any{token->prefixes.any{prefix->token.startsWith(prefix)}}
    }
    fun classify(app:SmartApp):SmartCategory{
        val label=app.label.lowercase(Locale.ROOT).replace('ё','е')
        val pkg=app.id.lowercase(Locale.ROOT)
        val tokens=(words(label)+words(pkg)).toSet()
        fun has(exact:String,stems:String="")=matches(tokens,exact,stems)
        fun packageIs(vararg names:String)=names.any{pkg==it||pkg.startsWith("$it.")}
        fun phrase(vararg names:String)=names.any{label.contains(it)}
        // Specific categories precede the general Android manifest hints. A wallet
        // alone is not necessarily a crypto app; AI is a whole word, not "air".
        if(packageIs("com.binance","com.bybit","io.metamask","com.tonkeeper","com.okinc.okex.gp","com.bitget.exchange","com.wallet.crypto.trustapp","com.coinbase.android","com.kraken.trade","org.toshi","com.mexcpro.client","io.safepal.wallet")
            ||has("crypto|bitcoin|btc|ethereum|eth|binance|bybit|metamask|tonkeeper|okx|bitget|coinbase|kraken|mexc|safepal|kucoin|gateio|defi","крипт|биткоин|блокчейн")||phrase("trust wallet","coin wallet","blockchain wallet","crypto wallet"))return SmartCategory.CRYPTO
        if(packageIs("com.openai.chatgpt","com.anthropic.claude","com.google.android.apps.bard","ai.perplexity.app.android","com.microsoft.copilot","com.deepseek.chat","ai.x.grok","com.chatgpt")
            ||has("ai|ии|chatgpt|openai|claude|gemini|grok|perplexity|copilot|deepseek|gigachat|qwen|midjourney|mistral|kandinsky","нейросет|нейроассист")||phrase("искусственный интеллект","artificial intelligence","giga chat","deep seek","chat gpt"))return SmartCategory.AI
        if(packageIs("ru.sberbankmobile","com.idamob.tinkoff.android","ru.alfabank.mobile.android","ru.vtb24.mobilebanking.android","ru.gazprombank.android.mobilebank","ru.raiffeisennews","ru.rosbank.android","com.bcs","ru.sberinvestments","ru.tinkoff.investing","com.revolut.revolut","com.paypal.android.p2pmobile","com.skrill","com.wise.transferwise")
            ||has("bank|banking|finance|financial|investment|investments|invest|broker|trading|fintech|sber|sberbank|tinkoff|tbank|alfabank|vtb|gazprombank|raiffeisen|rosbank|sovcombank|revolut|paypal|wise|skrill|trade|налог|сбер|тинькофф|втб|альфабанк|газпромбанк|росбанк","банков|финанс|инвест|брокер|страхован|сбербанк|кредит|ипотек")||phrase("т-банк","мтс банк","альфа банк","альфа-банк","мой налог","онлайн банк","банк онлайн","биржа акций"))return SmartCategory.FINANCE
        if(packageIs("com.strava","com.nike.plusgps","com.nike.ntc","com.fitbit.FitbitMobile".lowercase(Locale.ROOT),"com.myfitnesspal.android","com.google.android.apps.fitness","com.samsung.android.health","com.huawei.health","com.garmin.android.apps.connectmobile","com.xiaomi.hm.health","com.huami.watch.hmwatchmanager","com.zepp.app","com.runtastic.android","com.adidas.running")
            ||has("fitness|fitbit|strava|workout|gym|running|cycling|training|sport|sports|garmin|runtastic|zepp|фитнес|спорт","трениров|фитнес|спорт|шагомер|бегов")||phrase("google fit","samsung health","huawei health","здоровье huawei","nike run","nike training","mi fitness","тренировка дома"))return SmartCategory.SPORT
        // Broad category 'game' is authoritative unless a more specific class above matched.
        if(app.platformCategory==0)return SmartCategory.GAMES
        if(packageIs("org.telegram.messenger","com.whatsapp","com.viber.voip","com.discord","com.vkontakte.android","com.facebook.orca","com.google.android.gm","com.microsoft.office.outlook","com.skype.raider","com.instagram.android","com.snapchat.android","com.twitter.android","com.facebook.katana","com.zhiliaoapp.musically","com.tencent.mm")
            ||app.id==PHONE||has("telegram|whatsapp|viber|discord|instagram|facebook|messenger|chat|wechat|signal|snapchat|skype|mail|email|vk|tiktok|телефон|контакты|сообщения|почта|чаты|вконтакте|одноклассники|телеграм","мессендж|соцсет|сообщен"))return SmartCategory.COMMUNICATION
        // Food and delivery are more specific than the generic Uber/market rules.
        if(packageIs("ru.foodfox.client","ru.yandex.eda","ru.yandex.lavka","com.deliveryclub","com.ubercab.eats","com.mcdonalds.app")
            ||has("food|eats|restaurant|recipe|cooking|еда|рецепты","ресторан|кулинар|рецепт")||phrase("доставка еды","яндекс еда","яндекс лавка"))return SmartCategory.FOOD
        if(packageIs("com.amazon.avod.thirdpartyclient"))return SmartCategory.VIDEO
        if(packageIs("ru.ozon.app.android","com.wildberries.ru","ru.beru.android","com.alibaba.aliexpresshd","com.amazon.mShop.android.shopping".lowercase(Locale.ROOT),"ru.avito","ru.yandex.market","com.ebay.mobile","com.temu")
            ||has("shopping|shop|marketplace|ozon|wildberries|aliexpress|avito|amazon|ebay|temu|авито|озон|вайлдберриз","покупк|магазин|маркетплейс|товар")||phrase("яндекс маркет","яндекс.маркет"))return SmartCategory.SHOPPING
        if(packageIs("com.google.android.apps.maps","ru.yandex.yandexmaps","ru.yandex.yandexnavi","ru.yandex.taxi","ru.dublgis.dgismobile","com.ubercab","com.citymobil","ru.rzd.passenger","com.booking","com.trivago","ru.aviasales")
            ||has("maps|map|navigation|navigator|taxi|uber|transport|travel|booking|flight|metro|2gis|aviasales|такси|метро|ржд|2гис","навигац|навигатор|транспорт|путешеств|авиабилет|каршеринг")||phrase("яндекс карты","яндекс.карты","google maps"))return SmartCategory.TRANSPORT
        if(packageIs("com.microsoft.office","com.google.android.apps.docs","com.google.android.apps.docs.editors","com.google.android.calendar","com.notion.id","com.todoist","com.dropbox.android","com.slack","com.microsoft.teams","us.zoom.videomeetings","com.google.android.apps.drive","com.google.android.keep")
            ||has("office|docs|document|documents|calendar|notion|todoist|notes|note|spreadsheet|pdf|word|excel|powerpoint|slack|teams|zoom|drive|dropbox|productivity|календарь|заметки","документ|офис|таблиц|презентац|ежедневник"))return SmartCategory.WORK
        if(packageIs("com.adobe","com.canva.editor","com.picsart.studio","com.google.android.apps.photos","com.niksoftware.snapseed","com.vsco.cam")
            ||has("photo|photos|camera|gallery|image|design|editor|photoshop|canva|picsart|snapseed|камера|галерея|фото","фото|дизайн|графическ|рисован"))return SmartCategory.PHOTO
        if(packageIs("com.spotify.music","ru.yandex.music","com.apple.android.music","com.soundcloud.android","com.google.android.apps.youtube.music","com.shazam.android")
            ||has("music|audio|podcast|radio|spotify|shazam|soundcloud|музыка|радио","подкаст|аудио|музык"))return SmartCategory.MUSIC
        if(packageIs("com.google.android.youtube","com.netflix.mediaclient","ru.kinopoisk","com.ivi.client","com.mxtech.videoplayer.ad","com.rutube","com.disney.disneyplus","com.amazon.avod.thirdpartyclient")
            ||has("video|movie|movies|youtube|netflix|rutube|cinema|kinopoisk|streaming|кино|видео","кино|телевиден|фильм"))return SmartCategory.VIDEO
        if(has("game|games|gaming|игра|игры","игров"))return SmartCategory.GAMES
        if(has("news|rss|newspaper|новости","новост|газет"))return SmartCategory.NEWS
        if(packageIs("com.duolingo","org.khanacademy.android","org.coursera.android","com.udemy.android")
            ||has("learning|education|study|duolingo|coursera|udemy|school|dictionary|обучение|учеба","образован|словар|учебн|обучен"))return SmartCategory.LEARNING
        if(has("health|medical|medicine|pharmacy|doctor|clinic|meditation|здоровье|аптека","медицин|аптек|клиник|здоров|медитац"))return SmartCategory.HEALTH
        if(has("settings|calculator|clock|files|filemanager|browser|security|vpn|flashlight|accessibility|tools|utility|utilities|настройки|часы|браузер|файлы","калькулятор|фонарик|безопасност|инструмент|доступност"))return SmartCategory.TOOLS
        // Android appCategory is coarse and may be absent. Match only documented values.
        return when(app.platformCategory){
            0->SmartCategory.GAMES
            1->SmartCategory.MUSIC
            2->SmartCategory.VIDEO
            3->SmartCategory.PHOTO
            4->SmartCategory.COMMUNICATION
            5->SmartCategory.NEWS
            6->SmartCategory.TRANSPORT
            7->SmartCategory.WORK
            8->SmartCategory.TOOLS
            else->SmartCategory.OTHER
        }
    }
}

internal data class SmartGroup(val category:SmartCategory,val title:String,val apps:List<SmartApp>,val page:Int)
internal data class SmartPlan(val before:String,val after:String,val catalogIds:Set<String>,val groups:List<SmartGroup>,
    val dockAppCount:Int,val pageCount:Int,val desktopAppCount:Int){
    val folderCount:Int get()=groups.count{it.apps.size>1}
}

/** Pure planning and validation. Only MainActivity performs the explicit durable commit. */
internal object SmartSorter{
    private const val MAX_PER_FOLDER=30
    private fun ids(item:Item?):List<String> = when(item){
        is Item.App->listOf(item.id)
        is Item.Folder->item.apps.toList()
        null->emptyList()
    }
    internal fun allIds(workspace:Workspace):List<String> =
        workspace.dock.flatMap(::ids)+workspace.pages.flatten().flatMap(::ids)
    private fun copyItem(item:Item?):Item?=when(item){
        is Item.Folder->item.copy(apps=item.apps.toMutableList())
        else->item
    }
    fun replace(target:Workspace,source:Workspace){
        // Call only with a fully validated independent workspace, never itself.
        require(target!==source)
        target.pages.clear()
        source.pages.forEach{page->target.pages.add(page.map(::copyItem).toMutableList())}
        target.dock.indices.forEach{i->target.dock[i]=copyItem(source.dock[i])}
        target.active=source.active;target.nextFolder=source.nextFolder
    }
    private fun validated(snapshot:String,catalogIds:Set<String>,exact:Boolean):Workspace?=runCatching{
        val json=JSONObject(snapshot)
        if(json.optInt("version")!=1||json.optJSONArray("pages")==null||json.optJSONArray("dock")==null)return@runCatching null
        val result=Workspace().apply{reconcile(catalogIds.sorted(),emptyList(),snapshot)}
        val ids=allIds(result)
        if(ids.size!=catalogIds.size||ids.toSet()!=catalogIds)return@runCatching null
        if(exact&&result.json()!=snapshot)return@runCatching null
        result
    }.getOrNull()
    fun plan(current:Workspace,apps:Collection<SmartApp>):SmartPlan?{
        val available=apps.associateBy{it.id}
        if(available.isEmpty()||available.size!=apps.size||available.keys.any{it.isBlank()})return null
        val before=current.json()
        val currentIds=allIds(current)
        // If a catalogue changed under the UI (or layout is inconsistent), do not silently discard anything.
        if(currentIds.size!=currentIds.toSet().size||currentIds.any{it !in available})return null
        val dockIds=current.dock.flatMap(::ids)
        val dockSet=dockIds.toSet()
        val remaining=available.values.filter{it.id !in dockSet}
        if(remaining.isEmpty())return null
        val buckets=remaining.groupBy{AppClassifier.classify(it)}
        data class Chunk(val category:SmartCategory,val title:String,val apps:List<SmartApp>)
        val chunks=SmartCategory.entries.flatMap{category->
            val members=buckets[category].orEmpty().sortedWith(compareBy<SmartApp>({it.label.lowercase(Locale.ROOT)},{it.id}))
            if(members.isEmpty())emptyList()
            else{
                // Balance oversized categories so even the last folder remains usable.
                val n=(members.size+MAX_PER_FOLDER-1)/MAX_PER_FOLDER
                var start=0
                (0 until n).map{i->
                    val count=members.size/n+if(i<members.size%n)1 else 0
                    val part=members.subList(start,start+count).toList();start+=count
                    Chunk(category,if(n==1)category.title else "${category.title} ${i+1}",part)
                }
            }
        }
        val count=(chunks.size+PAGE_SIZE-1)/PAGE_SIZE
        if(count !in 1..MAX_PAGES)return null
        val target=Workspace().apply{
            pages.clear();repeat(count){pages.add(blank())}
            dock.indices.forEach{i->dock[i]=copyItem(current.dock[i])}
            active=0;nextFolder=current.nextFolder
        }
        val usedFolderIds=target.dock.filterIsInstance<Item.Folder>().map{it.id}.toHashSet()
        val groups=mutableListOf<SmartGroup>()
        var k=0
        // Minimum number of pages, equally populated (difference at most one slot).
        for(page in 0 until count){
            val size=chunks.size/count+if(page<chunks.size%count)1 else 0
            for(slot in 0 until size){
                val chunk=chunks[k++]
                val item=if(chunk.apps.size==1)Item.App(chunk.apps.single().id) else{
                    var id="smart_"+UUID.randomUUID()
                    while(!usedFolderIds.add(id))id="smart_"+UUID.randomUUID()
                    Item.Folder(id,chunk.title,chunk.apps.map{it.id}.toMutableList())
                }
                target.pages[page][slot]=item
                groups.add(SmartGroup(chunk.category,chunk.title,chunk.apps,page))
            }
        }
        val after=target.json()
        if(validated(after,available.keys,true)==null)return null
        return SmartPlan(before,after,available.keys.toSet(),groups,dockIds.size,count,remaining.size)
    }
    /** Stale previews never overwrite a manual move or a changed app list. */
    fun apply(plan:SmartPlan,current:Workspace,catalogIds:Set<String>):Workspace?{
        if(current.json()!=plan.before||catalogIds!=plan.catalogIds)return null
        return validated(plan.after,catalogIds,true)
    }
    /** Restore the old layout; newly installed apps remain available, removed apps are omitted. */
    fun undo(snapshot:String,catalogIds:Set<String>):Workspace? = validated(snapshot,catalogIds,false)
}
