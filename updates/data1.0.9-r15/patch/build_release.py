"""Build the current release from R15 and verify every portable chart before signing."""
import argparse
import hashlib
import io
import json
from pathlib import Path
from zipfile import ZIP_STORED, ZipFile

from tools.build_cloud_plans import DEFAULT_BASE, POLICY, TRAJECTORY_VERSION, inspect_member

INDEX = "phigros-cloud-plans-v1.json"
RECEIPT = "phigros-cloud-release-v1.json"
RELEASE = "1.0.5"
VERSION_CODE = 11013
PACK = f"Phigros_Touch_Plans_4.1.0.1_v{TRAJECTORY_VERSION}.zip"


def library_assets(folder, catalog_path):
    """Verify the actual downloadable ZIP and return the three small APK assets."""
    folder = Path(folder)
    catalog_data = catalog_path.read_bytes()
    index_data = (folder / INDEX).read_bytes()
    receipt_data = (folder / RECEIPT).read_bytes()
    catalog = json.loads(catalog_data)
    index = json.loads(index_data)
    receipt = json.loads(receipt_data)
    for meta in (index, receipt):
        if (meta.get("trajectoryVersion") != TRAJECTORY_VERSION or meta.get("planner") != POLICY
                or meta.get("chartCommit") != catalog["chartCommit"]
                or meta.get("chartVersion") != catalog["version"]):
            raise ValueError("Incompatible catalog or trajectory revision")
    if index.get("version") != 1 or not index.get("shards"):
        raise ValueError("Invalid cloud index")
    if receipt["indexBytes"] != len(index_data) or hashlib.sha256(index_data).hexdigest() != receipt["indexSha256"]:
        raise ValueError("Index differs from release metadata")
    if receipt["packName"] != PACK:
        raise ValueError("Unexpected portable package filename")
    archive = folder / PACK
    with archive.open("rb") as stream:
        if archive.stat().st_size != receipt["packBytes"] or hashlib.file_digest(stream, "sha256").hexdigest() != receipt["packSha256"]:
            raise ValueError("Offline package differs from release metadata")

    entries = index["entries"]
    if set(entries) != {entry["sha1"] for entry in catalog["entries"]}:
        raise ValueError("Incomplete chart coverage")
    by_shard = [[] for _ in index["shards"]]
    for key, entry in entries.items():
        number = entry["shard"]
        if number < 0 or number >= len(by_shard):
            raise ValueError(f"Invalid shard for {key}")
        by_shard[number].append((entry["offset"], key, entry))

    names = [f"phigros-plans-v1-{i:03}.bin" for i in range(len(by_shard))]
    with ZipFile(archive) as package:
        if package.namelist() != [INDEX, *names] or package.read(INDEX) != index_data:
            raise ValueError("Offline and online indexes differ")
        position = 0
        for info in package.infolist():
            # Feijipan serves ranges against the local file headers, without the central directory.
            if (info.compress_type != ZIP_STORED or info.flag_bits != 0 or info.extra
                    or info.header_offset != position):
                raise ValueError("ZIP does not support deterministic public ranges")
            position += 30 + len(info.filename.encode("ascii")) + info.file_size
        for name, shard, members in zip(names, index["shards"], by_shard):
            if (shard["github"] != DEFAULT_BASE + name or not shard.get("drive")
                    or not DEFAULT_BASE.endswith(f"/{RELEASE}/")):
                raise ValueError(f"Missing or mismatched mirror for {name}")
            data = package.read(name)
            if len(data) != shard["bytes"] or hashlib.sha256(data).hexdigest() != shard["sha256"]:
                raise ValueError(f"Damaged shard {name}")
            cursor = 0
            for offset, key, member in sorted(members):
                length = member["length"]
                if offset != cursor or not 0 < length <= 16 * 1024**2:
                    raise ValueError(f"Invalid range for {key}")
                compressed = data[offset:offset+length]
                if hashlib.sha256(compressed).hexdigest() != member["sha256"]:
                    raise ValueError(f"Damaged member {key}")
                if inspect_member(io.BytesIO(compressed)) != (member["fingerprint"], member["bytes"]):
                    raise ValueError(f"Stale touch plan {key}")
                cursor += length
            if cursor != len(data):
                raise ValueError(f"Unindexed bytes in {name}")
    return {"assets/" + INDEX: index_data, "assets/" + RECEIPT: receipt_data,
            "assets/" + catalog_path.name: catalog_data}


if __name__ == "__main__":
    from build_r17 import build, ROOT
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("base", type=Path)
    parser.add_argument("--key", type=Path, required=True)
    parser.add_argument("--cert", type=Path, required=True)
    parser.add_argument("--cloud-dir", type=Path, required=True)
    parser.add_argument("--output", type=Path, default=ROOT / f"deliverables/PhigrosScript_{RELEASE}.apk")
    args = parser.parse_args()
    build(args.base.resolve(), args.key.resolve(), args.cert.resolve(), args.output.resolve(),
          release=RELEASE, code=VERSION_CODE, cloud_dir=args.cloud_dir.resolve())
