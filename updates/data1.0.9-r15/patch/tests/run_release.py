"""Verify the signed APK, unchanged public v5 archive and all reconstructed tracks."""
import argparse
import gzip
import hashlib
import json
import struct
from pathlib import Path
from tempfile import TemporaryDirectory
from zipfile import ZipFile
from run_101 import check_identity
from run_r16 import ROOT, compile_to, cp, run


def check_upgrades(app, archive, index, work):
    expected = {"assets/touch-v10/" + desc["fingerprint"] + ".gz" for desc in index["entries"].values()}
    names = [n for n in app.namelist() if n.startswith("assets/touch-v10/")]
    assert len(names) == len(expected) == len(index["entries"]) and set(names) == expected
    shard = None
    for key, desc in sorted(index["entries"].items(), key=lambda item: (item[1]["shard"],item[1]["offset"])):
        if desc["shard"] != shard:
            shard = desc["shard"]
            block = archive.read(f"phigros-plans-v1-{shard:03}.bin")
            assert hashlib.sha256(block).hexdigest() == index["shards"][shard]["sha256"]
        offset = desc["offset"]
        original = gzip.decompress(block[offset:offset+desc["length"]])
        start = 114 + struct.unpack_from(">I",original,74)[0]
        delta = gzip.decompress(app.read("assets/touch-v10/"+desc["fingerprint"]+".gz"))
        magic, old, new = struct.unpack_from(">4sII",delta)
        assert magic == b"PTD2" and len(original)-start == old and 64 <= new <= 40 * 1024**2
        p, cursor, tracks = 12, start, bytearray()
        while p < len(delta):
            skip, size = struct.unpack_from(">ii", delta, p)
            p += 8
            cursor += skip
            assert skip >= 0 and cursor <= len(original) and 0 < abs(size) <= new - len(tracks)
            if size > 0:
                assert cursor + size <= len(original)
                tracks.extend(original[cursor:cursor+size])
                cursor += size
            else:
                assert p - size <= len(delta)
                tracks.extend(delta[p:p-size])
                p -= size
        assert len(tracks) == new and p == len(delta)
        assert tracks[76:].startswith(b"gesture-clearance-v10|") and tracks[10:74].decode() == desc["fingerprint"]
        assert hashlib.sha256(memoryview(tracks)[:-32]).digest() == tracks[-32:]
        if work:
            compiled = gzip.decompress((work / "members" / (key+".ptg.gz")).read_bytes())
            assert compiled[:110] == original[:110] and compiled[114:start] == original[114:start]
            assert compiled[start:] == tracks
    print(f"PASS verified all {len(expected)} v10 upgrades from the signed APK")


def export_reference(apk, pack, output, device=()):
    """Run the published 1.0.5 importer with the same test viewport as the candidate."""
    check_identity(apk, "1.0.5", 11013, {})
    tools = ROOT / "tools"
    with TemporaryDirectory(prefix="reference-", dir=ROOT) as tmp:
        work = Path(tmp)
        jar = work / "published.jar"
        run("java", "-Xmx1100m", "-cp", str(tools/"dex2jar/dex-tools-v2.4/lib/*"),
            "com.googlecode.dex2jar.tools.Dex2jarCmd", "-f", "-o", jar, apk)
        api = cp(jar, tools/"kotlin.jar", tools/"json.jar", tools/"platform/android-35/android.jar")
        models, tests = work/"models", work/"tests"
        compile_to(models, api, *sorted((ROOT/"patch/tests/mock").rglob("*.java")))
        host = cp(tests, models, api)
        compile_to(tests, host, "patch/tests/cloud/OfflineCloudPackRegression.java")
        run("java", "-Dfile.encoding=UTF-8", "-Xmx800m", "-Djava.io.tmpdir="+tmp, *device,
            "-Dphiscript.chapter="+str(ROOT/"patch/tools/touch_lab/chapter9.json"),
            "-Dphiscript.export="+str(output), "-cp", host,
            "io.github.phiscript.assets.OfflineCloudPackRegression", apk, pack, "--v5", timeout=1800)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("pack", type=Path)
    parser.add_argument("--previous", type=Path)
    parser.add_argument("--old-pack", type=Path)
    parser.add_argument("--plan-work", type=Path)
    parser.add_argument("--device-tracks", type=Path, help="export the actual device archives for the offline touch lab")
    parser.add_argument("--dispatch-tracks", type=Path, help="also run the APK accessibility sender against the virtual device")
    parser.add_argument("--callback-ms", type=int, nargs="+", default=[2], metavar="MS",
                        help="virtual completion latencies, e.g. 2 4 8. Extra runs use callback-Nms subdirectories")
    parser.add_argument("--reference-tracks", type=Path, help="also export the 1.0.5 device archives")
    parser.add_argument("--display",nargs=3,type=int,metavar=("WIDTH","HEIGHT","DPI"),
                        default=(1920,1080,160),help="simulated landscape display in pixels and dpi")
    parser.add_argument("--replay", type=Path)
    args = parser.parse_args()
    apk, pack = args.apk.resolve(), args.pack.resolve()
    width,height,dpi=args.display
    if not (200<=height<=width<=16384 and 40<=dpi<=960):
        parser.error("invalid --display geometry")
    if (any(ms<0 or ms>100 for ms in args.callback_ms)
            or len(set(args.callback_ms))!=len(args.callback_ms)):
        parser.error("--callback-ms requires distinct values in 0..100")
    if args.dispatch_tracks and not args.device_tracks:
        parser.error("--dispatch-tracks requires --device-tracks")
    device=[f"-Dphiscript.width={width}",f"-Dphiscript.height={height}",f"-Dphiscript.dpi={dpi}"]
    if args.reference_tracks:
        if not args.previous or not args.device_tracks or args.reference_tracks.resolve() == args.device_tracks.resolve():
            parser.error("--reference-tracks requires --previous and a separate --device-tracks path")
        export_reference(args.previous.resolve(), pack, args.reference_tracks.resolve(), device)
    check_identity(apk, "1.0.6", 11016, {})
    if args.previous:
        check_identity(args.previous.resolve(), "1.0.5", 11013, {})
    with ZipFile(apk) as app, ZipFile(pack) as archive:
        idx = "phigros-cloud-plans-v1.json"
        index = archive.read(idx)
        assert app.read("assets/" + idx) == index
        receipt = json.loads(app.read("assets/phigros-cloud-release-v1.json"))
        assert receipt["indexSha256"] == hashlib.sha256(index).hexdigest()
        assert json.loads(index)["trajectoryVersion"] == receipt["trajectoryVersion"] == 5
        assert json.loads(index)["planner"] == receipt["planner"] == "gesture-clearance-v8"
        assert "assets/phigros-cloud-delta-v1.json" not in app.namelist()
        check_upgrades(app,archive,json.loads(index),args.plan_work)
    with TemporaryDirectory(prefix="v5-check-",dir=ROOT) as tmp:
        work = Path(tmp)
        library = work / "final.jar"
        tools = ROOT / "tools"
        run("java","-Xmx1400m","-cp",str(tools/"dex2jar/dex-tools-v2.4/lib/*"),
            "com.googlecode.dex2jar.tools.Dex2jarCmd","-f","-o",library,apk)
        api = cp(library,tools/"kotlin.jar",tools/"json.jar",tools/"platform/android-35/android.jar")
        models, tests = work/"models", work/"tests"
        compile_to(models,api,*sorted((ROOT/"patch/tests/mock").rglob("*.java")))
        host = cp(tests,models,api)
        checks = ["GesturePriorityRegression","YellowGapRegression","FlickGapRegression","PlannerVersionRegression",
                  "CloudTrackUpdateRegression","DispatchClearanceRegression"]
        if args.replay:
            checks.append("PortableHandoffRegression")
        native = ["r17/NoiseImportRegression", "r20/NativeImportPreparationRegression", "r20/PreparedStoreRegression",
                  "r20/PhiraSourceReuseRegression"]
        compile_to(tests,host,"patch/tests/cloud/OfflineCloudPackRegression.java","patch/tests/cloud/FeijipanRangeRegression.java",
                   "patch/tests/src/Regression.java", *["patch/tests/"+test+".java" for test in native],
                   *(["patch/tools/touch_lab/DispatchProbe.java"] if args.dispatch_tracks else []),
                   *["patch/tests/planner/"+name+".java" for name in checks])
        for name in checks + [test.split("/")[-1] for test in native]:
            run("java","-Dfile.encoding=UTF-8","-Xmx650m","-Djava.io.tmpdir="+tmp,"-cp",host,"io.github.phiscript.input."+name,
                *([args.replay.resolve()] if name=="PortableHandoffRegression" else []), timeout=900)
        props=[*device,"-Dphiscript.chapter="+str(ROOT/"patch/tools/touch_lab/chapter9.json")]
        if args.device_tracks:
            props.append("-Dphiscript.export="+str(args.device_tracks.resolve()))
        run("java","-Dfile.encoding=UTF-8","-Xmx800m","-Djava.io.tmpdir="+tmp,*props,"-cp",host,
            "io.github.phiscript.assets.OfflineCloudPackRegression",apk,pack,"--v5",
            *([args.old_pack.resolve()] if args.old_pack else []),timeout=1200)
        if args.dispatch_tracks:
            for i,callback in enumerate(args.callback_ms):
                output=args.dispatch_tracks.resolve()
                if i:
                    output=output/f"callback-{callback}ms"
                run("java","-Dfile.encoding=UTF-8","-Xmx650m","-Djava.io.tmpdir="+tmp,*device,
                    f"-Dphiscript.callback={callback}","-cp",host,"io.github.phiscript.input.DispatchProbe",
                    args.device_tracks.resolve(),ROOT/"patch/tools/touch_lab/chapter9.json",output,timeout=1200)
        run("java","-Dfile.encoding=UTF-8","-Xmx650m","-Djava.io.tmpdir="+tmp,"-cp",host,
            "io.github.phiscript.assets.FeijipanRangeRegression",pack,timeout=900)
    print("PASS signed 1.0.6 APK cloud/offline integration")


if __name__ == "__main__":
    main()
