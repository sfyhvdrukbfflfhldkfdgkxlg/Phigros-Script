"""Build Phigros Script 1.0.8 with the 4.2.0 catalog size fix."""
from pathlib import Path
from build_release_107 import library_assets

RELEASE = "1.0.8"
VERSION_CODE = 11018

if __name__ == "__main__":
    import argparse
    from build_r17 import build, ROOT
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("base", type=Path)
    parser.add_argument("--key", type=Path, required=True)
    parser.add_argument("--cert", type=Path, required=True)
    parser.add_argument("--cloud-dir", type=Path, required=True)
    parser.add_argument("--plan-work", type=Path, required=True)
    parser.add_argument("--output", type=Path, default=ROOT / "deliverables/PhigrosScript_1.0.8.apk")
    args = parser.parse_args()
    build(args.base.resolve(), args.key.resolve(), args.cert.resolve(), args.output.resolve(),
          release=RELEASE, code=VERSION_CODE, cloud_dir=args.cloud_dir.resolve(), plan_work=args.plan_work.resolve())
