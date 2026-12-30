package com.example.flip3dlauncher.nativepreview

import org.junit.Assert.*
import org.junit.Test

class WorkspaceTest {
    @Test fun movingLastIconPrunesOnlyEmptyPage(){
        val w=Workspace()
        w.pages[0][4]=Item.App("a")
        w.pages.add(w.blank());w.pages[1][11]=Item.App("b")
        w.pages.add(w.blank());w.pages[2][18]=Item.App("c")
        w.active=1
        assertTrue(w.move(Slot(1,11),Slot(2,1)))
        assertEquals(2,w.pages.size)
        assertEquals(Item.App("a"),w.pages[0][4]);assertEquals(Item.App("b"),w.pages[1][1]);assertEquals(Item.App("c"),w.pages[1][18])
        assertEquals(1,w.active)
    }
    @Test fun dockSwapsAndMovesWithoutLosingApps(){
        val w=Workspace();w.dock[0]=Item.App(PHONE);w.dock[2]=Item.App("b");w.pages[0][3]=Item.App("c")
        assertTrue(w.move(Slot(-1,0),Slot(-1,2)));assertEquals(Item.App("b"),w.dock[0]);assertEquals(Item.App(PHONE),w.dock[2])
        assertTrue(w.move(Slot(0,3),Slot(-1,2)));assertEquals(Item.App("c"),w.dock[2]);assertEquals(Item.App(PHONE),w.pages[0][3])
    }
    @Test fun folderCreatesMovesRenamesAndCollapses(){
        val w=Workspace();w.pages[0][0]=Item.App("a");w.pages[0][1]=Item.App("b");w.pages[0][2]=Item.App("c")
        assertTrue(w.move(Slot(0,0),Slot(0,1)))
        val folder=w.pages[0][1] as Item.Folder;assertEquals(listOf("b","a"),folder.apps);assertEquals("Папка 1",folder.title)
        assertTrue(w.rename(Slot(0,1),"Любимое"))
        assertTrue(w.move(Slot(0,2),Slot(0,1)));assertEquals(3,folder.apps.size)
        assertTrue(w.move(Slot(0,1),Slot(0,5)));assertSame(folder,w.pages[0][5])
        assertTrue(w.move(Slot(0,5,2),Slot(-1,0)))
        assertTrue(w.move(Slot(0,5,1),Slot(0,6)))
        assertEquals(Item.App("b"),w.pages[0][5]);assertEquals(Item.App("a"),w.pages[0][6]);assertEquals(Item.App("c"),w.dock[0])
    }
    @Test fun folderCanMoveIntoDockAndSurviveRestart(){
        val w=Workspace();val f=Item.Folder("f","Папка 1", mutableListOf("a","b","c"));w.pages[0][7]=f;w.nextFolder=2
        w.pages[0][8]=Item.App("d");w.dock[1]=Item.App("e")
        assertTrue(w.move(Slot(0,7),Slot(-1,1)));assertSame(f,w.dock[1]);assertEquals(Item.App("e"),w.pages[0][7])
        assertTrue(w.move(Slot(0,8),Slot(-1,1)));assertEquals(listOf("a","b","c","d"),f.apps)
        assertTrue(w.reorderFolder(Slot(-1,1,0),Slot(-1,1,2)));assertEquals(listOf("c","b","a","d"),f.apps)
        assertEquals(Slot(-1,1,2),w.locate("a"))
        val restored=Workspace().apply{reconcile(listOf("a","b","c","d","e"),emptyList(),w.json())}
        assertEquals(w.json(),restored.json())
        assertTrue(restored.move(Slot(-1,1,2),Slot(0,2)));assertEquals(Item.App("a"),restored.pages[0][2])
    }
    @Test fun reorderDesktopFolderDoesNotMoveOrCollapseIt(){
        val w=Workspace();val f=Item.Folder("f","Папка 1",mutableListOf("a","b","c","d"));w.pages[0][7]=f
        assertTrue(w.reorderFolder(Slot(0,7,0),Slot(0,7,3)));assertEquals(listOf("d","b","c","a"),f.apps)
        assertFalse(w.reorderFolder(Slot(0,7,0),Slot(0,7,9)))
        assertFalse(w.reorderFolder(Slot(0,7,0),Slot(0,8,1)))
        assertSame(f,w.pages[0][7]);assertEquals(1,w.pages.size)
    }
    @Test fun twoMemberDockFolderCollapsesWhenChildLeaves(){
        val w=Workspace();w.dock[3]=Item.Folder("f","Папка 1",mutableListOf("a","b"))
        assertTrue(w.move(Slot(-1,3,0),Slot(0,4)))
        assertEquals(Item.App("b"),w.dock[3]);assertEquals(Item.App("a"),w.pages[0][4])
    }
    @Test fun restartRetainsExactPageCellsFoldersDockAndActivePage(){
        val w=Workspace();w.pages[0][7]=Item.App("a");w.pages.add(w.blank())
        w.pages[1][19]=Item.Folder("f","Избранное",mutableListOf("b","c"))
        w.dock[3]=Item.App(PHONE);w.active=1;w.nextFolder=12
        val restored=Workspace();restored.reconcile(listOf("c","a",PHONE,"b"),listOf(PHONE),w.json())
        assertEquals(w.json(),restored.json())
        val afterInstall=Workspace();afterInstall.reconcile(listOf("c","a",PHONE,"b","new"),listOf(PHONE),restored.json())
        assertEquals(Item.App("a"),afterInstall.pages[0][7]);assertEquals(w.pages[1][19],afterInstall.pages[1][19])
        assertEquals(Item.App(PHONE),afterInstall.dock[3]);assertNotNull(afterInstall.locate("new"))
    }
    @Test fun folderNumbersReuseHolesIncludingDockAndResetWhenAllGone(){
        val w=Workspace();w.nextFolder=99
        w.dock[0]=Item.Folder("f1","Папка 1",mutableListOf("a","b"))
        w.pages[0][0]=Item.Folder("f3","Папка 3",mutableListOf("c","d"))
        w.pages[0][1]=Item.App("e");w.pages[0][2]=Item.App("f")
        assertTrue(w.move(Slot(0,1),Slot(0,2)))
        assertEquals("Папка 2",(w.pages[0][2] as Item.Folder).title)
        assertTrue(w.move(Slot(-1,0,0),Slot(0,3)))
        assertTrue(w.move(Slot(0,0,0),Slot(0,4)))
        assertTrue(w.move(Slot(0,2,0),Slot(0,5)))
        w.pages[0][6]=Item.App("g");w.pages[0][7]=Item.App("h")
        assertTrue(w.move(Slot(0,6),Slot(0,7)))
        assertEquals("Папка 1",(w.pages[0][7] as Item.Folder).title)
    }
    @Test fun startupPrioritizesOnlySavedActivePageAndDock(){
        val w=Workspace()
        w.pages[0][0]=Item.App("later")
        w.pages.add(w.blank());w.pages[1][3]=Item.App("visible")
        w.pages[1][8]=Item.Folder("f","Папка 1",mutableListOf("folder-a","folder-b"))
        w.dock[2]=Item.App(PHONE);w.active=1;w.nextFolder=2
        val restored=Workspace().apply{reconcile(listOf("later","visible","folder-a","folder-b",PHONE),listOf(PHONE),w.json())}
        assertEquals(listOf(PHONE,"visible","folder-a","folder-b"),restored.startupIds())
        assertEquals(w.json(),restored.json())
    }
    @Test fun migratesPublishedWebViewLayoutWithoutShiftingIcons(){
        val old="""{"version":1,"nextFolderNumber":9,"pages":[{"name":"Главная","apps":[null,{"packageName":"a"},null,{"type":"folder","id":"legacy","title":"Папка 8","apps":[{"packageName":"b"},{"packageName":"c"}]}]}],"dock":[null,null,{"packageName":"@launcher:phone"},null,null]}"""
        val w=Workspace();w.reconcile(listOf("a","b","c",PHONE),listOf(PHONE),old)
        assertNull(w.pages[0][0]);assertEquals(Item.App("a"),w.pages[0][1])
        assertEquals(Item.Folder("legacy","Папка 8",mutableListOf("b","c")),w.pages[0][3])
        assertEquals(Item.App(PHONE),w.dock[2]);assertEquals(9,w.nextFolder)
    }
}
