/* Reproduce each score from physical contacts. No song-specific rules or expected grades. */
"use strict";
const fs = require("node:fs"), path = require("node:path"), crypto = require("node:crypto"), assert = require("node:assert/strict");
const {isDeepStrictEqual}=require("node:util");
const data=require("./decode.js"), engine=require("./engine.js"), target=require("./chapter9.json");
const sha=b=>crypto.createHash("sha256").update(b).digest("hex");
const params=process.argv.slice(2);
function arg(name,fallback){const i=params.indexOf("--"+name);return i<0?fallback:params[i+1]}
const dir=arg("lab","."),out=arg("report","verification"),device=arg("device"),partial=params.includes("--partial");
const reference=arg("reference");
const probes=arg("masks");
const portable=params.includes("--portable"),members=arg("members");
const secondary=params.includes("--secondary");
function compareMasks(chart,file){
  const b=fs.readFileSync(file);
  assert.equal(b.length%9,0,"Truncated mask probes");
  let blocked=0,disagreements=0,first=null;
  for(let p=0;p<b.length;p+=9){
    const t=b.readInt32BE(p),x=b.readUInt16BE(p+4),y=b.readUInt16BE(p+6);
    const expected=b[p+8]===1,actual=chart.noise.blocked(t,x,y);
    if(expected)blocked++;
    if(actual!==expected){
      if(!first)first={t,x,y,expected,actual};
      disagreements++;
    }
  }
  return {tested:b.length/9,blocked,disagreements,first};
}
// Check every ms separately from the simulated input sampling rate, including both backends.
function audit(c,plan,aosp){
  let samples=0,masked=0,invalid=0,first=null;
  const g=plan.geometry;
  for(const contact of engine.split(plan,{...engine.RULES,aosp})){
    for(let t=contact.a;t<contact.b;t++){
      const p=engine.point(contact,t);
      samples++;
      if(c.noise.blocked(t,p.x,p.y)){
        masked++;
        if(!first)first={time:t,contact:contact.serial,source:contact.id,...p};
      }
      const x=p.x*g.w/data.W+g.left,y=p.y*g.h/data.H+g.top;
      if(x<g.minX-.001||x>g.maxX+.001||y<g.minY-.001||y>g.maxY+.001)invalid++;
    }
  }
  return {aosp,samples,masked,invalid,first};
}
function catalog(){
  const text=fs.readFileSync(path.join(dir,"catalog.js"),"utf8").trim();
  assert.ok(text.startsWith("window.LAB_CATALOG=")&&text.endsWith(";"));
  return JSON.parse(text.slice(text.indexOf("=")+1,-1));
}
async function read(entry){
  assert.match(entry.id,/^(?:[a-f0-9]{40}|local)$/);
  const raw=fs.readFileSync(path.join(dir,"data",entry.id+".js"),"ascii").trim();
  const prefix="TouchLabInput('"+entry.id+"','";
  assert.ok(raw.startsWith(prefix)&&raw.endsWith("');"));
  return data.decode(raw.slice(prefix.length,-3),entry);
}
function noteResults(run){
  return ["id,type,hit_ms,end_ms,judge_ms,delta_ms,distance_px,grade,contact,source_id,hold_lost_ms",
    ...run.judgments.map(h=>[h.note.id,engine.KIND[h.note.k],h.note.t,h.note.end,h.t,h.delta,h.d?.toFixed(4),h.grade,
      h.c?.serial,h.c?.id,h.lost].join(","))].join("\n")+"\n";
}
async function main(){
  const list=catalog(),output=[];
  if(params.includes("--members")&&(!members||members.startsWith("--")||!portable))
    throw Error("Use --portable --members <compiled member directory>");
  if(portable&&(device||reference))throw Error("--portable cannot be combined with device archives");
  if(secondary&&(portable||params.includes("--external")))throw Error("Select the second embedded profile or an external one");
  assert.equal(new Set(list.map(e=>e.id)).size,list.length,"Duplicate catalog entries");
  fs.mkdirSync(out,{recursive:true});
  const chartId=arg("chart"),all=params.includes("--all");
  if(params.includes("--chart")&&(all||!list.some(e=>e.id===chartId)))
    throw Error("Select an existing catalog ID with --chart, or use --all");
  const group=arg("chart-list"),window=Number(arg("flick-window",engine.RULES.flick));
  if(!Number.isInteger(window)||window<1||window>240)
    throw Error("--flick-window needs an integer from 1 to 240 ms");
  const options={flick:window};
  let ids;
  if(params.includes("--chart-list")){
    if(!group||group.startsWith("--")||all||chartId)throw Error("Use --chart-list <JSON array of chart IDs> alone as the selector");
    ids=JSON.parse(fs.readFileSync(group,"utf8"));
    const known=new Set(list.map(x=>x.id));
    if(!Array.isArray(ids)||!ids.length||ids.length>list.length||new Set(ids).size!==ids.length||ids.some(id=>!known.has(id)))
      throw Error("Expected distinct catalog IDs in --chart-list");
  }
  const phaseCount=Number(arg("phases",0));
  if(params.includes("--phases")&&(!Number.isInteger(phaseCount)||phaseCount<1||phaseCount>16||
      all||params.includes("--quick")))throw Error("--phases needs 1–16 samples per rate without --all or --quick");
  const rates=[120,60,90,144,240];
  const settings=phaseCount?rates.flatMap(fps=>Array.from({length:phaseCount},(_,i)=>({fps,phase:i/phaseCount}))):[
    ...rates.map(fps=>({fps})),
    ...[60,120,144].map(fps=>({fps,phase:.5})),
    {fps:120,aosp:false}
  ];
  const requested=ids?ids.map(id=>({sha1:id,title:list.find(e=>e.id===id).name})):
    all||chartId?list.filter(e=>all||e.id===chartId).map(e=>({sha1:e.id,title:e.name})):target;
  for(const spec of requested){
    const e=list.find(o=>o.id===spec.sha1);
    if(!e&&partial)continue;
    assert(e,"Missing "+spec.title);
    assert.equal(e.name,spec.title);
    if(!all&&!chartId&&!ids)assert.equal(e.diff,"AT");
    const c=await read(e);
    const slot=secondary?4:2;
    if(secondary&&(!c.plans[4]||!c.plans[5]))throw Error("Missing second display pair for "+e.name);
    let current=portable?c.plans[0]:c.plans[slot]||c.plans[0],prior=portable?c.plans[1]:c.plans[slot+1]||c.plans[1],trackDigest,priorDigest;
    if(members){
      // The chart and prior portable plan come from the same checked case.
      const file=path.join(members,e.id+".ptg.gz");
      if(partial&&!fs.existsSync(file))continue;
      prior=current;
      current=await data.importTrack(fs.readFileSync(file),c.source);
      assert.match(current.settings,/^gesture-clearance-v10\|.*\|portable1$/);
      assert.deepEqual(current.geometry,prior.geometry);
      assert.deepEqual(current.settings.split("|").slice(1),prior.settings.split("|").slice(1));
    }
    if(device){
      const file=path.join(device,e.id+".ptg");
      if(partial&&!fs.existsSync(file))continue;
      const b=fs.readFileSync(file);trackDigest=sha(b);
      current=await data.importTrack(b,c.source);
      assert.match(current.settings,/^gesture-clearance-v10\|.*\|device2$/);
      if(c.plans[slot]&&!params.includes("--external"))assert.equal(c.plans[slot].digest,current.digest,"Stale embedded cache");
      // A reference from the embedded 1920 display is unsuitable for e.g. a 1600 device.
      if(!reference&&prior&&!isDeepStrictEqual(current.geometry,prior.geometry))
        prior=undefined;
    }
    if(reference){
      const b=fs.readFileSync(path.join(reference,e.id+".ptg"));
      priorDigest=sha(b);
      prior=await data.importTrack(b,c.source);
      assert.match(prior.settings,/^gesture-clearance-v8\|.*\|device1$/);
      if(c.plans[slot+1]&&!params.includes("--external"))assert.equal(c.plans[slot+1].digest,prior.digest,"Stale embedded baseline");
      assert.deepEqual(current.geometry,prior.geometry);
      assert.deepEqual(current.settings.split("|").slice(1,-1),prior.settings.split("|").slice(1,-1));
    }
    const run=engine.simulate(c,current,options),before=prior&&engine.simulate(c,prior,options);
    const row={name:e.name,difficulty:e.diff,chart:c.source,member:e.id,case:e.hash,device:trackDigest,
      settings:current.settings,geometry:current.geometry,trackSHA256:current.digest,referenceDevice:priorDigest,
      referenceTrackSHA256:prior?.digest,referenceGeometry:prior?.geometry,referenceSettings:prior?.settings,
      previous:before?.summary,current:run.summary,
      errors:run.judgments.filter(h=>h.grade!=="Perfect").map(h=>({id:h.note.id,type:h.note.k,hit:h.note.t,t:h.t,
          grade:h.grade,lost:h.lost,from:h.gapFrom,source:h.c?.id,delta:h.delta,offscreen:h.offscreen})),checks:[]};
    if(params.includes("--audit"))row.audit=[true,false].map(aosp=>audit(c,current,aosp));
    if(!all){
      if(probes)row.masks=compareMasks(c,path.join(probes,e.id+".bin"));
      // A contact may be aimed at the wrong note. Removing the author's labels must not affect grades.
      const blind=engine.simulate(c,{...current,tracks:current.tracks.map(t=>({...t,id:-1}))},options);
      assert.deepEqual(blind.judgments.map(h=>[h.grade,h.t]),run.judgments.map(h=>[h.grade,h.t]));
      const empty=engine.simulate(c,{tracks:[],omitted:0},options);
      assert.equal(empty.summary.Miss,c.notes.length);
      assert(!empty.summary.ap);
      fs.writeFileSync(path.join(out,e.id+".csv"),noteResults(run));
      const oldCSV=path.join(out,e.id+"-reference.csv");
      if(before)fs.writeFileSync(oldCSV,noteResults(before));
      else if(fs.existsSync(oldCSV))fs.unlinkSync(oldCSV);
      for(const variant of settings.slice(0,params.includes("--quick")?1:settings.length)){
        const result=variant===settings[0]?run:engine.simulate(c,current,{...options,...variant});
        const {fps,phase,aosp}=result.opt;
        row.checks.push({fps,phase,aosp,...result.summary,failures:result.judgments.filter(h=>h.grade!=="Perfect")
          .map(h=>({id:h.note.id,grade:h.grade,t:h.t,src:h.c?.id,lost:h.lost}))});
      }
    }
    output.push(row);
    console.log(e.name,e.diff,run.summary.Perfect+"/"+run.summary.count,
      "G/B/M",run.summary.Good,run.summary.Bad,run.summary.Miss,"noise",run.summary.blocked,
      "dragSteals",run.summary.steals,"flickSteals",run.summary.flickSteals,"variants",row.checks.filter(q=>q.ap).length+"/"+row.checks.length);
  }
  const total=k=>output.reduce((n,r)=>n+r.current[k],0);
  const summary={profile:{...engine.RULES,...options},engineSHA256:sha(fs.readFileSync(path.join(__dirname,"engine.js"))),
    readerSHA256:sha(fs.readFileSync(path.join(__dirname,"decode.js"))),
    mode:members?"portable-comparison":portable?"portable":device?"device":"default",
    songs:output.length,AP:output.filter(r=>r.current.ap).length,notes:total("count"),Perfect:total("Perfect"),
    Good:total("Good"),Bad:total("Bad"),Miss:total("Miss"),blocked:total("blocked"),first8:total("first8"),steals:total("steals"),
    flickFirst8:total("flickFirst8"),flickSteals:total("flickSteals")};
  fs.writeFileSync(path.join(out,"report.json"),JSON.stringify({summary,rows:output},null,2)+"\n");
  console.log(JSON.stringify(summary));
  if(!output.length||!partial&&!all&&(summary.AP!==requested.length||summary.songs!==requested.length
     ||output.some(row=>row.checks.some(r=>!r.ap||r.blocked||r.excess)||row.audit?.some(a=>a.invalid||a.masked)
       ||row.masks?.disagreements)))process.exitCode=1;
}
main().catch(e=>{console.error(e);process.exitCode=2});
