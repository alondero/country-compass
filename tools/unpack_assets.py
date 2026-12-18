#!/usr/bin/env python3
"""Restore app/src/main/assets from the `assets` branch.

  python3 tools/unpack_assets.py [directory]     # default: .assets-branch/assets

The directory holds manifest.json and chunk_NNN.txt as written by tools/pack_assets.py. The
archive's checksum is verified before anything is written, and only regular files under
assets/ are extracted.
"""
import base64
import hashlib
import io
import json
import sys
import tarfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DEST = ROOT / "app" / "src" / "main"


def main() -> int:
    src = Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / ".assets-branch" / "assets"
    manifest = json.loads((src / "manifest.json").read_text(encoding="utf-8"))
    b64 = "".join((src / f"chunk_{n:03d}.txt").read_text(encoding="utf-8") for n in range(manifest["chunks"]))
    archive = base64.b64decode(b64)
    if hashlib.sha256(archive).hexdigest() != manifest["sha256"]:
        print("assets archive checksum mismatch", file=sys.stderr)
        return 1
    written = 0
    with tarfile.open(fileobj=io.BytesIO(archive), mode="r:gz") as tar:
        for member in tar.getmembers():
            parts = Path(member.name).parts
            if not member.isfile() or len(parts) < 2 or parts[0] != "assets" or ".." in parts:
                print(f"refusing to extract {member.name}", file=sys.stderr)
                return 1
            target = DEST.joinpath(*parts)
            target.parent.mkdir(parents=True, exist_ok=True)
            extracted = tar.extractfile(member)
            if extracted is None:
                return 1
            target.write_bytes(extracted.read())
            written += 1
    print(f"restored {written} files into {DEST / 'assets'}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
