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
    data class Target(val index:Int,val append:Boolean)
    /** Empty cells at the end of a contiguous folder represent appending, not holes. */
    fun dropTarget(page:Int,cell:Int,total:Int):Target?{
        if(total<=0||cell !in 0 until SIZE||page !in 0 until count(total))return null
        val index=page*SIZE+cell
        return if(index<total)Target(index,false) else Target(total-1,true)
    }
    /**
     * In a multipage folder, horizontal motion belongs to its pager even outside
     * the card's side edges. Only crossing a vertical edge exports the child.
     * A one-page folder retains its original all-sides export behavior.
     */
    fun ownsDrag(total:Int,insideX:Boolean,insideY:Boolean)=insideY&&(insideX||count(total)>1)
    fun rows(total:Int)=((total.coerceIn(1,SIZE)+2)/3).coerceIn(1,5)
}
