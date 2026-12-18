#!/usr/bin/env python3
"""flaglab - fetch candidate flag images for a country and build a numbered contact sheet.

Research workflow
  1. python3 tools/flaglab.py sheet FRA "France"
       -> data-src/lab/FRA/sheet.png   (numbered thumbnails)
       -> data-src/lab/FRA/index.json  (idx -> Commons title, local file)
  2. Look at sheet.png, decide which thumbnails belong to which point in the flag's history.
  3. Write the research JSON for that country and reference images as "idx:N".
  4. If the article is missing a flag you need:
       python3 tools/flaglab.py add FRA "File:Flag of France (1814-1830).svg"
     or search Commons:
       python3 tools/flaglab.py search FRA "flag of France 1848"
     then re-run `sheet` to regenerate the sheet with the new images appended.
"""
import argparse
import json
import re
import sys
import time
import urllib.parse
import urllib.request
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parent.parent
LAB = ROOT / "data-src" / "lab"
UA = "WorldAtlasBuilder/1.0 (educational app; dev@example.org)"
WP = "https://en.wikipedia.org/w/api.php"
COMMONS = "https://commons.wikimedia.org/w/api.php"

BAD = re.compile(
    r"(FIAV|Commons-logo|orthographic|locator|Location|logo|Logo|coat[ _]of[ _]arms|Coat[ _]of[ _]arms|"
    r"emblem|Emblem|seal|Seal|crest|Crest|signature|Signature|portrait|Photo|photo|"
    r"map|Map|diagram|Diagram|chart|Chart|graph|Graph|Kit_|Icon|icon|"
    r"\.jpg|\.jpeg|\.gif|\.tif|\.ogg|\.webm|\.pdf)",
    re.I,
)


def api(base, params):
    qs = urllib.parse.urlencode(params)
    req = urllib.request.Request(f"{base}?{qs}", headers={"User-Agent": UA})
    for attempt in range(5):
        try:
            with urllib.request.urlopen(req, timeout=60) as r:
                return json.loads(r.read().decode("utf-8"))
        except Exception:  # noqa: BLE001
            if attempt == 4:
                raise
            time.sleep(1.5 * (attempt + 1))
    raise RuntimeError("unreachable")


def article_images(title):
    d = api(WP, {"action": "query", "titles": title, "prop": "images", "imlimit": 500,
                 "redirects": 1, "format": "json", "formatversion": 2})
    pages = d.get("query", {}).get("pages", [])
    if not pages:
        return []
    out = []
    for im in pages[0].get("images", []):
        t = im["title"]
        if not t.startswith("File:"):
            continue
        if BAD.search(t):
            continue
        if not (t.lower().endswith(".svg") or t.lower().endswith(".png")):
            continue
        out.append(t)
    return out


def image_info(titles, width=330):
    """title -> {thumburl, url, width, height, mime}"""
    out = {}
    for i in range(0, len(titles), 40):
        batch = titles[i:i + 40]
        d = api(COMMONS, {"action": "query", "titles": "|".join(batch), "prop": "imageinfo",
                          "iiprop": "url|size|mime", "iiurlwidth": width, "format": "json",
                          "formatversion": 2})
        norm = {n["from"]: n["to"] for n in d.get("query", {}).get("normalized", [])}
        pages = {p["title"]: p for p in d.get("query", {}).get("pages", [])}
        for t in batch:
            t2 = norm.get(t, t)
            p = pages.get(t2, {})
            ii = (p.get("imageinfo") or [None])[0]
            if not ii:
                continue
            thumb = ii.get("thumburl")
            url = ii.get("url")
            # The thumbnail service occasionally hands back a different file; rebuild it by hand.
            want = urllib.parse.unquote(t2.split(":", 1)[1].replace(" ", "_"))
            if thumb and urllib.parse.unquote(thumb.split("/")[-1]).split("?")[0] != f"{width}px-{want}.png":
                thumb = None
            if not thumb and url and "/commons/" in url:
                tail = url.split("/commons/", 1)[1].split("?")[0]
                parts = tail.split("/")
                quoted = "/".join(urllib.parse.quote(p, safe="") for p in parts)
                thumb = (f"https://upload.wikimedia.org/wikipedia/commons/thumb/{quoted}/"
                         f"{width}px-{urllib.parse.quote(want, safe='')}.png")
            if not thumb:
                continue
            out[t] = {"thumburl": thumb, "url": url, "width": ii.get("width"),
                      "height": ii.get("height"), "mime": ii.get("mime")}
        time.sleep(0.2)
    return out


def download(url, dest):
    req = urllib.request.Request(url, headers={"User-Agent": UA})
    for attempt in range(4):
        try:
            with urllib.request.urlopen(req, timeout=60) as r:
                data = r.read()
            if len(data) < 100:
                raise ValueError("tiny response")
            dest.write_bytes(data)
            return True
        except Exception:  # noqa: BLE001
            if attempt == 3:
                return False
            time.sleep(1.2 * (attempt + 1))
    return False


def load_index(code):
    p = LAB / code / "index.json"
    return json.loads(p.read_text(encoding="utf-8")) if p.exists() else []


def save_index(code, idx):
    d = LAB / code
    d.mkdir(parents=True, exist_ok=True)
    (d / "index.json").write_text(json.dumps(idx, indent=1, ensure_ascii=False), encoding="utf-8")


def font(size):
    for f in ("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf",
              "/usr/share/fonts/truetype/liberation/LiberationSans-Bold.ttf"):
        if Path(f).exists():
            return ImageFont.truetype(f, size)
    return ImageFont.load_default()


def build_sheet(code, idx, cols=6):
    cw, ch, pad, head = 210, 150, 10, 26
    if not idx:
        return None
    rows = (len(idx) + cols - 1) // cols
    W = cols * (cw + pad) + pad
    H = rows * (ch + head + pad) + pad + 34
    sheet = Image.new("RGB", (W, H), (245, 246, 248))
    dr = ImageDraw.Draw(sheet)
    dr.text((pad, 8), f"{code}: {len(idx)} candidate flag images", fill=(20, 20, 20), font=font(18))
    f = font(16)
    for n, item in enumerate(idx):
        r, c = divmod(n, cols)
        x = pad + c * (cw + pad)
        y = 34 + pad + r * (ch + head + pad)
        dr.rectangle([x, y, x + cw, y + ch + head], fill=(255, 255, 255), outline=(200, 203, 210))
        dr.rectangle([x, y, x + cw, y + head], fill=(33, 37, 41))
        dr.text((x + 6, y + 3), f"[{item['idx']}]", fill=(255, 255, 255), font=f)
        p = LAB / code / item["file"]
        try:
            im = Image.open(p).convert("RGBA")
        except Exception:  # noqa: BLE001
            dr.text((x + 6, y + head + 6), "(unreadable)", fill=(180, 0, 0), font=f)
            continue
        im.thumbnail((cw - 8, ch - 8))
        bg = Image.new("RGBA", im.size, (255, 255, 255, 255))
        bg.alpha_composite(im)
        sheet.paste(bg.convert("RGB"), (x + (cw - im.width) // 2, y + head + (ch - im.height) // 2))
    out = LAB / code / "sheet.png"
    sheet.save(out)
    return out


def cmd_sheet(a):
    code = a.code.upper()
    d = LAB / code
    d.mkdir(parents=True, exist_ok=True)
    idx = load_index(code)
    have = {i["title"] for i in idx}
    titles = []
    for art in a.article or [f"Flag of {a.name}"]:
        got = article_images(art)
        print(f"article '{art}': {len(got)} candidate images", file=sys.stderr)
        titles += [t for t in got if t not in titles]
    if a.all:
        titles = titles[: a.all]
    else:
        # current flag first, then national flags, then the rest
        def rank(t):
            low = t.lower()
            if low == f"file:flag of {a.name.lower()}.svg" or low == f"file:flag of {a.name.lower()}.png":
                return 0
            if "flag of" in low or "flag_of" in low:
                return 1
            return 2
        titles = sorted(titles, key=lambda t: (rank(t), t))[: a.max]
    titles = [t for t in titles if t not in have]
    info = image_info(titles)
    next_idx = max([i["idx"] for i in idx], default=0) + 1
    for t in titles:
        if t not in info:
            print("no imageinfo:", t, file=sys.stderr)
            continue
        fn = f"{next_idx:02d}.png"
        if download(info[t]["thumburl"], d / fn):
            idx.append({"idx": next_idx, "title": t, "file": fn,
                        "source_width": info[t]["width"], "source_height": info[t]["height"]})
            next_idx += 1
        else:
            print("download failed:", t, file=sys.stderr)
        time.sleep(0.15)
    save_index(code, idx)
    out = build_sheet(code, idx)
    print(f"{len(idx)} images -> {out}")
    for i in idx:
        print(f"  [{i['idx']}] {i['title']}")


def cmd_add(a):
    code = a.code.upper()
    d = LAB / code
    d.mkdir(parents=True, exist_ok=True)
    idx = load_index(code)
    titles = [t if t.startswith("File:") else f"File:{t}" for t in a.titles]
    info = image_info(titles)
    next_idx = max([i["idx"] for i in idx], default=0) + 1
    added = []
    for t in titles:
        if any(i["title"] == t for i in idx):
            print("already present:", t)
            continue
        if t not in info:
            print("not found on Commons:", t, file=sys.stderr)
            continue
        fn = f"{next_idx:02d}.png"
        if download(info[t]["thumburl"], d / fn):
            idx.append({"idx": next_idx, "title": t, "file": fn,
                        "source_width": info[t]["width"], "source_height": info[t]["height"]})
            added.append(next_idx)
            next_idx += 1
        else:
            print("download failed:", t, file=sys.stderr)
    save_index(code, idx)
    if not a.no_sheet:
        build_sheet(code, idx)
    print("added:", added)


def cmd_search(a):
    d = api(COMMONS, {"action": "query", "list": "search", "srsearch": f"{a.query} filetype:drawing",
                      "srnamespace": 6, "srlimit": a.limit, "format": "json", "formatversion": 2})
    for r in d.get("query", {}).get("search", []):
        print(r["title"])


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = ap.add_subparsers(dest="cmd", required=True)
    s = sub.add_parser("sheet")
    s.add_argument("code")
    s.add_argument("name")
    s.add_argument("--article", action="append", help="extra article title(s) to pull images from")
    s.add_argument("--max", type=int, default=36)
    s.add_argument("--all", type=int, default=0, help="take the first N article images unsorted")
    s.set_defaults(fn=cmd_sheet)
    s = sub.add_parser("add")
    s.add_argument("code")
    s.add_argument("titles", nargs="+")
    s.add_argument("--no-sheet", action="store_true")
    s.set_defaults(fn=cmd_add)
    s = sub.add_parser("search")
    s.add_argument("code")
    s.add_argument("query")
    s.add_argument("--limit", type=int, default=20)
    s.set_defaults(fn=cmd_search)
    a = ap.parse_args()
    a.fn(a)


if __name__ == "__main__":
    main()
