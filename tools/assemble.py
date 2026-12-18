#!/usr/bin/env python3
"""Merge base facts + researched content + images into the app's asset bundle.

Inputs
  data-src/base.json
  data-src/research/<CCA3>.json
  data-src/lab/<CCA3>/index.json + thumbnails
  data-src/flags/<cca2>.png
Outputs
  app/src/main/assets/countries.json
  app/src/main/assets/flags/<cca2>.png
  app/src/main/assets/history/<CCA3>_<n>.png
"""
import json
import shutil
import sys
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "data-src"
ASSETS = ROOT / "app" / "src" / "main" / "assets"


def shrink(src: Path, dest: Path, max_w=330):
    im = Image.open(src).convert("RGBA")
    if im.width > max_w:
        h = round(im.height * max_w / im.width)
        im = im.resize((max_w, h), Image.LANCZOS)
    dest.parent.mkdir(parents=True, exist_ok=True)
    im.save(dest, format="PNG", optimize=True)


def main():
    base = json.loads((SRC / "base.json").read_text(encoding="utf-8"))
    flags_manifest = json.loads((SRC / "flags" / "manifest.json").read_text(encoding="utf-8"))
    snapped = json.loads((SRC / "capitals_snapped.json").read_text(encoding="utf-8"))
    (ASSETS / "flags").mkdir(parents=True, exist_ok=True)
    # Clear only today's country flag images; keep the former-state flag images built by
    # tools/build_history.py in the same folder.
    hist_codes = {p.stem for p in (SRC / "historical" / "countries").glob("*.json")}
    (ASSETS / "history").mkdir(parents=True, exist_ok=True)
    for old in (ASSETS / "history").glob("*.png"):
        if old.stem.split("_")[0] not in hist_codes:
            old.unlink()

    countries = []
    missing_content = []
    missing_images = []
    for code in sorted(base):
        b = base[code]
        cca2 = b["cca2"].lower()
        flag = f"flags/{cca2}.png"
        if code in flags_manifest:
            shrink(SRC / "flags" / f"{cca2}.png", ASSETS / "flags" / f"{cca2}.png", max_w=640)
        else:
            missing_images.append(code)

        rp = SRC / "research" / f"{code}.json"
        if rp.exists():
            r = json.loads(rp.read_text(encoding="utf-8"))
        else:
            r = {}
            missing_content.append(code)

        lab_idx = {}
        lp = SRC / "lab" / code / "index.json"
        if lp.exists():
            lab_idx = {i["idx"]: i for i in json.loads(lp.read_text(encoding="utf-8"))}

        story = r.get("flag_story") or {}
        timeline = []
        for n, t in enumerate(story.get("timeline") or []):
            im = t.get("image", "")
            if im.startswith("idx:"):
                n_i = int(im[4:])
                item = lab_idx.get(n_i)
                if not item:
                    missing_images.append(f"{code}#{n_i}")
                    continue
                rel = f"history/{code}_{n + 1}.png"
                shrink(SRC / "lab" / code / item["file"], ASSETS / rel)
                im = rel
            timeline.append({"year": t["year"], "title": t["title"], "image": im, "story": t["story"]})
        meaning = story.get("meaning") or {}
        formation = r.get("formation") or {}
        caps = b.get("capital") or []
        cur = (b.get("currencies") or [{}])[0]
        countries.append({
            "code": code,
            "name": b["name"],
            "officialName": b.get("official_name") or b["name"],
            "region": b.get("region"),
            "subregion": b.get("subregion"),
            "capital": caps[0] if caps else "",
            "otherCapitals": caps[1:],
            "capitalCoord": [snapped[code]["lat"], snapped[code]["lon"]] if code in snapped else b.get("capital_coord"),
            "capitalNote": r.get("capital_note") or (
                f"{caps[0]} is the capital of {b['name']}." if caps else ""),
            "population": b.get("population"),
            "populationYear": b.get("population_year"),
            "areaKm2": b.get("area_km2"),
            "currency": {"code": cur.get("code") or "", "name": cur.get("name") or "",
                         "symbol": cur.get("symbol") or ""},
            "otherCurrencies": [{"code": c["code"], "name": c["name"], "symbol": c.get("symbol") or ""}
                                for c in (b.get("currencies") or [])[1:]],
            "languages": b.get("languages") or [],
            "neighbours": b.get("borders") or [],
            "flag": flag,
            "flagStory": {
                "summary": story.get("summary") or "",
                "timeline": timeline,
                "meaning": {
                    "intro": meaning.get("intro") or "",
                    "elements": meaning.get("elements") or [],
                },
            },
            "formation": {
                "summary": formation.get("summary") or "",
                "moments": formation.get("moments") or [],
            },
            "trivia": r.get("trivia") or [],
        })

    countries.sort(key=lambda c: c["name"].lower())
    (ASSETS / "countries.json").write_text(
        json.dumps({"version": 1, "countries": countries}, ensure_ascii=False, separators=(",", ":")),
        encoding="utf-8",
    )
    n_hist = len(list((ASSETS / "history").glob("*.png")))
    size = sum(p.stat().st_size for p in ASSETS.rglob("*") if p.is_file())
    print(f"{len(countries)} countries; {n_hist} history images; assets {size/1e6:.1f} MB")
    print(f"missing content ({len(missing_content)}): {' '.join(missing_content) or '-'}")
    print(f"missing images ({len(missing_images)}): {' '.join(missing_images) or '-'}")


if __name__ == "__main__":
    main()
