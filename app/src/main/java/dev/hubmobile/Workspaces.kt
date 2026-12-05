package dev.hubmobile

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.UUID
import kotlin.math.*

private fun Context.readLocal(uri:Uri):Pair<String,String>{
    val name=contentResolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use{if(it.moveToFirst())it.getString(0)else null}?: "Импорт"
    val raw=contentResolver.openInputStream(uri)?.use{input->
        val out=ByteArrayOutputStream();val buffer=ByteArray(8192)
        while(true){val n=input.read(buffer);if(n<0)break;if(n==0)continue;require(out.size()+n<=2_000_000){"Файл слишком большой"};out.write(buffer,0,n)}
        out.toString("UTF-8")
    }?:error("Не удалось открыть файл")
    return name to raw
}
private fun Context.writeLocal(uri:Uri,raw:String){
    contentResolver.openOutputStream(uri,"wt")?.use{it.write(raw.toByteArray(Charsets.UTF_8))}?:error("Не удалось сохранить файл")
}
private fun restoreCurve(prefs:SharedPreferences,key:String)=runCatching{
    prefs.getString("fr_"+key,null)?.let{FrFormat.parse(prefs.getString("fr_"+key+"_name","АЧХ")?:"АЧХ",it)}
}.getOrNull()
private fun storeCurve(prefs:SharedPreferences,key:String,curve:FrCurve?){
    val e=prefs.edit()
    if(curve==null)e.remove("fr_"+key).remove("fr_"+key+"_name") else e.putString("fr_"+key,curve.text()).putString("fr_"+key+"_name",curve.name)
    e.apply()
}
@Composable internal fun FrWorkspace(prefs:SharedPreferences,state:PeqState,level:Double,reference:Int,normalized:Boolean,busy:Boolean,load:(PeqState)->Unit){
    val ctx=LocalContext.current;val scope=rememberCoroutineScope()
    var source by remember{mutableStateOf(restoreCurve(prefs,"source"))}
    var target by remember{mutableStateOf(restoreCurve(prefs,"target"))}
    var message by remember{mutableStateOf("")}
    var working by remember{mutableStateOf(false)}
    var showPre by remember{mutableStateOf(false)}
    var fit by remember{mutableStateOf<FitResult?>(null)}
    var showFit by remember{mutableStateOf(true)}
    fun imported(uri:Uri?,isTarget:Boolean){
        if(uri==null)return
        working=true
        scope.launch{
            try{
                val curve=withContext(Dispatchers.IO){val (name,raw)=ctx.readLocal(uri);FrFormat.parse(name,raw)}
                storeCurve(prefs,if(isTarget)"target" else "source",curve)
                if(isTarget)target=curve else source=curve
                fit=null;message="Загружено: ${curve.points.size} точек"
            }catch(e:Exception){message=e.message?:"Ошибка импорта"}finally{working=false}
        }
    }
    val openSource=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){imported(it,false)}
    val openTarget=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){imported(it,true)}
    val a=source;val b=target
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp).padding(bottom=DockClearance),verticalArrangement=Arrangement.spacedBy(10.dp)){
        Text("АЧХ",style=MaterialTheme.typography.titleLarge)
        Text("Исходное измерение, целевая кривая и результат PEQ",style=MaterialTheme.typography.bodySmall)
        CurveCard("Original FR",a,!working,{openSource.launch(arrayOf("*/*"))},{source=null;fit=null;storeCurve(prefs,"source",null)})
        CurveCard("Target FR",b,!working,{openTarget.launch(arrayOf("*/*"))},{target=null;fit=null;storeCurve(prefs,"target",null)})
        val preview=fit?.state?.takeIf{showFit}
        FrPlot(a,b,preview?:state,level,reference,normalized,showPre,preview!=null)
        Row(verticalAlignment=Alignment.CenterVertically){Text("Учитывать Preamp",Modifier.weight(1f));Switch(showPre,{showPre=it})}
        Text("Global Gain учтён. Normalize выравнивает исходную и целевую кривые по общей опорной частоте, но не измеряет SPL.",style=MaterialTheme.typography.labelSmall)
        HorizontalDivider()
        Text("AutoEQ · локальный расчёт",style=MaterialTheme.typography.titleMedium)
        Text("До 8 PK-фильтров, коррекция в общей области 20–8000 Гц. Усиление отдельной полосы ограничено +6 дБ. Результат — черновик, не запись в ЦАП.",style=MaterialTheme.typography.bodySmall)
        Button(onClick={
            if(a!=null&&b!=null){
                working=true;fit=null;message=""
                scope.launch{
                    try{fit=withContext(Dispatchers.Default){LocalAutoEq.fit(a,b,reference,state.global)};message="Расчёт завершён"}
                    catch(e:Exception){message=e.message?:"Ошибка AutoEQ"}finally{working=false}
                }
            }
        },enabled=a!=null&&b!=null&&!working&&!busy,modifier=Modifier.fillMaxWidth()){Text("Рассчитать AutoEQ")}
        if(working)LinearProgressIndicator(Modifier.fillMaxWidth())
        fit?.let{result->
            ElevatedCard(Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                Text("Ошибка формы: ${fmt(result.before,2)} → ${fmt(result.after,2)} дБ RMS")
                Text("Диапазон ${result.low.roundToInt()}–${result.high.roundToInt()} Гц · опора ${result.reference.roundToInt()} Гц")
                Text("Preamp ${fmt(result.state.pre,0)} дБ")
                Row(verticalAlignment=Alignment.CenterVertically){Text("Показать расчёт на графике",Modifier.weight(1f));Switch(showFit,{showFit=it})}
                result.state.bands.filter{it.type!=0}.forEachIndexed{i,band->Text("${i+1}. PK · ${band.f} Гц · ${fmt(band.g)} дБ · Q ${fmt(band.q,2)}",style=MaterialTheme.typography.bodySmall)}
                OutlinedButton({load(result.state)},enabled=!busy){Text("Загрузить в DSP")}
            }}
        }
        if(message.isNotEmpty())Text(message,style=MaterialTheme.typography.bodySmall)
        Text("Импорт: TXT / CSV / TSV, частота в Гц и уровень в дБ, десятичная точка. Онлайн-каталог пока не подключён.",style=MaterialTheme.typography.labelSmall)
    }
}
@Composable private fun CurveCard(title:String,curve:FrCurve?,enabled:Boolean,open:()->Unit,clear:()->Unit){
    OutlinedCard(Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp)){
        Text(title,style=MaterialTheme.typography.titleSmall)
        Text(curve?.let{"${it.name} · ${it.points.size} точек"}?:"Не загружено",style=MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
            TextButton(open,enabled=enabled){Text(if(curve==null)"Импорт" else "Заменить")}
            if(curve!=null)TextButton(clear,enabled=enabled){Text("Удалить")}
        }
    }}
}
private data class FrTrace(val label:String,val points:List<FrPoint>,val color:Color)
@Composable private fun FrPlot(source:FrCurve?,target:FrCurve?,state:PeqState,level:Double,reference:Int,normalized:Boolean,showPre:Boolean,preview:Boolean){
    val primary=MaterialTheme.colorScheme.primary;val ink=MaterialTheme.colorScheme.onSurfaceVariant;val grid=MaterialTheme.colorScheme.outlineVariant
    val ref=remember(source,target,reference){
        if(source!=null&&target!=null)runCatching{FrFormat.commonReference(source,target,reference)}.getOrNull()
        else (source?:target)?.let{reference.toDouble().coerceIn(it.low,it.high)}?:reference.toDouble()
    }
    val curves=remember(source,target,state,level,ref,normalized,showPre,primary,preview){
        val trace=mutableListOf<FrTrace>()
        val sourceOffset=if(normalized&&ref!=null)source?.at(ref)?.let{level-it}?:0.0 else 0.0
        val targetOffset=if(normalized&&ref!=null)target?.at(ref)?.let{level-it}?:0.0 else 0.0
        val src=source?.points?: (0..256).map{FrPoint(20*1000.0.pow(it/256.0),if(normalized)level else 0.0)}
        val shift=if(source==null)0.0 else sourceOffset
        trace.add(FrTrace(if(source==null)"Flat" else "Original",src.map{it.copy(db=it.db+shift)},Color(0xffe6aa36)))
        val lo=src.first().hz;val hi=src.last().hz
        val sample=(0..400).map{lo*(hi/lo).pow(it/400.0)}.plus(state.bands.map{it.f.toDouble()}.filter{it in lo..hi}).distinct().sorted()
        val eq=sample.map{f->val hz=f.coerceIn(lo,hi);FrPoint(hz,(source?.at(hz)?:if(normalized)level else 0.0)+shift+NativePeq.response(state.bands,hz)+state.global+(if(showPre)state.pre else 0.0))}
        trace.add(FrTrace(if(preview)"AutoEQ (черновик)" else "Equalized",eq,primary))
        target?.let{trace.add(FrTrace("Target",it.points.map{p->p.copy(db=p.db+targetOffset)},Color(0xff72cfad)))}
        trace
    }
    val all=curves.flatMap{it.points}
    val minDb=floor((all.minOf{it.db}-2)/5)*5;val maxDb=ceil((all.maxOf{it.db}+2)/5)*5
    val low=min(minDb,maxDb-10)
    Canvas(Modifier.fillMaxWidth().height(245.dp)){
        val left=36.dp.toPx();val right=size.width-8.dp.toPx();val top=9.dp.toPx();val bottom=size.height-20.dp.toPx()
        if(right<=left||bottom<=top)return@Canvas
        fun x(f:Double)=left+(right-left)*(ln(f/20)/ln(1000.0)).toFloat()
        fun y(db:Double)=bottom-(bottom-top)*((db-low)/(maxDb-low)).toFloat()
        val paint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply{color=ink.toArgb();textSize=10.sp.toPx()}
        for(i in 0..5){val v=low+(maxDb-low)*i/5;val yy=y(v);drawLine(grid,Offset(left,yy),Offset(right,yy));drawContext.canvas.nativeCanvas.drawText(fmt(v,0),0f,yy+3.dp.toPx(),paint)}
        for(f in listOf(20,50,100,200,500,1000,2000,5000,10000,20000)){
            val xx=x(f.toDouble());drawLine(grid,Offset(xx,top),Offset(xx,bottom))
            if(f in listOf(20,100,500,1000,5000,20000)){val label=freq(f);drawContext.canvas.nativeCanvas.drawText(label,(xx-paint.measureText(label)/2).coerceIn(0f,(size.width-paint.measureText(label)).coerceAtLeast(0f)),size.height-3.dp.toPx(),paint)}
        }
        curves.forEach{t->val path=Path();t.points.forEachIndexed{i,p->if(i==0)path.moveTo(x(p.hz),y(p.db))else path.lineTo(x(p.hz),y(p.db))};drawPath(path,t.color,style=Stroke(1.7.dp.toPx()))}
    }
    Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){curves.forEach{Text("— "+it.label,color=it.color,fontSize=11.sp)}}
    if(normalized)Text(if(ref==null)"Нет общей области: показаны исходные уровни" else "Опора: ${fmt(level,0)} дБ / ${ref.roundToInt()} Гц",style=MaterialTheme.typography.labelSmall)
}

private data class SavedPeq(val id:String,val name:String,val state:PeqState)
@Composable internal fun PresetWorkspace(prefs:SharedPreferences,state:PeqState,busy:Boolean,load:(PeqState)->Unit,encode:(PeqState)->String,decode:(String)->PeqState){
    val ctx=LocalContext.current;val scope=rememberCoroutineScope()
    var message by remember{mutableStateOf("")}
    var libraryReadable by remember{mutableStateOf(true)}
    var items by remember{mutableStateOf(runCatching{
        val arr=JSONArray(prefs.getString("preset_library_v1","[]"))
        (0 until arr.length()).map{val o=arr.getJSONObject(it);SavedPeq(o.getString("id"),o.getString("name"),decode(o.getJSONObject("state").toString()))}
    }.getOrElse{libraryReadable=false;message="Ошибка чтения библиотеки. Перезапись заблокирована.";emptyList()})}
    var io by remember{mutableStateOf(false)}
    var naming by remember{mutableStateOf(false)}
    var rename by remember{mutableStateOf<SavedPeq?>(null)}
    var deleting by remember{mutableStateOf<SavedPeq?>(null)}
    var exportData by remember{mutableStateOf("")}
    fun store(next:List<SavedPeq>){
        check(libraryReadable){"Библиотека недоступна для записи"}
        require(next.size<=100){"Не более 100 пресетов"}
        val arr=JSONArray();next.forEach{arr.put(JSONObject().put("id",it.id).put("name",it.name).put("state",JSONObject(encode(it.state))))}
        check(prefs.edit().putString("preset_library_v1",arr.toString()).commit()){"Не удалось сохранить библиотеку"}
        items=next
    }
    fun validate(s:PeqState):PeqState{require(s.bands.all{it.type==0||runCatching{NativeWrite.canonical(it)}.isSuccess}){"Неподдерживаемые параметры фильтра"};NativeWrite.plan(NativePeq.defaults(),s);return s}
    val importPreset=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null){io=true;scope.launch{
            try{
                val (name,raw)=withContext(Dispatchers.IO){ctx.readLocal(uri)}
                val json=raw.trimStart('\uFEFF',' ','\n','\r','\t').startsWith("{")
                val preset=if(json){
                    val j=JSONObject(raw.trimStart('\uFEFF',' ','\n','\r','\t'))
                    require(!j.has("format")||j.optString("format")=="hub-mobile-peq-v1"){"Неизвестный формат JSON"}
                    val obj=j.optJSONObject("state")?:j
                    SavedPeq(UUID.randomUUID().toString(),j.optString("name",name.substringBeforeLast('.')).take(80),validate(decode(obj.toString())))
                }else SavedPeq(UUID.randomUUID().toString(),name.substringBeforeLast('.').take(80),PeqTextFormat.parse(raw,state.global))
                store(items+preset);message="Импортирован: "+preset.name
            }catch(e:Exception){message=e.message?:"Ошибка импорта"}finally{io=false}
        }}
    }
    val exportJson=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")){uri->
        val raw=exportData;if(uri!=null){io=true;scope.launch{try{withContext(Dispatchers.IO){ctx.writeLocal(uri,raw)};message="JSON сохранён"}catch(e:Exception){message=e.message?:"Ошибка экспорта"}finally{io=false}}}
    }
    val exportText=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")){uri->
        val raw=exportData;if(uri!=null){io=true;scope.launch{try{withContext(Dispatchers.IO){ctx.writeLocal(uri,raw)};message="TXT сохранён"}catch(e:Exception){message=e.message?:"Ошибка экспорта"}finally{io=false}}}
    }
    fun fileName(name:String)=name.replace(Regex("[^\\p{L}\\p{N}._-]"),"_").take(60).ifBlank{"preset"}
    fun json(name:String,s:PeqState){try{exportData=JSONObject().put("format","hub-mobile-peq-v1").put("name",name).put("state",JSONObject(encode(s))).toString(2);exportJson.launch(fileName(name)+".json")}catch(e:Exception){message=e.message?:"Ошибка экспорта"}}
    fun text(name:String,s:PeqState){try{exportData=PeqTextFormat.export(s);require(s.bands.any{it.type==2}){"Нет активных PK-фильтров"};exportText.launch(fileName(name)+".txt")}catch(e:Exception){message=e.message?:"Ошибка экспорта"}}
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp).padding(bottom=DockClearance),verticalArrangement=Arrangement.spacedBy(8.dp)){
        Text("Пресеты",style=MaterialTheme.typography.titleLarge)
        Text("Библиотека на устройстве · ${items.size}/100",style=MaterialTheme.typography.bodySmall)
        Button({rename=null;naming=true},enabled=!busy&&!io,modifier=Modifier.fillMaxWidth()){Text("Сохранить текущий PEQ")}
        OutlinedButton({importPreset.launch(arrayOf("*/*"))},enabled=!busy&&!io,modifier=Modifier.fillMaxWidth()){Text("Импорт из файла")}
        Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){OutlinedButton({json("HubMobile",state)},enabled=!io,modifier=Modifier.weight(1f)){Text("Экспорт JSON")};OutlinedButton({text("AutoEQ",state)},enabled=!io,modifier=Modifier.weight(1f)){Text("Экспорт TXT")}}
        if(io)LinearProgressIndicator(Modifier.fillMaxWidth())
        items.asReversed().forEach{item->
            key(item.id){OutlinedCard(Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                Text(item.name,style=MaterialTheme.typography.titleMedium)
                Text("${item.state.bands.count{it.type!=0}} полос · Preamp ${fmt(item.state.pre,1)} · Global ${fmt(item.state.global,0)} дБ",style=MaterialTheme.typography.bodySmall)
                Button({load(item.state)},enabled=!busy&&!io){Text("В редактор")}
                Row{TextButton({rename=item;naming=true},enabled=!io){Text("Имя")};TextButton({json(item.name,item.state)},enabled=!io){Text("JSON")};TextButton({text(item.name,item.state)},enabled=!io){Text("TXT")};TextButton({deleting=item},enabled=!io){Text("Удалить")}}
            }}}
        }
        HorizontalDivider()
        Text("Восстановление",style=MaterialTheme.typography.titleMedium)
        listOf("draft" to "Старый черновик","recovery" to "До повторного чтения","hardware_backup" to "Резервная копия ЦАП").forEach{(key,label)->
            OutlinedButton({try{load(decode(prefs.getString(key,null)?:error("Нет копии")))}catch(e:Exception){message=e.message?:"Ошибка"}},enabled=!busy&&!io&&prefs.contains(key),modifier=Modifier.fillMaxWidth()){Text(label)}
        }
        if(message.isNotEmpty())Text(message,style=MaterialTheme.typography.bodySmall)
        Text("Загрузка не отправляет команды в ЦАП. JSON хранит все типы фильтров и Global Gain; TXT AutoEQ поддерживает только PK и сохраняет текущий Global при импорте.",style=MaterialTheme.typography.labelSmall)
    }
    if(naming){
        var name by remember(rename?.id){mutableStateOf(rename?.name?:"Новый пресет")}
        AlertDialog(onDismissRequest={naming=false},title={Text(if(rename==null)"Сохранить пресет" else "Переименовать")},text={OutlinedTextField(name,{name=it.take(80)},singleLine=true,label={Text("Название")})},confirmButton={TextButton({
            try{val existing=rename;val title=name.trim();require(title.isNotEmpty());store(if(existing==null)items+SavedPeq(UUID.randomUUID().toString(),title,state)else items.map{if(it.id==existing.id)it.copy(name=title)else it});naming=false;message="Сохранено"}catch(e:Exception){message=e.message?:"Ошибка"}
        },enabled=name.isNotBlank()){Text("Готово")}},dismissButton={TextButton({naming=false}){Text("Отмена")}})
    }
    deleting?.let{item->AlertDialog(onDismissRequest={deleting=null},title={Text("Удалить «${item.name}»?")},text={Text("Только локальный пресет. Настройки ЦАП не изменятся.")},confirmButton={TextButton({try{store(items.filter{it.id!=item.id});deleting=null}catch(e:Exception){message=e.message?:"Ошибка"}}){Text("Удалить")}},dismissButton={TextButton({deleting=null}){Text("Отмена")}})}
}
