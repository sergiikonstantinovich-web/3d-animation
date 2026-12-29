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
    @Test fun rejectedFolderToDockKeepsData(){
        val w=Workspace();val f=Item.Folder("f","Папка 1", mutableListOf("a","b"));w.pages[0][7]=f
        assertFalse(w.move(Slot(0,7),Slot(-1,1)));assertSame(f,w.pages[0][7])
    }
}
