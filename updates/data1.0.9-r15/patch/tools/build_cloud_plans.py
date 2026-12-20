"""Compile published Phigros chart JSON into independently range-downloadable touch plans.

To build the library before signing the APK, pass --source-base upload/baseline-r15.apk.
The work directory records the input APK, source digests and trajectory settings for resume.
Requires Java and the pinned Android SDK 35, dex2jar, ECJ, Kotlin and JSON jars in
updates/data1.0.9-r15/tools (the same dependencies used by tests/run_r16.py).
Example: python patch/tools/build_cloud_plans.py charts.zip --source-base upload/baseline-r15.apk
         --work /tmp/phigros-compiler --members-only --jobs 2
"""
import argparse
import concurrent.futures
import gzip
import hashlib
import json
import os
import time
from pathlib import Path
import struct
import subprocess
import tempfile
import zipfile

ROOT = Path(__file__).resolve().parents[2]
TOOLS = Path(os.environ.get("PHIGROS_PLAN_TOOLS", ROOT / "tools")).resolve()
SOURCE = ROOT / "patch/tools/CompileCloudPlans.java"
TARGET = "io.github.phiscript.input.CompileCloudPlans"
V5_BASE = "https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/download/1.0.5/"
SHARD_SIZE = 15 * 1024 * 1024
TRAJECTORY_VERSION = 5
V5_POLICY = "gesture-clearance-v8"
POLICY = "gesture-clearance-v10"
SETTINGS = POLICY.encode("ascii") + b"|true|true|0x1.18p5|0x1.8p2|0x1.f4p10|4|12|true|true|portable1"


def inspect_member(path, policy=POLICY):
    fingerprint, timeline, tracks = read_member(path, policy)
    return fingerprint, 114 + len(timeline) + len(tracks)


def read_member(path, policy=POLICY):
    """Verify the inner PTPA and PTG checksums, source fingerprint and planner revision."""
    with gzip.open(path, "rb") as stream:
        header = stream.read(114)
        if len(header) != 114 or header[:10] != bytes.fromhex("50545041000000010040"):
            raise ValueError(f"Invalid playback header: {path}")
        fingerprint = header[10:74]
        if len(bytes.fromhex(fingerprint.decode("ascii"))) != 32:
            raise ValueError(f"Invalid source fingerprint: {path}")
        timeline_size = struct.unpack_from(">I", header, 74)[0]
        track_size = struct.unpack_from(">I", header, 110)[0]
        if not (0 < timeline_size <= 24 * 1024**2 and 128 <= track_size <= 40 * 1024**2):
            raise ValueError(f"Invalid playback length: {path}")
        timeline = stream.read(timeline_size)
        if len(timeline) != timeline_size or hashlib.sha256(timeline).digest() != header[78:110]:
            raise ValueError(f"Damaged timeline: {path}")
        track = stream.read(track_size)
        settings = policy.encode("ascii") + SETTINGS[SETTINGS.index(b"|"):]
        prefix = struct.pack(">4sIH", b"PTG1", TRAJECTORY_VERSION, len(fingerprint)) + fingerprint + struct.pack(">H", len(settings)) + settings
        if len(track) != track_size or not track.startswith(prefix):
            raise ValueError(f"Incompatible gesture policy or source fingerprint: {path}")
        # Salt, profile, viewport and bounds precede the four v5 routing metrics.
        metrics = len(prefix) + 8 + 12 + 32
        if len(track) < metrics + 20 + 32 or struct.unpack_from(">I", track, metrics + 12)[0]:
            raise ValueError(f"Incomplete touch plan: {path}")
        if hashlib.sha256(memoryview(track)[:-32]).digest() != track[-32:] or stream.read(1):
            raise ValueError(f"Damaged playback tracks: {path}")
        return fingerprint.decode("ascii"), timeline, track


def compile_java(files, api, directory):
    directory.mkdir(exist_ok=True)
    listing = directory.parent / (directory.name + "-sources.txt")
    listing.write_text("".join(f'"{p.relative_to(ROOT).as_posix()}"\n' for p in files), encoding="utf-8")
    subprocess.run(["java", "-jar", str(TOOLS / "ecj.jar"), "-8", "-nowarn", "-encoding", "UTF-8",
                    "-cp", api, "-d", directory, "@" + str(listing)], cwd=ROOT, check=True)


def host_classpath(apk, work, from_source=False):
    sdk = TOOLS / "platform/android-35/android.jar"
    library = work / "final.jar"
    subprocess.run(["java", "-Xmx1400m", "-cp", str(TOOLS / "dex2jar/dex-tools-v2.4/lib/*"),
                    "com.googlecode.dex2jar.tools.Dex2jarCmd", "-f", "-o", library, apk], check=True)
    api = os.pathsep.join(map(str, [library, TOOLS / "kotlin.jar", TOOLS / "json.jar", sdk]))
    if from_source:
        production = work / "production"
        compile_java(sorted((ROOT / "patch/src").rglob("*.java")), api, production)
        api = os.pathsep.join([str(production), api])
    classes = work / "classes"
    compile_java(sorted((ROOT / "patch/tests/mock").rglob("*.java")) + [SOURCE], api, classes)
    return os.pathsep.join([str(classes), api])


def compiler_identity(apk, from_source):
    with apk.open("rb") as stream:
        apk_digest = hashlib.file_digest(stream, "sha256").hexdigest()
    if from_source:
        # Use the exact signed baseline accepted by the Android build.
        import sys
        sys.path.insert(0, str(ROOT / "patch"))
        from build_r16 import BASE_SHA256
        if apk_digest != BASE_SHA256:
            raise ValueError("Source compilation requires the verified R15 baseline")
    source_files = sorted((ROOT / "patch/tests/mock").rglob("*.java")) + [SOURCE]
    if from_source:
        source_files += sorted((ROOT / "patch/src").rglob("*.java"))
    digest = hashlib.sha256()
    for path in source_files:
        digest.update(path.relative_to(ROOT).as_posix().encode("utf-8") + b"\0")
        digest.update(hashlib.sha256(path.read_bytes()).digest())
    return {"apk": apk_digest, "sourceBuild": from_source, "sources": digest.hexdigest(),
            "settings": SETTINGS.decode("ascii")}


def compile_members(args, entries):
    apk = (args.source_base or args.apk).resolve()
    identity = compiler_identity(apk, bool(args.source_base))
    record = args.work / "compiler-identity.json"
    if record.exists():
        if json.loads(record.read_bytes()) != identity:
            raise ValueError("Compiler changed. Choose a fresh --work directory for a full rebuild.")
    elif any((args.work / "members").glob("*.ptg.gz")):
        raise ValueError("Unversioned compiler output. Choose a fresh --work directory.")
    else:
        write_atomic(record, json.dumps(identity, sort_keys=True).encode("ascii"))
    cp = host_classpath(apk, args.work, bool(args.source_base))
    if compiler_identity(apk, bool(args.source_base)) != identity:
        raise ValueError("Compiler inputs changed during compilation. Restart in a fresh --work directory.")
    (args.work / "classpath.txt").write_text(cp, encoding="utf-8")
    jobs = args.jobs
    indices = sorted(range(len(entries)), key=lambda i: -entries[i]["bytes"])
    seen = set()
    unique = []
    for i in indices:
        key = entries[i]["sha1"]
        if key not in seen:
            seen.add(key)
            unique.append(i)
    lanes = [unique[i::jobs] for i in range(jobs)]

    def run_worker(i):
        lane = args.work / f"lane-{i}.txt"
        lane.write_text("".join(f"{row}\n" for row in lanes[i]), encoding="ascii")
        command = ["java", "-Dfile.encoding=UTF-8", "-XX:+UseSerialGC", "-Xmx" + args.heap,
                   "-cp", cp, TARGET, args.zip, args.work / "members", lane]
        for attempt in range(3):
            log = args.work / f"lane-{i}-{time.time_ns()}.log"
            with log.open("wb") as output:
                result = subprocess.run(command, stdout=output, stderr=subprocess.STDOUT)
            if result.returncode == 0:
                return
            if attempt == 2:
                raise RuntimeError(f"Lane {i} failed after 3 attempts, see {log}")

    with concurrent.futures.ThreadPoolExecutor(max_workers=jobs) as pool:
        list(pool.map(run_worker, range(jobs)))


def write_atomic(target, data):
    fd, name = tempfile.mkstemp(dir=target.parent, prefix=target.name + ".", suffix=".partial")
    try:
        with os.fdopen(fd, "wb") as stream:
            stream.write(data)
        os.replace(name, target)
    finally:
        if os.path.exists(name):
            os.unlink(name)


def pack(args, catalog, source):
    # Independent members can be requested with an HTTP Range or extracted from a bounded shard.
    out = args.out
    out.mkdir(parents=True, exist_ok=True)
    entries, shards = {}, []
    drive_ids = json.loads(args.drive_ids.read_text(encoding="utf-8")) if args.drive_ids else {}
    manifest = {"version": 1, "trajectoryVersion": TRAJECTORY_VERSION, "planner": POLICY, "chartVersion": catalog["version"], "chartCommit": catalog["chartCommit"],
                "shards": shards, "entries": entries}
    shard = bytearray()

    def finish():
        name = f"phigros-plans-v1-{len(shards):03}.bin"
        dest = out / name
        if not dest.exists() or dest.read_bytes() != shard:
            write_atomic(dest, shard)
        shards.append({"github": args.github_base.rstrip("/") + "/" + name,
                       "drive": drive_ids.get(name, ""), "bytes": len(shard),
                       "sha256": hashlib.sha256(shard).hexdigest()})
        shard.clear()

    for entry in sorted(catalog["entries"], key=lambda e: (bool(e["noiseCount"]), e["sha1"])):
        key = entry["sha1"]
        if key in entries:
            continue
        path = args.work / "members" / (key + ".ptg.gz")
        if args.partial and not path.exists():
            print(f"{len(shards)} completed shards, prefix contains {len(entries)} unique charts")
            return
        member = path.read_bytes()
        fingerprint, size = inspect_member(path)
        if not args.partial:
            git_hash = hashlib.sha1(f"blob {entry['bytes']}\0".encode("ascii"))
            raw_hash = hashlib.sha256()
            with source.open("charts/" + entry["path"]) as raw:
                for chunk in iter(lambda: raw.read(256 * 1024), b""):
                    raw_hash.update(chunk)
                    git_hash.update(chunk)
            if raw_hash.hexdigest() != fingerprint or git_hash.hexdigest() != key:
                raise ValueError(f"Prepared plan and original chart differ: {entry['path']}")
        if len(member) > SHARD_SIZE:
            raise ValueError(f"Member exceeds shard size: {path}")
        if len(shard) + len(member) > SHARD_SIZE:
            finish()
        entries[key] = {"shard": len(shards), "offset": len(shard), "length": len(member),
                        "bytes": size, "sha256": hashlib.sha256(member).hexdigest(), "fingerprint": fingerprint}
        shard.extend(member)
    if shard:
        finish()
    manifest_path = out / "phigros-cloud-plans-v1.json"
    write_atomic(manifest_path, (json.dumps(manifest, separators=(",", ":")) + "\n").encode("ascii"))
    print(f"{len(entries)} plans in {len(shards)} shards, {manifest_path}")


def make_release_archive(folder, catalog):
    # Write the receipt last. A completed receipt identifies one specific ZIP/index pair.
    from pack_feijipan_plans import INDEX, pack as pack_zip
    index_path = folder / INDEX
    index_bytes = index_path.read_bytes()
    index = json.loads(index_bytes)
    if index["chartCommit"] != catalog["chartCommit"] or len(index["entries"]) != len({e["sha1"] for e in catalog["entries"]}):
        raise ValueError("Incomplete cloud index")
    version = index["chartVersion"]
    if not version or any(c not in "0123456789." for c in version):
        raise ValueError("Invalid chart version for archive name")
    archive = folder / f"Phigros_Touch_Plans_{version}_v{index['trajectoryVersion']}.zip"
    pack_zip(folder, archive)
    with archive.open("rb") as stream:
        archive_digest = hashlib.file_digest(stream, "sha256").hexdigest()
    receipt = {k: index[k] for k in ("chartVersion", "chartCommit", "trajectoryVersion", "planner")}
    receipt.update(indexBytes=len(index_bytes), indexSha256=hashlib.sha256(index_bytes).hexdigest(),
                   packName=archive.name, packBytes=archive.stat().st_size, packSha256=archive_digest)
    write_atomic(folder / "phigros-cloud-release-v1.json",
                 (json.dumps(receipt, separators=(",", ":")) + "\n").encode("ascii"))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("zip", type=Path)
    compiler = parser.add_mutually_exclusive_group()
    compiler.add_argument("--apk", type=Path, help="signed APK containing the updated planner")
    compiler.add_argument("--source-base", type=Path, help="compile the planner from source against the signed R15 baseline")
    parser.add_argument("--work", type=Path, required=True, help="persistent directory for verified members")
    parser.add_argument("--out", type=Path, help="output directory for a new standalone shard set")
    parser.add_argument("--jobs", type=int, default=2)
    parser.add_argument("--heap", default="650m", help="Java heap size for each compiler process")
    parser.add_argument("--github-base", help="download prefix for a new standalone shard set")
    parser.add_argument("--members-only", action="store_true", help="prepare local replacement tracks for the v5 installer")
    parser.add_argument("--drive-ids", type=Path, help="JSON object mapping published shard names to Drive file IDs")
    parser.add_argument("--archive", action="store_true", help="also create the complete offline ZIP and signed-build receipt")
    parser.add_argument("--pack-only", action="store_true")
    parser.add_argument("--partial", action="store_true", help="emit only completed shards while a compile is still running")
    args = parser.parse_args()
    if args.members_only and (args.pack_only or args.partial or args.archive):
        parser.error("--members-only does not publish or package shards")
    if not args.members_only and not (args.out and args.github_base):
        parser.error("use --members-only or supply --out and --github-base for a new shard set")
    if args.partial and args.archive:
        parser.error("--archive requires a complete library")
    if not 1 <= args.jobs <= 32 or (not args.pack_only and not (args.apk or args.source_base)):
        parser.error("supply --apk, --source-base or --pack-only and choose 1–32 jobs")
    args.zip, args.work = args.zip.resolve(), args.work.resolve()
    if args.out:
        args.out = args.out.resolve()
    args.work.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(args.zip) as archive:
        catalog = json.loads(archive.read("swordalt-catalog.json"))
    if not args.pack_only:
        compile_members(args, catalog["entries"])
    if args.members_only:
        return
    with zipfile.ZipFile(args.zip) as source:
        pack(args, catalog, source)
        if args.archive:
            write_atomic(args.out / "phigros-swordalt-catalog-v1.json", source.read("swordalt-catalog.json"))
            make_release_archive(args.out, catalog)


if __name__ == "__main__":
    main()
