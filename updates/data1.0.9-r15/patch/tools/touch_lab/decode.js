/* Offline binary readers. Every sample carries the final float and AOSP endpoints. */
(function(scope){
"use strict";
const W=1920,H=1080,MAX=256*1024*1024;
const decoder=new TextDecoder("utf-8",{fatal:true});
function assert(ok,why){if(!ok)throw new Error(why)}
class Reader{
  constructor(bytes){this.b=bytes;this.v=new DataView(bytes.buffer,bytes.byteOffset,bytes.length);this.p=0}
  skip(n){const p=this.p;this.p+=n;assert(n>=0&&this.p<=this.b.length,"Truncated data");return p}
  bytes(n){const p=this.skip(n);return this.b.subarray(p,p+n)}
  str(n){return decoder.decode(this.bytes(n))}
  f(){return this.v.getFloat32(this.skip(4))}
  d(){return this.v.getFloat64(this.skip(8))}
  u(){return this.v.getUint8(this.skip(1))}
  s(){return this.v.getUint16(this.skip(2))}
  i(){return this.v.getInt32(this.skip(4))}
  l(){return Number(this.v.getBigInt64(this.skip(8)))}
  n(max){const x=this.i();assert(x>=0&&x<=max,"Count out of range");return x}
  done(){assert(this.p===this.b.length,"Trailing data")}
}
async function hash(bytes){
  let raw=await scope.crypto.subtle.digest("SHA-256",bytes);
  return Array.from(new Uint8Array(raw),u=>u.toString(16).padStart(2,"0")).join("");
}
async function gunzip(bytes,max=MAX){
  if(typeof require==="function" && typeof process!=="undefined" && process.versions?.node)
    return require("node:zlib").gunzipSync(bytes,{maxOutputLength:max});
  const reader=new Blob([bytes]).stream().pipeThrough(new DecompressionStream("gzip")).getReader();
  let parts=[],length=0;
  try{while(true){
    const {value,done}=await reader.read();if(done)break;
    length+=value.length;assert(length<=max,"File too large");parts.push(value);
  }}finally{await reader.cancel()}
  return new Uint8Array(await new Blob(parts).arrayBuffer());
}
function from64(b64){
  assert(b64.length<MAX*1.35,"Oversized case");
  if(typeof Buffer!=="undefined")return Buffer.from(b64,"base64");
  const raw=atob(b64),bytes=new Uint8Array(raw.length);
  for(let i=0;i<raw.length;i++)bytes[i]=raw.charCodeAt(i);
  return bytes;
}
function bin(arr,at,key){
  let a=0,b=arr.length;
  while(a<b){const m=(a+b)>>>1;if(arr[m][key]<=at)a=m+1;else b=m}
  return a;
}
function pose(note,t){
  const at=Math.round(t)-note.t;
  if(at < -240 || at > Math.max(180,note.k===3?note.end-note.t:0))return null;
  const v=note.v;
  let a=note.base,b=a+note.count;
  while(a<b){const m=(a+b)>>>1;if(v.getInt32(m*20)<=at)a=m+1;else b=m}
  if(a<=note.base)return null;
  const p=(a-1)*20;
  return {x:v.getFloat32(p+4),y:v.getFloat32(p+8),nx:v.getFloat32(p+12),ny:v.getFloat32(p+16)};
}
const curves=Array.from({length:15},(_,kind)=>Array.from({length:101},(_,k)=>{
  if(kind===13)return 0;if(kind===14)return 1;
  const u=k/100;if(!kind)return u;
  const power=Math.floor((kind-1)/3)+2, mode=(kind-1)%3;
  return mode===0?u**power:mode===1?1-(1-u)**power:u<.5?(2*u)**power/2:1-(2-2*u)**power/2;
}));
function value(keys,i,t,axis,def){
  if(i<0)return def;
  let p=keys[i],q=keys[i+1];if(!q)return p[axis];
  const u=Math.max(0,Math.min(1,(t-p.t)/(q.t-p.t)))*100,j=Math.floor(u);
  const c=curves[axis==="x"?p.ex:p.ey];
  return p[axis]+(q[axis]-p[axis])*(j===100?c[j]:c[j]+(c[j+1]-c[j])*(u-j));
}
function keys(r,anchor){
  const count=r.n(Math.min(2000000,Math.floor((r.b.length-r.p)/(anchor?42:26)))),a=[];
  for(let i=0;i<count;i++){
    const p={t:r.d(),x:r.d(),y:r.d(),ex:r.u(),ey:r.u()};
    assert(p.ex<15&&p.ey<15&&(!i||p.t>=a[i-1].t),"Invalid easing");
    if(anchor){p.ax=r.d()*W;p.ay=r.d()*H}
    a.push(p)
  }
  return a;
}
const ratio=(x,y)=>Math.abs(y)<1e-38?1:x/y;
function shape(a,t){
  const {scale:s,rotation:r,move:m}=a;
  let i=bin(s,t,"t")-1,j=bin(r,t,"t")-1,k=bin(m,t,"t")-1;
  const sx=value(s,i,t,"x",1),sy=value(s,i,t,"y",1);
  if(Math.abs(sx)<1e-6||Math.abs(sy)<1e-6)return null;
  let x=i<0?a.x:s[i].px,y=i<0?a.y:s[i].py;
  if(i>=0&&i+1<s.length){
    x=s[i].ax+(x-s[i].ax)*ratio(sx,s[i].x);y=s[i].ay+(y-s[i].ay)*ratio(sy,s[i].y)
  }
  let angle=value(r,j,t,"x",0);
  if(j>=0){
    const q=r[j],u=x*q.a-y*q.b+q.tx,v=x*q.b+y*q.a+q.ty;
    let delta=(angle-q.x)*Math.PI/180,c=Math.cos(delta),z=Math.sin(delta);
    x=q.ax+(u-q.ax)*c-(v-q.ay)*z;
    y=q.ay+(u-q.ax)*z+(v-q.ay)*c;
  }
  x+=value(m,k,t,"x",a.x/W)*W-a.x;
  y+=value(m,k,t,"y",a.y/H)*H-a.y;
  const rad=angle*Math.PI/180;
  return {x,y:H-y,w:a.w*Math.abs(sx),h:a.h*Math.abs(sy),c:Math.cos(rad),s:Math.sin(rad),sub:a.sub,id:a.id};
}
function masks(r,offset){
  let mode=r.u(),pos=mode?r.n(32768):0,neg=mode?r.n(32768):0,rows=[];
  assert(mode<=2&&pos+neg<=32768,"Area limit");
  for(let i=0;i<pos+neg;i++){
    const l=r.d(),u=r.d(),b=r.d(),h=r.d();
    let a={id:i,x:(l+u)*W/2,y:(b+h)*H/2,w:(u-l)*W/2,h:(h-b)*H/2,
           start:r.d(),end:r.d(),sub:i>=pos,move:keys(r,false),scale:keys(r,true),rotation:keys(r,true)};
    let x=a.x,y=a.y;
    for(let j=0;j<a.scale.length;j++){
      const v=a.scale[j],next=a.scale[j+1];v.px=x;v.py=y;
      if(next){x=v.ax+(x-v.ax)*ratio(next.x,v.x);y=v.ay+(y-v.ay)*ratio(next.y,v.y)}
    }
    let cx=1,sx=0,tx=0,ty=0;
    for(let j=0;j<a.rotation.length;j++){
      const v=a.rotation[j],next=a.rotation[j+1];
      Object.assign(v,{a:cx,b:sx,tx,ty});
      if(next){
        const rad=(next.x-v.x)*Math.PI/180,c=Math.cos(rad),s=Math.sin(rad);
        let dx=tx-v.ax,dy=ty-v.ay;
        tx=v.ax+c*dx-s*dy;ty=v.ay+s*dx+c*dy;
        const nc=c*cx-s*sx;sx=s*cx+c*sx;cx=nc;
      }
    }
    if(a.end>a.start)rows.push(a);
  }
  // All lookups are at the requested time. The 125 ms index only filters inactive rectangles.
  const bins=new Map(),long=[];
  for(const a of rows){
    const first=Math.floor(a.start*8),last=Math.floor(a.end*8);
    if(!Number.isSafeInteger(first)||!Number.isSafeInteger(last)||last-first>2048){long.push(a);continue}
    for(let j=first;j<=last;j++){if(!bins.has(j))bins.set(j,[]);bins.get(j).push(a)}
  }
  let cached=NaN,shapes=[];
  function at(ms){
    if(cached===ms)return shapes;
    const t=ms/1000+offset,local=bins.get(Math.floor(t*8));
    cached=ms;shapes=[];
    for(const group of [local,long])if(group)for(const a of group)if(t>=a.start&&t<a.end){
      const p=shape(a,t);if(p)shapes.push(p)
    }
    return shapes;
  }
  function blocked(ms,x,y){
    let positive=false,inverted=0;
    if(!rows.length)return false;
    for(const a of at(ms)){
      let dx=x-a.x,dy=y-a.y;
      if(Math.abs(dx*a.c-dy*a.s)<=a.w+1e-5&&Math.abs(dx*a.s+dy*a.c)<=a.h+1e-5){
        if(a.sub)inverted++;else positive=true;
      }
    }
    return positive!==(mode===2?inverted===1:(inverted&1)===1);
  }
  return {at,blocked,mode,count:rows.length};
}
async function plan(bytes,source){
  assert(bytes.length>=160&&bytes.length<=40*1024*1024,"Invalid track size");
  let body=bytes.subarray(0,-32);
  assert(await hash(body)===Array.from(bytes.subarray(-32),u=>u.toString(16).padStart(2,"0")).join(""),"Track checksum failed");
  const r=new Reader(body);
  assert(r.str(4)==="PTG1"&&r.i()===5&&r.str(r.s())===source,"Chart or track revision mismatch");
  const settings=r.str(r.s());
  r.skip(20);
  let [left,top,w,h,minX,minY,maxX,maxY]=Array.from({length:8},()=>r.f());
  assert(w>0&&h>0&&Math.abs(w-16*h/9)<.6&&w<=32768&&h<=32768,"Use a 16:9 viewport");
  r.skip(12);const omitted=r.n(1e7),count=r.n(100000),tracks=[];
  const pixel=(i,min,max)=>i===32762?min:i===32763?max:i===32764?min+1:i===32765?max-1:i;
  let total=0;
  for(let j=0;j<count;j++){
    const id=r.i(),a=r.l(),b=r.l();r.skip(2);
    const n=r.n(2500000);total+=n;
    assert(Number.isInteger(a)&&Math.abs(a)<2147483648&&n>0&&n===b-a+1&&total<=2500000,"Invalid contact");
    const x=new Float32Array(n),y=new Float32Array(n),ax=new Float32Array(n),ay=new Float32Array(n),links=new Uint8Array(n);
    let linkedThrough=-1;
    for(let i=0;i<n;i++){
      x[i]=(r.f()-left)*W/w;y[i]=(r.f()-top)*H/h;
      const flags=r.u(),clearance=(flags&~32)>>>1;
      assert(i>linkedThrough||(flags&1),"Rest endpoint crosses a lift");
      if(flags&32){
        assert(settings.endsWith("|device2")&&i+12<n&&Number.isFinite(x[i]),"Invalid rest endpoint");
        linkedThrough=i+12;
      }
      assert(!clearance||(settings.endsWith("|device2")&&clearance<16&&(clearance&7)>=1&&(clearance&7)<=4&&Number.isFinite(x[i])),"Invalid device safety bounds");
      links[i]=flags&1;
      assert(!links[i]||(i>0&&Number.isFinite(x[i])&&Number.isFinite(x[i-1])),"Invalid stroke connection");
      ax[i]=(pixel(r.s(),minX,maxX)-left)*W/w;ay[i]=(pixel(r.s(),minY,maxY)-top)*H/h;
      r.skip(2);
      if(!Number.isFinite(x[i]))ax[i]=ay[i]=NaN;
    }
    r.skip((n+7)>>3);
    tracks.push({id,a,b,x,y,ax,ay,links});
  }
  r.done();
  return {tracks,settings,omitted,geometry:{left,top,w,h,minX,minY,maxX,maxY},digest:await hash(bytes)};
}
async function importTrack(bytes,source){
  if(bytes[0]===31&&bytes[1]===139)bytes=await gunzip(bytes,65*1024*1024);
  const r=new Reader(bytes);
  if(r.str(4)==="PTPA"){
    assert(r.i()===1&&r.str(r.s())===source,"This trace belongs to a different chart");
    let n=r.n(24*1024*1024),checksum=r.bytes(32),size=r.n(40*1024*1024);
    assert(await hash(r.bytes(n))===Array.from(checksum,u=>u.toString(16).padStart(2,"0")).join(""),"Damaged timeline");
    const data=r.bytes(size);r.done();return plan(data,source);
  }
  return plan(bytes,source);
}
async function decode(b64,info){
  const raw=from64(b64);
  assert(!info.hash||info.hash===await hash(raw),"Damaged case");
  const r=new Reader(await gunzip(raw));
  assert(r.str(4)==="TGL4","Unsupported geometry");
  const source=r.str(64),offset=r.d(),count=r.n(100000),runs=r.n(Math.floor(MAX/20));
  assert(info.source===source,"Wrong chart data");
  const notes=[],byId=new Map();
  let base=0,end=0;
  for(let i=0;i<count;i++){
    let n={id:r.i(),k:r.u(),t:r.i(),end:r.i(),count:r.n(2500241),base};
    assert(n.k>=1&&n.k<=4&&n.count>0&&!byId.has(n.id),"Invalid chart note");
    notes.push(n);byId.set(n.id,n);base+=n.count;end=Math.max(end,n.end,n.t);
  }
  assert(base===runs,"Geometry count mismatch");
  const packed=r.bytes(runs*20),flat=new Uint8Array(packed.length);
  for(let i=0,pos=0;i<20;i++){
    let last=0;
    for(let j=i;j<flat.length;j+=20){last=(last+packed[pos++])&255;flat[j]=last}
  }
  const view=new DataView(flat.buffer);for(const n of notes)n.v=view;
  notes.sort((a,b)=>a.t-b.t||a.id-b.id);
  const noise=masks(r,offset),versions=r.u(),plans=[];
  assert(versions>=1&&versions<=4||versions===6,"Track count");
  for(let i=0;i<versions;i++)plans.push(await plan(r.bytes(r.n(40*1024*1024)),source));
  // A local import can have just one portable plan and its APK cache.
  // Keep the absent release baseline empty so neither the UI nor verifier
  // labels a device capture as an older portable plan.
  if(info.id==="local"&&versions===2&&plans[1].settings.endsWith("|device2")){
    assert(plans[0].settings.endsWith("|portable1"),"Invalid local portable plan");
    plans[2]=plans[1];plans[1]=undefined;
  }
  // Slots 2/3 and 4/5 are device pairs. Never compare different displays or
  // a portable plan under a device label.
  for(let i=2;i<plans.length;i+=2){
    const current=plans[i],previous=plans[i+1];
    assert(current.settings.endsWith("|device2"),"Invalid device profile");
    if(previous){
      const options=s=>s.split("|").slice(1,-1).join("|");
      assert(previous.settings.endsWith("|device1")&&options(current.settings)===options(previous.settings)&&
        JSON.stringify(current.geometry)===JSON.stringify(previous.geometry),"Device comparison mismatch");
    }
  }
  const captures=[];
  if(r.p<r.b.length){
    assert(r.str(4)==="OUT1","Unknown trace section");
    const sets=r.u();assert(sets>0&&sets<=6,"Invalid trace count");
    for(let i=0;i<sets;i++){
      const bytes=r.bytes(r.n(65*1024*1024));
      const trace=strokes(bytes,info.id);
      assert(!captures.some(c=>["w","h","dpi","callbackMs"].every(k=>c.geometry[k]===trace.geometry[k])),"Duplicate trace");
      trace.digest=await hash(bytes);
      captures.push(trace);
    }
  }
  r.done();return {source,offset,notes,byId,noise,plans,captures,end,info};
}
// Reconstruct each Android pointer by continuation ID, preserving the last
// pixel during a callback. No intended note IDs are encoded in these traces.
function strokes(b,member){
  const r=new Reader(b),i=()=>r.i(),f=()=>r.f();
  assert(i()===0x54535433&&r.str(40)===member,"Wrong chart or stroke dump");
  const w=i(),h=i(),dpi=i(),callbackMs=i();
  assert(h>=200&&w>=h&&w<=16384&&dpi>=40&&dpi<=960&&callbackMs>=0&&callbackMs<=100,"Invalid display");
  const parts=[],pending=new Map();
  let samples=0;
  while(r.p<b.length){
    const id=i(),parent=i(),t=i(),d=i(),keep=r.u(),n=i();
    assert(d>0&&d<500000&&Math.abs(t)<=3600000&&n>=1&&n<100000&&n*8<=b.length-r.p&&keep<=1,
      "Invalid stroke");
    // A continuation can reuse its parent's ID. A different live pointer cannot.
    assert(id===parent||!pending.has(id),"Duplicate live stroke ID");
    let p=parent<0?null:pending.get(parent);
    samples+=d+1+(p?t-p.b:0);
    assert(samples<=4000000&&parts.length<120000&&pending.size<=20,"Trace too large");
    const nodes=[];
    let total=0;
    for(let j=0;j<n;j++){
      const x=f(),y=f();assert(x>=0&&x<w&&y>=0&&y<h,"stroke outside display");
      if(j)total+=Math.hypot(x-nodes[j-1].x,y-nodes[j-1].y);
      nodes.push({x,y,total});
    }
    if(parent<0){
      p={id:-1-parts.length,a:t,b:t,x:[],y:[]};
      parts.push(p);
    }else{
      assert(p,"missing parent "+parent);pending.delete(parent);
      assert(t>=p.b&&t-p.b<10000,"Invalid callback gap");
      const x=p.x.at(-1),y=p.y.at(-1);
      assert(Math.abs(nodes[0].x-x)<1&&Math.abs(nodes[0].y-y)<1,"continuation changed position");
      while(p.x.length<t-p.a){p.x.push(x);p.y.push(y)}
    }
    p.b=t+d;
    // Android samples paths by arc length. Keep UP's endpoint for the callback interval.
    let k=0;
    for(let j=0;j<=d;j++){
      const length=j/d*total;
      while(k+1<nodes.length&&nodes[k+1].total<=length)k++;
      const origin=nodes[k],next=nodes[k+1]||origin;
      const v=next===origin?0:(length-origin.total)/(next.total-origin.total);
      p.x[t-p.a+j]=origin.x+v*(next.x-origin.x);
      p.y[t-p.a+j]=origin.y+v*(next.y-origin.y);
    }
    if(keep)pending.set(id,p);
  }
  assert(parts.length>0,"Empty stroke file");
  assert(pending.size===0,"Incomplete stroke file");
  for(const tr of parts){
    tr.ax=Float32Array.from(tr.x,x=>Math.round(x)*1920/w);
    tr.ay=Float32Array.from(tr.y,y=>Math.round(y)*1080/h);
    tr.x=Float32Array.from(tr.x,x=>x*1920/w);tr.y=Float32Array.from(tr.y,y=>y*1080/h);
    tr.links=new Uint8Array(tr.x.length);tr.links.fill(1,1);
  }
  return {settings:"TST3",geometry:{w,h,dpi,callbackMs},omitted:0,tracks:parts};
}
const mod={W,H,decode,pose,importTrack,bin,hash,from64,strokes};
if(typeof module!=="undefined")module.exports=mod;else scope.TouchData=mod;
})(globalThis);
