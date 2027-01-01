package com.example.flip3dlauncher.nativepreview
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*
class AngularTiltFilterTest {
    private fun pose(f:AngularTiltFilter,degrees:Float,n:Int=40){
        val r=degrees*PI.toFloat()/180f
        repeat(n){f.sample(0f,9.81f*cos(r),9.81f*sin(r))}
    }
    @Test fun uprightHandsetNormalPitchUsesZAndReturnsToNeutral(){
        val f=AngularTiltFilter();pose(f,0f,4)
        assertEquals(0f,f.y,0f)
        pose(f,10f)
        assertTrue("10 degree pitch should be obvious",f.y>.55f)
        pose(f,16f)
        assertTrue("16 degree pitch reaches full response",f.y>.98f)
        pose(f,0f);assertEquals(0f,f.y,.002f)
        pose(f,-16f);assertTrue(f.y<-.98f)
    }
    @Test fun calibratesAtActualComfortablePoseAndRejectsNoise(){
        val f=AngularTiltFilter();pose(f,25f,4);assertEquals(0f,f.y,0f)
        pose(f,26f);assertEquals(0f,f.y,.001f)
        pose(f,40f);assertTrue(f.y>.9f)
        assertFalse(f.sample(Float.NaN,0f,0f));assertFalse(f.sample(0f,0f,0f))
        f.reset();pose(f,-30f,4);assertEquals(0f,f.y,0f)
    }
}
