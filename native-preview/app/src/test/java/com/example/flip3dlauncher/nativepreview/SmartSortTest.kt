package com.example.flip3dlauncher.nativepreview

import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject

class SmartSortTest {
    private fun app(id:String,label:String=id,category:Int=-1)=SmartApp(id,label,category)
    @Test fun categoriesPreferSpecificAppsAndKeepUnknowns(){
        assertEquals(SmartCategory.FINANCE,AppClassifier.classify(app("ru.sberbankmobile","СберБанк",7)))
        assertEquals(SmartCategory.FINANCE,AppClassifier.classify(app("com.alfa.test","Альфа-Банк")))
        assertEquals(SmartCategory.FINANCE,AppClassifier.classify(app("ru.tinkoff.investing","Т-Инвестиции")))
        assertEquals(SmartCategory.CRYPTO,AppClassifier.classify(app("com.binance","Binance",7)))
        assertEquals(SmartCategory.CRYPTO,AppClassifier.classify(app("io.metamask","MetaMask — crypto wallet")))
        assertEquals(SmartCategory.AI,AppClassifier.classify(app("com.openai.chatgpt","ChatGPT",7)))
        assertEquals(SmartCategory.AI,AppClassifier.classify(app("org.deepseek.app","DeepSeek")))
        assertEquals(SmartCategory.SPORT,AppClassifier.classify(app("com.huawei.health","Здоровье")))
        assertEquals(SmartCategory.SPORT,AppClassifier.classify(app("com.acme.fitness","Фитнес дома")))
        assertEquals(SmartCategory.COMMUNICATION,AppClassifier.classify(app("org.telegram.messenger","Telegram",4)))
        assertEquals(SmartCategory.SHOPPING,AppClassifier.classify(app("ru.ozon.app.android","Ozon")))
        assertEquals(SmartCategory.YANDEX,AppClassifier.classify(app("ru.yandex.taxi","Go",6)))
        assertEquals(SmartCategory.FOOD,AppClassifier.classify(app("com.ubercab.eats","Uber Eats",6)))
        assertEquals(SmartCategory.VIDEO,AppClassifier.classify(app("com.amazon.avod.thirdpartyclient","Prime Video")))
        assertEquals(SmartCategory.GOOGLE,AppClassifier.classify(app("com.google.android.calendar","Google Calendar",7)))
        assertEquals(SmartCategory.GAMES,AppClassifier.classify(app("com.unknown.arcade","Puzzle",0)))
        assertEquals(SmartCategory.MUSIC,AppClassifier.classify(app("com.acme.musicplayer","Player",1)))
        assertEquals(SmartCategory.OTHER,AppClassifier.classify(app("org.acme.air","Air")))
        assertEquals(SmartCategory.OTHER,AppClassifier.classify(app("com.acme.wallet","Wallet")))
        assertEquals(SmartCategory.FINANCE,AppClassifier.classify(app("ru.random.product","Финуслуги",7)))
        assertEquals(SmartCategory.FINANCE,AppClassifier.classify(app("ru.random.product","Халва-Совкомбанк")))
        assertEquals(SmartCategory.FINANCE,AppClassifier.classify(app("ru.random.product","Народный банк")))
        assertEquals(SmartCategory.GOOGLE,AppClassifier.classify(app("com.google.android.play.games","Google Play Игры",0)))
        assertEquals(SmartCategory.TOOLS,AppClassifier.classify(app("com.random.service","Gaming Center",0)))
        assertEquals(SmartCategory.PHOTO,AppClassifier.classify(app("com.random.creative","3D моделирование",0)))
        assertEquals(SmartCategory.OTHER,AppClassifier.classify(app("ai.unknown.notesapp","Unknown")))
        assertEquals(SmartCategory.OTHER,AppClassifier.classify(app("com.bank.publisher","Weatherly")))
        assertEquals(SmartCategory.OTHER,AppClassifier.classify(app("com.unknown.game.publisher","Unknown")))
        assertEquals(SmartCategory.NEWS,AppClassifier.classify(app("org.acme.reader","Дзен")))
        assertEquals(SmartCategory.SPORT,AppClassifier.classify(app("org.acme.health","HONOR Health")))
        assertEquals(SmartCategory.TOOLS,AppClassifier.classify(app("org.acme.store","RuStore")))
        assertEquals(SmartCategory.TOOLS,AppClassifier.classify(app("com.example.flip3dlauncher.dragpreview","3D Flip")))
        assertEquals(SmartCategory.WORK,AppClassifier.classify(app("org.acme.dev","Code Editor")))
        assertEquals(SmartCategory.OTHER,AppClassifier.classify(app("org.acme.ideality","Idea")))
    }
    private fun sample()=listOf(
        app(PHONE,"Телефон"),app("org.telegram.messenger","Telegram"),
        app("ru.sberbankmobile","СберБанк"),app("ru.tinkoff.investing","Инвестиции"),
        app("com.openai.chatgpt","ChatGPT"),app("com.deepseek.chat","DeepSeek"),
        app("com.binance","Binance"),app("io.metamask","MetaMask"),
        app("com.strava","Strava"),app("com.myfitnesspal.android","MyFitnessPal"),
        app("unknown","Неизвестное"),app("dock.a","Dock A"),app("dock.b","Dock B")
    )
    private fun setup(apps:List<SmartApp>):Workspace{
        val w=Workspace()
        w.dock[1]=Item.App(PHONE)
        w.dock[4]=Item.Folder("existing_dock","Мой док",mutableListOf("dock.a","dock.b"))
        w.pages[0][7]=Item.Folder("old","Личное",mutableListOf("ru.sberbankmobile","com.openai.chatgpt"))
        w.pages.add(w.blank())
        w.pages[1][12]=Item.App("org.telegram.messenger")
        w.pages[1][14]=Item.App("ru.tinkoff.investing")
        w.pages[1][23]=Item.App("com.deepseek.chat")
        w.pages.add(w.blank())
        w.pages[2][19]=Item.Folder("mixed","Разное",mutableListOf("com.binance","com.strava","io.metamask"))
        w.pages[2][20]=Item.App("unknown")
        w.pages[2][21]=Item.App("com.myfitnesspal.android")
        w.active=2;w.nextFolder=11
        assertEquals(apps.map{it.id}.toSet(),SmartSorter.allIds(w).toSet())
        return w
    }
    @Test fun previewIsPureAndApplyPreservesManualFoldersDockAndApps(){
        val apps=sample()
        val w=setup(apps)
        val before=w.json()
        val plan=requireNotNull(SmartSorter.plan(w,apps))
        assertEquals(before,w.json()) // opening/then cancelling the preview cannot mutate.
        assertEquals(2,plan.pageCount)
        assertEquals(3,plan.dockAppCount)
        assertEquals(10,plan.desktopAppCount)
        assertEquals(0,plan.folderCount)
        assertEquals(listOf("Финансы","AI","Спорт","Общение"),plan.groups.map{it.title})
        val target=requireNotNull(SmartSorter.apply(plan,w,apps.map{it.id}.toSet()))
        assertEquals(before,w.json()) // preparing apply is also pure until durable persistence.
        assertEquals(w.dock,target.dock)
        assertNotSame(w.dock[4],target.dock[4])
        assertEquals(1,target.active)
        assertEquals(2,target.pages.size)
        assertEquals(listOf(6,1),target.pages.map{row->row.count{it!=null}})
        val ids=SmartSorter.allIds(target)
        assertEquals(apps.size,ids.size)
        assertEquals(apps.map{it.id}.toSet(),ids.toSet())
        assertEquals(w.pages[0][7],target.pages[0][7])
        assertEquals(w.pages[2][19],target.pages[1][19])
        assertEquals(Item.App("org.telegram.messenger"),target.pages[0][3])
        assertEquals(Item.App("unknown"),target.pages[0][4])
        SmartSorter.replace(w,target)
        assertEquals(plan.after,w.json())
        // Simulate process restart through the existing saved-layout reader.
        val restarted=Workspace().apply{reconcile(apps.map{it.id},emptyList(),w.json())}
        assertEquals(w.json(),restarted.json())
        val undone=requireNotNull(SmartSorter.undo(plan.before,apps.map{it.id}.toSet()))
        SmartSorter.replace(w,undone)
        assertEquals(before,w.json())
    }
    @Test fun stalePreviewCannotOverwriteManualMoveOrChangedCatalog(){
        val apps=sample()
        val w=setup(apps)
        val plan=requireNotNull(SmartSorter.plan(w,apps))
        assertNull(SmartSorter.apply(plan,w,apps.map{it.id}.toSet()+ "new"))
        assertTrue(w.move(Slot(1,12),Slot(1,11)))
        val afterMove=w.json()
        assertNull(SmartSorter.apply(plan,w,apps.map{it.id}.toSet()))
        assertEquals(afterMove,w.json())
    }
    @Test fun undoAfterAppInstallAndRemovalDoesNotLoseNewApp(){
        val apps=sample()
        val w=setup(apps)
        val plan=requireNotNull(SmartSorter.plan(w,apps))
        val current=apps.map{it.id}.toSet()-"com.openai.chatgpt"+"new.package"
        val restored=requireNotNull(SmartSorter.undo(plan.before,current))
        val ids=SmartSorter.allIds(restored)
        assertEquals(current,ids.toSet())
        assertEquals(current.size,ids.size)
        assertNotNull(restored.locate("new.package"))
        assertNull(restored.locate("com.openai.chatgpt"))
        assertEquals(w.dock,restored.dock)
        assertEquals(Item.App("ru.sberbankmobile"),restored.pages[0][7]) // singleton old folder collapses
    }
    @Test fun veryLargeKnownCategoryHasExactlyOneFolderAndUnknownsRemainVisible(){
        val known=(1..800).map{app("com.unknown.id$it","Банк $it")}
        val w=Workspace().apply{reconcile(known.map{it.id},emptyList(),null)}
        val plan=requireNotNull(SmartSorter.plan(w,known))
        assertEquals(1,plan.pageCount)
        assertEquals(1,plan.groups.size)
        val target=requireNotNull(SmartSorter.apply(plan,w,known.map{it.id}.toSet()))
        val folder=target.pages[0][0] as Item.Folder
        assertEquals("Финансы",folder.title)
        assertEquals(800,folder.apps.size)
        assertEquals(54,FolderPaging.count(folder.apps.size))
        assertEquals(known.map{it.id}.toSet(),SmartSorter.allIds(target).toSet())
        val unknown=(1..800).map{app("unknown.package.id$it","Название $it")}
        val unknownWorkspace=Workspace().apply{reconcile(unknown.map{it.id},emptyList(),null)}
        val unknownPlan=requireNotNull(SmartSorter.plan(unknownWorkspace,unknown))
        val visible=requireNotNull(SmartSorter.apply(unknownPlan,unknownWorkspace,unknown.map{it.id}.toSet()))
        assertEquals(34,unknownPlan.pageCount)
        assertEquals(800,visible.pages.flatten().filterIsInstance<Item.App>().size)
        assertTrue(visible.pages.flatten().filterIsInstance<Item.Folder>().isEmpty())
        assertEquals(unknown.map{it.id}.toSet(),SmartSorter.allIds(visible).toSet())
    }
    @Test fun legacyNumberedFoldersConsolidateAndManualCorrectionsPersistAcrossRepeats(){
        val apps=(1..4).map{app("com.bank.product$it","Банк $it")}+
            (1..3).map{app("com.sport.product$it","Спорт $it")}+
            listOf(app("unknown.one","Заметка?"),app("unknown.two","Неопределённое"))
        val ids=apps.map{it.id}.toSet()
        val w=Workspace()
        w.pages[0][0]=Item.Folder("smart_one","Финансы 1",mutableListOf("com.bank.product1","com.bank.product2"))
        w.pages[0][1]=Item.Folder("smart_two","Финансы 2",mutableListOf("com.bank.product3","com.bank.product4"))
        w.pages[0][2]=Item.Folder("smart_sport","Спорт",mutableListOf("com.sport.product1","com.sport.product2","com.sport.product3"))
        w.pages[0][3]=Item.Folder("custom","Моё",mutableListOf("unknown.one","unknown.two"))
        val first=requireNotNull(SmartSorter.plan(w,apps))
        SmartSorter.replace(w,requireNotNull(SmartSorter.apply(first,w,ids)))
        assertEquals(1,w.pages.flatten().filterIsInstance<Item.Folder>().count{it.title=="Финансы"})
        assertEquals(4,(w.get(Slot(0,0)) as Item.Folder).apps.size)
        val sportBefore=w.locate("com.sport.product1")!!
        assertTrue(w.move(requireNotNull(w.locate("com.bank.product1")),Slot(sportBefore.page,sportBefore.index)))
        assertTrue(w.move(requireNotNull(w.locate("com.bank.product2")),Slot(0,8)))
        val corrected=w.json()
        val second=requireNotNull(SmartSorter.plan(w,apps,first.after,first.manualOverrides))
        SmartSorter.replace(w,requireNotNull(SmartSorter.apply(second,w,ids)))
        assertEquals("SPORT",second.manualOverrides["com.bank.product1"])
        assertEquals("STANDALONE",second.manualOverrides["com.bank.product2"])
        val third=requireNotNull(SmartSorter.plan(w,apps,second.after,second.manualOverrides))
        SmartSorter.replace(w,requireNotNull(SmartSorter.apply(third,w,ids)))
        val sportAfter=w.locate("com.sport.product1")!!
        assertTrue((w.get(Slot(sportAfter.page,sportAfter.index)) as Item.Folder).apps.contains("com.bank.product1"))
        assertEquals(Item.App("com.bank.product2"),w.get(Slot(0,8)))
        assertEquals("Моё",(w.get(Slot(0,3)) as Item.Folder).title)
        assertEquals(ids,SmartSorter.allIds(w).toSet())
        assertEquals(ids.size,SmartSorter.allIds(w).size)
        assertEquals(corrected,requireNotNull(SmartSorter.undo(second.before,ids)).json())
    }
    @Test fun firstFramePrioritizesVisibleFolderPreviewsOnly(){
        val w=Workspace()
        w.dock[0]=Item.Folder("dock","Док",(1..30).map{"dock$it"}.toMutableList())
        w.pages[0][0]=Item.Folder("home","Дом",(1..45).map{"home$it"}.toMutableList())
        w.pages[0][1]=Item.App("single")
        w.pages.add(w.blank().apply{set(0,Item.App("later"))})
        assertEquals((1..9).map{"dock$it"}+(1..9).map{"home$it"}+listOf("single"),w.startupIds())
        w.active=1
        assertEquals((1..9).map{"dock$it"}+listOf("later"),w.startupIds())
        assertEquals(4,w.previewIds(listOf(Item.Folder("small","Мало",mutableListOf("a","b","c","d")))).size)
    }
    @Test fun folderPagingKeepsAbsoluteIndicesAndClampsAfterRemoval(){
        assertEquals(1,FolderPaging.count(9))
        assertEquals(1,FolderPaging.count(15))
        assertEquals(2,FolderPaging.count(16))
        assertEquals(2,FolderPaging.count(19))
        assertEquals(3,FolderPaging.count(31))
        assertEquals(15,FolderPaging.child(1,0,19))
        assertEquals(18,FolderPaging.child(1,3,19))
        assertNull(FolderPaging.child(1,4,19))
        assertEquals(30,FolderPaging.child(2,0,31))
        assertEquals(1,FolderPaging.clamp(2,30))
        assertEquals(0,FolderPaging.clamp(1,15))
        assertEquals(5,FolderPaging.rows(19))
        val w=Workspace()
        val apps=(0..15).map{"app$it"}.toMutableList()
        w.pages[0][0]=Item.Folder("big","Большая",apps)
        val src=Slot(0,0,requireNotNull(FolderPaging.child(1,0,16)))
        assertTrue(w.move(src,Slot(0,1)))
        assertEquals(Item.App("app15"),w.get(Slot(0,1)))
        assertEquals(1,FolderPaging.count((w.get(Slot(0,0)) as Item.Folder).apps.size))
        assertEquals((0..15).map{"app$it"}.toSet(),SmartSorter.allIds(w).toSet())
        val longFolder=(0..18).map{"long$it"}.toMutableList()
        w.pages[0][0]=Item.Folder("long","Большая",longFolder)
        val from=Slot(0,0,requireNotNull(FolderPaging.child(1,0,19)))
        val to=Slot(0,0,requireNotNull(FolderPaging.child(1,3,19)))
        assertTrue(w.reorderFolder(from,to))
        assertEquals(Item.App("long15"),w.get(to))
    }
    @Test fun directApplyKeepsOneStepUndoAndCancelledPlanDoesNotMutate(){
        val apps=sample()
        val ids=apps.map{it.id}.toSet()
        val w=setup(apps)
        val original=w.json()
        val first=requireNotNull(SmartSorter.plan(w,apps))
        val target=requireNotNull(SmartSorter.apply(first,w,ids))
        assertEquals(original,w.json())
        SmartSorter.replace(w,target)
        assertEquals(first.after,w.json())
        val postSort=w.json()
        val cancelled=requireNotNull(SmartSorter.plan(w,apps))
        assertEquals(postSort,w.json()) // closing progress/menu never installs the plan
        val second=requireNotNull(SmartSorter.apply(cancelled,w,ids))
        SmartSorter.replace(w,second)
        val restored=requireNotNull(SmartSorter.undo(cancelled.before,ids))
        assertEquals(postSort,restored.json()) // only the immediately previous layout
        assertEquals(ids,SmartSorter.allIds(restored).toSet())
        assertEquals(ids.size,SmartSorter.allIds(restored).size)
    }
    @Test fun folderCrossPageDragDefersDropAndPreservesAbsolutePositions(){
        val w=Workspace()
        val ids=(0 until 19).map{"cross$it"}
        w.pages[0][0]=Item.Folder("cross","Перенос",ids.toMutableList())
        val src=Slot(0,0,3)
        val turn=DragPageTurn()
        assertTrue(turn.begin(1))
        assertTrue(turn.deferDrop(10f,20f))
        assertEquals(ids,(w.get(Slot(0,0)) as Item.Folder).apps)
        assertEquals(DragPageTurn.Drop(10f,20f),turn.complete())
        val target=requireNotNull(FolderPaging.dropTarget(1,2,19))
        assertEquals(17,target.index)
        assertFalse(target.append)
        assertTrue(w.dropFolderChild(src,Slot(0,0,target.index),target.append))
        assertEquals(Item.App("cross3"),w.get(Slot(0,0,17)))
        assertEquals(Item.App("cross17"),w.get(src))
        assertEquals(ids.toSet(),SmartSorter.allIds(w).toSet())
        assertEquals(ids.size,SmartSorter.allIds(w).size)
        val saved=w.json()
        turn.begin(0);turn.reset() // cancellation never applies a move
        assertEquals(saved,w.json())
        val restarted=Workspace().apply{reconcile(ids,emptyList(),saved)}
        assertEquals(saved,restarted.json())
    }
    @Test fun folderDropOnTrailingEmptyCellAppendsWithoutHolesOrLoss(){
        val w=Workspace()
        val ids=(0 until 18).map{"tail$it"}
        w.dock[0]=Item.Folder("tail","Док",ids.toMutableList())
        val target=requireNotNull(FolderPaging.dropTarget(1,9,18))
        assertEquals(17,target.index)
        assertTrue(target.append)
        assertTrue(w.dropFolderChild(Slot(-1,0,0),Slot(-1,0,target.index),target.append))
        val f=w.get(Slot(-1,0)) as Item.Folder
        assertEquals(ids.drop(1)+ids.first(),f.apps)
        assertFalse(w.dropFolderChild(Slot(-1,0,17),Slot(-1,0,17),true))
        assertNull(FolderPaging.dropTarget(2,0,18))
        assertEquals(ids.toSet(),SmartSorter.allIds(w).toSet())
    }
    @Test fun multipageFolderOwnsHorizontalEdgesButExportsVertically(){
        for(total in listOf(1,12,15)){
            assertTrue(FolderPaging.ownsDrag(total,true,true))
            assertFalse(FolderPaging.ownsDrag(total,false,true))
            assertFalse(FolderPaging.ownsDrag(total,true,false))
        }
        for(total in listOf(16,18,31,800)){
            assertTrue(FolderPaging.ownsDrag(total,true,true))
            assertTrue(FolderPaging.ownsDrag(total,false,true))
            assertFalse(FolderPaging.ownsDrag(total,true,false))
            assertFalse(FolderPaging.ownsDrag(total,false,false))
        }
    }
    @Test fun wholeDesktopFoldersSwapWithoutMergingOrLosingMetadata(){
        val w=Workspace()
        val a=Item.Folder("alpha","Первая",mutableListOf("a2","a1","a3"))
        val b=Item.Folder("beta","Вторая",mutableListOf("b1","b2"))
        w.pages[0][0]=a;w.pages[0][1]=b
        w.pages.add(w.blank());w.pages[1][5]=Item.App("pinned")
        w.dock[3]=Item.App("dock")
        val ids=SmartSorter.allIds(w).toSet()
        assertTrue(w.move(Slot(0,0),Slot(0,1)))
        assertSame(b,w.get(Slot(0,0)));assertSame(a,w.get(Slot(0,1)))
        assertTrue(w.move(Slot(0,1),Slot(1,0))) // move into blank
        assertTrue(w.move(Slot(0,0),Slot(1,0))) // swap across pages
        assertSame(a,w.get(Slot(0,0)));assertSame(b,w.get(Slot(1,0)))
        assertEquals(listOf("a2","a1","a3"),a.apps)
        assertEquals(listOf("b1","b2"),b.apps)
        assertEquals("Первая",a.title);assertEquals("Вторая",b.title)
        assertTrue(w.move(Slot(0,0),Slot(1,5))) // complete folder and ordinary app swap
        assertEquals(Item.App("pinned"),w.get(Slot(0,0)))
        assertSame(a,w.get(Slot(1,5)))
        assertEquals(Item.App("dock"),w.dock[3])
        assertEquals(ids,SmartSorter.allIds(w).toSet())
        assertEquals(ids.size,SmartSorter.allIds(w).size)
        val saved=w.json()
        val restored=Workspace().apply{reconcile(ids,emptyList(),saved)}
        assertEquals(saved,restored.json())
        // The separate app-to-folder path still appends as before.
        assertTrue(restored.move(Slot(0,0),Slot(1,5)))
        val receiving=restored.locate("pinned")!!
        assertEquals(listOf("a2","a1","a3","pinned"),(restored.get(Slot(receiving.page,receiving.index)) as Item.Folder).apps)
    }
    @Test fun rejectsIncompleteDuplicateAndInvalidInputsWithoutMutations(){
        val apps=sample();val w=setup(apps);val before=w.json()
        assertNull(SmartSorter.plan(w,apps+apps.first()))
        assertNull(SmartSorter.plan(w,apps.filter{it.id!="unknown"}))
        assertNull(SmartSorter.plan(w,emptyList()))
        assertNull(SmartSorter.undo("bogus",apps.map{it.id}.toSet()))
        assertEquals(before,w.json())
    }
    @Test fun publisherFirstAcrossPurposesWithoutLabelOrNamespaceLookalikes(){
        val apps=listOf(
            app("com.android.chrome","Chrome",8),app("com.google.android.gm","Gmail",4),
            app("com.google.android.apps.photos","Фото",3),app("com.google.android.youtube","YouTube",2),
            app("com.google.android.apps.bard","Gemini"),app("com.google.android.calendar","Календарь"),
            app("ru.yandex.yandexmaps","Карты",6),app("ru.yandex.music","Музыка",1),
            app("com.yandex.browser","Браузер",8),app("ru.yandex.mail","Почта"),
            app("com.microsoft.office.outlook","Outlook",4),app("com.microsoft.skydrive","OneDrive",7),
            app("com.microsoft.teams","Teams",4),app("com.microsoft.copilot","Copilot"),
            app("ru.sberbankmobile","Сбербанк"),app("org.telegram.messenger","Telegram"),
            app("org.unknown.gmap","Google Maps"),app("com.google.androidish.fake","Unknown"),
            app("ru.yandexish.fake","Unknown"),app("com.microsofted.fake","Unknown"),
            app("com.android.settings","Настройки"),app("org.acme.google","Google")
        )
        val ids=apps.map{it.id}.toSet()
        assertEquals(SmartCategory.TRANSPORT,AppClassifier.classify(apps[16])) // purpose, never identity
        for(index in listOf(17,18,19,21))assertNull(PublisherClassifier.classify(apps[index].id))
        assertNull(PublisherClassifier.classify("com.android.settings"))
        val w=Workspace().apply{reconcile(ids.sorted(), emptyList(),null)}
        val before=w.json()
        val first=requireNotNull(SmartSorter.plan(w,apps))
        val target=requireNotNull(SmartSorter.apply(first,w,ids))
        val folders=target.pages.flatten().filterIsInstance<Item.Folder>().associateBy{it.title}
        assertEquals(apps.take(6).map{it.id}.toSet(),folders.getValue("Google").apps.toSet())
        assertEquals(apps.subList(6,10).map{it.id}.toSet(),folders.getValue("Яндекс").apps.toSet())
        assertEquals(apps.subList(10,14).map{it.id}.toSet(),folders.getValue("Microsoft").apps.toSet())
        assertEquals(before,w.json())
        assertEquals(first.after,requireNotNull(SmartSorter.plan(w,apps.reversed())).after)
        assertEquals(ids,SmartSorter.allIds(target).toSet())
        assertEquals(ids.size,SmartSorter.allIds(target).size)
        assertEquals(before,requireNotNull(SmartSorter.undo(first.before,ids)).json())
    }
    @Test fun publisherGroupingRetainsManualFoldersCorrectionsAndDock(){
        val apps=listOf(app("com.google.android.gm","Gmail"),app("com.google.android.youtube","YouTube"),
            app("com.google.android.apps.photos","Фото"),app("com.google.android.calendar","Календарь"),
            app("com.android.chrome","Chrome"),app("ru.yandex.music","Яндекс Музыка"),
            app("ru.yandex.yandexmaps","Яндекс Карты"),app("com.microsoft.teams","Teams"),
            app("com.microsoft.office.outlook","Outlook"),app("private.app","Private"))
        val ids=apps.map{it.id}.toSet()
        val w=Workspace()
        val custom=Item.Folder("manual_abc","Личное",mutableListOf("com.google.android.gm","private.app"))
        w.pages[0][9]=custom
        w.dock[2]=Item.App("com.android.chrome")
        apps.filter{it.id !in custom.apps&&it.id!="com.android.chrome"}.forEachIndexed{i,app->w.pages[0][i]=Item.App(app.id)}
        val first=requireNotNull(SmartSorter.plan(w,apps))
        SmartSorter.replace(w,requireNotNull(SmartSorter.apply(first,w,ids)))
        val photo=w.locate("com.google.android.apps.photos")!!
        val yandex=w.locate("ru.yandex.music")!!
        assertTrue(w.move(photo,Slot(yandex.page,yandex.index))) // a deliberate override
        val loose=w.locate("com.google.android.youtube")!!
        assertTrue(w.move(loose,Slot(0,20))) // separate app, not a publisher folder
        val second=requireNotNull(SmartSorter.plan(w,apps,first.after,first.manualOverrides))
        SmartSorter.replace(w,requireNotNull(SmartSorter.apply(second,w,ids)))
        assertEquals("YANDEX",second.manualOverrides["com.google.android.apps.photos"])
        assertEquals("STANDALONE",second.manualOverrides["com.google.android.youtube"])
        assertEquals(custom,w.pages[0][9]);assertEquals(Item.App("com.android.chrome"),w.dock[2])
        val office=w.locate("com.microsoft.teams")!!
        assertTrue(w.rename(Slot(office.page,office.index),"Google"))
        val renamed=requireNotNull(SmartSorter.plan(w,apps,second.after,second.manualOverrides))
        SmartSorter.replace(w,requireNotNull(SmartSorter.apply(renamed,w,ids)))
        val repeated=requireNotNull(SmartSorter.plan(w,apps,renamed.after,renamed.manualOverrides))
        val final=requireNotNull(SmartSorter.apply(repeated,w,ids))
        assertEquals("Google",(final.get(Slot(office.page,office.index)) as Item.Folder).title)
        assertEquals(setOf("com.microsoft.teams","com.microsoft.office.outlook"),(final.get(Slot(office.page,office.index)) as Item.Folder).apps.toSet())
        assertEquals(ids,SmartSorter.allIds(final).toSet());assertEquals(ids.size,SmartSorter.allIds(final).size)
    }
    @Test fun sparseUnknownsAndGeneratedFoldersCompactIntoBalancedEarliestPages(){
        val loose=(1..47).map{app("opaque.app.$it","Название $it")}
        val known=(1..7).map{app("bank.product.$it","Банк $it")}+
            (1..6).map{app("com.google.android.demo$it","Google demo $it")}+
            (1..5).map{app("com.microsoft.demo$it","Microsoft demo $it")}
        val apps=loose+known+app("dock.app","Dock")
        val ids=apps.map{it.id}.toSet()
        val w=Workspace();repeat(11){w.pages.add(w.blank())}
        w.dock[4]=Item.App("dock.app")
        (loose+known).forEachIndexed{i,a->w.pages[(i*7)%12][i/12]=Item.App(a.id)}
        assertEquals(ids,SmartSorter.allIds(w).toSet())
        val before=w.json()
        val plan=requireNotNull(SmartSorter.plan(w,apps))
        val target=requireNotNull(SmartSorter.apply(plan,w,ids))
        assertEquals(listOf(17,17,16),target.pages.map{row->row.count{it!=null}})
        assertEquals(3,target.pages.flatten().filterIsInstance<Item.Folder>().size)
        assertEquals(loose.map{it.id}.toSet(),target.pages.flatten().filterIsInstance<Item.App>().map{it.id}.toSet())
        assertEquals(w.dock,target.dock)
        assertEquals(ids,SmartSorter.allIds(target).toSet())
        assertEquals(ids.size,SmartSorter.allIds(target).size)
        val repeated=requireNotNull(SmartSorter.plan(target,apps,plan.after,plan.manualOverrides))
        assertEquals(target.json(),repeated.after)
        assertEquals(before,requireNotNull(SmartSorter.undo(plan.before,ids)).json())
    }
    @Test fun repeatedSortRespectsActuallyMovedGeneratedFolderAndLooseItem(){
        val unknown=(1..20).map{app("unknown.item.$it","Название $it")}
        val known=(1..4).map{app("bank.item.$it","Банк $it")}
        val apps=known+unknown+app("dock.app","Dock")
        val ids=apps.map{it.id}.toSet()
        val w=Workspace();w.dock[0]=Item.App("dock.app")
        apps.filter{it.id!="dock.app"}.forEachIndexed{i,a->w.pages[0][i]=Item.App(a.id)}
        val first=requireNotNull(SmartSorter.plan(w,apps))
        SmartSorter.replace(w,requireNotNull(SmartSorter.apply(first,w,ids)))
        val originalFolder=w.pages[0].filterIsInstance<Item.Folder>().single()
        val folderId=originalFolder.id
        w.pages.add(w.blank())
        val src=w.locate(known.first().id)!!
        assertTrue(w.move(Slot(src.page,src.index),Slot(1,20)))
        val looseSrc=w.locate(unknown.first().id)!!
        assertTrue(w.move(looseSrc,Slot(1,22)))
        val before=w.json()
        val second=requireNotNull(SmartSorter.plan(w,apps,first.after,first.manualOverrides))
        val sorted=requireNotNull(SmartSorter.apply(second,w,ids))
        assertEquals("PIN",second.manualOverrides["folder-pin:$folderId"])
        assertEquals("STANDALONE",second.manualOverrides[unknown.first().id])
        assertEquals(originalFolder,sorted.get(Slot(1,20)))
        assertEquals(Item.App(unknown.first().id),sorted.get(Slot(1,22)))
        assertEquals(19,sorted.pages[0].count{it!=null})
        assertEquals(2,sorted.pages[1].count{it!=null})
        assertEquals(w.dock,sorted.dock)
        assertEquals(ids,SmartSorter.allIds(sorted).toSet())
        assertEquals(ids.size,SmartSorter.allIds(sorted).size)
        val third=requireNotNull(SmartSorter.plan(sorted,apps,second.after,second.manualOverrides))
        assertEquals(sorted.json(),third.after)
        assertEquals(before,requireNotNull(SmartSorter.undo(second.before,ids)).json())
    }
    @Test fun visualPlanUsesOnlyRealVisibleSourcesAndDestinations(){
        val before=Workspace()
        before.pages[0][0]=Item.App("a")
        before.pages[0][1]=Item.Folder("old","Old",(1..12).map{"member$it"}.toMutableList())
        before.pages[0][2]=Item.App("across")
        before.pages[0][5]=Item.App("fixed")
        before.pages.add(before.blank());before.pages[1][0]=Item.App("incoming")
        val after=Workspace()
        after.pages[0][3]=Item.Folder("new","New",(listOf("a","incoming")+(1..12).map{"member$it"}).toMutableList())
        after.pages[0][5]=Item.App("fixed")
        after.pages.add(after.blank());after.pages[1][0]=Item.App("across")
        val original=before.json()
        val model=SortVisualPlanner.plan(before,after)
        assertEquals(10,model.flights.size) // old lone app and the nine actual miniatures
        assertEquals(SortFlight("a",0,-1,3,true),model.flights.first())
        assertTrue(model.flights.none{it.id in listOf("across","incoming","member10","member11","member12")})
        assertEquals(listOf(1,2),model.departures)
        assertEquals(listOf(3),model.arrivals)
        assertTrue(5 in model.stationary)
        assertEquals(original,before.json())
        assertEquals(SmartSorter.allIds(before).toSet(),SmartSorter.allIds(after).toSet())
        after.active=1
        assertTrue(SortVisualPlanner.plan(before,after).flights.isEmpty())
    }

    @Test fun verifiedStoreAliasesAndClearLabelsClassifyWithoutGuessing(){
        val mappings=listOf(
            Triple("ru.plus.bookmate","Яндекс Книги",SmartCategory.YANDEX),
            Triple("ru.sberbank.investor","СберИнвестиции",SmartCategory.FINANCE),
            Triple("ru.lewis.dbo","МТС Деньги",SmartCategory.FINANCE),
            Triple("ru.domclick.mortgage","Домклик",SmartCategory.FINANCE),
            Triple("ru.oneme.app","MAX",SmartCategory.COMMUNICATION),
            Triple("com.linkedin.android","LinkedIn",SmartCategory.WORK),
            Triple("com.onnex.mesgen","MeshStudio",SmartCategory.PHOTO),
            Triple("com.pinterest","Pinterest",SmartCategory.PHOTO),
            Triple("ru.iiec.pydroid3","Pydroid 3",SmartCategory.WORK),
            Triple("com.ganin.ccode","CCode",SmartCategory.WORK),
            Triple("com.sebbia.youdo","YouDo",SmartCategory.WORK),
            Triple("ru.gosuslugi.goskey","Госключ",SmartCategory.WORK),
            Triple("ru.start.androidmobile","START",SmartCategory.VIDEO),
            Triple("ru.mts.mtstv","КИОН",SmartCategory.VIDEO),
            Triple("ru.ivi.client","Иви",SmartCategory.VIDEO),
            Triple("ctrip.english","Trip.com",SmartCategory.TRANSPORT),
            Triple("ru.tele2.mytele2","t2",SmartCategory.TOOLS),
            Triple("com.hihonor.health","Honor Здоровье",SmartCategory.SPORT),
            Triple("com.muzudre.workout","Street Workout",SmartCategory.SPORT),
            Triple("com.hihonor.android.clone","Device Clone",SmartCategory.TOOLS),
            Triple("com.block.juggle","Block Blast!",SmartCategory.GAMES),
            Triple("com.fiftytwo.kensho_android","Kensho",SmartCategory.GAMES),
            Triple("ru.mygame.skysurvivor","Sky Survivor: Neon Tap",SmartCategory.GAMES),
            Triple("com.hihonor.update.demo","Обновление ПО",SmartCategory.TOOLS),
            Triple("com.hihonor.tips.demo","Советы",SmartCategory.TOOLS),
            Triple("com.hihonor.mirror.demo","Зеркало",SmartCategory.TOOLS),
            Triple("local.test.rec","Диктофон",SmartCategory.TOOLS),
            Triple("local.test.video","Видеоплеер",SmartCategory.VIDEO),
            Triple("local.test.study","FRM Exam Practice",SmartCategory.LEARNING),
            Triple("local.test.news","Дзен",SmartCategory.NEWS)
        )
        mappings.forEach{(id,title,category)->assertEquals(title,category,AppClassifier.classify(app(id,title)))}
        assertEquals(SmartCategory.OTHER,AppClassifier.classify(app("unknown.app.mobile","Мобайл")))
        assertEquals(SmartCategory.OTHER,AppClassifier.classify(app("unknown.app.start","START")))
        assertEquals(SmartCategory.OTHER,AppClassifier.classify(app("unknown.app.max","MAX")))
        assertEquals(SmartCategory.OTHER,AppClassifier.classify(app("unknown.app.mirror","Зеркало")))
        val apps=mappings.map{app(it.first,it.second)}+app("some.unknown","Мобайл")
        val ids=apps.map{it.id}.toSet()
        val w=Workspace().apply{reconcile(ids.sorted(),emptyList(),null)}
        val plan=requireNotNull(SmartSorter.plan(w,apps))
        val sorted=requireNotNull(SmartSorter.apply(plan,w,ids))
        assertEquals(ids,SmartSorter.allIds(sorted).toSet())
        assertEquals(ids.size,SmartSorter.allIds(sorted).size)
        sorted.pages.forEach{row->assertEquals(row.count{it!=null},row.takeWhile{it!=null}.size)}
        val titles=sorted.pages.flatten().filterIsInstance<Item.Folder>().map{it.title}
        assertEquals(titles.size,titles.toSet().size)
    }
    @Test fun automaticPagePruneIsNotAnIntentionalStandaloneCorrection(){
        val old=Workspace();old.pages[0][0]=Item.App("removed.unknown")
        old.pages.add(old.blank());old.pages[1][3]=Item.App("com.google.android.only")
        val previous=old.json()
        val afterRemoval=Workspace().apply{reconcile(setOf("com.google.android.only"),emptyList(),previous)}
        val apps=listOf(app("com.google.android.only","Google Old"),app("com.google.android.new","Google New"))
        val ids=apps.map{it.id}.toSet()
        val changed=Workspace().apply{reconcile(ids,emptyList(),afterRemoval.json())}
        assertEquals(Slot(0,3),changed.locate("com.google.android.only"))
        val plan=requireNotNull(SmartSorter.plan(changed,apps,previous))
        val sorted=requireNotNull(SmartSorter.apply(plan,changed,ids))
        assertNull(plan.manualOverrides["com.google.android.only"])
        val folder=sorted.pages.flatten().filterIsInstance<Item.Folder>().single()
        assertEquals("Google",folder.title);assertEquals(ids,folder.apps.toSet())
    }
    @Test fun explicitManualMoveSurvivesFreshAutomaticLayoutAndRepeatedSort(){
        val apps=listOf(app("com.google.android.a","Google A"),app("com.google.android.b","Google B"),
            app("com.google.android.c","Google C"),app("unknown","Unknown"))
        val ids=apps.map{it.id}.toSet()
        val w=Workspace().apply{reconcile(ids,emptyList(),null)}
        val first=requireNotNull(SmartSorter.plan(w,apps))
        SmartSorter.replace(w,requireNotNull(SmartSorter.apply(first,w,ids)))
        val moved="com.google.android.a"
        assertTrue(w.move(w.locate(moved)!!,Slot(0,15)))
        val tracked=SmartSorter.recordManualEdit(w,first.manualOverrides,setOf(moved),emptySet())
        assertEquals("STANDALONE",tracked[moved])
        val second=requireNotNull(SmartSorter.plan(w,apps,first.after,tracked,manualTracking=true))
        val sorted=requireNotNull(SmartSorter.apply(second,w,ids))
        assertEquals(Item.App(moved),sorted.pages[0][15])
        assertEquals(ids,SmartSorter.allIds(sorted).toSet())
        val repeat=requireNotNull(SmartSorter.plan(sorted,apps,second.after,second.manualOverrides,manualTracking=true))
        assertEquals(sorted.json(),repeat.after)
        val another=Workspace().also{SmartSorter.replace(it,sorted)}
        another.active=0;assertTrue(SmartSorter.samePlacement(sorted,another))
    }
    @Test fun flattenAllDesktopFoldersKeepsDockAndExactUndoAndFreshSort(){
        for(n in listOf(202,800)){
            val apps=(0 until n).map{app("com.google.android.test$it","Google $it")}
            val ids=apps.map{it.id}.toSet()
            val w=Workspace()
            w.dock[0]=Item.App(apps[0].id);w.dock[3]=Item.Folder("dockFolder","Док",apps.subList(1,3).map{it.id}.toMutableList())
            w.pages[0][7]=Item.Folder("custom","Ручная",apps.subList(3,80).map{it.id}.toMutableList())
            w.pages.add(w.blank())
            w.pages[1][19]=Item.Folder("smart_google","Google",apps.subList(80,n).map{it.id}.toMutableList())
            w.active=1;w.nextFolder=25
            val original=w.json()
            val plan=requireNotNull(SmartSorter.flatten(w,ids))
            val flattened=requireNotNull(SmartSorter.apply(plan,w,ids))
            assertEquals(original,w.json())
            assertEquals(w.dock,flattened.dock);assertNotSame(w.dock[3],flattened.dock[3])
            assertTrue(flattened.pages.flatten().none{it is Item.Folder})
            assertEquals(apps.subList(3,n).map{it.id},flattened.pages.flatten().filterIsInstance<Item.App>().map{it.id})
            val counts=flattened.pages.map{it.count{cell->cell!=null}}
            assertEquals((n-3+PAGE_SIZE-1)/PAGE_SIZE,counts.size)
            assertTrue(counts.maxOrNull()!!-counts.minOrNull()!!<=1)
            flattened.pages.forEach{row->assertEquals(row.count{it!=null},row.takeWhile{it!=null}.size)}
            assertEquals(ids.size,SmartSorter.allIds(flattened).size)
            assertEquals(ids,SmartSorter.allIds(flattened).toSet())
            assertEquals(original,requireNotNull(SmartSorter.undo(plan.before,ids)).json())
            // Clear/rebase state for a fresh sort; flatten is never learned as manual edits.
            val regroup=requireNotNull(SmartSorter.plan(flattened,apps))
            val sorted=requireNotNull(SmartSorter.apply(regroup,flattened,ids))
            val group=sorted.pages.flatten().filterIsInstance<Item.Folder>().single()
            assertEquals("Google",group.title);assertEquals(n-3,group.apps.size)
            assertEquals(flattened.json(),requireNotNull(SmartSorter.undo(regroup.before,ids)).json())
            val tampered=JSONObject(plan.after).apply{getJSONArray("pages").getJSONObject(0).getJSONArray("apps").put(0,JSONObject.NULL)}
            assertNull(SmartSorter.apply(plan.copy(after=tampered.toString()),w,ids))
        }
    }


    @Test fun onlyTrustedSystemToolsBecomeStockAndPublishersWin(){
        val examples=listOf(
            "com.android.deskclock" to "Часы","com.android.calculator2" to "Калькулятор",
            "com.android.documentsui" to "Файлы","com.android.settings" to "Настройки",
            "com.hihonor.thememanager" to "Темы","com.hihonor.android.weather" to "Погода",
            "com.hihonor.android.clone" to "Device Clone","com.huawei.compass" to "Компас",
            "com.huawei.android.hwouc" to "Обновление ПО","com.samsung.android.app.tips" to "Советы",
            "com.miui.securitycenter" to "Диспетчер системы","com.oplus.soundrecorder" to "Диктофон",
            "com.coloros.flashlight" to "Фонарик","com.android.stk" to "SIM Toolkit",
            "com.hihonor.mirror" to "Зеркало","com.hihonor.myhonor" to "Мой HONOR",
            "com.huawei.himovie" to "Видеоплеер")
        for((id,label) in examples)assertEquals("$id should be stock",SmartCategory.STOCK,AppClassifier.classify(SmartApp(id,label,systemApp=true)))
        for((id,label) in examples)assertNotEquals("$id without OS system flag",SmartCategory.STOCK,AppClassifier.classify(SmartApp(id,label,systemApp=false)))
        assertEquals(SmartCategory.GOOGLE,AppClassifier.classify(SmartApp("com.google.android.deskclock","Часы",systemApp=true)))
        assertEquals(SmartCategory.YANDEX,AppClassifier.classify(SmartApp("ru.yandex.weather","Погода",systemApp=true)))
        assertEquals(SmartCategory.MICROSOFT,AppClassifier.classify(SmartApp("com.microsoft.office.outlook","Outlook",systemApp=true)))
        assertNotEquals(SmartCategory.STOCK,AppClassifier.classify(SmartApp("com.ad.vendor.flashlight","Фонарик",systemApp=true)))
        assertNotEquals(SmartCategory.STOCK,AppClassifier.classify(SmartApp("com.hihonor.health","HONOR Здоровье",systemApp=true)))
        assertNotEquals(SmartCategory.STOCK,AppClassifier.classify(SmartApp("com.miui.sponsoredgame","Gaming Partner",platformCategory=0,systemApp=true)))
    }
    @Test fun stockFolderPrioritizesCoreToolsButKeepsManualOrderingAndDock(){
        val apps=listOf(
            SmartApp("com.android.settings","Settings",systemApp=true),
            SmartApp("com.android.documentsui","Files",systemApp=true),
            SmartApp("com.android.calculator2","Calculator",systemApp=true),
            SmartApp("com.android.deskclock","Clock",systemApp=true),
            SmartApp("com.hihonor.android.weather","Weather",systemApp=true),
            SmartApp("com.hihonor.thememanager","Themes",systemApp=true),
            SmartApp(PHONE,"Телефон"),
            SmartApp("com.google.android.apps.photos","Photos",systemApp=true),
            SmartApp("com.google.android.apps.maps","Maps",systemApp=true))
        val ids=apps.map{it.id}
        val w=Workspace().apply{reconcile(ids,listOf(PHONE),null)}
        val plan=SmartSorter.plan(w,apps)!!
        val sorted=SmartSorter.apply(plan,w,ids.toSet())!!
        val folder=sorted.pages.flatten().filterIsInstance<Item.Folder>().single{it.title=="Штатные"}
        assertEquals(listOf("com.android.deskclock","com.android.calculator2","com.android.documentsui","com.android.settings"),folder.apps.take(4))
        assertEquals(w.dock,sorted.dock)
        assertEquals(ids.toSet(),SmartSorter.allIds(sorted).toSet())
        val reordered=folder.apps.removeAt(4);folder.apps.add(0,reordered)
        val again=SmartSorter.plan(sorted,apps,plan.after,manualTracking=true)!!
        val repeat=SmartSorter.apply(again,sorted,ids.toSet())!!
        assertEquals(folder.apps,repeat.pages.flatten().filterIsInstance<Item.Folder>().single{it.title=="Штатные"}.apps)
    }
}
