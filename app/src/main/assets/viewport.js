function hubViewport(width, height, scale) {
  'use strict';
  if (window !== window.top || location.origin !== 'https://hub.moondroplab.tech') return;
  if (window.__hubViewport) { window.__hubViewport.update(width, height, scale); return; }
  let w=width,h=height,s=scale, watchedHead=null, headObserver=null, observer=null;
  function content() {
    return 'width='+w+', initial-scale='+s+', minimum-scale=0.1, maximum-scale=5, user-scalable=yes';
  }
  function sync() {
    const head=document.head;
    if (!head) return;
    const metas=Array.from(head.querySelectorAll('meta[name="viewport" i]'));
    // Keep exactly one tag. The site parser may insert its own after document start.
    let meta=metas[metas.length-1];
    if (!meta) { meta=document.createElement('meta');meta.name='viewport';head.appendChild(meta); }
    for (const other of metas) if(other!==meta) other.remove();
    if (meta.content!==content()) meta.content=content();
    if (head!==watchedHead) {
      if(headObserver)headObserver.disconnect();
      watchedHead=head;
      headObserver=new MutationObserver(records=>{
        if(records.some(r=>r.type==='childList'||(r.target.tagName==='META')))sync();
      });
      headObserver.observe(head,{childList:true,subtree:true,attributes:true,attributeFilter:['name','content']});
    }
    if(observer){observer.disconnect();observer=null;}
  }
  window.__hubViewport={update(newW,newH,newS){w=newW;h=newH;s=newS;sync();}};
  for(const [key,isWidth] of [['width',true],['availWidth',true],['height',false],['availHeight',false]]) {
    try { Object.defineProperty(screen,key,{configurable:true,get(){return isWidth?w:h;}}); } catch(e) {}
  }
  if(!document.head){observer=new MutationObserver(sync);observer.observe(document,{subtree:true,childList:true});}
  sync();
  document.addEventListener('DOMContentLoaded',sync,{once:true});
  window.addEventListener('load',sync,{once:true});
}
