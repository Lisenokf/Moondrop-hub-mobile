package dev.hubmobile

import android.content.SharedPreferences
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
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.net.HttpURLConnection
import java.net.URL
import java.io.ByteArrayOutputStream
import kotlin.math.*

internal data class RemoteFr(val label:String,val provider:String,val files:List<String>,val target:Boolean=false,val autoEqCsv:Boolean=false){ init { require(files.isNotEmpty()) } }
internal object OnlineFr {
    private const val superBase="https://squig.link/data/"
    const val crinaclePage="https://graph.hangout.audio/iem/711/"
    data class Provider(val name:String,val bases:List<String>,val indexKey:String?=null)
    private val catalogProviders=listOf(
        Provider("Super* Review · Squiglink",listOf(superBase)),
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
        Provider("RTINGS · B&K 5128 IEM",emptyList(),"Rtings/Bruel & Kjaer 5128 in-ear"),
        Provider("RTINGS · B&K 5128 over-ear",emptyList(),"Rtings/Bruel & Kjaer 5128 over-ear"),
        Provider("RTINGS · HMS II.3 over-ear",emptyList(),"Rtings/HMS II.3 over-ear"),
        Provider("RikudouGoku · AutoEq",emptyList(),"RikudouGoku/in-ear"),
        Provider("Hi End Portable · AutoEq",emptyList(),"Hi End Portable/in-ear"),
        Provider("Regan Cipher · AutoEq",emptyList(),"Regan Cipher/in-ear")
    )
    val allPublic=Provider("Все публичные измерения",emptyList(),"all-public")
    val providers=listOf(allPublic)+catalogProviders.filterNot{it.name in listOf("Super* Review · AutoEq IEM","RikudouGoku · AutoEq","Hi End Portable · AutoEq","Regan Cipher · AutoEq")}
    private val liveCrinacle=Provider("Crinacle · 711",listOf(crinaclePage+"data/"))
    private val liveCrinacle5128=Provider("Crinacle · B&K 5128",listOf("https://graph.hangout.audio/iem/5128/data/"))
    private val moreTargetSources=listOf(Provider("Earphones Archive · 5128",listOf("https://earphonesarchive.squig.link/data/")),Provider("Rollo · 711",listOf("https://therollo9.squig.link/data/")),Provider("AudioAmigo · Squiglink",listOf("https://audioamigo.squig.link/data/")))
    private val hosts=(catalogProviders+listOf(liveCrinacle,liveCrinacle5128)+moreTargetSources).flatMap{it.bases}.map{URL(it).host}.toSet()+ "raw.githubusercontent.com"
    private const val autoBase="https://raw.githubusercontent.com/jaakkopasanen/AutoEq/7ae0f56d53074872b028649617a22bbb4232feb7/targets/"
    fun segment(s:String):String=Uri.encode(s)
    private val superProvider=catalogProviders.first()
    val seed=listOf(RemoteFr("Moondrop Chu 2","Super* Review · Squiglink",listOf(superBase+"Moondrop%20Chu%202%20L.txt",superBase+"Moondrop%20Chu%202%20R.txt")))
    private val targetNames=listOf(
        "AutoEq in-ear",
        "Diffuse field 5128 -1dB per octave",
        "Diffuse field 5128",
        "Diffuse field GRAS KEMAR",
        "Diffuse field ISO 11904-1",
        "HMS II.3 AutoEq in-ear",
        "HMS II.3 Harman in-ear 2019 without bass",
        "HMS II.3 Harman over-ear 2018 without bass",
        "Harman in-ear 2016 without bass",
        "Harman in-ear 2016",
        "Harman in-ear 2017-1 without bass",
        "Harman in-ear 2017-1",
        "Harman in-ear 2017-2 without bass",
        "Harman in-ear 2017-2",
        "Harman in-ear 2019 without bass",
        "Harman in-ear 2019",
        "Harman loudspeaker in-room flat 2013",
        "Harman over-ear 2013 without bass",
        "Harman over-ear 2013",
        "Harman over-ear 2015 without bass",
        "Harman over-ear 2015",
        "Harman over-ear 2018 without bass",
        "Harman over-ear 2018",
        "Headphone.com Legacy AutoEq in-ear",
        "Headphone.com Legacy Harman in-ear 2019 without bass",
        "Headphone.com Legacy Harman in-ear 2019",
        "Headphone.com Legacy Harman over-ear 2018 without bass",
        "Headphone.com Legacy Harman over-ear 2018",
        "Headphone.com Legacy SBAF-Serious",
        "Headphone.com Legacy original",
        "Innerfidelity 2016",
        "Innerfidelity 2017",
        "Innerfidelity AutoEq in-ear",
        "Innerfidelity Harman in-ear 2019 without bass",
        "Innerfidelity Harman in-ear 2019",
        "Innerfidelity Harman over-ear 2018 without bass",
        "Innerfidelity Harman over-ear 2018",
        "Innerfidelity SBAF Serious",
        "JM-1 with Harman filters",
        "JM-1 with Harman treble filter",
        "LMG 5128 0.6 without bass",
        "LMG 5128 0.6",
        "Rtings AutoEq in-ear",
        "Rtings Harman in-ear 2019 without bass",
        "Rtings Harman in-ear 2019",
        "Rtings Harman over-ear 2018 without bass",
        "Rtings Harman over-ear 2018",
        "Rtings SBAF-Serious",
        "Rtings in-ear origianl with bass",
        "Rtings orginal average",
        "Rtings original with bass",
        "Rtings original",
        "crinacle EARS + 711 Harman over-ear 2018 without bass",
        "crinacle EARS + 711 Harman over-ear 2018",
        "oratory1990 in-ear without bass",
        "oratory1990 in-ear",
        "oratory1990 optimum hifi over-ear"
    )
    val targets:List<RemoteFr> get()=targetNames.map{RemoteFr(it,"AutoEq · опубликованный таргет",listOf(autoBase+segment(it)+".csv"),true)}
    val commonProvider=Provider("Все опубликованные таргеты / AutoEq",emptyList())
    val targetProviders get()=listOf(commonProvider,liveCrinacle,liveCrinacle5128)+providers.filter{it!=allPublic&&it.bases.isNotEmpty()}+moreTargetSources
    private fun liveTarget(name:String,p:Provider):RemoteFr{
        val label=name.removeSuffix(".txt").removeSuffix(" Target")
        val files=TargetCatalog.fileStems(name).flatMap{stem->
            val file=segment(stem+".txt")
            p.bases.flatMap{base->listOf(base+file,base+"targets/"+file)}
        }.distinct()
        return RemoteFr(label,p.name,files,true)
    }
    private fun knownNames(p:Provider):List<String> = when {
        p==liveCrinacle -> listOf("IEF Neutral 2020","IEF Neutral 2023","IEF Preference 2025","Harman IE 2019 v2","Harman IE 2019","Harman IE 2017","Harman IE 2016","Diffuse Field","Etymotic","Free Field","Innerfidelity ID","Rtings")
        p==liveCrinacle5128 -> listOf("PopAvg-DF (JM-1)","PopAvg-DF (Headphones.com)","IEF Preference 2025 (B&K 5128)","Harman 2025 MoA Average","Harman IE 2019 (B&K 5128)","SoundGuys","LMG 0.6")
        p.name.startsWith("Hawaii") -> listOf("Bad Guy 2022","Crinacle 2023 Adjusted","Super 2022 Adjusted","Bad Guy","IEF Comp","HBB","MRS","IEF","Timmy","Antdroid","RikudouGoku","Diffuse Field","Etymotic","Free Field","Precog","Redeyes")
        p.name.startsWith("Super*") -> listOf("Super 22","Harman IE 2019")
        p.name.startsWith("Precog") -> listOf("Antdroid","Banbeu","HBB","MRS","Nymz","Precog","RikudouGoku","Tork V5","Harman 2019 IEM","IEF Neutral")
        p.name.startsWith("Timmy") -> listOf("IEF 2023","IEF 2020","Harman IE 2019")
        p.name.startsWith("Avishai") -> listOf("Harman IE 2019v2","Harman IE 2017v2","Rtings","Sonarworks","IEF Neutral 2023","Etymotic","HBB","Super Review 22","Timmy")
        p.name.startsWith("Regan") -> listOf("Harman 2019 IE v2","Harman 2018 OE","Diffuse Field","Etymotic","Free Field","Innerfidelity ID","Rtings","Sonarworks","Antdroid","Bad Guy","Banbeucmas","Crinacle","Precogvision","Super Review")
        p.name.startsWith("Hi End") -> listOf("Harman","Diffuse Field","Etymotic","Free Field","Innerfidelity ID","Rtings","Sonarworks","Antdroid","Bad Guy","Banbeucmas","Crinacle","Precogvision","Super Review")
        p.name.startsWith("Rollo") -> listOf("IEF Neutral 2023","IEF Preference 2025","IEF Neutral","Antdroid","HBB","Banbeucmas","Precogvision","Super 22","Timmy","VSG","Harman IE 2016","Harman IE 2017v1","Harman IE 2017v2","Harman IE 2019v2","USound1V1","USound1V1 Flat Bass","Tork V5","RTings","Sonarworks","VDSF")
        p.name.startsWith("Earphones Archive") -> listOf("5128 DF","JM-1 (5128)","Headphones.com IEM DF","Harman 2025 MoA Average")
        p.name.startsWith("AudioAmigo") -> listOf("JM-1","Audio Amigo 2025 v02","Harman")
        p.name.startsWith("Bedrock") -> listOf("Harman")
        else -> emptyList()
    }
    // Preserve the actual target provider. Compatibility suggestions are not the
    // selected reviewer's own target, and are not guarantees of rig equivalence.
    fun publishedFor(p:Provider):List<RemoteFr>{
        if(p==commonProvider)return targets
        val name=p.name
        val key=p.indexKey.orEmpty()
        return targets.filter{entry->
            val label=entry.label
            when{
                name.startsWith("Oratory") -> label.startsWith("oratory1990",true)||(if(key.endsWith("over-ear"))label.startsWith("Harman over-ear")else label.startsWith("Harman in-ear")||label=="AutoEq in-ear")
                name.startsWith("RTINGS") -> label.startsWith("Rtings",true)||(if(key.contains("5128"))label.contains("5128")||label.startsWith("JM-1")else label.startsWith("HMS II.3"))
                key.contains("5128")||p==liveCrinacle5128||name.startsWith("Earphones Archive") -> label.contains("5128")||label.startsWith("JM-1")
                key.endsWith("over-ear") -> label.startsWith("Harman over-ear")||label.contains("GRAS KEMAR")
                else -> label.startsWith("Harman in-ear")||label=="AutoEq in-ear"||label.startsWith("oratory1990 in-ear")
            }
        }
    }
    fun initialTargets(p:Provider):List<RemoteFr> = publishedFor(p)
    data class TargetResult(val entries:List<RemoteFr>,val notice:String)
    /** A live target is listed only after its numeric data parse successfully. */
    suspend fun verified(entries:List<RemoteFr>):List<RemoteFr> = coroutineScope {
        entries.chunked(6).flatMap{batch->
            batch.map{entry->async(Dispatchers.IO){
                try{download(entry);entry}catch(e:CancellationException){throw e}catch(_:Exception){null}
            }}.awaitAll().filterNotNull()
        }
    }
    suspend fun targetCatalog(p:Provider):TargetResult{
        if(p==commonProvider){
            val extra=verified(listOf(liveTarget("Super 22",superProvider),liveTarget("HBB",catalogProviders.first{it.name.startsWith("Hawaii")})))
            return TargetResult(targets+extra,"Опубликованные числовые кривые; учитывай измерительный стенд.")
        }
        if(p.bases.isEmpty())return TargetResult(initialTargets(p),"Опубликованные числовые кривые AutoEq; учитывай измерительный стенд.")
        val found=mutableListOf<String>();var restricted=false
        for(root in p.bases.map{it.removeSuffix("data/")}.distinct()){
            for(config in listOf(root+"config.js",root+"assets/js/config.js")){
                try{
                    val script=get(config)
                    if(Regex("""(?i)\bdisallow_target\s*=\s*true\b""").containsMatchIn(script)){restricted=true;break}
                    found.addAll(TargetCatalog.names(script))
                    if(found.isNotEmpty())break
                }catch(_:Exception){/* metadata failure is independent of the target files */}
            }
            if(restricted||found.isNotEmpty())break
        }
        val candidates=if(restricted)emptyList() else (found+knownNames(p)).distinct().filter{TargetCatalog.allowed(it.removeSuffix(".txt").removeSuffix(" Target"))}.map{liveTarget(it,p)}.distinctBy{it.files}
        val direct=verified(candidates)
        val published=publishedFor(p)
        return TargetResult(direct+published,"Таргеты с проверенной прямой загрузкой: "+direct.size+"; опубликованные AutoEq: "+published.size)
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
    suspend fun catalog(provider:Provider,localIndex:String?=null):List<RemoteFr> {
        if(provider==allPublic)return coroutineScope {
            val indexed=catalogProviders.filter{it.indexKey!=null}.flatMap{catalog(it,localIndex)}
            val live=catalogProviders.filter{it.bases.isNotEmpty()}.chunked(4).flatMap{batch->
                batch.map{p->async(Dispatchers.IO){try{catalog(p,localIndex)}catch(e:CancellationException){throw e}catch(_:Exception){emptyList<RemoteFr>()}}}.awaitAll().flatten()
            }
            (indexed+live).distinctBy{it.files}.sortedBy{it.label.lowercase()}
        }
        provider.indexKey?.let{key->
            val names=JSONObject(requireNotNull(localIndex)).getJSONArray(key)
            val base="https://raw.githubusercontent.com/jaakkopasanen/AutoEq/7ae0f56d53074872b028649617a22bbb4232feb7/results/"+key.split("/").joinToString("/"){segment(it)}+"/"
            return (0 until names.length()).map{i->val name=names.getString(i);RemoteFr(name,provider.name,listOf(base+segment(name)+"/"+segment(name)+".csv"),autoEqCsv=true)}
        }
        var last:Exception?=null
        for(base in provider.bases){try{return parseCatalog(get(base+"phone_book.json"),provider,base)}catch(e:AccessDenied){last=e;break}catch(e:Exception){last=e}}
        // Independent, publicly published CSVs by the same reviewer are not the live source.
        // Keep attribution and do not retry an access-restricted site through alternate endpoints.
        val key=when{
            provider==superProvider->"Super Review/in-ear"
            provider.name.startsWith("RikudouGoku")->"RikudouGoku/in-ear"
            provider.name.startsWith("Regan Cipher")->"Regan Cipher/in-ear"
            provider.name.startsWith("Hi End Portable")->"Hi End Portable/in-ear"
            else->null
        }
        if(localIndex!=null&&key!=null){val fallback=catalogProviders.firstOrNull{it.indexKey==key};if(fallback!=null)return catalog(fallback,localIndex)}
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
        return ((if(provider==superProvider)seed else emptyList())+out).distinctBy{it.files.take(2)}.sortedBy{it.label.lowercase()}
    }
    fun download(entry:RemoteFr):FrCurve {
        require(entry.files.isNotEmpty()){"Нет числового файла"}
        if(entry.autoEqCsv)return FrFormat.parseAutoEq((entry.label+" · "+entry.provider).take(120),get(entry.files.single()),"raw")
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

internal object CurvePickerMemory {
    fun key(target:Boolean,field:String)="curve_picker_"+(if(target)"target_" else "original_")+field
    fun entryId(entry:RemoteFr)=listOf(entry.provider,entry.label,*entry.files.toTypedArray()).joinToString("\n")
}

@Composable internal fun CurvePicker(prefs:SharedPreferences,target:Boolean,current:FrCurve?,choose:(FrCurve?)->Unit,close:()->Unit){
    val ctx=LocalContext.current;val scope=rememberCoroutineScope()
    var local by remember(target){mutableStateOf((listOfNotNull(current)+library(prefs,target)).distinctBy{it.name})}
    val availableProviders=if(target)OnlineFr.targetProviders else OnlineFr.providers
    fun key(field:String)=CurvePickerMemory.key(target,field)
    var provider by remember(target){
        val saved=prefs.getString(key("provider"),null)
        mutableStateOf(availableProviders.firstOrNull{it.name==saved}?:availableProviders.first())
    }
    var providerMenu by remember{mutableStateOf(false)}
    var online by remember(target){mutableStateOf(if(target)OnlineFr.initialTargets(provider) else emptyList())}
    var query by remember(target){mutableStateOf(prefs.getString(key("query"),"").orEmpty())}
    var verifiedLive by remember{mutableStateOf(emptyList<RemoteFr>())}
    var checkingLive by remember{mutableStateOf(false)}
    var working by remember{mutableStateOf(false)}
    var message by remember{mutableStateOf("")}
    var onlineTab by remember(target){mutableStateOf(prefs.getBoolean(key("online"),false))}
    val lastEntry=remember(target,current?.name){
        if(current!=null&&prefs.getString(key("curve"),null)==current.name)prefs.getString(key("entry"),null) else null
    }
    fun setTab(value:Boolean){
        onlineTab=value;prefs.edit().putBoolean(key("online"),value).apply()
    }
    var catalogAttempted by remember{mutableStateOf(false)}
    fun refresh(){
        if(working)return
        catalogAttempted=true;working=true;message="Загрузка каталога…"
        scope.launch{
            try{
                if(target){
                    val result=withContext(Dispatchers.IO){OnlineFr.targetCatalog(provider)}
                    online=result.entries;message=result.notice
                }else{
                    online=withContext(Dispatchers.IO){val index=ctx.assets.open("fr_provider_index.json").bufferedReader().use{it.readText()};OnlineFr.catalog(provider,index)}
                    message="Опубликованные CSV и доступные каталоги. Прямые TXT проверяются перед показом."
                }
            }
            catch(e:CancellationException){throw e}catch(e:Exception){message="Каталог недоступен: "+(e.message?:"ошибка сети")+". Попробуй другой источник."}finally{working=false}
        }
    }
    LaunchedEffect(onlineTab,target,provider){if(onlineTab&&!catalogAttempted)refresh()}
    LaunchedEffect(onlineTab,target,provider,online,query){
        verifiedLive=emptyList()
        if(onlineTab&&!target){
            val candidates=online.filter{!it.autoEqCsv&&(it.label+" "+it.provider).contains(query,true)}.take(120)
            checkingLive=candidates.isNotEmpty()
            try{for(batch in candidates.chunked(6)){verifiedLive=verifiedLive+OnlineFr.verified(batch)}}finally{checkingLive=false}
        }else checkingLive=false
    }
    fun selected(c:FrCurve,entry:RemoteFr?=null){
        putLibrary(prefs,target,c)
        prefs.edit().putString(key("curve"),c.name).putString(key("entry"),entry?.let{CurvePickerMemory.entryId(it)}).apply()
        choose(c)
    }
    fun clearSelection(){
        prefs.edit().remove(key("curve")).remove(key("entry")).apply()
        choose(null)
    }
    val launcher=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null){working=true;scope.launch{
            try{val curve=withContext(Dispatchers.IO){val (name,raw)=ctx.readLocal(uri);FrFormat.parse(name,raw)};selected(curve)}
            catch(e:CancellationException){throw e}catch(e:Exception){message=e.message?:"Ошибка импорта"}finally{working=false}
        }}
    }
    AlertDialog(onDismissRequest={if(!working)close()},title={Text(if(target)"Target FR" else "Original FR")},text={
        Column(verticalArrangement=Arrangement.spacedBy(7.dp)){
            Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                FilterChip(!onlineTab,{setTab(false)},label={Text("Локальные")},enabled=!working)
                FilterChip(onlineTab,{setTab(true)},label={Text("Онлайн")},enabled=!working)
            }
            OutlinedTextField(query,{query=it;prefs.edit().putString(key("query"),it).apply()},singleLine=true,label={Text("Поиск")},modifier=Modifier.fillMaxWidth(),enabled=!working)
            if(onlineTab){
                Box{
                    OutlinedButton({providerMenu=true},enabled=!working,modifier=Modifier.fillMaxWidth()){Text(provider.name+" ▾")}
                    DropdownMenu(providerMenu,{providerMenu=false}){
                        availableProviders.forEach{p->DropdownMenuItem(text={Text((if(p==provider)"✓ " else "")+p.name)},onClick={
                            providerMenu=false
                            if(provider!=p){provider=p;prefs.edit().putString(key("provider"),p.name).apply();online=if(target)OnlineFr.initialTargets(p)else emptyList();catalogAttempted=false;message=""}
                        })}
                    }
                }
                OutlinedButton({refresh()},enabled=!working){Text("Обновить каталог")}
            }
            if(onlineTab&&target)Text("Только числовые таргеты с прямой загрузкой. Учитывай измерительный стенд.",style=MaterialTheme.typography.labelSmall)
            if(working||checkingLive)LinearProgressIndicator(Modifier.fillMaxWidth())
            if(message.isNotEmpty())Text(message,style=MaterialTheme.typography.labelSmall)
            LazyColumn(Modifier.fillMaxWidth().heightIn(max=300.dp)){
                if(onlineTab){
                    val matching=online.filter{(it.label+" "+it.provider).contains(query,true)}
                    val visible=if(target)matching else (matching.filter{it.autoEqCsv}+verifiedLive.filter{it in matching}).sortedBy{it.label.lowercase()}
                    items(visible.take(120)){entry->
                        TextButton(onClick={
                            working=true;message="Загрузка "+entry.label
                            scope.launch{
                                try{val c=withContext(Dispatchers.IO){OnlineFr.download(entry)};selected(c,entry)}
                                catch(e:CancellationException){throw e}catch(e:Exception){message=e.message?:"Ошибка скачивания"}finally{working=false}
                            }
                        },enabled=!working,modifier=Modifier.fillMaxWidth()){Column(Modifier.fillMaxWidth()){Text((if(lastEntry==CurvePickerMemory.entryId(entry))"✓ " else "")+entry.label);Text(entry.provider,style=MaterialTheme.typography.labelSmall)}}
                    }
                    if(matching.size>120)item{Text("Уточни запрос, чтобы показать остальные результаты.")}
                    if(visible.isEmpty()&&!working&&!checkingLive)item{Text("Ничего не найдено. Проверь источник или запрос.")}
                }else{
                    item{TextButton({launcher.launch(arrayOf("*/*"))},enabled=!working){Text("Импорт TXT / CSV / TSV")}}
                    item{TextButton({clearSelection()},enabled=!working){Text((if(current==null)"✓ " else "")+(if(target)"Без таргета" else "Flat · без измерения"))}}
                    items(local.filter{it.name.contains(query,true)}){curve->TextButton({selected(curve)},enabled=!working,modifier=Modifier.fillMaxWidth()){Column(Modifier.fillMaxWidth()){Text((if(current?.name==curve.name)"✓ " else "")+curve.name);Text("${curve.points.size} точек · сохранено локально",style=MaterialTheme.typography.labelSmall)}}}
                }
            }
        }
    },confirmButton={TextButton(close,enabled=!working){Text("Закрыть")}})
}
