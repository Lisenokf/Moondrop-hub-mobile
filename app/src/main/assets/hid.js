(() => {
  'use strict';
  if (window !== window.top || !['https://hub.moondroplab.tech','https://appassets.androidplatform.net'].includes(location.origin)) return;
  if (!window.HubNative || window.__hubHidInstalled) return;
  window.__hubHidInstalled = true;
  const pending = new Map(), devices = new Map();
  let seq = 0;
  const error = (name, message) => new DOMException(message, name);
  function call(op, args = {}) {
    return new Promise((resolve, reject) => {
      const id = String(++seq);
      const timer = setTimeout(() => {pending.delete(id); reject(error('TimeoutError', op + ' timed out'));}, op === 'request' ? 90000 : 15000);
      pending.set(id, {resolve, reject, timer});
      try { HubNative.postMessage(JSON.stringify({id, op, ...args})); }
      catch (e) { clearTimeout(timer); pending.delete(id); reject(e); }
    });
  }
  function bytes(data) {
    if (ArrayBuffer.isView(data)) return Array.from(new Uint8Array(data.buffer, data.byteOffset, data.byteLength));
    if (data instanceof ArrayBuffer) return Array.from(new Uint8Array(data));
    throw new TypeError('Expected BufferSource');
  }
  function fire(target, type, fields) {
    const e = new Event(type);
    for (const [k,v] of Object.entries(fields)) Object.defineProperty(e,k,{value:v,enumerable:true});
    target.dispatchEvent(e);
  }
  function handlerProperty(proto, name) {
    const slots = new WeakMap();
    Object.defineProperty(proto, 'on'+name, { configurable:true, get(){return slots.get(this)||null;}, set(fn){const old=slots.get(this);if(old)this.removeEventListener(name,old);if(typeof fn==='function'){slots.set(this,fn);this.addEventListener(name,fn);}else slots.delete(this);} });
  }
  class HIDDevice extends EventTarget {
    constructor(info) { super(); this._info=info; this._opened=false; }
    get vendorId(){return this._info.vendorId;}
    get productId(){return this._info.productId;}
    get productName(){return this._info.productName;}
    get collections(){return this._info.collections||[];}
    get opened(){return this._opened;}
    async open(){ if(this.opened)throw error('InvalidStateError','Already open');const info=await call('open',{key:this._info.key});this._info=info;this._opened=true; }
    async close(){if(!this.opened)return;await call('close',{key:this._info.key});this._opened=false;}
    async sendReport(reportId,data){if(!this.opened)throw error('InvalidStateError','Closed');await call('send',{key:this._info.key,reportId,data:bytes(data)});}
    async sendFeatureReport(reportId,data){if(!this.opened)throw error('InvalidStateError','Closed');await call('sendFeature',{key:this._info.key,reportId,data:bytes(data)});}
    async receiveFeatureReport(reportId){if(!this.opened)throw error('InvalidStateError','Closed');const d=await call('getFeature',{key:this._info.key,reportId});return new DataView(Uint8Array.from(d).buffer);}
    async forget(){await this.close();await call('forget',{key:this._info.key});devices.delete(this._info.key);}
  }
  handlerProperty(HIDDevice.prototype,'inputreport');
  function wrap(info){let d=devices.get(info.key);if(!d){d=new HIDDevice(info);devices.set(info.key,d);}else d._info={...info,collections:info.collections?.length?info.collections:d.collections};return d;}
  function match(info,filter){if(filter.vendorId!==undefined&&filter.vendorId!==info.vendorId)return false;if(filter.productId!==undefined&&filter.productId!==info.productId)return false;if((filter.usagePage!==undefined||filter.usage!==undefined)&&(info.collections||[]).length)return info.collections.some(c=>(filter.usagePage===undefined||c.usagePage===filter.usagePage)&&(filter.usage===undefined||c.usage===filter.usage));return true;}
  class HID extends EventTarget {
    async getDevices(){return (await call('list')).map(wrap);}
    async requestDevice(options){if(!options||!Array.isArray(options.filters))throw new TypeError('filters required');const filters=options.filters, exclusion=options.exclusionFilters||[];return (await call('request',{filters,exclusionFilters:exclusion})).filter(d=>(!filters.length||filters.some(f=>match(d,f)))&&!exclusion.some(f=>match(d,f))).map(wrap);}
  }
  handlerProperty(HID.prototype,'connect');handlerProperty(HID.prototype,'disconnect');
  const hid=new HID();
  Object.defineProperty(navigator,'hid',{configurable:true,value:hid});
  if(!window.HID) window.HID=HID;if(!window.HIDDevice)window.HIDDevice=HIDDevice;
  HubNative.onmessage=({data})=>{
    let m;try{m=JSON.parse(data);}catch(e){return;}
    if(m.id){const p=pending.get(m.id);if(!p)return;pending.delete(m.id);clearTimeout(p.timer);if(m.ok)p.resolve(m.value);else p.reject(error(m.name||'NetworkError',m.error||'USB error'));return;}
    if(m.event==='inputreport'){const d=devices.get(m.key);if(d)fire(d,'inputreport',{device:d,reportId:m.reportId,data:new DataView(Uint8Array.from(m.data).buffer)});}
    if(m.event==='disconnect'){const d=devices.get(m.key);if(d){d._opened=false;fire(hid,'disconnect',{device:d});devices.delete(m.key);}}
  };
  // Export ordinary blob links through Android's document picker, not broad storage permission.
  document.addEventListener('click',e=>{const a=e.target.closest?.('a[download]');if(!a||!a.href.startsWith('blob:'))return;e.preventDefault();exportBlob(a.href,a.download);},true);
  const anchorClick=HTMLAnchorElement.prototype.click;
  HTMLAnchorElement.prototype.click=function(){if(this.hasAttribute('download')&&this.href.startsWith('blob:')){exportBlob(this.href,this.download);return;}return anchorClick.call(this);};
  async function exportBlob(url,name){try{const blob=await (await fetch(url)).blob();if(blob.size>1024*1024)throw new Error('Export exceeds 1 MiB');await call('export',{name:name||'preset.txt',text:await blob.text()});}catch(e){console.warn('Hub export:',e);}}
  console.info('Hub Mobile: WebHID bridge installed');
})();
