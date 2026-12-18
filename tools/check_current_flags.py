#!/usr/bin/env python3
"""Check that every "current flag" image the app ships matches the flag shown on Wikipedia.

flagcdn.com is quick but can lag behind a flag change (Honduras went back to navy blue in
January 2026, Syria changed in 2024-25). For each country this script fetches the lead image of
the English Wikipedia article "Flag of <country>", compares it with the bundled image, and
replaces the bundled image when they differ.

  python3 tools/check_current_flags.py            # report only
  python3 tools/check_current_flags.py --apply    # replace mismatching images
"""
import json
import sys
import time
import urllib.parse
import urllib.request
from pathlib import Path

from PIL import Image, ImageChops, ImageStat

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "data-src"
UA = "WorldAtlasBuilder/1.0 (educational app; dev@example.org)"
WP = "https://en.wikipedia.org/w/api.php"
THRESHOLD = 10.0  # mean absolute difference per channel (0-255) that counts as a different flag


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


def flat(im, size=(96, 64)):
    """Letterbox onto white and resize, so shape and colour both count in the comparison."""
    im = im.convert("RGBA")
    bg = Image.new("RGBA", im.size, (255, 255, 255, 255))
    bg.alpha_composite(im)
    bg = bg.convert("RGB")
    bg.thumbnail(size)
    canvas = Image.new("RGB", size, (255, 255, 255))
    canvas.paste(bg, ((size[0] - bg.width) // 2, (size[1] - bg.height) // 2))
    return canvas


def main():
    apply = "--apply" in sys.argv
    # Afghanistan is the one deliberate exception: Wikipedia's lead image is the Taliban flag,
    # while the app keeps the tricolour of the internationally recognised government and explains
    # the white flag in the flag story.
    exclude = set(sys.argv[sys.argv.index("--exclude") + 1].split(",")) if "--exclude" in sys.argv else set()
    base = json.loads((SRC / "base.json").read_text(encoding="utf-8"))
    out_dir = SRC / "flags-commons"
    out_dir.mkdir(exist_ok=True)
    report = []
    for code, v in sorted(base.items()):
        cca2 = v["cca2"].lower()
        current = SRC / "flags" / f"{cca2}.png"
        title = v.get("wiki_title") or v["name"]
        qs = urllib.parse.urlencode({
            "action": "query", "titles": f"Flag of {title}", "prop": "pageimages",
            "pithumbsize": 960, "redirects": 1, "format": "json", "formatversion": 2,
        })
        try:
            d = json.loads(get(f"{WP}?{qs}").decode())
            page = (d.get("query", {}).get("pages") or [{}])[0]
            src = page.get("thumbnail", {}).get("source")
            if not src:
                report.append((code, "no page image", None))
                continue
            data = get(src)
            ref_path = out_dir / f"{cca2}.png"
            ref_path.write_bytes(data)
            ref = Image.open(ref_path)
            diff = ImageStat.Stat(ImageChops.difference(flat(Image.open(current)), flat(ref))).mean
            score = sum(diff) / 3.0
            if score > THRESHOLD:
                report.append((code, f"differs by {score:.1f}", ref_path))
                if apply and code not in exclude:
                    ref = ref.convert("RGBA")
                    if ref.width > 640:
                        ref = ref.resize((640, round(ref.height * 640 / ref.width)), Image.LANCZOS)
                    ref.save(current, format="PNG", optimize=True)
            else:
                ref_path.unlink(missing_ok=True)
        except Exception as e:  # noqa: BLE001
            report.append((code, f"error: {e}", None))
        time.sleep(0.15)

    manifest_path = SRC / "flags" / "manifest.json"
    manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    for code, what, _ in report:
        if apply and what.startswith("differs") and code in manifest and code not in exclude:
            manifest[code]["source"] = "commons"
    manifest_path.write_text(json.dumps(manifest, indent=1), encoding="utf-8")

    print(f"{len(base)} countries checked; {len(report)} need attention")
    for code, what, _ in report:
        print(f"  {code}: {what}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
