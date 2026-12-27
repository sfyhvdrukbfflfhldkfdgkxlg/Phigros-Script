"""Regression tests for the signed 1.0.10 APK, not the source class tree.

Run from the r15 directory:
    python patch/tests/run_1010.py app.apk Phigros_Touch_Plans_4.2.0_v5.zip
Optional --media-out probe.mp4 needs PyAV and NumPy. Synthetic beeps only.
"""
import argparse
import os
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path


ROOT = Path(__file__).resolve().parents[2]
TESTS = ROOT / "patch/tests"
TOOLS = ROOT / "tools"


def run(*args):
    subprocess.run([str(arg) for arg in args], cwd=ROOT, check=True)


def cp(*parts):
    return os.pathsep.join(str(p) for p in parts)


def compile_java(work, name, deps, sources):
    destination = work / name
    destination.mkdir()
    inputs = work / (name + ".txt")
    inputs.write_text("".join('"' + f.as_posix() + '"\n' for f in sources), encoding="utf-8")
    run("java", "-Xmx600m", "-jar", TOOLS / "ecj.jar", "-8", "-nowarn",
        "-encoding", "UTF-8", "-cp", cp(*deps), "-d", destination, "@" + str(inputs))
    return destination


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("pack", type=Path)
    parser.add_argument("--media-out", type=Path)
    args = parser.parse_args()
    apk = args.apk.resolve(strict=True)
    pack = args.pack.resolve(strict=True)
    with zipfile.ZipFile(apk) as package:
        session = package.read("classes5.dex")
        for reference in (b"AdaptiveVisualTracker;", b"playObserved", b"SharedChartPlayback;"):
            if reference not in session:
                raise ValueError("Missing native session integration " + repr(reference))
        if b"RecordingSettings;" not in package.read("classes4.dex"):
            raise ValueError("Missing audio permission integration")
        for name in (b"DownloadedCharts;", b"RetryVisualCalibration;", b"CourseSetup;", b"MotionWindow;"):
            if name not in package.read("classes12.dex"):
                raise ValueError("Missing patch class " + repr(name))
    with tempfile.TemporaryDirectory(prefix="phi1010-") as folder:
        work = Path(folder)
        jar = work / "signed.jar"
        run("java", "-Xmx1300m", "-cp", TOOLS / "dex2jar/dex-tools-v2.4/lib/*",
            "com.googlecode.dex2jar.tools.Dex2jarCmd", "-f", "-o", jar, apk)
        api = [jar, TOOLS / "kotlin.jar", TOOLS / "json.jar", TOOLS / "platform/android-35/android.jar"]
        def execute(deps, name, *extra):
            run("java", "-Xmx950m", "-Dfile.encoding=UTF-8", "-Djava.io.tmpdir=" + str(work),
                "-cp", cp(*deps), "io.github.phiscript." + name, *extra)
        def java_files(path):
            return sorted((TESTS / path).rglob("*.java"))
        models = compile_java(work, "models", api, java_files("mock"))
        core = compile_java(work, "core", [models, *api],
                            java_files("11010") + [TESTS / "src/CourseClockRegression.java",
                                                   TESTS / "src/CourseGateRegression.java",
                                                   TESTS / "cloud/OfflineCloudPackRegression.java"])
        for name in ("vision.VisualRegression", "capture.CourseClockRegression", "capture.AlignmentRegression",
                     "capture.CourseGateRegression", "root.CoursePicksRegression"):
            execute([core, models, *api], name)
        for name in ("assets.DownloadedChartsRegression", "assets.OfflineCloudPackRegression"):
            execute([core, models, *api], name, apk, pack, "--v5")
        course = compile_java(work, "course", api, java_files("coursemock") + [TESTS / "src/CourseEngineRegression.java"])
        execute([course, *api], "capture.CourseEngineRegression")
        video = compile_java(work, "video", [models, *api], java_files("r13/mock") +
                             [TESTS / "r13/CaptureRegression.java", TESTS / "r13/VideoPolicyTest.java",
                              TESTS / "r15/RecordingProfilesRegression.java"])
        for name in ("record.CaptureRegression", "record.VideoPolicyTest", "record.RecordingProfilesRegression"):
            execute([video, models, *api], name)
        audio = compile_java(work, "audio", [models, *api], java_files("audio"))
        for name in ("record.GameAudioInputRegression", "record.GameAudioMuxerRegression"):
            execute([audio, models, *api], name)
        if args.media_out:
            run(sys.executable, TESTS / "audio/verify_media.py", cp(audio, models, *api), args.media_out.resolve())


if __name__ == "__main__":
    main()
