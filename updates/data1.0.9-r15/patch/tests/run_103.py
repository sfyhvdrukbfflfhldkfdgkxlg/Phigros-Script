"""Verify 1.0.3's signed identity, 4.1.0.1 catalogs and upgrade from 1.0.2."""
import hashlib
from zipfile import ZipFile

from run_101 import check_identity, CLOUD_INDEXES
from run_111 import main


def checks(apk, previous):
    check_identity(apk, "1.0.3", 11011, {
        **CLOUD_INDEXES,
        "phigros-swordalt-catalog-v1.json": "bccfbb82f2bddbd6154838f6d96a441db70cb988961f361857df82a9ebf6ee8d",
        "phigros-cloud-delta-v1.json": "c95bd450689516d862a8eb8f55ed35ab7e30c33ff5228aaa318efced7dd0b3e3",
    })
    if previous is not None:
        with previous.open("rb") as src:
            assert hashlib.file_digest(src, "sha256").hexdigest() == "1b8fefae586e27c19311e6f3015f4d0bb3490ae62650772ed450be7ef4539594"
        check_identity(previous, "1.0.2", 11010)
    print("PASS 1.0.3 package identity, certificate, library catalogs and upgrade version")


if __name__ == "__main__":
    main("1.0.3", 11011, checks)
