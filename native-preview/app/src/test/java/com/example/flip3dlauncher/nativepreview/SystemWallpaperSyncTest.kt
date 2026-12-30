package com.example.flip3dlauncher.nativepreview
import org.junit.Assert.*
import org.junit.Test
class SystemWallpaperSyncTest{
    @Test fun boundedStaticWallpaperPreservesAspect(){
        assertEquals(Pair(720,1280),SystemWallpaperSync.dimensions(720,1280))
        assertEquals(Pair(648,1440),SystemWallpaperSync.dimensions(1080,2400))
        assertEquals(Pair(1440,810),SystemWallpaperSync.dimensions(2560,1440))
        assertEquals(Pair(1,1),SystemWallpaperSync.dimensions(0,0))
    }
}
