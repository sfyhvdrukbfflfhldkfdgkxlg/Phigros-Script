"""Focused gesture-planner regressions without building or signing an APK.

Compiles patch/src against the verified R15 baseline classes (dex2jar of
upload/baseline-r15.apk), the Android host models in tests/mock and the planner
regressions, then runs them on the host JVM. Nothing is signed, uploaded or
written outside the ignored work directory (default: <release>/r20-planner-work).

Run from updates/data1.0.9-r15:
    python patch/tests/planner/run_planner.py                # planner + retained r20 planner checks
    python patch/tests/planner/run_planner.py --only GesturePlannerV2Regression
    python patch/tests/planner/run_planner.py --base-jar r17-sg0xs2cz/base.jar
"""
import argparse
import hashlib
import os
from pathlib import Path
import shutil
import subprocess
import sys
import time

ROOT = Path(__file__).resolve().parents[3]
PATCH = ROOT / "patch"
BASE_APK = ROOT / "upload/baseline-r15.apk"
SDK = ROOT / "tools/platform/android-35/android.jar"
KOTLIN = ROOT / "tools/kotlin.jar"
JSON = ROOT / "tools/json.jar"
ECJ = ROOT / "tools/ecj.jar"

# New section-2 planner regressions, then retained r20/r14 planner checks that
# run purely on synthetic or bundled inputs.
PLANNER_TESTS = [
    ("patch/tests/planner/DispatchClearanceRegression.java", "io.github.phiscript.input.DispatchClearanceRegression"),
    ("patch/tests/planner/CloudTrackUpdateRegression.java", "io.github.phiscript.input.CloudTrackUpdateRegression"),
    ("patch/tests/planner/GesturePriorityRegression.java", "io.github.phiscript.input.GesturePriorityRegression"),
    ("patch/tests/planner/YellowGapRegression.java", "io.github.phiscript.input.YellowGapRegression"),
    ("patch/tests/planner/FlickGapRegression.java", "io.github.phiscript.input.FlickGapRegression"),
    ("patch/tests/planner/GesturePlannerV2Regression.java", "io.github.phiscript.input.GesturePlannerV2Regression"),
    ("patch/tests/planner/PlannerVersionRegression.java", "io.github.phiscript.input.PlannerVersionRegression"),
]
REPLAY_TESTS = [
    ("patch/tests/planner/PortableHandoffRegression.java", "io.github.phiscript.input.PortableHandoffRegression"),
]
RETAINED_TESTS = [
    ("patch/tests/r19/SubmissionSafetyRegression.java", "io.github.phiscript.input.SubmissionSafetyRegression"),
    ("patch/tests/r20/PhiraContactRegression.java", "io.github.phiscript.input.PhiraContactRegression"),
    ("patch/tests/r20/PhiraHoldAndFlickRegression.java", "io.github.phiscript.input.PhiraHoldAndFlickRegression"),
    ("patch/tests/r20/PhiraFlickRearmRegression.java", "io.github.phiscript.input.PhiraFlickRearmRegression"),
    ("patch/tests/r20/HoldOscillationRegression.java", "io.github.phiscript.input.HoldOscillationRegression"),
    ("patch/tests/r20/ContinuationWindowRegression.java", "io.github.phiscript.input.ContinuationWindowRegression"),
    ("patch/tests/r20/PreparedTrajectoryRegression.java", "io.github.phiscript.input.PreparedTrajectoryRegression"),
    ("patch/tests/r20/CloudProjectionRegression.java", "io.github.phiscript.input.CloudProjectionRegression"),
    ("patch/tests/r20/NoiseGestureRegression.java", "io.github.phiscript.input.NoiseGestureRegression"),
    ("patch/tests/r18/NoiseGeometryCacheRegression.java", "io.github.phiscript.engine.NoiseGeometryCacheRegression"),
    ("patch/tests/r20/NoiseGeometryLookupRegression.java", "io.github.phiscript.engine.NoiseGeometryLookupRegression"),
    ("patch/tests/r20/ContactVariationRegression.java", "io.github.phiscript.input.ContactVariationRegression"),
    ("patch/tests/r20/ImportOnlyPlaybackRegression.java", "io.github.phiscript.input.ImportOnlyPlaybackRegression"),
    ("patch/tests/r20/PlanningCancellationRegression.java", "io.github.phiscript.input.PlanningCancellationRegression"),
    ("patch/tests/r20/PlannerEquivalenceRegression.java", "io.github.phiscript.input.PlannerEquivalenceRegression"),
]


def run(*args, timeout=900, cwd=ROOT):
    started = time.time()
    print("+", " ".join(map(str, args)), flush=True)
    result = subprocess.run(list(map(str, args)), cwd=cwd, timeout=timeout)
    print(f"  exit={result.returncode} ({time.time()-started:.1f}s)", flush=True)
    return result.returncode


def cp(*paths):
    return os.pathsep.join(map(str, paths))


def compile_to(output, deps, files):
    if output.exists():
        shutil.rmtree(output)
    output.mkdir(parents=True)
    listing = output.parent / (output.name + "-sources.txt")
    listing.write_text("\n".join(str(Path(p)) for p in files) + "\n", encoding="utf-8")
    code = run("java", "-jar", ECJ, "-8", "-nowarn", "-encoding", "UTF-8", "-cp", deps, "-d", output, "@" + str(listing))
    if code:
        raise SystemExit(f"compile failed: {output.name}")


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--replay", type=Path, help="Desultory Signals AT JSON for real-chart checks")
    p.add_argument("--work", type=Path, default=ROOT / "r20-planner-work")
    p.add_argument("--base-jar", type=Path, help="reuse an existing dex2jar output of baseline-r15.apk")
    p.add_argument("--only", nargs="*", help="simple class names to run")
    p.add_argument("--no-retained", action="store_true", help="skip retained r20 planner regressions")
    a = p.parse_args()
    work = a.work.resolve()
    work.mkdir(parents=True, exist_ok=True)
    base = work / "base.jar"
    if a.base_jar:
        base = (ROOT / a.base_jar).resolve() if not a.base_jar.is_absolute() else a.base_jar
    elif not base.exists():
        if run("java", "-Xmx1600m", "-cp", ROOT / "tools/dex2jar/dex-tools-v2.4/lib/*",
               "com.googlecode.dex2jar.tools.Dex2jarCmd", "-f", "-o", base, BASE_APK):
            raise SystemExit("dex2jar failed")
    with BASE_APK.open("rb") as src:
        print("baseline-r15.apk sha256", hashlib.file_digest(src, "sha256").hexdigest())

    classes, models, tests = work / "classes", work / "models", work / "tests"
    compile_to(classes, cp(base, SDK, KOTLIN), sorted((PATCH / "src").rglob("*.java")))
    api = cp(classes, base, KOTLIN, JSON, SDK)
    compile_to(models, api, sorted((PATCH / "tests/mock").rglob("*.java")))
    selected = PLANNER_TESTS + ([] if a.no_retained else RETAINED_TESTS) + (REPLAY_TESTS if a.replay else [])
    if a.only:
        available = PLANNER_TESTS + RETAINED_TESTS + (REPLAY_TESTS if a.replay else [])
        selected = [t for t in available if t[1].rsplit(".", 1)[1] in a.only]
        unknown = set(a.only) - {t[1].rsplit(".", 1)[1] for t in selected}
        if unknown:
            p.error(f"Unavailable tests: {sorted(unknown)}. PortableHandoffRegression needs --replay.")
    if not selected:
        p.error("No test matched --only")
    for source, _ in selected:
        if not (ROOT / source).is_file():
            p.error(f"Missing regression: {source}")
    host = cp(tests, models, api)
    compile_to(tests, host, [ROOT / t[0] for t in selected])
    failures = []
    replay_checks = (".PhiraContactRegression", ".PortableHandoffRegression",
                     ".PhiraFlickRearmRegression", ".PhiraHoldAndFlickRegression")
    for _, cls in selected:
        replay = [a.replay.resolve()] if a.replay and cls.endswith(replay_checks) else []
        if run("java", "-Dfile.encoding=UTF-8", "-Xmx1200m", "-cp", host, cls, *replay):
            failures.append(cls)
    print()
    for _, cls in selected:
        print(("FAIL " if cls in failures else "PASS ") + cls)
    sys.exit(1 if failures else 0)


if __name__ == "__main__":
    main()
