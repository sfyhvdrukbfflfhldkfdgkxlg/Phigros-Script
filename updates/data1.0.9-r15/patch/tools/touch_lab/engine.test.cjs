/* Standalone negative controls for the simulator. No chart archive required. */
"use strict";
const {test}=require("node:test");
const assert=require("node:assert/strict");
const {simulate,point,distance,RULES}=require("./engine.js");
const {pose,importTrack,strokes}=require("./decode.js");

function capture(...legs){
  const b=Buffer.alloc(60+legs.reduce((n,o)=>n+21+8*o.points.length,0));
  let pos=0;
  function put(i){pos=b.writeInt32BE(i,pos)}
  put(0x54535433);pos+=b.write("a".repeat(40),pos);
  for(const i of [1600,900,240,2])put(i);
  for(const leg of legs){
    for(const i of [leg.id,leg.parent??-1,leg.t,leg.ms])put(i);
    b[pos++]=leg.keep?1:0;
    put(leg.points.length);
    for(const p of leg.points)for(const f of p)pos=b.writeFloatBE(f,pos);
  }
  return b;
}
test("an Android continuation preserves one DOWN and uses device pixels before scaling",()=>{
  const key="a".repeat(40);
  const start={id:7,t:120,ms:20,keep:true,points:[[50,50],[50,100],[200,100]]};
  const next={id:8,t:145,ms:10,parent:7,points:[[200,100],[200.55,100]]};
  const bytes=capture(start,next),result=strokes(bytes,key);
  assert.equal(result.tracks.length,1);
  const motion=result.tracks[0];
  assert.deepEqual([motion.a,motion.b,motion.ax.length],[120,155,36]);
  assert.equal(motion.ax[5],60);
  assert.equal(motion.ay[5],120);
  assert.equal(motion.ax[10],120);
  assert.equal(motion.ax[24],240);
  assert.ok(Math.abs(motion.ax[35]-241.2)<.001);
  assert.equal(motion.links.reduce((a,b)=>a+b),35);
  assert.throws(()=>strokes(bytes,"b".repeat(40)),/Wrong chart/);
  assert.throws(()=>strokes(bytes.subarray(0,-2),key));
  assert.throws(()=>strokes(capture(start),key),/Incomplete/);
  assert.throws(()=>strokes(capture(),key),/Empty/);
  assert.equal(strokes(capture(start,{...next,id:7}),key).tracks.length,1);
  assert.throws(()=>strokes(capture(start,start),key),/Duplicate live/);
  assert.throws(()=>strokes(capture(next),key),/missing parent/);
  assert.throws(()=>strokes(capture(start,{...next,points:[[5,5]]}),key),/changed position/);
  assert.throws(()=>strokes(capture({...start,points:[[1600,1]]}),key),/outside/);
});

function note(id,k,t,x,end=t,poses=[[-240,x,500,0,1]]){
  const v=new DataView(new ArrayBuffer(20*poses.length));
  for(let i=0;i<poses.length;i++){
    const row=poses[i];
    v.setInt32(20*i,row[0]);
    for(let j=1;j<5;j++)v.setFloat32(20*i+j*4,row[j]);
  }
  return {id,k,t,end,base:0,count:poses.length,v};
}
function track(id,a,b,x,y=500){
  const n=b-a+1,axis=f=>Float32Array.from({length:n},(_,i)=>typeof f==="function"?f(i):f);
  const links=new Uint8Array(n);links.fill(1,1);
  return {id,a,b,x:axis(x),y:axis(y),links};
}
function run(notes,tracks,opt={},blocked=()=>false,omitted=0){
  const chart={notes:[...notes].sort((a,b)=>a.t-b.t),byId:new Map(notes.map(n=>[n.id,n])),
    end:Math.max(0,...notes.map(n=>n.end)),noise:{blocked}};
  return simulate(chart,{tracks,omitted},opt);
}
test("timing boundaries and early Bad are independent of the event label",()=>{
  const n=note(7,1,500,900);
  for(const [dt,grade] of [[-181,"Miss"],[-180,"Bad"],[-161,"Bad"],[-160,"Good"],[-81,"Good"],
                          [-80,"Perfect"],[0,"Perfect"],[80,"Perfect"],[81,"Good"],[160,"Good"],[161,"Miss"]]){
    const r=run([n],[track(1000,500+dt,528+dt,900)]);
    assert.equal(r.judgments[0].grade,grade,String(dt));
    assert.equal(r.summary.ap,grade==="Perfect");
  }
  assert.equal(run([n],[track(7,500,530,1400)]).summary.Miss,1);
  assert.equal(run([n],[]).summary.Miss,1);
  assert.equal(run([],[]).summary.ap,false);
  assert.equal(run([n],[track(7,500,521,900)],{},()=>false,1).summary.ap,false);
});
test("moving strip follows the measured normal, including a quarter turn",()=>{
  const n=note(9,1,1000,320,1000,[[-240,320,230,0,1],[0,520,700,1,0]]);
  assert.equal(distance(n,{x:350,y:900},999),30);
  assert.equal(distance(n,{x:350,y:900},1000),200);
  assert.equal(pose(n,759),null);
  assert.equal(run([n],[track(9,1000,1021,520,100)]).summary.ap,false);
  assert.equal(run([n],[track(100,1000,1021,100,700)]).summary.ap,true);
});
test("one DOWN cannot trigger two heads and a continuous hold cannot mint another DOWN",()=>{
  const a=note(1,1,500,600),b=note(2,1,550,600),c=track(2,500,600,600);
  const s=run([a,b],[c]);
  assert.equal(s.judgments[0].grade,"Perfect");
  assert.equal(s.judgments[1].grade,"Miss");
  c.links[50]=0;
  const split=run([a,b],[c]);
  assert.ok(split.summary.ap);
  assert.equal(split.summary.restarts,1);
  assert.equal(split.summary.downs,2);
});
test("simultaneous chord matching uses actual positions and still respects finger capacity",()=>{
  const notes=[note(1,1,500,500),note(2,1,500,850)];
  const f=[track(55,500,540,650),track(55,500,540,480)];
  assert.equal(run(notes,f).summary.ap,true);
  assert.equal(run(notes,f.slice(0,1)).summary.Miss,1);
  const s=run(notes,f,{capacity:1});
  assert.equal(s.summary.excess,1);
  assert.equal(s.summary.ap,false);
});
test("drag can take an upcoming tap, even when both input IDs are wrong",()=>{
  const notes=[note(1,2,500,450),note(2,1,670,450)];
  const f=[track(1,500,548,450),track(2,670,700,450)];
  const r=run(notes,f);
  assert.equal(r.summary.steals,1);
  assert.equal(r.summary.first8,1);
  assert.equal(r.summary.Bad,1);
  const blind=run(notes,f.map(t=>({...t,id:-1})));
  assert.deepEqual(blind.judgments.map(h=>[h.t,h.grade]),r.judgments.map(h=>[h.t,h.grade]));
  const fixed=run(notes,[track(1,500,550,i=>i<10?800:450),f[1]]);
  assert.ok(fixed.summary.ap);
  assert.equal(fixed.summary.first8,0);
  const near=run(notes,[track(1,500,550,i=>i<6?800:450),f[1]]);
  assert.equal(near.summary.steals,0);
  assert.equal(near.summary.first8,1);
});
test("red DOWN attribution distinguishes early tap claims from geometric proximity",()=>{
  const notes=[note(1,4,530,450),note(2,1,670,450)];
  const red=track(1,500,566,450,i=>500+3*i),blue=track(2,670,700,450);
  const r=run(notes,[red,blue]);
  assert.equal(r.summary.flickSteals,1);
  assert.equal(r.summary.flickFirst8,1);
  assert.equal(r.summary.flickRisks,1);
  assert.equal(r.summary.Bad,1);
  assert.equal(r.summary.steals,0);
  assert.equal(r.summary.first8,0);
  assert.equal(r.events.find(e=>e.kind==="steal").sourceType,4);
  const blind=run(notes,[{...red,id:-1},blue]);
  assert.equal(blind.summary.flickSteals,0);
  assert.deepEqual(blind.judgments.map(h=>[h.t,h.grade]),r.judgments.map(h=>[h.t,h.grade]));
  const near=run(notes,[track(1,500,566,i=>i<6?790:450,i=>500+3*i),blue]);
  assert.equal(near.summary.flickSteals,0);
  assert.equal(near.summary.flickFirst8,1);
  assert.equal(near.summary.flickRisks,0);
  const safe=run(notes,[track(1,500,566,i=>i<14?790:450,i=>500+3*i),blue]);
  assert.equal(safe.summary.flickFirst8,0);
  assert.equal(safe.summary.flickSteals,0);
  assert.equal(safe.summary.ap,true);
});
test("moving noise blocks a held finger until UP, even after the area disappears",()=>{
  const n=note(2,2,700,500),gesture=track(22,500,750,500);
  const mask=t=>t>=570&&t<=625;
  const r=run([n],[gesture],{},mask);
  assert.equal(r.summary.blocked,1);
  assert.equal(r.summary.Miss,1);
  assert.ok(run([n],[gesture],{noise:false},mask).summary.ap);
  gesture.links[155]=0;
  assert.ok(run([n],[gesture],{},mask).summary.ap);
});
test("hold continuity, grace period and simultaneous handoff",()=>{
  const n=note(1,3,500,500,1000),down=track(1,500,710,500);
  assert.ok(run([n],[down,track(3,700,960,500)]).summary.ap);
  assert.equal(run([n],[down,track(3,778,960,500)]).summary.Miss,1);
  assert.equal(run([n],[track(1,500,940,500)]).summary.Perfect,1);
  assert.equal(run([n],[track(1,500,890,500)]).summary.Miss,1);
});
test("a lost hold reports an unreachable strip without awarding any points",()=>{
  const n=note(7,3,100,480,620,[[-240,480,500,0,1],[220,3400,-1080,1,0]]);
  const r=run([n],[track(7,100,619,480)]);
  assert.equal(r.summary.Miss,1);
  assert.equal(r.summary.ap,false);
  const outside=r.judgments[0].offscreen;
  assert.deepEqual([outside.from,outside.to,outside.closestPx],[320,620,1080]);
  const reachable=run([note(1,3,100,480,620)],[track(1,100,220,480)]);
  assert.equal(reachable.judgments[0].offscreen,undefined);
});
test("flick needs motion, then rearming for a second flick",()=>{
  const n=note(1,4,500,500),m=note(2,4,570,500);
  assert.equal(run([n],[track(1,480,550,500)]).summary.Miss,1);
  assert.equal(run([n,m],[track(1,480,615,i=>350+2*i)]).summary.Miss,1);
  assert.ok(run([n,m],[track(1,480,615,i=>350+2*Math.min(i,130-i))]).summary.ap);
});
test("AOSP and floating endpoints can disagree and the sample phase affects tiny intervals",()=>{
  const n=note(1,2,500,600),tap=track(9,500,502,600);
  tap.ax=Float32Array.of(100,100,100);tap.ay=tap.y;
  assert.equal(run([n],[tap]).summary.Miss,1);
  const a=run([n],[tap],{aosp:false});
  assert.deepEqual(point(a.contacts[0],501),{x:600,y:500});
  assert.ok(a.summary.ap);
  assert.equal(run([n],[tap],{aosp:false,phase:.5}).summary.Miss,1);
});
test("an independent shift sweep includes the last UP and leaves the captured stream unchanged",()=>{
  const {audit}=require("./dispatch.cjs"),key="a".repeat(40);
  const data=strokes(capture({id:5,t:240,ms:20,points:[[400,300],[410,300]]}),key);
  const chart={noise:{blocked:(ms,x,y)=>ms===268&&x===492&&y===360}};
  assert.deepEqual(audit(chart,data),{samples:21,masked:0,first:null});
  const hit=audit(chart,data,8);
  assert.equal(hit.masked,1);
  assert.deepEqual([hit.first.t,hit.first.x,hit.first.y],[268,492,360]);
  assert.equal(audit(chart,data,-8).masked,0);
  assert.equal(data.tracks[0].a,240);
  const n=note(5,1,240,480),first=run([n],data.tracks,{offset:8});
  assert.equal(first.judgments[0].delta,8);
  assert.equal(run([n],data.tracks).judgments[0].delta,0);
});
test("invalid settings and truncated files fail closed",async()=>{
  assert.throws(()=>run([],[],{perfect:RULES.good+1}));
  assert.throws(()=>run([],[],{fps:0}));
  await assert.rejects(()=>importTrack(new Uint8Array([0,1]),"invalid"));
  await assert.rejects(()=>importTrack(new Uint8Array(2048),"invalid"));
});
