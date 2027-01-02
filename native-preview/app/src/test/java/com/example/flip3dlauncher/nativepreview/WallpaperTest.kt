package com.example.flip3dlauncher.nativepreview

import org.junit.Assert.*
import org.junit.Test

class WallpaperTest{
    @Test fun allWallpapersAndThemeRoundTrip(){
        assertEquals(20,Wall.entries.count{it!=Wall.NONE&&!it.swipeOnly})
        assertEquals(27,Wall.entries.count{it!=Wall.NONE})
        assertEquals(7,Wall.entries.count{it.swipeOnly})
        for(w in Wall.entries)assertEquals(w,Wall.from(w.name))
        assertEquals(Wall.NONE,Wall.from("unknown"))
        assertEquals(Wall.ORBIT,Wall.from("ORBIT"))
        assertEquals(Wall.BETWEEN_STATIONS,Wall.from("BETWEEN_STATIONS"))
        assertEquals(Wall.CITY_HURRIES,Wall.from("CITY_HURRIES"))
        assertEquals(Wall.EMERALD_SORCERESS,Wall.from("EMERALD_SORCERESS"))
        assertTrue(Wall.EMERALD_SORCERESS.angularArt)
        assertTrue(Wall.EMERALD_SORCERESS.liveFantasyEffects)
        assertEquals(WallMotionMode.TILT,WallMotionMode.defaultFor(Wall.EMERALD_SORCERESS))
    }
    @Test fun swipePanIsBoundedContinuousAndNeutralForOnePage(){
        assertEquals(0f,swipeParallax(0f,1),0f)
        assertEquals(1f,swipeParallax(0f,3),0f)
        assertEquals(.5f,swipeParallax(.5f,3),.001f)
        assertEquals(0f,swipeParallax(1f,3),0f)
        assertEquals(-1f,swipeParallax(2f,3),0f)
        assertEquals(-1f,swipeParallax(100f,3),0f)
    }
    @Test fun tiltCalibratesSmoothlyAndClamps(){
        val f=TiltFilter()
        assertFalse(f.sample(3f,4f));assertEquals(0f,f.x,0f)
        assertTrue(f.sample(8f,-8f));assertEquals(.18f,f.x,.001f);assertEquals(-.18f,f.y,.001f)
        repeat(150){f.sample(100f,-100f)}
        assertTrue(f.x in 0f..1f);assertTrue(f.y in -1f..0f)
        assertFalse(f.sample(Float.NaN,0f))
        f.reset();f.sample(-3f,8f);assertEquals(0f,f.x,0f);assertEquals(0f,f.y,0f)
    }
}
