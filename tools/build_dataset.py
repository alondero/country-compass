#!/usr/bin/env python3
"""Build the base facts file for the 195 countries the app covers.

Sources
  * mledoze/countries  -> names, ISO codes, currencies, area, borders, region
  * Wikidata           -> population (P1082), capital (P36), capital coords (P625),
                          languages (P37), currency (P38)
Output
  data-src/base.json  { "<cca3>": {...} }
"""
import json
import sys
import time
import urllib.parse
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "data-src"
UA = "WorldAtlasBuilder/1.0 (educational app; dev@example.org)"
API = "https://www.wikidata.org/w/api.php"
WP = "https://en.wikipedia.org/w/api.php"

# Article titles that need a nudge (mledoze common name -> enwiki title)
TITLE_OVERRIDES = {
    "Czechia": "Czech Republic",
    "East Timor": "Timor-Leste",
    "United States": "United States",
    "Vatican City": "Vatican City",
    "Palestine": "Palestine",
    "North Korea": "North Korea",
    "South Korea": "South Korea",
    "DR Congo": "Democratic Republic of the Congo",
    "Republic of the Congo": "Republic of the Congo",
    "Ivory Coast": "Ivory Coast",
    "Cape Verde": "Cape Verde",
    "Eswatini": "Eswatini",
    "Sao Tome and Principe": "São Tomé and Príncipe",
    "Micronesia": "Federated States of Micronesia",
    "Saint Kitts and Nevis": "Saint Kitts and Nevis",
    "Saint Vincent and the Grenadines": "Saint Vincent and the Grenadines",
    "Antigua and Barbuda": "Antigua and Barbuda",
    "Bosnia and Herzegovina": "Bosnia and Herzegovina",
    "Brunei": "Brunei",
    "Myanmar": "Myanmar",
    "Moldova": "Moldova",
    "Tanzania": "Tanzania",
    "Syria": "Syria",
    "Iran": "Iran",
    "Laos": "Laos",
    "Vietnam": "Vietnam",
    "Bolivia": "Bolivia",
    "Venezuela": "Venezuela",
    "Turkey": "Turkey",
    "Türkiye": "Turkey",
    "Russia": "Russia",
    "United Kingdom": "United Kingdom",
    "Gambia": "The Gambia",
    "Bahamas": "The Bahamas",
    "Macao": "Macau",
    "Georgia": "Georgia (country)",
    "Ireland": "Republic of Ireland",
}

# enwiki title -> wikidata item can land on a redirect/duplicate item; pin the real ones
QID_OVERRIDES = {"COG": "Q971", "GEO": "Q230", "IRL": "Q27"}


LANGUAGE_NAMES = {
    "spa": "Spanish", "eng": "English", "fra": "French", "ara": "Arabic", "por": "Portuguese",
    "rus": "Russian", "zho": "Chinese", "deu": "German", "ita": "Italian", "nld": "Dutch",
    "tur": "Turkish", "fas": "Persian", "hin": "Hindi", "ben": "Bengali", "urd": "Urdu",
    "jpn": "Japanese", "kor": "Korean", "vie": "Vietnamese", "tha": "Thai", "ind": "Indonesian",
    "msa": "Malay", "swa": "Swahili", "amh": "Amharic", "hau": "Hausa", "yor": "Yoruba",
    "swe": "Swedish", "dan": "Danish", "fin": "Finnish", "nor": "Norwegian", "pol": "Polish",
    "ces": "Czech", "slk": "Slovak", "hun": "Hungarian", "ron": "Romanian", "bul": "Bulgarian",
    "ell": "Greek", "heb": "Hebrew", "ukr": "Ukrainian", "srp": "Serbian", "hrv": "Croatian",
    "kat": "Georgian", "hye": "Armenian", "aze": "Azerbaijani", "kaz": "Kazakh", "uzb": "Uzbek",
    "mon": "Mongolian", "nep": "Nepali", "sin": "Sinhala", "tam": "Tamil", "mya": "Burmese",
    "khm": "Khmer", "lao": "Lao", "tgl": "Tagalog", "fil": "Filipino",
}

SYMBOL_BY_NAME = {
    "United States dollar": "$",
    "Euro": "€",
    "Australian dollar": "$",
    "New Zealand dollar": "$",
}


def get(url, params):
    qs = urllib.parse.urlencode(params)
    req = urllib.request.Request(f"{url}?{qs}", headers={"User-Agent": UA})
    for attempt in range(5):
        try:
            with urllib.request.urlopen(req, timeout=60) as r:
                return json.loads(r.read().decode("utf-8"))
        except Exception as e:  # noqa: BLE001
            if attempt == 4:
                raise
            time.sleep(1.5 * (attempt + 1))
    raise RuntimeError("unreachable")


def chunks(seq, n):
    for i in range(0, len(seq), n):
        yield seq[i : i + n]


def qid_from_titles(titles):
    """enwiki title -> wikidata QID (follows redirects)."""
    out = {}
    for batch in chunks(titles, 40):
        d = get(WP, {
            "action": "query", "titles": "|".join(batch), "prop": "pageprops",
            "redirects": 1, "format": "json", "formatversion": 2,
        })
        q = d.get("query", {})
        norm = {n["from"]: n["to"] for n in q.get("normalized", [])}
        redir = {n["from"]: n["to"] for n in q.get("redirects", [])}
        pages = {p["title"]: p for p in q.get("pages", [])}
        for t in batch:
            t2 = norm.get(t, t)
            t3 = redir.get(t2, t2)
            p = pages.get(t3, {})
            out[t] = p.get("pageprops", {}).get("wikibase_item")
        time.sleep(0.15)
    return out


def entities(qids):
    out = {}
    for batch in chunks(qids, 40):
        d = get(API, {
            "action": "wbgetentities", "ids": "|".join(batch), "props": "claims",
            "format": "json",
        })
        out.update(d.get("entities", {}))
        time.sleep(0.15)
    return out


def claims(ent, pid):
    return ent.get("claims", {}).get(pid, [])


def best_population(ent):
    """Latest dated population value; preferred rank wins."""
    cands = []
    for s in claims(ent, "P1082"):
        dv = s.get("mainsnak", {}).get("datavalue", {}).get("value")
        amount = dv.get("amount") if isinstance(dv, dict) else dv
        try:
            val = int(float(str(amount).lstrip("+")))
        except (TypeError, ValueError):
            continue
        dv = val
        year = None
        for q in s.get("qualifiers", {}).get("P585", []):
            t = q.get("datavalue", {}).get("value", {}).get("time", "")
            if t.startswith("+") and len(t) >= 5 and t[1:5].isdigit():
                year = int(t[1:5])
        cands.append((1 if s.get("rank") == "preferred" else 0, year or 0, int(dv)))
    if not cands:
        return None, None
    # prefer preferred-rank values; among them the most recent year
    cands.sort(key=lambda c: (c[0], c[1]))
    _, year, val = cands[-1]
    return val, year


COUNTRIES_URL = "https://raw.githubusercontent.com/mledoze/countries/master/countries.json"


def mledoze_countries() -> list:
    """The mledoze/countries dataset, downloaded on first use (it is not kept in the repository)."""
    path = SRC / "countries.json"
    if not path.exists():
        import urllib.request

        print(f"downloading {COUNTRIES_URL}")
        req = urllib.request.Request(COUNTRIES_URL, headers={"User-Agent": "CountryCompassBuilder/1.0"})
        with urllib.request.urlopen(req, timeout=300) as r:
            path.write_bytes(r.read())
    return json.loads(path.read_text(encoding="utf-8"))


def main():
    raw = mledoze_countries()
    sel = [c for c in raw if c.get("unMember") or c["cca3"] == "PSE"]
    print("countries:", len(sel), file=sys.stderr)

    titles = {}
    for c in sel:
        nm = c["name"]["common"]
        titles[c["cca3"]] = TITLE_OVERRIDES.get(nm, nm)
    by_title = qid_from_titles(list(titles.values()))
    qids = {code: by_title.get(title) for code, title in titles.items()}
    for code, q in QID_OVERRIDES.items():
        qids[code] = q
    missing = [k for k, v in qids.items() if not v]
    if missing:
        print("no QID for:", missing, file=sys.stderr)
    ents = entities([q for q in qids.values() if q])

    cap_qids = {}
    for c in sel:
        e = ents.get(qids.get(c["cca3"]), {})
        cs = claims(e, "P36")
        pref = [s for s in cs if s.get("rank") == "preferred"] or cs
        if pref:
            v = pref[0]["mainsnak"].get("datavalue", {}).get("value", {}).get("id")
            if v:
                cap_qids[c["cca3"]] = v
    cap_ents = entities(sorted(set(cap_qids.values())))

    # language + currency item labels
    lang_q = set()
    cur_q = set()
    for c in sel:
        e = ents.get(qids.get(c["cca3"]), {})
        for s in claims(e, "P37"):
            v = s["mainsnak"].get("datavalue", {}).get("value", {}).get("id")
            if v:
                lang_q.add(v)
        for s in claims(e, "P38"):
            v = s["mainsnak"].get("datavalue", {}).get("value", {}).get("id")
            if v:
                cur_q.add(v)
    label_ids = sorted(lang_q | cur_q | set(cap_qids.values()))
    labels = {}
    for batch in chunks(label_ids, 40):
        d = get(API, {
            "action": "wbgetentities", "ids": "|".join(batch), "props": "labels",
            "languages": "en", "format": "json",
        })
        for qid, e in d.get("entities", {}).items():
            labels[qid] = e.get("labels", {}).get("en", {}).get("value")
        time.sleep(0.15)

    out = {}
    for c in sel:
        code = c["cca3"]
        qid = qids.get(code)
        e = ents.get(qid, {})
        pop, pop_year = best_population(e)
        cap_q = cap_qids.get(code)
        cap_e = cap_ents.get(cap_q, {})
        coord = None
        for s in claims(cap_e, "P625"):
            v = s["mainsnak"].get("datavalue", {}).get("value")
            if v and "latitude" in v:
                coord = [round(v["latitude"], 4), round(v["longitude"], 4)]
                break
        langs = []
        for s in claims(e, "P37"):
            v = s["mainsnak"].get("datavalue", {}).get("value", {}).get("id")
            if v and labels.get(v) and labels[v] not in langs:
                langs.append(labels[v])
        if not langs:
            # Wikidata occasionally has no language statement; fall back to mledoze's ISO codes.
            for code_ in (c.get("languages") or {}):
                name = LANGUAGE_NAMES.get(code_, code_)
                if name not in langs:
                    langs.append(name)
        currencies = []
        for code_, cur in (c.get("currencies") or {}).items():
            currencies.append({"code": code_, "name": cur.get("name"), "symbol": cur.get("symbol")})
        if not currencies:
            # mledoze misses a few dollarised economies; take the currency from Wikidata instead.
            for s in claims(e, "P38"):
                v = s["mainsnak"].get("datavalue", {}).get("value", {}).get("id")
                name = labels.get(v)
                if name and name not in [x["name"] for x in currencies]:
                    currencies.append({"code": "", "name": name, "symbol": SYMBOL_BY_NAME.get(name, "")})
        out[code] = {
            "cca3": code,
            "cca2": c["cca2"],
            "name": c["name"]["common"],
            "official_name": c["name"].get("official"),
            "region": c.get("region"),
            "subregion": c.get("subregion"),
            "capital": c.get("capital") or [],
            "capital_coord": coord,
            "capital_qid": cap_q,
            "currencies": currencies,
            "population": pop,
            "population_year": pop_year,
            "area_km2": c.get("area"),
            "latlng": c.get("latlng"),
            "borders": c.get("borders") or [],
            "languages": langs,
            "flag_emoji": c.get("flag"),
            "wikidata": qid,
            "wiki_title": titles[code],
        }

    (SRC / "base.json").write_text(json.dumps(out, ensure_ascii=False, indent=1), encoding="utf-8")
    bad = [k for k, v in out.items() if not v["population"] or not v["capital_coord"]]
    print("wrote", len(out), "countries; incomplete:", bad, file=sys.stderr)
    for k in ("FRA", "JPN", "ZAF", "BOL", "LKA", "VAT", "PSE", "TUV"):
        v = out[k]
        print(k, v["name"], v["capital"], v["capital_coord"], v["population"], v["population_year"],
              v["currencies"], v["languages"], file=sys.stderr)


if __name__ == "__main__":
    main()
