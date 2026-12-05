package dev.hubmobile

import kotlin.math.*

internal data class FrPoint(val hz:Double,val db:Double)
internal data class FrCurve(val name:String,val points:List<FrPoint>){
    init {require(points.size>=2&&points.size<=10000&&points.all{it.hz.isFinite()&&it.hz in 20.0..20000.0&&it.db.isFinite()}&&points.zipWithNext().all{(a,b)->a.hz<b.hz})}
    val low get()=points.first().hz
    val high get()=points.last().hz
    fun at(hz:Double):Double?{
        if(!hz.isFinite()||hz<low||hz>high)return null
        val i=points.binarySearchBy(hz){it.hz}
        if(i>=0)return points[i].db
        val j=-i-1;val a=points[j-1];val b=points[j]
        return a.db+(b.db-a.db)*ln(hz/a.hz)/ln(b.hz/a.hz)
    }
    fun text()=points.joinToString("\n"){"${it.hz},${it.db}"}
}
internal object FrFormat{
    fun parse(name:String,raw:String):FrCurve{
        require(raw.length<=2_000_000){"Файл слишком большой"}
        require(!raw.trimStart().startsWith("<")){"Вместо измерения получена веб-страница"}
        val points=mutableListOf<FrPoint>()
        var footer=false;var footerCount=0
        for((i,original) in raw.lineSequence().withIndex()){
            val line=original.trim().trimStart('\uFEFF')
            if(line.isEmpty()||line.startsWith("#")||line.startsWith("*")||line.startsWith("//"))continue
            val cols=line.split(Regex("[,;\\s]+")).map{it.trim('"')}
            val f=cols.firstOrNull()?.toDoubleOrNull()
            if(f==null){
                if(points.isEmpty()&&i<50)continue
                require(points.size>=8&&footerCount<32&&line.firstOrNull()?.let{it.isLetter()||it in listOf('[','(','-','=')}==true&&line.any{it.isLetter()}){"Строка ${i+1}: неверная частота"}
                footer=true;footerCount++;continue
            }
            require(!footer){"Строка ${i+1}: текст внутри таблицы измерений"}
            val db=cols.getOrNull(1)?.toDoubleOrNull()?:error("Строка ${i+1}: неверный уровень")
            require(f.isFinite()&&db.isFinite()&&f>0&&db in -300.0..300.0){"Строка ${i+1}: недопустимые данные"}
            if(f in 20.0..20000.0)points.add(FrPoint(f,db))
            require(points.size<=10000){"Не более 10000 точек"}
        }
        val clean=points.groupBy{it.hz}.map{(hz,p)->FrPoint(hz,p.map{it.db}.average())}.sortedBy{it.hz}
        require(clean.size>=2){"Нужны минимум две точки в диапазоне 20–20000 Гц"}
        return FrCurve(name.take(120),clean)
    }
    fun parseAutoEq(name:String,raw:String,column:String="raw"):FrCurve{
        val first=raw.lineSequence().firstOrNull()?.trim()?.trimStart('\uFEFF')?.split(',')?:error("Пустой CSV")
        val frequency=first.indexOf("frequency");val measured=first.indexOf(column)
        require(frequency>=0&&measured>=0){"В CSV нет столбца "+column}
        return parse(name,raw.lineSequence().drop(1).filter{it.isNotBlank()}.joinToString("\n"){line->val c=line.split(',');require(c.size>max(frequency,measured));c[frequency]+","+c[measured]})
    }
    fun commonReference(a:FrCurve,b:FrCurve,requested:Int):Double{
        val lo=max(a.low,b.low);val hi=min(a.high,b.high)
        require(hi>lo){"Нет общей области частот"}
        return requested.toDouble().coerceIn(lo,hi)
    }
}
internal data class FitResult(val state:PeqState,val before:Double,val after:Double,val low:Double,val high:Double,val reference:Double)
internal object LocalAutoEq{
    /** Greedy shape fit on a log-frequency grid. This is not the official AutoEq optimizer. */
    fun fit(source:FrCurve,target:FrCurve,reference:Int,global:Double):FitResult{
        require(source.points.size>=8&&target.points.size>=8){"Для расчёта нужны минимум 8 точек каждой АЧХ"}
        val lo=max(20.0,max(source.low,target.low));val hi=min(8000.0,min(source.high,target.high))
        require(hi/lo>=2){"Общая область до 8 кГц слишком мала"}
        val ref=reference.toDouble().coerceIn(lo,hi)
        val f=DoubleArray(96){lo*(hi/lo).pow(it/95.0)}
        val offset=target.at(ref)!!-source.at(ref)!!
        val residual=DoubleArray(f.size){target.at(f[it].coerceIn(lo,hi))!!-source.at(f[it].coerceIn(lo,hi))!!-offset}
        fun rms(v:DoubleArray)=sqrt(v.sumOf{it*it}/v.size)
        val before=rms(residual)
        val bands=mutableListOf<Band>()
        for(slot in 0 until 8){
            var best:Band?=null;var bestShape:DoubleArray?=null
            val current=residual.sumOf{it*it}
            var bestCost=current
            for(j in 0..28){
                val fc=(lo*(hi/lo).pow(j/28.0)).roundToInt().coerceIn(20,8000)
                for(q in listOf(.5,1.0,1.8,3.0,5.0)){
                    for(g in listOf(-12.0,-9.0,-6.0,-3.0,-1.5,1.5,3.0,6.0)){
                        val raw=Band(2,fc,g,q)
                        val band=runCatching{NativeWrite.canonical(raw)}.getOrNull()?:continue
                        val c=NativePeq.coeff(band);val atRef=NativePeq.db(c,ref)
                        val shape=DoubleArray(f.size){NativePeq.db(c,f[it])-atRef}
                        val cost=shape.indices.sumOf{val d=residual[it]-shape[it];d*d}
                        // Small penalty for unnecessarily strong boosts.
                        val penalized=cost+if(g>0)g*g*.08 else 0.0
                        if(penalized<bestCost){bestCost=penalized;best=band;bestShape=shape}
                    }
                }
            }
            val chosen=best?:break;val shape=bestShape?:break
            if(current-bestCost<.1)break
            bands.add(chosen);for(i in residual.indices)residual[i]-=shape[i]
        }
        val sorted=bands.sortedBy{it.f}.toMutableList()
        while(sorted.size<8)sorted.add(Band(f=1000))
        val pre=NativePeq.autoPreamp(sorted)
        require(pre>=-30.0){"Не хватает диапазона Preamp для безопасного запаса"}
        val state=PeqState(sorted,pre,global.roundToInt().toDouble().coerceIn(DeviceProfile.globalRange))
        NativeWrite.plan(NativePeq.defaults(),state)
        return FitResult(state,before,rms(residual),lo,hi,ref)
    }
}
internal object PeqTextFormat{
    private val prePattern=Regex("""^Preamp:\s*([+-]?\d+(?:\.\d+)?)\s*dB\s*$""",RegexOption.IGNORE_CASE)
    private val filterPattern=Regex("""^Filter\s+(\d+):\s*(ON|OFF)\s+(PK|LSQ|HSQ|LPF|HPF|LPQ|HPQ|LP|HP|LS|HS)\s+Fc\s+([0-9]+(?:\.[0-9]+)?)\s+Hz\s+Gain\s+([+-]?\d+(?:\.\d+)?)\s+dB\s+Q\s+([0-9]+(?:\.[0-9]+)?)\s*$""",RegexOption.IGNORE_CASE)
    fun parse(raw:String,global:Double,defaultPre:Double=0.0):PeqState{
        val bands=MutableList(8){Band()};val seen=mutableSetOf<Int>();var pre=defaultPre
        for(line in raw.lineSequence().map{it.trim().trimStart('\uFEFF')}){
            if(line.isBlank()||line.startsWith("#"))continue
            val p=prePattern.matchEntire(line)
            if(p!=null){pre=p.groupValues[1].toDouble();continue}
            val m=filterPattern.matchEntire(line)?:error("Неизвестный формат фильтра: "+line.take(80))
            val index=m.groupValues[1].toInt()-1
            require(index in 0..7&&seen.add(index)){"Недопустимый или повторный номер полосы"}
            val type=when(m.groupValues[3].uppercase(java.util.Locale.ROOT)){"LS","LSQ"->1;"PK"->2;"HS","HSQ"->3;"LP","LPQ","LPF"->4;else->5}
            val b=Band(if(m.groupValues[2].equals("ON",true))type else 0,m.groupValues[4].toDouble().roundToInt(),m.groupValues[5].toDouble(),m.groupValues[6].toDouble())
            require(NativePeq.valid(b)&&b.q in DeviceProfile.qRange&&b.g in DeviceProfile.gainRange){"Параметры фильтра вне диапазона"}
            if(b.type!=0)NativeWrite.canonical(b)
            bands[index]=b
        }
        require(seen.isNotEmpty()){"Фильтры не найдены"}
        require(pre.isFinite()&&pre in -30.0..12.0){"Preamp вне диапазона"}
        val s=PeqState(bands,pre,global.roundToInt().toDouble().coerceIn(DeviceProfile.globalRange))
        NativeWrite.plan(NativePeq.defaults(),s);return s
    }
    fun exportHub(s:PeqState):String{
        require(s.bands.size==8)
        return buildString{
            s.bands.forEachIndexed{i,b->
                require(NativePeq.valid(b))
                val type=if(b.type==0)"PK" else NativePeq.names[b.type]
                val mode=if(b.type==0)"OFF" else "ON"
                appendLine("Filter "+(i+1)+": "+mode+" "+type+" Fc "+b.f+" Hz Gain "+fmt(b.g,1)+" dB Q "+fmt(b.q,3))
            }
        }
    }
    fun export(s:PeqState):String{
        require(s.bands.all{it.type==0||it.type==2}){"Для полочных и pass-фильтров используй JSON"}
        return buildString{
            appendLine("# Hub Mobile; Global Gain не входит в формат AutoEQ")
            appendLine("Preamp: ${fmt(s.pre,2)} dB")
            s.bands.forEachIndexed{i,b->if(b.type==2)appendLine("Filter ${i+1}: ON PK Fc ${b.f} Hz Gain ${fmt(b.g,2)} dB Q ${fmt(b.q,2)}")}
        }
    }
}

/** Stable reference for DSP graph and pointer geometry. Missing measurement ranges are not extrapolated. */
internal class DspFrReference(val source:FrCurve?,val target:FrCurve?,val norm:GraphNormalization?){
    val ref=if(source!=null&&target!=null)runCatching{FrFormat.commonReference(requireNotNull(source),requireNotNull(target),norm?.frequency?:500)}.getOrNull()
        else (source?:target)?.let{(norm?.frequency?:500).toDouble().coerceIn(it.low,it.high)}
    val sourceOffset=if(norm!=null&&ref!=null)source?.at(ref)?.let{norm.level-it}?:0.0 else 0.0
    val targetOffset=if(norm!=null&&ref!=null)target?.at(ref)?.let{norm.level-it}?:0.0 else 0.0
    fun base(f:Double):Double?=if(source==null)norm?.level?:0.0 else source.at(f)?.plus(sourceOffset)
    val center:Double=if(source==null&&target==null)norm?.center?:0.0 else {
        val values=(source?.points?.map{it.db+sourceOffset}?:listOf(norm?.level?:0.0))+(target?.points?.map{it.db+targetOffset}?:emptyList())
        (values.minOrNull()!!+values.maxOrNull()!!)/2
    }
}
