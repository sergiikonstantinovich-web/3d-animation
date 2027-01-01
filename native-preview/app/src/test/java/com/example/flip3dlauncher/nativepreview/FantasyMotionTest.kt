package com.example.flip3dlauncher.nativepreview
import org.junit.Assert.*
import org.junit.Test
class FantasyMotionTest {
    @Test fun moonTransitionsFromDarkToFullRedByTiltNotClock(){
        assertEquals(1f,FantasyMotion.moonRed(-1f),0f)
        assertEquals(0f,FantasyMotion.moonRed(0f),0f)
        assertEquals(.5f,FantasyMotion.moonRed(.5f),.0001f)
        assertEquals(1f,FantasyMotion.moonRed(1f),0f)
        assertEquals(1f,FantasyMotion.moonRed(5f),0f)
        assertEquals(0f,FantasyMotion.moonRed(Float.NaN),0f)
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
