#!/usr/bin/env python3
"""Turn Natural Earth 50m admin-0 polygons into the compact map file the app draws.

Output: app/src/main/assets/map.bin  (+ data-src/map_summary.json for checks)

Binary layout (little-endian)
  magic[8]   "WAMAP01\\n"
  u32        country count (the 195 countries the app has content for)
  u32        other territory count (drawn in a neutral colour, not selectable)
  u32        ring count
  u32        point count
  u32        units per degree (200)
  table      (country count + other count) entries of:
               code[4]   ASCII, NUL padded
               i32 ringStart, i32 ringCount
               f32 minLon, minLat, maxLon, maxLat
               f32 labelX, labelY   (lon/lat of a point inside the largest polygon)
  rings      ring count entries of: i32 pointStart, i32 pointCount
  points     per ring: i32 lon0, i32 lat0 then (n-1) x (i16 dlon, i16 dlat)
"""
import json
import math
import struct
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "data-src"
UNITS = 200  # 1/200 degree


def ring_area(pts):
    a = 0.0
    for i in range(len(pts) - 1):
        a += pts[i][0] * pts[i + 1][1] - pts[i + 1][0] * pts[i][1]
    return a / 2.0


def centroid(pts):
    a = ring_area(pts)
    if abs(a) < 1e-12:
        return None
    cx = cy = 0.0
    for i in range(len(pts) - 1):
        f = pts[i][0] * pts[i + 1][1] - pts[i + 1][0] * pts[i][1]
        cx += (pts[i][0] + pts[i + 1][0]) * f
        cy += (pts[i][1] + pts[i + 1][1]) * f
    return (cx / (6 * a), cy / (6 * a))


def inside(pt, ring):
    x, y = pt
    n = len(ring)
    c = False
    j = n - 1
    for i in range(n):
        xi, yi = ring[i]
        xj, yj = ring[j]
        if (yi > y) != (yj > y) and x < (xj - xi) * (y - yi) / (yj - yi) + xi:
            c = not c
        j = i
    return c


def dp(pts, tol):
    """Douglas-Peucker on an open polyline."""
    if len(pts) < 3:
        return pts
    keep = [False] * len(pts)
    keep[0] = keep[-1] = True
    stack = [(0, len(pts) - 1)]
    while stack:
        a, b = stack.pop()
        ax, ay = pts[a]
        bx, by = pts[b]
        dx, dy = bx - ax, by - ay
        norm = math.hypot(dx, dy)
        best, bi = -1.0, -1
        for i in range(a + 1, b):
            px, py = pts[i]
            if norm == 0:
                d = math.hypot(px - ax, py - ay)
            else:
                d = abs(dx * (py - ay) - dy * (px - ax)) / norm
            if d > best:
                best, bi = d, i
        if best > tol and bi != -1:
            keep[bi] = True
            stack.append((a, bi))
            stack.append((bi, b))
    return [p for p, k in zip(pts, keep) if k]


def simplify_ring(ring, tol):
    if ring[0] != ring[-1]:
        ring = ring + [ring[0]]
    if len(ring) <= 4:
        return ring
    # split at the farthest point from the start so the closed ring keeps its shape
    start = max(range(len(ring) - 1), key=lambda i: (ring[i][0] - ring[0][0]) ** 2 + (ring[i][1] - ring[0][1]) ** 2)
    a = dp(ring[: start + 1], tol)
    b = dp(ring[start:], tol)
    out = a[:-1] + b
    if len(out) < 4:
        return ring
    return out


def point_in_rings(lon, lat, rings):
    """Even-odd test over a country's quantized rings (degrees)."""
    inside = False
    for ring in rings:
        n = len(ring)
        j = n - 1
        for i in range(n):
            xi, yi = ring[i][0] / UNITS, ring[i][1] / UNITS
            xj, yj = ring[j][0] / UNITS, ring[j][1] / UNITS
            if (yi > lat) != (yj > lat) and lon < (xj - xi) * (lat - yi) / (yj - yi) + xi:
                inside = not inside
            j = i
    return inside


def nearest_on_rings(lon, lat, rings):
    """Closest point on any ring edge, nudged just inside the polygon."""
    best = None
    for ring in rings:
        n = len(ring)
        for i in range(n):
            ax, ay = ring[i][0] / UNITS, ring[i][1] / UNITS
            bx, by = ring[(i + 1) % n][0] / UNITS, ring[(i + 1) % n][1] / UNITS
            dx, dy = bx - ax, by - ay
            denom = dx * dx + dy * dy
            t = 0.0 if denom == 0 else max(0.0, min(1.0, ((lon - ax) * dx + (lat - ay) * dy) / denom))
            px, py = ax + t * dx, ay + t * dy
            d = math.hypot(px - lon, py - lat)
            if best is None or d < best[0]:
                best = (d, px, py)
    if best is None:
        return None
    d, px, py = best
    c = centroid([(p[0] / UNITS, p[1] / UNITS) for p in rings[0]] + [(rings[0][0][0] / UNITS, rings[0][0][1] / UNITS)])
    for nudge in (0.004, 0.002, 0.0008, 0.0003):
        if c:
            vx, vy = c[0] - px, c[1] - py
            norm = math.hypot(vx, vy) or 1.0
            qx, qy = px + vx / norm * nudge, py + vy / norm * nudge
            if point_in_rings(qx, qy, rings):
                return qx, qy, d
            qx, qy = px - vx / norm * nudge, py - vy / norm * nudge
            if point_in_rings(qx, qy, rings):
                return qx, qy, d
    return px, py, d


def quantize(ring):
    out = []
    prev = None
    for x, y in ring:
        qx, qy = int(round(x * UNITS)), int(round(y * UNITS))
        if prev == (qx, qy):
            continue
        out.append((qx, qy))
        prev = (qx, qy)
    if len(out) > 1 and out[0] == out[-1]:
        out.pop()
    return out


NE_URL = ("https://raw.githubusercontent.com/nvkelso/natural-earth-vector/master/geojson/"
          "ne_50m_admin_0_countries.geojson")


def natural_earth() -> dict:
    """The 1:50m admin-0 outlines, downloaded on first use (they are not kept in the repository)."""
    path = SRC / "ne_50m_admin_0_countries.geojson"
    if not path.exists():
        import urllib.request

        print(f"downloading {NE_URL}")
        req = urllib.request.Request(NE_URL, headers={"User-Agent": "CountryCompassBuilder/1.0"})
        with urllib.request.urlopen(req, timeout=300) as r:
            path.write_bytes(r.read())
    return json.loads(path.read_text(encoding="utf-8"))


def tolerances(span: float, covered: bool) -> tuple:
    """How far an outline may be simplified and the smallest island kept, both in degrees."""
    if not covered:
        return 0.03, 0.02
    tol = 0.004 if span < 1.0 else 0.012 if span < 6 else 0.03
    min_area = 0.0 if span < 1.5 else 0.004 if span < 6 else 0.02
    return tol, min_area


def large_enough(polys: list, min_area: float) -> list:
    """The polygons worth drawing: at least min_area, or the largest seen so far."""
    kept, best = [], 0.0
    for poly in polys:
        a = abs(ring_area(poly[0] + [poly[0][0]]))
        if a >= min_area or a >= best:
            kept.append(poly)
            best = max(best, a)
    return kept


def load_entries(covered: set) -> list:
    """Today's countries and territories from Natural Earth, one entry per map code."""
    ne = natural_earth()
    entries = []
    seen = set()
    for f in ne["features"]:
        p = f["properties"]
        code = None
        for k in ("ISO_A3_EH", "ADM0_A3", "ISO_A3", "WB_A3"):
            v = p.get(k)
            if v and v != "-99" and (v in covered or k in ("ADM0_A3", "ISO_A3_EH")):
                code = v
                break
        if p.get("ADM0_A3") == "ATA":
            continue  # Antarctica: left off the map
        geom = f["geometry"]
        polys = geom["coordinates"] if geom["type"] == "MultiPolygon" else [geom["coordinates"]]
        lons = [pt[0] for poly in polys for ring in poly for pt in ring]
        lats = [pt[1] for poly in polys for ring in poly for pt in ring]
        span = max(max(lons) - min(lons), max(lats) - min(lats))
        if code in covered:
            if code in seen:
                # merge extra features of the same country
                ent = next(e for e in entries if e["code"] == code)
                ent["polys"] += polys
                continue
            seen.add(code)
        else:
            code = code or "???"
            if code in seen:
                ent = next(e for e in entries if e["code"] == code)
                ent["polys"] += polys
                continue
            seen.add(code)
        tol, min_area = tolerances(span, code in covered)
        entries.append({"code": code, "adm0": p.get("ADM0_A3"), "polys": polys, "tol": tol, "min_area": min_area,
                        "covered": code in covered})
    return entries


def write_map(entries: list, out: Path) -> tuple:
    """Write entries (code, polys, tol, min_area, covered) as a map file; returns its table and points.

    A deterministic file: the same entries always give the same bytes.
    """
    table, rings, points = [], [], []
    total_points = 0
    for e in sorted(entries, key=lambda x: (not x["covered"], x["code"])):
        ring_start = len(rings)
        kept = [poly[0] for poly in large_enough(e["polys"], e["min_area"])]
        if not kept:
            continue
        best_ring = max(kept, key=lambda ext: abs(ring_area(ext + [ext[0]])))
        for ext in kept:
            q = quantize(simplify_ring(ext, e["tol"]))
            if len(q) < 3:
                continue
            rings.append((total_points, len(q)))
            total_points += len(q)
            points.append(q)
        # Holes matter for enclaves (Lesotho inside South Africa, San Marino inside Italy).
        for poly in e["polys"]:
            for hole in poly[1:]:
                if abs(ring_area(hole + [hole[0]])) < 0.002:
                    continue
                q = quantize(simplify_ring(hole, e["tol"]))
                if len(q) >= 3:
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
            "code": e["code"], "covered": e["covered"],
            "ringStart": ring_start, "ringCount": len(rings) - ring_start,
            "bbox": (min(xs), min(ys), max(xs), max(ys)),
            "label": lab,
        })

    out.parent.mkdir(parents=True, exist_ok=True)
    n_cov = sum(1 for t in table if t["covered"])
    n_oth = len(table) - n_cov
    n_rings = len(rings)
    n_pts = sum(n for _, n in rings)
    with out.open("wb") as fh:
        fh.write(b"WAMAP01\n")
        fh.write(struct.pack("<6I", n_cov, n_oth, n_rings, n_pts, UNITS, 0))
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
                dx, dy = x - prev[0], y - prev[1]
                if abs(dx) > 32767 or abs(dy) > 32767:
                    raise ValueError(f"delta overflow in {q[0]} -> {x},{y}")
                fh.write(struct.pack("<2h", dx, dy))
                prev = (x, y)
    return table, points

def main():
    base = json.loads((SRC / "base.json").read_text(encoding="utf-8"))
    covered = set(base)
    entries = load_entries(covered)

    missing = covered - {e["code"] for e in entries if e["covered"]}
    if missing:
        print("MISSING countries in geometry:", sorted(missing), file=sys.stderr)

    out = ROOT / "app" / "src" / "main" / "assets" / "map.bin"
    table, points = write_map(entries, out)
    n_cov = sum(1 for t in table if t["covered"])
    n_oth = len(table) - n_cov
    n_rings = len(points)
    n_pts = sum(len(q) for q in points)
    # Capitals on the simplified outline: a coastal capital can land just offshore once the
    # coastline is simplified, so move the pin to the nearest point that is inside the country.
    snapped = {}
    for t in table:
        if not t["covered"]:
            continue
        coord = base[t["code"]].get("capital_coord")
        if not coord:
            continue
        lat, lon = coord
        rings = points[t["ringStart"]:t["ringStart"] + t["ringCount"]]
        if point_in_rings(lon, lat, rings):
            snapped[t["code"]] = {"lat": lat, "lon": lon, "moved_km": 0.0}
            continue
        res = nearest_on_rings(lon, lat, rings)
        if res and res[2] * 111.0 <= 12.0:
            qx, qy, d = res
            snapped[t["code"]] = {"lat": round(qy, 4), "lon": round(qx, 4),
                                  "moved_km": round(d * 111.0, 1)}
        else:
            # The capital's island is missing from a 1:50m map (Nassau, Tarawa). Moving the pin
            # would put it on the wrong island, so keep the true position and let the pin sit
            # in the sea beside the island.
            snapped[t["code"]] = {"lat": lat, "lon": lon, "moved_km": 0.0, "offshore": True}
    (SRC / "capitals_snapped.json").write_text(json.dumps(snapped, indent=1), encoding="utf-8")
    moved = {k: v["moved_km"] for k, v in snapped.items() if v["moved_km"] > 0}
    print(f"capitals moved onto their country outline: {len(moved)} (max {max(moved.values(), default=0)} km)")

    size = out.stat().st_size
    (SRC / "map_summary.json").write_text(json.dumps({
        "countries": n_cov, "others": n_oth, "rings": n_rings, "points": n_pts, "bytes": size,
        "largest": sorted(((t["ringCount"], t["code"]) for t in table), reverse=True)[:12],
    }, indent=1), encoding="utf-8")
    print(f"wrote {out} ({size/1024:.0f} KB): {n_cov} countries, {n_oth} other territories, "
          f"{n_rings} rings, {n_pts} points")
    print("missing:", sorted(missing))


if __name__ == "__main__":
    main()
