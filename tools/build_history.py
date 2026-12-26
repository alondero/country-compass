#!/usr/bin/env python3
"""Build the historical map snapshots and historical-country content the app bundles.

Sources
  data-src/historical/raw/world_<year>.geojson   historical-basemaps (aourednik)
  data-src/historical/aliases.json               dataset name -> app country code
  data-src/historical/repairs.json               snapshot -> outline to borrow from another year
  data-src/historical/countries/<CODE>.json      full detail pages for defunct states

Outputs
  app/src/main/assets/histmaps/<year>.bin        one map per snapshot (same format as map.bin)
  app/src/main/assets/historical.json            snapshots + historical country detail pages
  app/src/main/assets/history/<CODE>_<n>.png     historical flag images
  app/src/main/assets/histflags/<CODE>.png       main flag of each historical country

Pass --maps-only to rebuild the snapshot maps and names without fetching the flag images again;
the former-state pages already in historical.json are kept as they are.
"""
import html
import json
import math
import re
import ssl
import struct
import sys
import time
import urllib.parse
import urllib.request
from io import BytesIO
from pathlib import Path

from PIL import Image

sys.path.insert(0, str(Path(__file__).resolve().parent))
from build_map import centroid, dp, inside, ring_area, simplify_ring, quantize, UNITS  # noqa: E402

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "data-src"
HIST = SRC / "historical"
ASSETS = ROOT / "app" / "src" / "main" / "assets"
MAPS = ASSETS / "histmaps"
FLAG_CACHE = HIST / "flags"
YEARS = [1900, 1914, 1920, 1930, 1938, 1945, 1960, 1994, 2000, 2010]
RAW_URL = "https://raw.githubusercontent.com/aourednik/historical-basemaps/master/geojson/"
UA = "CountryCompassBuilder/1.0 (educational app; dev@example.org)"
TAG = re.compile(r"<[^>]+>")
# Land the dataset leaves unnamed is filed under this key and drawn as one context shape.
UNNAMED = "#unnamed"


def clean(text):
    return re.sub(r"\s+", " ", html.unescape(TAG.sub("", text or ""))).strip()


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


def load_raw(year: int):
    path = HIST / "raw" / f"world_{year}.geojson"
    if not path.exists():
        path.parent.mkdir(parents=True, exist_ok=True)
        print(f"downloading {path.name}")
        ctx = ssl._create_unverified_context()
        req = urllib.request.Request(RAW_URL + path.name, headers={"User-Agent": UA})
        with urllib.request.urlopen(req, timeout=120, context=ctx) as r:
            path.write_bytes(r.read())
    return json.loads(path.read_text(encoding="utf-8"))


def base36(n: int) -> str:
    chars = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ"
    out = ""
    while n:
        n, r = divmod(n, 36)
        out = chars[r] + out
    return out or "0"


def code_for(name: str, year: int, current_by_name: dict, aliases: dict, by_year: dict,
             hist_codes: set, current_codes: set, context_names: dict):
    n = name.strip()
    override = by_year.get(n, {}).get(str(year))
    if override:
        return override
    if n in aliases:
        return aliases[n]
    if n in current_by_name:
        return current_by_name[n]
    if n not in context_names:
        context_names[n] = {}
    return None


def assign_context_codes(context_names: dict, used: set):
    # The unnamed landmass sorts first so it takes the lowest context code and is drawn
    # beneath the other context shapes instead of hiding their borders.
    for i, name in enumerate(sorted(context_names, key=lambda n: (n != UNNAMED, n)), start=1):
        code = "X" + base36(i).rjust(3, "0")
        while code in used:
            i += 1
            code = "X" + base36(i).rjust(3, "0")
        context_names[name]["code"] = code
        used.add(code)


def ring_key(ring):
    """A ring's identity: the same outline in either direction has the same key."""
    pts = [tuple(p) for p in ring]
    return min(tuple(pts), tuple(reversed(pts)))


def on_edge(pt, a, b):
    (x, y), (x1, y1), (x2, y2) = pt, a, b
    if min(x1, x2) - 1e-9 > x or max(x1, x2) + 1e-9 < x:
        return False
    if min(y1, y2) - 1e-9 > y or max(y1, y2) + 1e-9 < y:
        return False
    cross = (x2 - x1) * (y - y1) - (y2 - y1) * (x - x1)
    return abs(cross) <= 1e-9 * max(1.0, math.hypot(x2 - x1, y2 - y1))


def ring_covers(outer, pt):
    """Whether pt lies inside the ring or on its edge."""
    n = len(outer)
    j = n - 1
    for i in range(n):
        if on_edge(pt, outer[i], outer[j]):
            return True
        j = i
    return inside(pt, outer)


def ring_covers_ring(outer, inner):
    return all(ring_covers(outer, pt) for pt in inner)


def prune_outlines(outlines, holes):
    """Drop outlines that repeat another one, or that another outline already covers.

    One country can be drawn by several source features, and the app fills a country's rings as
    one path. A ring that repeats another, or that lies entirely inside another, would then cut
    the country instead of adding to it. An outline inside one of the country's own holes is an
    island in a lake, so it stays.
    """
    unique = []
    seen = set()
    for ring in outlines:
        key = ring_key(ring)
        if key not in seen:
            seen.add(key)
            unique.append(ring)
    areas = [abs(ring_area(ring + [ring[0]])) for ring in unique]
    kept = []
    for index, ring in enumerate(unique):
        # Two outlines that cover each other are the same land drawn twice. Only one of them may
        # go, so an outline is dropped for being covered only when the outline covering it is
        # larger, or the same size and earlier: the largest outline of a country always survives.
        covered_by_kept = any(
            other_index != index
            and ring_covers_ring(other, ring)
            and (areas[other_index] > areas[index]
                 or (areas[other_index] == areas[index] and other_index < index))
            for other_index, other in enumerate(unique)
        )
        in_a_hole = any(ring_covers_ring(hole, ring) for hole in holes)
        if not covered_by_kept or in_a_hole:
            kept.append(ring)
    return kept


def load_repairs():
    path = HIST / "repairs.json"
    if not path.exists():
        return {}
    return json.loads(path.read_text(encoding="utf-8"))


def is_antarctica(geom) -> bool:
    """Whether a geometry is the Antarctic landmass, which the app never draws."""
    polys = geom["coordinates"] if geom["type"] == "MultiPolygon" else [geom["coordinates"]]
    lats = [pt[1] for poly in polys for ring in poly for pt in ring]
    return bool(lats) and max(lats) < -60


def feature_name(f):
    """The name to file a feature under, or None when the app never draws it.

    The dataset leaves some land unnamed - in 1900 the whole African landmass is a single
    unnamed feature - so unnamed land is filed under UNNAMED and drawn as a context shape
    instead of being dropped, which used to leave sea where the continent should be.
    """
    name = str(f["properties"].get("NAME") or "").strip()
    if name == "Antarctica":
        return None
    if name and name != "None":
        return name
    geom = f.get("geometry")
    if not geom or not geom.get("coordinates") or is_antarctica(geom):
        return None
    return UNNAMED


def features_for(year: int, repairs: dict):
    """The dataset's features as (name, geometry), with repaired outlines swapped in."""
    swapped = (repairs.get("geometry") or {}).get(str(year), {})
    donor = {}
    out = []
    for f in load_raw(year)["features"]:
        name = str(f["properties"].get("NAME") or "").strip()
        geom = f.get("geometry")
        if name in swapped and geom and geom.get("coordinates"):
            source = swapped[name]
            if source not in donor:
                donor[source] = {
                    str(g["properties"].get("NAME") or "").strip(): g.get("geometry")
                    for g in load_raw(source)["features"]
                }
            geom = donor[source].get(name)
            if not geom or not geom.get("coordinates"):
                raise RuntimeError(f"{year}: no {name} outline in {source} to repair it with")
            print(f"{year}: using the {source} outline for {name}")
        filed = feature_name(f)
        if filed is None or not geom or not geom.get("coordinates"):
            continue
        out.append((filed, geom))
    return out


def build_snapshot(year: int, code_map: dict, covered_codes: set, repairs: dict = None):
    entries = {}
    names = {}
    for name, geom in features_for(year, repairs or {}):
        code = code_map[name]
        polys = geom["coordinates"] if geom["type"] == "MultiPolygon" else [geom["coordinates"]]
        e = entries.get(code)
        if e is None:
            e = {"code": code, "polys": [], "name": name, "covered": code in covered_codes}
            entries[code] = e
        e["polys"] += polys
        # Prefer the name of the feature that maps to a covered country, otherwise first seen.
        if code in covered_codes:
            e["name"] = name
        if name != UNNAMED:
            names[code] = e["name"]

    table, rings, points = [], [], []
    total_points = 0
    for e in sorted(entries.values(), key=lambda x: (not x["covered"], x["code"])):
        covered = e["covered"]
        tol = 0.025 if covered else 0.08
        min_area = 0.0 if covered else 0.03
        ring_start = len(rings)
        best_ring, best_area = None, 0.0
        kept = []
        for poly in e["polys"]:
            ext = poly[0]
            a = abs(ring_area(ext + [ext[0]]))
            if a < min_area and a < best_area:
                continue
            if a <= 0:
                continue
            kept.append((ext, a))
            if a > best_area:
                best_area, best_ring = a, ext
        if best_ring is None:
            if covered:
                print(f"WARNING {year}: no usable outline for {e['code']} ({e['name']})", file=sys.stderr)
            continue
        hole_rings = []
        seen_holes = set()
        for poly in e["polys"]:
            for hole in poly[1:]:
                if abs(ring_area(hole + [hole[0]])) < 0.002 and not covered:
                    continue
                q = quantize(simplify_ring(hole, tol))
                if len(q) < 3:
                    continue
                key = ring_key(q)
                if key not in seen_holes:
                    seen_holes.add(key)
                    hole_rings.append(q)
        outlines = []
        for ext, _a in kept:
            q = quantize(simplify_ring(ext, tol))
            if len(q) >= 3:
                outlines.append(q)
        outlines = prune_outlines(outlines, hole_rings)
        if not outlines:
            if covered:
                print(f"WARNING {year}: no usable outline for {e['code']} ({e['name']})", file=sys.stderr)
            continue
        for q in outlines + hole_rings:
            rings.append((total_points, len(q)))
            total_points += len(q)
            points.append(q)
        allpts = [pt for r in points[ring_start:] for pt in r]
        xs = [p[0] / UNITS for p in allpts]
        ys = [p[1] / UNITS for p in allpts]
        lab = centroid(best_ring + [best_ring[0]])
        if not lab or not inside(lab, best_ring):
            c = ((min(xs) + max(xs)) / 2, (min(ys) + max(ys)) / 2)
            lab = c if inside(c, best_ring) else best_ring[0]
        table.append({
            "code": e["code"], "covered": covered,
            "ringStart": ring_start, "ringCount": len(rings) - ring_start,
            "bbox": (min(xs), min(ys), max(xs), max(ys)),
            "label": lab,
        })

    n_cov = sum(1 for t in table if t["covered"])
    n_oth = len(table) - n_cov
    if n_cov < 50:
        raise RuntimeError(f"{year}: only {n_cov} covered shapes")
    out = MAPS / f"{year}.bin"
    out.parent.mkdir(parents=True, exist_ok=True)
    with out.open("wb") as fh:
        fh.write(b"WAMAP01\n")
        fh.write(struct.pack("<6I", n_cov, n_oth, len(rings), total_points, UNITS, 0))
        for t in table:
            fh.write(t["code"].encode("ascii")[:4].ljust(4, b"\0"))
            fh.write(struct.pack("<2i", t["ringStart"], t["ringCount"]))
            fh.write(struct.pack("<4f", *t["bbox"]))
            fh.write(struct.pack("<2f", *t["label"]))
        for ps, n in rings:
            fh.write(struct.pack("<2i", ps, n))
        for q in points:
            fh.write(struct.pack("<2i", q[0][0], q[0][1]))
            prev = q[0]
            for x, y in q[1:]:
                fh.write(struct.pack("<2h", x - prev[0], y - prev[1]))
                prev = (x, y)
    pad = len(table) - len([t for t in table if t["code"] in names])
    print(f"{year}: {n_cov} selectable + {n_oth} context shapes, {total_points} points, {out.stat().st_size/1024:.0f} KB")
    return {
        "year": year,
        "label": str(year),
        "map": f"histmaps/{year}.bin",
        "names": {t["code"]: names[t["code"]] for t in table if t["code"] in names},
        "current": False,
    }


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


def main():
    base = json.loads((SRC / "base.json").read_text(encoding="utf-8"))
    current_codes = set(base)
    current_by_name = {}
    for code, b in base.items():
        current_by_name[b["name"]] = code
        if b.get("official_name"):
            current_by_name.setdefault(b["official_name"], code)
    aliases_doc = json.loads((HIST / "aliases.json").read_text(encoding="utf-8"))
    aliases = aliases_doc.get("names", {})
    by_year = aliases_doc.get("byYear", {})
    repairs = load_repairs()
    maps_only = "--maps-only" in sys.argv[1:]

    hist_codes = {p.stem for p in (HIST / "countries").glob("*.json")}
    covered_codes = current_codes | hist_codes
    used = set(covered_codes) | set(aliases.values())

    # First pass: find every dataset name that needs a context code.
    context_names = {}
    year_names = {}
    all_used = set(used)
    for year in YEARS:
        ns = []
        for f in load_raw(year)["features"]:
            name = feature_name(f)
            if name is None:
                continue
            ns.append(name)
            override = by_year.get(name, {}).get(str(year))
            if not override and name not in aliases and name not in current_by_name:
                context_names.setdefault(name, {})
        year_names[year] = ns
    assign_context_codes(context_names, all_used)

    code_maps = {}
    for year in YEARS:
        cm = {}
        for name in set(year_names[year]):
            override = by_year.get(name, {}).get(str(year))
            if override:
                cm[name] = override
            elif name in aliases:
                cm[name] = aliases[name]
            elif name in current_by_name:
                cm[name] = current_by_name[name]
            else:
                cm[name] = context_names[name]["code"]
        code_maps[year] = cm
        missing = set(cm.values()) - covered_codes
        print(f"{year}: {len(set(cm.values()) - covered_codes)} context names; sample:",
              ", ".join(sorted(k for k, v in cm.items() if v in missing)[:8]))

    if MAPS.exists():
        for old in MAPS.glob("*.bin"):
            old.unlink()
    snapshots = [build_snapshot(year, code_maps[year], covered_codes, repairs) for year in YEARS]
    snapshots.append({"year": 0, "label": "Today", "map": "", "names": {}, "current": True})
    dest = ASSETS / "historical.json"
    if maps_only:
        countries = json.loads(dest.read_text(encoding="utf-8")).get("countries", []) if dest.exists() else []
        print(f"--maps-only: keeping the {len(countries)} former-state pages already in {dest.name}")
    else:
        countries = build_countries()

    # Sanity: every historical country must actually appear on at least one snapshot map.
    appeared = set()
    for s in snapshots:
        appeared |= set(s["names"])
    missing_hist = sorted(hist_codes - appeared)
    if missing_hist:
        raise RuntimeError(f"historical country has no map shape: {missing_hist}")

    out = {"version": 1, "snapshots": snapshots, "countries": countries}
    dest.parent.mkdir(parents=True, exist_ok=True)
    dest.write_text(json.dumps(out, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
    print(f"{len(snapshots)} snapshots; {len(countries)} historical countries -> {dest}")


if __name__ == "__main__":
    main()
