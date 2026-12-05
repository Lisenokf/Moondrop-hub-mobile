package dev.hubmobile

import kotlin.math.*

data class Band(val type:Int=0,val f:Int=1000,val g:Double=0.0,val q:Double=1.0)
data class PeqState(val bands:List<Band>,val pre:Double=0.0,val global:Double=0.0)
data class ReadResult(val state:PeqState,val firmware:String,val slot:Int,val rawBands:List<ByteArray> = emptyList())
object NativePeq {
    val names=listOf("OFF","LSQ","PK","HSQ","LPF","HPF")
    /** Conservative whole-dB headroom for the combined digital filter response,
     * independent of output gain and acoustic measurement. Use wire-quantized bands where valid. */
    fun autoPreamp(bands:List<Band>):Double {
        val coeffs=bands.filter{it.type!=0&&usable(it)}.map{b->
            coeff(runCatching{NativeWrite.canonical(b)}.getOrDefault(b))
        }
        if(coeffs.isEmpty())return 0.0
        fun at(f:Double)=coeffs.sumOf{db(it,f)}
        // Include DC/Nyquist and the entire audio range, not just individual filter gains.
        val fs=(listOf(0.0)+frequencies(bands)+(1..128).map{20000.0+28000.0*it/128}).distinct().sorted()
        var peak=0.0
        val values=fs.map{at(it)}
        for(i in fs.indices){
            peak=max(peak,values[i])
            if(i>0&&i<fs.lastIndex&&values[i]>values[i-1]&&values[i]>=values[i+1]){
                var lo=fs[i-1];var hi=fs[i+1]
                repeat(18){val l=(2*lo+hi)/3;val r=(lo+2*hi)/3;if(at(l)<at(r))lo=l else hi=r}
                peak=max(peak,at((lo+hi)/2))
            }
        }
        return if(peak<=1e-8)0.0 else -ceil(peak)
    }
    fun defaults()=PeqState(listOf(60,120,250,500,1000,2000,4000,8000).map { Band(f=it) })
    fun packet(sub:Int,index:Int=0):ByteArray {
        require(sub in listOf(3,9,12,15,35)&&index in 0..7)
        return ByteArray(64).apply { this[0]=0x4b;this[1]=0x80.toByte();this[2]=sub.toByte();if(sub==9)this[5]=index.toByte() }
    }
    fun u(b:ByteArray,i:Int)=b[i].toInt() and 255
    fun u16(b:ByteArray,i:Int)=u(b,i) or (u(b,i+1) shl 8)
    fun s16(b:ByteArray,i:Int)=u16(b,i).toShort().toInt()
    fun matches(b:ByteArray,sub:Int)=b.size>=5&&u(b,0)==0x4b&&u(b,1)==128&&u(b,2)==sub
    fun matchesRead(b:ByteArray,sub:Int,index:Int=0):Boolean {
        if(!matches(b,sub))return false
        return when(sub){9->b.size>=37&&u(b,5)==index;3,35->b.size>=6;12->b.size>=7;15->b.size>=5;else->false}
    }
    fun gain(b:ByteArray,sub:Int):Double { require(matches(b,sub)&&b.size>=6);return s16(b,4)/256.0 }
    fun band(b:ByteArray,index:Int):Band {
        require(matchesRead(b,9,index)&&index in 0..7)
        val v=Band(u(b,34),u16(b,28),s16(b,32)/256.0,u16(b,30)/256.0)
        if(v.type==0&&!valid(v))return defaults().bands[index]
        require(valid(v)){"Unsupported PEQ data: "+v};return v
    }
    fun valid(b:Band)=b.type in 0..5&&b.f in 20..20000&&b.g.isFinite()&&b.g in -30.0..18.0&&b.q.isFinite()&&b.q in .05..30.0
    fun slopeLimit(b:Band):Double {val a=10.0.pow(b.g/40);val z=a+1/a;return if(z<=2+1e-12) Double.POSITIVE_INFINITY else z/(z-2)}
    fun usable(b:Band)=valid(b)&&(b.type !in listOf(1,3)||b.q<=slopeLimit(b)+1e-12)
    fun safe(b:Band):Band {val f=b.f.coerceIn(20,20000);val g=b.g.coerceIn(DeviceProfile.MIN_GAIN,DeviceProfile.MAX_GAIN);val v=b.copy(f=f,g=g,q=b.q.coerceIn(DeviceProfile.MIN_Q,DeviceProfile.MAX_Q));return if(v.type in listOf(1,3)&&v.q>slopeLimit(v))v.copy(q=floor(slopeLimit(v)*100)/100) else v}
    fun coeff(b:Band):DoubleArray {
        require(usable(b));if(b.type==0)return doubleArrayOf(1.0,0.0,0.0,1.0,0.0,0.0)
        val w=2*PI*b.f/96000;val c=cos(w);val a=sin(w)/(2*b.q);val A=10.0.pow(b.g/40)
        val r=sqrt(A)*sin(w)*sqrt(max(0.0,(A+1/A)*(1/b.q-1)+2))
        return when(b.type){
          1->doubleArrayOf(A*((A+1)-(A-1)*c+r),2*A*((A-1)-(A+1)*c),A*((A+1)-(A-1)*c-r),(A+1)+(A-1)*c+r,-2*((A-1)+(A+1)*c),(A+1)+(A-1)*c-r)
          2->doubleArrayOf(1+a*A,-2*c,1-a*A,1+a/A,-2*c,1-a/A)
          3->doubleArrayOf(A*((A+1)+(A-1)*c+r),-2*A*((A-1)+(A+1)*c),A*((A+1)+(A-1)*c-r),(A+1)-(A-1)*c+r,2*((A-1)-(A+1)*c),(A+1)-(A-1)*c-r)
          4->doubleArrayOf((1-c)/2,1-c,(1-c)/2,1+a,-2*c,1-a)
          else->doubleArrayOf((1+c)/2,-(1+c),(1+c)/2,1+a,-2*c,1-a)
        }
    }
    fun db(c:DoubleArray,f:Double):Double {val w=2*PI*f/96000;val x=cos(w);val y=sin(w);val x2=cos(2*w);val y2=sin(2*w)
        val nr=c[0]+c[1]*x+c[2]*x2;val ni=c[1]*y+c[2]*y2;val dr=c[3]+c[4]*x+c[5]*x2;val di=c[4]*y+c[5]*y2
        return 10*log10(max(1e-30,(nr*nr+ni*ni)/(dr*dr+di*di)))
    }
    fun q30Fits(b:Band):Boolean {if(!usable(b))return false;val c=coeff(b);return listOf(c[0],c[1],c[2],-c[4],-c[5]).all{val n=round(it/c[3]*1073741824);n>=-2147483648.0&&n<=2147483647.0}}
    fun response(bands:List<Band>,f:Double,exclude:Int=-1):Double =
        bands.withIndex().filter{it.index!=exclude&&usable(it.value)&&it.value.type!=0}.sumOf{db(coeff(it.value),f)}
    fun marker(bands:List<Band>,index:Int)=response(bands,bands[index].f.toDouble())
    // At its center PK contributes g; each shelf contributes g/2.
    // LP/HP gain is not a parameter of their response.
    fun dragBand(bands:List<Band>,index:Int,f:Int,targetDb:Double):Band {
        val b=bands[index];val hz=f.coerceIn(DeviceProfile.MIN_FREQ,DeviceProfile.MAX_FREQ)
        val wanted=targetDb-response(bands,hz.toDouble(),index)
        val g=when(b.type){1,3->wanted*2;2->wanted;else->b.g}
        return safe(b.copy(f=hz,g=round(g*10)/10))
    }
    fun frequencies(b:List<Band>)=((0..2048).map {20*1000.0.pow(it/2048.0)}+b.filter{usable(it)&&it.type!=0}.map{it.f.toDouble()}).distinct().sorted()
}
