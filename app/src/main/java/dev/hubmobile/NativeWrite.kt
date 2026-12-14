package dev.hubmobile

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

/** Only the six explicit Mini write commands are constructed. No raw write API. */
object NativeWrite {
    const val SLOT=7
    private fun frame(sub:Int)=ByteArray(64).apply{this[0]=0x4b;this[1]=1;this[2]=sub.toByte()}
    private fun buf(b:ByteArray)=ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
    private fun quant(v:Double)=floor(v*256.0+.5)/256.0
    fun canonical(b:Band):Band {
        require(NativePeq.valid(b)&&b.g in DeviceProfile.gainRange&&b.q in DeviceProfile.qRange){"Параметры фильтра вне диапазона"}
        val q=b.copy(q=quant(b.q),g=if(b.type in 4..5)0.0 else quant(b.g))
        require(NativePeq.usable(q)){"Недопустимый Q полочного фильтра"}
        coefficients(q)
        return q
    }
    fun canEncode(b:Band)=runCatching{canonical(b)}.isSuccess

    /** Exact wire preflight at the editor's 0.1 dB gain resolution. */
    fun safeGains(b:Band):List<Double> =
        ((DeviceProfile.MIN_GAIN*10).roundToInt()..(DeviceProfile.MAX_GAIN*10).roundToInt()).map{it/10.0}
            .filter{canEncode(b.copy(g=it))}

    fun nearestGain(b:Band):Double?=safeGains(b).minWithOrNull(compareBy<Double>{abs(it-b.g)}.thenBy{abs(it)})

    data class ShelfCompensation(val state:PeqState,val changed:List<Int>,val offset:Double)
    /**
     * HS(+g) = LS(-g) + g dB, and conversely.
     * Transform only unencodable positive shelves; use the preamp register,
     * not the integer DAC volume. Never raise preamp above 0 dB.
     * The converted physical filters are visible in the editor and readback.
     */
    fun compensateShelves(wanted:PeqState):ShelfCompensation? {
        val changed=mutableListOf<Int>()
        var offset=0.0
        val bands=wanted.bands.mapIndexed{i,b->
            if(b.type==0||canEncode(b))b else {
                if(b.type !in listOf(1,3)||b.g<=0||!NativePeq.usable(b))return null
                val converted=b.copy(type=4-b.type,g=-quant(b.g),q=quant(b.q))
                if(!canEncode(converted))return null
                changed.add(i);offset+=quant(b.g);converted
            }
        }
        if(changed.isEmpty())return null
        val pre=quant(wanted.pre)+offset
        if(!pre.isFinite()||pre !in -30.0..0.0)return null
        return ShelfCompensation(wanted.copy(bands=bands,pre=pre),changed,offset)
    }

    fun coefficients(b:Band):IntArray {
        val c=NativePeq.coeff(b)
        val vals=listOf(c[0],c[1],c[2],-c[4],-c[5]).map{floor(it/c[3]*1073741824.0+.5)}
        require(vals.all{it.isFinite()&&it>=Int.MIN_VALUE.toDouble()&&it<=Int.MAX_VALUE.toDouble()}){"Переполнение коэффициентов Q2.30"}
        val a1=-vals[3]/1073741824.0;val a2=-vals[4]/1073741824.0
        require(abs(a2)<1&&1+a1+a2>0&&1-a1+a2>0){"Нестабильный фильтр после квантования"}
        return vals.map{it.toInt()}.toIntArray()
    }
    fun band(index:Int,b:Band):ByteArray {
        require(index in 0..7)
        val v=canonical(b)
        val data=frame(9);data[5]=index.toByte();data[34]=v.type.toByte();data[36]=SLOT.toByte()
        val out=buf(data)
        coefficients(v).forEachIndexed{i,n->out.putInt(8+4*i,n)}
        out.putShort(28,v.f.toShort());out.putShort(30,(v.q*256).toInt().toShort());out.putShort(32,(v.g*256).toInt().toShort())
        return data
    }
    fun activate(index:Int):ByteArray{require(index in 0..7);return frame(10).apply{this[3]=index.toByte();for(i in 5..7)this[i]=0xff.toByte()}}
    fun gain(sub:Int,value:Double):ByteArray{
        require(sub==3||sub==35);require(value.isFinite()&&value in -30.0..12.0){"Gain вне диапазона"}
        require(sub!=3||(value==round(value)&&value in DeviceProfile.globalRange)){"Global Gain: целые значения от −18 до 0 дБ"}
        return frame(sub).also{buf(it).putShort(4,(quant(value)*256).toInt().toShort())}
    }
    fun flash(eq:Boolean)=frame(if(eq)1 else 4)
    data class FlashSections(val eq:Boolean=false,val offset:Boolean=false){
        val changed get()=eq||offset
        fun plus(plan:Plan)=FlashSections(eq||plan.bands.isNotEmpty(),offset||plan.pre!=null||plan.global!=null)
    }
    fun allowedCommand(b:ByteArray,flashAllowed:Boolean):Boolean =
        b.size==64&&NativePeq.u(b,0)==0x4b&&NativePeq.u(b,1)==1&&
        (NativePeq.u(b,2) in listOf(3,9,10,35)||(flashAllowed&&NativePeq.u(b,2) in listOf(1,4)))
    private fun close(a:Double,b:Double)=abs(a-b)<=1.0/256.0+1e-9
    fun sameBand(a:Band,b:Band)=a.type==b.type&&(a.type==0||a.f==b.f&&close(a.q,b.q)&&(a.type in 4..5||close(a.g,b.g)))
    fun sameState(a:PeqState,b:PeqState)=a.bands.size==8&&b.bands.size==8&&a.bands.indices.all{sameBand(a.bands[it],b.bands[it])}&&close(a.pre,b.pre)&&close(a.global,b.global)
    data class Plan(val expected:PeqState,val bands:List<Pair<Int,ByteArray>>,val pre:ByteArray?,val global:ByteArray?){
        val eqChanged get()=bands.isNotEmpty()||pre!=null
        val changed get()=eqChanged||global!=null
    }
    fun plan(old:PeqState,wanted:PeqState):Plan{
        require(old.bands.size==8&&wanted.bands.size==8)
        require(wanted.global in DeviceProfile.globalRange&&wanted.global==round(wanted.global)){"Global Gain: от −18 до 0 дБ, целые значения"}
        require(wanted.bands.all{it.type==0||it.q in DeviceProfile.qRange}){"Q должен быть от 0.1 до 10"}
        val changed=mutableListOf<Pair<Int,ByteArray>>()
        val bands=wanted.bands.mapIndexed{i,b->if(sameBand(old.bands[i],b))old.bands[i]else{
            val v=canonical(b);changed.add(i to band(i,v));v
        }}
        val pre=if(close(old.pre,wanted.pre))null else gain(35,wanted.pre)
        val global=if(close(old.global,wanted.global))null else gain(3,wanted.global)
        return Plan(PeqState(bands,if(pre==null)old.pre else quant(wanted.pre),if(global==null)old.global else quant(wanted.global)),changed,pre,global)
    }
    class VerificationMismatch(message:String):IllegalArgumentException(message)
    private fun verified(condition:Boolean,message:()->String){if(!condition)throw VerificationMismatch(message())}

    fun verify(plan:Plan,actual:ReadResult){
        verifyState(plan.expected,actual)
        for((i,expected) in plan.bands){
            val raw=actual.rawBands.getOrNull(i)
            verified(raw!=null&&raw.size>=35&&raw.copyOfRange(8,28).contentEquals(expected.copyOfRange(8,28))){
                "Коэффициенты полосы "+(i+1)+" не совпали"
            }
        }
    }
    fun verifyState(expected:PeqState,actual:ReadResult){
        verified(actual.slot==SLOT){"Активный слот отличается: "+actual.slot}
        verified(expected.bands.size==8&&actual.state.bands.size==8){"Неполный набор фильтров"}
        for(i in expected.bands.indices)verified(sameBand(expected.bands[i],actual.state.bands[i])){
            "Полоса "+(i+1)+": ожидалось "+expected.bands[i]+", считано "+actual.state.bands[i]
        }
        verified(close(expected.pre,actual.state.pre)){"Preamp: ожидалось "+expected.pre+", считано "+actual.state.pre}
        verified(close(expected.global,actual.state.global)){"Global Gain: ожидалось "+expected.global+", считано "+actual.state.global}
    }
    fun verifySnapshot(expected:ReadResult,actual:ReadResult){
        verified(expected.firmware==actual.firmware&&expected.slot==actual.slot){"Прошивка или слот изменились"}
        verifyState(expected.state,actual)
        verified(expected.rawBands.size==8&&actual.rawBands.size==8){"Неполные сырые данные"}
        for(i in 0..7)verified(expected.rawBands[i].size>=35&&actual.rawBands[i].size>=35&&expected.rawBands[i].copyOfRange(8,28).contentEquals(actual.rawBands[i].copyOfRange(8,28))){"Коэффициенты полосы "+(i+1)+" отличаются от снимка"}
    }
}
