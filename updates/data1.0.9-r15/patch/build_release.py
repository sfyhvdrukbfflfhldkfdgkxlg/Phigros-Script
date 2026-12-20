"""Build the current release from R15 and verify every portable chart before signing."""
import argparse
import gzip
import hashlib
import io
import json
import struct
from pathlib import Path
from zipfile import ZIP_STORED, ZipFile

from tools.build_cloud_plans import V5_BASE, V5_POLICY, TRAJECTORY_VERSION, compiler_identity, read_member

INDEX = "phigros-cloud-plans-v1.json"
RECEIPT = "phigros-cloud-release-v1.json"
RELEASE = "1.0.6"
VERSION_CODE = 11016
V5_INDEX = "426ec5ef3512281059aeb6ff7eba4e1f610f5d70ea4d7069f55a3867334ce39d"
PACK = f"Phigros_Touch_Plans_4.1.0.1_v{TRAJECTORY_VERSION}.zip"


def track_ranges(data):
    """Yield event ID and byte range from a verified portable PTG v5."""
    position = 76 + struct.unpack_from(">H", data, 74)[0] + 72
    events = struct.unpack_from(">I", data, position - 4)[0]
    for _ in range(events):
        note, samples = struct.unpack_from(">I18xI", data, position)
        end = position + 26 + samples * 15 + (samples + 7) // 8
        if not samples or end > len(data) - 32:
            raise ValueError("Invalid PTG event bounds")
        yield note, position, end
        position = end
    if position != len(data) - 32:
        raise ValueError("Unindexed PTG data")


def touch_update(original, replacement):
    """PTD2 instructions contain a forward skip and a signed run length.
    Positive runs copy bytes from v5. Negative runs carry exact replacement bytes.
    Compare every byte before reusing an event. Input and output offsets may differ.
    """
    encoded = bytearray(struct.pack(">4sII", b"PTD2", len(original), len(replacement)))
    old = {note: (start, end) for note, start, end in track_ranges(original)}
    spans = []
    base = 0
    for note, start, end in track_ranges(replacement):
        if note not in old:
            continue
        left, right = old[note]
        if left < base or right - left != end - start or original[left:right] != replacement[start:end]:
            continue
        if spans and base == left and spans[-1][2] == start:
            spans[-1] = (spans[-1][0], spans[-1][1], end)
        else:
            spans.append((left, start, end))
        base = right

    base = cursor = 0
    for left, start, end in spans:
        if cursor < start:
            encoded.extend(struct.pack(">ii", 0, cursor - start))
            encoded.extend(replacement[cursor:start])
        encoded.extend(struct.pack(">ii", left - base, end - start))
        base = left + end - start
        cursor = end
    if cursor < len(replacement):
        encoded.extend(struct.pack(">ii", 0, cursor - len(replacement)))
        encoded.extend(replacement[cursor:])
    return gzip.compress(encoded, compresslevel=6, mtime=0)


def library_assets(folder, catalog_path, work, base):
    """Preserve published byte ranges and include one precomputed upgrade per source."""
    if not work or json.loads((work / "compiler-identity.json").read_bytes()) != compiler_identity(base, True):
        raise ValueError("Replacement plans were not compiled from this checkout and baseline")
    assets = {}
    folder = Path(folder)
    catalog_data = catalog_path.read_bytes()
    index_data = (folder / INDEX).read_bytes()
    receipt_data = (folder / RECEIPT).read_bytes()
    catalog = json.loads(catalog_data)
    index = json.loads(index_data)
    receipt = json.loads(receipt_data)
    for meta in (index, receipt):
        if (meta.get("trajectoryVersion") != TRAJECTORY_VERSION or meta.get("planner") != V5_POLICY
                or meta.get("chartCommit") != catalog["chartCommit"]
                or meta.get("chartVersion") != catalog["version"]):
            raise ValueError("Incompatible catalog or trajectory revision")
    if index.get("version") != 1 or not index.get("shards"):
        raise ValueError("Invalid cloud index")
    if (receipt["indexBytes"] != len(index_data)
            or not hashlib.sha256(index_data).hexdigest() == receipt["indexSha256"] == V5_INDEX):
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
            if shard["github"] != V5_BASE + name or not shard.get("drive"):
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
                fingerprint, timeline, original = read_member(io.BytesIO(compressed), V5_POLICY)
                if fingerprint != member["fingerprint"] or 114 + len(timeline) + len(original) != member["bytes"]:
                    raise ValueError(f"Stale touch plan {key}")
                updated, new_timeline, replacement = read_member(work / "members" / f"{key}.ptg.gz")
                if updated != fingerprint or new_timeline != timeline:
                    raise ValueError(f"Replacement changes the source or timeline for {key}")
                assets[f"assets/touch-v10/{fingerprint}.gz"] = touch_update(original, replacement)
                cursor += length
            if cursor != len(data):
                raise ValueError(f"Unindexed bytes in {name}")
    if len(assets) != len(entries):
        raise ValueError("Duplicate source fingerprints")
    assets.update({"assets/" + INDEX: index_data, "assets/" + RECEIPT: receipt_data,
                   "assets/" + catalog_path.name: catalog_data})
    return assets


if __name__ == "__main__":
    from build_r17 import build, ROOT
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("base", type=Path)
    parser.add_argument("--key", type=Path, required=True)
    parser.add_argument("--cert", type=Path, required=True)
    parser.add_argument("--cloud-dir", type=Path, required=True)
    parser.add_argument("--plan-work", type=Path, required=True, help="output of build_cloud_plans.py --members-only")
    parser.add_argument("--output", type=Path, default=ROOT / f"deliverables/PhigrosScript_{RELEASE}.apk")
    args = parser.parse_args()
    build(args.base.resolve(), args.key.resolve(), args.cert.resolve(), args.output.resolve(),
          release=RELEASE, code=VERSION_CODE, cloud_dir=args.cloud_dir.resolve(), plan_work=args.plan_work.resolve())
