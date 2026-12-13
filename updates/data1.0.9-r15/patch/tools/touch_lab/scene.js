/* Original diagnostic view. No game assets, music or game UI. */
(function(){
"use strict";
const {W,H,pose}=TouchData,{point,KIND}=TouchEngine;
const colors=["#fff","#6eb9ff","#ffcf57","#6ee8c2","#ff91b4"];
const back=document.createElement("canvas"),mask=document.createElement("canvas"),subtract=document.createElement("canvas");
back.width=W;back.height=H;
mask.width=subtract.width=W/2;mask.height=subtract.height=H/2;
const b=back.getContext("2d");
let glow=b.createRadialGradient(W*.52,H*.48,15,W/2,H/2,1100);
glow.addColorStop(0,"#21365a");glow.addColorStop(1,"#0e192d");b.fillStyle=glow;b.fillRect(0,0,W,H);
b.lineWidth=1.5;
for(let i=0;i<=16;i++)line(b,i*120,0,i*120,H,"#adc6ff16");
for(let j=0;j<=9;j++)line(b,0,j*120,W,j*120,"#adc6ff16");
for(let i=1;i<16;i++)for(let j=1;j<9;j++){
  let x=i*120,y=j*120;line(b,x-6,y,x+6,y,"#a3bff53b");line(b,x,y-6,x,y+6,"#a3bff53b");
}
b.lineWidth=2;b.setLineDash([12,12]);line(b,0,H/2,W,H/2,"#93aede42");line(b,W/2,0,W/2,H,"#93aede42");
function line(g,x,y,u,v,color){g.strokeStyle=color;g.beginPath();g.moveTo(x,y);g.lineTo(u,v);g.stroke()}
const labels=[];
function label(g,x,y,text,color,bg="#142138ef"){
  g.save();g.font="600 25px Consolas,monospace";g.textBaseline="middle";
  const w=g.measureText(text).width+27;
  x=Math.min(W-w-10,Math.max(10,x));y=Math.min(H-52,Math.max(10,y));
  for(const delta of [0,52,-52,104,-104,156,-156,208,-208]){
    const top=y+delta;
    if(top>=10&&top<=H-52&&!labels.some(r=>Math.abs(top-r.y)<46&&x<r.x+r.w+5&&x+w+5>r.x)){
      y=top;break;
    }
  }
  labels.push({x,y,w});
  g.fillStyle=bg;g.beginPath();g.roundRect(x,y,w,43,9);g.fill();g.fillStyle=color;g.fillText(text,x+13,y+22);g.restore();
}
function zones(g,noise,t){
  const shapes=noise.at(t);if(!shapes.length)return;
  const m=mask.getContext("2d"),u=subtract.getContext("2d",{willReadFrequently:true});
  m.resetTransform();m.clearRect(0,0,mask.width,mask.height);m.globalCompositeOperation="source-over";m.fillStyle="#fff";
  let inverted=0;
  for(const p of shapes)if(p.sub)inverted++;
  const count=inverted>1&&noise.mode===2;
  if(inverted){
    u.resetTransform();u.clearRect(0,0,mask.width,mask.height);
    u.globalCompositeOperation=count?"lighter":"xor";u.fillStyle=count?"rgb(1,0,0)":"#fff";
  }
  for(const p of shapes){
    const a=p.sub?u:m;
    a.setTransform(.5*p.c,-.5*p.s,.5*p.s,.5*p.c,p.x/2,p.y/2);
    a.fillRect(-p.w,-p.h,2*p.w,2*p.h);
  }
  m.resetTransform();
  if(inverted){
    if(count){
      let d=u.getImageData(0,0,mask.width,mask.height);
      for(let j=0;j<d.data.length;j+=4)d.data[j+3]=d.data[j]===1?255:0;
      u.putImageData(d,0,0);
    }
    m.globalCompositeOperation="xor";m.drawImage(subtract,0,0);
  }
  m.globalCompositeOperation="source-in";m.fillStyle="#eb554f68";m.fillRect(0,0,mask.width,mask.height);
  m.globalCompositeOperation="source-atop";m.lineWidth=2;
  for(let j=-mask.height;j<mask.width;j+=19)line(m,j,mask.height,j+mask.height,0,"#ffaba23b");
  g.drawImage(mask,0,0,W,H);
}
function band(g,n,t,opt,selected){
  const q=pose(n,t);if(!q)return;
  const l=Math.hypot(q.nx,q.ny);if(!l)return;
  const nx=q.nx/l,ny=q.ny/l,dx=ny,dy=-nx,color=colors[n.k];
  const x=q.x,y=q.y,k=(W/2-x)*nx+(H/2-y)*ny,ox=x+nx*k,oy=y+ny*k;
  const closeness=Math.max(.1,1-Math.abs(n.t-t)/220);
  g.save();
  g.globalAlpha=selected?1:.24+closeness*.63;
  g.lineWidth=opt.half*2;
  line(g,ox-nx*2500,oy-ny*2500,ox+nx*2500,oy+ny*2500,color+(selected?"2c":"12"));
  g.lineWidth=selected?3:1.8;
  for(const side of [-1,1]){
    const ax=ox+side*dx*opt.half,ay=oy+side*dy*opt.half;
    line(g,ax-nx*2500,ay-ny*2500,ax+nx*2500,ay+ny*2500,color+(selected?"ab":"36"))
  }
  g.setLineDash([12,11]);line(g,ox-nx*2500,oy-ny*2500,ox+nx*2500,oy+ny*2500,color+"96");g.setLineDash([]);
  if(x>=-70&&x<W+70&&y>=-70&&y<H+70){
    g.lineWidth=selected?9:6;g.lineCap="round";
    line(g,x-dx*67,y-dy*67,x+dx*67,y+dy*67,color);
    g.fillStyle=color;g.beginPath();g.arc(x,y,selected?12:9,0,Math.PI*2);g.fill();
    if(selected||closeness>.8)label(g,x+24,y-70,KIND[n.k]+"  #"+n.id,color);
  }else if(selected){
    const tx=Math.max(20,Math.min(W-160,ox)),ty=Math.max(65,Math.min(H-80,oy));
    label(g,tx,ty,KIND[n.k]+"  #"+n.id,color);
  }
  g.restore();
}
function circle(g,x,y,r,color,fill){
  g.beginPath();g.arc(x,y,r,0,Math.PI*2);
  if(fill){g.fillStyle=fill;g.fill()}
  g.strokeStyle=color;g.stroke();
}
function finger(g,c,t,ghost,selected){
  const a=Math.max(c.a,t-65),b=Math.min(c.b-1,t+34);
  if(a>b)return;
  let now=Math.min(b,Math.max(a,t)),p=point(c,now),live=c.a<=t&&t<c.b;
  const color=c.rejected||c.blocked<=t?"#ff6557":ghost?"#fe9498":"#ffffff";
  g.save();g.lineCap="round";g.lineJoin="round";
  g.globalAlpha=live?1:Math.max(.15,.68-Math.abs(t-now)/90);
  for(const [u,v,future]of [[a,now,false],[now,b,true]]){
    g.lineWidth=selected?6:4;g.strokeStyle=color+(future?"a3":"ba");g.setLineDash(future||ghost?[9,10]:[]);
    g.beginPath();for(let i=u;i<=v;i++){let q=point(c,i);g.lineTo(q.x,q.y)}g.stroke();
  }
  g.setLineDash(ghost?[10,7]:[]);g.lineWidth=4;
  if(live||selected){
    if(!ghost){g.shadowColor="#81e1ff88";g.shadowBlur=16}
    circle(g,p.x,p.y,selected?34:25,color,color+"26");
    if(!ghost)circle(g,p.x,p.y,6,color,"white");
    if(selected||live&&!ghost)label(g,p.x+38,p.y+16,(ghost?"REF ":"")+"#"+Math.abs(c.id)+"  "+(now===c.a?"DOWN":now===c.b-1?"UP":"+"+(now-c.a)),color);
  }
  g.restore();
}
function render(canvas,chart,result,other,t,selected,bounds){
  labels.length=0;
  const g=canvas.getContext("2d");g.drawImage(back,0,0);
  if(result.opt.noise)zones(g,chart.noise,t);
  if(bounds&&Number.isFinite(bounds.minX)){
    const a=(bounds.minX-bounds.left)*W/bounds.w,b=(bounds.minY-bounds.top)*H/bounds.h;
    const w=(bounds.maxX-bounds.minX+1)*W/bounds.w,h=(bounds.maxY-bounds.minY+1)*H/bounds.h;
    g.save();g.fillStyle="#030d22a6";
    g.beginPath();g.rect(0,0,W,H);g.rect(a,b,w,h);g.fill("evenodd");
    g.strokeStyle="#d5e2f040";g.lineWidth=2;g.setLineDash([12,8]);g.strokeRect(a,b,w,h);g.restore();
  }
  const focus=selected?.n,src=chart.byId.get(selected?.c?.id);
  const candidates=chart.notes.filter(n=>n.t<=t+185&&Math.max(n.t+74,n.end)>=t);
  for(const n of candidates)if(n!==focus&&n!==src)band(g,n,t,result.opt,false);
  if(src&&src!==focus&&src.t-t<240&&src.end>=t-165)band(g,src,t,result.opt,true);
  if(focus&&focus.t-t<=240&&focus.end>=t-170)band(g,focus,t,result.opt,true);
  if(other)for(const c of other.contacts)if(c.b>t-64&&c.a<=t+34)
    finger(g,c,t,true,c.id===selected?.c?.id||other===selected?.run&&c===selected.c);
  for(const c of result.contacts)if(c.b>t-64&&c.a<=t+34)finger(g,c,t,false,c.id===selected?.c?.id);
  if(selected?.kind==="probe"&&t>=selected.t&&t<=selected.until){
    const p=point(selected.c,t);
    circle(g,p.x,p.y,36,"#ff785f","#ff785f44");
    circle(g,p.x,p.y,7,"#fff","#ff574b");
    label(g,p.x+42,p.y-26,t===selected.c.b?"UP · 1 ms":"1 ms","#ffb294");
  }
  if(selected?.c&&selected.n&&selected.c.a<=t&&t<selected.c.b&&Math.abs(t-selected.t)<32&&(!selected.ref||other)){
    const c=selected.c,q=pose(selected.n,t);
    if(q){
      const p=point(c,t),nx=q.nx,ny=q.ny,d=((p.x-q.x)*ny-(p.y-q.y)*nx)/(nx*nx+ny*ny);
      g.save();g.setLineDash([8,6]);g.lineWidth=3;
      line(g,p.x,p.y,p.x-ny*d,p.y+nx*d,"#ffe5a5");g.restore();
    }
  }
}
function overview(canvas,chart,events,end){
  const w=Math.round(canvas.getBoundingClientRect().width*2),h=88;
  if(w<1)return;canvas.width=w;canvas.height=h;const g=canvas.getContext("2d");
  const bars=new Uint16Array(Math.ceil(w/6)+1);
  let max=1;for(const n of chart.notes)max=Math.max(max,++bars[Math.max(0,Math.floor(n.t*w/end/6))]);
  g.fillStyle="#a4b7e0";
  bars.forEach((n,i)=>{let size=4+60*Math.sqrt(n/max);g.fillRect(i*6,h-size-3,4,size)});
  for(const e of events){
    if(e.kind==="note")continue;
    g.fillStyle=e.ref?"#5469ce":e.kind==="resume"?"#657a9c":"#d85245";
    g.fillRect(Math.max(0,Math.round(e.t/end*w)-2),0,4,28);
  }
}
window.TouchScene={render,overview};
})();
