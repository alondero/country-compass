#!/usr/bin/env python3
"""Check that the restored historical maps were built from the border data in this checkout.

The maps are binary files on the `assets` branch while their source is on `main`, so a border fix
can be merged without its rebuilt maps. The release workflow runs this after restoring the assets.
"""
import hashlib
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
BUILT = ROOT / "app" / "src" / "main" / "assets" / "historical.json"
SOURCES = [
    ROOT / "data-src" / "historical" / "borders.json",
    ROOT / "tools" / "build_history.py",
    ROOT / "tools" / "history_map.py",
    ROOT / "tools" / "build_map.py",
]


def source_digest() -> str:
    """Fingerprint of everything that decides the historical maps, whatever the line endings."""
    h = hashlib.sha256()
    for path in SOURCES:
        h.update(path.read_bytes().replace(b"\r\n", b"\n"))
    return h.hexdigest()


def main() -> int:
    built = json.loads(BUILT.read_text(encoding="utf-8")).get("source")
    if built == source_digest():
        print("historical maps match their source")
        return 0
    print("::error::The historical maps are out of date. Run tools/build_history.py --maps-only and "
          "tools/pack_assets.py, then commit build/assets-branch/assets to the assets branch.")
    return 1


if __name__ == "__main__":
    raise SystemExit(main())
