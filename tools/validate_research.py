#!/usr/bin/env python3
"""Validate one or more research JSON files against the schema the app expects.

  python3 tools/validate_research.py FRA JPN ...
  python3 tools/validate_research.py --all
"""
import argparse
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "data-src" / "research"
LAB = ROOT / "data-src" / "lab"
BASE = ROOT / "data-src" / "base.json"

LIMITS = {
    "summary": (60, 420),
    "title": (3, 60),
    "story": (60, 420),
    "intro": (20, 300),
    "part": (1, 60),
    "meaning": (15, 240),
    "formation_summary": (200, 700),
    "moment_event": (10, 200),
    "capital_note": (40, 300),
    "trivia": (20, 220),
}
PLACEHOLDER = re.compile(r"\b(TODO|TBD|FIXME|lorem|placeholder|XXX)\b", re.I)


def errs_for(code, d, base):
    e = []
    if d.get("cca3") != code:
        e.append(f"cca3 must be {code}")
    fs = d.get("flag_story") or {}
    s = fs.get("summary", "")
    if not LIMITS["summary"][0] <= len(s) <= LIMITS["summary"][1]:
        e.append(f"flag_story.summary length {len(s)} outside {LIMITS['summary']}")
    tl = fs.get("timeline") or []
    if not 3 <= len(tl) <= 9:
        e.append(f"timeline must have 3-9 entries, has {len(tl)}")
    idx = {}
    p = LAB / code / "index.json"
    if p.exists():
        idx = {i["idx"]: i for i in json.loads(p.read_text(encoding="utf-8"))}
    for n, t in enumerate(tl):
        if not t.get("year"):
            e.append(f"timeline[{n}] missing year")
        for k in ("title", "story"):
            v = t.get(k, "")
            if not LIMITS[k][0] <= len(v) <= LIMITS[k][1]:
                e.append(f"timeline[{n}].{k} length {len(v)} outside {LIMITS[k]}")
        im = t.get("image", "")
        last = n == len(tl) - 1
        if last and im != "current":
            e.append("last timeline entry must have image 'current'")
        if not last:
            if not im.startswith("idx:"):
                e.append(f"timeline[{n}].image must be 'idx:N' (got {im!r})")
            else:
                try:
                    n_i = int(im[4:])
                except ValueError:
                    n_i = -1
                if n_i not in idx:
                    e.append(f"timeline[{n}].image {im} not in lab index for {code}")
        if last and not t.get("year"):
            e.append("last timeline entry needs the year the current flag was adopted")
    m = fs.get("meaning") or {}
    intro = m.get("intro", "")
    if not LIMITS["intro"][0] <= len(intro) <= LIMITS["intro"][1]:
        e.append(f"meaning.intro length {len(intro)} outside {LIMITS['intro']}")
    els = m.get("elements") or []
    if not 2 <= len(els) <= 6:
        e.append(f"meaning.elements must have 2-6 items, has {len(els)}")
    for n, el in enumerate(els):
        if not LIMITS["part"][0] <= len(el.get("part", "")) <= LIMITS["part"][1]:
            e.append(f"elements[{n}].part length out of range")
        if not LIMITS["meaning"][0] <= len(el.get("meaning", "")) <= LIMITS["meaning"][1]:
            e.append(f"elements[{n}].meaning length {len(el.get('meaning', ''))} outside {LIMITS['meaning']}")
    f = d.get("formation") or {}
    fs2 = f.get("summary", "")
    if not LIMITS["formation_summary"][0] <= len(fs2) <= LIMITS["formation_summary"][1]:
        e.append(f"formation.summary length {len(fs2)} outside {LIMITS['formation_summary']}")
    mom = f.get("moments") or []
    if not 3 <= len(mom) <= 5:
        e.append(f"formation.moments must have 3-5 items, has {len(mom)}")
    for n, mo in enumerate(mom):
        if not mo.get("year"):
            e.append(f"moments[{n}] missing year")
        if not LIMITS["moment_event"][0] <= len(mo.get("event", "")) <= LIMITS["moment_event"][1]:
            e.append(f"moments[{n}].event length {len(mo.get('event', ''))} outside {LIMITS['moment_event']}")
    cn = d.get("capital_note", "")
    if not LIMITS["capital_note"][0] <= len(cn) <= LIMITS["capital_note"][1]:
        e.append(f"capital_note length {len(cn)} outside {LIMITS['capital_note']}")
    tr = d.get("trivia") or []
    if not 4 <= len(tr) <= 6:
        e.append(f"trivia must have 4-6 items, has {len(tr)}")
    for n, t in enumerate(tr):
        if not LIMITS["trivia"][0] <= len(t) <= LIMITS["trivia"][1]:
            e.append(f"trivia[{n}] length {len(t)} outside {LIMITS['trivia']}")
    src = d.get("sources") or []
    if len(src) < 2 or not all(u.startswith("http") for u in src):
        e.append("sources must list at least 2 URLs")
    blob = json.dumps(d, ensure_ascii=False)
    if PLACEHOLDER.search(blob):
        e.append("contains placeholder text")
    if base and code in base:
        cap = (base[code].get("capital") or [""])[0]
        if cap and cap.split()[0].lower() not in cn.lower():
            e.append(f"capital_note does not mention the capital {cap!r}")
    return e


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("codes", nargs="*")
    ap.add_argument("--all", action="store_true")
    a = ap.parse_args()
    base = json.loads(BASE.read_text(encoding="utf-8")) if BASE.exists() else {}
    codes = sorted(p.stem for p in RES.glob("*.json")) if a.all else [c.upper() for c in a.codes]
    bad = 0
    for code in codes:
        p = RES / f"{code}.json"
        if not p.exists():
            print(f"{code}: MISSING")
            bad += 1
            continue
        try:
            d = json.loads(p.read_text(encoding="utf-8"))
        except json.JSONDecodeError as ex:
            print(f"{code}: INVALID JSON: {ex}")
            bad += 1
            continue
        e = errs_for(code, d, base)
        if e:
            bad += 1
            print(f"{code}: {len(e)} problem(s)")
            for x in e:
                print("   -", x)
        else:
            print(f"{code}: ok")
    print(f"\n{len(codes) - bad}/{len(codes)} valid")
    sys.exit(1 if bad else 0)


if __name__ == "__main__":
    main()
