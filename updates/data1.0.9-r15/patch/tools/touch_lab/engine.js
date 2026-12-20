/* Independent input simulation. IDs from the script are used only in diagnostics. */
(function(scope){
"use strict";
const {pose,bin,W,H}=typeof module!=="undefined"?require("./decode.js"):scope.TouchData;
const RULES=Object.freeze({fps:120,phase:0,offset:0,aosp:true,perfect:80,good:160,bad:180,
  half:W*.118125,drag:80,flick:80,minSpeed:1.10,holdGap:50,release:80,noise:true,capacity:10});
const KIND=["","TAP","DRAG","HOLD","FLICK"];
function distance(note,p,ms){
  const q=pose(note,ms);
  if(!q||!p||!Number.isFinite(p.x)||!Number.isFinite(p.y))return Infinity;
  return Math.abs((p.x-q.x)*q.ny-(p.y-q.y)*q.nx)/Math.hypot(q.nx,q.ny);
}
// Project the entire reachable rectangle onto the strip normal. This is
// evidence for a lost hold only. It never changes the matching or the grade.
function offscreen(note,at,half,g){
  const rect=g&&Number.isFinite(g.minX)?
    [(g.minX-g.left)*W/g.w,(g.maxX-g.left)*W/g.w,(g.minY-g.top)*H/g.h,(g.maxY-g.top)*H/g.h]:
    [0,W,0,H];
  const [l,r,t,b]=rect,cx=(l+r)/2,cy=(t+b)/2;
  function nearest(ms){
    const q=pose(note,ms);
    if(!q)return NaN;
    const d=Math.abs((cx-q.x)*q.ny-(cy-q.y)*q.nx);
    const span=.5*((r-l)*Math.abs(q.ny)+(b-t)*Math.abs(q.nx));
    return Math.max(0,d-span)/Math.hypot(q.nx,q.ny);
  }
  const px=nearest(at);
  if(!(px>half))return;
  let from=at,to=at;
  while(from>note.t&&nearest(from-1)>half)from--;
  while(to<note.end&&nearest(to+1)>half)to++;
  return {from,to,closestPx:px,half};
}
function point(contact,t){
  const i=Math.max(contact.first,Math.min(contact.last,Math.round(t-contact.origin)));
  return {x:contact.x[i],y:contact.y[i]};
}
function split(plan,opt){
  const contacts=[];
  for(const tr of plan.tracks){
    const x=opt.aosp&&tr.ax?tr.ax:tr.x,y=opt.aosp&&tr.ay?tr.ay:tr.y,base=tr.a+opt.offset;
    let first=-1;
    for(let i=0;i<=x.length;i++){
      let present=i<x.length&&Number.isFinite(x[i])&&Number.isFinite(y[i]);
      if(first>=0&&(!present||!tr.links[i])){
        let last=i-1,up=base+Math.min(i,x.length-1);
        if(up>base+first)contacts.push({id:tr.id,first,last,origin:base,a:base+first,b:up,x,y,blocked:Infinity});
        first=-1;
      }
      if(first<0&&present)first=i;
    }
  }
  contacts.sort((p,q)=>p.a-q.a||p.x[p.first]-q.x[q.first]||p.y[p.first]-q.y[q.first]);
  contacts.forEach((c,i)=>c.serial=i);
  return contacts;
}
function inRange(notes,a,b){
  let i=bin(notes,a-1,"t"),out=[];
  for(;i<notes.length&&notes[i].t<=b;i++)out.push(notes[i]);
  return out;
}
// Bipartite matching only within the current input instant. No later touch is visible.
function match(rows){
  const used=new Map(),picked=new Map();
  function claim(i,seen){
    for(const e of rows[i].edges){
      if(seen.has(e.note))continue;
      seen.add(e.note);
      const old=used.get(e.note);
      if(old===undefined||claim(old,seen)){
        used.set(e.note,i);picked.set(i,e);return true;
      }
    }
    return false;
  }
  const order=rows.map((r,i)=>i).sort((i,j)=>rows[i].edges.length-rows[j].edges.length||
      (rows[i].edges[0]?.cost??Infinity)-(rows[j].edges[0]?.cost??Infinity));
  for(const i of order)claim(i,new Set());
  return picked;
}
function simulate(chart,plan,options={}){
  const opt={...RULES,...options};
  if(!(opt.fps>=30&&opt.fps<=1000&&opt.half>0&&opt.half<=500&&opt.perfect>0&&opt.perfect<=opt.good
      &&opt.good<=opt.bad&&opt.bad<=240&&opt.good<=180&&Math.abs(opt.offset)<=500))throw Error("Invalid simulation settings");
  const contacts=split(plan,opt),notes=chart.notes,events=[],hits=new Map();
  const heads=notes.filter(n=>n.k===1||n.k===3),drags=notes.filter(n=>n.k===2),flicks=notes.filter(n=>n.k===4);
  const event=(kind,t,c,n,extra={})=>events.push({kind,t,c,n,...extra});
  function judge(note,c,t,grade,d,extra={}){
    hits.set(note,{note,c,t,grade,delta:t-note.t,d,...extra});
  }
  let peak=0,excess=0,blocked=0,restarts=0,unused=0,risks=0,first8=0,steals=0;
  let flickRisks=0,flickFirst8=0,flickSteals=0;
  const active=[],motion=new Map(),holding=new Set();
  const frame=n=>Math.round((n+opt.phase)*1000/opt.fps);
  let start=Math.min(0,contacts[0]?.a??0,notes[0]?.t??0)-1;
  let end=Math.max(chart.end+220,...[contacts.reduce((a,c)=>Math.max(c.b,a),0)]);
  let index=0,tick=Math.floor(start*opt.fps/1000)-1;
  // A blocked DOWN or MOVE invalidates that contact until its UP.
  function checkMask(c,p,t){
    if(c.blocked<=t)return true;
    if(opt.noise&&chart.noise.blocked(t,p.x,p.y)){
      c.blocked=t;blocked++;event("noise",t,c,null,{p});return true;
    }
    return false;
  }
  function clicks(group){
    let t=group[0].a,rows=[];
    const close=inRange(heads,t-opt.good,t+opt.bad);
    for(const c of group){
      const p=point(c,t);
      if(c.rejected||checkMask(c,p,t))continue;
      const edges=[];
      for(const n of close){
        if(hits.has(n)||n.k===3&&n.t>t+opt.good)continue;
        const d=distance(n,p,t);
        if(d<=opt.half)edges.push({note:n,d,cost:Math.abs(t-n.t)+d/(opt.half+1)});
      }
      edges.sort((a,b)=>a.cost-b.cost);
      rows.push({c,edges});
    }
    const matchAtTime=match(rows);
    rows.forEach(({c},i)=>{
      const edge=matchAtTime.get(i);
      if(!edge){unused++;return}
      const {note:n,d}=edge,dt=t-n.t;
      const grade=Math.abs(dt)<=opt.perfect?"Perfect":Math.abs(dt)<=opt.good?"Good":"Bad";
      judge(n,c,t,grade,d);
      if(n.k===3)holding.add({note:n,last:t});
    });
  }
  function sample(t){
    const fingers=[];
    for(const c of active){
      if(c.rejected||c.blocked<=t)continue;
      const p=point(c,t);
      if(checkMask(c,p,t))continue;
      fingers.push({c,p});
    }
    for(const h of holding){
      const n=h.note;
      if(t>=n.end){holding.delete(h);continue}
      if(t-h.last>opt.holdGap&&n.end-h.last>opt.release){
        let result=hits.get(n);
        result.grade="Miss";result.lost=h.last+opt.holdGap;result.gapFrom=h.last;
        holding.delete(h);continue;
      }
      if(fingers.some(f=>distance(n,f.p,t)<=opt.half))h.last=t;
    }
    if(!fingers.length)return;
    // Drag notes only need an active touch. One finger can cover adjacent
    // notes on the same line. Keep the closest valid input frame as evidence.
    for(const n of inRange(drags,t-opt.drag,t+opt.drag)){
      const prev=hits.get(n);
      if(prev&&Math.abs(prev.delta)<=Math.abs(t-n.t))continue;
      let d=Infinity,chosen;
      for(const f of fingers){const error=distance(n,f.p,t);if(error<d){d=error;chosen=f.c}}
      if(d<=opt.half)judge(n,chosen,t,"Perfect",d);
    }
    const nearby=inRange(flicks,t-opt.flick,t+opt.flick);
    const rows=[];
    for(const {c,p} of fingers){
      let m=motion.get(c);
      if(!m){
        const down=point(c,c.a);
        m={p:down,t:c.a,armed:true,vx:0,vy:0};motion.set(c,m);
      }
      if(t<=m.t)continue;
      let dx=p.x-m.p.x,dy=p.y-m.p.y,dt=t-m.t,speed=Math.hypot(dx,dy)/dt;
      m.t=t;m.p=p;
      if(speed<opt.minSpeed*.48||dx*m.vx+dy*m.vy<0)m.armed=true;
      m.vx=dx;m.vy=dy;
      if(!m.armed||speed<opt.minSpeed||Math.hypot(dx,dy)<2)continue;
      let edges=[];
      for(const n of nearby)if(!hits.has(n)){
        const d=distance(n,p,t);
        if(d<=opt.half)edges.push({note:n,d,cost:Math.abs(t-n.t)+d/(opt.half+1)});
      }
      if(edges.length){edges.sort((a,b)=>a.cost-b.cost);rows.push({c,edges,m,speed})}
    }
    for(const [i,e] of match(rows)){
      let r=rows[i];r.m.armed=false;
      judge(e.note,r.c,t,"Perfect",e.d,{speed:r.speed});
    }
  }
  while(index<contacts.length||frame(tick)<=end){
    const at=frame(tick),down=index<contacts.length?contacts[index].a:Infinity,t=Math.min(at,down);
    for(let i=active.length-1;i>=0;i--)if(active[i].b<=t){
      motion.delete(active[i]);active.splice(i,1);
    }
    if(t===down){
      const group=[];
      while(index<contacts.length&&contacts[index].a===t){
        const c=contacts[index++];
        if(c.first>0){restarts++;event("resume",c.a,c,null)}
        if(active.length>=opt.capacity){c.rejected=true;excess++;event("capacity",t,c,null)}
        else active.push(c);
        group.push(c);
      }
      peak=Math.max(peak,active.length);
      clicks(group);
    }
    if(t===at){sample(t);tick++}
  }
  // Source IDs only enter this evidence pass. Removing them cannot change a grade.
  for(const c of contacts){
    const src=chart.byId.get(c.id);
    if((src?.k!==2&&src?.k!==4)||c.first!==0)continue;
    const flick=src.k===4;
    let downRisk,frameRisk;
    for(const n of inRange(heads,c.a-18,c.a+220)){
      if(n.k!==1)continue;
      for(let t=c.a;t<=Math.min(c.a+8,c.b-1);t++){
        const d=distance(n,point(c,t),t);
        if(d>W*.119+2)continue;
        if(!frameRisk||t<frameRisk.t||t===frameRisk.t&&d<frameRisk.d)frameRisk={n,d,t};
        if(t===c.a&&(!downRisk||d<downRisk.d))downRisk={n,d,t};
        break;
      }
    }
    if(downRisk){if(flick)flickRisks++;else risks++}
    if(frameRisk){
      if(flick)flickFirst8++;else first8++;
      event(downRisk?"overlap":"approach",frameRisk.t,c,frameRisk.n,{d:frameRisk.d,sourceType:src.k});
    }
  }
  let counts={Perfect:0,Good:0,Bad:0,Miss:0},chain=0,maxCombo=0,byType=[0,0,0,0,0];
  const judgments=[];
  for(const n of notes){
    const hit=hits.get(n)||{note:n,grade:"Miss",t:n.t};
    judgments.push(hit);counts[hit.grade]++;byType[n.k]++;
    if(hit.grade==="Perfect"||hit.grade==="Good"){chain++;maxCombo=Math.max(maxCombo,chain)}else chain=0;
    if(hit.lost!==undefined)hit.offscreen=offscreen(n,hit.lost,opt.half,plan.geometry);
    if(hit.grade!=="Perfect")event(hit.lost!==undefined?"hold":hit.grade.toLowerCase(),hit.lost??hit.t,hit.c,n,{hit});
    if(hit.c&&n.k===1){
      const sourceType=chart.byId.get(hit.c.id)?.k;
      if(sourceType===2||sourceType===4){
        if(sourceType===4)flickSteals++;else steals++;
        event("steal",hit.t,hit.c,n,{hit,sourceType});
      }
    }
  }
  const count=notes.length;
  const ap=count>0&&counts.Perfect===count&&!plan.omitted&&!excess;
  const score=count?Math.round((900000*(counts.Perfect+.65*counts.Good)+100000*maxCombo)/count):0;
  const summary={count,ap,score,...counts,maxCombo,byType,peak,excess,blocked,restarts,risks,first8,steals,flickRisks,flickFirst8,flickSteals,unused,downs:contacts.length,omitted:plan.omitted};
  events.sort((a,b)=>a.t-b.t);
  return {opt,summary,contacts,events,judgments,end};
}
const mod={RULES,KIND,point,distance,split,simulate};
if(typeof module!=="undefined")module.exports=mod;else scope.TouchEngine=mod;
})(globalThis);
