package com.example.flip3dlauncher.nativepreview

import org.junit.Assert.*
import org.junit.Test

class WallpaperTest{
    @Test fun freeAndPurchasedWallsAreGated(){
        assertTrue(allowedWallpaper(Wall.AURORA,false))
        assertTrue(allowedWallpaper(Wall.NONE,false))
        for(w in Wall.entries.filter{it.paid}){
            assertFalse(allowedWallpaper(w,false))
            assertEquals(Wall.NONE,safeWallpaper(w,false))
            assertEquals(w,safeWallpaper(w,true))
        }
        assertEquals(Wall.NONE,Wall.from("unknown"))
        assertEquals(Wall.ORBIT,Wall.from("ORBIT"))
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
