#!/usr/bin/env python3
"""Build the historical map snapshots and historical-country content the app bundles.

Sources
  data-src/historical/borders.json               dated border changes, names and rulers (see history_map.py)
  data-src/historical/countries/<CODE>.json      full detail pages for defunct states

Outputs
  app/src/main/assets/histmaps/<year>.bin        one map per snapshot (same format as map.bin)
  app/src/main/assets/historical.json            snapshots + historical country detail pages
  app/src/main/assets/history/<CODE>_<n>.png     historical flag images
  app/src/main/assets/histflags/<CODE>.png       main flag of each historical country

Pass --maps-only to rebuild the snapshot maps and names without fetching the flag images again;
the former-state pages already in historical.json are kept as they are.
"""
import json
import os
import ssl
import sys
import time
import urllib.parse
import urllib.request
from concurrent.futures import ProcessPoolExecutor
from io import BytesIO
from pathlib import Path

from PIL import Image

sys.path.insert(0, str(Path(__file__).resolve().parent))
from build_map import write_map  # noqa: E402
from check_history_assets import source_digest  # noqa: E402
from history_map import History  # noqa: E402

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "data-src"
HIST = SRC / "historical"
ASSETS = ROOT / "app" / "src" / "main" / "assets"
MAPS = ASSETS / "histmaps"
FLAG_CACHE = HIST / "flags"
UA = "CountryCompassBuilder/1.0 (educational app; dev@example.org)"


def shrink(src: Path, dest: Path, max_w=330):
    im = Image.open(src).convert("RGBA")
    if im.width > max_w:
        h = round(im.height * max_w / im.width)
        im = im.resize((max_w, h), Image.LANCZOS)
    dest.parent.mkdir(parents=True, exist_ok=True)
    im.save(dest, format="PNG", optimize=True)


def commons_thumb(title: str, width: int) -> bytes:
    ctx = ssl._create_unverified_context()
    qs = urllib.parse.urlencode({
        "action": "query", "titles": title, "prop": "imageinfo",
        "iiprop": "url", "iiurlwidth": str(width), "format": "json", "formatversion": "2",
    })
    req = urllib.request.Request(f"https://commons.wikimedia.org/w/api.php?{qs}", headers={"User-Agent": UA})
    with urllib.request.urlopen(req, timeout=60, context=ctx) as r:
        d = json.load(r)
    pages = d.get("query", {}).get("pages", [])
    if not pages or "missing" in pages[0]:
        raise RuntimeError(f"missing Commons file: {title}")
    ii = pages[0]["imageinfo"][0]
    url = ii.get("thumburl") or ii.get("url")
    req = urllib.request.Request(url, headers={"User-Agent": UA})
    for attempt in range(4):
        try:
            with urllib.request.urlopen(req, timeout=90, context=ctx) as r:
                return r.read()
        except Exception:  # noqa: BLE001
            if attempt == 3:
                raise
            time.sleep(2.0 * (attempt + 1))
    raise RuntimeError("unreachable")


def ensure_flag(title: str, cache_path: Path, width=640):
    if cache_path.exists():
        return cache_path
    FLAG_CACHE.mkdir(parents=True, exist_ok=True)
    cache_path.write_bytes(commons_thumb(title, width))
    return cache_path


def build_countries():
    countries = []
    for p in sorted((HIST / "countries").glob("*.json")):
        d = json.loads(p.read_text(encoding="utf-8"))
        code = d["code"]
        flag_title = d["flag"]
        flag_cache = ensure_flag(flag_title, FLAG_CACHE / f"{code}_flag.png")
        flag_dest = f"histflags/{code}.png"
        shrink(flag_cache, ASSETS / flag_dest, max_w=640)

        story = d.get("flag_story") or {}
        timeline = []
        for n, t in enumerate(story.get("timeline") or []):
            im = t.get("image", "")
            if im == "current":
                path = flag_dest
            else:
                cache = ensure_flag(im, FLAG_CACHE / f"{code}_{n + 1}.png")
                path = f"history/{code}_{n + 1}.png"
                shrink(cache, ASSETS / path, max_w=330)
            timeline.append({"year": t["year"], "title": t["title"], "image": "current" if im == "current" else path, "story": t["story"]})
        meaning = story.get("meaning") or {}
        formation = d.get("formation") or {}
        sources = d.get("sources") or []
        if len(sources) < 2 or not all(str(u).startswith("http") for u in sources):
            raise RuntimeError(f"{code}: historical country page must list at least two source URLs")
        countries.append({
            "code": code,
            "name": d["name"],
            "officialName": d.get("officialName") or d["name"],
            "region": d.get("region", ""),
            "subregion": d.get("subregion", ""),
            "capital": d.get("capital", ""),
            "otherCapitals": d.get("otherCapitals") or [],
            "capitalCoord": d.get("capitalCoord"),
            "capitalNote": d.get("capitalNote", ""),
            "population": d.get("population"),
            "populationYear": d.get("populationYear"),
            "areaKm2": d.get("areaKm2"),
            "currency": d.get("currency") or {},
            "otherCurrencies": d.get("otherCurrencies") or [],
            "languages": d.get("languages") or [],
            "neighbours": d.get("neighbours") or [],
            "period": d.get("period", ""),
            "flag": flag_dest,
            "flagStory": {
                "summary": story.get("summary") or "",
                "timeline": timeline,
                "meaning": {"intro": meaning.get("intro") or "", "elements": meaning.get("elements") or []},
            },
            "formation": {"summary": formation.get("summary") or "", "moments": formation.get("moments") or []},
            "trivia": d.get("trivia") or [],
            "sources": sources,
        })
    countries.sort(key=lambda c: c["name"].lower())
    return countries


def build_snapshot(year: int, date: str, history: History, covered_codes: set, default_names: dict) -> dict:
    table, points = write_map(history.entries(date, covered_codes), MAPS / f"{year}.bin")
    print(f"{date}: {sum(t['covered'] for t in table)} selectable + "
          f"{sum(not t['covered'] for t in table)} context shapes, {sum(map(len, points))} points")
    return {
        "year": year,
        "label": str(year),
        "map": f"histmaps/{year}.bin",
        "names": {t["code"]: history.name(t["code"], date, default_names.get(t["code"], "")) for t in table},
        "current": False,
    }


def build_snapshots(current_names: dict, former_names: dict) -> list:
    history = History(set(current_names))
    names = {**current_names, **former_names}
    for old in MAPS.glob("*.bin"):
        old.unlink()
    with ProcessPoolExecutor(max_workers=min(len(history.stops), max(1, (os.cpu_count() or 2) // 2))) as pool:
        jobs = [pool.submit(build_snapshot, year, date, history, set(names), names)
                for year, date in history.stops.items()]
        snapshots = [job.result() for job in jobs]
    snapshots.append({"year": 0, "label": "Today", "map": "", "names": {}, "current": True})
    return snapshots


def main():
    base = json.loads((SRC / "base.json").read_text(encoding="utf-8"))
    pages = {p.stem: json.loads(p.read_text(encoding="utf-8")) for p in (HIST / "countries").glob("*.json")}
    dest = ASSETS / "historical.json"
    maps_only = "--maps-only" in sys.argv[1:]
    countries = []
    if maps_only:
        # Checked before any map is replaced: without its pages the app would lose the former states.
        countries = json.loads(dest.read_text(encoding="utf-8")).get("countries", []) if dest.exists() else []
        if {c["code"] for c in countries} != set(pages):
            raise SystemExit(f"--maps-only keeps the former-state pages already in {dest}, but they are missing or "
                             "incomplete. Restore the assets first, or run without --maps-only.")
    snapshots = build_snapshots({code: b["name"] for code, b in base.items()},
                                {code: d["name"] for code, d in pages.items()})
    if not maps_only:
        countries = build_countries()

    # Sanity: every historical country must actually appear on at least one snapshot map.
    missing_hist = sorted(set(pages) - {code for s in snapshots for code in s["names"]})
    if missing_hist:
        raise RuntimeError(f"historical country has no map shape: {missing_hist}")

    out = {"version": 1, "source": source_digest(), "snapshots": snapshots, "countries": countries}
    dest.parent.mkdir(parents=True, exist_ok=True)
    dest.write_text(json.dumps(out, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
    print(f"{len(snapshots)} snapshots; {len(countries)} historical countries -> {dest}")


if __name__ == "__main__":
    main()
