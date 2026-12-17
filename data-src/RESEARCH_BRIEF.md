# Research brief: country content for the World Atlas Android app

You are writing the learning content for an Android app that teaches 11–15-year-olds about the
countries of the world. For each country in your batch, write one JSON file with:

* **flag story** – how the country's flag changed through history, *why* it changed, and what the
  modern flag's colours and symbols mean
* **how the country formed** – a short history of how it became a country
* **capital note** – where the capital city sits inside the country
* **trivia** – surprising, true facts

Accuracy matters more than anything else. This is an educational app: a wrong date or a flag image
that does not match its caption is a real defect. When you are not sure, check a second source or
write "around" / "probably" rather than inventing a precise claim.

## Tools (run with absolute paths; do not `cd`)

```
python3 /workspace/worldatlas/tools/flaglab.py sheet <CCA3> "<Country name>" [--max 36] [--article "<extra article>"]
python3 /workspace/worldatlas/tools/flaglab.py add <CCA3> "File:Some flag.svg" ["File:Another.svg" ...]
python3 /workspace/worldatlas/tools/flaglab.py search <CCA3> "<commons search words>"
python3 /workspace/worldatlas/tools/validate_research.py <CCA3> [<CCA3> ...]
```

`flaglab.py sheet` downloads the flag images used in the English Wikipedia article
*Flag of \<Country\>* into `/workspace/worldatlas/data-src/lab/<CCA3>/` and builds a numbered
contact sheet `sheet.png`. **Open that sheet with the Read tool** and pick the images by number.
A few downloads may fail (the tool prints "download failed"); that is normal – add the ones you
need with `add`, or re-run `sheet` later.

Useful sources (fetch with WebFetch, or curl the Wikipedia API and read the plain-text extract):

* `https://en.wikipedia.org/wiki/Flag_of_<Country>` – flag history, dates, symbolism
* `https://en.wikipedia.org/wiki/<Country>` and `History_of_<Country>` – formation
* For a plain-text extract: `curl -s -A "WorldAtlasBuilder/1.0" "https://en.wikipedia.org/w/api.php?action=query&prop=extracts&explaintext=1&redirects=1&format=json&titles=Flag_of_France"`

## Workflow per country

1. `flaglab.py sheet <CCA3> "<name>"`, then Read `sheet.png`.
2. Read the *Flag of \<Country\>* article. Decide on **3–8 milestones** in the flag's history,
   oldest first. For each one, note which sheet number shows that flag. Only use images that are
   flags of the country itself (national, state, colonial-era or predecessor-state flags that the
   article presents as part of its flag history). Do **not** use flags of provinces, cities,
   colonies of other countries, or company/party logos.
3. If a flag you need is missing, `flaglab.py add <CCA3> "File:..."` (the Commons file title comes
   from the article text or from `flaglab.py search`), then Read the regenerated sheet to confirm
   the new number shows the flag you expect.
4. Read the country/history article for the formation story and trivia.
5. Write `/workspace/worldatlas/data-src/research/<CCA3>.json`.
6. `validate_research.py <CCA3>` and fix everything it reports.

## Schema

See `/workspace/worldatlas/data-src/research/FRA.json` – a finished example. Copy its shape exactly.

```json
{
  "cca3": "FRA",
  "flag_story": {
    "summary": "2–3 sentences, max 420 characters",
    "timeline": [
      { "year": "1794", "title": "max 60 chars", "image": "idx:6", "story": "what this flag was and why it changed, 60–420 chars" }
    ],
    "meaning": {
      "intro": "max 300 chars",
      "elements": [ { "part": "Blue", "meaning": "15–240 chars" } ]
    }
  },
  "formation": {
    "summary": "200–700 characters",
    "moments": [ { "year": "843", "event": "one sentence, max 200 chars" } ]
  },
  "capital_note": "40–300 characters",
  "trivia": ["20–220 characters each"],
  "sources": ["https://en.wikipedia.org/wiki/Flag_of_France", "..."]
}
```

Rules the validator enforces:

* `timeline`: 3–9 entries, oldest first, **the last entry is the flag in use today** and must use
  `"image": "current"` and the year the current flag was adopted. Every earlier entry uses
  `"image": "idx:<number>"` from that country's lab index. A flag may be reused in more than one
  entry (e.g. a design that was restored).
* `meaning.elements`: 2–6 items (one per colour or symbol of the modern flag).
* `formation.moments`: 3–5 turning points with a year label (a year, or a range such as "1945–49").
* `trivia`: 4–6 items.
* `sources`: at least 2 URLs you actually used.

## Writing style

* British English spelling (colour, centre, realised, defence).
* Written for 11–15-year-olds: clear, lively and concrete. Explain any term a teenager might not
  know (e.g. "fleur-de-lis (a stylised lily)"). Not babyish, no slang that will age badly.
* Every timeline `story` must answer *why* the flag changed – who replaced it, what event or
  political change caused it – not just describe the picture.
* Prefer concrete facts over vague praise. Avoid "beautiful", "unique", "amazing".
* Keep each `trivia` item to one idea and make sure it is still true today. Prefer facts with a
  number or a surprising contrast. Do not use trivia that is only true of a small region unless
  you say so.
* Be factual and neutral about politics, wars, colonisation and disputed territories. Mention
  difficult events plainly and respectfully, with no graphic detail and no taking sides.
* Do not repeat the same fact in `trivia`, `formation` and `capital_note`.

## Do not

* Do not write files anywhere except `data-src/research/` and `data-src/lab/` (the tools write to
  `lab/` themselves). Other agents are working in the same tree.
* Do not edit `tools/`, `data-src/base.json` or the France example.
* Do not download images from anywhere other than Wikimedia Commons via `flaglab.py`.
* Do not guess an image number. If you cannot confirm what an image shows, leave that milestone out
  or pick a different image.

## When you finish

Run `python3 /workspace/worldatlas/tools/validate_research.py <all codes in your batch>` and make
sure every country reports `ok`. Then reply with: the list of countries done, any country you could
not complete and why, any fact you are unsure about, and any flags you could not find an image for.
