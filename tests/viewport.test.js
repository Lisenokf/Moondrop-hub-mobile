const fs=require('node:fs'),vm=require('node:vm'),assert=require('node:assert/strict');
const source=fs.readFileSync('app/src/main/assets/viewport.js','utf8');
function setup(withHead=true, origin='https://hub.moondroplab.tech') {
  const nodes=[], observers=[];
  class Observer {constructor(callback){this.callback=callback;observers.push(this);}observe(target){this.target=target;}disconnect(){this.target=null;}}
  function meta(){return {name:'',content:'',tagName:'META',remove(){nodes.splice(nodes.indexOf(this),1);}};}
  const head={querySelectorAll(){return nodes.filter(m=>m.name.toLowerCase()==='viewport');},appendChild(m){nodes.push(m);}};
  const doc={head:withHead?head:null,createElement:meta,addEventListener(){}};
  const ctx={location:{origin},document:doc,screen:{width:400,height:800},MutationObserver:Observer,addEventListener(){}};ctx.window=ctx;ctx.top=ctx;vm.createContext(ctx);
  function run(w,h,s){vm.runInContext(`(${source})(${w},${h},${s})`,ctx);}
  return {nodes,observers,head,doc,ctx,meta,run};
}
const a=setup(false);a.run(1920,900,.4);assert.equal(a.ctx.screen.width,1920);a.doc.head=a.head;a.observers[0].callback([]);assert.equal(a.nodes.length,1);assert.match(a.nodes[0].content,/width=1920, initial-scale=0.4/);assert.match(a.nodes[0].content,/user-scalable=yes/);
const m=a.meta();m.name='viewport';m.content='width=device-width, user-scalable=no';a.head.appendChild(m);a.observers.at(-1).callback([{type:'childList'}]);assert.equal(a.nodes.length,1);assert.equal(a.nodes[0],m);assert.match(m.content,/width=1920/);
m.content='width=device-width';a.observers.at(-1).callback([{type:'attributes',target:m}]);assert.match(m.content,/width=1920/);a.run(1280,2000,.3);assert.equal(a.ctx.screen.height,2000);assert.match(m.content,/width=1280, initial-scale=0.3/);assert.equal(a.nodes.length,1);
const b=setup(true,'https://example.com');b.run(1920,900,.4);assert.equal(b.nodes.length,0);assert.equal(b.ctx.screen.width,400);
console.log('PASS: document start, late duplicate viewport, site overwrite, resize, zoom allowed, origin isolation');
