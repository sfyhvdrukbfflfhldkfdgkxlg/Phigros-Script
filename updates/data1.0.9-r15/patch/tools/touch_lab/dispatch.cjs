/* Convert StrokeDescription continuations to physical contacts, then replay with the same judge.
 * No intended hit IDs are present in a StrokeDescription. Distance and timing are the only inputs.
 */
"use strict";
const fs=require("node:fs"),path=require("node:path");
const data=require("./decode.js"),engine=require("./engine.js"),ix=require("./chapter9.json");
const {strokes}=data;
function audit(chart,input,offset=0){
  // Include the UP coordinate and the stationary interval between callbacks.
  let samples=0,masked=0,first=null;
  for(const tr of input.tracks)for(let i=0;i<tr.ax.length;i++){
    const t=tr.a+i+offset,x=tr.ax[i],y=tr.ay[i];
    samples++;
    if(chart.noise.blocked(t,x,y)){
      masked++;first??={t,x,y,contact:-tr.id};
    }
  }
  return {samples,masked,first};
}
async function main(){
  const params=process.argv.slice(2);
  const [lab,folder,file,select="12345678"]=params.filter(x=>!x.startsWith("--"));
  if(!file||!/^[1-8]+$/.test(select))throw Error("Expected LAB TRACE_DIRECTORY REPORT.json [12345678] [--matrix] [--audit] [--csv] [--embedded] [--timing]");
  fs.mkdirSync(path.dirname(file),{recursive:true});
  const catalog=JSON.parse(fs.readFileSync(path.join(lab,"catalog.js"),"utf8").trim().slice("window.LAB_CATALOG=".length,-1));
  const rows=[];
  for(const [j,row] of ix.entries()){
    if(!select.includes(String(j+1)))continue;
    const e=catalog.find(e=>e.id===row.sha1);
    if(!e||e.diff!=="AT"||e.name!==row.title)throw Error("Wrong Chapter IX chart");
    const cases=fs.readFileSync(path.join(lab,"data",row.sha1+".js"),"ascii");
    const c=await data.decode(cases.split("'")[3],e);
    const bytes=fs.readFileSync(path.join(folder,e.id+".strokes"));
    const input=strokes(bytes,e.id);
    const trace=await data.hash(bytes);
    if(params.includes("--embedded")&&!c.captures.some(x=>x.digest===trace))
      throw Error("The recorded output differs from the displayed example for "+e.name);
    if(rows.length&&["w","h","dpi","callbackMs"].some(field=>rows[0].display[field]!==input.geometry[field]))
      throw Error("Mismatched display or callback profiles in "+folder);
    const r=engine.simulate(c,input);
    const cache=[c.plans[2],c.plans[4]].find(plan=>plan&&plan.geometry.w===input.geometry.w&&plan.geometry.h===input.geometry.h);
    const before=cache&&engine.simulate(c,cache);
    const errors=r.judgments.filter(q=>q.grade!=="Perfect").map(q=>{
      const expected=before?.judgments.find(v=>v.note===q.note);
      const n=q.note;
      return {n:n.id,k:n.k,t:n.t,end:n.end,grade:q.grade,delta:q.delta,down:q.c?.a,up:q.c?.b,
        source:expected?.c?.id,planned:expected?.c?.a,expectedUntil:expected?.c?.b,contact:q.c?.serial,lost:q.lost};
    });
    const blocked=r.events.filter(e=>e.kind==="noise").map(e=>({t:e.t,a:e.c.a,b:e.c.b,x:e.p.x,y:e.p.y}));
    const s=r.summary;
    const metrics={...s};
    for(const key of ["steals","risks","first8","flickRisks","flickFirst8","flickSteals","restarts"])delete metrics[key];
    const checks=[];
    if(params.includes("--matrix")){
      for(const phase of [0,.5])for(const fps of [60,90,120,144,240]){
        const sim=fps===120&&phase===0?r:engine.simulate(c,input,{fps,phase});
        const {ap,Perfect,Good,Bad,Miss,blocked,excess}=sim.summary;
        checks.push({fps,phase,ap,Perfect,Good,Bad,Miss,blocked,excess,
          failures:sim.judgments.filter(h=>h.grade!=="Perfect").map(h=>({id:h.note.id,t:h.note.t,grade:h.grade,delta:h.delta}))});
      }
    }
    const sweep=params.includes("--audit")?audit(c,input):undefined;
    // Diagnostic only. Delay the entire recorded stream, keeping intervals, judgement
    // windows, callback pauses and chart time unchanged. Never fit a shift to a score.
    const timing=params.includes("--timing")?[-16,-12,-8,-4,-2,-1,0,1,2,4,8,12,16].map(offset=>{
      const run=offset===0?r:engine.simulate(c,input,{offset});
      const {ap,Perfect,Good,Bad,Miss,blocked,excess}=run.summary;
      const scan=offset===0&&sweep?sweep:audit(c,input,offset);
      const hit=run.judgments.find(x=>x.grade!=="Perfect");
      return {offset,ap,Perfect,Good,Bad,Miss,blocked,excess,masked:scan.masked,firstMasked:scan.first,
        firstError:hit?{id:hit.note.id,grade:hit.grade,t:hit.lost??hit.t}:null};
    }):undefined;
    if(params.includes("--csv")){
      const lines=["id,type,hit_ms,end_ms,judge_ms,delta_ms,distance_px,grade,contact,down_ms,up_ms,hold_lost_ms"];
      for(const h of r.judgments)lines.push([h.note.id,engine.KIND[h.note.k],h.note.t,h.note.end,
        h.t,h.delta,h.d?.toFixed(4),h.grade,h.c?.serial,h.c?.a,h.c?.b,h.lost].join(","));
      fs.writeFileSync(path.join(path.dirname(file),path.parse(file).name+"-"+(j+1)+".csv"),lines.join("\n")+"\n");
    }
    rows.push({title:row.title,sha1:row.sha1,source:c.source,trace,profile:r.opt,
      display:input.geometry,summary:metrics,errors,blocked,checks,sweep,timing});
    console.log(row.title,s.Perfect+"/"+s.count,"G/B/M",s.Good,s.Bad,s.Miss,"blocked",s.blocked,"cap",s.excess);
  }
  fs.writeFileSync(file,JSON.stringify(rows,null,2)+"\n");
  if(!rows.length||rows.some(e=>!e.summary.ap||e.summary.blocked||e.summary.excess||
       e.sweep?.masked||e.checks.some(c=>!c.ap||c.blocked||c.excess)))process.exitCode=1;
}
if(require.main===module)main().catch(e=>{console.error(e);process.exitCode=2});
module.exports={strokes,audit};
