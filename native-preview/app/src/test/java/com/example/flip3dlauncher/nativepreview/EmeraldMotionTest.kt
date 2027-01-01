package com.example.flip3dlauncher.nativepreview

import org.junit.Assert.*
import org.junit.Test

class EmeraldMotionTest{
    @Test fun neutralIsExactlyFixedAndNormalTiltHasVisibleLightResponse(){
        assertEquals(0f,EmeraldMotion.power(0f,0f),0f)
        assertEquals(0f,EmeraldMotion.forestX(0f),0f)
        assertEquals(0f,EmeraldMotion.forestY(0f),0f)
        var previous=0f
        for(tilt in listOf(.05f,.15f,.30f,.45f,.60f,.85f,1f)){
            val value=EmeraldMotion.power(tilt,0f)
            assertTrue(value>=previous)
            assertEquals(value,EmeraldMotion.power(-tilt,0f),0f)
            previous=value
        }
        assertTrue(EmeraldMotion.power(.45f,.45f)>.7f)
        assertEquals(1f,EmeraldMotion.power(1f,-1f),0f)
        assertEquals(0f,EmeraldMotion.power(Float.NaN,Float.POSITIVE_INFINITY),0f)
    }
    @Test fun farPlaneAndGoldSweepAreBoundedAndContinuous(){
        assertEquals(.0035f,EmeraldMotion.forestX(100f),0f)
        assertEquals(-.0035f,EmeraldMotion.forestX(-100f),0f)
        assertEquals(.0025f,EmeraldMotion.forestY(100f),0f)
        assertEquals(-.0025f,EmeraldMotion.forestY(-100f),0f)
        assertEquals(.5f,EmeraldMotion.wingPhase(0f,0f),.0001f)
        assertTrue(EmeraldMotion.wingPhase(-.5f,.1f)<.5f)
        assertTrue(EmeraldMotion.wingPhase(.5f,-.1f)>.5f)
        assertTrue(EmeraldMotion.wingPhase(100f,100f)<1f)
        assertTrue(EmeraldMotion.wingPhase(-100f,-100f)>=0f)
    }
    @Test fun waterPeriodIsSlowAndLoopsWithoutUnboundedValues(){
        assertEquals(0f,EmeraldMotion.flowPhase(0L,1900L),0f)
        assertEquals(.5f,EmeraldMotion.flowPhase(950L,1900L),.0001f)
        assertEquals(0f,EmeraldMotion.flowPhase(1900L,1900L),0f)
        assertEquals(.5f,EmeraldMotion.flowPhase(2850L,1900L),.0001f)
        assertEquals(.5f,EmeraldMotion.flowPhase(1550L,3100L),.0001f)
    }
}
