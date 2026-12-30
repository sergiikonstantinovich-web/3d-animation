package com.example.flip3dlauncher.nativepreview

/** Independent wallpaper direction; does not change the desktop gesture or 3D effect. */
internal enum class WallMotionMode(val title:String){
    TILT("Наклон телефона"), HORIZONTAL("Влево / вправо"),
    VERTICAL("Вверх / вниз"), INWARD("В глубину"), OUTWARD("Из глубины"), DIAGONAL("По диагонали"), ROTATE("Вращение");
    companion object{
        fun defaultFor(wall:Wall)=when(wall){
            Wall.NEON_RODS->INWARD;Wall.NEON_RODS_OUT->OUTWARD;Wall.LIGHT_ELEVATOR->VERTICAL
            Wall.HOLO_RIBBONS->DIAGONAL;Wall.ASTRAL_DISC->ROTATE
            Wall.SKY_ISLANDS,Wall.CRYSTAL_CAVERN->HORIZONTAL
            else->TILT
        }
    }
}
/** Each foreground layer travels faster, but never leaves the overscanned bitmap. */
internal fun layerPan(phase:Float,slack:Float,layer:Int):Float=
    phase.coerceIn(-1f,1f)*slack.coerceAtLeast(0f)*.5f*when(layer){0->.22f;1->.52f;else->.92f}

/** Scale from leftmost to rightmost desktop; all zooms stay covered and continuous. */
internal fun layerZoom(mode:WallMotionMode,phase:Float,layer:Int):Float{
    val strength=when(layer){0->.14f;1->.35f;else->.65f}
    val t=(1f-phase.coerceIn(-1f,1f))*.5f
    return when(mode){WallMotionMode.INWARD->1f+t*strength;WallMotionMode.OUTWARD->1f+(1f-t)*strength;else->1f}
}

internal fun layerRotation(mode:WallMotionMode,phase:Float,layer:Int):Float=if(mode==WallMotionMode.ROTATE)phase.coerceIn(-1f,1f)*when(layer){0->3f;1->8f;else->14f} else 0f
