package com.example.flip3dlauncher.nativepreview
import org.junit.Assert.*
import org.junit.Test
class FantasyMotionTest {
    @Test fun moonTransitionsFromDarkToFullRedByTiltNotClock(){
        assertEquals(0f,FantasyMotion.moonRed(-1f),0f)
        assertEquals(0f,FantasyMotion.moonRed(0f),0f)
        assertEquals(.5f,FantasyMotion.moonRed(.5f),.0001f)
        assertEquals(1f,FantasyMotion.moonRed(1f),0f)
        assertEquals(1f,FantasyMotion.moonRed(5f),0f)
        assertEquals(0f,FantasyMotion.moonRed(Float.NaN),0f)
    }
    @Test fun eclipseLightSpreadsFromRightRimWithFeatherAndNoDoubleFlash(){
        val xs=listOf(0f,.25f,.5f,.75f,1f)
        for(x in xs){
            assertEquals(0f,FantasyMotion.moonWipeAlpha(0f,x),.0001f)
            assertEquals(1f,FantasyMotion.moonWipeAlpha(1f,x),.0001f)
            val phases=(0..20).map{FantasyMotion.moonWipeAlpha(it/20f,x)}
            assertTrue(phases.zipWithNext().all{(p,n)->n>=p})
        }
        val middle=xs.map{FantasyMotion.moonWipeAlpha(.5f,it)}
        assertEquals(0f,middle.first(),0f)
        assertEquals(1f,middle.last(),.0001f)
        assertTrue(middle.any{it>0f&&it<1f})
        assertTrue(middle.zipWithNext().all{(p,n)->n>=p})
    }
    @Test fun spearAndFlowRespondToTiltAndFlowAdvances(){
        assertEquals(0f,FantasyMotion.spearGlow(0f,0f),0f)
        assertEquals(1f,FantasyMotion.spearGlow(1f,0f),0f)
        assertTrue(FantasyMotion.spearGlow(.5f,.5f)>0f)
        assertEquals(0f,FantasyMotion.capeSheen(0f,0f),0f)
        assertEquals(1f,FantasyMotion.capeSheen(1f,0f),0f)
        assertNotEquals(FantasyMotion.capePhase(-.5f,0f),FantasyMotion.capePhase(.5f,0f))
        assertTrue(FantasyMotion.flowStrength(1f,0f)>FantasyMotion.flowStrength(0f,0f))
        assertNotEquals(FantasyMotion.flowPhase(100L,0f,0f,1600L),FantasyMotion.flowPhase(100L,0f,1f,1600L))
        assertNotEquals(FantasyMotion.flowPhase(100L,0f,0f,1600L),FantasyMotion.flowPhase(500L,0f,0f,1600L))
        assertTrue(FantasyMotion.flowPhase(100L,-1f,-1f,1600L) in 0f..1f)
    }
}
