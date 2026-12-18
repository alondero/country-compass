#!/usr/bin/env python3
"""Build review sheets: one row per country showing every flag in its timeline with the year
and title it is shown under in the app. Used to eyeball that captions match the images.

  python3 tools/review_sheets.py            # writes data-src/review/sheet_XX.png
"""
import json
import math
import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "app" / "src" / "main" / "assets"
OUT = ROOT / "data-src" / "review"


def font(size):
    for f in ("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",
              "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"):
        if Path(f).exists():
            return ImageFont.truetype(f, size)
    return ImageFont.load_default()


def wrap(draw, text, fnt, width):
    words = text.split()
    lines, cur = [], ""
    for w in words:
        t = (cur + " " + w).strip()
        if draw.textlength(t, font=fnt) <= width:
            cur = t
        else:
            if cur:
                lines.append(cur)
            cur = w
    if cur:
        lines.append(cur)
    return lines[:2]


def main():
    # Read straight from the research sources (not the assembled bundle) so the sheets always
    # reflect the latest content.
    base = json.loads((ROOT / "data-src" / "base.json").read_text(encoding="utf-8"))
    data = []
    for code, b in sorted(base.items()):
        rp = ROOT / "data-src" / "research" / f"{code}.json"
        if not rp.exists():
            continue
        r = json.loads(rp.read_text(encoding="utf-8"))
        idx = {}
        lp = ROOT / "data-src" / "lab" / code / "index.json"
        if lp.exists():
            idx = {i["idx"]: i for i in json.loads(lp.read_text(encoding="utf-8"))}
        tl = []
        for t in (r.get("flag_story") or {}).get("timeline", []):
            im = t.get("image", "")
            if im.startswith("idx:"):
                item = idx.get(int(im[4:]))
                path = ROOT / "data-src" / "lab" / code / item["file"] if item else None
            else:
                path = ROOT / "data-src" / "flags" / f"{b['cca2'].lower()}.png"
            tl.append({"year": t["year"], "title": t["title"], "path": path})
        data.append({"code": code, "name": b["name"], "timeline": tl})
    OUT.mkdir(parents=True, exist_ok=True)
    f_b = font(17)
    f_s = font(13)
    cell_w, img_h, row_h = 190, 110, 150
    per_sheet = 10
    rows = [c for c in data if c["timeline"]]
    if len(sys.argv) > 2 and sys.argv[1] == "--country":
        want = {x.upper() for x in sys.argv[2:]}
        rows = [c for c in rows if c["code"] in want]
        per_sheet = 1
    sheets = math.ceil(len(rows) / per_sheet)
    for s in range(sheets):
        chunk = rows[s * per_sheet:(s + 1) * per_sheet]
        width = 150 + cell_w * 9 + 30
        sheet = Image.new("RGB", (width, 40 + row_h * len(chunk)), (250, 250, 250))
        dr = ImageDraw.Draw(sheet)
        dr.text((10, 10), f"review sheet {s + 1}/{sheets}", fill=(0, 0, 0), font=f_b)
        for r, c in enumerate(chunk):
            y = 40 + r * row_h
            dr.rectangle([0, y, width, y + row_h - 1], outline=(210, 210, 210))
            dr.text((10, y + 8), c["code"], fill=(0, 0, 0), font=f_b)
            for i, line in enumerate(wrap(dr, c["name"], f_s, 130)):
                dr.text((10, y + 32 + i * 16), line, fill=(40, 40, 40), font=f_s)
            dr.text((10, y + 70), f"{len(c['timeline'])} entries", fill=(90, 90, 90), font=f_s)
            for k, t in enumerate(c["timeline"][:9]):
                x = 150 + k * cell_w
                path = t["path"]
                try:
                    im = Image.open(path).convert("RGBA")
                    im.thumbnail((cell_w - 12, img_h - 40))
                    bg = Image.new("RGBA", im.size, (255, 255, 255, 255))
                    bg.alpha_composite(im)
                    sheet.paste(bg.convert("RGB"), (x + (cell_w - im.width) // 2, y + 6))
                except Exception as e:  # noqa: BLE001
                    dr.text((x + 6, y + 20), f"missing: {e}", fill=(200, 0, 0), font=f_s)
                dr.text((x + 4, y + img_h - 28), t["year"], fill=(0, 90, 160), font=f_b)
                for i, line in enumerate(wrap(dr, t["title"], f_s, cell_w - 10)):
                    dr.text((x + 4, y + img_h - 8 + i * 15), line, fill=(30, 30, 30), font=f_s)
        name = f"{chunk[0]['code']}.png" if len(chunk) == 1 else f"sheet_{s + 1:02d}.png"
        sheet.save(OUT / name)
    print(f"{len(rows)} countries with timelines -> {sheets} sheets in {OUT}")


if __name__ == "__main__":
    sys.exit(main())
