"""Publish the verified candidate as a prerelease. Existing releases are never overwritten."""
import argparse
import hashlib
import http.client
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import time
from urllib.parse import quote
from zipfile import ZipFile

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
sys.path.insert(0, str(ROOT / ".github/scripts/data1_1_1"))
from publish import REPO, api, check_assets
from restore import require

TAG = "1.0.6-rc1"
APK = f"PhigrosScript_{TAG}.apk"
SOURCE = f"PhigrosScript_{TAG}_Source.zip"
LAB = f"TouchLab_{TAG}.zip"
IX = "TouchLab-IX.html"
PATCH = "updates/data1.0.9-r15/patch"
TRUSTED = {
    APK: "f46361982cb3b6244d3ce733236c8580c1defc92bca0699e4374601c3dd6cbbe",
    IX: "9f4921bde93f242bfe562e11ea59f6c6c4d3914d2e2307764c0799fdb2742e95"
}


def info(path):
    with path.open("rb") as stream:
        return {"size": path.stat().st_size, "sha256": hashlib.file_digest(stream, "sha256").hexdigest()}


def source(dist, tree):
    # Export only the active patch and its supporting documentation. Keep old
    # build logs, previous transports and local working files out of the ZIP.
    paths = ["LICENSE", "README.md", PATCH, "updates/data1.0.9-r15/DATA1.1.0.md",
             "updates/1.0.5/README.md", "updates/"+TAG, ".github/workflows/publish-1-0-6-rc1.yml",
             ".github/scripts/data1_1_1/publish.py", ".github/scripts/data1_1_1/restore.py",
             ":(exclude)"+PATCH+"/results/**"]
    prefix = "PhigrosScript_"+TAG+"/"
    subprocess.run(["git", "archive", "--format=zip", "--prefix="+prefix,
                    "--output="+str(dist / SOURCE), tree, "--", *paths], cwd=ROOT, check=True)
    with ZipFile(dist/SOURCE) as archive:
        names = archive.namelist()
        for path in ["tools/touch_lab/verify.cjs", "tools/touch_lab/engine.js", "build_release.py",
                     "src/io/github/phiscript/input/CloudTrackUpdate.java", "tests/run_release.py"]:
            require(prefix+PATCH+"/"+path in names, "Missing source "+path)
        for name in names:
            require(not name.lower().endswith((".apk", ".pk8", ".pem", ".key", ".jks", ".keystore", ".log", ".ppr", ".pyc"))
                    and "/.codex/" not in name and "/__pycache__/" not in name and "/release-data/" not in name, name)
        require(archive.testzip() is None, "Source archive check failed")
    print("Verified source", len(names), info(dist/SOURCE))


def validate(dist):
    required = {APK, SOURCE, LAB, IX, "SHA256SUMS.txt"}
    require({p.name for p in dist.iterdir()} == required, "Unexpected release files")
    expected = {k:info(dist/k) for k in required}
    for name, digest in TRUSTED.items():
        require(expected[name]["sha256"] == digest, "Unverified file "+name)
    listed = (dist/"SHA256SUMS.txt").read_text("utf8")
    require(listed == "".join(expected[k]["sha256"]+"  "+k+"\n" for k in sorted(required-{"SHA256SUMS.txt"})),
            "Release checksums out of date")
    with ZipFile(dist/LAB) as lab:
        files = lab.namelist()
        require(len(files)==len(set(files)) and len([f for f in files if f.startswith("TouchLab/data/")])==1065,
                "Simulator catalog incomplete")
        require("index.html" in files and "TouchLab/index.html" in files and IX in files, "Missing viewer")
        data = json.loads(lab.read("verification/summary.json"))
        require(data["simulationOnly"] and data["chapterIX"]["ap"]==data["chapterIX"]["charts"]==8
                and data["chapterIX"]["Perfect"]==data["chapterIX"]["count"]==11314
                and data["matrixAP"]==data["matrixRuns"]==480 and data["senderAudit"]["masked"]==0,
                "Acceptance results do not match")
        require(data["apk"][APK]["sha256"] == TRUSTED[APK] and
                hashlib.sha256(lab.read(IX)).hexdigest() == TRUSTED[IX], "Tested and published versions differ")
    return expected


def upload(release_id, path):
    endpoint = f"/repos/{REPO}/releases/{release_id}/assets?name="+quote(path.name)
    headers = {"Authorization":"Bearer "+os.environ["GH_TOKEN"], "User-Agent":"Phigros-Script-release",
               "Content-Type":"application/octet-stream", "Content-Length":str(path.stat().st_size),
               "Accept":"application/vnd.github+json", "X-GitHub-Api-Version":"2022-11-28"}
    conn = http.client.HTTPSConnection("uploads.github.com", timeout=1200)
    try:
        with path.open("rb") as stream:
            conn.request("POST",endpoint,body=stream,headers=headers)
        response = conn.getresponse()
        require(response.status==201, f"Upload failed for {path.name} ({response.status})")
        return json.loads(response.read())
    finally:
        conn.close()


def find_existing():
    release = api("GET", "releases/tags/"+TAG, optional=True)
    if release:
        return release
    for release in api("GET","releases?per_page=100"):
        if release["tag_name"] == TAG:
            return release


def publish(dist):
    require(os.environ.get("GITHUB_REPOSITORY")==REPO and os.environ.get("GITHUB_REF")=="refs/heads/main",
            "Expected the release repository on main")
    commit = os.environ["GITHUB_SHA"]
    require(re.fullmatch("[a-f0-9]{40}",commit) and
            subprocess.check_output(["git","rev-parse","HEAD"],cwd=ROOT,text=True).strip()==commit, "Wrong commit")
    expected = validate(dist)
    notes = (HERE/"README.md").read_text("utf-8")
    notes += f"\n\n[本版提交 / Source commit](https://github.com/{REPO}/commit/{commit})\n"
    current = api("GET","git/ref/tags/"+TAG,optional=True)
    require(not current or current["object"]["sha"]==commit, "A different tag already exists")
    stable = api("GET","releases/latest")["tag_name"]
    release = find_existing()
    attrs = {"name":"Phigros Script "+TAG, "tag_name":TAG, "target_commitish":commit, "body":notes,
             "draft":True, "prerelease":True, "make_latest":"false"}
    if not release:
        release = api("POST","releases",body=attrs)
    require(release["prerelease"] and release["target_commitish"]==commit, "Existing release differs")
    key = "releases/"+str(release["id"])
    if release["draft"]:
        for filename in [APK, SOURCE, IX, LAB, "SHA256SUMS.txt"]:
            for attempt in range(3):
                release = api("GET",key)
                require(release["draft"] and release["target_commitish"]==commit, "Draft changed")
                seen = check_assets(release, expected, complete=False)
                if filename in seen:
                    break
                print("Uploading", filename, expected[filename], flush=True)
                try:
                    asset = upload(release["id"], dist/filename)
                except (OSError,http.client.HTTPException):
                    if attempt == 2:
                        raise
                    time.sleep(5*(attempt+1))
                    continue
                check_assets({"assets":[asset]}, expected, complete=False)
                break
        check_assets(api("GET",key),expected,complete=True)
        api("PATCH", key, body={**attrs,"draft":False})
    for attempt in range(9):
        result = api("GET","releases/tags/"+TAG,optional=True)
        ref = api("GET","git/ref/tags/"+TAG,optional=True)
        if result and ref and not result["draft"] and result["prerelease"] and ref["object"]["sha"]==commit:
            check_assets(result, expected, complete=True)
            require(api("GET","releases/latest")["tag_name"]==stable, "Latest stable release changed")
            print("Verified",result["html_url"],"stable",stable,flush=True)
            return
        time.sleep(3)
    raise RuntimeError("Published tag did not become visible")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("command",choices=["source","validate","publish"])
    parser.add_argument("dist",type=Path)
    parser.add_argument("--tree",default="HEAD")
    args = parser.parse_args()
    target = args.dist.resolve()
    if args.command=="source":
        source(target,args.tree)
    elif args.command=="validate":
        print(validate(target))
    else:
        publish(target)