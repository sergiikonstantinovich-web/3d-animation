package com.example.flip3dlauncher.nativepreview
import org.junit.Assert.*
import org.junit.Test
class WallMotionModeTest{
    @Test fun oldWallpapersRetainTiltAndPanoramasHorizontal(){
        for(w in Wall.entries.filter{!it.swipeOnly})assertEquals(WallMotionMode.TILT,WallMotionMode.from(null,w))
        assertEquals(WallMotionMode.HORIZONTAL,WallMotionMode.defaultFor(Wall.SKY_ISLANDS))
        assertEquals(WallMotionMode.INWARD,WallMotionMode.defaultFor(Wall.NEON_RODS))
        for(w in Wall.entries)for(m in WallMotionMode.entries)assertEquals(m,WallMotionMode.from(m.name,w))
    }
    @Test fun panIsDifferentialAndNeverExposesUnpaintedEdge(){
        assertEquals(0f,layerPan(0f,100f,2),0f)
        assertTrue(layerPan(1f,100f,2)>layerPan(1f,100f,1))
        assertEquals(-layerPan(1f,100f,2),layerPan(-1f,100f,2),0f)
        for(i in 0..2) assertTrue(kotlin.math.abs(layerPan(10f,100f,i))<=50f)
    }
    @Test fun zoomDirectionsAreOppositeAndDifferential(){
        assertEquals(1f,layerZoom(WallMotionMode.INWARD,1f,2),0f)
        assertTrue(layerZoom(WallMotionMode.INWARD,-1f,2)>layerZoom(WallMotionMode.INWARD,-1f,0))
        assertEquals(layerZoom(WallMotionMode.INWARD,-1f,2),layerZoom(WallMotionMode.OUTWARD,1f,2),0f)
        assertEquals(1f,layerZoom(WallMotionMode.VERTICAL,-1f,2),0f)
    }
}
