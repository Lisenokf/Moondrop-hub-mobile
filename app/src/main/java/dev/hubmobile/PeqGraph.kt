package dev.hubmobile
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.*
import kotlin.math.*

private data class Plot(val l:Float,val r:Float,val t:Float,val b:Float,val scale:Float,val center:Double=0.0){
    fun x(f:Double)=l+(r-l)*(ln(f/20)/ln(1000.0)).toFloat()
    fun y(g:Double)=t+(b-t)*((scale-(g-center))/(2*scale)).toFloat()
    fun point(f:Double,g:Double)=Offset(x(f),y(g))
    fun frequency(x:Float)=20*1000.0.pow(((x-l)/(r-l)).coerceIn(0f,1f).toDouble())
    fun db(y:Float)=center+scale*(1-2*((y-t)/(b-t)).coerceIn(0f,1f)).toDouble()
    fun inside(p:Offset)=p.x in l..r&&p.y in t..b
}
@Composable internal fun Graph(s:PeqState,selected:Int,showPre:Boolean,scale:Float,multi:Boolean,modifier:Modifier,change:(Int,Band)->Unit,select:(Int)->Unit,normalization:GraphNormalization?=null,original:FrCurve?=null,target:FrCurve?=null,readOnly:Boolean=false){
    val primary=MaterialTheme.colorScheme.primary;val grid=MaterialTheme.colorScheme.outlineVariant;val text=MaterialTheme.colorScheme.onSurfaceVariant;val bg=MaterialTheme.colorScheme.surface
    val current by rememberUpdatedState(s);val onChange by rememberUpdatedState(change);val onSelect by rememberUpdatedState(select);val currentScale by rememberUpdatedState(scale);val currentSelection by rememberUpdatedState(selected)
    val currentNorm by rememberUpdatedState(normalization)
    val curves=remember(original,target,normalization){DspFrReference(original,target,normalization)}
    val currentCurves by rememberUpdatedState(curves)
    val displayOffset=s.global
    var probe by remember{mutableStateOf<Double?>(null)}
    val samples=remember(s.bands){val good=s.bands.filter{NativePeq.usable(it)&&it.type!=0}.map{NativePeq.coeff(it)};NativePeq.frequencies(s.bands).map{f->f to good.sumOf{NativePeq.db(it,f)}}}
    val markers=remember(s.bands){s.bands.indices.map{NativePeq.marker(s.bands,it)}}
    Column(modifier){
        Canvas(Modifier.weight(1f).fillMaxWidth().pointerInput(Unit){
            detectTapGestures{p->val g=Plot(30.dp.toPx(),size.width-14.dp.toPx(),10.dp.toPx(),size.height-22.dp.toPx(),currentScale,currentCurves.center)
                if(g.r>g.l&&g.b>g.t){val candidates=current.bands.indices.filter{current.bands[it].type!=0&&NativePeq.usable(current.bands[it])&&currentCurves.base(current.bands[it].f.toDouble())!=null}
                    val nearest=candidates.minByOrNull{i->(g.point(current.bands[i].f.toDouble(),NativePeq.marker(current.bands,i)+((currentCurves.base(current.bands[i].f.toDouble())?:Double.NaN)+current.global))-p).getDistance()}
                    if(nearest!=null&&(g.point(current.bands[nearest].f.toDouble(),NativePeq.marker(current.bands,nearest)+((currentCurves.base(current.bands[nearest].f.toDouble())?:Double.NaN)+current.global))-p).getDistance()<22.dp.toPx())onSelect(nearest)
                    probe=g.frequency(p.x)}}
        }.then(if(readOnly)Modifier else Modifier.pointerInput(Unit){
            var chosen=-1;var delta=Offset.Zero;var startGain=0.0;var startY=0f
            detectDragGestures(onDragStart={p->val g=Plot(30.dp.toPx(),size.width-14.dp.toPx(),10.dp.toPx(),size.height-22.dp.toPx(),currentScale,currentCurves.center)
                val candidates=current.bands.indices.filter{current.bands[it].type!=0&&NativePeq.usable(current.bands[it])&&currentCurves.base(current.bands[it].f.toDouble())!=null}
                val ranked=candidates.map{i->i to g.point(current.bands[i].f.toDouble(),NativePeq.marker(current.bands,i)+((currentCurves.base(current.bands[i].f.toDouble())?:Double.NaN)+current.global))}.filter{g.inside(it.second)&& (it.second-p).getDistance()<24.dp.toPx()}
                val nearest=ranked.minByOrNull{(i,pt)->(pt-p).getDistance()-(if(i==currentSelection)2.dp.toPx()else 0f)}
                chosen=nearest?.first?:-1;if(nearest!=null){delta=nearest.second-p;startGain=current.bands[chosen].g;startY=p.y;onSelect(chosen)}else delta=Offset.Zero
            },onDrag={ch,_->ch.consume();val g=Plot(30.dp.toPx(),size.width-14.dp.toPx(),10.dp.toPx(),size.height-22.dp.toPx(),currentScale,currentCurves.center)
                if(g.r>g.l&&g.b>g.t){val pt=ch.position+delta;val f=g.frequency(pt.x);probe=f;if(chosen>=0){val band=current.bands[chosen];val next=NativePeq.dragBand(current.bands,chosen,f.roundToInt(),g.db(pt.y)-(currentCurves.base(f)?:return@detectDragGestures)-current.global);onChange(chosen,next)}}
            },onDragEnd={chosen=-1},onDragCancel={chosen=-1})
        })){
            val g=Plot(30.dp.toPx(),size.width-14.dp.toPx(),10.dp.toPx(),size.height-22.dp.toPx(),scale,curves.center);if(g.r<=g.l||g.b<=g.t)return@Canvas
            val paint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply{color=text.toArgb();textSize=10.sp.toPx()}
            for(i in 0..8){val value=(curves.center)+scale*(1-i/4f);val y=g.y(value);drawLine(if(i==4)text.copy(alpha=.6f)else grid,Offset(g.l,y),Offset(g.r,y),.7.dp.toPx());if(i%2==0)drawContext.canvas.nativeCanvas.drawText(value.toInt().toString(),0f,y+3.dp.toPx(),paint)}
            for(f in listOf(20,30,40,50,60,80,100,150,200,300,400,500,700,1000,1500,2000,3000,4000,5000,7000,10000,15000,20000)){
                val x=g.x(f.toDouble());drawLine(grid,Offset(x,g.t),Offset(x,g.b),.55.dp.toPx());if(f in listOf(20,100,500,1000,5000,20000)){val label=freq(f);drawContext.canvas.nativeCanvas.drawText(label,(x-paint.measureText(label)/2).coerceIn(0f,(size.width-paint.measureText(label)).coerceAtLeast(0f)),size.height-4.dp.toPx(),paint)}}
            fun trace(offset:Double,col:Color,dashed:Boolean){val p=Path();var started=false;samples.forEach{(f,v)->val base=curves.base(f);if(base==null){started=false}else{val pt=g.point(f,v+base+offset);if(!started)p.moveTo(pt.x,pt.y)else p.lineTo(pt.x,pt.y);started=true}};drawPath(p,col,style=Stroke(width=1.7.dp.toPx(),pathEffect=if(dashed)PathEffect.dashPathEffect(floatArrayOf(6f,5f))else null))}
            fun originalTrace(points:List<FrPoint>,offset:Double,color:Color){val p=Path();points.forEachIndexed{i,v->val pt=g.point(v.hz,v.db+offset);if(i==0)p.moveTo(pt.x,pt.y)else p.lineTo(pt.x,pt.y)};drawPath(p,color,style=Stroke(1.2.dp.toPx()))}
            clipRect(g.l,g.t,g.r,g.b){if(original==null){val flatY=g.y(normalization?.level?:0.0);drawLine(Color(0xffe6aa36),Offset(g.l,flatY),Offset(g.r,flatY),1.2.dp.toPx())}else originalTrace(original.points,curves.sourceOffset,Color(0xffe6aa36));target?.let{originalTrace(it.points,curves.targetOffset,Color(0xff72cfad))};trace(displayOffset,primary,false);if(showPre)trace(displayOffset+s.pre,text,true);probe?.let{drawLine(text,Offset(g.x(it),g.t),Offset(g.x(it),g.b),1.dp.toPx())}}
            val ordered=s.bands.indices.filter{it!=selected}+selected
            for(i in ordered){val a=s.bands[i];if(a.type==0||!NativePeq.usable(a))continue;val pt=g.point(a.f.toDouble(),markers[i]+(curves.base(a.f.toDouble())?:continue)+displayOffset);if(!g.inside(pt))continue
                val col=if(multi)palette[i]else if(i==selected)primary else text
                drawCircle(bg,if(i==selected)5.5.dp.toPx()else 3.5.dp.toPx(),pt);drawCircle(col,if(i==selected)5.5.dp.toPx()else 3.5.dp.toPx(),pt,style=Stroke(if(i==selected)2.dp.toPx()else 1.2.dp.toPx()))}
        }
        val value=probe?.let{f->curves.base(f)?.let{it+NativePeq.response(s.bands,f)}}
        val peak=samples.maxOfOrNull{it.second}?:0.0
        val center=curves.center
        val out=samples.any{(f,v)->curves.base(f)?.let{abs(v+it+displayOffset-center)>scale||(showPre&&abs(v+it+displayOffset+s.pre-center)>scale)}?:false}
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)){Text(if(original==null)"— Flat" else "— Original",color=Color(0xffe6aa36),fontSize=10.sp);Text("— Equalized",color=primary,fontSize=10.sp);if(target!=null)Text("— Target",color=Color(0xff72cfad),fontSize=10.sp);if(showPre)Text("· с Preamp",color=text,fontSize=10.sp)}
        Text((if(probe!=null&&value!=null)probe!!.roundToInt().toString()+" Hz · "+fmt(value+displayOffset,2)+" dB"+(if(showPre)" · "+fmt(value+displayOffset+s.pre,2)+" с Pre" else "") else if(normalization!=null)"Normalize "+fmt(normalization.level,0)+" dB / "+normalization.frequency+" Hz · Global "+fmt(s.global,0)+" dB" else "Пик EQ+Global+Pre: "+fmt(peak+s.global+s.pre,2)+" dB")+(if(out)" · вне шкалы" else ""),fontSize=10.sp,maxLines=1,color=text)
    }
}
