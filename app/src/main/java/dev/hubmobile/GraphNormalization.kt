package dev.hubmobile

/** Normalize the uncorrected flat reference, not the equalized curve. No calibrated SPL. */
data class GraphNormalization(val level:Double=60.0,val frequency:Int=500){
    init { require(level.isFinite()&&level in 20.0..120.0&&frequency in 20..20000) }
    fun offset(global:Double)=level+global
    fun value(s:PeqState,f:Double)=NativePeq.response(s.bands,f)+offset(s.global)
    val center get()=level-5.0
}
