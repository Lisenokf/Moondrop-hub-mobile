package dev.hubmobile

/** Reference level, not a calibrated SPL measurement. The response is EQ only. */
data class GraphNormalization(val level:Double=60.0,val frequency:Int=500){
    init { require(level.isFinite()&&level in 20.0..120.0&&frequency in 20..20000) }
    fun offset(bands:List<Band>)=level-NativePeq.response(bands,frequency.toDouble())
    fun value(bands:List<Band>,f:Double)=NativePeq.response(bands,f)+offset(bands)
}
