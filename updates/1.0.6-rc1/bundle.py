"""Assemble the 1.0.6-rc1 APK and offline diagnostics without distributing signing keys."""
import argparse
import base64
import gzip
import hashlib
import io
import json
import os
from pathlib import Path
import re
import shutil
import struct
import subprocess
import sys
import zipfile

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[1]
ROOT = HERE.parent / "data1.0.9-r15"
LAB = ROOT / "patch/tools/touch_lab"
sys.path.insert(0, str(LAB))
import pack

TAG = "1.0.6-rc1"
APK = f"PhigrosScript_{TAG}.apk"
TOUCH = f"TouchLab_{TAG}.zip"
CHAPTER = "TouchLab-IX.html"
BASE = "PhigrosScript_1.0.5.apk"
V5 = "Phigros_Touch_Plans_4.1.0.1_v5.zip"
INDEX = "phigros-cloud-plans-v1.json"
CATALOG = ROOT / "patch/assets/phigros-swordalt-catalog-v1.json"
DATA_REV = "f4540e2070bf2424218d473a0352f6f717ceba70"
BASE_SHA = "a5546411efdf2a49f57a373d57dddde5bc46e36c6f404177c5f1b6240eb1bb56"
APK_SHA = "f46361982cb3b6244d3ce733236c8580c1defc92bca0699e4374601c3dd6cbbe"
V5_SHA = "780a2806594c4967e50e841a6305ab413adbe60262d37aaf7d1523a74167dc16"
IX_SHA = "9f4921bde93f242bfe562e11ea59f6c6c4d3914d2e2307764c0799fdb2742e95"


def require(condition, message):
    if not condition:
        raise ValueError(message)


def sha(data):
    return hashlib.sha256(data).hexdigest()


def file_sha(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def unpart(folder, name, spec):
    result = bytearray()
    for number, expected in enumerate(spec["parts"]):
        raw = (folder / f"{name}.part{number:03}").read_bytes()
        require(sha(raw) == expected, f"Corrupt {name} fragment {number}")
        result.extend(raw)
    require(len(result) == spec["size"] and sha(result) == spec["sha256"], f"Corrupt {name} input")
    return zipfile.ZipFile(io.BytesIO(result))


def restore_apk(work, inputs, manifest):
    old = (work / BASE).read_bytes()
    require(sha(old) == BASE_SHA, "Unexpected 1.0.5 baseline")
    with unpart(inputs, "app", manifest["app"]) as z:
        parts = [old, z.read("payload.bin")]
        apk = bytearray()
        for kind, start, length in json.loads(z.read("spans.json")):
            require(kind in (0, 1) and 0 <= start < start+length <= len(parts[kind]), "Invalid APK span")
            apk.extend(memoryview(parts[kind])[start:start+length])
            require(len(apk) <= 100645590, "APK size overflow")
    require(sha(apk) == APK_SHA, "Signed APK digest mismatch")
    (work / "dist" / APK).write_bytes(apk)
    print("Verified signed APK", APK_SHA, flush=True)


def restore_proof(work, inputs, manifest):
    root = work / "review"
    with unpart(inputs, "proof", manifest["proof"]) as z, unpart(inputs, "cases", manifest["cases"]) as cases:
        for file in z.namelist():
            if file == "TouchLab/catalog.js" or re.fullmatch(r"verification/[A-Za-z0-9._/-]+\.(?:bin|json|csv|txt)", file):
                target = (root / file).resolve()
                require(root in target.parents, "Invalid result path")
                target.parent.mkdir(parents=True, exist_ok=True)
                target.write_bytes(z.read(file))
        layout = json.loads(z.read("layout.json"))
        require(len(layout) == 80, "Missing verification streams")
        entries = json.loads((root / "TouchLab/catalog.js").read_text("utf-8").strip()[len("window.LAB_CATALOG="):-1])
        require(len(entries) == len({e["id"] for e in entries}) == 1065, "Expected 1065 unique charts")
        chapter = sorted((e for e in entries if e["ix"]), key=lambda e: e["ix"])
        require([e["id"] for e in chapter] == list(pack.CHAPTER), "Chapter IX ordering mismatch")
        lab = root / "TouchLab"
        (lab / "data").mkdir(exist_ok=True)
        encoded = {}
        for e in chapter:
            key = e["id"]
            blob = cases.read(key+".gz")
            require(sha(blob) == e["hash"], "Embedded case mismatch")
            encoded[key] = base64.b64encode(blob).decode("ascii")
            write_case(lab, key, encoded[key])
            unpacked = gzip.decompress(blob)
            for name, loc in layout.items():
                if loc["src"] != key+".gz":
                    continue
                target = (root / name).resolve()
                require((root / "verification") in target.parents and target.stem == key and
                        target.suffix in (".strokes", ".ptg"), "Invalid trace destination")
                prefix = z.read("prefix/"+name) if target.suffix == ".ptg" else b""
                raw = prefix + unpacked[loc["start"]:loc["start"]+loc["n"]]
                require(len(raw) == loc["size"] and sha(raw) == loc["sha256"], "Invalid trace data")
                target.parent.mkdir(parents=True, exist_ok=True)
                target.write_bytes(raw)
        for file in pack.STATIC:
            shutil.copyfile(LAB / file, lab / file)
        one = next(e for e in chapter if e["focus"])
        pack.inline(root/"Desultory-Signals-AT.html", [one], {one["id"]:encoded[one["id"]]})
        pack.inline(root/CHAPTER, chapter, encoded)
        for name in (CHAPTER, "Desultory-Signals-AT.html"):
            path = root / name
            path.write_bytes(path.read_text("utf-8").replace("\n", "\r\n").encode("utf-8"))
        require(file_sha(root/CHAPTER) == IX_SHA, "Wrong standalone Chapter IX page")
        shutil.copyfile(root/CHAPTER, work/"dist"/CHAPTER)
        shutil.copyfile(HERE/"report.html", root/"index.html")
        print("Restored both display profiles, 80 tracks and eight embedded chart models", flush=True)


def write_case(lab, key, blob):
    require(re.fullmatch(r"[0-9a-f]{40}", key), "Bad case ID")
    (lab / "data" / (key+".js")).write_text(f"TouchLabInput('{key}','{blob}');\n", "ascii", newline="\n")


def prepare(work, inputs):
    (work/"dist").mkdir(parents=True, exist_ok=True)
    manifest = json.loads((HERE/"release.json").read_bytes())
    restore_apk(work, inputs, manifest)
    restore_proof(work, inputs, manifest)


def chart_models(work):
    from build_cloud_plans import host_classpath, compile_java
    catalog = json.loads(CATALOG.read_bytes())
    require(catalog["chartCommit"] == DATA_REV and len(catalog["entries"]) == 1065, "Mismatched catalog")
    require(file_sha(work/V5) == V5_SHA, "Unexpected v5 ZIP")
    with zipfile.ZipFile(work/V5) as old:
        index = json.loads(old.read(INDEX))["entries"]
    prefix = "Phigros_Resource-"+DATA_REV+"/"
    raw = work/"raw.zip"
    with zipfile.ZipFile(work/"charts.zip") as src, zipfile.ZipFile(raw, "w") as dst:
        dst.writestr("swordalt-catalog.json", CATALOG.read_bytes())
        for item in catalog["entries"]:
            name, key = item["path"], item["sha1"]
            if key in pack.CHAPTER:
                continue
            entry = src.getinfo(prefix+name)
            require(0 < entry.file_size <= 128 << 20, "Invalid JSON size")
            data = src.read(entry)
            require(sha(data) == index[key]["fingerprint"], "Mismatched chart data for "+name)
            dst.writestr("charts/"+name, data)
    rows = work/"charts.txt"
    rows.write_text("".join(f"{n}\n" for n,e in enumerate(catalog["entries"]) if e["sha1"] not in pack.CHAPTER), "ascii")
    tools = work/"compiler"
    tools.mkdir(exist_ok=True)
    api = host_classpath(ROOT/"upload/baseline-r15.apk", tools, True)
    classes = tools/"models"
    compile_java([LAB/"ChartModel.java"], api, classes)
    subprocess.run(["java", "-Dfile.encoding=UTF-8", "-Xmx2600m", "-cp", str(classes)+os.pathsep+api,
                    "io.github.phiscript.input.ChartModel", raw, work/"models", rows], cwd=ROOT, check=True)


def rebuild_library(work, models):
    """Read the same v5 track and v9 delta as the client, preserving the source timeline."""
    lab = work/"review/TouchLab"
    entries = json.loads((lab/"catalog.js").read_text("utf8").strip()[len("window.LAB_CATALOG="):-1])
    items = {e["id"]:e for e in entries}
    require(file_sha(work/V5) == V5_SHA, "Unexpected v5 library")
    with zipfile.ZipFile(work/V5) as old, zipfile.ZipFile(work/"dist"/APK) as new:
        require(old.read(INDEX) == new.read("assets/"+INDEX), "Library index differs from APK")
        ix = json.loads(old.read(INDEX))
        require(set(items) == set(ix["entries"]), "Index coverage mismatch")
        last = None
        for j, (key,r) in enumerate(sorted(ix["entries"].items(),key=lambda v:v[1]["shard"])):
            if last != r["shard"]:
                last = r["shard"]
                shard = old.read(f"phigros-plans-v1-{last:03d}.bin")
                require(sha(shard) == ix["shards"][last]["sha256"], "Damaged v5 shard")
            gz = shard[r["offset"]:r["offset"]+r["length"]]
            require(sha(gz) == r["sha256"], "Bad v5 member")
            source = gzip.decompress(gz)
            start = 114 + struct.unpack_from(">I",source,74)[0]
            update = gzip.decompress(new.read("assets/touch-v9/"+r["fingerprint"]+".gz"))
            sig, old_len, size = struct.unpack_from(">4sII",update)
            require(sig == b"PTD1" and len(source)-start == old_len and size == len(update)-12, "Bad v9 delta")
            value = int.from_bytes(source[start:start+size],"little") ^ int.from_bytes(update[12:],"little")
            tracks = value.to_bytes(size,"little")
            require(hashlib.sha256(tracks[:-32]).digest() == tracks[-32:] and
                    tracks[10:74].decode() == r["fingerprint"], "Bad v9 digest")
            if key in pack.CHAPTER:
                continue
            current = source[:110]+struct.pack(">I",size)+source[114:start]+tracks
            one,two = work/"prepared.ptg.gz", work/"prior.ptg.gz"
            one.write_bytes(gzip.compress(current, compresslevel=1, mtime=0))
            two.write_bytes(gz)
            blob,digest,fingerprint = pack.content(models/(key+".geom.gz"),one,two)
            require(fingerprint == items[key]["source"], "Geometry mismatch")
            items[key]["hash"] = digest
            write_case(lab, key, blob)
            if j%100 == 0:
                print(j+1,"of",len(entries),"models",flush=True)
    (lab/"catalog.js").write_text("window.LAB_CATALOG="+json.dumps(entries, ensure_ascii=True, separators=(',',':'))+";\n",
                                  "utf8", newline="\n")
    print("All 1065 v9 updates and track digests verified", flush=True)


def verify_library(work):
    root = work/"review"
    lab = root/"TouchLab"
    subprocess.run(["node",lab/"verify.cjs","--lab",lab,"--all","--portable","--audit","--report",work/"check"],check=True)
    test = json.loads((work/"check/report.json").read_bytes())
    ref = json.loads((root/"verification/library/report.json").read_bytes())
    require(test["summary"] == ref["summary"] and len(test["rows"]) == 1065, "Library result mismatch")
    for x,y in zip(test["rows"],ref["rows"]):
        for key in ("member","trackSHA256","referenceTrackSHA256","current","previous","errors","audit"):
            require(x[key] == y[key], f"Unexpected {key} on {x['member']}")
    # gzip headers can differ across Python environments. Keep the exact packed-case
    # hashes from the checked output, after checking both track hashes and all grades.
    shutil.copyfile(work/"check/report.json",root/"verification/library/report.json")


def checksums(folder):
    path = folder/"SHA256SUMS.txt"
    files = sorted((p for p in folder.rglob("*") if p.is_file() and p!=path),key=lambda p:p.relative_to(folder).as_posix())
    path.write_text("".join(file_sha(p)+"  "+p.relative_to(folder).as_posix()+"\n" for p in files),"utf-8",newline="\n")


def finish(work):
    root,dist = work/"review",work/"dist"
    require(len(list((root/"TouchLab/data").glob("*.js"))) == 1065, "Incomplete catalog")
    checksums(root)
    with zipfile.ZipFile(dist/TOUCH, "w", zipfile.ZIP_DEFLATED, compresslevel=2) as z:
        for f in sorted(root.rglob("*")):
            if not f.is_file():
                continue
            name = f.relative_to(root).as_posix()
            require(not f.is_symlink() and (name.startswith(("verification/","TouchLab/")) or
                    name in ("index.html",CHAPTER,"Desultory-Signals-AT.html","SHA256SUMS.txt")), "Unexpected asset "+name)
            i = zipfile.ZipInfo(name,(2026,12,13,0,0,0))
            i.external_attr = 0o100644 << 16
            z.writestr(i, f.read_bytes(), zipfile.ZIP_DEFLATED, compresslevel=2)
    with zipfile.ZipFile(dist/TOUCH) as z:
        require(z.testzip() is None, "Damaged Touch Lab ZIP")
    checksums(dist)


if __name__ == "__main__":
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("step", choices=["restore","models","library","verify","finish"])
    p.add_argument("work", type=Path)
    p.add_argument("--inputs", type=Path)
    p.add_argument("--models", type=Path)
    args = p.parse_args()
    w = args.work.resolve()
    if args.step == "restore":
        if not args.inputs:
            p.error("The restore step needs --inputs")
        prepare(w, args.inputs.resolve())
    elif args.step == "models":
        chart_models(w)
    elif args.step == "library":
        rebuild_library(w,args.models.resolve() if args.models else w/"models")
    elif args.step == "verify":
        verify_library(w)
    else:
        finish(w)