package dev.hubmobile

import android.hardware.usb.*
import android.os.SystemClock
import java.io.Closeable
import java.io.IOException

/** Read-only session. Endpoint selection is the same as v0.6 MainActivity.Session. */
class NativeUsb(manager:UsbManager,d:UsbDevice,private val log:(String)->Unit):Closeable {
    class ReadTimeout(val sub:Int,val index:Int):IOException("Нет ответа: "+sub+if(sub==9)" / полоса "+(index+1)else "")
    private val conn=manager.openDevice(d)?:throw IOException("openDevice failed")
    private var iface:UsbInterface?=null
    private var input:UsbEndpoint?=null
    private var output:UsbEndpoint?=null
    init {
        try {
            val candidates=(0 until d.interfaceCount).map{d.getInterface(it)}.filter{it.interfaceClass==UsbConstants.USB_CLASS_HID&&it.alternateSetting==0}
            for(f in candidates){
                if(!conn.claimInterface(f,true))continue
                val desc=ByteArray(4096);val n=conn.controlTransfer(0x81,6,0x2200,f.id,desc,desc.size,800)
                val match=n>0&&MainActivity.hasReport(desc,n)
                log("HID IF "+f.id+": descriptor="+n+", report 4B="+match)
                if(match||(n<=0&&candidates.size==1)){iface=f;break}
                conn.releaseInterface(f)
            }
            val f=iface?:throw IOException("No matching HID interface")
            for(i in 0 until f.endpointCount){val e=f.getEndpoint(i);if(e.type==UsbConstants.USB_ENDPOINT_XFER_INT){if(e.direction==UsbConstants.USB_DIR_IN&&input==null)input=e;else if(e.direction==UsbConstants.USB_DIR_OUT&&output==null)output=e}}
            if(input==null)throw IOException("No interrupt IN endpoint")
        }catch(e:Exception){close();throw e}
    }
    private fun read(sub:Int,index:Int=0):ByteArray {
        val b=NativePeq.packet(sub,index);val out=output;val ep=input?:throw IOException("No input")
        val n=if(out!=null)conn.bulkTransfer(out,b,b.size,1200)else conn.controlTransfer(0x21,9,0x024b,iface!!.id,b,b.size,1200)
        log("TX "+MainActivity.hex(b,b.size)+" result="+n)
        if(n!=b.size)throw IOException("USB transfer "+n)
        val deadline=SystemClock.elapsedRealtime()+2500
        val buf=ByteArray(maxOf(64,ep.maxPacketSize))
        while(SystemClock.elapsedRealtime()<deadline){
            val count=conn.bulkTransfer(ep,buf,buf.size,200)
            if(count>0){val r=buf.copyOf(count);log("RX "+MainActivity.hex(r,count));if(NativePeq.matches(r,sub))return r}
        }
        throw ReadTimeout(sub,index)
    }
    fun readAll(progress:(String)->Unit):ReadResult{
        progress("Чтение прошивки…");val v=read(12);val firmware=v.drop(4).takeWhile{it!=0.toByte()}.toByteArray().toString(Charsets.UTF_8)
        val slot=NativePeq.u(read(15),4);val pre=NativePeq.gain(read(35),35);val global=NativePeq.gain(read(3),3)
        val bands=(0..7).map{progress("Фильтр "+(it+1)+" / 8");NativePeq.band(read(9,it),it)}
        return ReadResult(PeqState(bands,pre,global),firmware,slot)
    }
    override fun close(){try{iface?.let{conn.releaseInterface(it)}}finally{conn.close()}}
}
