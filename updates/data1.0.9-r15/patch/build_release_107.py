"""Build Phigros Script 1.0.7 with the Phigros Resource 4.2.0 cloud library."""
import argparse
import hashlib
import json
from pathlib import Path

RELEASE = "1.0.7"
VERSION_CODE = 11017
INDEX = "phigros-cloud-plans-v1.json"
RECEIPT = "phigros-cloud-release-v1.json"
PACK = "Phigros_Touch_Plans_4.2.0_v5.zip"
PLANNER = "gesture-clearance-v10"
TRAJECTORY_VERSION = 5


def library_assets(folder, catalog_path, work, base):
    """Embed the verified 4.2.0 identity and let the app range-read GitHub shards."""
    folder = Path(folder).resolve()
    catalog_data = catalog_path.read_bytes()
    index_data = (folder / INDEX).read_bytes()
    receipt_data = (folder / RECEIPT).read_bytes()
    catalog = json.loads(catalog_data)
    index = json.loads(index_data)
    receipt = json.loads(receipt_data)
    if catalog.get("version") != "4.2.0" or len(catalog.get("entries", [])) != 1075:
        raise ValueError("Expected the Phigros Resource 4.2.0 catalog")
    if index.get("version") != 1 or index.get("trajectoryVersion") != TRAJECTORY_VERSION:
        raise ValueError("Invalid 4.2.0 cloud index")
    if index.get("planner") != PLANNER or receipt.get("planner") != PLANNER:
        raise ValueError("The 4.2.0 planner identity is not gesture-clearance-v10")
    if index.get("chartVersion") != catalog.get("version") or index.get("chartCommit") != catalog.get("chartCommit"):
        raise ValueError("Cloud index and chart catalog disagree")
    if receipt.get("chartVersion") != index.get("chartVersion") or receipt.get("chartCommit") != index.get("chartCommit"):
        raise ValueError("Cloud receipt and chart catalog disagree")
    if receipt.get("packName") != PACK:
        raise ValueError("Unexpected 4.2.0 offline package name")
    archive = folder / PACK
    if not archive.is_file():
        raise ValueError("Missing 4.2.0 offline package")
    if receipt.get("packBytes") != archive.stat().st_size:
        raise ValueError("Offline package size does not match receipt")
    with archive.open("rb") as stream:
        if hashlib.file_digest(stream, "sha256").hexdigest() != receipt.get("packSha256"):
            raise ValueError("Offline package digest does not match receipt")
    if receipt.get("indexBytes") != len(index_data):
        raise ValueError("Cloud index size does not match receipt")
    if hashlib.sha256(index_data).hexdigest() != receipt.get("indexSha256"):
        raise ValueError("Cloud index digest does not match receipt")
    entries = index.get("entries", {})
    if set(entries) != {entry["sha1"] for entry in catalog["entries"]}:
        raise ValueError("4.2.0 cloud index does not cover every chart")
    for shard in index.get("shards", []):
        if not shard.get("github", "").startswith("https://github.com/"):
            raise ValueError("Cloud shard is missing a GitHub mirror")
        if shard.get("bytes", 0) <= 0 or not shard.get("sha256", "").isalnum():
            raise ValueError("Invalid cloud shard metadata")
    return {
        "assets/" + INDEX: index_data,
        "assets/" + RECEIPT: receipt_data,
        "assets/" + catalog_path.name: catalog_data,
    }


if __name__ == "__main__":
    from build_r17 import build, ROOT
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("base", type=Path)
    parser.add_argument("--key", type=Path, required=True)
    parser.add_argument("--cert", type=Path, required=True)
    parser.add_argument("--cloud-dir", type=Path, required=True)
    parser.add_argument("--plan-work", type=Path, required=True)
    parser.add_argument("--output", type=Path, default=ROOT / "deliverables/PhigrosScript_1.0.7.apk")
    args = parser.parse_args()
    build(args.base.resolve(), args.key.resolve(), args.cert.resolve(), args.output.resolve(),
          release=RELEASE, code=VERSION_CODE, cloud_dir=args.cloud_dir.resolve(), plan_work=args.plan_work.resolve())
