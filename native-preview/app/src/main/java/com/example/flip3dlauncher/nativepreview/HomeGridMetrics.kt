package com.example.flip3dlauncher.nativepreview

import kotlin.math.*

/** Desktop geometry shared by Deck's icon renderer and the responsive top toolbar. */
internal object HomeGridMetrics {
    fun side(density:Float)=15f*density
    fun top(density:Float)=65f*density
    fun bottomPadding(height:Float,density:Float)=if(height/density<580f)108f*density else 130f*density
    fun baseIconSize(cellWidth:Float,cellHeight:Float,density:Float)=
        min(58f*density,min(cellWidth-6f*density,cellHeight-28f*density)).coerceAtLeast(1f)
    fun iconSize(cellWidth:Float,cellHeight:Float,density:Float)=baseIconSize(cellWidth,cellHeight,density)*.8f
    /** Dock follows the actual desktop rendering size, not a separate dp constant. */
    fun dockIconSize(gridCellWidth:Float,gridCellHeight:Float,dockCellWidth:Float,dockCellHeight:Float,density:Float)=
        min(iconSize(gridCellWidth,gridCellHeight,density),min(dockCellWidth-6f*density,dockCellHeight-18f*density)).coerceAtLeast(.8f)
    fun headerInset(width:Int,height:Int,density:Float):Int{
        val side=side(density)
        val top=top(density)
        val bottom=max(top+6f,height-bottomPadding(height.toFloat(),density))
        val cellWidth=(width-2*side)/4f
        val cellHeight=(bottom-top)/6f
        return (side+(cellWidth-iconSize(cellWidth,cellHeight,density))/2f).roundToInt().coerceIn(0,(width/2-2).coerceAtLeast(0))
    }
    /** Four buttons fit exactly between the icon boundaries, with equal gaps. */
    fun buttonWidths(width:Int,gap:Int,sortDesired:Int,labels:List<Int>):List<Int>{
        require(labels.size==3)
        val available=(width-3*gap).coerceAtLeast(4)
        val sort=sortDesired.coerceIn(1,(available/3).coerceAtLeast(1))
        val rest=available-sort
        val sum=labels.sum().coerceAtLeast(1)
        val result=mutableListOf(sort)
        var used=0
        labels.forEachIndexed{i,desired->
            val size=if(i==labels.lastIndex)rest-used else if(sum<=rest)desired+(rest-sum)/3 else (rest.toFloat()*desired/sum).roundToInt()
            val bounded=size.coerceIn(1,rest-used-(labels.lastIndex-i))
            result.add(bounded);used+=bounded
        }
        return result
    }
}
