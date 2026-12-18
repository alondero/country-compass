#!/usr/bin/env python3
"""Download the current national flag of every covered country.

Primary source: flagcdn.com (PNG, 640 px wide).  Fallback: the Wikimedia Commons
file "Flag of <name>.svg" rendered at 500 px.
Output: data-src/flags/<cca2>.png  (+ data-src/flags/manifest.json)
"""
import json
import sys
import time
import urllib.parse
import urllib.request
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "data-src"
OUT = SRC / "flags"
UA = "WorldAtlasBuilder/1.0 (educational app; dev@example.org)"
COMMONS = "https://commons.wikimedia.org/w/api.php"


def get(url, timeout=60):
    req = urllib.request.Request(url, headers={"User-Agent": UA})
    for attempt in range(4):
        try:
            with urllib.request.urlopen(req, timeout=timeout) as r:
                return r.read()
        except Exception:  # noqa: BLE001
            if attempt == 3:
                raise
            time.sleep(1.5 * (attempt + 1))


def commons_flag(name):
    title = f"File:Flag of {name}.svg"
    qs = urllib.parse.urlencode({
        "action": "query", "titles": title, "prop": "imageinfo", "iiprop": "url",
        "iiurlwidth": 500, "format": "json", "formatversion": 2,
    })
    d = json.loads(get(f"{COMMONS}?{qs}").decode())
    pages = d.get("query", {}).get("pages", [])
    ii = (pages[0].get("imageinfo") or [None])[0] if pages else None
    if not ii or not ii.get("thumburl"):
        return None
    return get(ii["thumburl"])


def main():
    base = json.loads((SRC / "base.json").read_text(encoding="utf-8"))
    OUT.mkdir(parents=True, exist_ok=True)
    manifest = {}
    failed = []
    for code, v in sorted(base.items()):
        cca2 = v["cca2"].lower()
        dest = OUT / f"{cca2}.png"
        ok = False
        src = None
        if dest.exists():
            try:
                Image.open(dest).verify()
                ok = True
                src = "cached"
            except Exception:  # noqa: BLE001
                dest.unlink(missing_ok=True)
        if not ok:
            try:
                data = get(f"https://flagcdn.com/w640/{cca2}.png")
                dest.write_bytes(data)
                Image.open(dest).verify()
                ok, src = True, "flagcdn"
            except Exception:  # noqa: BLE001
                try:
                    data = commons_flag(v["name"])
                    if data:
                        dest.write_bytes(data)
                        Image.open(dest).verify()
                        ok, src = True, "commons"
                except Exception:  # noqa: BLE001
                    pass
            time.sleep(0.05)
        if not ok:
            failed.append(code)
            continue
        im = Image.open(dest)
        manifest[code] = {"file": dest.name, "source": src, "width": im.width, "height": im.height}
    (OUT / "manifest.json").write_text(json.dumps(manifest, indent=1), encoding="utf-8")
    print(f"{len(manifest)}/195 flags ready; failed: {failed}")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
