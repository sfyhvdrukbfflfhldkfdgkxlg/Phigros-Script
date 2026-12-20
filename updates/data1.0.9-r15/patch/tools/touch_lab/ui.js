/* Touch Lab. All chart and trace processing is local, including imported PTG files. */
(()=>{
"use strict";
const $=id=>document.getElementById(id);
const {simulate,point,RULES,KIND}=TouchEngine;
const list=window.LAB_CATALOG||[];
const chapter=list.filter(e=>e.ix).sort((a,b)=>a.ix-b.ix);
let en=false,chart,version="auto",custom,current,ref,opt={...RULES},items=[],selected;
let now=0,playing=false,frame,last=0,seq=0,batchSeq=0,busy=false;
const tr=(zh,us)=>en?us:zh;
const labels={
  playback:["轨迹回放","Trace viewer"],chapter:["第九章测试","Chapter IX"],import:["导入轨迹","Load trace"],
  export:["导出报告","Export"],rules:["判定设置","Settings"],monitor:["触点监视器","Touch view"],
  ghost:["叠加对照","Overlay"],tap:["点击","Tap"],drag:["滑键","Drag"],holdNote:["长按","Hold"],
  flick:["滑动","Flick"],zone:["噪域","Noise"],finger:["触点","Touch"],simResult:["模拟得分","Simulated score"],
  first8:["首 8 ms · 黄/红","8 ms · Drag/Flick"],steals:["抢蓝 · 黄/红","Tap · Drag/Flick"],blocked:["判定时拦截","Blocked hits"],
  events:["事件定位","Events"],catalog:["选择谱面","Chart library"],
  disclaimer:["离线判定模型 · 分数仅供排查触点，实际判定以游戏内结算为准。","Offline estimates for touch diagnostics. Actual game results may differ."],
  fps:["采样率 (Hz)","Sampling (Hz)"],backend:["坐标模式","Coordinates"],offset:["触点偏移 (ms)","Offset (ms)"],
  phase:["采样相位 (帧)","Phase (frames)"],half:["判定半宽 (px)","Half-width (px)"],
  perfect:["Perfect ±ms","Perfect ±ms"],good:["Good ±ms","Good ±ms"],early:["过早 Bad (ms)","Early Bad (ms)"],
  holdGap:["长按容差 (ms)","Hold gap (ms)"],speed:["滑动速度 (px/ms)","Flick (px/ms)"],noise:["启用噪域判定","Enable noise"],
  reset:["恢复默认","Defaults"],run:["重新模拟","Run simulation"],csv:["逐音符明细 · CSV","Note details · CSV"],
  json:["判定与事件 · JSON","Results & events · JSON"],before:["上一帧","Previous frame"],after:["下一帧","Next frame"],
  play:["播放","Play"],pause:["暂停","Pause"],prevEvt:["上一个事件","Previous event"],nextEvt:["下一个事件","Next event"],
  clock:["输入分秒或毫秒跳转","Jump to mm:ss.mmm or ms"],position:["谱面时间轴","Chart time"],
  choose:["选择谱面","Select chart"],close:["关闭","Close"],version:["轨迹版本","Trace version"],
  noteId:["音符或轨迹编号","Note or source ID"],filter:["事件筛选","Show events"],lang:["切换语言","Change language"],
  auto:["APK 导入缓存","APK cache"],plan:["预计算数据","Portable plan"],old:["旧版轨迹","Earlier plan"],
  custom:["导入的轨迹","Imported trace"],issues:["当前判定异常","Current errors"],risk:["黄键和红键抢蓝风险","Drag / flick risks"],
  mask:["噪域与重连","Noise & restarts"],notes:["全部音符","All notes"],past:["对照版异常","Reference errors"],
  sweep:["逐毫秒扫描噪域","1 ms mask audit"],probe:["触点进入噪域","Masked sample"],
  scanning:["正在逐毫秒核查触点…","Checking contacts every millisecond…"],
  clear:["含抬指末点，未触及噪域。","Clear, including final UP coordinates."],
  none:["没有符合的事件","No matching events"],loading:["正在校验轨迹并模拟…","Checking and simulating…"],
  steal:["黄键抢蓝","Drag claimed tap"],flickSteal:["红键抢蓝","Flick claimed tap"],overlap:["落点重叠","Down overlap"],approach:["接近蓝键","Near tap"],
  resume:["重新按下","New down"],capacity:["触点超限","Touch limit"],hold:["长按中断","Hold break"],
  miss:["未命中","Miss"],bad:["过早触发","Bad"],goodHit:["时间偏差","Good"],block:["触点进入噪域","Blocked touch"],
  here:["当前","Current"],other:["对照","Reference"],select:["选择一条事件查看触点位置","Select an event to inspect contact positions"],
  noContact:["该判定窗口内没有有效输入。","No valid input in the judgement window."],
  instructions:["正偏移会推迟触点。判定带随谱面移动，基准画布为 1920 × 1080。更改参数会同步重算两个版本。","Positive offset delays input. Both traces use the same moving strips on a 1920 × 1080 canvas."],
  wrong:["需要满足 Perfect ≤ Good ≤ Bad。","Use Perfect ≤ Good ≤ Bad."],
  search:["搜索曲名、难度或 IX","Search by title, difficulty or IX"],invalid:["请使用这张谱面的 .ptg、.ptg.gz 或 .strokes 文件。","Choose a .ptg, .ptg.gz or .strokes file for this chart."],
  captured:["无障碍发送模拟","Accessibility output"],
  anonymous:["发送记录只有坐标和时间，无法判断最初想按的是哪种键。","A stroke stream has coordinates and times but no intended note IDs."],
  failed:["读取失败，请解压完整目录后用新版 Edge 或 Chrome 打开。","Read failed. Extract the complete folder and open in a recent Edge or Chrome."],
  loadingBatch:["正在模拟","Testing"],done:["模拟完成","Simulation complete"]
};
const L=k=>labels[k]?.[en?1:0]??k;
function el(tag,text,cls){
  const node=document.createElement(tag);
  if(text!=null)node.textContent=text;
  if(cls)node.className=cls;
  return node;
}
function hint(node,s){node.title=s;node.setAttribute("aria-label",s)}
function error(s=""){$("error").textContent=s;$("error").hidden=!s}
function fmt(ms){
  const m=Math.abs(Math.round(ms)),pad=(n,l=2)=>String(n).padStart(l,"0");
  return (ms<0?"−":"")+pad(Math.floor(m/60000))+":"+pad(Math.floor(m/1000)%60)+"."+pad(m%1000,3);
}
const sign=n=>n===undefined?"—":(n>0?"+":"")+n+" ms";
const nice=n=>n.toLocaleString("en-US");
const diff=e=>[e.diff,e.level].filter(Boolean).join(" ");
const focus=e=>[e.ix?"IX":"",e.name,diff(e)].join(" ").toLowerCase();
function optionList(node,keys,value,fn=L){
  node.replaceChildren(...keys.map(key=>new Option(fn(key),key)));
  node.value=value;
}
const recorded=k=>getTrack(chart,k)?.settings==="TST3";
function name(k){
  if(recorded(k)){
    const g=getTrack(chart,k).geometry;
    return (k==="custom"?L(k):L("captured"))+" · "+g.w+" × "+g.h+" · "+g.callbackMs+" ms";
  }
  if(k==="custom")return L(k);
  const device=["auto","auto2","baseline","baseline2"].includes(k);
  const g=device&&getTrack(chart,k)?.geometry;
  const build=k==="old"||k.startsWith("baseline")?"1.0.5":"1.0.6";
  return build+" · "+L(device?"auto":"plan")+(g?" · "+g.w+" × "+g.h:"");
}
function shortName(k){
  const g=getTrack(chart,k).geometry,size=g.w+"×"+g.h;
  if(recorded(k))return (k==="custom"?tr("导入","File"):tr("无障碍","Output"))+" · "+g.callbackMs+" ms · "+size;
  if(k.startsWith("auto")||k.startsWith("baseline"))
    return (k.startsWith("auto")?"1.0.6":"1.0.5")+" · APK · "+size;
  return name(k);
}
function alt(){
  if(version==="old")return "plan";
  if(version==="auto2")return "baseline2";
  if(version==="baseline2")return "auto2";
  if(version==="baseline")return "auto";
  if(version==="custom"||recorded(version)){
    const incoming=getTrack(chart,version);
    if(incoming.settings.endsWith("|portable1"))return "plan";
    const g=incoming.geometry;
    return ["auto","auto2"].find(key=>{
      const plan=getTrack(chart,key);
      return plan&&plan.geometry.w===g.w&&plan.geometry.h===g.h;
    })||"none";
  }
  return version==="plan"||!chart.plans[3]?"old":"baseline";
}
function language(){
  document.documentElement.lang=en?"en":"zh-CN";
  document.querySelectorAll("[data-i]").forEach(node=>node.textContent=L(node.dataset.i));
  $("lang").textContent=en?"中":"EN";
  $("find").placeholder=L("search");
  $("details").textContent=L("instructions");
  for(const [id,key] of Object.entries({open:"import",export:"export",find:"search",diff:"catalog",noteId:"noteId",options:"rules"}))hint($(id),L(key));
  for(const id of ["lang","before","after","choose","version","position","clock","filter","prevEvt","nextEvt"])hint($(id),L(id));
  $("chapter").hidden=chapter.length!==8;
  $("choose").setAttribute("aria-disabled",String(list.length<2));
  $("choose").querySelector("svg").style.display=list.length<2?"none":"";
  $("librarySize").textContent=nice(list.length)+tr(" 张谱面 · 仅本地"," charts · Offline");
  document.querySelectorAll(".close").forEach(x=>hint(x,L("close")));
  document.querySelector("nav .active").setAttribute("aria-current","page");
  setPlay();
  if(chart){summary();filterList(false);paint()}
}
// Each case is a single local JavaScript callback because file:// cannot fetch sibling blobs.
const loading=new Map();
window.TouchLabInput=(id,input)=>{const active=loading.get(id);if(active)active.bytes=input};
async function read(e){
  if(!/^(?:[a-f0-9]{40}|local)$/.test(e.id))throw Error("Bad chart ID");
  if(window.LAB_EMBEDDED)return TouchData.decode(window.LAB_EMBEDDED[e.id],e);
  if(loading.has(e.id))return loading.get(e.id).task;
  const rec={};
  loading.set(e.id,rec);
  rec.task=new Promise((resolve,reject)=>{
    const script=el("script");
    script.onload=()=>{
      script.remove();
      if(rec.bytes)resolve(TouchData.decode(rec.bytes,e));
      else reject(Error("Missing chart data"));
    };
    script.onerror=()=>{script.remove();reject(Error(e.id))};
    script.src="data/"+e.id+".js";
    document.head.append(script);
  }).finally(()=>loading.delete(e.id));
  return rec.task;
}
function getTrack(c,key){
  if(key.startsWith("sent"))return c.captures[Number(key.slice(4))];
  return ({old:c.plans[1],plan:c.plans[0],auto:c.plans[2]||c.plans[0],baseline:c.plans[3],
    auto2:c.plans[4],baseline2:c.plans[5],custom})[key];
}
function setBusy(flag){
  busy=flag;$("loader").textContent=L("loading");$("loader").hidden=!flag;
  for(const id of ["open","export","play","options","version","chapter"])$(id).disabled=flag||!chart;
}
async function show(e,key="auto"){
  stop();error();const token=++seq;setBusy(true);
  try{
    const next=chart?.info===e?chart:await read(e);
    if(seq!==token)return;
    if(chart!==next){chart=next;custom=null}
    version=key==="auto"&&!chart.plans[2]?"plan":key;
    if(!getTrack(chart,version))version="plan";
    $("noteId").value="";
    compute();
  }catch(ex){
    if(seq===token)error(L("failed")+" "+ex.message);
  }finally{if(seq===token)setBusy(false)}
}
function compute(retain=false){
  stop();
  const a=getTrack(chart,version),b=getTrack(chart,alt());
  current=simulate(chart,a,opt);ref=b?simulate(chart,b,opt):null;
  $("position").max=current.end;
  $("length").textContent=fmt(current.end);
  $("ghost").disabled=!ref;
  summary();
  filterList(!retain);
  paint();
}
function summary(){
  const e=chart.info,s=current.summary;
  const streams=chart.captures.map((_,i)=>"sent"+i).sort((a,b)=>{
    const x=getTrack(chart,a).geometry,y=getTrack(chart,b).geometry;
    return y.w-x.w||x.callbackMs-y.callbackMs;
  });
  const versions=["auto","baseline","auto2","baseline2",...streams,"plan","old","custom"]
    .filter(k=>k==="auto"?chart.plans[2]:getTrack(chart,k));
  optionList($("version"),versions,version,shortName);
  $("version").title=L("version")+" · "+name(version);
  for(const option of $("version").options)option.title=name(option.value);
  $("song").textContent=e.name;$("difficulty").textContent=diff(e);
  $("meta").textContent=[e.ix?tr("第九章","CHAPTER IX"):tr("本地谱库","LOCAL LIBRARY"),
    nice(s.count)+tr(" 个音符"," notes"),nice(chart.noise.count)+tr(" 个动态区域"," active regions")].join("  ·  ");
  const g=getTrack(chart,version).geometry;
  $("details").textContent=L("instructions")+" "+(recorded(version)?
    g.w+" × "+g.h+" · "+g.dpi+" dpi · "+tr("回调 ","Callback ")+g.callbackMs+" ms. "+L("anonymous"):
    tr("触点范围","Touch bounds")+"   X  "+g.minX+" – "+g.maxX+"   Y  "+g.minY+" – "+g.maxY);
  $("mode").textContent=opt.fps+" Hz · "+(opt.aosp?"AOSP":"Float")+(opt.offset?" · "+sign(opt.offset):"");
  $("number").textContent=nice(s.score);
  $("medal").className=s.ap?"pass":"";
  $("medal").textContent=s.ap?"AP":s.maxCombo===s.count&&!s.omitted&&!s.excess?"FC":tr("复查","Review");
  $("counts").replaceChildren(...["Perfect","Good","Bad","Miss"].map(k=>{
    const div=el("div",null,k!=="Perfect"&&s[k]?"warn":"");
    div.append(el("span",k),el("b",nice(s[k])));
    return div;
  }));
  for(const [id,k,flick] of [["risks","first8","flickFirst8"],["steals","steals","flickSteals"],["blocked","blocked"]]){
    const node=$(id);node.replaceChildren();
    if(k!=="blocked"&&recorded(version)){node.textContent="—";node.title=L("anonymous");continue}
    const value=stats=>flick?nice(stats[k])+"/"+nice(stats[flick]):nice(stats[k]);
    if(ref)node.append(el("small",value(ref.summary)));
    node.append(value(s));
    node.title=ref?name(alt())+" → "+name(version):name(version);
  }
  $("ghost").parentElement.title=ref?name(alt()):"";
  $("referenceLabel").textContent=ref?name(alt())+" → "+L("here"):"";
  $("referenceLabel").hidden=!ref;
  $("number").title="Max combo "+s.maxCombo+" · "+tr("并发峰值 ","Peak ")+s.peak+" · "+tr("超限 ","Over limit ")+s.excess+" · "+tr("省略 ","Omitted ")+s.omitted;
}
const errors=new Set(["steal","miss","hold","bad","good","capacity","noise"]);
const risks=new Set(["overlap","approach","steal"]);
function evidence(run){
  const steal=new Set(run.events.filter(e=>e.kind==="steal").map(e=>e.n));
  return run.events.filter(e=>errors.has(e.kind)&&(!["bad","good"].includes(e.kind)||!steal.has(e.n)));
}
function getEvents(key){
  const isRef=key==="past",run=isRef?ref:current;
  if(!run)return [];
  const rows=key==="notes"?run.judgments.map(hit=>({kind:"note",t:hit.lost??hit.t,n:hit.note,c:hit.c,hit})):
    key==="sweep"?run.sweep?.events||[]:
    key==="risk"?run.events.filter(e=>risks.has(e.kind)):
    key==="mask"?run.events.filter(e=>["resume","noise","capacity"].includes(e.kind)):evidence(run);
  return rows.map(e=>({...e,ref:isRef,run}));
}
function title(e){
  if(e.kind==="note")return KIND[e.n.k]+" #"+e.n.id;
  const key=e.kind==="steal"&&e.sourceType===4?"flickSteal":({noise:"block",good:"goodHit"}[e.kind]||e.kind);
  return (e.ref?L("other")+" · ":"")+L(key);
}
function route(e){
  const src=e.c&&chart.byId.get(e.c.id);
  const from=e.c?(src?KIND[src.k]+" #"+e.c.id:"AOSP #"+Math.abs(e.c.id)):"";
  const to=e.n&&e.n!==src?KIND[e.n.k]+" #"+e.n.id:"";
  return [from,to].filter(Boolean).join(" → ");
}
function row(title,sub,time,tag,onClick){
  const b=el("button",null,"row");
  const column=el("span",title,"desc");
  if(sub)column.append(el("small",sub));
  if(tag)b.append(el("i",null,"tag "+tag));
  b.append(column,el("time",time));b.onclick=onClick;
  return b;
}
function inspector(){
  const panel=$("inspector");panel.replaceChildren();
  if(!selected){panel.append(el("p",L("select")));return}
  const e=selected,h=e.hit||e.run.judgments.find(h=>h.note===e.n);
  const after=e.ref&&e.n&&current.judgments.find(h=>h.note===e.n);
  const info=el("div"),dl=el("dl");
  const lost=h?.lost!=null&&e.t===h.lost;
  // A hold's head may already have been released at the loss instant. Never
  // present its clamped final point and DOWN error as an active sample.
  const p=e.c&&(!lost||e.c.a<=e.t&&e.t<e.c.b)?point(e.c,e.t):null;
  const distance=lost?(p?TouchEngine.distance(e.n,p,e.t):null):(e.d??h?.d);
  const prefix=(e.ref?L("other"):L("here"))+" · "+name(e.ref?alt():version);
  info.append(el("span",prefix,"eyebrow"),el("h2",title(e)+(e.kind==="note"?" · "+h.grade:"  "+route(e))));
  let line;
  switch(lost?"hold":e.kind){
    case "approach":case "overlap":line=tr("进入蓝键预警带，未必触发判定。","Within the warning strip. This may not trigger a tap.");break;
    case "steal":line=(e.sourceType===4?tr("红键起手触发了蓝键","Flick DOWN claimed tap"):
      tr("黄键起手触发了蓝键","Drag DOWN claimed tap"))+" · "+h.grade+" "+sign(h.delta);break;
    case "resume":line=tr("原触点松开后，在此重新按下。","A new contact begins after a release.");break;
    case "noise":line=tr("触点被噪域拦截，抬起后才能重新生效。","Blocked until the next press.");break;
    case "probe":
      line=fmt(e.t)+" – "+fmt(e.until)+" · "+(e.until-e.t+1)+tr(" 个采样点"," samples")+
        (e.until===e.c.b?tr("（含抬指）"," (includes UP)"):"")+
        tr("。逐毫秒预警与按帧判定分开统计。"," · Independent of frame judgements.");
      break;
    case "capacity":line=tr("已达到同时触点上限。","Simultaneous touch limit reached.");break;
    case "hold":{
      const gap=h.offscreen;
      line=gap?tr("判定带完全移出可触控区域 ","Strip outside the touch area ")+fmt(gap.from)+" – "+fmt(gap.to)+
        tr("，最近点偏差 "," · Closest point ")+gap.closestPx.toFixed(1)+" px":
        tr("长按离开判定带，最后有效时间 ","Last contact in strip at ")+fmt(h.gapFrom);
      break;
    }
    default:line=h?.c?tr("判定时间差 ","Timing error ")+sign(h.delta)+(h.speed?" · "+h.speed.toFixed(2)+" px/ms":""):L("noContact");
  }
  if(after)line+=" · "+L("here")+" "+after.grade+(after.delta!=null?" "+sign(after.delta):"");
  info.append(el("p",line));
  for(const [k,v] of [[tr("事件时间","Time"),fmt(e.t)],[tr("触点坐标","Contact"),p?Math.round(p.x)+", "+Math.round(p.y):"—"],
    [tr("横向偏差","Distance"),Number.isFinite(distance)?distance.toFixed(1)+" px":"—"]]){
    const cell=el("div");cell.append(el("dt",k),el("dd",v));dl.append(cell);
  }
  panel.append(info,dl);
}
function overview(){if(chart&&current)TouchScene.overview($("overview"),chart,items,current.end)}
function pick(i,jump=true){
  selected=items[i]||null;
  const parent=$("eventList");
  const prev=parent.querySelector(".selected");
  if(prev){prev.classList.remove("selected");prev.removeAttribute("aria-current")}
  const elm=parent.children[i];
  if(selected&&elm){
    elm.classList.add("selected");elm.setAttribute("aria-current","true");
    const box=elm.getBoundingClientRect(),list=parent.getBoundingClientRect();
    if(box.top<list.top||box.bottom>list.bottom)parent.scrollTop+=box.top-list.top-40;
    if(jump)seek(selected.t);
  }
  inspector();paint();
}
// Inspect the physical stream at full 1 ms resolution on request. Keep this
// separate from frame judgements. Consecutive blocked samples form one row.
async function scanSamples(run,source){
  const events=[];
  let masked=0,samples=0,stamp=performance.now();
  for(const c of run.contacts){
    let active=null;
    for(let t=c.a;t<=c.b;t++){
      const p=point(c,t);
      if(source.noise.blocked(t,p.x,p.y)){
        if(active)active.until=t;
        else{
          active={kind:"probe",c,t,until:t};
          events.push(active);
        }
        masked++;
      }else active=null;
      if((++samples&1023)===0&&performance.now()-stamp>=15){
        await new Promise(resolve=>setTimeout(resolve,0));
        if(run!==current||source!==chart)return;
        stamp=performance.now();
      }
    }
  }
  events.sort((a,b)=>a.t-b.t||a.c.serial-b.c.serial);
  run.sweep={samples,masked,events};
}
async function openSweep(at){
  const run=current;
  stop();
  $("noteId").value="";
  $("filter").value="sweep";
  if(!run.sweep){
    $("eventList").replaceChildren(el("p",L("scanning"),"empty"));
    $("eventN").textContent="…";
    $("prevEvt").disabled=$("nextEvt").disabled=true;
    items=[];selected=null;inspector();paint();
    run.sweeping??=scanSamples(run,chart);
    await run.sweeping;
    if(run!==current||$("filter").value!=="sweep"||!run.sweep)return;
  }
  filterList(false);
  if(Number.isFinite(at)){
    const i=items.findIndex(e=>e.t<=at&&at<=e.until);
    if(i>=0){pick(i,false);seek(at)}
  }
}
function filterList(initial){
  if(!current)return;
  let key=initial?(evidence(current).length?"issues":ref&&evidence(ref).length?"past":
    (current.summary.first8||current.summary.flickFirst8)?"risk":current.summary.restarts?"mask":"notes"):$("filter").value;
  const keys=recorded(version)?["issues","mask","sweep","notes"]:["issues","risk","mask","notes"];
  if(ref)keys.push("past");
  if(!keys.includes(key))key="issues";
  optionList($("filter"),keys,key,k=>k==="sweep"&&!current.sweep?L(k):L(k)+" ("+nice(getEvents(k).length)+")");
  const query=$("noteId").value.trim().replace(/^#/,"");
  items=getEvents(key).filter(e=>!query||String(e.n?.id)===query||key!=="notes"&&String(e.c?.id)===query);
  const holder=$("eventList");
  $("eventN").textContent=nice(items.length);
  $("prevEvt").disabled=$("nextEvt").disabled=items.length<2;
  holder.replaceChildren(...items.map((e,i)=>{
    const sub=e.kind==="note"?e.hit.grade+(e.hit.delta!=null?" · "+sign(e.hit.delta):""):route(e);
    return row(title(e),sub,fmt(e.t),e.ref?"before":e.kind==="resume"?"neutral":e.kind==="note"&&e.hit.grade==="Perfect"?"pass":"warn",()=>pick(i));
  }));
  if(!items.length){
    const text=key==="sweep"?(current.sweep?nice(current.sweep.samples)+tr(" 个采样点，"," samples. ")+L("clear"):L("scanning")):L("none");
    holder.append(el("p",text,"empty"));
  }
  holder.scrollTop=0;
  const saved=initial?-1:items.findIndex(e=>e.kind===selected?.kind&&e.n===selected?.n&&e.t===selected?.t&&e.ref===selected?.ref);
  const highlight=items.findIndex(e=>e.kind==="steal");
  pick(saved>=0?saved:Math.max(0,highlight),saved<0);
  if(initial&&!items.length)seek(chart.notes[0]?.t||0);
  overview();
}
function moveEvent(dir){
  if(items.length)pick((items.indexOf(selected)+dir+items.length)%items.length);
}
function paint(){
  if(!current)return;
  const t=Math.round(now);
  $("position").value=t;
  $("needle").style.left=t*100/current.end+"%";
  $("timecode").textContent=t+" ms";
  if(document.activeElement!==$("clock"))$("clock").value=fmt(t);
  TouchScene.render($("scene"),chart,current,$("ghost").checked?ref:null,t,selected,getTrack(chart,version).geometry);
}
function setPlay(){
  $("play").querySelector("use").setAttribute("href",playing?"#i-pause":"#i-play");
  hint($("play"),L(playing?"pause":"play")+" (Space)");
}
function stop(){playing=false;cancelAnimationFrame(frame);setPlay()}
function seek(value){
  if(!current)return;
  stop();now=Math.min(current.end,Math.max(0,value));paint();
}
function advance(ts){
  if(!playing)return;
  now=Math.min(current.end,now+(ts-last)*parseFloat($("speed").value));last=ts;
  paint();if(now>=current.end)stop();else frame=requestAnimationFrame(advance);
}
function play(){
  if(!current||busy)return;
  if(playing){stop();return}
  if(now>=current.end)now=0;
  playing=true;last=performance.now();setPlay();frame=requestAnimationFrame(advance);
}
function step(dir){
  const x=now*opt.fps/1000-opt.phase;
  const tick=dir<0?Math.ceil(x-.05)-1:Math.floor(x+.05)+1;
  seek(Math.round((tick+opt.phase)*1000/opt.fps));
}
$("position").oninput=e=>seek(+e.target.value);
$("speed").onchange=()=>{last=performance.now()};
$("play").onclick=play;$("scene").onclick=play;
$("before").onclick=()=>step(-1);$("after").onclick=()=>step(1);
$("oneBack").onclick=()=>seek(Math.round(now)-1);$("oneNext").onclick=()=>seek(Math.round(now)+1);
$("prevEvt").onclick=()=>moveEvent(-1);$("nextEvt").onclick=()=>moveEvent(1);
$("clock").onfocus=e=>{stop();e.target.select()};
$("clock").onkeydown=e=>{
  if(e.key==="Enter")e.target.blur();
  if(e.key==="Escape"){e.target.value=fmt(now);e.target.blur()}
};
$("clock").onchange=e=>{
  const v=e.target.value.trim(),m=v.match(/^(\d+):([0-5]?\d(?:\.\d{1,3})?)$/);
  if(m)seek(Math.round((+m[1]*60+(+m[2]))*1000));
  else if(/^\d+\s*(ms)?$/.test(v))seek(parseInt(v,10));
  e.target.value=fmt(now);
};
$("ghost").onchange=paint;
$("noteId").oninput=()=>{if($("noteId").value&&$("filter").value!=="notes")$("filter").value="notes";filterList(false)};
$("filter").onchange=()=>{
  $("noteId").value="";
  if($("filter").value==="sweep")openSweep();
  else filterList(false);
};
$("version").onchange=e=>{version=e.target.value;$("noteId").value="";compute()};
$("lang").onclick=()=>{en=!en;language()};
document.querySelector("nav .active").onclick=()=>{if(selected)seek(selected.t);else seek(0)};
document.addEventListener("visibilitychange",()=>{if(document.hidden)stop()});
window.addEventListener("resize",overview);
window.addEventListener("keydown",e=>{
  if(!current||e.ctrlKey||e.altKey||e.metaKey||document.querySelector("dialog[open]")||e.target.matches("input,select,textarea"))return;
  if(e.code==="Space"){if(e.target.matches("button"))return;play()}
  else if(e.key==="ArrowLeft")e.shiftKey?seek(Math.round(now)-1):step(-1);
  else if(e.key==="ArrowRight")e.shiftKey?seek(Math.round(now)+1):step(1);
  else if(e.key==="ArrowDown")moveEvent(1);
  else if(e.key==="ArrowUp")moveEvent(-1);
  else return;
  e.preventDefault();
});
function dialog(id){stop();$(id).showModal()}
document.querySelectorAll("dialog").forEach(d=>{
  d.querySelector(".close").onclick=()=>d.close();
  d.onclick=e=>{
    if(e.target!==d)return;
    const r=d.getBoundingClientRect();
    if(e.clientX<r.left||e.clientX>r.right||e.clientY<r.top||e.clientY>r.bottom)d.close();
  };
});
function songs(){
  const filter=$("find").value.toLowerCase().trim().split(/\s+/),diffFilter=$("diff").value;
  const rows=list.filter(e=>(!diffFilter||e.diff===diffFilter)&&filter.every(s=>focus(e).includes(s)))
    .sort((a,b)=>(a.ix||100)-(b.ix||100)||a.name.localeCompare(b.name)||b.level-a.level);
  const nodes=rows.map(e=>{
    const r=row(e.name,[(e.ix?tr("第九章","Chapter IX"):""),e.noise?e.noise+tr(" 个噪域"," zones"):""].filter(Boolean).join(" · "),
      diff(e),e.ix?"before":"neutral",()=>{$("browser").close();show(e,e.ix&&version!=="custom"?version:"auto")});
    if(e===chart?.info)r.classList.add("selected");
    return r;
  });
  if(!nodes.length)nodes.push(el("p",L("none"),"empty"));
  $("songs").replaceChildren(...nodes);$("songs").scrollTop=0;
}
$("find").oninput=songs;$("diff").onchange=songs;
$("choose").onclick=()=>{
  if(list.length<2)return;
  $("find").value="";$("diff").value="";songs();dialog("browser");$("find").focus();
};
$("find").onkeydown=e=>{if(e.key==="Enter")$("songs").querySelector("button")?.click()};
const form=$("settings");
function setForm(options){
  for(const x of form.elements){
    if(!x.name)continue;
    if(x.type==="checkbox")x.checked=options[x.name];
    else x.value=x.name==="half"?options.half.toFixed(1):String(options[x.name]);
    x.setCustomValidity("");
  }
}
$("reset").onclick=()=>setForm(RULES);
$("options").onclick=()=>{setForm(opt);dialog("panel")};
form.oninput=()=>form.elements.good.setCustomValidity("");
form.onsubmit=e=>{
  e.preventDefault();const next={...RULES};
  for(const x of form.elements)if(x.name){
    next[x.name]=x.type==="checkbox"?x.checked:x.name==="aosp"?x.value==="true":Number(x.value);
  }
  if(next.perfect>next.good||next.good>next.bad){
    form.elements.good.setCustomValidity(L("wrong"));form.reportValidity();return;
  }
  $("panel").close();opt=next;$("noteId").value="";compute();
};
async function batch(){
  const ticket=++batchSeq;
  $("batchRows").replaceChildren();
  $("redo").disabled=true;
  const key=version==="custom"?"auto":version;
  let pass=0,total=0,perfect=0;
  const label=()=>name(key)+" · "+opt.fps+" Hz  ·  AP "+pass+"/"+chapter.length+"  ·  Perfect "+nice(perfect)+" / "+nice(total);
  try{
    for(let i=0;i<chapter.length;i++){
      const e=chapter[i];
      $("batchText").textContent=L("loadingBatch")+" "+(i+1)+"/"+chapter.length+" · "+e.name;
      const c=e===chart.info?chart:await read(e);
      if(batchSeq!==ticket||!$("batch").open)return;
      const a=getTrack(c,key);
      if(!a)throw Error("Trace unavailable");
      if(recorded(key)){
        const g=getTrack(chart,key).geometry;
        if(!["w","h","dpi","callbackMs"].every(f=>g[f]===a.geometry[f]))throw Error("Mixed capture profiles");
      }
      const s=simulate(c,a,opt).summary;
      total+=s.count;pass+=s.ap?1:0;perfect+=s.Perfect;
      const line=diff(e)+"  ·  "+nice(s.Perfect)+"/"+nice(s.count)+" Perfect  ·  "+s.Good+"G  "+s.Bad+"B  "+s.Miss+"M";
      const r=row(e.name,line,s.ap?"AP":nice(s.score),s.ap?"pass":"warn",()=>{$("batch").close();show(e,key)});
      $("batchRows").append(r);
      await new Promise(resolve=>requestAnimationFrame(resolve));
      if(batchSeq!==ticket||!$("batch").open)return;
    }
    $("batchText").textContent=L("done")+" · "+label();
  }catch(ex){if(batchSeq===ticket)$("batchText").textContent=L("failed")+" "+ex.message}
  finally{if(batchSeq===ticket)$("redo").disabled=false}
}
$("chapter").onclick=()=>{dialog("batch");batch()};
$("batch").onclose=()=>{batchSeq++};
$("redo").onclick=batch;
$("open").onclick=()=>{stop();$("trackFile").click()};
$("trackFile").onchange=async e=>{
  const file=e.target.files[0];e.target.value="";
  if(!file||!chart)return;
  const ticket=++seq;setBusy(true);error();
  try{
    if(file.size>65*1024*1024)throw Error("65 MiB max");
    const bytes=new Uint8Array(await file.arrayBuffer());
    const data=/\.strokes$/i.test(file.name)?TouchData.strokes(bytes,chart.info.id):await TouchData.importTrack(bytes,chart.source);
    if(!data.digest)data.digest=await TouchData.hash(bytes);
    if(seq!==ticket)return;
    custom=data;version="custom";$("noteId").value="";compute();
  }catch(ex){
    if(seq===ticket)error(L("invalid")+" "+ex.message);
  }finally{if(seq===ticket)setBusy(false)}
};
function pointFor(c,t){
  if(!c)return null;
  const p=point(c,t);
  return {contact:c.serial,source:c.id,down:c.a,up:c.b,x:p.x,y:p.y};
}
function report(r,key){
  const plan=getTrack(chart,key);
  const stats={...r.summary};
  if(recorded(key))for(const metric of ["first8","steals","risks","flickRisks","flickFirst8","flickSteals","restarts"])stats[metric]=null;
  return {profile:r.opt,track:plan.settings,sha256:plan.digest,geometry:plan.geometry,summary:stats,
    audit:r.sweep&&{samples:r.sweep.samples,masked:r.sweep.masked,
      intervals:r.sweep.events.map(e=>({start:e.t,end:e.until,position:pointFor(e.c,e.t)}))},
    notes:r.judgments.map(h=>({id:h.note.id,type:KIND[h.note.k],target:h.note.t,end:h.note.end,time:h.t,
      grade:h.grade,delta:h.delta,distance:h.d,speed:h.speed,lost:h.lost,offscreen:h.offscreen,point:pointFor(h.c,h.t)})),
    events:r.events.map(e=>({kind:e.kind,sourceType:e.sourceType,time:e.t,note:e.n?.id,grade:e.hit?.grade,point:pointFor(e.c,e.t),distance:e.d??e.hit?.d}))};
}
function download(type){
  const data=report(current,version);
  const info=chart.info;
  let text;
  if(type==="json"){
    text=JSON.stringify({model:"Touch Lab · estimated",chart:info,current:data,reference:ref?report(ref,alt()):null},null,2);
  }else{
    text="\ufeffid,type,target_ms,end_ms,judge_ms,delta_ms,distance_px,grade,contact,source_id,x,y,hold_lost_ms,offscreen_from_ms,offscreen_to_ms\r\n"+
      data.notes.map(h=>[h.id,h.type,h.target,h.end,h.time,h.delta,h.distance?.toFixed(4),h.grade,
        h.point?.contact,h.point?.source,h.point?.x,h.point?.y,h.lost,h.offscreen?.from,h.offscreen?.to].join(",")).join("\r\n")+"\r\n";
  }
  const blob=new Blob([text],{type:type==="json"?"application/json":"text/csv;charset=utf-8"});
  const a=el("a");
  a.href=URL.createObjectURL(blob);
  a.download="TouchLab-"+(info.name+"-"+info.diff).replace(/[<>:"/\\|?*\x00-\x1f]/g,"_").slice(0,120)+"-"+version+"."+type;
  document.body.append(a);a.click();a.remove();
  setTimeout(()=>URL.revokeObjectURL(a.href),30000);
  $("download").close();
}
$("export").onclick=()=>dialog("download");
$("csv").onclick=()=>download("csv");$("json").onclick=()=>download("json");
language();
async function navigate(){
  const target=new URLSearchParams(location.hash.slice(1));
  if(["en","zh"].includes(target.get("lang"))){
    en=target.get("lang")==="en";
    language();
  }
  const entry=list.find(e=>e.id===target.get("chart"))||list.find(e=>e.focus)||chapter[0]||list[0];
  if(!entry){setBusy(false);error(L("failed"));return}
  const key=target.get("version");
  const shift=target.get("offset");
  if(/^-?\d{1,3}$/.test(shift)&&Math.abs(+shift)<=500)opt={...RULES,offset:+shift};
  await show(entry,/^(auto2?|baseline2?|old|plan|sent[0-5])$/.test(key)?key:"auto");
  const id=target.get("note");
  const probe=target.get("probe");
  if(chart?.info===entry&&recorded(version)&&/^-?\d{1,9}$/.test(probe)){
    await openSweep(Number(probe));
  }else if(chart?.info===entry&&/^\d{1,9}$/.test(id)&&chart.byId.has(Number(id))){
    $("noteId").value=id;
    $("noteId").dispatchEvent(new Event("input"));
  }
}
window.addEventListener("hashchange",navigate);
navigate();
})();
