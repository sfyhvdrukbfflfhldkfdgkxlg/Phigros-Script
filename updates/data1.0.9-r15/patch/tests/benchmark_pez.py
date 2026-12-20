"""Compare PEZ imports in two actual APKs using identical host Android models."""
import argparse
import hashlib
import json
import shutil
from pathlib import Path
from statistics import median
import subprocess
from tempfile import TemporaryDirectory

from run_r16 import ROOT, compile_to, cp, run


def identify(path):
    with path.open("rb") as stream:
        return {"name": path.name, "sha256": hashlib.file_digest(stream, "sha256").hexdigest()}


def export_sample(temp, folder, expected):
    """Save only the final run's normalized JSON and PTG pairs for offline validation."""
    folder.mkdir(parents=True, exist_ok=True)
    charts = temp / "files" / "phira" / "charts"
    prepared = temp / "files" / "prepared-touch-v1"
    track_set = {identify(p)["sha256"] for p in prepared.glob("*.ptg")}
    if len(track_set) != len(expected) or track_set != set(expected):
        raise ValueError("Missing or modified device cache")
    saved = 0
    for source in charts.glob("*.json"):
        fingerprint = identify(source)["sha256"]
        (track,) = prepared.glob(fingerprint + ".*.ptg")
        for path in (source, track):
            target = folder / (fingerprint + path.suffix)
            if target.exists() and identify(target)["sha256"] != identify(path)["sha256"]:
                raise ValueError(f"Different data already exists at {target}")
            if not target.exists():
                shutil.copyfile(path, target)
        saved += 1
    if saved != len(expected):
        raise ValueError("Incorrect number of normalized charts")


def benchmark(apk, inputs, rounds, warmup, export=None):
    tools = ROOT / "tools"
    with TemporaryDirectory(dir=ROOT, prefix="pez-benchmark-") as temp:
        work = Path(temp)
        library = work / "app.jar"
        run("java", "-Xmx800m", "-cp", tools / "dex2jar/dex-tools-v2.4/lib/*",
            "com.googlecode.dex2jar.tools.Dex2jarCmd", "-f", "-o", library, apk, timeout=600)
        api = cp(library, tools / "kotlin.jar", tools / "json.jar", tools / "platform/android-35/android.jar")
        models, tests = work / "models", work / "tests"
        compile_to(models, api, *sorted((ROOT / "patch/tests/mock").rglob("*.java")))
        host = cp(tests, models, api)
        compile_to(tests, host, "patch/tests/r20/PezImportBenchmark.java")
        cmd = ["java", "-Xms32m", "-Xmx660m", "-Dfile.encoding=UTF-8", "-Djava.io.tmpdir=" + temp,
               "-cp", host, "io.github.phiscript.input.PezImportBenchmark", str(rounds + warmup), *inputs]
        rows = []
        with subprocess.Popen(cmd, cwd=ROOT, stdout=subprocess.PIPE, text=True, encoding="utf-8") as job:
            for line in job.stdout:
                if line.startswith("PEZ_SAMPLE "):
                    item = json.loads(line[len("PEZ_SAMPLE "):])
                    print(apk.name, "round", item["round"], "fresh", item["freshMs"],
                          "repeat", item["reimportMs"], "ms", flush=True)
                    rows.append(item)
            if job.wait():
                raise subprocess.CalledProcessError(job.returncode, cmd)
        if len(rows) != warmup + rounds:
            raise ValueError("Incomplete benchmark output")
        if export:
            samples = sorted(work.glob("pez-sample-*"), key=lambda p: p.stat().st_ctime_ns)
            if len(samples) != len(rows):
                raise ValueError("Missing import sample")
            export_sample(samples[-1], export, rows[-1]["cacheSha256"])
        return {**identify(apk), "samples": rows,
                "medianMs": {k: median(r[k] for r in rows[warmup:]) for k in ("freshMs", "reimportMs")}}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("charts", type=Path, nargs="+", help="distinct local PEZ charts")
    parser.add_argument("--previous", type=Path, help="optional comparison APK")
    parser.add_argument("--warmup", type=int, default=1, help="unmeasured pairs before taking the median")
    parser.add_argument("--rounds", type=int, default=3)
    parser.add_argument("--out", type=Path)
    parser.add_argument("--export", type=Path, help="save source and device PTG pairs in current/ and previous/")
    args = parser.parse_args()
    if not 1 <= args.rounds <= 20 or not 0 <= args.warmup <= 5:
        parser.error("use 1–20 rounds and 0–5 warmup rounds")
    inputs = [file.resolve(strict=True) for file in args.charts]
    report = {"mode": "host-dex", "display": [1920, 1080, 160], "warmup": args.warmup, "rounds": args.rounds,
              "charts": [identify(file) for file in inputs]}
    for key, file in (("previous", args.previous), ("current", args.apk)):
        if file:
            report[key] = benchmark(file.resolve(strict=True), inputs, args.rounds, args.warmup,
                                    args.export / key if args.export else None)
            print(key, report[key]["medianMs"])
    if args.out:
        args.out.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
