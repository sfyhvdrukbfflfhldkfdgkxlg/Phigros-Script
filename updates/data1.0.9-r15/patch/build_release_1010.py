"""Build 1.0.10 from the verified baseline with the 4.2.0 touch library."""
from pathlib import Path
import argparse

RELEASE = "1.0.10"
VERSION_CODE = 11021

if __name__ == "__main__":
    from build_r17 import build, ROOT
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("base", type=Path)
    for name in ("key", "cert", "cloud-dir", "plan-work"):
        parser.add_argument("--" + name, type=Path, required=True)
    parser.add_argument("--output", type=Path, default=ROOT / "deliverables" / f"PhigrosScript_{RELEASE}.apk")
    args = parser.parse_args()
    build(args.base.resolve(), args.key.resolve(), args.cert.resolve(), args.output.resolve(),
          release=RELEASE, code=VERSION_CODE, cloud_dir=args.cloud_dir.resolve(), plan_work=args.plan_work.resolve())
