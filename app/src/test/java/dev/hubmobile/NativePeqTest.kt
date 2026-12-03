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
}
