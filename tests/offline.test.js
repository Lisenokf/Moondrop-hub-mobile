const assert=require('node:assert/strict');const P=require('../app/src/main/assets/peq-core.js');
assert.deepEqual([...P.request(9,7).slice(0,6)],[128,9,0,0,7,0]);assert.throws(()=>P.request(1));assert.throws(()=>P.request(9,8));
let r=new DataView(new ArrayBuffer(63));r.setUint8(0,128);r.setUint8(1,9);r.setUint16(27,1000,true);r.setUint16(29,256,true);r.setInt16(31,-3*256,true);r.setUint8(33,2);assert.deepEqual(P.decode(9,r,2),{type:2,f:1000,q:1,g:-3,index:2});assert.throws(()=>P.decode(3,r));assert.ok(Math.abs(P.db(P.decode(9,r),1000)+3)<1e-7);
r.setUint8(1,35);r.setInt16(3,-1280,true);assert.equal(P.decode(35,r),-5);assert.equal(P.db(P.defaults()[0],60),0);assert.ok(P.defaults().every(P.valid));console.log('PASS offline protocol and PEQ graph math');

const shelf={type:3,f:8000,q:.7,g:6};assert.ok(Math.abs(P.db(shelf,8000)-3)<1e-8);assert.ok(!P.q30Fits(shelf));assert.ok(P.q30Fits({...shelf,g:3}));assert.throws(()=>P.coeff({...shelf,q:30}));assert.ok(Math.abs(P.db({type:1,f:100,q:1,g:6},100)-3)<1e-7);
const narrow={type:2,f:7311,q:30,g:12};assert.ok(P.frequencies([narrow]).includes(7311));assert.ok(P.frequencies([narrow]).length>=2049);assert.ok(Math.abs(P.response([narrow,narrow],7311)-24)<1e-7);
assert.ok(Math.abs(P.db({type:4,f:1000,q:Math.SQRT1_2,g:0},1000)+3.01029995664)<1e-7);assert.equal(P.db({type:0,f:1000,q:1,g:0},1000),0);
console.log('PASS 0.6: Moondrop shelf slope, Q2.30 bounds, center-frequency sampling and cascade response');
