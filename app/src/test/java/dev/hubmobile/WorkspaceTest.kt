package dev.hubmobile
import org.junit.Test
import org.junit.Assert.*
class WorkspaceTest{
 @Test fun interpolation(){
   val c=FrFormat.parse("test","Frequency, SPL\n100,60\n1000,80\n10000,70")
   assertEquals(70.0,c.at(kotlin.math.sqrt(100000.0))!!,1e-8)
   assertNull(c.at(20.0))
 }
 @Test fun textRoundTrip(){
   val raw="Preamp: -3 dB\nFilter 1: ON PK Fc 1000 Hz Gain -2.5 dB Q 1.40"
   val s=PeqTextFormat.parse(raw,-4.0)
   assertEquals(8,s.bands.size);assertEquals(-4.0,s.global,1e-9);assertEquals(-3.0,s.pre,1e-9)
   assertEquals(s,PeqTextFormat.parse(PeqTextFormat.export(s),-4.0))
 }
 @Test fun fitReducesError(){
   val points=(0..80).map{20*kotlin.math.exp(kotlin.math.ln(400.0)*it/80)}
   val a=FrCurve("flat",points.map{FrPoint(it,60.0)})
   val c=NativePeq.coeff(Band(2,1000,-6.0,1.0))
   val b=FrCurve("target",points.map{FrPoint(it,60+NativePeq.db(c,it))})
   val fit=LocalAutoEq.fit(a,b,500,-4.0)
   assertTrue(fit.after<fit.before);assertEquals(8,fit.state.bands.size);assertTrue(fit.state.pre<=0)
   assertTrue(fit.state.bands.all{NativePeq.q30Fits(it)})
 }

 @Test fun dspOriginalReference(){
   val a=FrFormat.parse("source","20 80\n500 70\n20000 90")
   val b=FrFormat.parse("target","20 10\n500 0\n20000 20")
   val r=DspFrReference(a,b,GraphNormalization(60.0,500))
   assertEquals(60.0,r.base(500.0)!!,1e-8)
   assertEquals(70.0,r.base(20.0)!!,1e-8)
   assertEquals(60.0,b.at(500.0)!!+r.targetOffset,1e-8)
   assertNull(r.base(10.0))
 }

 @Test fun siteTxtRoundTrip(){
   val raw="Filter 1: ON LSQ Fc 128 Hz Gain 2.6 dB Q 1.441\nFilter 2: ON PK Fc 358 Hz Gain -0.6 dB Q 1.289\nFilter 3: ON PK Fc 850 Hz Gain 2.6 dB Q 1.520\nFilter 4: ON PK Fc 1008 Hz Gain 1.4 dB Q 4.172\nFilter 5: ON PK Fc 1470 Hz Gain -0.9 dB Q 0.922\nFilter 6: ON PK Fc 3667 Hz Gain -1.9 dB Q 0.961\nFilter 7: ON PK Fc 5896 Hz Gain 2.3 dB Q 2.629\nFilter 8: ON PK Fc 8042 Hz Gain -0.9 dB Q 2.398\n"
   val s=PeqTextFormat.parse(raw,-4.0,-3.0)
   assertEquals(1,s.bands[0].type);assertEquals(1.441,s.bands[0].q,1e-9)
   assertEquals(-3.0,s.pre,1e-9);assertEquals(-4.0,s.global,1e-9)
   assertEquals(raw,PeqTextFormat.exportHub(s))
 }
 @Test fun siteTxtPreservesIndex(){
   val s=PeqTextFormat.parse("Filter 8: ON HSQ Fc 8000 Hz Gain -2.0 dB Q 1.000",-4.0)
   assertEquals(3,s.bands[7].type);assertEquals(0,s.bands[0].type)
   assertEquals(8,PeqTextFormat.exportHub(s).trim().lines().size)
 }

 @Test fun autoPreampCombined(){
   val flat=NativePeq.defaults().bands
   assertEquals(0.0,NativePeq.autoPreamp(flat),1e-9)
   val bands=flat.toMutableList()
   bands[0]=Band(2,1000,3.0,1.0);bands[1]=Band(2,1000,3.0,1.0)
   val p=NativePeq.autoPreamp(bands)
   assertTrue(p<=-6.0&&p>=-7.0)
   assertTrue(NativePeq.response(bands,1000.0)+p<=1e-7)
 }
 @Test fun frFooterAndRawColumn(){
   val data=(1..8).joinToString("\n"){(it*100).toString()+" 60"}
   assertEquals(8,FrFormat.parse("hbb",data+"\nMeasurement notes: test").points.size)
   try{FrFormat.parse("bad",data+"\nNotes\n900 60");fail()}catch(_:IllegalArgumentException){}
   val c=FrFormat.parseAutoEq("test","frequency,smoothed,raw,target\n100,50,60,99\n1000,50,70,99")
   assertEquals(60.0,c.at(100.0)!!,1e-9)
 }

 @Test fun autoPreampHistoryCoalesces(){
   val h=PeqHistory()
   val a=NativePeq.defaults()
   val b=a.copy(bands=a.bands.mapIndexed{i,v->if(i==0)Band(2,1000,1.0,1.0)else v},pre=-1.0)
   val c=b.copy(bands=b.bands.mapIndexed{i,v->if(i==0)v.copy(g=2.0)else v},pre=-2.0)
   h.record(a,b,1000);h.record(b,c,1100);assertEquals(a,h.undo(c))
 }

 @Test fun declarativeTargets(){
   val script="""const targets = [{type:"Reviewer",files:["Bad Guy 2022","AutoEQ","Super 22"]},{type:"Neutral",files:['Diffuse Field','../secret']}]; const unrelated=["wrong"];"""
   assertEquals(listOf("Bad Guy 2022","Super 22","Diffuse Field"),TargetCatalog.names(script))
   assertEquals(emptyList<String>(),TargetCatalog.names("const targets = false;"))
 }
 @Test fun archiveTargetColumn(){
   val c=FrFormat.parseAutoEq("target","frequency,raw,target\n100,60,99\n1000,70,88","target")
   assertEquals(99.0,c.at(100.0)!!,1e-9)
 }

 @Test fun excludesDerivedTargetPlaceholders(){
   assertFalse(TargetCatalog.allowed("AutoEQ"))
   assertFalse(TargetCatalog.allowed("PopAvg-DF (JM-1 Delta)"))
   assertFalse(TargetCatalog.allowed("∆ 5128DF"))
   assertFalse(TargetCatalog.allowed("Custom Tilt"))
   assertTrue(TargetCatalog.allowed("IEF Preference 2025"))
   assertTrue(TargetCatalog.allowed("AutoEq in-ear"))
 }

 @Test fun directTargetFileNames(){
   assertEquals(listOf("Super 22 Target","Super 22"),TargetCatalog.fileStems("Super 22"))
   assertEquals(listOf("Super 22 Target","Super 22"),TargetCatalog.fileStems("Super 22 Target.txt"))
   assertEquals(listOf("HBB"),TargetCatalog.fileStems("HBB.txt"))
 }
 @Test fun remoteEntryRequiresNumericFileCandidate(){
   try{RemoteFr("Index only","Source",emptyList());fail()}catch(_:IllegalArgumentException){}
 }

 @Test fun curvePickerPreferencesAreIndependent(){
   for(field in listOf("query","provider","online","curve","entry")){
     assertNotEquals(CurvePickerMemory.key(false,field),CurvePickerMemory.key(true,field))
   }
   val a=RemoteFr("Same model","Reviewer A",listOf("https://example.com/a.txt"))
   val b=a.copy(provider="Reviewer B")
   assertNotEquals(CurvePickerMemory.entryId(a),CurvePickerMemory.entryId(b))
   assertEquals(CurvePickerMemory.entryId(a),CurvePickerMemory.entryId(a.copy()))
 }

 @Test fun inactiveRestrictedBranchDoesNotHidePublicTargets(){
   val script="""const restricted = false; const targets = [{type:"Reviewer",files:["Super 22","HBB"]}];
   function setRestricted(){ if (restricted) { disallow_target = true; } } setRestricted();"""
   val names=TargetCatalog.names(script)
   assertEquals(listOf("Super 22","HBB"),names)
   assertEquals(names,TargetCatalog.permittedNames(script,names))
   assertEquals(emptyList<String>(),TargetCatalog.permittedNames(script.replace("restricted = false","restricted = true"),names))
   assertEquals(listOf("HBB"),TargetCatalog.permittedNames(script+"\ndisallow_target = true; allow_targets = ['HBB'];",names))
 }
 @Test fun jsonTargetMetadataAndAlternateDirectories(){
   assertEquals(listOf("HBB"),TargetCatalog.names("""{"targets":[{"files":["HBB"]}]}"""))
   assertTrue(TargetCatalog.filePaths("HBB").contains("target/HBB.txt"))
   assertTrue(TargetCatalog.filePaths("HBB").contains("targets/HBB Target.txt"))
 }
 @Test fun invalidFirstTargetResponseDoesNotHideValidFile(){
   assertEquals("numeric",OnlineFr.firstValidTarget(listOf("bad","good")){if(it=="bad")throw IllegalArgumentException("not numerical") else "numeric"})
   assertNull(OnlineFr.firstValidTarget(listOf("bad")){ _:String -> throw IllegalArgumentException("not numerical") })
 }
 @Test fun targetPickerDoesNotExposeUnverifiedCommonCurves(){
   assertTrue(OnlineFr.initialTargets(OnlineFr.commonProvider).isEmpty())
   assertTrue(OnlineFr.targetProviders.all{OnlineFr.initialTargets(it).isEmpty()})
 }

 @Test fun crossSourceSearchMatchesMultipleTerms(){
   val curve=RemoteFr("Moondrop Chu 2","Super Review",listOf("https://example.com/chu.txt"))
   assertTrue(matchesCurve(curve,"chu super"))
   assertTrue(matchesCurve(curve,"  MOONDROP   2 "))
   assertFalse(matchesCurve(curve,"chu hbb"))
   assertTrue(matchesCurve(curve,""))
 }
 @Test fun standardSquiglinkTargetsHaveSeparateSourceAndPinnedFiles(){
   assertEquals(OnlineFr.standardProvider,OnlineFr.targetProviders.first())
   assertEquals(13,OnlineFr.standardTargets.size)
   assertTrue(OnlineFr.standardTargets.all{it.target&&it.provider==OnlineFr.standardProvider.name&&it.files.single().contains("/squiglink/lab/9ff842c539b058cc726207b689c904c9efff75fd/")})
   assertTrue(OnlineFr.standardTargets.any{it.label=="Bad Guy"})
   assertFalse(OnlineFr.originalProviders.contains(OnlineFr.allPublic))
 }
}
