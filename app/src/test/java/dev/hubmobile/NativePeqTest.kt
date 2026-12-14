package dev.hubmobile
import org.junit.Test
import org.junit.Assert.*
class NativePeqTest {
 @Test fun packet(){assertArrayEquals(byteArrayOf(0x4b,0x80.toByte(),9,0,0,7),NativePeq.packet(9,7).copyOf(6));try{NativePeq.packet(1);fail()}catch(_:IllegalArgumentException){}}
 @Test fun decode(){val b=NativePeq.packet(9);b[28]=0xe8.toByte();b[29]=3;b[31]=1;b[32]=0;b[33]=0xfd.toByte();b[34]=2;assertEquals(Band(2,1000,-3.0,1.0),NativePeq.band(b,0))}
 @Test fun graph(){val b=Band(2,7311,12.0,30.0);assertEquals(12.0,NativePeq.db(NativePeq.coeff(b),7311.0),1e-7);assertTrue(NativePeq.frequencies(listOf(b)).contains(7311.0));val shelf=Band(1,100,6.0,1.0);assertEquals(3.0,NativePeq.db(NativePeq.coeff(shelf),100.0),1e-7);assertFalse(NativePeq.q30Fits(Band(3,8000,6.0,.7)))}

 @Test fun markerAndDrag(){val b=listOf(Band(1,128,2.0,1.0),Band(2,128,3.0,1.0));assertEquals(4.0,NativePeq.marker(b,0),1e-7);assertEquals(4.0,NativePeq.marker(b,1),1e-7);val moved=NativePeq.dragBand(b,0,128,5.0);assertEquals(4.0,moved.g,1e-7);assertEquals(5.0,NativePeq.marker(listOf(moved,b[1]),0),1e-7)}
 @Test fun limits(){assertEquals(12.0,DeviceProfile.gainAt(0.0),1e-9);assertEquals(-18.0,DeviceProfile.gainAt(1.0),1e-9);assertEquals(.4,DeviceProfile.fraction(0.0),1e-9);assertEquals(12.0,NativePeq.safe(Band(2,1000,18.0,1.0)).g,1e-9);assertEquals(-18.0,NativePeq.safe(Band(2,1000,-30.0,1.0)).g,1e-9)}

 @Test fun relativeFader(){
   assertEquals(2.1,DeviceProfile.relativeGain(2.1,0.0,300.0),1e-9)
   assertEquals(3.1,DeviceProfile.relativeGain(2.1,-10.0,300.0),1e-9)
   assertEquals(1.1,DeviceProfile.relativeGain(2.1,10.0,300.0),1e-9)
   assertEquals(12.0,DeviceProfile.relativeGain(2.1,-300.0,300.0),1e-9)
   assertEquals(-18.0,DeviceProfile.relativeGain(2.1,300.0,300.0),1e-9)
 }
 @Test fun passFilters(){
   for(type in 4..5){val b=Band(type,1000,0.0,kotlin.math.sqrt(.5));assertTrue(type in DeviceProfile.menuTypes);assertEquals(-3.01029995664,NativePeq.db(NativePeq.coeff(b),1000.0),1e-7)}
 }

 @Test fun normalization(){val bands=listOf(Band(2,500,6.0,1.0));val n=GraphNormalization();assertEquals(62.0,n.value(PeqState(bands,0.0,-4.0),500.0),1e-8);assertEquals(56.0,n.offset(-4.0),1e-8);assertEquals(0.0,NativePeq.response(bands,500.0)-6.0,1e-8)}
 @Test fun writePackets(){val b=Band(2,1000,-3.0,1.0);val p=NativeWrite.band(2,b);assertEquals(64,p.size);assertArrayEquals(byteArrayOf(0x4b,1,9,0,0,2,0,0),p.copyOf(8));assertEquals(1000,NativePeq.u16(p,28));assertEquals(256,NativePeq.u16(p,30));assertEquals(-768,NativePeq.s16(p,32));assertEquals(2,NativePeq.u(p,34));assertEquals(7,NativePeq.u(p,36));assertArrayEquals(byteArrayOf(0x4b,1,10,2,0,-1,-1,-1),NativeWrite.activate(2).copyOf(8));assertEquals(-768,NativePeq.s16(NativeWrite.gain(35,-3.0),4));assertEquals(1,NativePeq.u(NativeWrite.flash(true),2));assertEquals(4,NativePeq.u(NativeWrite.flash(false),2))}
 @Test fun writePlan(){val old=NativePeq.defaults();assertFalse(NativeWrite.plan(old,old).changed);val wanted=old.copy(bands=old.bands.mapIndexed{i,b->if(i==2)Band(2,1000,2.0,1.0)else b},pre=-3.0);val plan=NativeWrite.plan(old,wanted);assertEquals(listOf(2),plan.bands.map{it.first});assertTrue(plan.eqChanged);assertNull(plan.global);val raw=List(8){i->if(i==2)plan.bands.single().second else ByteArray(64)};NativeWrite.verify(plan,ReadResult(plan.expected,"0.7",7,raw));try{NativeWrite.verify(plan,ReadResult(plan.expected,"0.7",7,List(8){ByteArray(64)}));fail()}catch(_:IllegalArgumentException){}}
 @Test fun rejectsOverflow(){try{NativeWrite.band(0,Band(3,8000,6.0,.7));fail()}catch(_:IllegalArgumentException){}}

 @Test fun globalInteger(){assertEquals(-1024,NativePeq.s16(NativeWrite.gain(3,-4.0),4));try{NativeWrite.gain(3,-4.5);fail()}catch(_:IllegalArgumentException){}}
 @Test fun undoRedo(){val h=PeqHistory();val a=NativePeq.defaults();val b=a.copy(global=-1.0);val c=a.copy(global=-2.0);h.record(a,b,1000);h.record(b,c,1100);assertEquals(a,h.undo(c));assertEquals(c,h.redo(a));h.record(c,b,2000);assertFalse(h.canRedo);assertEquals(c,h.undo(b))}

 @Test fun miniLimits(){
   assertEquals(-4608,NativePeq.s16(NativeWrite.gain(3,-18.0),4))
   assertEquals(0,NativePeq.s16(NativeWrite.gain(3,0.0),4))
   for(v in listOf(-19.0,1.0,-4.5)){try{NativeWrite.gain(3,v);fail()}catch(_:IllegalArgumentException){}}
   assertEquals(.1,NativePeq.safe(Band(2,1000,1.0,.05)).q,1e-9)
   assertEquals(10.0,NativePeq.safe(Band(2,1000,1.0,30.0)).q,1e-9)
   for(q in listOf(.09,10.01)){try{NativeWrite.band(0,Band(2,1000,1.0,q));fail()}catch(_:IllegalArgumentException){}}
 }
 @Test fun readMatchAndFlashGuard(){
   val read=NativePeq.packet(9,3)
   assertTrue(NativePeq.matchesRead(read,9,3))
   assertFalse(NativePeq.matchesRead(read,9,2))
   assertFalse(NativePeq.matchesRead(read.copyOf(20),9,3))
   for(eq in listOf(true,false)){assertFalse(NativeWrite.allowedCommand(NativeWrite.flash(eq),false));assertTrue(NativeWrite.allowedCommand(NativeWrite.flash(eq),true))}
   assertTrue(NativeWrite.allowedCommand(NativeWrite.activate(0),false))
   val old=NativePeq.defaults()
   val g=NativeWrite.plan(old,old.copy(global=-4.0))
   val b=NativeWrite.plan(old,old.copy(bands=old.bands.mapIndexed{i,v->if(i==1)Band(2,1000,1.0,1.0)else v}))
   val sections=NativeWrite.FlashSections().plus(g)
   assertFalse(sections.eq);assertTrue(sections.offset)
   assertTrue(sections.plus(b).eq);assertTrue(sections.plus(b).offset)
 }

 @Test fun autoApplyGate(){
   val gate=AutoApplyGate()
   assertNull(gate.ticket())
   gate.enable();val old=gate.ticket()!!
   assertTrue(gate.valid(old))
   gate.disable();assertFalse(gate.valid(old));assertNull(gate.ticket())
   gate.enable();val fresh=gate.ticket()!!
   assertFalse(gate.valid(old));assertTrue(gate.valid(fresh))
 }

 @Test fun dockIndicatorGeometry(){
   val a=DockIndicatorGeometry.bounds(400f,4f,4,0f,0)
   val b=DockIndicatorGeometry.bounds(400f,4f,4,3f,3)
   assertEquals(0f,a.left,0.001f);assertEquals(97f,a.width,0.001f)
   assertEquals(303f,b.left,0.001f);assertEquals(97f,b.width,0.001f)
   val moving=DockIndicatorGeometry.bounds(400f,4f,4,1.5f,3)
   assertTrue(moving.width>a.width);assertEquals(200f,moving.left+moving.width/2,0.001f)
   val edge=DockIndicatorGeometry.bounds(400f,4f,4,3.2f,3)
   assertEquals(400f,edge.left+edge.width,0.001f)
   val rtl=DockIndicatorGeometry.bounds(400f,4f,4,0f,0,true)
   assertEquals(b.left,rtl.left,0.001f)
 }

 @Test fun dockHighlightFollowsPosition(){
   assertEquals(1f,DockIndicatorGeometry.highlight(2f,2,4),.001f)
   assertEquals(0f,DockIndicatorGeometry.highlight(2f,3,4),.001f)
   assertEquals(.5f,DockIndicatorGeometry.highlight(1.5f,1,4),.001f)
   assertEquals(.5f,DockIndicatorGeometry.highlight(1.5f,2,4),.001f)
   assertEquals(0f,DockIndicatorGeometry.highlight(1.5f,3,4),.001f)
   assertEquals(1f,DockIndicatorGeometry.highlight(3.2f,3,4),.001f)
 }

 @Test fun equivalentShelfCompensation(){
   val shelf=Band(3,8047,1075.0/256,614.0/256)
   assertFalse(NativeWrite.canEncode(shelf))
   val wanted=NativePeq.defaults().let{it.copy(bands=it.bands.mapIndexed{i,v->if(i==7)shelf else v},pre=-5.0)}
   val result=NativeWrite.compensateShelves(wanted)!!
   assertEquals(listOf(7),result.changed)
   assertEquals(1,result.state.bands[7].type)
   assertEquals(-shelf.g,result.state.bands[7].g,1e-12)
   assertEquals(wanted.pre+shelf.g,result.state.pre,1e-12)
   for(f in listOf(20.0,100.0,1000.0,8047.0,16000.0,20000.0,48000.0)){
     assertEquals(NativePeq.response(wanted.bands,f)+wanted.pre,NativePeq.response(result.state.bands,f)+result.state.pre,1e-6)
   }
   assertTrue(NativeWrite.plan(NativePeq.defaults(),result.state).changed)
   assertNull(NativeWrite.compensateShelves(wanted.copy(pre=0.0)))
   val nearest=NativeWrite.nearestGain(shelf)!!
   assertTrue(nearest<shelf.g)
   assertTrue(NativeWrite.canEncode(shelf.copy(g=nearest)))
   assertFalse(NativeWrite.canEncode(shelf.copy(g=nearest+0.1)))
 }
 @Test fun readbackMismatchIdentifiesBandAndRejectsChangedBytes(){
   val old=NativePeq.defaults()
   val wanted=old.copy(bands=old.bands.mapIndexed{i,v->if(i==7)Band(3,8042,.5,2.4)else v})
   val plan=NativeWrite.plan(old,wanted)
   val raw=List(8){i->if(i==7)plan.bands.single().second else ByteArray(64)}
   val valid=ReadResult(plan.expected,"0.7",7,raw)
   NativeWrite.verify(plan,valid)
   val stale=valid.copy(state=old)
   try{NativeWrite.verify(plan,stale);fail()}catch(e:NativeWrite.VerificationMismatch){assertTrue(e.message!!.contains("8"))}
   val corrupted=valid.copy(rawBands=raw.mapIndexed{i,bytes->bytes.copyOf().apply{if(i==7)this[8]=(this[8].toInt() xor 1).toByte()}})
   try{NativeWrite.verify(plan,corrupted);fail()}catch(e:NativeWrite.VerificationMismatch){assertTrue(e.message!!.contains("8"))}
   try{NativeWrite.verifySnapshot(valid,corrupted);fail()}catch(e:NativeWrite.VerificationMismatch){assertTrue(e.message!!.contains("8"))}
 }
}
