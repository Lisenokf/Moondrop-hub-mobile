package dev.hubmobile

import android.content.SharedPreferences
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.net.HttpURLConnection
import java.net.URL
import java.io.ByteArrayOutputStream
import kotlin.math.*

internal data class RemoteFr(val label:String,val provider:String,val files:List<String>,val target:Boolean=false,val autoEqCsv:Boolean=false,val archiveTarget:Boolean=false)
internal object OnlineFr {
    private const val superBase="https://squig.link/data/"
    const val crinaclePage="https://graph.hangout.audio/iem/711/"
    data class Provider(val name:String,val bases:List<String>,val indexKey:String?=null)
    val providers=listOf(
        Provider("Super* Review · Squiglink",listOf(superBase)),
        Provider("Crinacle · IEC 60318-4 (711)",listOf(crinaclePage+"data/",crinaclePage)),
        Provider("Hawaii Bad Boy · Squiglink",listOf("https://hbb.squig.link/data/")),
        Provider("Precogvision · Squiglink",listOf("https://precog.squig.link/data/")),
        Provider("RikudouGoku · Squiglink",listOf("https://rg.squig.link/data/")),
        Provider("Timmy / Gizaudio · Squiglink",listOf("https://timmyv.squig.link/data/")),
        Provider("Avishai · 711",listOf("https://avishai.squig.link/data/")),
        Provider("Bedrock Reviews · Squiglink",listOf("https://bedrock.squig.link/data/")),
        Provider("Regan Cipher · Squiglink",listOf("https://regancipher.squig.link/data/")),
        Provider("Hi End Portable · Squiglink",listOf("https://cqtek.squig.link/data/")),
        Provider("Oratory1990 · in-ear",emptyList(),"oratory1990/in-ear"),
        Provider("Oratory1990 · over-ear (GRAS)",emptyList(),"oratory1990/over-ear"),
        Provider("HypetheSonics · GRAS RA0045",emptyList(),"HypetheSonics/GRAS RA0045 in-ear"),
        Provider("HypetheSonics · B&K 5128",emptyList(),"HypetheSonics/Bruel & Kjaer 5128 in-ear"),
        Provider("Super* Review · AutoEq IEM",emptyList(),"Super Review/in-ear"),
        Provider("Super* Review · AutoEq over-ear",emptyList(),"Super Review/over-ear"),
        Provider("Crinacle · 711 · AutoEq архив",emptyList(),"crinacle/711 in-ear"),
        Provider("Crinacle · B&K 4620 · AutoEq архив",emptyList(),"crinacle/Bruel & Kjaer 4620 in-ear"),
        Provider("Crinacle · GRAS 43AG-7 · AutoEq архив",emptyList(),"crinacle/GRAS 43AG-7 over-ear"),
        Provider("RTINGS · B&K 5128 IEM",emptyList(),"Rtings/Bruel & Kjaer 5128 in-ear"),
        Provider("RTINGS · B&K 5128 over-ear",emptyList(),"Rtings/Bruel & Kjaer 5128 over-ear"),
        Provider("RTINGS · HMS II.3 over-ear",emptyList(),"Rtings/HMS II.3 over-ear"),
        Provider("RikudouGoku · AutoEq архив",emptyList(),"RikudouGoku/in-ear"),
        Provider("Hi End Portable · AutoEq архив",emptyList(),"Hi End Portable/in-ear"),
        Provider("Regan Cipher · AutoEq архив",emptyList(),"Regan Cipher/in-ear")
    )
    private val hosts=providers.flatMap{it.bases}.map{URL(it).host}.toSet()+ "raw.githubusercontent.com"
    private const val autoBase="https://raw.githubusercontent.com/jaakkopasanen/AutoEq/7ae0f56d53074872b028649617a22bbb4232feb7/targets/"
    fun segment(s:String):String=Uri.encode(s)
    val seed=listOf(RemoteFr("Moondrop Chu 2","Super* Review · Squiglink",listOf(superBase+"Moondrop%20Chu%202%20L.txt",superBase+"Moondrop%20Chu%202%20R.txt")))
    val targets=listOf(
        RemoteFr("Harman in-ear 2019","AutoEq · IEM",listOf(autoBase+"Harman%20in-ear%202019.csv"),true),
        RemoteFr("Harman in-ear 2019 without bass","AutoEq · IEM",listOf(autoBase+"Harman%20in-ear%202019%20without%20bass.csv"),true),
        RemoteFr("AutoEq in-ear","AutoEq · IEM",listOf(autoBase+"AutoEq%20in-ear.csv"),true),
        RemoteFr("Harman over-ear 2018","AutoEq · Over-ear",listOf(autoBase+"Harman%20over-ear%202018.csv"),true),
        RemoteFr("Harman over-ear 2018 without bass","AutoEq · Over-ear",listOf(autoBase+"Harman%20over-ear%202018%20without%20bass.csv"),true),
        RemoteFr("Super 22 Target","Super* Review · Squiglink",listOf(superBase+"Super%2022%20Target.txt",superBase+"targets/Super%2022%20Target.txt"),true),
        RemoteFr("HBB Target","Hawaii Bad Boy · Squiglink (live)",listOf("https://hbb.squig.link/data/HBB%20Target.txt","https://hbb.squig.link/data/targets/HBB%20Target.txt"),true),
        RemoteFr("HBB Target","Squiglink lab · архивная копия",listOf("https://raw.githubusercontent.com/HarutoHiroki/lab/b0418008ae55b470de73941497ffea2e7e1693d4/data/targets/HBB%20Target.txt"),true),
        RemoteFr("Oratory1990 in-ear","AutoEq · Oratory1990",listOf(autoBase+"oratory1990%20in-ear.csv"),true),
        RemoteFr("Oratory1990 in-ear without bass","AutoEq · Oratory1990",listOf(autoBase+"oratory1990%20in-ear%20without%20bass.csv"),true),
        RemoteFr("Oratory1990 optimum hifi over-ear","AutoEq · Oratory1990",listOf(autoBase+"oratory1990%20optimum%20hifi%20over-ear.csv"),true),
        RemoteFr("Harman IE 2016","AutoEq · Target",listOf(autoBase+"Harman%20in-ear%202016.csv"),true),
        RemoteFr("Harman IE 2017-1","AutoEq · Target",listOf(autoBase+"Harman%20in-ear%202017-1.csv"),true),
        RemoteFr("Harman IE 2017-2","AutoEq · Target",listOf(autoBase+"Harman%20in-ear%202017-2.csv"),true),
        RemoteFr("Diffuse field · GRAS KEMAR","AutoEq · Target",listOf(autoBase+"Diffuse%20field%20GRAS%20KEMAR.csv"),true),
        RemoteFr("Diffuse field · B&K 5128","AutoEq · Target",listOf(autoBase+"Diffuse%20field%205128.csv"),true),
        RemoteFr("Diffuse field 5128 −1 dB/oct","AutoEq · Target",listOf(autoBase+"Diffuse%20field%205128%20-1dB%20per%20octave.csv"),true),
        RemoteFr("JM-1 with Harman filters","AutoEq · Target",listOf(autoBase+"JM-1%20with%20Harman%20filters.csv"),true),
        RemoteFr("JM-1 with Harman treble filter","AutoEq · Target",listOf(autoBase+"JM-1%20with%20Harman%20treble%20filter.csv"),true),
        RemoteFr("LMG 5128 0.6","AutoEq · Target",listOf(autoBase+"LMG%205128%200.6.csv"),true)
    )
    val commonProvider=Provider("Общие таргеты / AutoEq",emptyList())
    val targetProviders get()=listOf(commonProvider)+providers
    private fun liveTarget(name:String,p:Provider):RemoteFr{
        val label=name.removeSuffix(" Target")
        val file=segment(label+" Target.txt")
        return RemoteFr(label,p.name,p.bases.flatMap{base->listOf(base+file,base+"targets/"+file)}.distinct(),true)
    }
    fun targetCatalog(p:Provider,index:String?):List<RemoteFr>{
        if(p==commonProvider)return targets
        if(p.indexKey!=null){
            // Preserve author/rig attribution: archived target is the reference used in
            // that AutoEq result, NOT necessarily the measurement author's own tuning.
            val reference=catalog(p,index).map{it.copy(label=it.label+" · reference",target=true,archiveTarget=true,provider=p.name+" · AutoEq reference")}
            val named=when{
                p.name.startsWith("Oratory") -> targets.filter{it.provider=="AutoEq · Oratory1990"}
                p.name.startsWith("Super*") -> targets.filter{it.label=="Super 22 Target"}
                else -> emptyList()
            }
            return named+reference
        }
        // The current Hangout graph page is public. Do not blanket-block this
        // provider; use the same public-config discovery as other live providers.
        // An actual access refusal or explicit restriction still stops discovery.
        val known=when{
            p.name.startsWith("Hawaii") -> listOf("Bad Guy 2022","Crinacle 2023 Adjusted","Super 2022 Adjusted","Bad Guy","MRS","IEF","Timmy","Antdroid","RikudouGoku","Diffuse Field","Etymotic","Free Field","Precog","Redeyes")
            p.name.startsWith("Crinacle") -> listOf("IEF Neutral 2020","IEF Preference 2025","Harman IE 2019 v2")
            p==providers.first() -> listOf("Super 22")
            else -> emptyList()
        }
        val names=mutableListOf<String>()
        for(root in p.bases.map{it.removeSuffix("data/")}.distinct()){
            for(config in listOf(root+"config.js",root+"assets/js/config.js")){
                try{
                    val script=get(config)
                    if(Regex("""(?i)\bdisallow_target\s*=\s*true\b""").containsMatchIn(script))
                        throw AccessDenied()
                    val found=TargetCatalog.names(script)
                    if(found.isNotEmpty()){names.addAll(found);break}
                }catch(e:AccessDenied){throw e}catch(_:Exception){}
            }
            if(names.isNotEmpty())break
        }
        val result=(names+known).distinct().filter{TargetCatalog.allowed(it)}.map{liveTarget(it,p)}
        require(result.isNotEmpty()){"Публичный список таргетов не найден. Доступен импорт файла или общий каталог."}
        return result
    }
    private fun get(address:String):String {
        val url=URL(address)
        require(url.protocol=="https"&&url.host in hosts&&url.userInfo==null&&url.port==-1){"Недопустимый источник"}
        val c=url.openConnection() as HttpURLConnection
        c.connectTimeout=10000;c.readTimeout=10000;c.instanceFollowRedirects=false
        c.setRequestProperty("User-Agent","HubMobile/0.15 (user-initiated FR download)")
        c.setRequestProperty("Accept","text/plain, application/json, text/csv, */*")
        try{
            val status=c.responseCode
            if(status==404)throw MissingFile()
            if(status==403)throw AccessDenied()
            require(status in 200..299){"HTTP "+status}
            require(c.contentLength<=2_000_000){"Файл слишком большой"}
            return c.inputStream.use{input->
                val out=ByteArrayOutputStream();val buf=ByteArray(8192)
                while(true){val n=input.read(buf);if(n<0)break;if(n==0)continue;require(out.size()+n<=2_000_000){"Файл слишком большой"};out.write(buf,0,n)}
                out.toString("UTF-8")
            }
        }finally{c.disconnect()}
    }
    private class MissingFile:Exception("Файл отсутствует")
    private class AccessDenied:Exception("HTTP 403 · отказ в прямом доступе к файлу. Сайт при этом может открываться в браузере.")
    /** Legacy Squiglink public directory. Keep source/rig identity visible. */
    fun catalog(provider:Provider,localIndex:String?=null):List<RemoteFr> {
        provider.indexKey?.let{key->
            val names=JSONObject(requireNotNull(localIndex)).getJSONArray(key)
            val base="https://raw.githubusercontent.com/jaakkopasanen/AutoEq/7ae0f56d53074872b028649617a22bbb4232feb7/results/"+key.split("/").joinToString("/"){segment(it)}+"/"
            return (0 until names.length()).map{i->val name=names.getString(i);RemoteFr(name,provider.name,listOf(base+segment(name)+"/"+segment(name)+".csv"),autoEqCsv=true)}
        }
        var last:Exception?=null
        for(base in provider.bases){try{return parseCatalog(get(base+"phone_book.json"),provider,base)}catch(e:AccessDenied){throw e}catch(e:Exception){last=e}}
        throw IllegalStateException("Не удалось загрузить каталог "+provider.name,last)
    }
    fun parseCatalog(raw:String,provider:Provider,baseUrl:String):List<RemoteFr> {
        val root=JSONTokener(raw).nextValue()
        val brands=when(root){is JSONArray->root;is JSONObject->root.optJSONArray("brands")?:error("Неизвестный формат каталога");else->error("Неизвестный формат каталога")}
        val out=mutableListOf<RemoteFr>()
        fun add(brand:String,model:String,file:String){
            if(file.isBlank()||file.length>200||file.any{it=='/'||it=='\\'}||file=="."||file=="..")return
            val base=baseUrl+segment(file.removeSuffix(".txt"))
            val label=if(model.startsWith(brand,true))model else "$brand $model"
            out.add(RemoteFr(label.trim(),provider.name,listOf(base+"%20L.txt",base+"%20R.txt",base+".txt")))
        }
        for(i in 0 until brands.length().coerceAtMost(2000)){
            val group=brands.optJSONObject(i)?:continue
            val brand=group.optString("name")
            val phones=group.optJSONArray("phones")?:continue
            for(j in 0 until phones.length().coerceAtMost(3000)){
                val p=phones.optJSONObject(j)?:continue;val name=p.optString("name")
                when(val f=p.opt("file")){
                    is String->add(brand,name,f)
                    is JSONArray->for(k in 0 until f.length().coerceAtMost(30)){
                        when(val v=f.opt(k)){
                            is String->add(brand,name+" · "+v,v)
                            is JSONObject->add(brand,name+" · "+v.optString("name"),v.optString("file"))
                        }
                    }
                }
                if(out.size>=12000)break
            }
            if(out.size>=12000)break
        }
        require(out.isNotEmpty()){"Каталог пуст"}
        return ((if(provider==providers.first())seed else emptyList())+out).distinctBy{it.files.take(2)}.sortedBy{it.label.lowercase()}
    }
    fun download(entry:RemoteFr):FrCurve {
        if(entry.autoEqCsv)return FrFormat.parseAutoEq((entry.label+" · "+entry.provider).take(120),get(entry.files.single()),if(entry.archiveTarget)"target" else "raw")
        fun fetch(address:String)=try{FrFormat.parse(entry.label,get(address))}catch(e:MissingFile){null}
        val channels=if(entry.target){
            // Candidate paths identify the same target, never average two versions.
            listOfNotNull(entry.files.firstNotNullOfOrNull{fetch(it)})
        }else {
            val stereo=entry.files.take(2).mapNotNull{fetch(it)}
            if(stereo.isNotEmpty())stereo else entry.files.drop(2).mapNotNull{fetch(it)}
        }
        require(channels.isNotEmpty()){"Измерение не найдено. Возможно, используются отдельные замеры L1/R1."}
        if(channels.size==1){
            val suffix=if(entry.target)"" else " · один файл"
            return FrCurve((entry.label+" · "+entry.provider+suffix).take(120),channels.first().points)
        }
        val lo=channels.maxOf{it.low};val hi=channels.minOf{it.high}
        require(hi>lo){"Нет общей области каналов"}
        val grid=(channels.flatMap{it.points.map{p->p.hz}}.filter{it in lo..hi}.distinct().sorted())
        val f=if(grid.size<=10000)grid else (0..4095).map{(lo*(hi/lo).pow(it/4095.0)).coerceIn(lo,hi)}
        return FrCurve((entry.label+" · "+entry.provider+" · L/R avg").take(120),f.map{hz->FrPoint(hz,channels.map{it.at(hz)!!}.average())})
    }
}

private fun library(p:SharedPreferences,target:Boolean):List<FrCurve> = runCatching{
    val a=JSONArray(p.getString(if(target)"fr_targets_v2" else "fr_originals_v2","[]"))
    (0 until a.length()).mapNotNull{i->runCatching{val v=a.getJSONObject(i);FrFormat.parse(v.getString("name"),v.getString("raw"))}.getOrNull()}
}.getOrDefault(emptyList())
private fun putLibrary(p:SharedPreferences,target:Boolean,c:FrCurve){
    val key=if(target)"fr_targets_v2" else "fr_originals_v2"
    val a=JSONArray()
    (listOf(c)+library(p,target).filter{it.name!=c.name}).take(24).forEach{v->a.put(JSONObject().put("name",v.name).put("raw",v.text()))}
    p.edit().putString(key,a.toString()).apply()
}

@Composable internal fun CurvePicker(prefs:SharedPreferences,target:Boolean,current:FrCurve?,choose:(FrCurve?)->Unit,close:()->Unit){
    val ctx=LocalContext.current;val scope=rememberCoroutineScope()
    var local by remember(target){mutableStateOf((listOfNotNull(current)+library(prefs,target)).distinctBy{it.name})}
    val availableProviders=if(target)OnlineFr.targetProviders else OnlineFr.providers
    var provider by remember(target){mutableStateOf(availableProviders.first())}
    var providerMenu by remember{mutableStateOf(false)}
    var online by remember(target){mutableStateOf(if(target)OnlineFr.targets else OnlineFr.seed)}
    var query by remember{mutableStateOf("")}
    var working by remember{mutableStateOf(false)}
    var message by remember{mutableStateOf("")}
    var onlineTab by remember{mutableStateOf(false)}
    var catalogAttempted by remember{mutableStateOf(false)}
    fun refresh(){
        if(working)return
        catalogAttempted=true;working=true;message="Загрузка каталога…"
        scope.launch{
            try{online=withContext(Dispatchers.IO){val index=if(provider.indexKey!=null)ctx.assets.open("fr_provider_index.json").bufferedReader().use{it.readText()}else null;if(target)OnlineFr.targetCatalog(provider,index)else OnlineFr.catalog(provider,index)};message=(if(target)"Таргетов / вариантов: " else "Моделей / вариантов: ")+online.size}
            catch(e:CancellationException){throw e}catch(e:Exception){message="Каталог недоступен: "+(e.message?:"ошибка сети")+". Попробуй другой источник или импорт файла."}finally{working=false}
        }
    }
    LaunchedEffect(onlineTab,target,provider){if(onlineTab&&!catalogAttempted)refresh()}
    fun selected(c:FrCurve){putLibrary(prefs,target,c);choose(c)}
    val launcher=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null){working=true;scope.launch{
            try{val curve=withContext(Dispatchers.IO){val (name,raw)=ctx.readLocal(uri);FrFormat.parse(name,raw)};selected(curve)}
            catch(e:CancellationException){throw e}catch(e:Exception){message=e.message?:"Ошибка импорта"}finally{working=false}
        }}
    }
    AlertDialog(onDismissRequest={if(!working)close()},title={Text(if(target)"Target FR" else "Original FR")},text={
        Column(verticalArrangement=Arrangement.spacedBy(7.dp)){
            Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                FilterChip(!onlineTab,{onlineTab=false},label={Text("Локальные")},enabled=!working)
                FilterChip(onlineTab,{onlineTab=true},label={Text("Онлайн")},enabled=!working)
            }
            OutlinedTextField(query,{query=it},singleLine=true,label={Text("Поиск")},modifier=Modifier.fillMaxWidth(),enabled=!working)
            if(onlineTab){
                Box{
                    OutlinedButton({providerMenu=true},enabled=!working,modifier=Modifier.fillMaxWidth()){Text(provider.name+" ▾")}
                    DropdownMenu(providerMenu,{providerMenu=false}){
                        availableProviders.forEach{p->DropdownMenuItem(text={Text(p.name)},onClick={
                            providerMenu=false
                            if(provider!=p){provider=p;online=if(target&&p==OnlineFr.commonProvider)OnlineFr.targets else if(!target&&p==OnlineFr.providers.first())OnlineFr.seed else emptyList();catalogAttempted=false;message=""}
                        })}
                    }
                }
                OutlinedButton({refresh()},enabled=!working){Text("Обновить каталог")}
                if(provider.name.startsWith("Crinacle")&&provider.indexKey==null){
                    TextButton({try{ctx.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(OnlineFr.crinaclePage)))}catch(e:Exception){message="Не удалось открыть браузер"}},enabled=!working){Text("Открыть Crinacle 711 в браузере")}
                    Text("Прямые файлы и страница графика могут иметь разный доступ. При отказе доступен архив AutoEq или импорт разрешённого файла.",style=MaterialTheme.typography.labelSmall)
                }
            }
            if(onlineTab&&target)Text("Выбирай таргет под измерительный стенд. AutoEq reference — опора архивного расчёта, а не обязательно авторский таргет.",style=MaterialTheme.typography.labelSmall)
            if(working)LinearProgressIndicator(Modifier.fillMaxWidth())
            if(message.isNotEmpty())Text(message,style=MaterialTheme.typography.labelSmall)
            LazyColumn(Modifier.fillMaxWidth().heightIn(max=300.dp)){
                if(onlineTab){
                    val visible=online.filter{(it.label+" "+it.provider).contains(query,true)}
                    items(visible.take(120)){entry->
                        TextButton(onClick={
                            working=true;message="Загрузка "+entry.label
                            scope.launch{
                                try{val c=withContext(Dispatchers.IO){OnlineFr.download(entry)};selected(c)}
                                catch(e:CancellationException){throw e}catch(e:Exception){message=(e.message?:"Ошибка скачивания")+(if(entry.provider.startsWith("Crinacle")&&!entry.autoEqCsv)". Выбери Crinacle · 711 · AutoEq архив." else if(entry.provider.contains("(live)"))". Доступна отдельная архивная копия HBB." else "")}finally{working=false}
                            }
                        },enabled=!working,modifier=Modifier.fillMaxWidth()){Column(Modifier.fillMaxWidth()){Text(entry.label);Text(entry.provider,style=MaterialTheme.typography.labelSmall)}}
                    }
                    if(visible.size>120)item{Text("Уточни запрос, чтобы показать остальные результаты.")}
                    if(visible.isEmpty()&&!working)item{Text("Ничего не найдено. Проверь источник или запрос.")}
                }else{
                    item{TextButton({launcher.launch(arrayOf("*/*"))},enabled=!working){Text("Импорт TXT / CSV / TSV")}}
                    item{TextButton({choose(null)},enabled=!working){Text(if(target)"Без таргета" else "Flat · без измерения")}}
                    items(local.filter{it.name.contains(query,true)}){curve->TextButton({selected(curve)},enabled=!working,modifier=Modifier.fillMaxWidth()){Column(Modifier.fillMaxWidth()){Text(curve.name);Text("${curve.points.size} точек · сохранено локально",style=MaterialTheme.typography.labelSmall)}}}
                }
            }
        }
    },confirmButton={TextButton(close,enabled=!working){Text("Закрыть")}})
}
