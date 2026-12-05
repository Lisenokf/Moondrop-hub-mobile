package dev.hubmobile

import kotlin.math.abs

/** Geometry shared by the dock and unit tests. Positions are in logical tab units. */
internal object DockIndicatorGeometry {
    data class Bounds(val left:Float,val width:Float)
    fun highlight(position:Float,index:Int,count:Int):Float {
        if(count<=0||index !in 0 until count)return 0f
        return (1f-abs(position.coerceIn(0f,(count-1).toFloat())-index)).coerceIn(0f,1f)
    }
    fun bounds(total:Float,gap:Float,count:Int,position:Float,target:Int,rtl:Boolean=false):Bounds{
        if(count<=0||total<=0f)return Bounds(0f,0f)
        val spacing=gap.coerceIn(0f,if(count==1)total else total/(count-1))
        val cell=((total-spacing*(count-1))/count).coerceAtLeast(0f)
        val pos=position.coerceIn(0f,(count-1).toFloat())
        val logical=pos*(cell+spacing)
        val center=logical+cell/2
        // A small elastic stretch while travelling, returning to exact cell width.
        val extra=cell*.12f*abs(target.coerceIn(0,count-1)-pos).coerceIn(0f,1f)
        val left=(center-(cell+extra)/2).coerceAtLeast(0f)
        val right=(center+(cell+extra)/2).coerceAtMost(total)
        return Bounds(if(rtl)total-right else left,(right-left).coerceAtLeast(0f))
    }
}
