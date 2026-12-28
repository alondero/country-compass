"""Work out who held which land at each stop of the time slider.

Every stop starts from today's outlines (tools/build_map.py) and applies the dated border changes
in data-src/historical/borders.json. A change only ever moves land from one owner to another, so
the land on a historical map is always exactly the land on today's map.
"""
import json
import urllib.request
from functools import lru_cache
from pathlib import Path

from shapely import make_valid
from shapely.geometry import MultiPolygon, Polygon, shape
from shapely.ops import unary_union

from build_map import SRC, large_enough, load_entries, tolerances

HIST = SRC / "historical"
BORDERS = HIST / "borders.json"
PROVINCES_URL = ("https://raw.githubusercontent.com/nvkelso/natural-earth-vector/"
                 "ca96624a56bd078437bca8184e78163e5039ad19/geojson/ne_10m_admin_1_states_provinces.geojson")
BASEMAP_URL = ("https://raw.githubusercontent.com/aourednik/historical-basemaps/"
               "2bc211ee968eef5706857a171e68c199ae47c80f/geojson/world_{year}.geojson")
# Provinces (1:10m) and countries (1:50m) disagree along coasts and borders by up to this much.
PROVINCE_SLACK = 0.2
# An outline from the basemaps strays from today's borders by up to this much; a strip thinner
# than twice this is that disagreement rather than land that changed hands.
STRIP = 0.09
# Padding that closes the seams between pieces of land that were cut separately.
SEAM = 1e-7


def download(url: str, path: Path) -> dict:
    if not path.exists():
        path.parent.mkdir(parents=True, exist_ok=True)
        print(f"downloading {path.name}")
        req = urllib.request.Request(url, headers={"User-Agent": "CountryCompassBuilder/1.0"})
        with urllib.request.urlopen(req, timeout=300) as r:
            data = r.read()
        path.write_bytes(data)
    return json.loads(path.read_text(encoding="utf-8"))


def polygons(geom) -> list:
    """The polygons of a geometry, without the stray lines and points overlays leave behind."""
    parts = getattr(geom, "geoms", [geom])
    out = []
    for part in parts:
        if part.geom_type == "Polygon":
            if part.area > 1e-9:
                out.append(part)
        elif hasattr(part, "geoms"):
            out += polygons(part)
    return out


def areal(geom) -> MultiPolygon:
    return MultiPolygon(polygons(geom))


def without_strips(geom):
    """The geometry minus every part narrower than two STRIPs."""
    core = geom.buffer(-STRIP)
    return areal(geom.intersection(core.buffer(STRIP * 1.5))) if not core.is_empty else MultiPolygon()


def geojson_shape(geom: dict):
    return areal(make_valid(shape(geom)))


class History:
    def __init__(self, covered: set):
        spec = json.loads(BORDERS.read_text(encoding="utf-8"))
        self.stops = {int(year): date for year, date in spec["stops"].items()}
        self.changes = spec["changes"]
        self.names = spec["names"]
        self.rulers = spec["rulers"]
        self.today = {}
        self.code_of_adm0 = {}
        for e in load_entries(covered):
            polys = [make_valid(Polygon(p[0], p[1:])) for p in large_enough(e["polys"], e["min_area"])]
            self.today[e["code"]] = areal(unary_union(polys))
            self.code_of_adm0[e["adm0"]] = e["code"]
        self.provinces = {}
        self.provinces_of = {}
        self.province_shapes = {}
        for f in download(PROVINCES_URL, SRC / "ne_10m_admin_1_states_provinces.geojson")["features"]:
            iso, adm0 = f["properties"]["iso_3166_2"], f["properties"]["adm0_a3"]
            self.provinces.setdefault((adm0, iso), []).append(f["geometry"])
            self.provinces_of.setdefault(iso, set()).add(adm0)
        self.regions = {}
        # Fetched up front so that stops built in parallel never download the same file twice.
        for change in self.changes:
            for year, _name in change.get("region", {}).get("basemap", []):
                self.basemap(year)

    @staticmethod
    @lru_cache(maxsize=None)
    def basemap(year: int) -> tuple:
        raw = download(BASEMAP_URL.format(year=year), HIST / "raw" / f"world_{year}.geojson")
        return tuple((str(f["properties"].get("NAME") or "").strip(), f["geometry"]) for f in raw["features"])

    def province_shape(self, adm0: str, iso: str):
        key = (adm0, iso)
        if key not in self.province_shapes:
            self.province_shapes[key] = areal(unary_union([make_valid(shape(g)) for g in self.provinces[key]]))
        return self.province_shapes[key]

    def province_region(self, isos: list):
        """Whole provinces, cut from today's countries so their outer edge is today's border."""
        wanted = {}
        for iso in isos:
            if iso not in self.provinces_of:
                raise RuntimeError(f"no province {iso}")
            for adm0 in self.provinces_of[iso]:
                wanted.setdefault(adm0, set()).add(iso)
        parts = []
        for adm0, chosen in wanted.items():
            mine = unary_union([self.province_shape(adm0, iso) for iso in sorted(chosen)])
            near = mine.buffer(PROVINCE_SLACK)
            others = [self.province_shape(a, iso) for a, iso in self.provinces if a == adm0 and iso not in chosen]
            others = unary_union([o for o in others if o.intersects(near)])
            country = self.today[self.code_of_adm0[adm0]]
            parts.append(country.intersection(near).difference(others))
        return parts

    def region(self, spec: dict):
        """(exact part, approximate part) of a region; only the approximate part leaves strips."""
        key = json.dumps(spec, sort_keys=True)
        if key not in self.regions:
            exact = self.province_region(spec.get("iso", []))
            exact += [make_valid(Polygon(p)) for p in spec.get("poly", [])]
            rough = []
            for year, name in spec.get("basemap", []):
                found = [geojson_shape(g) for n, g in self.basemap(year) if n == name and g]
                if not found:
                    raise RuntimeError(f"no {name} in the {year} basemap")
                rough += found
            exact, rough = unary_union(exact), unary_union(rough)
            if "clip" in spec:
                clip = Polygon(spec["clip"])
                exact, rough = exact.intersection(clip), rough.intersection(clip)
            # Wider than the seams, so that no hairline of land is left outside the region.
            self.regions[key] = (exact.buffer(SEAM * 100), rough)
        return self.regions[key]

    def take(self, land, spec: dict):
        """The part of land inside a region."""
        exact, rough = self.region(spec)
        taken = areal(land.intersection(exact))
        if rough.is_empty:
            return taken
        taken = areal(unary_union([taken, without_strips(areal(land.intersection(rough)))]))
        if taken.is_empty:
            return taken
        # Where the approximate outline falls just short of the land's own edge it leaves a thin
        # strip behind; that strip belongs with the land it is stuck to.
        left = areal(land.difference(taken))
        strips = [s for s in polygons(left.difference(without_strips(left)))
                  if s.buffer(1e-6).intersection(taken).length > 0.25 * s.length]
        return areal(unary_union([taken, *strips]))

    def owners(self, date: str) -> dict:
        """Who held what on a date (YYYY-MM-DD): map code -> geometry."""
        land = dict(self.today)
        for change in self.changes:
            if not change.get("since", "") <= date < change.get("before", "9999"):
                continue
            moved = []
            for source in change["from"]:
                if source not in land:
                    continue
                if "region" not in change:
                    moved.append(land.pop(source))
                    continue
                part = self.take(land[source], change["region"])
                if part.is_empty:
                    continue
                moved.append(part)
                rest = areal(land[source].difference(part))
                if rest.area > 1e-4:
                    land[source] = rest
                else:
                    del land[source]
            if not moved:
                raise RuntimeError(f"{date}: nothing to move for \"{change['why']}\"")
            if change["to"] in land:
                moved.append(land[change["to"]])
            land[change["to"]] = areal(unary_union([m.buffer(SEAM) for m in moved]))
        before = unary_union([g.buffer(1e-6) for g in self.today.values()]).area
        after = unary_union([g.buffer(1e-6) for g in land.values()]).area
        if abs(before - after) > 0.05:
            raise RuntimeError(f"{date}: the map gained or lost {after - before:.3f} square degrees of land")
        return land

    @staticmethod
    def at(timeline: list, date: str):
        """The value of a [[before, value], ...] timeline on a date."""
        for before, value in timeline:
            if before is None or date < before:
                return value
        return None

    def name(self, code: str, date: str, default: str) -> str:
        name = self.at(self.names.get(code, []), date) or default
        if not name:
            raise RuntimeError(f"{date}: no name for {code}")
        ruler = self.at(self.rulers.get(code, []), date)
        return f"{name} ({ruler})" if ruler and "(" not in name else name

    def entries(self, date: str, covered: set) -> list:
        """The map on a date, as entries for build_map.write_map."""
        out = []
        for code, geom in self.owners(date).items():
            polys = [[list(map(list, p.exterior.coords)), *[list(map(list, h.coords)) for h in p.interiors]]
                     for p in polygons(geom)]
            l, b, r, t = geom.bounds
            # Islets too small to draw are already gone from self.today; keep all the others,
            # even when they now belong to a country big enough to hide them.
            tol, _min_area = tolerances(max(r - l, t - b), code in covered)
            out.append({"code": code, "polys": polys, "tol": tol, "min_area": 0.0, "covered": code in covered})
        return out
