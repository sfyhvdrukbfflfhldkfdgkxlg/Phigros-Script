"""Verify 1.0.5 identity and download contracts using the real signed APK."""
import argparse
import hashlib
import json
import os
from pathlib import Path
from tempfile import TemporaryDirectory
from zipfile import ZipFile
from run_101 import check_identity
from run_r16 import ROOT, compile_to, cp, run


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("pack", type=Path)
    parser.add_argument("--previous", type=Path)
    parser.add_argument("--old-pack", type=Path)
    args = parser.parse_args()
    apk, pack = args.apk.resolve(), args.pack.resolve()
    check_identity(apk, "1.0.5", 11013, {})
    if args.previous:
        check_identity(args.previous.resolve(), "1.0.4", 11012, {})
    with ZipFile(apk) as app, ZipFile(pack) as archive:
        idx = "phigros-cloud-plans-v1.json"
        index = archive.read(idx)
        assert app.read("assets/" + idx) == index
        receipt = json.loads(app.read("assets/phigros-cloud-release-v1.json"))
        assert receipt["indexSha256"] == hashlib.sha256(index).hexdigest()
        assert json.loads(index)["trajectoryVersion"] == receipt["trajectoryVersion"] == 5
        assert json.loads(index)["planner"] == receipt["planner"] == "gesture-clearance-v8"
        assert "assets/phigros-cloud-delta-v1.json" not in app.namelist()
    with TemporaryDirectory(prefix="v5-check-",dir=ROOT) as tmp:
        work = Path(tmp)
        previous = os.environ.get("JAVA_TOOL_OPTIONS", "")
        os.environ["JAVA_TOOL_OPTIONS"] = previous + f' "-Djava.io.tmpdir={tmp}"'
        library = work / "final.jar"
        tools = ROOT / "tools"
        run("java","-Xmx1400m","-cp",str(tools/"dex2jar/dex-tools-v2.4/lib/*"),
            "com.googlecode.dex2jar.tools.Dex2jarCmd","-f","-o",library,apk)
        api = cp(library,tools/"kotlin.jar",tools/"json.jar",tools/"platform/android-35/android.jar")
        models, tests = work/"models", work/"tests"
        compile_to(models,api,*sorted((ROOT/"patch/tests/mock").rglob("*.java")))
        host = cp(tests,models,api)
        compile_to(tests,host,"patch/tests/cloud/OfflineCloudPackRegression.java","patch/tests/cloud/FeijipanRangeRegression.java")
        run("java","-Dfile.encoding=UTF-8","-Xmx750m","-cp",host,
            "io.github.phiscript.assets.OfflineCloudPackRegression",apk,pack,"--v5",
            *([args.old_pack.resolve()] if args.old_pack else []),timeout=1200)
        run("java","-Dfile.encoding=UTF-8","-Xmx650m","-cp",host,
            "io.github.phiscript.assets.FeijipanRangeRegression",pack,timeout=900)
    print("PASS signed 1.0.5 APK cloud/offline integration")


if __name__ == "__main__":
    main()
