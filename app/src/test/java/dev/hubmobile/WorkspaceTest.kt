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
}
