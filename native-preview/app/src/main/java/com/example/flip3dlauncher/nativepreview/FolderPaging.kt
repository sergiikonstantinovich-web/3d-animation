package com.example.flip3dlauncher.nativepreview

/** Folder page calculations use absolute child positions; no item is moved by paging. */
internal object FolderPaging {
    const val SIZE=15
    fun count(total:Int)=((total.coerceAtLeast(0)+SIZE-1)/SIZE).coerceAtLeast(1)
    fun clamp(page:Int,total:Int)=page.coerceIn(0,count(total)-1)
    fun start(page:Int,total:Int)=clamp(page,total)*SIZE
    fun visible(page:Int,total:Int)=(total-start(page,total)).coerceIn(0,SIZE)
    fun child(page:Int,cell:Int,total:Int):Int? =
        if(cell in 0 until visible(page,total))start(page,total)+cell else null
    fun rows(total:Int)=((total.coerceIn(1,SIZE)+2)/3).coerceIn(1,5)
}
