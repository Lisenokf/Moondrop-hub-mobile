package dev.hubmobile

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.UUID
import kotlin.math.*

internal fun Context.readLocal(uri:Uri):Pair<String,String>{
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
internal fun restoreCurve(prefs:SharedPreferences,key:String)=runCatching{
    prefs.getString("fr_"+key,null)?.let{FrFormat.parse(prefs.getString("fr_"+key+"_name","АЧХ")?:"АЧХ",it)}
}.getOrNull()
internal fun storeCurve(prefs:SharedPreferences,key:String,curve:FrCurve?){
    val e=prefs.edit()
    if(curve==null)e.remove("fr_"+key).remove("fr_"+key+"_name") else e.putString("fr_"+key,curve.text()).putString("fr_"+key+"_name",curve.name)
    e.apply()
}
@Composable internal fun FrWorkspace(state:PeqState,level:Double,reference:Int,normalized:Boolean,busy:Boolean,a:FrCurve?,b:FrCurve?,pickSource:()->Unit,pickTarget:()->Unit,clearSource:()->Unit,clearTarget:()->Unit,load:(PeqState)->Unit){
    val scope=rememberCoroutineScope()
    var message by remember(a,b,reference){mutableStateOf("")}
    var working by remember(a,b,reference){mutableStateOf(false)}
    var fit by remember(a,b,reference){mutableStateOf<FitResult?>(null)}
    var showFit by remember{mutableStateOf(true)}
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp).padding(bottom=DockClearance),verticalArrangement=Arrangement.spacedBy(10.dp)){
        Text("АЧХ",style=MaterialTheme.typography.titleLarge)
        Text("Исходное измерение, целевая кривая и результат PEQ",style=MaterialTheme.typography.bodySmall)
        CurveCard("Original FR",a,!working,pickSource,clearSource)
        CurveCard("Target FR",b,!working,pickTarget,clearTarget)
        val preview=fit?.state?.takeIf{showFit}
        FrPlot(a,b,preview?:state,level,reference,normalized,preview!=null)
        Text("Сравнение формы АЧХ без Preamp и Global Gain. Normalize выравнивает кривые по общей опорной частоте.",style=MaterialTheme.typography.labelSmall)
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
                Text("Запас до клиппинга будет рассчитан при загрузке в DSP.",style=MaterialTheme.typography.labelSmall)
                Row(verticalAlignment=Alignment.CenterVertically){Text("Показать расчёт на графике",Modifier.weight(1f));Switch(showFit,{showFit=it})}
                result.state.bands.filter{it.type!=0}.forEachIndexed{i,band->Text("${i+1}. PK · ${band.f} Гц · ${fmt(band.g)} дБ · Q ${fmt(band.q,2)}",style=MaterialTheme.typography.bodySmall)}
                OutlinedButton({load(result.state.copy(global=state.global))},enabled=!busy){Text("Загрузить в DSP")}
            }}
        }
        if(message.isNotEmpty())Text(message,style=MaterialTheme.typography.bodySmall)
        Text("Импорт: TXT / CSV / TSV, частота в Гц и уровень в дБ, десятичная точка. Онлайн-источники и локальная библиотека доступны через выбор FR.",style=MaterialTheme.typography.labelSmall)
    }
}
@Composable private fun CurveCard(title:String,curve:FrCurve?,enabled:Boolean,open:()->Unit,clear:()->Unit){
    OutlinedCard(Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp)){
        Text(title,style=MaterialTheme.typography.titleSmall)
        Text(curve?.let{"${it.name} · ${it.points.size} точек"}?:"Не загружено",style=MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
            TextButton(open,enabled=enabled){Text(if(curve==null)"Выбрать" else "Заменить")}
            if(curve!=null)TextButton(clear,enabled=enabled){Text("Удалить")}
        }
    }}
}
private data class FrTrace(val label:String,val points:List<FrPoint>,val color:Color)
@Composable private fun FrPlot(source:FrCurve?,target:FrCurve?,state:PeqState,level:Double,reference:Int,normalized:Boolean,preview:Boolean){
    val primary=MaterialTheme.colorScheme.primary;val ink=MaterialTheme.colorScheme.onSurfaceVariant;val grid=MaterialTheme.colorScheme.outlineVariant
    val ref=remember(source,target,reference){
        if(source!=null&&target!=null)runCatching{FrFormat.commonReference(source,target,reference)}.getOrNull()
        else (source?:target)?.let{reference.toDouble().coerceIn(it.low,it.high)}?:reference.toDouble()
    }
    val curves=remember(source,target,state.bands,level,ref,normalized,primary,preview){
        val trace=mutableListOf<FrTrace>()
        val sourceOffset=if(normalized&&ref!=null)source?.at(ref)?.let{level-it}?:0.0 else 0.0
        val targetOffset=if(normalized&&ref!=null)target?.at(ref)?.let{level-it}?:0.0 else 0.0
        val src=source?.points?: (0..256).map{FrPoint(20*1000.0.pow(it/256.0),if(normalized)level else 0.0)}
        val shift=if(source==null)0.0 else sourceOffset
        trace.add(FrTrace(if(source==null)"Flat" else "Original",src.map{it.copy(db=it.db+shift)},Color(0xffe6aa36)))
        val lo=src.first().hz;val hi=src.last().hz
        val sample=(0..400).map{lo*(hi/lo).pow(it/400.0)}.plus(state.bands.map{it.f.toDouble()}.filter{it in lo..hi}).distinct().sorted()
        val eqAtRef=if(normalized&&ref!=null)NativePeq.response(state.bands,ref)else 0.0
        val eq=sample.map{f->val hz=f.coerceIn(lo,hi);FrPoint(hz,(source?.at(hz)?:if(normalized)level else 0.0)+shift+NativePeq.response(state.bands,hz)-eqAtRef)}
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
@Composable internal fun PresetWorkspace(prefs:SharedPreferences,state:PeqState,busy:Boolean,canApply:Boolean,multi:Boolean,load:(PeqState)->Unit,applyPreset:(PeqState)->Unit,decode:(String)->PeqState){
    val ctx=LocalContext.current;val scope=rememberCoroutineScope()
    var message by remember{mutableStateOf("")}
    var libraryReadable by remember{mutableStateOf(true)}
    var items by remember{mutableStateOf(runCatching{
        val arr=JSONArray(prefs.getString("preset_library_v2",null)?:prefs.getString("preset_library_v1","[]"))
        (0 until arr.length()).map{val o=arr.getJSONObject(it);val s=if(o.has("txt"))PeqTextFormat.parse(o.getString("txt"),0.0)else decode(o.getJSONObject("state").toString());SavedPeq(o.getString("id"),o.getString("name"),s.copy(pre=0.0,global=0.0))}
    }.getOrElse{libraryReadable=false;message="Ошибка чтения библиотеки. Перезапись заблокирована.";emptyList()})}
    var io by remember{mutableStateOf(false)}
    var naming by remember{mutableStateOf(false)}
    var rename by remember{mutableStateOf<SavedPeq?>(null)}
    var deleting by remember{mutableStateOf<SavedPeq?>(null)}
    var previewId by remember{mutableStateOf<String?>(null)}
    var exportData by remember{mutableStateOf("")}
    fun store(next:List<SavedPeq>){
        check(libraryReadable){"Библиотека недоступна для записи"}
        require(next.size<=100){"Не более 100 пресетов"}
        val arr=JSONArray();val validated=next.map{val txt=PeqTextFormat.exportHub(it.state);val parsed=PeqTextFormat.parse(txt,0.0);arr.put(JSONObject().put("id",it.id).put("name",it.name).put("txt",txt));it.copy(state=parsed)}
        check(prefs.edit().putString("preset_library_v2",arr.toString()).commit()){"Не удалось сохранить библиотеку"}
        items=validated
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
                    SavedPeq(UUID.randomUUID().toString(),j.optString("name",name.substringBeforeLast('.')).take(80),validate(decode(JSONObject(obj.toString()).put("pre",0.0).put("global",0.0).toString())))
                }else SavedPeq(UUID.randomUUID().toString(),name.substringBeforeLast('.').take(80),PeqTextFormat.parse(raw,0.0).copy(pre=0.0,global=0.0))
                store(items+preset);message="Импортирован: "+preset.name
            }catch(e:Exception){message=e.message?:"Ошибка импорта"}finally{io=false}
        }}
    }
    val exportText=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")){uri->
        val raw=exportData;if(uri!=null){io=true;scope.launch{try{withContext(Dispatchers.IO){ctx.writeLocal(uri,raw)};message="TXT сохранён"}catch(e:Exception){message=e.message?:"Ошибка экспорта"}finally{io=false}}}
    }
    fun fileName(name:String)=name.replace(Regex("[^\\p{L}\\p{N}._-]"),"_").take(60).ifBlank{"preset"}
    fun text(name:String,s:PeqState){try{exportData=PeqTextFormat.exportHub(s);exportText.launch(fileName(name)+".txt")}catch(e:Exception){message=e.message?:"Ошибка экспорта"}}
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp).padding(bottom=DockClearance),verticalArrangement=Arrangement.spacedBy(8.dp)){
        Text("Пресеты",style=MaterialTheme.typography.titleLarge)
        Text("Библиотека на устройстве · ${items.size}/100",style=MaterialTheme.typography.bodySmall)
        Button({rename=null;naming=true},enabled=!busy&&!io,modifier=Modifier.fillMaxWidth()){Text("Сохранить пресет · TXT Hub")}
        OutlinedButton({importPreset.launch(arrayOf("*/*"))},enabled=!busy&&!io,modifier=Modifier.fillMaxWidth()){Text("Импорт из файла")}
        OutlinedButton({text("eq",state)},enabled=!io,modifier=Modifier.fillMaxWidth()){Text("Экспорт eq.txt")}
        if(io)LinearProgressIndicator(Modifier.fillMaxWidth())
        items.asReversed().forEach{item->
            key(item.id){OutlinedCard(Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                Column(Modifier.fillMaxWidth().clickable{previewId=item.id},verticalArrangement=Arrangement.spacedBy(4.dp)){
                    Text(item.name,style=MaterialTheme.typography.titleMedium)
                    Text("${item.state.bands.count{it.type!=0}} полос · TXT Hub",style=MaterialTheme.typography.bodySmall)
                    PresetMiniGraph(item.state.bands)
                }
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    FilledTonalIconButton({load(item.state)},enabled=!busy&&!io){PresetActionGlyph("editor","В редактор")}
                    FilledIconButton({applyPreset(item.state)},enabled=canApply&&!busy&&!io){PresetActionGlyph("apply","Применить временно")}
                    Spacer(Modifier.weight(1f))
                    IconButton({rename=item;naming=true},enabled=!io){PresetActionGlyph("rename","Переименовать")}
                    IconButton({text(item.name,item.state)},enabled=!io){PresetActionGlyph("export","Экспорт TXT")}
                    IconButton({deleting=item},enabled=!io){PresetActionGlyph("delete","Удалить")}
                }
            }}}
        }
        HorizontalDivider()
        Text("Восстановление фильтров",style=MaterialTheme.typography.titleMedium)
        listOf("draft" to "Старый черновик","recovery" to "До повторного чтения","hardware_backup" to "Резервная копия ЦАП").forEach{(key,label)->
            OutlinedButton({try{load(decode(prefs.getString(key,null)?:error("Нет копии")))}catch(e:Exception){message=e.message?:"Ошибка"}},enabled=!busy&&!io&&prefs.contains(key),modifier=Modifier.fillMaxWidth()){Text(label)}
        }
        if(message.isNotEmpty())Text(message,style=MaterialTheme.typography.bodySmall)
        Text("Пресеты хранят только восемь полос в формате TXT Hub. Global Gain остаётся текущим, Preamp вычисляется по суммарному PEQ при загрузке. «В редактор» не отправляет команды в ЦАП. «Применить» открывает подтверждение временной записи на главном экране, без flash.",style=MaterialTheme.typography.labelSmall)
    }
    items.firstOrNull{it.id==previewId}?.let{item->
        PresetPreviewDialog(item.name,item.state,state.global,multi,!busy&&!io,canApply&&!busy&&!io,!io,
            close={previewId=null},editor={previewId=null;load(item.state)},apply={previewId=null;applyPreset(item.state)},
            rename={previewId=null;rename=item;naming=true},export={text(item.name,item.state)},delete={previewId=null;deleting=item})
    }
    if(naming){
        var name by remember(rename?.id){mutableStateOf(rename?.name?:"Новый пресет")}
        AlertDialog(onDismissRequest={naming=false},title={Text(if(rename==null)"Сохранить пресет" else "Переименовать")},text={OutlinedTextField(name,{name=it.take(80)},singleLine=true,label={Text("Название")})},confirmButton={TextButton({
            try{val existing=rename;val title=name.trim();require(title.isNotEmpty());store(if(existing==null)items+SavedPeq(UUID.randomUUID().toString(),title,state.copy(pre=0.0,global=0.0))else items.map{if(it.id==existing.id)it.copy(name=title)else it});naming=false;message="Сохранено"}catch(e:Exception){message=e.message?:"Ошибка"}
        },enabled=name.isNotBlank()){Text("Готово")}},dismissButton={TextButton({naming=false}){Text("Отмена")}})
    }
    deleting?.let{item->AlertDialog(onDismissRequest={deleting=null},title={Text("Удалить «${item.name}»?")},text={Text("Только локальный пресет. Настройки ЦАП не изменятся.")},confirmButton={TextButton({try{store(items.filter{it.id!=item.id});deleting=null}catch(e:Exception){message=e.message?:"Ошибка"}}){Text("Удалить")}},dismissButton={TextButton({deleting=null}){Text("Отмена")}})}
}

/** Same graph and faders as the DSP screen, with selection-only interactions. */
@Composable private fun PresetPreviewDialog(name:String,stored:PeqState,global:Double,multi:Boolean,canEdit:Boolean,canApply:Boolean,canManage:Boolean,
    close:()->Unit,editor:()->Unit,apply:()->Unit,rename:()->Unit,export:()->Unit,delete:()->Unit){
    val preview=remember(stored.bands,global){stored.copy(pre=NativePeq.autoPreamp(stored.bands),global=global)}
    var selected by remember(stored){mutableIntStateOf(0)}
    var showPre by remember{mutableStateOf(false)}
    var scale by remember(preview){mutableStateOf(when{
        preview.bands.any{abs(it.g)>12}||abs(global)>12->24f
        else->12f
    })}
    val progress=remember{Animatable(0f)}
    var closing by remember{mutableStateOf(false)}
    LaunchedEffect(closing){
        progress.animateTo(if(closing)0f else 1f,tween(if(closing)180 else 260))
        if(closing)close()
    }
    Dialog(onDismissRequest={closing=true},properties=DialogProperties(usePlatformDefaultWidth=false)){
        Surface(Modifier.fillMaxWidth(.96f).fillMaxHeight(.82f).graphicsLayer{
            scaleX=.86f+.14f*progress.value;scaleY=.86f+.14f*progress.value;alpha=progress.value
        },shape=MaterialTheme.shapes.extraLarge,color=MaterialTheme.colorScheme.surfaceContainerHigh){
            Column(Modifier.fillMaxSize().padding(12.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
                Row(verticalAlignment=Alignment.CenterVertically){
                    Column(Modifier.weight(1f)){Text(name,style=MaterialTheme.typography.titleLarge,maxLines=2);Text("Предпросмотр · только чтение",style=MaterialTheme.typography.labelSmall)}
                    IconButton({closing=true}){PresetActionGlyph("close","Закрыть")}
                }
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()){
                    val wide=maxWidth>maxHeight&&maxWidth>500.dp
                    val graphPart:@Composable (Modifier)->Unit={mod->Column(mod){
                        Row(verticalAlignment=Alignment.CenterVertically){
                            Text("PEQ",Modifier.weight(1f),style=MaterialTheme.typography.labelMedium)
                            Text("Pre "+fmt(preview.pre,0)+" dB",style=MaterialTheme.typography.labelSmall)
                            IconButton({showPre=!showPre}){PresetActionGlyph(if(showPre)"apply" else "wave","Показать / скрыть Preamp")}
                            TextButton({scale=when(scale){6f->12f;12f->24f;24f->48f;else->6f}},contentPadding=PaddingValues(3.dp)){Text("±"+scale.toInt()+" dB",fontSize=11.sp)}
                        }
                        Graph(preview,selected,showPre,scale,multi,Modifier.weight(1f).fillMaxWidth(),{_,_->},{selected=it},readOnly=true)
                    }}
                    val mixPart:@Composable (Modifier)->Unit={mod->Column(mod,verticalArrangement=Arrangement.spacedBy(5.dp)){
                        Row(Modifier.weight(1f).fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(3.dp)){
                            preview.bands.forEachIndexed{i,band->Fader(band,i,selected==i,if(multi)palette[i]else MaterialTheme.colorScheme.primary,Modifier.weight(1f).fillMaxHeight(),false,{selected=i},{},readOnly=true)}
                        }
                        val band=preview.bands[selected]
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(5.dp)){
                            Surface(Modifier.weight(1f).height(46.dp),shape=MaterialTheme.shapes.small,color=MaterialTheme.colorScheme.surfaceVariant){
                                Box(contentAlignment=Alignment.Center){FilterGlyph(band.type,MaterialTheme.colorScheme.primary,Modifier.size(28.dp,20.dp))}
                            }
                            PreviewParam("Freq",band.f.toString()+" Hz",Modifier.weight(1.3f))
                            PreviewParam("Gain",if(band.type in 4..5)"—" else fmt(band.g)+" dB",Modifier.weight(1f))
                            PreviewParam("Q",fmt(band.q,2),Modifier.weight(1f))
                        }
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(5.dp)){
                            PreviewParam("Global · текущий",fmt(global,0)+" dB",Modifier.weight(1f))
                            PreviewParam("Preamp · авто",fmt(preview.pre,0)+" dB",Modifier.weight(1f))
                        }
                    }}
                    if(wide)Row(Modifier.fillMaxSize(),horizontalArrangement=Arrangement.spacedBy(10.dp)){graphPart(Modifier.weight(1f).fillMaxHeight());mixPart(Modifier.weight(1f).fillMaxHeight())}
                    else if(maxHeight<330.dp)Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())){graphPart(Modifier.fillMaxWidth().height(200.dp));mixPart(Modifier.fillMaxWidth().height(200.dp))}
                    else Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(7.dp)){graphPart(Modifier.weight(1f).fillMaxWidth());mixPart(Modifier.weight(1f).fillMaxWidth())}
                }
                HorizontalDivider()
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically){
                    FilledTonalIconButton(editor,enabled=canEdit&&!closing){PresetActionGlyph("editor","В редактор")}
                    FilledIconButton(apply,enabled=canApply&&!closing){PresetActionGlyph("apply","Применить временно")}
                    Spacer(Modifier.weight(1f))
                    IconButton(rename,enabled=canManage&&!closing){PresetActionGlyph("rename","Переименовать")}
                    IconButton(export,enabled=canManage&&!closing){PresetActionGlyph("export","Экспорт TXT")}
                    IconButton(delete,enabled=canManage&&!closing){PresetActionGlyph("delete","Удалить")}
                }
            }
        }
    }
}

@Composable private fun PreviewParam(title:String,value:String,modifier:Modifier){
    Surface(modifier.height(46.dp),shape=MaterialTheme.shapes.small,color=MaterialTheme.colorScheme.surfaceVariant){
        Column(horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
            Text(title,fontSize=10.sp,maxLines=1);Text(value,fontSize=12.sp,maxLines=1)
        }
    }
}

@Composable internal fun ExportHubButton(state:PeqState,enabled:Boolean,onStatus:(String)->Unit){
    val ctx=LocalContext.current;val scope=rememberCoroutineScope()
    var raw by remember{mutableStateOf("")}
    val save=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")){uri->
        if(uri!=null){val snapshot=raw;scope.launch{
            try{withContext(Dispatchers.IO){ctx.writeLocal(uri,snapshot)};onStatus("TXT Hub сохранён")}
            catch(e:Exception){onStatus(e.message?:"Ошибка экспорта")}
        }}
    }
    TextButton({try{raw=PeqTextFormat.exportHub(state);save.launch("eq.txt")}catch(e:Exception){onStatus(e.message?:"Ошибка экспорта")}},enabled=enabled,contentPadding=PaddingValues(horizontal=4.dp,vertical=0.dp)){Text("TXT",fontSize=11.sp)}
}

@Composable private fun PresetMiniGraph(bands:List<Band>,height:androidx.compose.ui.unit.Dp=78.dp){
    val color=MaterialTheme.colorScheme.primary
    val grid=MaterialTheme.colorScheme.outlineVariant
    val ink=MaterialTheme.colorScheme.onSurfaceVariant
    val samples=remember(bands){
        val coeffs=bands.filter{it.type!=0&&NativePeq.usable(it)}.map{NativePeq.coeff(it)}
        ((0..256).map{20.0*1000.0.pow(it/256.0)}+bands.filter{it.type!=0}.map{it.f.toDouble()}).distinct().sorted().map{f->f to coeffs.sumOf{NativePeq.db(it,f)}}
    }
    val scale=remember(samples){max(6.0,ceil((samples.maxOfOrNull{abs(it.second)}?:0.0)/3)*3)}
    Canvas(Modifier.fillMaxWidth().height(height)){
        val left=24.dp.toPx();val right=size.width-7.dp.toPx();val top=5.dp.toPx();val bottom=size.height-15.dp.toPx()
        if(right<=left||bottom<=top)return@Canvas
        fun x(f:Double)=left+(right-left)*(ln(f/20)/ln(1000.0)).toFloat()
        fun y(db:Double)=top+(bottom-top)*((scale-db)/(2*scale)).toFloat()
        val paint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply{this.color=ink.toArgb();textSize=9.sp.toPx()}
        for(v in listOf(-scale,0.0,scale)){drawLine(grid,Offset(left,y(v)),Offset(right,y(v)),if(v==0.0)1.3.dp.toPx()else .6.dp.toPx());drawContext.canvas.nativeCanvas.drawText(fmt(v,0),0f,y(v)+3.dp.toPx(),paint)}
        for(f in listOf(20,100,1000,10000,20000)){val xx=x(f.toDouble());drawLine(grid,Offset(xx,top),Offset(xx,bottom));if(f!=20000){val label=freq(f);drawContext.canvas.nativeCanvas.drawText(label,(xx-paint.measureText(label)/2).coerceIn(0f,(size.width-paint.measureText(label)).coerceAtLeast(0f)),size.height-2.dp.toPx(),paint)}}
        val path=Path();samples.forEachIndexed{i,(f,v)->if(i==0)path.moveTo(x(f),y(v))else path.lineTo(x(f),y(v))}
        drawPath(path,color,style=Stroke(1.7.dp.toPx()))
    }
}
