package dev.hubmobile

import android.app.PendingIntent
import android.content.*
import android.content.res.Configuration
import android.hardware.usb.*
import android.os.*
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import org.json.*
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.*

class NativeActivity:ComponentActivity(){
    private val usb by lazy {getSystemService(USB_SERVICE) as UsbManager}
    private val prefs by lazy {getSharedPreferences("native_v07",MODE_PRIVATE)}
    private val worker=Executors.newSingleThreadExecutor()
    private val perm="dev.hubmobile.NATIVE_USB_PERMISSION"
    private var gone=false
    private var foreground=true
    private var permissionPending=false
    private var generation=0
    private var deviceKey:String?=null
    private var dirty=false
    private var autoConnect by mutableStateOf(true)
    private var state by mutableStateOf(NativePeq.defaults())
    private var status by mutableStateOf("Поиск устройства…")
    private var details by mutableStateOf("USB • только чтение")
    private var connected by mutableStateOf(false)
    private var busy by mutableStateOf(false)
    private var connectionDialog by mutableStateOf(true)
    private var theme by mutableStateOf("system")
    private var accentMode by mutableStateOf("system")
    private var accentHex by mutableStateOf("#80CBB2")
    private var multi by mutableStateOf(false)
    private val journal=StringBuilder()
    private var logText by mutableStateOf("")
    private var revision by mutableIntStateOf(0)
    private fun log(s:String){runOnUiThread{if(!gone){journal.append(s).append('\n');if(journal.length>24000)journal.delete(0,journal.length-24000);logText=journal.toString()}}}
    private fun target()=usb.deviceList.values.firstOrNull{it.vendorId==0x35d8&&it.productId==0x98d4}
    private fun edit(v:PeqState){state=v;dirty=true}
    private fun encode(s:PeqState):String=JSONObject().put("pre",s.pre).put("global",s.global).put("bands",JSONArray().apply{s.bands.forEach{put(JSONObject().put("type",it.type).put("f",it.f).put("g",it.g).put("q",it.q))}}).toString()
    private fun decode(raw:String):PeqState {val j=JSONObject(raw);val a=j.getJSONArray("bands");require(a.length()==8);val b=(0..7).map{val o=a.getJSONObject(it);Band(o.getInt("type"),o.getInt("f"),o.getDouble("g"),o.getDouble("q"))};require(b.all{NativePeq.valid(it)});val p=j.getDouble("pre");val g=j.getDouble("global");require(p.isFinite()&&g.isFinite());return PeqState(b,p,g)}
    private fun save(key:String){prefs.edit().putString(key,encode(state)).apply();revision++}
    private fun load(key:String){try{edit(decode(prefs.getString(key,null)?:error("Нет черновика")));status="Черновик загружен"}catch(e:Exception){status=e.message?:"Ошибка черновика"}}
    private fun scan(request:Boolean=true){
        if(!foreground||gone||busy||permissionPending)return
        val d=target();if(d==null){connected=false;deviceKey=null;status="FreeDSP Mini не найден";return}
        status="FreeDSP Mini обнаружен";deviceKey=d.deviceName
        if(usb.hasPermission(d)){read(d);return}
        connected=false
        if(!request){status="Требуется USB-разрешение";return}
        permissionPending=true;connectionDialog=true;status="Ожидание разрешения Android"
        try{val pi=PendingIntent.getBroadcast(this,73,Intent(perm).setPackage(packageName),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE);usb.requestPermission(d,pi)}
        catch(e:Exception){permissionPending=false;status=e.message?:"Ошибка разрешения"}
    }
    private fun read(d:UsbDevice){
        if(busy||gone||!foreground||!usb.hasPermission(d))return
        if(dirty)save("recovery")
        val token=++generation;busy=true;connected=false;status="Считывание PEQ…";deviceKey=d.deviceName
        worker.execute{
            try{val result=NativeUsb(usb,d,::log).use{it.readAll{p->runOnUiThread{if(!gone&&token==generation)status=p}}}
                runOnUiThread{if(!gone&&token==generation){busy=false;if(usb.deviceList.containsKey(d.deviceName)&&usb.hasPermission(d)){state=result.state;dirty=false;connected=true;details="FW "+result.firmware+" · слот "+result.slot;status="Считано 8 фильтров";connectionDialog=false}else status="ЦАП отключён"}}
            }catch(e:Exception){log("Read: "+e);runOnUiThread{if(!gone&&token==generation){busy=false;connected=false;status=e.message?:"Ошибка чтения"}}}
        }
    }
    private val receiver=object:BroadcastReceiver(){override fun onReceive(c:Context,i:Intent){
        when(i.action){
            perm->{if(!permissionPending)return;permissionPending=false;val d=target();if(d!=null&&usb.hasPermission(d)&&d.deviceName==deviceKey&&foreground)read(d)else status="USB-доступ не предоставлен"}
            UsbManager.ACTION_USB_DEVICE_ATTACHED->{if(autoConnect&&foreground&&!busy&&target()!=null){connectionDialog=true;scan()}}
            UsbManager.ACTION_USB_DEVICE_DETACHED->{if(deviceKey!=null&&!usb.deviceList.containsKey(deviceKey)){generation++;busy=false;permissionPending=false;connected=false;deviceKey=null;status="ЦАП отключён";details="USB • только чтение"}}
        }
    }}
    override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState)
        theme=prefs.getString("theme","system")!!;accentMode=prefs.getString("accentMode","system")!!;accentHex=prefs.getString("accentHex","#80CBB2")!!;multi=prefs.getBoolean("multi",false);autoConnect=prefs.getBoolean("autoConnect",true)
        val filter=IntentFilter(perm).apply{addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED);addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)}
        if(Build.VERSION.SDK_INT>=33)registerReceiver(receiver,filter,Context.RECEIVER_NOT_EXPORTED)else registerReceiver(receiver,filter)
        setContent{ThemeContent()}
        if(autoConnect)window.decorView.post{scan()}else{connectionDialog=false;status="Автоподключение выключено"}
    }
    override fun onResume(){super.onResume();foreground=true}
    override fun onStop(){foreground=false;super.onStop()}
    override fun onDestroy(){gone=true;generation++;try{unregisterReceiver(receiver)}catch(_:Exception){};worker.shutdown();super.onDestroy()}
    private fun openOnline(){if(busy||permissionPending)return;connected=false;status="Вернувшись, считай PEQ заново";startActivity(Intent(this,MainActivity::class.java))}
    private fun updateAppearance(){prefs.edit().putString("theme",theme).putString("accentMode",accentMode).putString("accentHex",accentHex).putBoolean("multi",multi).putBoolean("autoConnect",autoConnect).apply()}
    @Composable private fun ThemeContent(){
        val ctx=LocalContext.current;val dark=when(theme){"light"->false;"dark","amoled"->true;else->isSystemInDarkTheme()}
        val dynamic=accentMode=="system"&&Build.VERSION.SDK_INT>=31
        val base=if(dynamic){if(dark)dynamicDarkColorScheme(ctx)else dynamicLightColorScheme(ctx)}else{if(dark)darkColorScheme()else lightColorScheme()}
        val chosen=if(accentMode=="custom")runCatching{Color(android.graphics.Color.parseColor(accentHex))}.getOrDefault(Color(0xff80cbb2))else if(dark)Color(0xff80cbb2)else Color(0xff176c57)
        val onChosen=if(chosen.luminance()>.40f)Color.Black else Color.White
        val scheme=(if(dynamic)base else base.copy(primary=chosen,onPrimary=onChosen,secondary=chosen,secondaryContainer=chosen.copy(alpha=0.22f),onSecondaryContainer=base.onSurface)).let{if(theme=="amoled")it.copy(background=Color.Black,surface=Color.Black,surfaceContainer=Color(0xff101010))else it}
        MaterialTheme(colorScheme=scheme){Surface(Modifier.fillMaxSize()){Screen()}}
    }
    @Composable private fun Screen(){
        var tab by remember{mutableIntStateOf(0)};var selected by remember{mutableIntStateOf(0)}
        var logDialog by remember{mutableStateOf(false)}
        val labels=listOf("DSP","АЧХ","Пресеты","Настройки");val glyphs=listOf("≋","∿","▤","⚙")
        Column(Modifier.fillMaxSize().systemBarsPadding()){
            Row(Modifier.fillMaxWidth().padding(horizontal=14.dp,vertical=5.dp),verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text("FreeDSP Mini",style=MaterialTheme.typography.titleLarge);Text(if(connected)details else status,style=MaterialTheme.typography.labelSmall,maxLines=1)};TextButton(onClick={connectionDialog=true}){Text(if(connected)"USB ✓" else "USB",maxLines=1)}}
            Box(Modifier.weight(1f).fillMaxWidth()){
                when(tab){
                    0->Dsp(state,selected,{selected=it},{edit(it)},multi)
                    1->Column(Modifier.fillMaxSize().padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){Text("FR Lines",style=MaterialTheme.typography.titleLarge);Text("В этой сборке доступен расчёт цифровой коррекции. Импорт измерений, Target, Normalize и AutoEQ ещё не реализованы.");Graph(state,selected,false,12f,multi,Modifier.fillMaxWidth().weight(1f),{_,_->},{})}
                    2->Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){Text("Локальные пресеты",style=MaterialTheme.typography.titleLarge);Text("Черновики сохраняются только в приложении.");Button({save("draft");status="Черновик сохранён";dirty=false}){Text("Сохранить черновик")};OutlinedButton({load("draft")}){Text("Загрузить черновик")};OutlinedButton({load("recovery")}){Text("Восстановить до чтения")};Text(status);Text("Импорт и экспорт появятся в следующей версии.")}
                    else->Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
                        Text("Устройство",style=MaterialTheme.typography.titleMedium);Text(details);Text(status);OutlinedButton({connectionDialog=true;scan()},enabled=!busy&&!permissionPending){Text("Поиск и чтение USB")};Row(verticalAlignment=Alignment.CenterVertically){Text("Автоподключение",Modifier.weight(1f));Switch(autoConnect,{autoConnect=it;updateAppearance()})};OutlinedButton({logDialog=true}){Text("USB-журнал / диагностика")};Button({openOnline()},enabled=!busy&&!permissionPending){Text("Открыть Moondrop Hub Online")};HorizontalDivider();Text("Оформление",style=MaterialTheme.typography.titleMedium)
                        Choice("Тема",theme,listOf("system" to "Системная","light" to "Светлая","dark" to "Тёмная","amoled" to "AMOLED")){theme=it;updateAppearance()}
                        Choice("Акцент",accentMode,listOf("system" to "Material You","default" to "Стандартный","custom" to "Свой цвет")){accentMode=it;updateAppearance()}
                        if(accentMode=="system"&&Build.VERSION.SDK_INT<31)Text("Android ниже 12: стандартная палитра")
                        if(accentMode=="custom"){Row(horizontalArrangement=Arrangement.spacedBy(7.dp)){listOf("#80CBB2","#729DF5","#BA9BEF","#EE95AC","#EFAA72","#D9CE7A").forEach{hex->Box(Modifier.size(35.dp).clip(RoundedCornerShape(18.dp)).background(Color(android.graphics.Color.parseColor(hex))).clickable{accentHex=hex;updateAppearance()}.semantics{contentDescription=hex})}};var value by remember(accentHex){mutableStateOf(accentHex)};OutlinedTextField(value,{value=it},label={Text("HEX")},singleLine=true);TextButton({if(Regex("#[0-9a-fA-F]{6}").matches(value)){accentHex=value;updateAppearance()}}){Text("Применить цвет")}}
                        Row(verticalAlignment=Alignment.CenterVertically){Text("Разные цвета полос",Modifier.weight(1f));Switch(multi,{multi=it;updateAppearance()})}
                        Text("Hub Mobile 0.7 Native · офлайн-чтение",style=MaterialTheme.typography.labelSmall)
                    }
                }
            }
            HorizontalDivider()
            Row(Modifier.fillMaxWidth().height(57.dp)){labels.forEachIndexed{i,label->val col=if(tab==i)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant;Column(Modifier.weight(1f).fillMaxHeight().clickable{tab=i}.semantics{role=Role.Tab;this.selected=tab==i},horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){Text(glyphs[i],color=col,fontSize=22.sp);Text(label,color=col,fontSize=10.sp)}}}
        }
        if(connectionDialog)AlertDialog(onDismissRequest={connectionDialog=false},title={Text("FreeDSP Mini")},text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){Text(status);if(busy||permissionPending)LinearProgressIndicator(Modifier.fillMaxWidth());Text("Настройки считываются автоматически. Запись отключена.")}},confirmButton={TextButton({scan()},enabled=!busy&&!permissionPending){Text("Подключить / повторить")}},dismissButton={TextButton({connectionDialog=false}){Text("Закрыть")}})
        if(logDialog)AlertDialog(onDismissRequest={logDialog=false},title={Text("USB-журнал")},text={Column(Modifier.heightIn(max=360.dp).verticalScroll(rememberScrollState())){Text(logText.ifBlank{"Журнал пуст"},fontSize=11.sp)}},confirmButton={TextButton({val cm=getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager;cm.setPrimaryClip(ClipData.newPlainText("Hub USB",logText))}){Text("Копировать")}},dismissButton={TextButton({logDialog=false}){Text("Закрыть")}})
    }
}
@Composable private fun Choice(title:String,value:String,options:List<Pair<String,String>>,change:(String)->Unit){Text(title);options.forEach{(key,label)->Row(Modifier.fillMaxWidth().clickable{change(key)},verticalAlignment=Alignment.CenterVertically){RadioButton(value==key,{change(key)});Text(label)}}}
private val palette=listOf(0xfff1bb73,0xff78c8f2,0xffbe9af3,0xff83dfbe,0xfff192aa,0xff9bc67e,0xffe7d471,0xff91a3f6).map{Color(it)}
private fun fmt(v:Double,n:Int=1)=String.format(Locale.US,"%."+n+"f",v)
private fun freq(f:Int)=if(f>=1000)fmt(f/1000.0,if(f%1000==0)0 else 1)+"k" else f.toString()
@Composable private fun Dsp(s:PeqState,selected:Int,select:(Int)->Unit,change:(PeqState)->Unit,multi:Boolean){
    var showPre by remember{mutableStateOf(false)};var scale by remember{mutableStateOf(12f)};var editField by remember{mutableStateOf("")};var typeMenu by remember{mutableStateOf(false)}
    val band=s.bands[selected]
    fun update(i:Int,b:Band){change(s.copy(bands=s.bands.mapIndexed{j,v->if(i==j)NativePeq.safe(b)else v}))}
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal=10.dp)){
        val wide=maxWidth>maxHeight&&maxWidth>500.dp
        val compact=maxHeight<480.dp&&!wide
        val graphPart:@Composable (Modifier)->Unit={mod->Column(mod){Row(verticalAlignment=Alignment.CenterVertically){Text("PEQ · 96 кГц",Modifier.weight(1f),style=MaterialTheme.typography.labelMedium);TextButton({showPre=!showPre},contentPadding=PaddingValues(3.dp)){Text(if(showPre)"Pre ✓" else "Pre",fontSize=12.sp)};TextButton({scale=when(scale){6f->12f;12f->24f;24f->48f;else->6f}},contentPadding=PaddingValues(3.dp)){Text("±"+scale.toInt()+" dB",fontSize=12.sp)}};Graph(s,selected,showPre,scale,multi,Modifier.weight(1f).fillMaxWidth(),{i,b->update(i,b)},select)}}
        val mixPart:@Composable (Modifier)->Unit={mod->Column(mod,verticalArrangement=Arrangement.spacedBy(4.dp)){
            Row(Modifier.weight(1f).fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(3.dp)){s.bands.forEachIndexed{i,b->Fader(b,i,selected==i,if(multi)palette[i]else MaterialTheme.colorScheme.primary,Modifier.weight(1f).fillMaxHeight(),{select(i)},{g->select(i);update(i,b.copy(type=if(b.type==0)2 else b.type,g=g))})}}
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(5.dp)){Box(Modifier.weight(1f)){OutlinedButton({typeMenu=true},Modifier.fillMaxWidth(),contentPadding=PaddingValues(3.dp)){Text((selected+1).toString()+" · "+NativePeq.names[band.type],fontSize=12.sp)};DropdownMenu(typeMenu,{typeMenu=false}){NativePeq.names.forEachIndexed{i,t->DropdownMenuItem(text={Text(t)},onClick={typeMenu=false;update(selected,band.copy(type=i))})}}};Param("Freq",band.f.toString()+" Hz",Modifier.weight(1.3f)){editField="f"};Param("Gain",fmt(band.g)+" dB",Modifier.weight(1f)){editField="g"};Param("Q",fmt(band.q,2),Modifier.weight(1f)){editField="q"}}
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(5.dp)){Param("Preamp",fmt(s.pre,0)+" dB",Modifier.weight(1f)){editField="pre"};Param("Global",fmt(s.global)+" dB",Modifier.weight(1f)){editField="global"};TextButton({change(NativePeq.defaults())},Modifier.weight(1f),contentPadding=PaddingValues(3.dp)){Text("Сброс",fontSize=12.sp)}}
            val bad=s.bands.indices.filter{!NativePeq.q30Fits(s.bands[it])}
            Text(if(bad.isEmpty())"Локальный редактор · запись отключена" else "Проверь Q2.30: "+bad.joinToString{(it+1).toString()},style=MaterialTheme.typography.labelSmall,color=if(bad.isEmpty())MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,maxLines=1)
        }}
        if(wide)Row(Modifier.fillMaxSize(),horizontalArrangement=Arrangement.spacedBy(12.dp)){graphPart(Modifier.weight(1f).fillMaxHeight());mixPart(Modifier.weight(1f).fillMaxHeight())}
        else if(compact)Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())){graphPart(Modifier.height(210.dp));mixPart(Modifier.height(290.dp))}
        else Column(Modifier.fillMaxSize()){graphPart(Modifier.weight(1f).fillMaxWidth());mixPart(Modifier.weight(1.25f).fillMaxWidth())}
    }
    if(editField.isNotEmpty()){val key=editField;val initial=when(key){"f"->band.f.toString();"g"->fmt(band.g,2);"q"->fmt(band.q,2);"pre"->fmt(s.pre,0);else->fmt(s.global,2)}
        var raw by remember(key,selected){mutableStateOf(initial)};val num=raw.replace(',','.').toDoubleOrNull();val range=when(key){"f"->20.0..20000.0;"g"->-30.0..18.0;"q"->.05..30.0;else->-30.0..12.0};val valid=num!=null&&num.isFinite()&&num in range
        AlertDialog(onDismissRequest={editField=""},title={Text(when(key){"f"->"Частота, Гц";"g"->"Gain, дБ";"q"->"Q / крутизна";"pre"->"Preamp, дБ";else->"Global Gain, дБ"})},text={Column{OutlinedTextField(raw,{raw=it},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=if(key=="f")KeyboardType.Number else KeyboardType.Decimal),isError=!valid);val v=(num?:range.start).coerceIn(range.start,range.endInclusive);val logarithmic=key=="f"||key=="q";val t=if(logarithmic)ln(v/range.start)/ln(range.endInclusive/range.start)else (v-range.start)/(range.endInclusive-range.start);Slider(t.toFloat().coerceIn(0f,1f),{a->val n=if(logarithmic)range.start*(range.endInclusive/range.start).pow(a.toDouble()) else range.start+(range.endInclusive-range.start)*a;raw=fmt(n,if(key=="f"||key=="pre")0 else 2)});Text("Диапазон: "+range.start+" … "+range.endInclusive,fontSize=12.sp)}},confirmButton={TextButton({val n=num?:return@TextButton;when(key){"f"->update(selected,band.copy(f=n.roundToInt()));"g"->update(selected,band.copy(g=n));"q"->update(selected,band.copy(q=round(n*100)/100));"pre"->change(s.copy(pre=round(n)));else->change(s.copy(global=n))};editField=""},enabled=valid){Text("Готово")}},dismissButton={TextButton({editField=""}){Text("Отмена")}})
    }
}
@Composable private fun Param(title:String,value:String,modifier:Modifier=Modifier,click:()->Unit){Surface(modifier.height(46.dp).clickable(onClick=click),shape=RoundedCornerShape(9.dp),color=MaterialTheme.colorScheme.surfaceVariant){Column(horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){Text(title,fontSize=10.sp);Text(value,fontSize=12.sp,maxLines=1)}}}
@Composable private fun Fader(b:Band,index:Int,active:Boolean,accent:Color,modifier:Modifier,select:()->Unit,change:(Double)->Unit){
    val latest by rememberUpdatedState(change);val pick by rememberUpdatedState(select);val track=MaterialTheme.colorScheme.outlineVariant;val inactive=MaterialTheme.colorScheme.onSurfaceVariant;val valColor=if(active)accent else inactive
    Column(modifier,horizontalAlignment=Alignment.CenterHorizontally){Text(fmt(b.g),fontSize=10.sp,color=valColor,maxLines=1);Canvas(Modifier.weight(1f).fillMaxWidth().semantics{contentDescription="Полоса "+(index+1)+", "+fmt(b.g)+" дБ";role=Role.Adjustable;progressBarRangeInfo=ProgressBarRangeInfo(b.g.toFloat().coerceIn(-18f,18f),-18f..18f,359);setProgress{pick();latest(it.toDouble());true}}.pointerInput(index){detectTapGestures(onTap={pick()})}.pointerInput(index){detectDragGestures(onDragStart={pick()},onDrag={ch,_->ch.consume();val t=(ch.position.y/size.height).coerceIn(0f,1f);latest(round((18-36*t)*10)/10.0)})}){
        val x=size.width/2;val top=9.dp.toPx();val end=(size.height-top).coerceAtLeast(top+1);val y=top+(end-top)*(18-b.g.coerceIn(-18.0,18.0)).toFloat()/36
        drawLine(track,Offset(x,top),Offset(x,end),4.dp.toPx(),StrokeCap.Round);drawLine(inactive.copy(alpha=.55f),Offset(x-7.dp.toPx(),(top+end)/2),Offset(x+7.dp.toPx(),(top+end)/2),1.dp.toPx())
        val half=min(13.dp.toPx(),size.width*.42f);drawRoundRect(if(active)accent else inactive.copy(alpha=if(b.type==0).35f else .8f),topLeft=Offset(x-half,y-8.dp.toPx()),size=androidx.compose.ui.geometry.Size(half*2,16.dp.toPx()),cornerRadius=androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()))
    };Text(freq(b.f),fontSize=10.sp,color=valColor,maxLines=1);Text((index+1).toString(),fontSize=10.sp,color=valColor)}
}
@Composable private fun Graph(s:PeqState,selected:Int,showPre:Boolean,scale:Float,multi:Boolean,modifier:Modifier,change:(Int,Band)->Unit,select:(Int)->Unit){
    val primary=MaterialTheme.colorScheme.primary;val grid=MaterialTheme.colorScheme.outlineVariant;val text=MaterialTheme.colorScheme.onSurfaceVariant
    val current by rememberUpdatedState(s);val onChange by rememberUpdatedState(change);val onSelect by rememberUpdatedState(select);val currentScale by rememberUpdatedState(scale);var probe by remember{mutableStateOf<Double?>(null)}
    val samples=remember(s.bands){val good=s.bands.filter{NativePeq.usable(it)&&it.type!=0}.map{NativePeq.coeff(it)};NativePeq.frequencies(s.bands).map{f->f to good.sumOf{NativePeq.db(it,f)}}}
    Column(modifier){
        Canvas(Modifier.weight(1f).fillMaxWidth().pointerInput(Unit){detectTapGestures{p->val l=27.dp.toPx();val r=size.width-10.dp.toPx();probe=20*1000.0.pow(((p.x-l)/(r-l)).coerceIn(0f,1f).toDouble())}}.pointerInput(Unit){
            var chosen=-1;detectDragGestures(onDragStart={p->val l=27.dp.toPx();val r=size.width-10.dp.toPx();val t=9.dp.toPx();val b=size.height-20.dp.toPx();chosen=current.bands.indices.filter{current.bands[it].type!=0}.minByOrNull{i->val a=current.bands[i];hypot((p.x-(l+(r-l)*(ln(a.f/20.0)/ln(1000.0)).toFloat())).toDouble(),(p.y-(t+(b-t)*(currentScale-a.g.toFloat())/(2*currentScale))).toDouble())}?.takeIf{i->val a=current.bands[i];val x=l+(r-l)*(ln(a.f/20.0)/ln(1000.0)).toFloat();val y=t+(b-t)*(currentScale-a.g.toFloat())/(2*currentScale);hypot((p.x-x).toDouble(),(p.y-y).toDouble())<28.dp.toPx()}?:-1;if(chosen>=0)onSelect(chosen)},onDrag={ch,_->ch.consume();val l=27.dp.toPx();val r=size.width-10.dp.toPx();val t=9.dp.toPx();val b=size.height-20.dp.toPx();val f=20*1000.0.pow(((ch.position.x-l)/(r-l)).coerceIn(0f,1f).toDouble());probe=f;if(chosen>=0){val a=current.bands[chosen];val g=currentScale*(1-2*((ch.position.y-t)/(b-t)).coerceIn(0f,1f));onChange(chosen,a.copy(f=f.roundToInt(),g=if(a.type in 4..5)a.g else round(g*10)/10.0))}},onDragEnd={chosen=-1},onDragCancel={chosen=-1})
        }){
            val l=27.dp.toPx();val r=size.width-10.dp.toPx();val t=9.dp.toPx();val b=size.height-20.dp.toPx();if(r<=l||b<=t)return@Canvas
            fun x(f:Double)=l+(r-l)*(ln(f/20)/ln(1000.0)).toFloat()
            fun y(v:Double)=t+(b-t)*((scale-v)/2/scale).toFloat().coerceIn(0f,1f)
            val paint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply{color=text.toArgb();textSize=10.sp.toPx()}
            for(i in 0..8){val g=scale*(1-i/4f);val yy=y(g.toDouble());drawLine(if(i==4)text.copy(alpha=.6f)else grid,Offset(l,yy),Offset(r,yy),.7.dp.toPx());if(i%2==0)drawContext.canvas.nativeCanvas.drawText(g.toInt().toString(),0f,yy+3.dp.toPx(),paint)}
            for(f in listOf(20,30,40,50,60,80,100,150,200,300,400,500,700,1000,1500,2000,3000,4000,5000,7000,10000,15000,20000)){val xx=x(f.toDouble());drawLine(grid,Offset(xx,t),Offset(xx,b),.55.dp.toPx());if(f in listOf(20,100,500,1000,5000,20000))drawContext.canvas.nativeCanvas.drawText(freq(f),(xx-6.dp.toPx()).coerceIn(0f,size.width-24.dp.toPx()),size.height-4.dp.toPx(),paint)}
            fun trace(offset:Double,col:Color,values:List<Pair<Double,Double>>,dashed:Boolean){val p=Path();values.forEachIndexed{i,(f,v)->if(i==0)p.moveTo(x(f),y(v+offset))else p.lineTo(x(f),y(v+offset))};drawPath(p,col,style=androidx.compose.ui.graphics.drawscope.Stroke(width=1.7.dp.toPx(),pathEffect=if(dashed)PathEffect.dashPathEffect(floatArrayOf(6f,5f))else null))}
            trace(0.0,primary,samples,false);if(showPre)trace(s.pre,text,samples,true)
            s.bands.forEachIndexed{i,a->if(a.type!=0||i==selected){val xx=x(a.f.toDouble());val yy=y(if(a.type in 4..5)0.0 else a.g);val col=if(multi)palette[i]else if(i==selected)primary else text;drawCircle(col,if(i==selected)8.dp.toPx()else 6.dp.toPx(),Offset(xx,yy),style=androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()));paint.color=col.toArgb();drawContext.canvas.nativeCanvas.drawText((i+1).toString(),xx-3.dp.toPx(),yy+3.dp.toPx(),paint)}}
            probe?.let{drawLine(text,Offset(x(it),t),Offset(x(it),b),1.dp.toPx())}
        }
        val value=probe?.let{f->s.bands.filter{NativePeq.usable(it)&&it.type!=0}.sumOf{NativePeq.db(NativePeq.coeff(it),f)}}
        val peak=samples.maxOfOrNull{it.second}?:0.0
        Text(if(probe!=null&&value!=null)probe!!.roundToInt().toString()+" Hz · "+fmt(value,2)+" dB"+if(showPre)" · "+fmt(value+s.pre,2)+" dB с Pre" else "" else "Пик с Pre: "+fmt(peak+s.pre,2)+" dB · расчётная коррекция",fontSize=10.sp,maxLines=1,color=text)
    }
}
