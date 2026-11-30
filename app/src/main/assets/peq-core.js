(function(root,factory){if(typeof module==='object'&&module.exports)module.exports=factory();else root.Peq=factory();})(this,function(){
'use strict';
const names=['OFF','LSQ','PK','HSQ','LPF','HPF'];
function request(sub,index=0){if(![3,9,12,15,35].includes(sub)||!Number.isInteger(index)||index<0||index>7)throw Error('Invalid read');let b=new Uint8Array(63);b[0]=128;b[1]=sub;if(sub===9)b[4]=index;return b;}
function decode(sub,v,index=0){if(!(v instanceof DataView)||v.byteLength<4||v.getUint8(0)!==128||v.getUint8(1)!==sub)throw Error('Unexpected reply');
if(sub===12){let s='';for(let i=3;i<v.byteLength&&v.getUint8(i);i++)s+=String.fromCharCode(v.getUint8(i));return s||'—';}
if(sub===15)return v.getUint8(3);
if(sub===3||sub===35){if(v.byteLength<5)throw Error('Short gain reply');return v.getInt16(3,true)/256;}
if(sub===9){if(v.byteLength<34)throw Error('Short PEQ reply');const type=v.getUint8(33);if(type>=names.length)throw Error('Unknown filter type '+type);return {type,f:v.getUint16(27,true),q:v.getUint16(29,true)/256,g:v.getInt16(31,true)/256,index};}
throw Error('Unknown register');}
function coeff(b){if(!b.type)return [1,0,0,1,0,0];const w=2*Math.PI*b.f/96000,c=Math.cos(w),a=Math.sin(w)/(2*b.q),A=10**(b.g/40);const slope=(A+1/A)*(1/b.q-1)+2;const r=Math.sqrt(A)*Math.sin(w)*Math.sqrt(Math.max(0,slope));if((b.type===1||b.type===3)&&slope< -1e-12)throw Error('Shelf slope out of range');
switch(b.type){
case 1:return [A*((A+1)-(A-1)*c+r),2*A*((A-1)-(A+1)*c),A*((A+1)-(A-1)*c-r),(A+1)+(A-1)*c+r,-2*((A-1)+(A+1)*c),(A+1)+(A-1)*c-r];
case 2:return [1+a*A,-2*c,1-a*A,1+a/A,-2*c,1-a/A];
case 3:return [A*((A+1)+(A-1)*c+r),-2*A*((A-1)+(A+1)*c),A*((A+1)+(A-1)*c-r),(A+1)-(A-1)*c+r,2*((A-1)-(A+1)*c),(A+1)-(A-1)*c-r];
case 4:return [(1-c)/2,1-c,(1-c)/2,1+a,-2*c,1-a];
case 5:return [(1+c)/2,-(1+c),(1+c)/2,1+a,-2*c,1-a];
default:throw Error('Filter');}}
function db(b,f){if(!b.type)return 0;const [b0,b1,b2,a0,a1,a2]=coeff(b),w=2*Math.PI*f/96000,c=Math.cos(w),s=Math.sin(w),c2=Math.cos(2*w),s2=Math.sin(2*w);return 10*Math.log10(Math.max(1e-30,((b0+b1*c+b2*c2)**2+(b1*s+b2*s2)**2)/((a0+a1*c+a2*c2)**2+(a1*s+a2*s2)**2)));}
function valid(b){return Number.isInteger(b.type)&&b.type>=0&&b.type<=5&&Number.isFinite(b.f)&&b.f>=20&&b.f<=20000&&Number.isFinite(b.q)&&b.q>=.05&&b.q<=30&&Number.isFinite(b.g)&&b.g>=-30&&b.g<=18;}
function defaults(){return [60,120,250,500,1000,2000,4000,8000].map((f,index)=>({type:0,f,q:1,g:0,index}));}
function slopeLimit(b){const A=10**(b.g/40),z=A+1/A;return z<=2+1e-12?Infinity:z/(z-2);}
function q30Fits(b){if(!b.type)return true;if(!valid(b)||((b.type===1||b.type===3)&&b.q>slopeLimit(b)+1e-12))return false;const c=coeff(b),a0=c[3];return [c[0],c[1],c[2],-c[4],-c[5]].every(x=>{const n=Math.round(x/a0*1073741824);return Number.isFinite(n)&&n>=-2147483648&&n<=2147483647;});}
function frequencies(bands,n=2048){const fs=Array.from({length:n+1},(_,i)=>20*1000**(i/n));for(const b of bands)if(valid(b)&&b.type)fs.push(b.f);return [...new Set(fs)].sort((a,b)=>a-b);}
function response(bands,f){return bands.reduce((a,b)=>a+db(b,f),0);}
return {names,request,decode,db,valid,defaults,coeff,slopeLimit,q30Fits,frequencies,response};
});
