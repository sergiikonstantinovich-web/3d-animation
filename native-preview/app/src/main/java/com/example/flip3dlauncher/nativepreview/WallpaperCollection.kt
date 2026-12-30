package com.example.flip3dlauncher.nativepreview

/** Group original artwork without changing wall IDs or saved preferences. */
internal enum class WallpaperCollection(val title:String){
    GRAPHICS("3D графика"), ART("Арт");
    fun walls()=Wall.entries.filter{of(it)==this}
    companion object{
        fun of(wall:Wall)=if(wall==Wall.MOON_MAIDEN)ART else GRAPHICS
    }
}
