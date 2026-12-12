"""Restore a signed Phigros Script build and verify its release assets."""
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import time
from urllib.error import URLError
from urllib.parse import quote
from urllib.request import Request, urlopen
from zipfile import ZipFile

sys.path.insert(0, str(Path(__file__).parent / "data1_1_1"))
from publish import REPO, api, check_assets
from restore import manifest_at, metadata, require, restore

VERSIONS = {"data1.1.3": 11005, "data1.1.3-r2": 11006, "data1.1.3-r3": 11007, "1.0.0": 11008, "1.0.1": 11009, "1.0.2": 11010, "1.0.3": 11011, "1.0.4": 11012, "1.0.5": 11013}
TAG = sys.argv[3] if len(sys.argv) > 3 else "data1.1.3"
CODE = VERSIONS[TAG]
EXPECTED_SHARDS = {"1.0.0": 33, "1.0.4": 26, "1.0.5": 12}
DATA = Path("updates") / TAG / "release-data"
PATCH = "updates/data1.0.9-r15/patch"


def find_release():
    named = api("GET", f"releases/tags/{TAG}", optional=True)
    if named is not None:
        return named
    # Drafts can be listed before GitHub creates the tag ref.
    page = 1
    while True:
        releases = api("GET", f"releases?per_page=100&page={page}")
        for release in releases:
            if release["tag_name"] == TAG:
                return release
        if len(releases) < 100:
            return None
        page += 1


def stage_r3_shard(dist):
    name = "phigros-plans-v1-032.bin"
    signed_apk = dist / f"PhigrosScript_{TAG}.apk"
    with ZipFile(signed_apk) as apk:
        index = json.loads(apk.read("assets/phigros-cloud-plans-v1.json"))
    url = f"https://github.com/{REPO}/releases/download/{TAG}/{name}"
    require(len(index["shards"]) == 33 and index["shards"][32]["github"] == url,
            "Expected the new chart shard in the signed app index")
    shard = index["shards"][32]
    raw = (DATA / name).read_bytes()
    info = metadata(raw)
    require(info == {"size": shard["bytes"], "sha256": shard["sha256"]}, "Chart shard mismatch")
    (dist / name).write_bytes(raw)
    return {name: info}


def stage_offline_mirror(dist, file_id):
    """Verify a public full ZIP against the receipt embedded in the signed app."""
    import hashlib
    require(re.fullmatch(r"[A-Za-z0-9_-]{12,100}", file_id), "Invalid ZIP file ID")
    with ZipFile(dist / f"PhigrosScript_{TAG}.apk") as apk:
        index_name = "phigros-cloud-plans-v1.json"
        raw = apk.read("assets/" + index_name)
        receipt = json.loads(apk.read("assets/phigros-cloud-release-v1.json"))
    index = json.loads(raw)
    require(metadata(raw)["sha256"] == receipt["indexSha256"], "Signed index SHA mismatch")
    size = receipt["packBytes"]
    require(0 < size <= 1024 ** 3 and len(index["entries"]) == 1065
            and len(index["shards"]) == EXPECTED_SHARDS[TAG],
            "Unexpected ZIP size or chart coverage")
    url = "https://drive.usercontent.google.com/download?export=download&confirm=t&id=" + file_id
    path = dist / "offline-drive-download.tmp"
    digest = hashlib.sha256()
    try:
        with path.open("wb") as stream:
            for start in range(0, size, 8 * 1024 ** 2):
                end = min(size, start + 8 * 1024 ** 2) - 1
                request = Request(url, headers={"Range": f"bytes={start}-{end}", "Accept-Encoding": "identity",
                                                "User-Agent": f"PhigrosScript/{TAG}"})
                for attempt in range(3):
                    try:
                        with urlopen(request, timeout=120) as response:
                            require(response.status == 206 and response.headers.get("Content-Range") ==
                                    f"bytes {start}-{end}/{size}", "ZIP range mismatch")
                            block = response.read(end - start + 2)
                        require(len(block) == end - start + 1, "Short ZIP range")
                        break
                    except (TimeoutError, URLError, ValueError):
                        if attempt == 2:
                            raise
                        time.sleep(2 ** attempt)
                stream.write(block)
                digest.update(block)
        require(digest.hexdigest() == receipt["packSha256"], "ZIP differs from signed receipt")
        assets = {index_name: metadata(raw)}
        names = [f"phigros-plans-v1-{i:03d}.bin" for i in range(len(index["shards"]))]
        with ZipFile(path) as package:
            require(package.namelist() == [index_name, *names] and package.read(index_name) == raw,
                    "ZIP layout or index mismatch")
            (dist / index_name).write_bytes(raw)
            for name, shard in zip(names, index["shards"]):
                require(shard["github"] == f"https://github.com/{REPO}/releases/download/{TAG}/{name}",
                        "Unexpected mirror URL")
                body = package.read(name)
                assets[name] = metadata(body)
                require(assets[name] == {"size": shard["bytes"], "sha256": shard["sha256"]}, "Shard mismatch")
                (dist / name).write_bytes(body)
        return assets
    finally:
        path.unlink(missing_ok=True)


def stage_drive_mirrors(dist):
    index_name = "phigros-cloud-plans-v1.json"
    with ZipFile(dist / f"PhigrosScript_{TAG}.apk") as apk:
        index_bytes = apk.read("assets/" + index_name)
    index = json.loads(index_bytes)
    assets = {}
    for i, shard in enumerate(index["shards"]):
        name = f"phigros-plans-v1-{i:03d}.bin"
        require(shard["github"] == f"https://github.com/{REPO}/releases/download/{TAG}/{name}",
                f"Unexpected mirror URL for {name}")
        require(re.fullmatch(r"[A-Za-z0-9_-]+", shard["drive"]) and 0 < shard["bytes"] <= 32 * 1024 * 1024,
                f"Invalid Drive file or length for {name}")
        url = "https://drive.usercontent.google.com/download?export=download&confirm=t&id=" + shard["drive"]
        request = Request(url, headers={"Range": f"bytes=0-{shard['bytes']-1}",
                                        "Accept-Encoding": "identity", "User-Agent": f"PhigrosScript/{TAG}"})
        for attempt in range(3):
            try:
                with urlopen(request, timeout=90) as response:
                    raw = response.read(shard["bytes"] + 1)
                info = metadata(raw)
                require(info == {"size": shard["bytes"], "sha256": shard["sha256"]}, f"{name} checksum mismatch")
                break
            except (TimeoutError, URLError, ValueError):
                if attempt == 2:
                    raise
                time.sleep(2 ** attempt)
        (dist / name).write_bytes(raw)
        assets[name] = info
    require(len(index["entries"]) == 1065 and len(assets) == EXPECTED_SHARDS[TAG],
            f"Incomplete {TAG} chart library")
    (dist / index_name).write_bytes(index_bytes)
    assets[index_name] = metadata(index_bytes)
    return assets


def publish(dist, baseline):
    require(os.environ["GITHUB_REPOSITORY"] == REPO and os.environ["GITHUB_REF"] == "refs/heads/main",
            "Run on the main branch of the release repository")
    commit = os.environ["GITHUB_SHA"]
    patch = subprocess.check_output(["git", "rev-parse", f"{commit}:{PATCH}"], text=True).strip()
    manifest = manifest_at(DATA / "manifest.json", TAG, CODE)
    require(patch == manifest["patch_tree"], "Signed patch source mismatch")
    restore(baseline, DATA, dist, TAG, CODE)
    assets = manifest["assets"].copy()
    if TAG == "data1.1.3-r3":
        assets.update(stage_r3_shard(dist))
    if CODE >= 11012 and os.environ.get("PHIGROS_OFFLINE_PACK_DRIVE_ID"):
        assets.update(stage_offline_mirror(dist, os.environ["PHIGROS_OFFLINE_PACK_DRIVE_ID"]))
    elif TAG == "1.0.0" or CODE >= 11012:
        assets.update(stage_drive_mirrors(dist))
    if CODE >= 11012:
        sys.path.insert(0, str(Path(PATCH) / "tools"))
        from pack_feijipan_plans import pack
        with ZipFile(dist / f"PhigrosScript_{TAG}.apk") as apk:
            for name in ("phigros-swordalt-catalog-v1.json", "phigros-cloud-release-v1.json"):
                raw = apk.read("assets/" + name)
                (dist / name).write_bytes(raw)
                assets[name] = metadata(raw)
        index = json.loads((dist / "phigros-cloud-plans-v1.json").read_bytes())
        catalog = json.loads((dist / "phigros-swordalt-catalog-v1.json").read_bytes())
        receipt = json.loads((dist / "phigros-cloud-release-v1.json").read_bytes())
        require(receipt["indexSha256"] == assets["phigros-cloud-plans-v1.json"]["sha256"] and
                receipt["indexBytes"] == assets["phigros-cloud-plans-v1.json"]["size"] and
                receipt["chartCommit"] == index["chartCommit"] == catalog["chartCommit"] and
                receipt["trajectoryVersion"] == index["trajectoryVersion"] and
                receipt["planner"] == index["planner"] and
                set(index["entries"]) == {row["sha1"] for row in catalog["entries"]},
                "The signed chart catalog, index and receipt disagree")
        name = receipt["packName"]
        require(re.fullmatch(r"Phigros_Touch_Plans_[0-9.]+_v[0-9]+\.zip", name), "Invalid pack name")
        pack(dist, dist / name)
        assets[name] = {"sha256": receipt["packSha256"], "size": receipt["packBytes"]}
        require(metadata((dist / name).read_bytes()) == assets[name], "Full ZIP differs from signed receipt")
    if TAG == "1.0.3":
        import shutil
        cloud = Path(os.environ["RUNNER_TEMP"]) / "cloud"
        for name in ("phigros-cloud-plans-v1.json", "phigros-swordalt-catalog-v1.json",
                     "phigros-cloud-release-v1.json", "phigros-plans-v1-033.bin", "Phigros_Touch_Plans_4.1.0.1.zip"):
            shutil.copyfile(cloud / name, dist / name)
            assets[name] = metadata((dist / name).read_bytes())
    if TAG == "1.0.2":
        evidence = {
            "Desultory_Signals_AT18_AP.ppr": "627600411afb02507956f9a1c4314413b59cb26d2e694ebcc427a755a2ac4e96",
            "Desultory_Signals_AT18_AP.png": "cb53e523e8b3f416f84e701a50d117b8aedc711570bcf2152c975d914925caec",
        }
        for name, digest in evidence.items():
            raw = (DATA.parent / "evidence" / name).read_bytes()
            info = metadata(raw)
            require(info["sha256"] == digest, f"AP evidence checksum mismatch for {name}")
            (dist / name).write_bytes(raw)
            assets[name] = info
    sums = "".join(f"{assets[name]['sha256']}  {name}\n" for name in sorted(assets)).encode("ascii")
    (dist / "SHA256SUMS.txt").write_bytes(sums)
    assets["SHA256SUMS.txt"] = metadata(sums)

    tag_ref = f"git/ref/tags/{TAG}"
    tag = api("GET", tag_ref, optional=True)
    require(tag is None or tag["object"]["sha"] == commit, "The tag already names another release")
    notes = (DATA.parent / "README.md").read_text(encoding="utf-8")
    notes = notes.split("## 构建与验证 / Build and verify", 1)[0].rstrip()
    notes += f"\n\n[发布源码 / Release source](https://github.com/{REPO}/tree/{commit})\n"
    release = find_release()
    if release is None:
        release = api("POST", "releases", body={"tag_name": TAG, "target_commitish": commit, "draft": True,
                                               "name": f"Phigros Script {TAG}", "body": notes})
    require(release["tag_name"] == TAG and release["target_commitish"] == commit
            and not release["prerelease"], "Unexpected release identity")
    endpoint = f"releases/{release['id']}"
    if release["draft"]:
        for item in release["assets"]:
            if item["name"] in assets and item["state"] == "starter" and item["size"] == 0:
                api("DELETE", f"releases/assets/{item['id']}")
        present = check_assets(api("GET", endpoint), assets, complete=False)
        for name in sorted(assets.keys() - present):
            api("POST", endpoint + "/assets?name=" + quote(name), upload=(dist / name).read_bytes())
        check_assets(api("GET", endpoint), assets, complete=True)
        api("PATCH", endpoint, body={"draft": False, "make_latest": "true", "body": notes})
    latest = api("GET", "releases/latest")
    previous = {"data1.1.3-r2": "data1.1.3", "data1.1.3-r3": "data1.1.3-r2",
                "1.0.0": "data1.1.3-r3", "1.0.1": "1.0.0", "1.0.2": "1.0.1", "1.0.3": "1.0.2", "1.0.4": "1.0.3", "1.0.5": "1.0.4"}.get(TAG)
    if latest["id"] != release["id"] and latest["tag_name"] == previous:
        # Resume if the release became public before GitHub marked it latest.
        public = api("GET", endpoint)
        require(not public["draft"] and not public["prerelease"], "Release is not public and stable")
        check_assets(public, assets, complete=True)
        require(api("GET", tag_ref)["object"]["sha"] == commit, "Published tag mismatch")
        api("PATCH", endpoint, body={"make_latest": "true"})
        latest = api("GET", "releases/latest")
    require(latest["id"] == release["id"] and not latest["draft"] and not latest["prerelease"],
            "Stable release is not latest")
    check_assets(latest, assets, complete=True)
    require(api("GET", tag_ref)["object"]["sha"] == commit, "Published tag mismatch")
    print(latest["html_url"])


if __name__ == "__main__":
    publish(Path(sys.argv[1]), Path(sys.argv[2]))
