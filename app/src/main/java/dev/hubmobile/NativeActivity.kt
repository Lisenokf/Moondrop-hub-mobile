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
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.haze

class NativeActivity:ComponentActivity(){
    private val usb by lazy {getSystemService(USB_SERVICE) as UsbManager}
    private val prefs by lazy {getSharedPreferences("native_v07",MODE_PRIVATE)}
    private val worker=Executors.newSingleThreadExecutor()
    private val perm="dev.hubmobile.NATIVE_USB_PERMISSION"
    @Volatile private var gone=false
    @Volatile private var foreground=true
    private var permissionPending by mutableStateOf(false)
    private var returnOnline=false
    private var resumePermission=false
    @Volatile private var generation=0
    private var deviceKey:String?=null
    private var dirty by mutableStateOf(false)
    private var verifiedPlan by mutableStateOf<NativeWrite.Plan?>(null)
    private var flashSections=NativeWrite.FlashSections()
    private var lastHardware:ReadResult?=null
    private val history=PeqHistory()
    private var historyVersion by mutableIntStateOf(0)
    private var autoApply by mutableStateOf(false)
    private var confirmApply by mutableStateOf(true)
    private fun updateApplyConfirmation(value:Boolean){confirmApply=value;prefs.edit().putBoolean("confirmApply",value).apply()}
    private var autoPaused by mutableStateOf(true)
    private var autoDraftEligible=false
    private val autoGate=AutoApplyGate()
    private val autoHandler=Handler(Looper.getMainLooper())
    private val autoTask=Runnable{if(autoApply&&!autoPaused&&autoDraftEligible&&dirty&&!busy&&connected&&foreground&&!connectionDialog)autoGate.ticket()?.let{writeDevice(false,it)}}
    private fun cancelAuto(){autoHandler.removeCallbacks(autoTask)}
    private fun queueAuto(){cancelAuto();if(autoApply&&!autoPaused&&autoDraftEligible&&dirty&&connected&&!busy&&foreground&&!connectionDialog){if(state.bands.any{it.type!=0&&!NativeWrite.canEncode(it)}){status="Проверь параметры фильтров · автоприменение ждёт исправления";return};autoHandler.postDelayed(autoTask,850)}}
    private fun stopAuto(){autoGate.disable();cancelAuto();autoPaused=true}
    private fun armAuto(){if(autoApply&&connected&&foreground&&!busy&&!permissionPending&&!connectionDialog){autoGate.enable();autoPaused=false}}
    private var autoFault=false
    private fun disableAutoFromUi(){autoApply=false;autoFault=false;prefs.edit().putBoolean("autoApply",false).apply();stopAuto();log("AUTO APPLY OFF; pending preview cancelled");status=if(busy)"Автоприменение выключено · завершение текущей проверки" else "Автоприменение выключено"}
    private fun enableAuto(){autoApply=true;autoFault=false;prefs.edit().putBoolean("autoApply",true).apply();armAuto();log("AUTO APPLY ON (NO FLASH)");queueAuto()}
    private var originalFr by mutableStateOf<FrCurve?>(null)
    private var targetFr by mutableStateOf<FrCurve?>(null)
    private fun selectFr(isTarget:Boolean,curve:FrCurve?){if(isTarget)targetFr=curve else originalFr=curve;storeCurve(prefs,if(isTarget)"target" else "source",curve)}
    private var normalized by mutableStateOf(true)
    private var normLevel by mutableStateOf(60.0)
    private var normFreq by mutableIntStateOf(500)
    private var autoConnect by mutableStateOf(true)
    private var relativeFaders by mutableStateOf(true)
    private var discovered by mutableStateOf<List<DiscoveredUsb>>(emptyList())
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
    private fun targets()=usb.deviceList.values.filter{it.vendorId==DeviceProfile.VID&&it.productId==DeviceProfile.PID}.sortedBy{it.deviceName}
    private fun selectedDevice()=targets().firstOrNull{it.deviceName==deviceKey}
    private fun scan(resetStatus:Boolean=false){
        if(gone||!foreground)return
        val list=targets().map{DiscoveredUsb(it.deviceName,"FreeDSP Mini",usb.hasPermission(it))}
        val changed=list!=discovered;discovered=list
        if(!busy&&!permissionPending&&(changed||resetStatus)){
            if(list.isEmpty())status="Подключите USB-устройство"
            else status=if(connected)"Выберите устройство для повторного чтения" else "Выберите найденное устройство"
        }
    }
    private fun edit(v:PeqState){if(busy||v==state)return;val next=v.copy(pre=NativePeq.autoPreamp(v.bands));history.record(state,next,SystemClock.elapsedRealtime());historyVersion++;setDraft(next)}
    private fun setDraft(v:PeqState,schedule:Boolean=true){state=v;dirty=lastHardware?.let{!NativeWrite.sameState(it.state,v)}?:true;autoDraftEligible=schedule;if(schedule)queueAuto()else cancelAuto()}
    private fun acceptCompensation(v:PeqState){
        if(busy)return
        history.boundary();history.record(state,v,SystemClock.elapsedRealtime());history.boundary();historyVersion++
        setDraft(v,false);status="Эквивалентные полки в редакторе · применить вручную"
    }
    private fun loadToEditor(v:PeqState){if(busy)return;val next=v.copy(pre=NativePeq.autoPreamp(v.bands),global=state.global);history.boundary();history.record(state,next,SystemClock.elapsedRealtime());history.boundary();historyVersion++;setDraft(next,false);status="Пресет в редакторе · применить вручную"}
    private fun undoEdit(redo:Boolean){if(busy)return;val v=(if(redo)history.redo(state)else history.undo(state))?:return;historyVersion++;setDraft(v.copy(pre=NativePeq.autoPreamp(v.bands)))}
    private fun encode(s:PeqState):String=JSONObject().put("pre",s.pre).put("global",s.global).put("bands",JSONArray().apply{s.bands.forEach{put(JSONObject().put("type",it.type).put("f",it.f).put("g",it.g).put("q",it.q))}}).toString()
    private fun decode(raw:String):PeqState {val j=JSONObject(raw);val a=j.getJSONArray("bands");require(a.length()==8);val b=(0..7).map{val o=a.getJSONObject(it);Band(o.getInt("type"),o.getInt("f"),o.getDouble("g"),o.getDouble("q"))};require(b.all{NativePeq.valid(it)});val p=j.getDouble("pre");val g=j.getDouble("global");require(p.isFinite()&&g.isFinite());return PeqState(b,p,g)}
    private fun save(key:String){prefs.edit().putString(key,encode(state)).apply();revision++}
    private fun load(key:String){if(busy)return;try{edit(decode(prefs.getString(key,null)?:error("Нет черновика")));status="Черновик загружен"}catch(e:Exception){status=e.message?:"Ошибка черновика"}}
    private fun connect(key:String){
        if(!foreground||gone||busy||permissionPending)return
        val d=targets().firstOrNull{it.deviceName==key}
        if(d==null){scan(true);return}
        status="FreeDSP Mini обнаружен";deviceKey=d.deviceName
        if(usb.hasPermission(d)){read(d);return}
        connected=false
        permissionPending=true;connectionDialog=true;status="Ожидание разрешения Android"
        try{val pi=PendingIntent.getBroadcast(this,73,Intent(perm).setPackage(packageName),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE);usb.requestPermission(d,pi)}
        catch(e:Exception){permissionPending=false;status=e.message?:"Ошибка разрешения"}
    }
    private fun read(d:UsbDevice){
        if(busy||gone||!foreground||!usb.hasPermission(d))return
        stopAuto()
        val priorHardware=lastHardware;val priorVerified=verifiedPlan;val priorFlash=flashSections;val sameDevice=deviceKey==d.deviceName
        verifiedPlan=null;flashSections=NativeWrite.FlashSections()
        if(dirty)save("recovery")
        val token=++generation;busy=true;connected=false;status="Считывание PEQ…";deviceKey=d.deviceName
        worker.execute{
            try{
                fun attempt():ReadResult=NativeUsb(usb,d,::log).use{session->Thread.sleep(150);session.readAll{p->runOnUiThread{if(!gone&&token==generation)status=p}}}
                val result=try{attempt()}catch(e:NativeUsb.ReadTimeout){
                    if(!usb.deviceList.containsKey(d.deviceName)||!usb.hasPermission(d))throw e
                    log("Read timeout: reopening HID once")
                    runOnUiThread{if(!gone&&token==generation)status="Повтор чтения USB…"}
                    Thread.sleep(350)
                    attempt()
                }
                runOnUiThread{if(!gone&&token==generation){busy=false;if(usb.deviceList.containsKey(d.deviceName)&&usb.hasPermission(d)){state=result.state;lastHardware=result;autoDraftEligible=false;history.clear();historyVersion++;dirty=false;connected=true;if(sameDevice&&priorHardware!=null&&priorVerified!=null&&priorHardware.slot==result.slot&&priorHardware.firmware==result.firmware&&NativeWrite.sameState(priorHardware.state,result.state)&&runCatching{NativeWrite.verify(priorVerified,result)}.isSuccess){verifiedPlan=priorVerified;flashSections=priorFlash};details="FW "+result.firmware+" · слот "+result.slot;status="Считано 8 фильтров";connectionDialog=false;autoFault=false;armAuto();val pending=prefs.getString("pending_flash",null);if(pending!=null&&(prefs.getBoolean("pending_flash_detached",false)||prefs.getString("pending_flash_device",null)!=d.deviceName)){status=if(runCatching{NativeWrite.sameState(decode(pending),result.state)&&prefs.getString("pending_flash_coefficients",null)?.let{raw->val arr=JSONArray(raw);arr.length()==8&&result.rawBands.size==8&&(0..7).all{i->android.util.Base64.decode(arr.getString(i),android.util.Base64.NO_WRAP).contentEquals(result.rawBands[i].copyOfRange(8,28))}}!=false}.getOrDefault(false))"Настройки совпали после переподключения" else "После переподключения параметры отличаются";prefs.edit().remove("pending_flash").remove("pending_flash_coefficients").remove("pending_flash_device").remove("pending_flash_detached").apply()}}else status="ЦАП отключён"}}
            }catch(e:Exception){log("Read: "+e);runOnUiThread{if(!gone&&token==generation){busy=false;connected=false;status=e.message?:"Ошибка чтения"}}}
        }
    }
    private val receiver=object:BroadcastReceiver(){override fun onReceive(c:Context,i:Intent){
        when(i.action){
            perm->{if(!permissionPending)return;permissionPending=false;val d=selectedDevice();if(d!=null&&usb.hasPermission(d)){if(foreground)read(d)else resumePermission=true}else status="USB-доступ не предоставлен"}
            UsbManager.ACTION_USB_DEVICE_ATTACHED->{if(foreground){if(autoConnect&&!connected)connectionDialog=true;scan()}}
            UsbManager.ACTION_USB_DEVICE_DETACHED->{if(deviceKey!=null&&!usb.deviceList.containsKey(deviceKey)){stopAuto();history.clear();historyVersion++;generation++;busy=false;permissionPending=false;connected=false;verifiedPlan=null;flashSections=NativeWrite.FlashSections();lastHardware=null;if(prefs.contains("pending_flash"))prefs.edit().putBoolean("pending_flash_detached",true).apply();deviceKey=null;status="ЦАП отключён";details="USB • только чтение";if(autoConnect&&foreground)connectionDialog=true};scan()}
        }
    }}
    override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState)
        originalFr=restoreCurve(prefs,"source");targetFr=restoreCurve(prefs,"target");autoApply=prefs.getBoolean("autoApply",false);confirmApply=prefs.getBoolean("confirmApply",true);theme=prefs.getString("theme","system")!!;accentMode=prefs.getString("accentMode","system")!!;accentHex=prefs.getString("accentHex","#80CBB2")!!;multi=prefs.getBoolean("multi",false);autoConnect=prefs.getBoolean("autoConnect",true);relativeFaders=prefs.getBoolean("relativeFaders",true);normalized=prefs.getBoolean("normalized",true);normLevel=prefs.getString("normLevel","60")?.toDoubleOrNull()?.takeIf{it in 20.0..120.0}?:60.0;normFreq=prefs.getInt("normFreq",500).coerceIn(20,20000)
        val filter=IntentFilter(perm).apply{addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED);addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)}
        if(Build.VERSION.SDK_INT>=33)registerReceiver(receiver,filter,Context.RECEIVER_NOT_EXPORTED)else registerReceiver(receiver,filter)
        setContent{ThemeContent()}
        if(autoConnect)window.decorView.post{scan(true)}else{connectionDialog=false;status="Автопоиск выключен"}
    }
    override fun onResume(){super.onResume();foreground=true
        if(returnOnline||resumePermission){returnOnline=false;resumePermission=false;connectionDialog=true;window.decorView.postDelayed({
            if(!gone&&foreground){val d=selectedDevice();if(d!=null&&usb.hasPermission(d))read(d)else scan(true)}
        },350)}else if(connectionDialog)scan() else if(!autoFault)armAuto()
    }
    override fun onStop(){foreground=false;stopAuto();super.onStop()}
    override fun onDestroy(){stopAuto();gone=true;generation++;try{unregisterReceiver(receiver)}catch(_:Exception){};worker.shutdown();super.onDestroy()}
    private fun openOnline(){if(busy||permissionPending)return;stopAuto();connected=false;verifiedPlan=null;flashSections=NativeWrite.FlashSections();lastHardware=null;returnOnline=true;status="Онлайн-режим";startActivity(Intent(this,MainActivity::class.java))}
    private fun updateAppearance(){prefs.edit().putString("theme",theme).putString("accentMode",accentMode).putString("accentHex",accentHex).putBoolean("multi",multi).putBoolean("autoConnect",autoConnect).putBoolean("relativeFaders",relativeFaders).putBoolean("normalized",normalized).putString("normLevel",normLevel.toString()).putInt("normFreq",normFreq).apply()}
    private fun writeDevice(persist:Boolean,autoTicket:Long?=null){
        require(!persist||autoTicket==null)
        if(autoTicket!=null&&!autoGate.valid(autoTicket))return
        val d=selectedDevice()?:return
        if(!connected||busy||permissionPending||gone||!foreground||!usb.hasPermission(d))return
        val previous=verifiedPlan
        if(persist&&!flashSections.changed&&!dirty)return
        cancelAuto();history.boundary()
        val baseline=lastHardware?:return
        val wanted=state
        try{NativeWrite.plan(baseline.state,wanted)}catch(e:IllegalArgumentException){status="Запись отменена: "+e.message;return}
        val token=++generation
        val priorSections=flashSections
        busy=true;status=if(persist)"Проверка перед сохранением…" else "Чтение перед записью…"
        worker.execute{
            var mayHaveWritten=false
            try{
                fun progress(s:String){runOnUiThread{if(!gone&&token==generation)status=s}}
                val guard={ !gone&&foreground&&generation==token&&usb.deviceList.containsKey(d.deviceName)&&usb.hasPermission(d) }
                if(autoTicket!=null&&!autoGate.valid(autoTicket))throw PreviewCancelled()
                var sections=priorSections
                var pendingVerification:Pair<ReadResult,NativeWrite.Plan>?=null
                log(if(persist)"BEGIN MANUAL FLASH" else "BEGIN VOLATILE APPLY (NO FLASH)")
                val result=try{NativeUsb(usb,d,::log,true,guard,flashAllowed=persist).use{session->
                    Thread.sleep(200)
                    val tentative=NativeWrite.plan(baseline.state,wanted)
                    // Live preview does not read all eight filters or firmware every time.
                    fun preflight():ReadResult{
                        val snapshot=if(persist)session.readAll(::progress) else session.readChanged(baseline,tentative,::progress)
                        NativeWrite.verifySnapshot(baseline,snapshot)
                        return snapshot
                    }
                    val old=try{preflight()}catch(e:NativeWrite.VerificationMismatch){
                        log("Preflight mismatch: "+e.message+"; retry read only")
                        Thread.sleep(400);preflight()
                    }
                    val plan=NativeWrite.plan(old.state,wanted)
                    var actual=old
                    var verified=previous
                    if(plan.changed){
                        if(previous==null){
                            val raw=JSONArray().apply{old.rawBands.forEach{put(android.util.Base64.encodeToString(it,android.util.Base64.NO_WRAP))}}
                            check(prefs.edit().putString("hardware_backup",encode(old.state)).putString("hardware_backup_raw",raw.toString()).commit()){"Не удалось создать резервную копию"}
                        }
                        if(autoTicket!=null&&!autoGate.valid(autoTicket))throw PreviewCancelled()
                        mayHaveWritten=true
                        session.apply(plan,old.state,::progress)
                        pendingVerification=old to plan
                        progress("Проверка временных изменений…")
                        Thread.sleep(250)
                        actual=session.readChanged(old,plan,::progress)
                        NativeWrite.verify(plan,actual)
                        pendingVerification=null
                        verified=plan
                        sections=sections.plus(plan)
                    }else if(previous!=null&&persist){
                        NativeWrite.verify(previous,old)
                    }
                    if(persist&&sections.changed){
                        val pendingRaw=JSONArray().apply{actual.rawBands.forEach{put(android.util.Base64.encodeToString(it.copyOfRange(8,28),android.util.Base64.NO_WRAP))}}
                        check(prefs.edit().putString("pending_flash",encode(actual.state)).putString("pending_flash_coefficients",pendingRaw.toString()).putString("pending_flash_device",d.deviceName).putBoolean("pending_flash_detached",false).commit()){"Не удалось сохранить ожидаемый пресет"}
                        mayHaveWritten=true
                        progress("Сохранение в память ЦАП…")
                        session.persist(sections)
                    }
                    actual to verified
                }}catch(e:Exception){
                    if(e !is NativeUsb.ReadTimeout&&e !is NativeWrite.VerificationMismatch)throw e
                    val pending=pendingVerification?:throw e
                    // A completed set of writes can be verified without issuing it again.
                    log("Volatile readback retry: "+e.message+"; reopen read-only HID; never replay writes")
                    Thread.sleep(500)
                    fun verifyAgain():ReadResult=NativeUsb(usb,d,::log,false,guard).use{
                        Thread.sleep(300)
                        it.readAll(::progress).also{snapshot->
                            require(snapshot.firmware==pending.first.firmware){"Прошивка изменилась"}
                            NativeWrite.verify(pending.second,snapshot)
                            // Untouched coefficient registers must still equal the verified pre-write snapshot.
                            val changedIndices=pending.second.bands.map{it.first}.toSet()
                            val expectedRaw=pending.first.rawBands.mapIndexed{i,raw->if(i in changedIndices)snapshot.rawBands[i]else raw}
                            NativeWrite.verifySnapshot(ReadResult(pending.second.expected,pending.first.firmware,NativeWrite.SLOT,expectedRaw),snapshot)
                        }
                    }
                    val checked=try{verifyAgain()}catch(retry:Exception){
                        if(retry !is NativeUsb.ReadTimeout&&retry !is NativeWrite.VerificationMismatch)throw retry
                        log("Volatile second read: "+retry.message);Thread.sleep(650);verifyAgain()
                    }
                    sections=sections.plus(pending.second)
                    if(persist){
                        // No flash was sent yet. A separate explicit tap may save the verified state.
                        log("Manual save deferred after recovered preview; no flash sent")
                    }
                    checked to pending.second
                }
                // Reopen HID for full readback after flash. This is a read-only session.
                // Retry a failed read session once; flash is never resent.
                val savedNow=persist&&sections.changed&&pendingVerification==null
                val finalResult=if(savedNow){
                    progress("Повторное чтение после сохранения…")
                    fun reread():ReadResult=NativeUsb(usb,d,::log,false,guard).use{
                        Thread.sleep(350)
                        it.readAll(::progress).also{after->NativeWrite.verifySnapshot(result.first,after);result.second?.let{plan->NativeWrite.verify(plan,after)}}
                    }
                    val after=try{reread()}catch(e:Exception){
                        if(e !is NativeUsb.ReadTimeout&&e !is NativeWrite.VerificationMismatch)throw e
                        log("Flash readback retry: "+e.message+"; reopen read-only");Thread.sleep(650);reread()
                    }
                    sections=NativeWrite.FlashSections()
                    after to null
                }else result
                log(if(persist)"END MANUAL FLASH" else "END VOLATILE APPLY")

                runOnUiThread{if(!gone&&token==generation){
                    busy=false;state=finalResult.first.state;lastHardware=finalResult.first;autoDraftEligible=false;dirty=false;connected=true;verifiedPlan=finalResult.second;flashSections=sections
                    status=if(savedNow)"Сохранено, повторное чтение совпало. Flash проверь после переподключения." else if(persist&&pendingVerification!=null)"Временная запись проверена после повтора. Нажми «Сохранить» ещё раз." else if(finalResult.second!=null)if(autoTicket!=null&&(!autoApply||autoPaused))"Текущая операция проверена. Автоприменение выключено." else "Временно применено. Flash не записана." else "Изменений нет"
                }}
            }catch(e:PreviewCancelled){log("VOLATILE APPLY CANCELLED BEFORE WRITE");runOnUiThread{if(!gone&&token==generation){busy=false;status="Автоприменение выключено · изменения остались в редакторе"}}
            }catch(e:Exception){log("Write: "+e);runOnUiThread{if(!gone&&token==generation){busy=false;autoFault=true;stopAuto();if(mayHaveWritten){verifiedPlan=null;flashSections=NativeWrite.FlashSections();connected=false;lastHardware=null};status=(if(mayHaveWritten)"Запись не подтверждена. Считай ЦАП заново. " else "Запись отменена. ")+(e.message?:"Ошибка USB")}}}
        }
    }
    @Composable private fun ThemeContent(){
        val ctx=LocalContext.current;val dark=when(theme){"light"->false;"dark","amoled"->true;else->isSystemInDarkTheme()}
        val dynamic=accentMode=="system"&&Build.VERSION.SDK_INT>=31
        val base=if(dynamic){if(dark)dynamicDarkColorScheme(ctx)else dynamicLightColorScheme(ctx)}else{if(dark)darkColorScheme()else lightColorScheme()}
        val chosen=if(accentMode=="custom")runCatching{Color(android.graphics.Color.parseColor(accentHex))}.getOrDefault(Color(0xff80cbb2))else if(dark)Color(0xff80cbb2)else Color(0xff176c57)
        val onChosen=if(chosen.luminance()>.40f)Color.Black else Color.White
        val scheme=(if(dynamic)base else base.copy(primary=chosen,onPrimary=onChosen,secondary=chosen,secondaryContainer=chosen.copy(alpha=0.22f),onSecondaryContainer=base.onSurface)).let{if(theme=="amoled")it.copy(background=Color.Black,surface=Color.Black,surfaceContainer=Color(0xff101010))else it}
        SideEffect {
            window.statusBarColor=scheme.surface.toArgb()
            window.navigationBarColor=scheme.surface.toArgb()
            if(Build.VERSION.SDK_INT>=30)window.insetsController?.setSystemBarsAppearance(
                if(dark)0 else android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
                android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS)
            else window.decorView.systemUiVisibility=if(dark)0 else android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        }
        MaterialTheme(colorScheme=scheme){Surface(Modifier.fillMaxSize()){Screen()}}
    }
    @Composable private fun Screen(){
        var tab by remember{mutableIntStateOf(0)};var selected by remember{mutableIntStateOf(0)}
        var logDialog by remember{mutableStateOf(false)};var writeConfirm by remember{mutableIntStateOf(0)};var normDialog by remember{mutableStateOf(false)};var autoConfirm by remember{mutableStateOf(false)}
        fun requestApply(){
            if(!connected||busy||permissionPending||!dirty)return
            cancelAuto()
            if(confirmApply)writeConfirm=1 else writeDevice(false)
        }
        val historyTick=historyVersion
        val canUndo=remember(historyTick){history.canUndo};val canRedo=remember(historyTick){history.canRedo}
        val norm=if(normalized)GraphNormalization(normLevel,normFreq)else null
        var curvePicker by remember{mutableStateOf<Int?>(null)}
        val labels=listOf("DSP","АЧХ","Пресеты","Настройки")
        val hazeState=remember{HazeState()}
        if(connectionDialog){
            // Enumerate only; access is requested exclusively by a selected row.
            LaunchedEffect(Unit){scan(true);while(true){kotlinx.coroutines.delay(500);scan()}}
            DeviceSearchScreen(status,discovered,busy||permissionPending,deviceKey,{scan(true)},{connect(it)},{connectionDialog=false;if(!autoFault)armAuto()})
            return
        }
        Box(Modifier.fillMaxSize().systemBarsPadding()){
        Column(Modifier.fillMaxSize().haze(hazeState).background(MaterialTheme.colorScheme.surface)){
            Row(Modifier.fillMaxWidth().padding(horizontal=14.dp,vertical=5.dp),verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text("FreeDSP Mini",style=MaterialTheme.typography.titleLarge);Text(if(connected)if(tab==0)"Подключено" else details else status,style=MaterialTheme.typography.labelSmall,maxLines=1)};if(tab==0)TextButton(onClick={if(autoApply)disableAutoFromUi()else autoConfirm=true},enabled=autoApply||!busy,contentPadding=PaddingValues(horizontal=6.dp,vertical=2.dp)){Text(if(autoApply)if(autoPaused)"Авто: пауза" else "Авто: вкл" else "Авто: выкл",fontSize=11.sp,maxLines=1,color=if(autoApply)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)};TextButton(onClick={stopAuto();connectionDialog=true;scan(true)},enabled=!busy){Text(if(connected)"USB ✓" else "USB",maxLines=1)}}
            Box(Modifier.weight(1f).fillMaxWidth()){
                when(tab){
                    0->Dsp(state,selected,{selected=it},{edit(it)},multi,relativeFaders,norm,originalFr,targetFr,{curvePicker=0},{curvePicker=1},::acceptCompensation)
                    1->FrWorkspace(state,normLevel,normFreq,normalized,busy,originalFr,targetFr,{curvePicker=0},{curvePicker=1},{selectFr(false,null)},{selectFr(true,null)},{v->loadToEditor(v);tab=0})
                    2->PresetWorkspace(prefs,state,busy,connected&&!permissionPending,multi,{v->loadToEditor(v);tab=0},applyPreset={v->if(connected&&!busy&&!permissionPending){cancelAuto();loadToEditor(v);tab=0;if(dirty)requestApply() else status="Этот пресет уже применён · flash не изменена"}},decode={decode(it)})
                    else->Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp).padding(bottom=DockClearance),verticalArrangement=Arrangement.spacedBy(10.dp)){
                        Text("Устройство",style=MaterialTheme.typography.titleMedium);Text(details);Text(status);Text("Расчёт PEQ: 96 кГц (модель DSP, не частота аудиопотока)",style=MaterialTheme.typography.labelSmall);OutlinedButton({stopAuto();connectionDialog=true;scan(true)},enabled=!busy&&!permissionPending){Text("Поиск устройств")};Row(verticalAlignment=Alignment.CenterVertically){Text("Автопоиск устройств",Modifier.weight(1f));Switch(autoConnect,{autoConnect=it;updateAppearance()})};OutlinedButton({logDialog=true}){Text("USB-журнал / диагностика")};Button({openOnline()},enabled=!busy&&!permissionPending){Text("Открыть Moondrop Hub Online")};HorizontalDivider();Text("График",style=MaterialTheme.typography.titleMedium);Row(verticalAlignment=Alignment.CenterVertically){Text("Normalize",Modifier.weight(1f));Switch(normalized,{normalized=it;updateAppearance()})};OutlinedButton({normDialog=true}){Text(fmt(normLevel,0)+" dB / "+normFreq+" Hz")};Text("Опорный уровень, не измеренный SPL",style=MaterialTheme.typography.labelSmall);HorizontalDivider();Text("Управление",style=MaterialTheme.typography.titleMedium);Row(verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text("Подтверждение применения");Text("Только временное применение PEQ. Сохранение во flash всегда требует подтверждения.",style=MaterialTheme.typography.labelSmall)};Switch(confirmApply,{updateApplyConfirmation(it)},enabled=!busy)};Row(verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text("Автоприменение PEQ");Text(if(autoApply&&autoPaused)if(autoFault)"Приостановлено после ошибки · считайте ЦАП заново" else "Приостановлено · требуется активная USB-сессия" else "Временное применение после паузы 850 мс",style=MaterialTheme.typography.labelSmall)};Switch(autoApply,{if(it)autoConfirm=true else disableAutoFromUi()},enabled=autoApply||!busy)};Row(verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text("Относительное движение ползунков");Text("Выкл. — переход к позиции пальца",style=MaterialTheme.typography.labelSmall)};Switch(relativeFaders,{relativeFaders=it;updateAppearance()})};HorizontalDivider();Text("Оформление",style=MaterialTheme.typography.titleMedium)
                        Choice("Тема",theme,listOf("system" to "Системная","light" to "Светлая","dark" to "Тёмная","amoled" to "AMOLED")){theme=it;updateAppearance()}
                        Choice("Акцент",accentMode,listOf("system" to "Material You","default" to "Стандартный","custom" to "Свой цвет")){accentMode=it;updateAppearance()}
                        if(accentMode=="system"&&Build.VERSION.SDK_INT<31)Text("Android ниже 12: стандартная палитра")
                        if(accentMode=="custom"){Row(horizontalArrangement=Arrangement.spacedBy(7.dp)){listOf("#80CBB2","#729DF5","#BA9BEF","#EE95AC","#EFAA72","#D9CE7A").forEach{hex->Box(Modifier.size(35.dp).clip(RoundedCornerShape(18.dp)).background(Color(android.graphics.Color.parseColor(hex))).clickable{accentHex=hex;updateAppearance()}.semantics{contentDescription=hex})}};var value by remember(accentHex){mutableStateOf(accentHex)};OutlinedTextField(value,{value=it},label={Text("HEX")},singleLine=true);TextButton({if(Regex("#[0-9a-fA-F]{6}").matches(value)){accentHex=value;updateAppearance()}}){Text("Применить цвет")}}
                        Row(verticalAlignment=Alignment.CenterVertically){Text("Разные цвета полос",Modifier.weight(1f));Switch(multi,{multi=it;updateAppearance()})}
                        Text("Hub Mobile 0.15 Native · экспериментальная запись",style=MaterialTheme.typography.labelSmall)
                    }
                }
            }
            if(tab==0){
                Column(Modifier.fillMaxWidth().padding(horizontal=10.dp)){
                    Row(verticalAlignment=Alignment.CenterVertically){Text(status,Modifier.weight(1f),style=MaterialTheme.typography.labelSmall,maxLines=2);ExportHubButton(state,!busy){status=it};if(dirty&&connected)TextButton({requestApply()},enabled=!busy&&!permissionPending,contentPadding=PaddingValues(horizontal=4.dp,vertical=0.dp)){Text("Применить",fontSize=11.sp)}}
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                        OutlinedButton({undoEdit(false)},Modifier.weight(.85f),enabled=canUndo&&!busy,contentPadding=PaddingValues(3.dp)){Text("↶ Отмена",fontSize=11.sp)}
                        OutlinedButton({undoEdit(true)},Modifier.weight(.85f),enabled=canRedo&&!busy,contentPadding=PaddingValues(3.dp)){Text("↷ Повтор",fontSize=11.sp)}
                        Button({cancelAuto();writeConfirm=2},Modifier.weight(1.3f),enabled=connected&&(dirty||verifiedPlan!=null)&&!busy&&!permissionPending,contentPadding=PaddingValues(4.dp)){Text("Сохранить",fontSize=12.sp)}
                    }
                }
            }
            // Fixed DSP controls stay above the floating dock; scrollable tabs
            // scroll underneath it and have end padding to keep every item reachable.
            if(tab==0)Spacer(Modifier.height(DockClearance))
        }
        FloatingNav(hazeState,labels,tab,{tab=it},Modifier.align(Alignment.BottomCenter).padding(horizontal=14.dp,vertical=8.dp))
        }

        curvePicker?.let{which->CurvePicker(prefs,which==1,if(which==1)targetFr else originalFr,{selectFr(which==1,it);curvePicker=null},{curvePicker=null})}
        if(autoConfirm)AlertDialog(onDismissRequest={autoConfirm=false},title={Text("Включить автоприменение?")},text={Text("Изменения временно применяются к DSP, как прежней кнопкой «Применить». Вынь наушники из ушей или снизь громкость перед экспериментом. Запись во flash в этом режиме запрещена. Выбор сохраняется при перезапуске и обновлении. После подключения нужно сначала считать ЦАП. Выключение отменяет отложенное применение; уже отправленная операция завершает проверку.")},confirmButton={TextButton({autoConfirm=false;enableAuto()}){Text("Включить")}},dismissButton={TextButton({autoConfirm=false}){Text("Отмена")}})
        if(writeConfirm!=0){
            val persist=writeConfirm==2
            var dontAsk by remember(writeConfirm){mutableStateOf(false)}
            AlertDialog(onDismissRequest={writeConfirm=0;queueAuto()},title={Text(if(persist)"Сохранить во flash?" else "Применить PEQ к ЦАП?")},text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){Text(if(persist)"Применить несохранённые изменения, проверить чтением и записать во flash. После записи приложение автоматически перечитает настройки. Для проверки энергонезависимой памяти всё равно нужно переподключение. Не отключай ЦАП во время операции." else "Останови музыку, вынь наушники из ушей или выключи усилитель. Текущие параметры будут считаны и сохранены в резервной копии. Запись экспериментальная; при сбое возможны частичные изменения. Flash пока не затрагивается.");if(!persist)Row(Modifier.fillMaxWidth().clickable{dontAsk=!dontAsk},verticalAlignment=Alignment.CenterVertically){Checkbox(dontAsk,{dontAsk=it});Text("Больше не показывать")}}},confirmButton={TextButton({if(!persist&&dontAsk)updateApplyConfirmation(false);writeConfirm=0;writeDevice(persist)}){Text(if(persist)"Сохранить" else "Применить")}},dismissButton={TextButton({writeConfirm=0;queueAuto()}){Text("Отмена")}})
        }
        if(normDialog){
            var level by remember{mutableStateOf(fmt(normLevel,0))}
            var hz by remember{mutableStateOf(normFreq.toString())}
            val lv=level.replace(',','.').toDoubleOrNull();val f=hz.toIntOrNull()
            AlertDialog(onDismissRequest={normDialog=false},title={Text("Normalize")},text={Column{OutlinedTextField(level,{level=it},label={Text("Уровень, дБ")},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal));OutlinedTextField(hz,{hz=it},label={Text("Частота, Гц")},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number));Text("Нормализация только графика; громкость ЦАП не меняется.")}},confirmButton={TextButton({if(lv!=null&&f!=null){normLevel=lv;normFreq=f;updateAppearance();normDialog=false}},enabled=lv!=null&&lv in 20.0..120.0&&f!=null&&f in 20..20000){Text("Готово")}},dismissButton={TextButton({normDialog=false}){Text("Отмена")}})
        }
        if(logDialog)AlertDialog(onDismissRequest={logDialog=false},title={Text("USB-журнал")},text={Column(Modifier.heightIn(max=360.dp).verticalScroll(rememberScrollState())){Text(logText.ifBlank{"Журнал пуст"},fontSize=11.sp)}},confirmButton={TextButton({val cm=getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager;cm.setPrimaryClip(ClipData.newPlainText("Hub USB",logText))}){Text("Копировать")}},dismissButton={TextButton({logDialog=false}){Text("Закрыть")}})
    }
}
@Composable private fun Choice(title:String,value:String,options:List<Pair<String,String>>,change:(String)->Unit){Text(title);options.forEach{(key,label)->Row(Modifier.fillMaxWidth().clickable{change(key)},verticalAlignment=Alignment.CenterVertically){RadioButton(value==key,{change(key)});Text(label)}}}
internal val palette=listOf(0xfff1bb73,0xff78c8f2,0xffbe9af3,0xff83dfbe,0xfff192aa,0xff9bc67e,0xffe7d471,0xff91a3f6).map{Color(it)}
internal fun fmt(v:Double,n:Int=1)=String.format(Locale.US,"%."+n+"f",v)
internal fun freq(f:Int)=if(f>=1000)fmt(f/1000.0,if(f%1000==0)0 else 1)+"k" else f.toString()
@Composable private fun Dsp(s:PeqState,selected:Int,select:(Int)->Unit,change:(PeqState)->Unit,multi:Boolean,relativeFaders:Boolean,normalization:GraphNormalization?,original:FrCurve?,target:FrCurve?,pickOriginal:()->Unit,pickTarget:()->Unit,compensate:(PeqState)->Unit){
    val autoPre=remember(s.bands){NativePeq.autoPreamp(s.bands)}
    var showPre by remember{mutableStateOf(false)};var scale by remember(normalization!=null,original,target){mutableStateOf(if(original!=null||target!=null)24f else if(normalization!=null)10f else 12f)};var editField by remember{mutableStateOf("")};var typeMenu by remember{mutableStateOf(false)};var resetConfirm by remember{mutableStateOf(false)}
    val band=s.bands[selected]
    var fixDialog by remember{mutableStateOf(false)}
    val unsafe=remember(s.bands){s.bands.indices.filter{s.bands[it].type!=0&&!NativeWrite.canEncode(s.bands[it])}}
    val safeGains=remember(band.type,band.f,band.q){if(band.type in listOf(1,3))NativeWrite.safeGains(band)else emptyList()}
    fun update(i:Int,b:Band){change(s.copy(bands=s.bands.mapIndexed{j,v->if(i==j)NativePeq.safe(b)else v}))}
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal=10.dp)){
        val wide=maxWidth>maxHeight&&maxWidth>500.dp
        val compact=maxHeight<390.dp&&!wide
        val graphPart:@Composable (Modifier)->Unit={mod->Column(mod){Row(verticalAlignment=Alignment.CenterVertically){Text(if(normalization!=null)"PEQ · Normalize" else "PEQ",Modifier.weight(1f),style=MaterialTheme.typography.labelMedium);TextButton({change(s.copy(pre=autoPre))},enabled=kotlin.math.abs(autoPre-s.pre)>.01,contentPadding=PaddingValues(3.dp)){Text("Pre auto "+fmt(autoPre,0)+" dB",fontSize=11.sp)};TextButton({showPre=!showPre},contentPadding=PaddingValues(3.dp)){Text(if(showPre)"✓" else "∿",fontSize=12.sp)};TextButton({scale=if(normalization!=null)when(scale){5f->10f;10f->20f;20f->40f;else->5f}else when(scale){6f->12f;12f->24f;24f->48f;else->6f}},contentPadding=PaddingValues(3.dp)){Text("±"+scale.toInt()+" dB",fontSize=12.sp)}};Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)){TextButton(pickOriginal,Modifier.weight(1f).heightIn(min=32.dp),contentPadding=PaddingValues(2.dp)){Text("FR: "+(original?.name?.take(24)?:"Flat"),fontSize=10.sp,maxLines=1)};TextButton(pickTarget,Modifier.weight(1f).heightIn(min=32.dp),contentPadding=PaddingValues(2.dp)){Text("Target: "+(target?.name?.take(24)?:"—"),fontSize=10.sp,maxLines=1)}};Graph(s,selected,showPre,scale,multi,Modifier.weight(1f).fillMaxWidth(),{i,b->update(i,b)},select,normalization,original,target)}}
        val mixPart:@Composable (Modifier)->Unit={mod->Column(mod,verticalArrangement=Arrangement.spacedBy(4.dp)){
            Row(Modifier.weight(1f).fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(3.dp)){s.bands.forEachIndexed{i,b->Fader(b,i,selected==i,if(multi)palette[i]else MaterialTheme.colorScheme.primary,Modifier.weight(1f).fillMaxHeight(),relativeFaders,{select(i)},{g->select(i);update(i,b.copy(type=if(b.type==0)2 else b.type,g=g))})}}
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(5.dp)){Box(Modifier.weight(1f)){OutlinedButton({typeMenu=true},Modifier.fillMaxWidth(),contentPadding=PaddingValues(3.dp)){FilterGlyph(band.type,MaterialTheme.colorScheme.primary,Modifier.size(28.dp,20.dp))};DropdownMenu(typeMenu,{typeMenu=false}){(DeviceProfile.menuTypes+listOf(band.type)).distinct().forEach{i->DropdownMenuItem(text={Text(listOf("Выключен","Нижняя полка","Пиковый","Верхняя полка","Low Pass","High Pass")[i])},leadingIcon={FilterGlyph(i,MaterialTheme.colorScheme.onSurface,Modifier.size(30.dp,20.dp))},onClick={typeMenu=false;update(selected,band.copy(type=i))})}}};Param("Freq",band.f.toString()+" Hz",Modifier.weight(1.3f)){editField="f"};Param("Gain",if(band.type in 4..5)"—" else fmt(band.g)+" dB",Modifier.weight(1f),enabled=band.type !in 4..5){editField="g"};Param("Q",fmt(band.q,2),Modifier.weight(1f)){editField="q"}}
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(5.dp)){Param("Global",fmt(s.global,0)+" dB",Modifier.weight(1f)){editField="global"};TextButton({resetConfirm=true},Modifier.weight(1f),contentPadding=PaddingValues(3.dp)){Text("Сброс",fontSize=12.sp)}}
            if(unsafe.isEmpty())Text("PEQ · сохранение во flash вручную",style=MaterialTheme.typography.labelSmall)
            else TextButton({fixDialog=true},contentPadding=PaddingValues(2.dp)){
                Text("Q2.30 / стабильность · полосы "+unsafe.joinToString{(it+1).toString()}+" · исправить",color=MaterialTheme.colorScheme.error,fontSize=11.sp)
            }
            if(safeGains.isNotEmpty())Text("Gain полки: "+fmt(safeGains.first(),1)+" … "+fmt(safeGains.last(),1)+" dB при текущих Hz / Q",style=MaterialTheme.typography.labelSmall,maxLines=1)
        }}
        if(wide)Row(Modifier.fillMaxSize(),horizontalArrangement=Arrangement.spacedBy(12.dp)){graphPart(Modifier.weight(1f).fillMaxHeight());mixPart(Modifier.weight(1f).fillMaxHeight())}
        else if(compact)Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())){graphPart(Modifier.height(210.dp));mixPart(Modifier.height(290.dp))}
        else Column(Modifier.fillMaxSize()){graphPart(Modifier.weight(1f).fillMaxWidth());mixPart(Modifier.weight(1.25f).fillMaxWidth())}
    }
    if(fixDialog){
        val alternative=remember(s){NativeWrite.compensateShelves(s)}
        val repaired=remember(s){s.bands.mapIndexed{i,b->if(i in unsafe)NativeWrite.nearestGain(b)?.let{b.copy(g=it)}?:b else b}}
        val canRepair=repaired!=s.bands&&repaired.all{it.type==0||NativeWrite.canEncode(it)}
        AlertDialog(onDismissRequest={fixDialog=false},title={Text("Проверка коэффициентов DSP")},text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text("Некоторые фильтры выходят за допустимый диапазон коэффициентов или неустойчивы после квантования. Запись заблокирована.")
            unsafe.forEach{i->
                val b=s.bands[i];val gain=NativeWrite.nearestGain(b)
                Text("Полоса "+(i+1)+" · "+fmt(b.g,1)+" dB → "+(gain?.let{fmt(it,1)+" dB"}?:"измени Q / частоту"),style=MaterialTheme.typography.bodySmall)
            }
            if(alternative!=null){
                Text("Эквивалентная полка: "+alternative.changed.joinToString{ i->(i+1).toString()+": "+NativePeq.names[alternative.state.bands[i].type]+" "+fmt(alternative.state.bands[i].g,2)+" dB"}+"; Preamp "+fmt(alternative.state.pre,2)+" dB. Итоговая АЧХ с Preamp сохраняется.")
                Text("После преобразования в редакторе и ЦАП будет показана эквивалентная полка. TXT Hub хранит только фильтры: при новом импорте Preamp вычисляется заново.",style=MaterialTheme.typography.labelSmall)
                OutlinedButton({fixDialog=false;compensate(alternative.state)},modifier=Modifier.fillMaxWidth()){Text("Компенсировать в редакторе")}
            }else Text("Точная компенсация недоступна для этих параметров или запаса Preamp.",style=MaterialTheme.typography.labelSmall)
        }},confirmButton={TextButton({fixDialog=false;change(s.copy(bands=repaired))},enabled=canRepair){Text("Ближайший Gain")}},dismissButton={TextButton({fixDialog=false}){Text("Отмена")}})
    }
    if(resetConfirm)AlertDialog(onDismissRequest={resetConfirm=false},title={Text("Сбросить весь пресет?")},text={Text("Сброс параметров редактора. Если включено автоприменение, изменения также будут переданы в ЦАП.")},confirmButton={TextButton({change(NativePeq.defaults().copy(global=s.global));resetConfirm=false}){Text("Сбросить")}},dismissButton={TextButton({resetConfirm=false}){Text("Отмена")}})
    if(editField.isNotEmpty()){val key=editField;val initial=when(key){"f"->band.f.toString();"g"->fmt(band.g,2);"q"->fmt(band.q,2);else->fmt(s.global,0)}
        var raw by remember(key,selected){mutableStateOf(initial)};val num=raw.replace(',','.').toDoubleOrNull();val range=when(key){"f"->20.0..20000.0;"g"->DeviceProfile.gainRange;"q"->DeviceProfile.qRange;"global"->DeviceProfile.globalRange;else->-30.0..12.0};val valid=num!=null&&num.isFinite()&&num in range&&(key!="global"||num==round(num))
        AlertDialog(onDismissRequest={editField=""},title={Text(when(key){"f"->"Частота, Гц";"g"->"Gain, дБ";"q"->"Q / крутизна";else->"Global Gain, дБ"})},text={Column{OutlinedTextField(raw,{raw=it},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=if(key=="f")KeyboardType.Number else KeyboardType.Decimal),isError=!valid);val v=(num?:range.start).coerceIn(range.start,range.endInclusive);val logarithmic=key=="f"||key=="q";val t=if(logarithmic)ln(v/range.start)/ln(range.endInclusive/range.start)else (v-range.start)/(range.endInclusive-range.start);Slider(t.toFloat().coerceIn(0f,1f),{a->val n=if(logarithmic)range.start*(range.endInclusive/range.start).pow(a.toDouble()) else range.start+(range.endInclusive-range.start)*a;raw=fmt(n,if(key=="f"||key=="global")0 else 2)},steps=if(key=="global")17 else 0);Text("Диапазон: "+range.start+" … "+range.endInclusive,fontSize=12.sp)}},confirmButton={TextButton({val n=num?:return@TextButton;when(key){"f"->update(selected,band.copy(f=n.roundToInt()));"g"->update(selected,band.copy(g=n));"q"->update(selected,band.copy(q=round(n*100)/100));else->change(s.copy(global=round(n)))};editField=""},enabled=valid){Text("Готово")}},dismissButton={TextButton({editField=""}){Text("Отмена")}})
    }
}
@Composable private fun Param(title:String,value:String,modifier:Modifier=Modifier,enabled:Boolean=true,click:()->Unit){Surface(modifier.height(46.dp).clickable(enabled=enabled,onClick=click),shape=RoundedCornerShape(9.dp),color=MaterialTheme.colorScheme.surfaceVariant){Column(horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){Text(title,fontSize=10.sp);Text(value,fontSize=12.sp,maxLines=1)}}}
@Composable internal fun Fader(b:Band,index:Int,active:Boolean,accent:Color,modifier:Modifier,relative:Boolean,select:()->Unit,change:(Double)->Unit,readOnly:Boolean=false){
    val latest by rememberUpdatedState(change);val pick by rememberUpdatedState(select);val currentGain by rememberUpdatedState(b.g);val track=MaterialTheme.colorScheme.outlineVariant;val inactive=MaterialTheme.colorScheme.onSurfaceVariant;val valColor=if(active)accent else inactive
    Column(modifier,horizontalAlignment=Alignment.CenterHorizontally){Text(if(b.type in 4..5)"—" else fmt(b.g),fontSize=10.sp,color=valColor,maxLines=1);Canvas(Modifier.weight(1f).fillMaxWidth().semantics{contentDescription="Полоса "+(index+1)+", "+fmt(b.g)+" дБ";progressBarRangeInfo=ProgressBarRangeInfo(b.g.toFloat().coerceIn(DeviceProfile.MIN_GAIN.toFloat(),DeviceProfile.MAX_GAIN.toFloat()),DeviceProfile.MIN_GAIN.toFloat()..DeviceProfile.MAX_GAIN.toFloat(),299);if(!readOnly)setProgress{if(b.type in 4..5)false else{pick();latest(it.toDouble().coerceIn(DeviceProfile.MIN_GAIN,DeviceProfile.MAX_GAIN));true}}}.pointerInput(index){detectTapGestures(onTap={pick()})}.then(if(readOnly)Modifier else Modifier.pointerInput(index,relative,b.type in 4..5){
        var accumulated=0.0
        detectDragGestures(onDragStart={pick();accumulated=currentGain.coerceIn(DeviceProfile.MIN_GAIN,DeviceProfile.MAX_GAIN)},onDrag={ch,delta->ch.consume()
            val top=9.dp.toPx();val end=(size.height-top).coerceAtLeast(top+1);val span=end-top
            if(b.type !in 4..5){
                accumulated=if(relative)DeviceProfile.relativeGain(accumulated,delta.y.toDouble(),span.toDouble())else DeviceProfile.gainAt(((ch.position.y-top)/span).toDouble())
                latest(round(accumulated*10)/10.0)
            }
        })
    })){
        val x=size.width/2;val top=9.dp.toPx();val end=(size.height-top).coerceAtLeast(top+1);val y=top+(end-top)*DeviceProfile.fraction(if(b.type in 4..5)0.0 else b.g).toFloat();val zero=top+(end-top)*DeviceProfile.fraction(0.0).toFloat()
        drawLine(track,Offset(x,top),Offset(x,end),4.dp.toPx(),StrokeCap.Round);drawLine(inactive.copy(alpha=.55f),Offset(x-7.dp.toPx(),zero),Offset(x+7.dp.toPx(),zero),1.dp.toPx())
        val half=min(13.dp.toPx(),size.width*.42f);drawRoundRect(if(b.type in 4..5)inactive.copy(alpha=.25f) else if(active)accent else inactive.copy(alpha=if(b.type==0).35f else .8f),topLeft=Offset(x-half,y-8.dp.toPx()),size=androidx.compose.ui.geometry.Size(half*2,16.dp.toPx()),cornerRadius=androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()))
    };Text(freq(b.f),fontSize=10.sp,color=valColor,maxLines=1);Text((index+1).toString(),fontSize=10.sp,color=valColor)}
}
