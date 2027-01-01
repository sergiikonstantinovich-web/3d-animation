package com.example.flip3dlauncher.nativepreview

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.max

internal const val PAGE_SIZE = 24
internal const val DOCK_SIZE = 5
internal const val MAX_PAGES = 200
internal const val PHONE = "@launcher:phone"
internal sealed class Item {
    data class App(val id: String): Item()
    data class Folder(val id: String, var title: String, val apps: MutableList<String>): Item()
}
internal data class Slot(val page: Int, val index: Int, val child: Int = -1) // page == -1: dock
internal class Workspace {
    val pages = mutableListOf<MutableList<Item?>>()
    val dock = MutableList<Item?>(DOCK_SIZE){null}
    var nextFolder = 1
    var active = 0
    init { pages.add(blank()) }
    fun blank() = MutableList<Item?>(PAGE_SIZE){null}
    fun get(s: Slot): Item? {
        val v = if(s.page == -1) dock.getOrNull(s.index) else pages.getOrNull(s.page)?.getOrNull(s.index)
        return if(s.child >= 0) (v as? Item.Folder)?.apps?.getOrNull(s.child)?.let{Item.App(it)} else v
    }
    private fun set(s: Slot, item: Item?) {
        if(s.page == -1) dock[s.index] = item else pages[s.page][s.index] = item
    }
    private fun take(s: Slot): Item? {
        val item=get(s) ?: return null
        if(s.child >= 0) {
            val parent=s.copy(child=-1)
            val f=get(parent) as? Item.Folder ?: return null
            f.apps.removeAt(s.child)
            if(f.apps.size < 2) set(parent, f.apps.firstOrNull()?.let{Item.App(it)})
        } else set(s,null)
        return item
    }
    fun firstFree(preferred: Int): Slot? {
        val order=pages.indices.sortedBy{ if(it==preferred) -1 else it }
        for (i in order) { val s=pages[i].indexOf(null); if(s>=0) return Slot(i,s) }
        if(pages.size>=MAX_PAGES) return null
        pages.add(blank()); return Slot(pages.lastIndex,0)
    }
    fun locate(id:String): Slot? {
        for(i in dock.indices) when(val v=dock[i]){
            is Item.App -> if(v.id==id)return Slot(-1,i)
            is Item.Folder -> {val k=v.apps.indexOf(id);if(k>=0)return Slot(-1,i,k)}
            else -> {}
        }
        for(p in pages.indices) for(i in pages[p].indices) when(val v=pages[p][i]){
            is Item.App -> if(v.id==id)return Slot(p,i)
            is Item.Folder -> {val k=v.apps.indexOf(id);if(k>=0)return Slot(p,i,k)}
            else -> {}
        }
        return null
    }
    fun reorderFolder(src:Slot,dst:Slot):Boolean{
        if(src.child<0||dst.child<0||src.page!=dst.page||src.index!=dst.index||src.child==dst.child)return false
        val f=get(src.copy(child=-1)) as? Item.Folder?:return false
        if(src.child !in f.apps.indices||dst.child !in f.apps.indices)return false
        java.util.Collections.swap(f.apps,src.child,dst.child)
        return true
    }
    /** Preserve existing swap semantics for occupied cells; an empty trailing cell appends. */
    fun dropFolderChild(src:Slot,dst:Slot,append:Boolean):Boolean{
        if(!append)return reorderFolder(src,dst)
        if(src.child<0||src.page!=dst.page||src.index!=dst.index)return false
        val f=get(src.copy(child=-1)) as? Item.Folder?:return false
        if(src.child !in f.apps.indices||dst.child!=f.apps.lastIndex||src.child==f.apps.lastIndex)return false
        val id=f.apps.removeAt(src.child)
        f.apps.add(id)
        return true
    }
    fun move(src:Slot,dst:Slot):Boolean {
        if(dst.child>=0)return reorderFolder(src,dst)
        val item=get(src) ?: return false
        if(src==dst || (src.page==dst.page && src.index==dst.index))return false
        if(dst.page==-1 && dst.index !in dock.indices || dst.page>=0 && (dst.page !in pages.indices || dst.index !in 0 until PAGE_SIZE) || dst.page < -1)return false
        val other=get(dst)
        // A complete desktop folder swaps with any occupied desktop cell, never merges.
        // Reverse app-to-folder drops still append below; dock rules are untouched.
        if(src.page>=0&&dst.page>=0&&src.child<0&&item is Item.Folder&&other!=null){
            set(src,other);set(dst,item);prune();return true
        }
        if(item is Item.Folder && dst.page>=0 && other!=null)return false
        if(dst.page==-1 && other!=null && other !is Item.Folder && src.child>=0 && pages.size>=MAX_PAGES && pages.none{it.contains(null)})return false
        take(src)
        if(item is Item.App && other is Item.Folder){
            if(item.id !in other.apps)other.apps.add(item.id)
        }else if(dst.page==-1){
            set(dst,item)
            if(other!=null) {
                val back=if(src.child<0)src else firstFree(active)
                if(back!=null) set(back,other)
            }
        } else when {
            other==null -> set(dst,item)
            item is Item.App && other is Item.App -> set(dst,Item.Folder("folder_"+java.util.UUID.randomUUID(),"Папка "+firstFreeFolderNumber(), mutableListOf(other.id,item.id)))
            else -> return false
        }
        prune();return true
    }
    fun moveToDesktop(src:Slot):Boolean {
        val target=firstFree(active)?:return false
        return move(src,target)
    }
    fun rename(slot:Slot,title:String):Boolean {
        val f=get(slot) as? Item.Folder ?: return false
        val t=title.trim().take(24).ifEmpty{f.title}
        val proposed=if(t.equals("Папка",true))"Папка "+firstFreeFolderNumber(f) else t
        val n=folderNum(proposed)
        if(n>0 && (dock+pages.flatten()).filterIsInstance<Item.Folder>().any{it!==f && folderNum(it.title)==n})return false
        f.title=if(n>0)"Папка $n" else proposed
        nextFolder=max(nextFolder,n+1)
        return true
    }
    private fun firstFreeFolderNumber(except:Item.Folder?=null):Int{
        val used=(dock+pages.flatten()).filterIsInstance<Item.Folder>().filter{it!==except}.map{folderNum(it.title)}.toHashSet()
        var n=1
        while(n in used)n++
        nextFolder=max(nextFolder,n+1)
        return n
    }
    private fun folderNum(t:String) = Regex("^папка\\s+(\\d+)$",RegexOption.IGNORE_CASE).matchEntire(t.trim())?.groupValues?.get(1)?.toIntOrNull()?.takeIf{it in 1..1000000000} ?: 0
    fun prune(){
        val old=active.coerceIn(0,pages.lastIndex.coerceAtLeast(0))
        val indices=pages.indices.filter{p->pages[p].any{it!=null}}
        if(indices.isEmpty()){pages.clear();pages.add(blank());active=0;return}
        val kept=indices.map{pages[it]}
        pages.clear();pages.addAll(kept)
        active=indices.indexOfFirst{it>=old}.let{if(it<0)pages.lastIndex else it}
    }
    fun reconcile(ids:Collection<String>, defaults:List<String>, saved:String?){
        val valid=ids.toSet();val used=mutableSetOf<String>()
        fun app(id:String?):Item.App? = if(id!=null && id in valid && used.add(id))Item.App(id) else null
        val o=runCatching{JSONObject(saved ?: "")}.getOrNull()?.takeIf{it.optInt("version")==1 && it.optJSONArray("pages")!=null}
        pages.clear();dock.indices.forEach{dock[it]=null}
        nextFolder=o?.optInt("nextFolderNumber",1)?.coerceIn(1,1000000001) ?: 1
        if(o!=null){
            val d=o.optJSONArray("dock")
            val p=o.optJSONArray("pages")!!
            fun reserveName(v:JSONObject?){val n=folderNum(v?.optString("title").orEmpty());nextFolder=max(nextFolder,n+1)}
            for(i in dock.indices)reserveName(d?.optJSONObject(i))
            for(pi in 0 until p.length().coerceAtMost(MAX_PAGES)){val a=p.optJSONObject(pi)?.optJSONArray("apps")?:continue;for(si in 0 until minOf(a.length(),PAGE_SIZE))reserveName(a.optJSONObject(si))}
            val folderIds=mutableSetOf<String>();val names=mutableSetOf<Int>()
            fun unpack(v:JSONObject?):Item?{
                if(v==null)return null
                if(v.optString("type")!="folder")return app(v.optString("packageName"))
                val subs=v.optJSONArray("apps")?:JSONArray()
                val members=(0 until subs.length()).mapNotNull{app(subs.optJSONObject(it)?.optString("packageName"))?.id}.toMutableList()
                if(members.size<2)return members.firstOrNull()?.let{Item.App(it)}
                var id=v.optString("id");if(id.isBlank()||!folderIds.add(id)){id="folder_"+java.util.UUID.randomUUID();folderIds.add(id)}
                var title=v.optString("title","Папка").take(24);val n=folderNum(title)
                if(title.equals("Папка",true)||n>0&&!names.add(n))title="Папка "+nextFolder++
                else if(n>0)nextFolder=max(nextFolder,n+1)
                return Item.Folder(id,title,members)
            }
            for(i in dock.indices)dock[i]=unpack(d?.optJSONObject(i))
            for(pi in 0 until p.length().coerceAtMost(MAX_PAGES)){
                val a=p.optJSONObject(pi)?.optJSONArray("apps");val row=blank()
                for(si in row.indices)row[si]=unpack(a?.optJSONObject(si))
                pages.add(row)
            }
            active=o.optInt("active",0)
        }else{
            defaults.take(DOCK_SIZE).forEachIndexed{i,id->dock[i]=app(id)}
            active=0
        }
        if(pages.isEmpty())pages.add(blank())
        if(PHONE in valid && PHONE !in used){val i=dock.indexOf(null);if(i>=0)dock[i]=app(PHONE)}
        for(id in ids){if(id in used)continue;val s=firstFree(0)?:break;set(s,app(id))}
        prune()
    }
    /** Only icons that are actually visible in a closed folder preview. */
    fun previewIds(items:List<Item?>):List<String> = items.flatMap{
        when(it){is Item.App->listOf(it.id);is Item.Folder->it.apps.take(if(it.apps.size<=4)4 else 9);null->emptyList()}
    }.distinct()
    /** First-frame/dock icons, excluding hidden members of large folders. */
    fun startupIds():List<String> = previewIds(dock+pages[active.coerceIn(0,pages.lastIndex)])
    fun json():String {
        fun pack(item:Item?):Any = when(item){
            is Item.App->JSONObject().put("packageName",item.id)
            is Item.Folder->JSONObject().put("type","folder").put("id",item.id).put("title",item.title)
                .put("apps",JSONArray(item.apps.map{JSONObject().put("packageName",it)}))
            null->JSONObject.NULL
        }
        return JSONObject().put("version",1).put("active",active).put("nextFolderNumber",nextFolder)
            .put("pages",JSONArray(pages.mapIndexed{i,row->JSONObject().put("name","Экран ${i+1}").put("apps",JSONArray(row.map(::pack)))}))
            .put("dock",JSONArray(dock.map(::pack))).toString()
    }
}
