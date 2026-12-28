#!/usr/bin/env python3
"""Write the image credits shown in the app's About screen.

For every historical flag image the app bundles, ask Wikimedia Commons for the file's licence
and author and store them next to the app. Also writes the static credits for the other data
sources into the same file.

Output: app/src/main/assets/credits.json
"""
import html
import json
import re
import ssl
import sys
import time
import urllib.parse
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "data-src"
UA = "WorldAtlasBuilder/1.0 (educational app; dev@example.org)"
COMMONS = "https://commons.wikimedia.org/w/api.php"
TAG = re.compile(r"<[^>]+>")


def api(params):
    qs = urllib.parse.urlencode(params)
    req = urllib.request.Request(f"{COMMONS}?{qs}", headers={"User-Agent": UA})
    ctx = ssl._create_unverified_context()
    for attempt in range(5):
        try:
            with urllib.request.urlopen(req, timeout=60, context=ctx) as r:
                return json.loads(r.read().decode("utf-8"))
        except Exception:  # noqa: BLE001
            if attempt == 4:
                raise
            time.sleep(2.0 * (attempt + 1))
    raise RuntimeError("unreachable")


def clean(text):
    if not text:
        return ""
    return re.sub(r"\s+", " ", html.unescape(TAG.sub("", text))).strip()


def main():
    base = json.loads((SRC / "base.json").read_text(encoding="utf-8"))
    used = []  # (code, idx, title)
    for code in sorted(base):
        rp = SRC / "research" / f"{code}.json"
        lp = SRC / "lab" / code / "index.json"
        if not rp.exists() or not lp.exists():
            continue
        idx = {i["idx"]: i["title"] for i in json.loads(lp.read_text(encoding="utf-8"))}
        timeline = (json.loads(rp.read_text(encoding="utf-8")).get("flag_story") or {}).get("timeline", [])
        for pos, t in enumerate(timeline):
            im = t.get("image", "")
            if im.startswith("idx:") and int(im[4:]) in idx:
                # assemble.py names history images by their position in the timeline
                used.append((code, pos + 1, idx[int(im[4:])]))

    # Historical country pages: their main flag and timeline flag images also come from Commons.
    hist_assets = []  # (code, asset path, Commons title)
    hist_dir = SRC / "historical" / "countries"
    for hp in sorted(hist_dir.glob("*.json")):
        hd = json.loads(hp.read_text(encoding="utf-8"))
        code = hd["code"]
        if str(hd.get("flag", "")).startswith("File:"):
            hist_assets.append((code, f"histflags/{code}.png", hd["flag"]))
        for pos, t in enumerate((hd.get("flag_story") or {}).get("timeline") or []):
            im = t.get("image", "")
            if str(im).startswith("File:"):
                hist_assets.append((code, f"history/{code}_{pos + 1}.png", im))

    titles = sorted({t for _, _, t in used} | {t for _, _, t in hist_assets})
    meta = {}
    for i in range(0, len(titles), 40):
        batch = titles[i:i + 40]
        d = api({"action": "query", "titles": "|".join(batch), "prop": "imageinfo",
                 "iiprop": "extmetadata|url", "format": "json", "formatversion": 2})
        norm = {n["from"]: n["to"] for n in d.get("query", {}).get("normalized", [])}
        redir = {n["from"]: n["to"] for n in d.get("query", {}).get("redirects", [])}
        for p in d.get("query", {}).get("pages", []):
            ii = (p.get("imageinfo") or [None])[0]
            if not ii:
                continue
            em = ii.get("extmetadata", {})
            info = {
                "author": clean(em.get("Artist", {}).get("value", ""))[:160],
                "licence": clean(em.get("LicenseShortName", {}).get("value", ""))[:80],
                "url": ii.get("descriptionurl", ""),
            }
            meta[p["title"]] = info
            for src, dst in norm.items():
                if dst == p["title"]:
                    meta.setdefault(src, info)
            for src, dst in redir.items():
                if dst == p["title"]:
                    meta.setdefault(src, info)
        time.sleep(0.3)

    images = []
    for code, n, title in used:
        m = meta.get(title, {})
        images.append({
            "country": code,
            "file": f"history/{code}_{n}.png",
            "title": title.replace("File:", ""),
            "author": m.get("author") or "Wikimedia Commons contributor",
            "licence": m.get("licence") or "Public domain",
            "url": m.get("url") or f"https://commons.wikimedia.org/wiki/{urllib.parse.quote(title.replace(' ', '_'))}",
        })
    for code, rel, title in hist_assets:
        m = meta.get(title, {})
        images.append({
            "country": code,
            "file": rel,
            "title": title.replace("File:", ""),
            "author": m.get("author") or "Wikimedia Commons contributor",
            "licence": m.get("licence") or "Public domain",
            "url": m.get("url") or f"https://commons.wikimedia.org/wiki/{urllib.parse.quote(title.replace(' ', '_'))}",
        })
    images.sort(key=lambda x: (x["country"], x["file"]))

    out = {
        "text": [
            {
                "title": "Country text",
                "detail": "Flag histories, symbolism, formation stories, capital notes and trivia were "
                          "written for this app from the English Wikipedia articles listed as sources for "
                          "each country, and are shared under the Creative Commons Attribution-ShareAlike "
                          "4.0 licence (CC BY-SA 4.0).",
                "url": "https://creativecommons.org/licenses/by-sa/4.0/",
            },
            {
                "title": "Map outlines",
                "detail": "Made with Natural Earth 1:50m Admin 0 - Countries (public domain), simplified "
                          "and projected with the Equal Earth projection.",
                "url": "https://www.naturalearthdata.com/",
            },
            {
                "title": "Current flags",
                "detail": "Current national flags via flagcdn.com (public domain).",
                "url": "https://flagcdn.com/",
            },
            {
                "title": "Capitals, populations and currencies",
                "detail": "Wikidata (CC0) and the mledoze/countries dataset (Open Database Licence).",
                "url": "https://www.wikidata.org/",
            },
            {
                "title": "Historical borders and country pages",
                "detail": "Historical maps (1900–2010) are made from Natural Earth outlines (public domain) and border "
                          "changes compiled for this app. Some former borders follow the Historical Basemaps dataset by "
                          "André Ourednik. Texts about former states were written "
                          "for this app from Wikipedia and other standard historical references, and are shared under CC BY-SA 4.0.",
                "url": "https://github.com/aourednik/historical-basemaps",
            },
        ],
        "images": images,
    }
    dest = ROOT / "app" / "src" / "main" / "assets" / "credits.json"
    dest.write_text(json.dumps(out, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
    lic = {}
    for im in images:
        lic[im["licence"]] = lic.get(im["licence"], 0) + 1
    print(f"{len(images)} image credits -> {dest}")
    print("licences:", dict(sorted(lic.items(), key=lambda kv: -kv[1])))


if __name__ == "__main__":
    sys.exit(main())
