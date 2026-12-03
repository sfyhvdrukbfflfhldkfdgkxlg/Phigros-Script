"""Exercise the 1.0.2 APK and verify in-place upgrade compatibility with 1.0.1."""
import hashlib

from run_101 import check_identity
from run_111 import main


def upgrade_checks(apk, previous):
    check_identity(apk, "1.0.2", 11010)
    if previous is not None:
        expected = "f853fbf47b0f8c8da42b1d12f0ac08c21dd794ca9c2f215294ed372fd4ca7c00"
        with previous.open("rb") as source:
            assert hashlib.file_digest(source, "sha256").hexdigest() == expected, "Expected official 1.0.1 APK"
        check_identity(previous, "1.0.1", 11009)
    print("PASS 1.0.2 Android package, signer, version code and cloud chart index.")


if __name__ == "__main__":
    main("1.0.2", 11010, upgrade_checks)
