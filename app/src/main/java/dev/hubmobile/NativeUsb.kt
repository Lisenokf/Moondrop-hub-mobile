package dev.hubmobile

import android.hardware.usb.*
import android.os.SystemClock
import java.io.Closeable
import java.io.IOException

/** Scoped HID session. Writes require explicit opt-in and typed packets. */
class NativeUsb(manager:UsbManager,d:UsbDevice,private val log:(String)->Unit,private val writeAllowed:Boolean=false,private val guard:()->Boolean={true},private val flashAllowed:Boolean=false):Closeable {
    private class TransferError(val count:Int):IOException("USB transfer "+count)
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
        if(NativePeq.u(b,1)==1)require(writeAllowed&&NativeWrite.allowedCommand(b,flashAllowed)){"Недопустимая команда записи"}
        val out=output
        val n=if(out!=null)conn.bulkTransfer(out,b,b.size,1200)else conn.controlTransfer(0x21,9,0x024b,iface!!.id,b,b.size,1200)
        log("TX "+MainActivity.hex(b,b.size)+" result="+n)
        if(n!=b.size)throw TransferError(n)
    }
    private fun read(sub:Int,index:Int=0):ByteArray {
        val ep=input?:throw IOException("No input")
        val buf=ByteArray(maxOf(64,ep.maxPacketSize))
        // Retry only idempotent reads. Never replay a write or a flash command.
        for(attempt in 1..3){
            if(!guard())throw IOException("USB-сессия остановлена")
            if(attempt>1){log("Read retry "+attempt+" sub="+sub+" index="+index);SystemClock.sleep(250L*attempt);drainInput()}
            try{send(NativePeq.packet(sub,index))}catch(e:TransferError){log("Read TX failed: "+e.count);continue}
            val deadline=SystemClock.elapsedRealtime()+1800
            while(SystemClock.elapsedRealtime()<deadline){
                if(!guard())throw IOException("USB-сессия остановлена")
                val count=conn.bulkTransfer(ep,buf,buf.size,200)
                if(count>0){
                    val r=buf.copyOf(count);log("RX "+MainActivity.hex(r,count))
                    if(NativePeq.matchesRead(r,sub,index)){SystemClock.sleep(35);return r}
                    log("Ignored unrelated or incomplete response")
                }
            }
        }
        throw ReadTimeout(sub,index)
    }
    // The protocol has no sequence number. Discard delayed replies only before a new request.
    private fun drainInput(){
        val ep=input?:return
        val buf=ByteArray(maxOf(64,ep.maxPacketSize))
        repeat(4){
            if(!guard())throw IOException("USB-сессия остановлена")
            val count=conn.bulkTransfer(ep,buf,buf.size,40)
            if(count<=0)return
            log("Discarded delayed RX "+MainActivity.hex(buf,count))
        }
    }
    // Read only the fields involved in a live edit, plus active slot.
    // Remaining fields are the previously verified snapshot, not fresh measurements.
    fun readChanged(base:ReadResult,plan:NativeWrite.Plan,progress:(String)->Unit):ReadResult{
        val slot=NativePeq.u(read(15),4)
        if(slot!=NativeWrite.SLOT)throw NativeWrite.VerificationMismatch("Активный слот изменился: "+slot)
        val raw=base.rawBands.toMutableList()
        require(raw.size==8)
        val bands=base.state.bands.toMutableList()
        for((i,_) in plan.bands){
            progress("Проверка полосы "+(i+1))
            val b=read(9,i);raw[i]=b;bands[i]=NativePeq.band(b,i)
        }
        val pre=if(plan.pre!=null)NativePeq.gain(read(35),35)else base.state.pre
        val global=if(plan.global!=null)NativePeq.gain(read(3),3)else base.state.global
        return ReadResult(PeqState(bands,pre,global),base.firmware,slot,raw)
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
        for((b,_) in gains.filter{decreasing(it)}){send(b);SystemClock.sleep(140)}
        for((i,b) in plan.bands){progress("Запись полосы "+(i+1)+" / 8");send(b);SystemClock.sleep(100);send(NativeWrite.activate(i));SystemClock.sleep(180)}
        for((b,_) in gains.filter{!decreasing(it)}){send(b);SystemClock.sleep(140)}
        drainInput()
    }
    fun persist(sections:NativeWrite.FlashSections){
        require(writeAllowed&&flashAllowed&&sections.changed)
        // No automatic retries of flash commands, even when confirmation is lost.
        if(sections.eq){send(NativeWrite.flash(true));SystemClock.sleep(1200)}
        if(sections.offset){send(NativeWrite.flash(false));SystemClock.sleep(1200)}
    }
    override fun close(){try{iface?.let{conn.releaseInterface(it)}}finally{conn.close()}}
}
