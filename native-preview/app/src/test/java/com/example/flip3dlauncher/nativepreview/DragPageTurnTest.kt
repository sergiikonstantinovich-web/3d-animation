package com.example.flip3dlauncher.nativepreview
import org.junit.Assert.*
import org.junit.Test
class DragPageTurnTest {
    @Test fun rapidReleaseWaitsForExactTarget(){
        val turn=DragPageTurn()
        assertTrue(turn.begin(2));assertFalse(turn.begin(3));assertEquals(2,turn.target)
        assertTrue(turn.deferDrop(100f,200f));assertTrue(turn.inFlight)
        assertEquals(DragPageTurn.Drop(100f,200f),turn.complete());assertFalse(turn.inFlight)
        assertNull(turn.pendingDrop);assertFalse(turn.deferDrop(20f,20f))
    }
    @Test fun holdAcrossSeveralPagesAndCancel(){
        val turn=DragPageTurn()
        assertTrue(turn.begin(1));assertNull(turn.complete());assertTrue(turn.begin(2))
        turn.deferDrop(5f,6f);turn.reset();assertFalse(turn.inFlight);assertNull(turn.complete());assertTrue(turn.begin(0))
    }
    @Test fun droppingOnDestinationAfterLastSourceIconRemovesOnlyEmptyPage(){
        val w=Workspace();w.pages[0][0]=Item.App("a");w.pages.add(w.blank());w.pages[1][10]=Item.App("b")
        val turn=DragPageTurn();assertTrue(turn.begin(1));assertTrue(turn.deferDrop(20f,40f))
        val dest=turn.target!!;assertNotNull(turn.complete());w.active=dest
        assertTrue(w.move(Slot(0,0),Slot(dest,1)));assertEquals(1,w.pages.size)
        assertEquals(Item.App("a"),w.pages[0][1]);assertEquals(Item.App("b"),w.pages[0][10])
    }
}
