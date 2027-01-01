package com.example.flip3dlauncher.nativepreview

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class HomeGridMetricsTest {
    @Test fun headerAlignsWithOuterIconEdgesAcrossPhoneSizes(){
        for((w,h,d) in listOf(Triple(720,1280,2f),Triple(1080,2200,3f),Triple(480,900,1.5f),Triple(640,900,2f))){
            val side=HomeGridMetrics.side(d)
            val top=HomeGridMetrics.top(d)
            val bottom=max(top+6f,h-HomeGridMetrics.bottomPadding(h.toFloat(),d))
            val cw=(w-2*side)/4
            val ch=(bottom-top)/6
            val icon=HomeGridMetrics.iconSize(cw,ch,d)
            val left=side+cw/2-icon/2
            val right=w-side-cw/2+icon/2
            val inset=HomeGridMetrics.headerInset(w,h,d)
            assertTrue(abs(inset-left)<=.51f)
            assertTrue(abs((w-inset)-right)<=.51f)
        }
    }
    @Test fun desktopScaleDoesNotChangeGridOrFolderBaseSize(){
        assertEquals(58f,HomeGridMetrics.baseIconSize(80f,95f,1f),.01f)
        assertEquals(46.4f,HomeGridMetrics.iconSize(80f,95f,1f),.01f)
        assertEquals(15f,HomeGridMetrics.side(1f),0f)
        assertEquals(65f,HomeGridMetrics.top(1f),0f)
    }
    @Test fun equalGapsAndAdaptiveButtonWidthsFitExactly(){
        for(width in listOf(190,220,280,310,450,620)){
            val widths=HomeGridMetrics.buttonWidths(width,5,44,listOf(106,72,75))
            assertEquals(4,widths.size)
            assertTrue(widths.all{it>0})
            assertEquals(width,widths.sum()+15)
            assertEquals(44,widths[0])
            assertTrue(widths[1]>=widths[2])
        }
    }
}
