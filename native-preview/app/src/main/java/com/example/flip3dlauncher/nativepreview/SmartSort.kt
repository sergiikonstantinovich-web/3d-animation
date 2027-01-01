package com.example.flip3dlauncher.nativepreview

import org.json.JSONObject
import java.util.Locale
import java.util.UUID

/** Entirely local heuristic; no app names or packages leave the device. */
internal data class SmartApp(val id:String,val label:String,val platformCategory:Int=-1,val systemApp:Boolean=false)
internal enum class SmartCategory(val title:String){
    GOOGLE("Google"), YANDEX("Яндекс"), MICROSOFT("Microsoft"), STOCK("Штатные"),
    FINANCE("Финансы"), CRYPTO("Крипто"), AI("AI"), SPORT("Спорт"),
    COMMUNICATION("Общение"), SHOPPING("Покупки"), TRANSPORT("Транспорт"),
    WORK("Работа"), PHOTO("Фото и дизайн"), MUSIC("Музыка"), VIDEO("Видео"),
    GAMES("Игры"), NEWS("Новости"), LEARNING("Обучение"), FOOD("Еда"),
    HEALTH("Здоровье"), TOOLS("Инструменты"), OTHER("Прочее")
}

/**
 * Offline ecosystem hints, never a label/developer-name guess or signing attestation.
 * These boundary-delimited namespaces cover first-party Android app listings.
 * The exceptional Chromium package is included by its exact ID; arbitrary
 * com.google.*, com.android.*, look-alike brands, and acquired products outside
 * these namespaces are NOT attributed to an ecosystem.
 * Verified package examples: Google Photos (com.google.android.apps.photos),
 * Google Chrome (com.android.chrome), Yandex Maps (ru.yandex.yandexmaps),
 * Yandex Browser (com.yandex.browser), Microsoft Outlook (com.microsoft.office.outlook).
 */
internal object PublisherClassifier {
    fun classify(id:String):SmartCategory?{
        val pkg=id.lowercase(Locale.ROOT)
        return when{
            pkg=="com.android.chrome" || pkg.startsWith("com.google.android.") ||
                pkg.startsWith("com.google.ar.") -> SmartCategory.GOOGLE
            pkg.startsWith("ru.yandex.") || pkg.startsWith("com.yandex.") || pkg=="ru.plus.bookmate" -> SmartCategory.YANDEX
            pkg.startsWith("com.microsoft.") -> SmartCategory.MICROSOFT
            else -> null
        }
    }
}

/**
 * A system flag alone also covers sponsored/preinstalled apps. Require a trusted
 * platform/OEM namespace AND a recognizable stock tool role (exact Android package
 * or normalized localized app label/product component). Ecosystem grouping is
 * checked first; this classifier never groups downloaded third-party tools.
 */
internal object StockAppClassifier {
    private val trustedPrefixes=listOf("com.android.","com.hihonor.","com.honor.","com.huawei.","com.samsung.","com.sec.","com.miui.","com.xiaomi.","com.oplus.","com.coloros.","com.oppo.","com.oneplus.","com.realme.","com.vivo.","com.iqoo.","com.motorola.","com.lenovo.","com.asus.","com.sony.","com.nokia.","com.hmdglobal.")
    private val roles=listOf(
        setOf("clock","deskclock","alarms","alarm","часы","будильник"),
        setOf("calculator","calculator2","calc","калькулятор"),
        setOf("files","documentsui","file manager","filemanager","my files","myfiles","файлы","мои файлы","диспетчер файлов","проводник"),
        setOf("settings","настройки"),
        setOf("themes","theme","темы","weather","погода","tips","советы","software update","system update","обновление по","обновление системы","updater","system updater",
            "my honor","мой honor","мой хонор","myhonor","compass","компас","video player","videoplayer","видеоплеер","voice recorder","sound recorder","soundrecorder","recorder","диктофон","mirror","зеркало",
            "device clone","phone clone","phoneclone","deviceclone","clone","клонирование телефона","клон телефона","sim toolkit","simtoolkit","stk","sim меню","меню sim",
            "downloads","загрузки","contacts","контакты","camera","camera2","камера","calendar","календарь","gallery","галерея","messages","messaging","сообщения","mms","sms","screen recorder","screenrecorder","запись экрана",
            "flashlight","torch","фонарик","system manager","systemmanager","phone manager","phonemanager","security center","диспетчер системы","диспетчер телефона","converter","конвертер")
    )
    private fun normalize(s:String)=s.lowercase(Locale.ROOT).replace('ё','е').trim().replace(Regex("[^\\p{L}\\p{N}]+")," ").trim()
    fun priority(app:SmartApp):Int?{
        if(!app.systemApp)return null
        val pkg=app.id.lowercase(Locale.ROOT)
        if(!trustedPrefixes.any{pkg.startsWith(it)})return null
        val label=normalize(app.label)
        // Product components are not brand names. Exact whole tokens avoid
        // sweeping preinstalled games, streaming services or shopping apps in.
        val product=pkg.split('.').drop(2).map(::normalize).toSet()
        val tail=normalize(pkg.split('.').drop(2).joinToString(" "))
        return roles.indices.firstOrNull{rank->roles[rank].any{role->label==role||role.isNotBlank()&&(role in product||tail==role)}} 
    }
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
        // Publisher grouping precedes purpose, after the planner reserves user-owned items.
        PublisherClassifier.classify(app.id)?.let{return it}
        if(StockAppClassifier.priority(app)!=null)return SmartCategory.STOCK
        val label=app.label.lowercase(Locale.ROOT).replace('ё','е')
        val pkg=app.id.lowercase(Locale.ROOT)
        // Reverse-DNS publisher components (e.g. ai.acme, com.amazon) are not
        // evidence of the app's purpose. Keep product components and label words only.
        val labelTokens=words(label).toSet()
        val productTokens=words(pkg.split('.').drop(2).joinToString(" ")).toSet()
        val tokens=labelTokens+productTokens
        fun has(exact:String,stems:String="")=matches(tokens,exact,stems)
        fun packageIs(vararg names:String)=names.any{pkg==it||pkg.startsWith("$it.")}
        fun phrase(vararg names:String)=names.any{label.contains(it)}
        // Official store IDs for renamed/acquired products and labels with no useful category tokens.
        // Source examples: Play ru.plus.bookmate, RuStore ru.sberbank.investor, ru.oneme.app,
        // ru.lewis.dbo, ru.start.androidmobile, ru.mts.mtstv, ru.tele2.mytele2.
        when(pkg){
            "ru.sberbank.investor","ru.lewis.dbo","ru.domclick.mortgage"->return SmartCategory.FINANCE
            "com.linkedin.android","ru.iiec.pydroid3","com.ganin.ccode","com.sebbia.youdo","ru.gosuslugi.goskey"->return SmartCategory.WORK
            "ru.oneme.app"->return SmartCategory.COMMUNICATION
            "com.onnex.mesgen","com.pinterest"->return SmartCategory.PHOTO
            "ru.start.androidmobile","ru.mts.mtstv","ru.ivi.client"->return SmartCategory.VIDEO
            "ctrip.english"->return SmartCategory.TRANSPORT
            "com.hihonor.health","com.muzudre.workout","su.workout"->return SmartCategory.SPORT
            "com.hihonor.android.clone","ru.tele2.mytele2"->return SmartCategory.TOOLS
            "com.block.juggle","com.fiftytwo.kensho_android","ru.mygame.skysurvivor"->return SmartCategory.GAMES
        }
        if((pkg.startsWith("com.huawei.")||pkg.startsWith("com.hihonor.")||pkg.startsWith("com.honor.")||pkg.startsWith("com.android."))&&
            label.trim() in setOf("обновление по","советы","темы","диспетчер системы","зеркало","компас","конвертер","мой honor","мой хонор","my honor","device clone"))return SmartCategory.TOOLS
        if(phrase("exam practice","exam prep","подготовка к экзамену"))return SmartCategory.LEARNING
        // Explicit utility/product identities precede any coarse GAME hint.
        if(packageIs("com.google.android.play.games","com.samsung.android.game.gamehome","com.samsung.android.game.gametools","com.huawei.gameassistant","com.hihonor.gameassistant","com.miui.gamebooster","com.oplus.games","com.oneplus.gamespace")
            ||phrase("gaming center","game center","game launcher","game booster","game space","gaming hub","google play games","google play игры","центр игр","игровой центр","ускоритель игр"))return SmartCategory.TOOLS
        if(packageIs("com.adsk.fusion360","com.shapr3d","com.nomadsculpt")
            ||phrase("3d modeling","3d modelling","3d model","3d sculpt","3d design","3д модел","3d модел","трехмерное модел","моделирование 3d")||matches(labelTokens,"cad|sculpting|моделирование"))return SmartCategory.PHOTO
        // Specific categories precede the general Android manifest hints. A wallet
        // alone is not necessarily a crypto app; AI is a whole word, not "air".
        if(packageIs("com.binance","com.bybit","io.metamask","com.tonkeeper","com.okinc.okex.gp","com.bitget.exchange","com.wallet.crypto.trustapp","com.coinbase.android","com.kraken.trade","org.toshi","com.mexcpro.client","io.safepal.wallet")
            ||has("crypto|bitcoin|btc|ethereum|eth|binance|bybit|metamask|tonkeeper|okx|bitget|coinbase|kraken|mexc|safepal|kucoin|gateio|defi","крипт|биткоин|блокчейн")||phrase("trust wallet","coin wallet","blockchain wallet","crypto wallet"))return SmartCategory.CRYPTO
        if(packageIs("com.openai.chatgpt","com.anthropic.claude","com.google.android.apps.bard","ai.perplexity.app.android","com.microsoft.copilot","com.deepseek.chat","ai.x.grok","com.chatgpt")
            ||has("ai|ии|chatgpt|openai|claude|gemini|grok|perplexity|copilot|deepseek|gigachat|qwen|midjourney|mistral|kandinsky","нейросет|нейроассист")||phrase("искусственный интеллект","artificial intelligence","giga chat","deep seek","chat gpt"))return SmartCategory.AI
        if(packageIs("ru.sberbankmobile","com.idamob.tinkoff.android","ru.alfabank.mobile.android","ru.vtb24.mobilebanking.android","ru.gazprombank.android.mobilebank","ru.raiffeisennews","ru.rosbank.android","com.bcs","ru.sberinvestments","ru.tinkoff.investing","com.revolut.revolut","com.paypal.android.p2pmobile","com.skrill","com.wise.transferwise","ru.sovcombank.halva","ru.sovcombank","ru.finuslugi","com.finuslugi")
            ||has("bank|banking|finance|financial|investment|investments|invest|investor|broker|trading|fintech|sber|sberbank|tinkoff|tbank|alfabank|vtb|gazprombank|raiffeisen|rosbank|sovcombank|revolut|paypal|skrill|налог|сбер|тинькофф|втб|альфабанк|газпромбанк|росбанк|совкомбанк|финуслуги|finuslugi|банк","банков|финанс|инвест|сберинвест|брокер|страхован|сбербанк|кредит|ипотек")||phrase("т-банк","мтс деньги","мтс банк","альфа банк","альфа-банк","мой налог","онлайн банк","банк онлайн","биржа акций","финансовые услуги","финуслуги","халва-совкомбанк","халва совкомбанк"))return SmartCategory.FINANCE
        if(packageIs("com.strava","com.nike.plusgps","com.nike.ntc","com.fitbit.FitbitMobile".lowercase(Locale.ROOT),"com.myfitnesspal.android","com.google.android.apps.fitness","com.samsung.android.health","com.huawei.health","com.garmin.android.apps.connectmobile","com.xiaomi.hm.health","com.huami.watch.hmwatchmanager","com.zepp.app","com.runtastic.android","com.adidas.running")
            ||has("fitness|fitbit|strava|workout|gym|running|cycling|training|sport|sports|garmin|runtastic|zepp|фитнес|спорт","трениров|фитнес|спорт|шагомер|бегов")||phrase("google fit","samsung health","huawei health","honor health","здоровье honor","здоровье huawei","nike run","nike training","mi fitness","тренировка дома"))return SmartCategory.SPORT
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
            ||has("office|docs|document|documents|calendar|notion|todoist|notes|note|spreadsheet|pdf|word|excel|powerpoint|slack|teams|zoom|drive|dropbox|productivity|календарь|заметки|ide|программирование","документ|офис|таблиц|презентац|ежедневник")||phrase("code editor","редактор кода","coding editor","programming ide"))return SmartCategory.WORK
        if(packageIs("com.adobe","com.canva.editor","com.picsart.studio","com.google.android.apps.photos","com.niksoftware.snapseed","com.vsco.cam")
            ||has("photo|photos|camera|gallery|image|design|editor|photoshop|canva|picsart|snapseed|камера|галерея|фото","фото|дизайн|графическ|рисован"))return SmartCategory.PHOTO
        if(packageIs("com.spotify.music","ru.yandex.music","com.apple.android.music","com.soundcloud.android","com.google.android.apps.youtube.music","com.shazam.android")
            ||has("music|audio|podcast|radio|spotify|shazam|soundcloud|музыка|радио","подкаст|аудио|музык"))return SmartCategory.MUSIC
        if(packageIs("com.google.android.youtube","com.netflix.mediaclient","ru.kinopoisk","com.ivi.client","com.mxtech.videoplayer.ad","com.rutube","com.disney.disneyplus","com.amazon.avod.thirdpartyclient")
            ||has("video|movie|movies|youtube|netflix|rutube|cinema|kinopoisk|streaming|кино|видео|иви|кион|видеоплеер","кино|телевиден|фильм|видеоплеер"))return SmartCategory.VIDEO
        if(has("news|rss|newspaper|новости","новост|газет")||label.trim() in setOf("dzen","дзен"))return SmartCategory.NEWS
        if(packageIs("com.duolingo","org.khanacademy.android","org.coursera.android","com.udemy.android")
            ||has("learning|education|study|duolingo|coursera|udemy|school|dictionary|обучение|учеба","образован|словар|учебн|обучен"))return SmartCategory.LEARNING
        if(has("health|medical|medicine|pharmacy|doctor|clinic|meditation|здоровье|аптека","медицин|аптек|клиник|здоров|медитац"))return SmartCategory.HEALTH
        if(packageIs("com.example.flip3dlauncher")||label.trim() in setOf("rustore","рустор")||has("settings|calculator|clock|files|filemanager|browser|security|vpn|flashlight|accessibility|tools|utility|utilities|launcher|weather|погода|диктофон|компас|byebyedpi|настройки|часы|браузер|файлы|лаунчер","калькулятор|фонарик|безопасност|инструмент|доступност"))return SmartCategory.TOOLS
        // A label explicitly describing a game is weaker than the service/design overrides.
        if(matches(labelTokens,"game|games|gaming|игра|игры","игров"))return SmartCategory.GAMES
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
    val dockAppCount:Int,val pageCount:Int,val desktopAppCount:Int,val manualOverrides:Map<String,String> = emptyMap()){
    val folderCount:Int get()=groups.count{it.apps.size>1}
}

/** Pure planning and validation. Only MainActivity performs the explicit durable commit. */
internal object SmartSorter{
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
        if(exact){
            val rawIds=mutableListOf<String>()
            fun collect(raw:JSONObject?){
                if(raw==null)return
                if(raw.optString("type")!="folder"){rawIds+=raw.getString("packageName");return}
                val members=raw.getJSONArray("apps")
                for(i in 0 until members.length())rawIds+=members.getJSONObject(i).getString("packageName")
            }
            val dock=json.getJSONArray("dock")
            for(i in 0 until dock.length())collect(dock.optJSONObject(i))
            val pages=json.getJSONArray("pages")
            for(p in 0 until pages.length()){
                val row=pages.getJSONObject(p).getJSONArray("apps")
                for(i in 0 until row.length())collect(row.optJSONObject(i))
            }
            if(rawIds.size!=catalogIds.size||rawIds.toSet()!=catalogIds)return@runCatching null
        }
        val result=Workspace().apply{reconcile(catalogIds.sorted(),emptyList(),snapshot)}
        val ids=allIds(result)
        if(ids.size!=catalogIds.size||ids.toSet()!=catalogIds)return@runCatching null
        if(exact&&result.json()!=snapshot)return@runCatching null
        result
    }.getOrNull()
    /** Recognize only launcher-generated category folders; renamed/custom folders are user-owned. */
    private fun autoCategory(item:Item.Folder):SmartCategory?{
        if(!item.id.startsWith("smart_"))return null
        return SmartCategory.entries.firstOrNull{category->
            category!=SmartCategory.OTHER&&(item.title==category.title||
                item.title.startsWith(category.title+" ")&&item.title.substringAfterLast(' ').toIntOrNull()!=null)
        }
    }
    /** Track only genuine UI edits, never the side effects of automatic packing/pruning. */
    fun recordManualEdit(workspace:Workspace,prior:Map<String,String>,appIds:Set<String>,folderIds:Set<String>,renamedFolderIds:Set<String> = emptySet()):Map<String,String>{
        val result=prior.toMutableMap()
        for(id in appIds){
            val slot=workspace.locate(id)
            if(slot==null||slot.page<0){result.remove(id);continue}
            if(slot.child<0)result[id]="STANDALONE"
            else {
                val f=workspace.get(Slot(slot.page,slot.index)) as? Item.Folder
                val category=f?.let(::autoCategory)
                if(f!=null&&category!=null&&result["folder-owner:${f.id}"]!="MANUAL")result[id]=category.name
                else result.remove(id)
            }
        }
        val desktopFolders=workspace.pages.flatten().filterIsInstance<Item.Folder>().associateBy{it.id}
        for(id in folderIds){
            if(desktopFolders[id]?.let(::autoCategory)!=null)result["folder-pin:$id"]="PIN"
            else result.remove("folder-pin:$id")
        }
        for(id in renamedFolderIds)if(id.startsWith("smart_"))result["folder-owner:$id"]="MANUAL"
        return result
    }
    fun samePlacement(before:Workspace,after:Workspace)=before.pages==after.pages&&before.dock==after.dock
    fun sameSnapshotPlacement(a:String,b:String):Boolean=runCatching{
        val first=JSONObject(a);val second=JSONObject(b)
        first.getJSONArray("pages").toString()==second.getJSONArray("pages").toString()&&
            first.getJSONArray("dock").toString()==second.getJSONArray("dock").toString()
    }.getOrDefault(false)
    fun hasExactInventory(workspace:Workspace,catalogIds:Set<String>):Boolean{
        val ids=allIds(workspace)
        return ids.size==catalogIds.size&&ids.toSet()==catalogIds
    }
    private data class Placement(val folderId:String?,val page:Int,val slot:Int,val child:Int)
    private fun placements(workspace:Workspace):Map<String,Placement>{
        val result=mutableMapOf<String,Placement>()
        fun collect(page:Int,slot:Int,item:Item?){
            when(item){
                is Item.App->result[item.id]=Placement(null,page,slot,-1)
                is Item.Folder->item.apps.forEachIndexed{index,id->result[id]=Placement(item.id,page,slot,index)}
                null->Unit
            }
        }
        workspace.dock.forEachIndexed{i,item->collect(-1,i,item)}
        workspace.pages.forEachIndexed{page,row->row.forEachIndexed{slot,item->collect(page,slot,item)}}
        return result
    }
    fun plan(current:Workspace,apps:Collection<SmartApp>,previousAutomaticLayout:String?=null,previousOverrides:Map<String,String> = emptyMap(),manualTracking:Boolean=false):SmartPlan?{
        val available=apps.associateBy{it.id}
        if(available.isEmpty()||available.size!=apps.size||available.keys.any{it.isBlank()})return null
        val before=current.json()
        val currentIds=allIds(current)
        if(currentIds.size!=currentIds.toSet().size||currentIds.any{it !in available})return null
        val dockIds=current.dock.flatMap(::ids)
        val dockSet=dockIds.toSet()
        val remaining=available.values.filter{it.id !in dockSet}
        if(remaining.isEmpty())return null
        // Preserve the original comparison snapshot (not reconciled against the new catalog,
        // which would add newly installed apps and confuse them with manual moves).
        val previous=previousAutomaticLayout?.let{raw->runCatching{
            val json=JSONObject(raw)
            fun collect(item:JSONObject?):List<String>{
                if(item==null)return emptyList()
                if(item.optString("type")!="folder")return listOf(item.optString("packageName")).filter{it.isNotBlank()}
                val array=item.optJSONArray("apps")?:return emptyList()
                return (0 until array.length()).mapNotNull{array.optJSONObject(it)?.optString("packageName")?.takeIf(String::isNotBlank)}
            }
            val ids=mutableListOf<String>()
            val dock=json.getJSONArray("dock")
            for(i in 0 until dock.length())ids+=collect(dock.optJSONObject(i))
            val pages=json.getJSONArray("pages")
            for(p in 0 until pages.length()){
                val row=pages.getJSONObject(p).getJSONArray("apps")
                for(i in 0 until row.length())ids+=collect(row.optJSONObject(i))
            }
            validated(raw,ids.toSet(),true)
        }.getOrNull()}
        val previousPlaces=previous?.let(::placements).orEmpty()
        val previousFolders=previous?.let{(it.dock+it.pages.flatten()).filterIsInstance<Item.Folder>().associateBy{f->f.id}}.orEmpty()
        // Legacy snapshots had no precise edit tracking. A deleted empty page
        // can renumber every following page without the user's involvement.
        // Accept either the original page number or its surviving-page index as
        // unchanged, and never infer an intentional extraction from a folder
        // which became a singleton by app removal.
        val survivingPageMap=previous?.let{old->old.pages.indices.filter{p->old.pages[p].flatMap(::ids).any{it in available}}
            .mapIndexed{new,oldPage->oldPage to new}.toMap()}.orEmpty()
        fun legacyPositionChanged(old:Placement,page:Int,slot:Int)=old.slot!=slot||
            (old.page!=page&&survivingPageMap[old.page]!=page)
        fun legacyExtraction(old:Placement):Boolean{
            val folderId=old.folderId?:return false
            return (previousFolders[folderId]?.apps?.count{it in available}?:2)>=2
        }
        val previousFolderTitles=previous?.pages?.flatten()?.filterIsInstance<Item.Folder>()
            ?.associate{it.id to it.title}.orEmpty()
        // A user can rename an old generated folder to another known category name;
        // retain that manual ownership across every subsequent automatic sort.
        fun manualFolderKey(id:String)="folder-owner:$id"
        fun folderPinKey(id:String)="folder-pin:$id"
        fun automatic(item:Item.Folder):SmartCategory?{
            val renamed=previousFolderTitles[item.id]?.let{it!=item.title}==true
            return if(renamed||previousOverrides[manualFolderKey(item.id)]=="MANUAL")null else autoCategory(item)
        }
        val target=Workspace().apply{
            pages.clear();repeat(current.pages.size){pages.add(blank())}
            dock.indices.forEach{i->dock[i]=copyItem(current.dock[i])}
            active=current.active;nextFolder=current.nextFolder
        }
        val reserved=mutableSetOf<String>()
        data class Anchor(val slot:Slot,val folder:Item.Folder,val manual:Boolean,val pinned:Boolean=false)
        val anchors=linkedMapOf<SmartCategory,Anchor>()
        val assignments=linkedMapOf<String,SmartCategory>()
        val overrides=linkedMapOf<String,String>()
        // Keep all genuinely user-owned folders at their current positions. If a folder
        // has exactly a category's name, allow new matching apps to join it without
        // changing its existing contents or identity.
        current.pages.forEachIndexed{page,row->row.forEachIndexed{index,item->
            val slot=Slot(page,index)
            when(item){
                is Item.Folder->{
                    val category=automatic(item)
                    if(category==null){
                        // Legacy automatic "Прочее" was a catch-all, not a useful user folder.
                        val userOwned=previousOverrides[manualFolderKey(item.id)]=="MANUAL"||
                            previousFolderTitles[item.id]?.let{it!=item.title}==true
                        if(userOwned)overrides[manualFolderKey(item.id)]="MANUAL"
                        val legacyOther=!userOwned&&item.id.startsWith("smart_")&&(item.title=="Прочее"||
                            item.title.startsWith("Прочее ")&&item.title.substringAfterLast(' ').toIntOrNull()!=null)
                        if(!legacyOther){
                            target.pages[page][index]=copyItem(item)
                            reserved+=item.apps
                            if(!userOwned)SmartCategory.entries.firstOrNull{it!=SmartCategory.OTHER&&it.title==item.title}
                                ?.let{cat->if(anchors[cat]?.manual!=true)anchors[cat]=Anchor(slot,item,true)}
                        }
                    }else{
                        val oldSlot=item.apps.asSequence().mapNotNull{previousPlaces[it]}.firstOrNull{it.folderId==item.id}
                        val pinned=previousOverrides[folderPinKey(item.id)]=="PIN"||
                            (!manualTracking&&oldSlot?.let{legacyPositionChanged(it,page,index)}==true)
                        if(pinned)overrides[folderPinKey(item.id)]="PIN"
                        val priorAnchor=anchors[category]
                        if(priorAnchor==null||(!priorAnchor.manual&&!priorAnchor.pinned&&pinned))
                            anchors[category]=Anchor(slot,item,false,pinned)
                        for(id in item.apps){
                            val old=previousPlaces[id]
                            // A changed container is a user correction, not a reason to
                            // re-apply the heuristic and undo their work.
                            val corrected=!manualTracking&&old!=null&&old.folderId!=item.id
                            val kept=previousOverrides[id]?.let{value->SmartCategory.entries.firstOrNull{it.name==value}}
                            val assigned=if(corrected)category else kept?:AppClassifier.classify(available.getValue(id))
                            if(corrected||kept!=null)overrides[id]=assigned.name
                            assignments[id]=assigned
                        }
                    }
                }
                is Item.App->{
                    val old=previousPlaces[item.id]
                    val category=AppClassifier.classify(available.getValue(item.id))
                    val manualMove=!manualTracking&&old!=null&&(if(old.folderId!=null)legacyExtraction(old) else legacyPositionChanged(old,page,index))
                    val keepLoose=manualMove||previousOverrides[item.id]=="STANDALONE"
                    if(keepLoose){
                        overrides[item.id]="STANDALONE"
                        target.pages[page][index]=item;reserved+=item.id
                    }else assignments[item.id]=category
                }
                null->Unit
            }
        }}
        for(app in remaining){
            if(app.id !in reserved&&app.id !in assignments)assignments[app.id]=AppClassifier.classify(app)
        }
        val usedFolderIds=(target.dock+target.pages.flatten()).filterIsInstance<Item.Folder>().map{it.id}.toHashSet()
        // A user-owned or deliberately moved folder keeps its position. All other
        // generated folders and standalone results can be repacked.
        val groups=mutableListOf<SmartGroup>()
        val loose=mutableListOf<SmartApp>()
        val pending=mutableListOf<Pair<SmartCategory,Item>>()
        for(category in SmartCategory.entries){
            val members=assignments.entries.filter{it.value==category&&it.key !in reserved}.map{available.getValue(it.key)}
            if(category==SmartCategory.OTHER){loose+=members;continue}
            val anchor=anchors[category]
            val orderedIds=members.map{it.id}.toSet()
            // Preserve current in-folder ordering of retained members; append new matches
            // alphabetically, regardless of the old numbered folder split.
            val previousOrder=current.pages.flatten().filterIsInstance<Item.Folder>()
                .filter{automatic(it)==category}.flatMap{it.apps}.filter{it in orderedIds}.distinct()
            val previousSet=previousOrder.toHashSet()
            val order=previousOrder+members.filter{it.id !in previousSet}.sortedWith(compareBy<SmartApp>({if(category==SmartCategory.STOCK)StockAppClassifier.priority(it)?:Int.MAX_VALUE else 0},{it.label.lowercase(Locale.ROOT)},{it.id})).map{it.id}
            if(anchor?.manual==true){
                val kept=target.get(anchor.slot) as Item.Folder
                kept.apps.addAll(order.filter{it !in kept.apps});reserved+=order
                groups+=SmartGroup(category,kept.title,kept.apps.map{available.getValue(it)},anchor.slot.page)
                continue
            }
            if(order.isEmpty())continue
            val item=if(order.size==1)Item.App(order.single()) else{
                var suffix=0
                fun generated()="smart_"+UUID.nameUUIDFromBytes(("ecosystem-or-purpose:"+category.name+":"+suffix++).toByteArray(Charsets.UTF_8))
                var id=anchor?.folder?.id?:generated()
                while(!usedFolderIds.add(id))id=generated()
                Item.Folder(id,category.title,order.toMutableList())
            }
            if(anchor?.pinned==true&&target.get(anchor.slot)==null){
                target.pages[anchor.slot.page][anchor.slot.index]=item
                groups+=SmartGroup(category,category.title,order.map{available.getValue(it)},anchor.slot.page)
            }else pending+=category to item
            reserved+=order
        }
        // Any unclassified results remain individual visible desktop apps.
        // No original-position reservation unless they were explicitly moved.
        val items=pending.map{it.first to it.second}+
            loose.sortedWith(compareBy<SmartApp>({it.label.lowercase(Locale.ROOT)},{it.id}))
                .map{SmartCategory.OTHER to Item.App(it.id)}
        val pinnedCells=target.pages.sumOf{row->row.count{it!=null}}
        val slots=mutableListOf<Slot>()
        if(pinnedCells==0){
            // Restore the original balanced minimum-page layout, based on visible
            // cells (one folder = one cell), rather than total folder members.
            val count=maxOf(1,(items.size+PAGE_SIZE-1)/PAGE_SIZE)
            if(count>MAX_PAGES)return null
            target.pages.clear();repeat(count){target.pages.add(target.blank())}
            for(page in 0 until count){
                val occupied=items.size/count+if(page<items.size%count)1 else 0
                repeat(occupied){index->slots+=Slot(page,index)}
            }
        }else{
            // Fixed cells are never overwritten. Fill the earliest remaining
            // vacancies rather than leaving automatic results on distant pages.
            for(page in target.pages.indices)for(index in 0 until PAGE_SIZE){
                if(target.pages[page][index]==null&&slots.size<items.size)slots+=Slot(page,index)
            }
            while(slots.size<items.size){
                if(target.pages.size>=MAX_PAGES)return null
                target.pages.add(target.blank())
                repeat(minOf(PAGE_SIZE,items.size-slots.size)){index->slots+=Slot(target.pages.lastIndex,index)}
            }
        }
        for((index,pair) in items.withIndex()){
            val (category,item)=pair
            val slot=slots[index]
            target.pages[slot.page][slot.index]=item
            if(category!=SmartCategory.OTHER)groups+=SmartGroup(category,category.title,ids(item).map{available.getValue(it)},slot.page)
        }
        target.prune()
        val after=target.json()
        if(validated(after,available.keys,true)==null)return null
        return SmartPlan(before,after,available.keys.toSet(),groups,dockIds.size,target.pages.size,remaining.size,overrides)
    }
    /** Explicit destructive-to-layout operation, never invoked by ordinary sorting.
     * Preserve exact traversal order, every dock item (including dock folders),
     * and the undo snapshot. Only desktop folders are dissolved. */
    fun flatten(current:Workspace,catalogIds:Set<String>):SmartPlan?{
        if(!hasExactInventory(current,catalogIds))return null
        val desktop=current.pages.flatten().flatMap(::ids)
        val count=maxOf(1,(desktop.size+PAGE_SIZE-1)/PAGE_SIZE)
        if(count>MAX_PAGES)return null
        val target=Workspace().apply{
            pages.clear();repeat(count){pages.add(blank())}
            dock.indices.forEach{i->dock[i]=copyItem(current.dock[i])}
            active=current.active.coerceIn(0,count-1);nextFolder=current.nextFolder
        }
        var at=0
        for(page in 0 until count){
            val occupied=desktop.size/count+if(page<desktop.size%count)1 else 0
            repeat(occupied){index->target.pages[page][index]=Item.App(desktop[at++])}
        }
        val after=target.json()
        if(validated(after,catalogIds,true)==null)return null
        return SmartPlan(current.json(),after,catalogIds,emptyList(),current.dock.flatMap(::ids).size,count,desktop.size)
    }
    /** Stale previews never overwrite a manual move or a changed app list. */
    fun apply(plan:SmartPlan,current:Workspace,catalogIds:Set<String>):Workspace?{
        if(current.json()!=plan.before||catalogIds!=plan.catalogIds)return null
        return validated(plan.after,catalogIds,true)
    }
    /** Restore the old layout; newly installed apps remain available, removed apps are omitted. */
    fun undo(snapshot:String,catalogIds:Set<String>):Workspace? = validated(snapshot,catalogIds,false)
}

/** A presentation-only plan: the actual workspace and undo are already committed.
 * Paths begin only at visible icons of the old desktop and end at a visible
 * destination. A folder member without a visible miniature never gets a fake
 * source position. Different-page moves are represented by local fade/reveal.
 */
internal data class SortFlight(val id:String,val from:Int,val fromChild:Int,val to:Int,val intoFolder:Boolean)
internal data class SortVisualPlan(val stationary:Set<Int>,val departures:List<Int>,val arrivals:List<Int>,val flights:List<SortFlight>)
internal object SortVisualPlanner{
    fun plan(before:Workspace,after:Workspace):SortVisualPlan{
        val oldPage=before.active.coerceIn(0,before.pages.lastIndex)
        val newPage=after.active.coerceIn(0,after.pages.lastIndex)
        val old=before.pages[oldPage]
        val fresh=after.pages[newPage]
        val stationary=(0 until PAGE_SIZE).filterTo(linkedSetOf()){old[it]==fresh[it]}
        val flights=mutableListOf<SortFlight>()
        if(oldPage==newPage){
            // Only these icons were actually on screen before the operation.
            for(i in old.indices){
                if(i in stationary)continue
                val item=old[i]?:continue
                val visible=when(item){
                    is Item.App->listOf(item.id to -1)
                    is Item.Folder->item.apps.take(if(item.apps.size<=4)4 else 9).mapIndexed{index,id->id to index}
                }
                for((id,child) in visible){
                    val dst=after.locate(id)?:continue
                    if(dst.page!=newPage)continue
                    val destination=fresh[dst.index]
                    if(item is Item.Folder && destination is Item.Folder && item.id==destination.id)continue
                    if(child<0&&dst.child<0&&i==dst.index)continue
                    flights+=SortFlight(id,i,child,dst.index,dst.child>=0)
                }
            }
        }
        val departedApps=flights.filter{it.fromChild<0}.mapTo(hashSetOf()){it.from}
        val arrivedApps=flights.filter{!it.intoFolder}.mapTo(hashSetOf()){it.to}
        return SortVisualPlan(stationary,
            old.indices.filter{old[it]!=null&&it !in stationary&&it !in departedApps},
            fresh.indices.filter{fresh[it]!=null&&it !in stationary&&it !in arrivedApps},flights)
    }
}
