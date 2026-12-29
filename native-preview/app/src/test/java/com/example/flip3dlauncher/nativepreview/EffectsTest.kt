package com.example.flip3dlauncher.nativepreview

import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test

class EffectsTest {
    @Test fun allTwelveTransitionsHaveFinitePoses(){
        assertEquals(12,effects.size)
        val p=Pose()
        for(effect in effects) for(step in -220..220){
            pose(effect.id,step/100f,1080f,2000f,3f,p)
            assertTrue(listOf(p.x,p.y,p.z,p.scale,p.rx,p.ry,p.rz,p.alpha,p.px,p.py).all{it.isFinite()})
            assertTrue(p.scale>=.2f)
            assertTrue(p.alpha in 0f..1f)
        }
    }
    @Test fun flipNeverReachesEdgeOnSingularity(){
        val p=Pose()
        for(step in -150..150){
            pose("flip",step/100f,1080f,2000f,3f,p)
            assertTrue(abs(p.rx)<=80f)
        }
        pose("flip",0f,1080f,2000f,3f,p)
        assertEquals(0f,p.rx,0.001f)
        assertEquals(1f,p.scale,0.001f)
    }
    @Test fun fanRearFacesRemainVisibleAndSeparated(){
        val p=Pose()
        pose("fan",1f,1080f,2000f,3f,p)
        assertTrue(p.x>1080f*.2f && p.z<0f && p.scale<.85f && p.alpha>0f)
        pose("fan",-1f,1080f,2000f,3f,p)
        assertTrue(p.x< -1080f*.2f && p.z<0f && p.alpha>0f)
        pose("fan",0f,1080f,2000f,3f,p)
        assertEquals(1f,p.scale,0.001f);assertEquals(1f,p.alpha,0.001f)
    }
}
