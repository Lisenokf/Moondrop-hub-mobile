const assert=require('node:assert/strict');const P=require('../app/src/main/assets/peq-core.js');
assert.deepEqual([...P.request(9,7).slice(0,6)],[128,9,0,0,7,0]);assert.throws(()=>P.request(1));assert.throws(()=>P.request(9,8));
let r=new DataView(new ArrayBuffer(63));r.setUint8(0,128);r.setUint8(1,9);r.setUint16(27,1000,true);r.setUint16(29,256,true);r.setInt16(31,-3*256,true);r.setUint8(33,2);assert.deepEqual(P.decode(9,r,2),{type:2,f:1000,q:1,g:-3,index:2});assert.throws(()=>P.decode(3,r));assert.ok(Math.abs(P.db(P.decode(9,r),1000)+3)<1e-7);
r.setUint8(1,35);r.setInt16(3,-1280,true);assert.equal(P.decode(35,r),-5);assert.equal(P.db(P.defaults()[0],60),0);assert.ok(P.defaults().every(P.valid));console.log('PASS offline protocol and PEQ graph math');
