"""Build a local, read-only touch lab. Neither the web UI nor its datasets require a server."""
import argparse
import base64
import gzip
import hashlib
import json
from pathlib import Path
import shutil
import struct
import sys
import zipfile

import numpy as np

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent))
from build_cloud_plans import read_member, V5_POLICY, POLICY

MAX_MODEL = 192 << 20
MAX_FILE = 256 << 20
STATIC = ["ui.js", "scene.js", "engine.js", "decode.js", "ui.css", "index.html", "README.md",
          "chapter9.json", "verify.cjs", "engine.test.cjs", "dispatch.cjs"]
CHAPTER = {row["sha1"]: i+1 for i, row in enumerate(json.loads((HERE/"chapter9.json").read_bytes()))}
START = "DesultorySignals.technoplanet.0/AT.json"


def compress_geometry(data):
    """Transpose per-ms floats and store byte deltas, lossless even on abrupt changes."""
    if len(data) > MAX_MODEL or data[:4] != b'TGL3':
        raise ValueError("Invalid geometry")
    count = struct.unpack_from(">I", data, 76)[0]
    if count > 100000:
        raise ValueError("Note limit")
    body = memoryview(data)
    offset, headers, samples = 80, bytearray(), bytearray()
    for _ in range(count):
        headers.extend(body[offset:offset+17])
        n = struct.unpack_from(">I", data, offset + 13)[0]
        if not 1 <= n <= 2500241:
            raise ValueError("Invalid pose count")
        offset += 17
        samples.extend(body[offset:offset+20*n])
        offset += 20*n
    v = np.frombuffer(samples, np.uint8).reshape((-1,20)).T.copy()
    v[:,1:] -= v[:,:-1]
    return b"TGL4"+data[4:80]+struct.pack(">I", v.shape[1])+headers+v.tobytes()+body[offset:]


def content(geometry, current, previous=None, device=None, reference=None, traces=(), second=None, prior=None):
    with gzip.open(geometry, 'rb') as file:
        model = compress_geometry(file.read(MAX_MODEL+1))
    fingerprint = model[4:68].decode("ascii")
    result = bytearray(model)
    if bool(second)!=bool(prior) or second and not (device and reference):
        raise ValueError("A second display needs both pairs of device caches")
    result.append(1+sum(bool(p) for p in (previous,device,reference,second,prior)))
    timeline = None
    for member, policy in [(current, POLICY), (previous, V5_POLICY)]:
        if not member:
            continue
        source, times, tracks = read_member(member, policy)
        if source != fingerprint or (timeline is not None and times != timeline):
            raise ValueError(f"Chart fingerprint or timeline mismatch for {member}")
        if times[:12] != model[68:80]:
            raise ValueError("Inconsistent offset or note count")
        timeline = times
        result.extend(struct.pack(">I",len(tracks)))
        result.extend(tracks)
    if reference and not device:
        raise ValueError("Reference device tracks require candidate device tracks")
    device_geometry = None
    viewports=set()
    for sample, policy in [(device, POLICY), (reference, V5_POLICY), (second, POLICY), (prior, V5_POLICY)]:
        if not sample:
            continue
        if not previous and (geometry.name != "local.geom.gz" or reference or second):
            raise ValueError("Device comparisons require a baseline")
        data = sample.read_bytes()
        start = 114 + len(timeline)
        if (data[:4] != b"PTPA" or data[10:74].decode("ascii") != fingerprint or data[114:start] != timeline
                or data[78:110] != hashlib.sha256(timeline).digest()
                or struct.unpack_from(">II",data,4)[0] != 1 or struct.unpack_from(">I",data,74)[0] != len(timeline)
                or struct.unpack_from(">I",data,110)[0] != len(data)-start):
            raise ValueError("Installed chart source or timeline mismatch")
        tracks = data[start:]
        if (tracks[10:74].decode("ascii") != fingerprint or not tracks[76:].startswith(policy.encode()+b"|")
                or hashlib.sha256(tracks[:-32]).digest()!=tracks[-32:]):
            raise ValueError("Invalid device cache")
        end=76+struct.unpack_from(">H",tracks,74)[0]
        if not tracks[76:end].endswith(b"|device2" if policy == POLICY else b"|device1"):
            raise ValueError("Expected an installed device cache")
        signature = (tracks[76:end].split(b"|",1)[1].rsplit(b"|",1)[0],tracks[end+8:end+52])
        if policy == POLICY:
            if signature[1] in viewports:
                raise ValueError("Repeated display profile")
            viewports.add(signature[1])
            device_geometry=signature
        elif signature != device_geometry:
            raise ValueError("Device profiles do not match")
        result.extend(struct.pack(">I",len(tracks)))
        result.extend(tracks)
    # Keep each captured stroke stream separate from the labelled PTG plans.
    # Without a trace section the format stays compatible with older fixtures.
    if traces:
        if len(traces)>6:
            raise ValueError("At most six dispatch profiles")
        result.extend(b"OUT1")
        result.append(len(traces))
        profiles=set()
        for trace in traces:
            if not 60 < trace.stat().st_size <= 65*1024*1024:
                raise ValueError(f"Invalid stroke stream size for {trace}")
            data=trace.read_bytes()
            if data[:44] != b"TST3"+geometry.name.split(".")[0].encode("ascii"):
                raise ValueError(f"Mismatched stroke stream for {trace}")
            if data[44:60] in profiles:
                raise ValueError(f"Duplicate display and callback profile for {trace}")
            profiles.add(data[44:60])
            result.extend(struct.pack(">I",len(data)))
            result.extend(data)
    if len(result) > MAX_FILE:
        raise ValueError("Case too large")
    blob = gzip.compress(result, compresslevel=4, mtime=0)
    return base64.b64encode(blob).decode("ascii"), hashlib.sha256(blob).hexdigest(), fingerprint


def inline(path, entries, cases):
    doc = (HERE / "index.html").read_text("utf8").replace(
        '<link rel="stylesheet" href="ui.css">', "<style>"+(HERE/"ui.css").read_text("utf8")+"</style>")
    for name in ("decode.js", "engine.js", "scene.js", "ui.js"):
        doc = doc.replace(f'<script src="{name}"></script>', "<script>"+(HERE/name).read_text("utf8")+"</script>")
    source = "window.LAB_CATALOG=" + json.dumps(entries, ensure_ascii=True).replace("<","\\u003c") + ";\n"
    source += "window.LAB_EMBEDDED=" + json.dumps(cases, ensure_ascii=True).replace("<", "\\u003c") + ";"
    doc = doc.replace('<script src="catalog.js"></script>', "<script>"+source+"</script>")
    path.parent.mkdir(exist_ok=True, parents=True)
    path.write_text(doc,encoding="utf8")


def build(args):
    out = args.out
    out.mkdir(exist_ok=True,parents=True)
    single = args.title is not None
    if single:
        rows = [dict(sha1="local",path="local",title=args.title,difficulty=args.difficulty,level="",noiseCount=0)]
    else:
        with zipfile.ZipFile(args.archive) as archive:
            rows = json.loads(archive.read("swordalt-catalog.json"))["entries"]
    catalog = []
    embedded_cases = {}
    (out / "data").mkdir(exist_ok=True)
    for n, row in enumerate(rows):
        if args.rows and n not in args.rows:
            continue
        key = row["sha1"]
        if not single and (len(key)!=40 or not all(c in "0123456789abcdef" for c in key)):
            raise ValueError("Invalid key")
        geometry = args.models / (key+".geom.gz")
        current = args.plans / (key+".ptg.gz")
        previous = args.previous / (key+".ptg.gz") if args.previous else None
        device = args.device / (key+".ptg") if args.device and key in CHAPTER else None
        if single and args.local_cache:
            device = args.local_cache
        reference = args.reference / (key+".ptg") if args.reference and key in CHAPTER else None
        second = args.second_device / (key+".ptg") if args.second_device and key in CHAPTER else None
        prior = args.second_reference / (key+".ptg") if args.second_reference and key in CHAPTER else None
        traces = [folder/(key+".strokes") for folder in args.traces] if key in CHAPTER else []
        case = out/"data"/(key+".js")
        meta = args.cache / (key+".json") if args.cache else None
        sources = [p for p in (geometry,current,Path(__file__),previous,device,reference,second,prior,*traces) if p]
        if args.partial and not all(item.exists() for item in sources):
            continue
        snapshot = [[str(item.resolve()),item.stat().st_size,item.stat().st_mtime_ns] for item in sources]
        cached = json.loads(meta.read_bytes()) if meta and meta.exists() and case.exists() else {}
        focus = single or row["path"]==START
        embedded = (focus and args.inline) or (key in CHAPTER and args.inline_chapter)
        if cached.get("inputs")==snapshot and not embedded and cached.get("size")==case.stat().st_size:
            digest, source = cached["hash"], cached["source"]
        else:
            blob,digest,source = content(geometry,current,previous,device,reference,traces,second,prior)
            temp = case.with_suffix(".part")
            temp.write_text("TouchLabInput('"+key+"','"+blob+"');\n", encoding="ascii")
            temp.replace(case)
            if meta:
                meta.write_text(json.dumps(dict(inputs=snapshot,hash=digest,source=source,size=case.stat().st_size)), "utf8")
        entry = dict(id=key,name=row["title"],diff=row["difficulty"],level=row["level"],noise=row["noiseCount"],
                     focus=row["path"]==START,hash=digest,source=source,ix=CHAPTER.get(key,0))
        catalog.append(entry)
        if args.inline and focus:
            inline(out/args.inline,[entry],{key:blob})
        if args.inline_chapter and key in CHAPTER:
            embedded_cases[key]=blob
        if len(catalog)%50==0:
            print("Built",len(catalog),flush=True)
    if not catalog:
        raise ValueError("No models and tracks matched")
    if args.inline_chapter:
        if embedded_cases.keys()!=CHAPTER.keys():
            raise ValueError("Chapter IX export requires all eight AT charts")
        entries=sorted((e for e in catalog if e["ix"]),key=lambda e:e["ix"])
        inline(out/args.inline_chapter,entries,embedded_cases)
    for name in STATIC:
        if (HERE/name).is_file():
            shutil.copyfile(HERE/name,out/name)
    (out/"catalog.js").write_text("window.LAB_CATALOG="+json.dumps(catalog,ensure_ascii=True,separators=(',',':'))+";\n","utf8")
    print("Ready",len(catalog),out)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    origin = parser.add_mutually_exclusive_group(required=True)
    origin.add_argument("--archive", type=Path, help="source archive with swordalt-catalog.json")
    origin.add_argument("--title", help="build a single local chart prepared by ChartModel")
    parser.add_argument("--difficulty",default="LOCAL")
    parser.add_argument("--local-cache", type=Path, help="embed an installed PTG for the normalized local chart")
    parser.add_argument("--models",type=Path,required=True)
    parser.add_argument("--plans",type=Path,required=True,help="directory containing .ptg.gz members")
    parser.add_argument("--previous",type=Path,help="unmodified 1.0.5 v5 member directory")
    parser.add_argument("--device",type=Path,help="installed Chapter IX archives exported by run_release.py")
    parser.add_argument("--reference",type=Path,help="installed Chapter IX archives exported from the previous release")
    parser.add_argument("--second-device",type=Path,help="candidate device caches for the second display")
    parser.add_argument("--second-reference",type=Path,help="1.0.5 caches for the second display")
    parser.add_argument("--traces",type=Path,nargs="+",default=[],
                        help="embed one or more directories of Chapter IX .strokes files in display order")
    parser.add_argument("--out",type=Path,required=True)
    parser.add_argument("--cache",type=Path)
    parser.add_argument("--rows",type=int,nargs="+")
    parser.add_argument("--partial",action="store_true")
    parser.add_argument("--inline",help="also export one self-contained HTML file")
    parser.add_argument("--inline-chapter",help="also export all eight AT charts in a self-contained HTML file")
    args = parser.parse_args()
    if args.local_cache and (args.title is None or args.previous or args.device or args.reference
                             or args.second_device or args.second_reference or args.traces):
        parser.error("--local-cache is for a single --title without library comparisons or recordings")
    if args.cache:
        args.cache.mkdir(exist_ok=True,parents=True)
    build(args)
