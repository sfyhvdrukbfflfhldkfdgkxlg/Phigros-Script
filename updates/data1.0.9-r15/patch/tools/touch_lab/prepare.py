"""Generate independent judge geometry, original v5 members and mask samples for Touch Lab."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import zipfile

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent))
from build_cloud_plans import ROOT, V5_POLICY, compile_java, write_atomic

CHAPTER = json.loads((HERE / "chapter9.json").read_bytes())
INDEX = "phigros-cloud-plans-v1.json"


def read_limited(archive, name, maximum):
    item = archive.getinfo(name)
    if not 0 < item.file_size <= maximum:
        raise ValueError(f"Unexpected size for {name}")
    return archive.read(item)


def prepare_library(source, package, work, chapter_only):
    rows, selected = [], set()
    expected = {s["sha1"]: s["path"] for s in CHAPTER}
    previous = work / "previous"
    previous.mkdir(exist_ok=True)
    with zipfile.ZipFile(source) as raw, zipfile.ZipFile(package) as packed:
        catalog = json.loads(read_limited(raw, "swordalt-catalog.json", 16 << 20))
        index = json.loads(read_limited(packed, INDEX, 16 << 20))
        if (index["planner"] != V5_POLICY or index["chartCommit"] != catalog["chartCommit"]
                or index["trajectoryVersion"] != 5 or index["version"] != 1):
            raise ValueError("The raw catalog and the 1.0.5 v5 archive must be from the same chart revision")
        shards = {}
        for i, row in enumerate(catalog["entries"]):
            key = row["sha1"]
            if key not in expected and chapter_only:
                continue
            if not re.fullmatch("[a-f0-9]{40}", key) or key in selected or expected.get(key, row["path"]) != row["path"]:
                raise ValueError(f"Invalid, duplicate or mismatched entry at {i}")
            desc = index["entries"][key]
            payload = read_limited(raw, "charts/" + row["path"], 128 << 20)
            if hashlib.sha256(payload).hexdigest() != desc["fingerprint"]:
                raise ValueError(f"Chart revision conflict for {row['path']}")
            del payload
            shards.setdefault(desc["shard"], []).append((key, desc))
            rows.append(i)
            selected.add(key)
        if not expected.keys() <= selected:
            raise ValueError("Missing Chapter IX charts")
        for part, members in shards.items():
            if type(part) is not int or not 0 <= part < len(index["shards"]):
                raise ValueError("Bad shard index")
            spec = index["shards"][part]
            data = read_limited(packed, f"phigros-plans-v1-{part:03d}.bin", 128 << 20)
            if len(data) != spec["bytes"] or hashlib.sha256(data).hexdigest() != spec["sha256"]:
                raise ValueError(f"Damaged shard {part}")
            for key, desc in members:
                start, size = desc["offset"], desc["length"]
                if start < 0 or size < 1 or start + size > len(data):
                    raise ValueError(f"Invalid member span for {key}")
                path = previous / (key + ".ptg.gz")
                chunk = data[start:start+size]
                if hashlib.sha256(chunk).hexdigest() != desc["sha256"]:
                    raise ValueError(f"Damaged member {key}")
                if not path.exists() or hashlib.sha256(path.read_bytes()).hexdigest() != desc["sha256"]:
                    write_atomic(path, chunk)
    return rows


def main():
    p = argparse.ArgumentParser(description=__doc__)
    origin = p.add_mutually_exclusive_group(required=True)
    origin.add_argument("--archive", type=Path, help="raw chart ZIP with swordalt-catalog.json")
    origin.add_argument("--json", type=Path, help="a single local chart accepted by SharedChartImport")
    p.add_argument("--v5", type=Path, help="published Phigros_Touch_Plans_4.1.0.1_v5.zip")
    p.add_argument("--chapter-only", action="store_true")
    p.add_argument("--plan-work", type=Path, required=True, help="compiled planner workspace containing classpath.txt")
    p.add_argument("--work", type=Path, required=True)
    p.add_argument("--heap", default="1024m")
    args = p.parse_args()
    if bool(args.v5) != bool(args.archive) or args.json and args.chapter_only:
        p.error("use --archive and --v5 together, or use only --json")
    if not re.fullmatch("[1-9][0-9]*[mMgG]", args.heap):
        p.error("use a Java heap size such as 640m")
    plans, work = args.plan_work.resolve(), args.work.resolve()
    work.mkdir(parents=True, exist_ok=True)
    api = (plans / "classpath.txt").read_text("utf-8").strip()
    classes = work / "probes"
    compile_java([HERE/"ChartModel.java", HERE/"MaskProbe.java"], api, classes)
    java = ["java", "-Dfile.encoding=UTF-8", "-Xmx"+args.heap, "-cp", os.pathsep.join([str(classes), api])]

    def run(class_name, *arguments):
        subprocess.run([*java, "io.github.phiscript.input."+class_name, *arguments], cwd=ROOT, check=True)

    if args.json:
        run("ChartModel", args.json.resolve(), work / "models")
        return
    archive = args.archive.resolve()
    rows = prepare_library(archive, args.v5, work, args.chapter_only)
    ids = work / "rows.txt"
    write_atomic(ids, "".join(str(i)+"\n" for i in rows).encode("ascii"))
    run("ChartModel", archive, work / "models", ids)
    run("MaskProbe", plans/"members", HERE/"chapter9.json", work/"masks")
    print("Prepared", len(rows), "chart models in", work)


if __name__ == "__main__":
    main()
