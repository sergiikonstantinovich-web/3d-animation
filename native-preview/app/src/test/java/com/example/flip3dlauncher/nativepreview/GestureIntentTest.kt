package com.example.flip3dlauncher.nativepreview

import org.junit.Assert.*
import org.junit.Test

class GestureIntentTest {
    @Test fun horizontalGestureCannotBecomeDrawerOnDiagonalRelease(){
        val axis=GestureIntent.choose(GestureAxis.UNDECIDED,40f,8f,10f)
        assertEquals(GestureAxis.HORIZONTAL,axis)
        assertEquals(axis,GestureIntent.choose(axis,35f,120f,10f))
        assertFalse(GestureIntent.opensDrawer(axis,35f,120f,45f))
        val vertical=GestureIntent.choose(GestureAxis.UNDECIDED,5f,50f,10f)
        assertTrue(GestureIntent.opensDrawer(vertical,8f,120f,45f))
        assertFalse(GestureIntent.opensDrawer(vertical,110f,100f,45f))
        assertEquals(GestureAxis.UNDECIDED,GestureIntent.choose(GestureAxis.UNDECIDED,20f,22f,10f))
    }
    @Test fun edgeBandsEnterAndLeaveWithHysteresisOnBothSides(){
        assertEquals(-1,GestureIntent.edge(29f,0f,360f,0,30f,38f))
        assertEquals(-1,GestureIntent.edge(35f,0f,360f,-1,30f,38f))
        assertEquals(0,GestureIntent.edge(39f,0f,360f,-1,30f,38f))
        assertEquals(0,GestureIntent.edge(35f,0f,360f,0,30f,38f))
        assertEquals(1,GestureIntent.edge(331f,0f,360f,0,30f,38f))
        assertEquals(1,GestureIntent.edge(325f,0f,360f,1,30f,38f))
        assertEquals(0,GestureIntent.edge(320f,0f,360f,1,30f,38f))
        assertEquals(-1,GestureIntent.edge(48f,20f,340f,0,29f,37f))
        assertEquals(1,GestureIntent.edge(312f,20f,340f,0,29f,37f))
    }
}
