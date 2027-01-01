package com.example.flip3dlauncher.nativepreview
import org.junit.Assert.*
import org.junit.Test
class BookAlchemyMotionTest{
    @Test fun originalFrameHasNoOverlayButTiltBrightensOnlyRegisteredEffects(){
        assertEquals(0f,BookAlchemyMotion.glow(0f,0f,0L),0f)
        assertTrue(BookAlchemyMotion.glow(1f,0f,1000L)>BookAlchemyMotion.glow(0f,0f,1000L))
        assertTrue(BookAlchemyMotion.tiltPower(.5f,.5f) in 0f..1f)
        assertEquals(0f,BookAlchemyMotion.tiltPower(Float.NaN,0f),0f)
        for(w in listOf(Wall.STAR_MAGE,Wall.MISCHIEVOUS_ALCHEMIST)){
            assertTrue(w.fantasyArt&&w.angularArt&&w.liveFantasyEffects)
            assertFalse(w.photorealArt)
        }
    }
    @Test fun particlesCycleWithoutVisibleHardReset(){
        assertEquals(0f,BookAlchemyMotion.phase(0L,3600L),0f)
        assertEquals(0f,BookAlchemyMotion.phase(3600L,3600L),0f)
        assertEquals(0f,BookAlchemyMotion.envelope(0f),0f)
        assertEquals(0f,BookAlchemyMotion.envelope(1f),.0001f)
        assertTrue(BookAlchemyMotion.envelope(.5f)>.99f)
    }
}
