package com.example.flip3dlauncher.nativepreview

import org.junit.Assert.*
import org.junit.Test

class WallpaperCollectionTest {
    @Test fun collectionsKeepAllOriginalWallpapersOnce(){
        val grouped=WallpaperCollection.entries.flatMap{it.walls()}
        assertEquals(Wall.entries.toSet(),grouped.toSet())
        assertEquals(Wall.entries.size,grouped.size)
        assertEquals(listOf(Wall.MOON_MAIDEN),WallpaperCollection.ART.walls())
        assertEquals(7,WallpaperCollection.GRAPHICS.walls().count{it!=Wall.NONE})
        assertTrue(WallpaperCollection.GRAPHICS.walls().contains(Wall.NONE))
        assertEquals(listOf(Wall.SKY_ISLANDS,Wall.CRYSTAL_CAVERN,Wall.NEON_RODS,Wall.NEON_RODS_OUT,Wall.LIGHT_ELEVATOR,Wall.HOLO_RIBBONS,Wall.ASTRAL_DISC),WallpaperCollection.SWIPE.walls())
    }
    @Test fun appliedWallpaperOpensItsCollection(){
        for(w in Wall.entries)assertTrue(WallpaperCollection.of(Wall.from(w.name)).walls().contains(w))
    }
}
