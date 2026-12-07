"""Assemble a full cloud library from the signed legacy index and bundled updates."""
import argparse
import hashlib
import json
from pathlib import Path
from shutil import copyfile

from pack_feijipan_plans import INDEX, pack
from build_cloud_plans import inspect_member

ASSETS = Path(__file__).resolve().parents[1] / "assets"
CATALOG = "phigros-swordalt-catalog-v1.json"
RECEIPT = "phigros-cloud-release-v1.json"
DRIVE = "1sjx4WFZE_TapfAt0Bu4Vgq-ORLjYy2lt"
MIRROR = "https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/download/1.0.3/"


def read(name):
    return json.loads((ASSETS / name).read_bytes())


def write(path, data):
    path.write_bytes((json.dumps(data, separators=(",", ":")) + "\n").encode())


def sha(path):
    with path.open("rb") as f:
        return hashlib.file_digest(f, "sha256").hexdigest()


def build(base, output):
    index = read(INDEX)
    catalog = read(CATALOG)
    update = read("phigros-cloud-delta-v1.json")
    if (index["chartCommit"] != update["baseCommit"] or catalog["chartCommit"] != update["chartCommit"]
            or catalog["version"] != update["chartVersion"] or len(index["shards"]) != 33):
        raise ValueError("Mismatched catalog revisions")
    if base.resolve() == output.resolve() or ASSETS.resolve() == output.resolve():
        raise ValueError("Use a separate output directory")
    output.mkdir(parents=True, exist_ok=True)
    index["chartCommit"] = catalog["chartCommit"]
    index["chartVersion"] = catalog["version"]
    number = len(index["shards"])
    for i, shard in enumerate(index["shards"]):
        name = f"phigros-plans-v1-{i:03}.bin"
        target = output / name
        if not target.is_file() or sha(target) != shard["sha256"]:
            copyfile(base / name, target)
    shard = output / f"phigros-plans-v1-{number:03}.bin"
    with shard.open("wb") as out:
        for key, entry in sorted(update["entries"].items()):
            source = ASSETS / f"touch-{key}.bin"
            if (sha(source) != entry["sha256"] or source.stat().st_size != entry["length"]
                    or inspect_member(source) != (entry["fingerprint"], entry["bytes"])):
                raise ValueError(f"Corrupt touch member {key}")
            del index["entries"][entry.pop("previous")]
            index["entries"][key] = dict(shard=number, offset=out.tell(), **entry)
            out.write(source.read_bytes())
    if set(index["entries"]) != {row["sha1"] for row in catalog["entries"]}:
        raise ValueError("Incomplete catalog")
    index["shards"].append(dict(github=MIRROR+shard.name, drive=DRIVE,
                                bytes=shard.stat().st_size, sha256=sha(shard)))
    write(output / INDEX, index)
    copyfile(ASSETS / CATALOG, output / CATALOG)
    archive = output / ("Phigros_Touch_Plans_" + catalog["version"] + ".zip")
    pack(output, archive)
    write(output / RECEIPT, dict(chartVersion=catalog["version"], chartCommit=catalog["chartCommit"],
          indexSha256=sha(output / INDEX), indexBytes=(output / INDEX).stat().st_size,
          packName=archive.name, packBytes=archive.stat().st_size, packSha256=sha(archive),
          shardName=shard.name, shardBytes=shard.stat().st_size, shardSha256=sha(shard)))
    if (ASSETS / RECEIPT).is_file() and (ASSETS / RECEIPT).read_bytes() != (output / RECEIPT).read_bytes():
        raise ValueError("Output differs from the pinned release receipt")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("base", type=Path, help="Folder with the original 33 cloud shards")
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    build(args.base, args.output)
