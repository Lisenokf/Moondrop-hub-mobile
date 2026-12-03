package dev.hubmobile

// Official Hub default range from reverse-engineered registry; Mini lower
// limit still requires hardware/UI confirmation (FreeDSP Studio reports ±12).
// Decode legacy/out-of-range values without silently clipping readback.
object DeviceProfile {
    const val VID=0x35d8
    const val PID=0x98d4
    const val BANDS=8
    const val MIN_GAIN=-18.0
    const val MAX_GAIN=12.0
    const val MIN_FREQ=20
    const val MAX_FREQ=20000
    const val MIN_Q=.05
    const val MAX_Q=30.0
    val gainRange=MIN_GAIN..MAX_GAIN
    val menuTypes=listOf(0,1,2,3,4,5) // LP/HP available for local editing; hardware writes remain disabled
    fun fraction(g:Double)=((MAX_GAIN-g)/(MAX_GAIN-MIN_GAIN)).coerceIn(0.0,1.0)
    fun gainAt(t:Double)=MAX_GAIN-(MAX_GAIN-MIN_GAIN)*t.coerceIn(0.0,1.0)
    fun relativeGain(start:Double,deltaY:Double,trackHeight:Double):Double=if(trackHeight<=0)start.coerceIn(MIN_GAIN,MAX_GAIN)else (start-deltaY/trackHeight*(MAX_GAIN-MIN_GAIN)).coerceIn(MIN_GAIN,MAX_GAIN)
}
