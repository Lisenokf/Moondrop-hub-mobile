package dev.hubmobile

/** Bounded undo/redo history. Rapid updates to the same control form one edit. */
class PeqHistory(private val limit:Int=60){
    private val undo=ArrayDeque<PeqState>()
    private val redo=ArrayDeque<PeqState>()
    private var lastKey:String?=null
    private var lastTime:Long=0
    val canUndo get()=undo.isNotEmpty()
    val canRedo get()=redo.isNotEmpty()
    fun record(before:PeqState,after:PeqState,time:Long){
        if(before==after)return
        val changed=before.bands.indices.filter{before.bands[it]!=after.bands[it]}
        val key=when{
            changed.size==1&&before.pre==after.pre&&before.global==after.global->"band"+changed.first()
            changed.isEmpty()&&before.pre!=after.pre&&before.global==after.global->"pre"
            changed.isEmpty()&&before.global!=after.global&&before.pre==after.pre->"global"
            else->null
        }
        if(key==null||key!=lastKey||time-lastTime>=650||undo.isEmpty()){
            undo.addLast(before);while(undo.size>limit)undo.removeFirst()
        }
        redo.clear();lastKey=key;lastTime=time
    }
    fun undo(current:PeqState):PeqState?{val previous=undo.removeLastOrNull()?:return null;redo.addLast(current);boundary();return previous}
    fun redo(current:PeqState):PeqState?{val next=redo.removeLastOrNull()?:return null;undo.addLast(current);boundary();return next}
    fun boundary(){lastKey=null}
    fun clear(){undo.clear();redo.clear();boundary()}
}
