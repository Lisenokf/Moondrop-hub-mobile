package dev.hubmobile
import org.junit.Test
import org.junit.Assert.*
class NativePeqTest {
 @Test fun packet(){assertArrayEquals(byteArrayOf(0x4b,0x80.toByte(),9,0,0,7),NativePeq.packet(9,7).copyOf(6));try{NativePeq.packet(1);fail()}catch(_:IllegalArgumentException){}}
 @Test fun decode(){val b=NativePeq.packet(9);b[28]=0xe8.toByte();b[29]=3;b[31]=1;b[32]=0;b[33]=0xfd.toByte();b[34]=2;assertEquals(Band(2,1000,-3.0,1.0),NativePeq.band(b,0))}
 @Test fun graph(){val b=Band(2,7311,12.0,30.0);assertEquals(12.0,NativePeq.db(NativePeq.coeff(b),7311.0),1e-7);assertTrue(NativePeq.frequencies(listOf(b)).contains(7311.0));val shelf=Band(1,100,6.0,1.0);assertEquals(3.0,NativePeq.db(NativePeq.coeff(shelf),100.0),1e-7);assertFalse(NativePeq.q30Fits(Band(3,8000,6.0,.7)))}
}
