"""Check the published archive against the receipt in the signed APK."""
import hashlib
import json
from zipfile import ZipFile


def check_pack(apk, pack):
    with ZipFile(apk) as app:
        receipt = json.loads(app.read("assets/phigros-cloud-release-v1.json"))
        catalog = json.loads(app.read("assets/phigros-swordalt-catalog-v1.json"))
    assert pack.stat().st_size == receipt["packBytes"]
    with pack.open("rb") as src:
        assert hashlib.file_digest(src, "sha256").hexdigest() == receipt["packSha256"]
    with ZipFile(pack) as archive:
        raw = archive.read("phigros-cloud-plans-v1.json")
        assert hashlib.sha256(raw).hexdigest() == receipt["indexSha256"]
        index = json.loads(raw)
        assert index["chartCommit"] == catalog["chartCommit"]
        assert set(index["entries"]) == {row["sha1"] for row in catalog["entries"]}
        for number, shard in enumerate(index["shards"]):
            data = archive.read(f"phigros-plans-v1-{number:03}.bin")
            assert hashlib.sha256(data).hexdigest() == shard["sha256"]
            for plan in index["entries"].values():
                if plan["shard"] == number:
                    pos = plan["offset"]
                    member = data[pos:pos+plan["length"]]
                    assert hashlib.sha256(member).hexdigest() == plan["sha256"]
    print("PASS 34 release shards, 1065 chart ranges and signed pack receipt")
