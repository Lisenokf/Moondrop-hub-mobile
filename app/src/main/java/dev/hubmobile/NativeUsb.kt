package dev.hubmobile

import android.hardware.usb.*
import android.os.SystemClock
import java.io.Closeable
import java.io.IOException

/** Scoped HID session. Writes require explicit opt-in and typed packets. */
class NativeUsb(manager:UsbManager,d:UsbDevice,private val log:(String)->Unit,private val writeAllowed:Boolean=false,private val guard:()->Boolean={true}):Closeable {
    class ReadTimeout(val sub:Int,val index:Int):IOException("Нет ответа: "+sub+if(sub==9)" / полоса "+(index+1)else "")
    init {require(d.vendorId==DeviceProfile.VID&&d.productId==DeviceProfile.PID)}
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
                if(match||(!writeAllowed&&n<=0&&candidates.size==1)){iface=f;break}
                conn.releaseInterface(f)
            }
            val f=iface?:throw IOException("No matching HID interface")
            for(i in 0 until f.endpointCount){val e=f.getEndpoint(i);if(e.type==UsbConstants.USB_ENDPOINT_XFER_INT){if(e.direction==UsbConstants.USB_DIR_IN&&input==null)input=e;else if(e.direction==UsbConstants.USB_DIR_OUT&&output==null)output=e}}
            if(input==null)throw IOException("No interrupt IN endpoint")
        }catch(e:Exception){close();throw e}
    }
    private fun send(b:ByteArray){
        if(!guard())throw IOException("USB-сессия остановлена")
        if(NativePeq.u(b,1)==1)require(writeAllowed&&NativePeq.u(b,2) in listOf(1,3,4,9,10,35))
        val out=output
        val n=if(out!=null)conn.bulkTransfer(out,b,b.size,1200)else conn.controlTransfer(0x21,9,0x024b,iface!!.id,b,b.size,1200)
        log("TX "+MainActivity.hex(b,b.size)+" result="+n)
        if(n!=b.size)throw IOException("USB transfer "+n)
    }
    private fun read(sub:Int,index:Int=0):ByteArray {
        send(NativePeq.packet(sub,index));val ep=input?:throw IOException("No input")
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
        val raw=(0..7).map{progress("Фильтр "+(it+1)+" / 8");read(9,it)}
        val bands=raw.mapIndexed{i,b->NativePeq.band(b,i)}
        return ReadResult(PeqState(bands,pre,global),firmware,slot,raw)
    }
    fun apply(plan:NativeWrite.Plan,old:PeqState,progress:(String)->Unit){
        require(writeAllowed)
        // Attenuate first, then filters, then any gain increases. No flash here.
        val gains=listOfNotNull(plan.pre?.let{it to old.pre},plan.global?.let{it to old.global})
        fun decreasing(b:Pair<ByteArray,Double>)=NativePeq.s16(b.first,4)/256.0<=b.second
        for((b,_) in gains.filter{decreasing(it)}){send(b);SystemClock.sleep(60)}
        for((i,b) in plan.bands){progress("Запись полосы "+(i+1)+" / 8");send(b);SystemClock.sleep(40);send(NativeWrite.activate(i));SystemClock.sleep(70)}
        for((b,_) in gains.filter{!decreasing(it)}){send(b);SystemClock.sleep(60)}
    }
    fun persist(plan:NativeWrite.Plan){
        require(writeAllowed&&plan.changed)
        // Explicit save persists the entire verified state, including prior volatile applies.
        send(NativeWrite.flash(true));SystemClock.sleep(400)
        send(NativeWrite.flash(false));SystemClock.sleep(400)
    }
    override fun close(){try{iface?.let{conn.releaseInterface(it)}}finally{conn.close()}}
}
