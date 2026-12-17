# Verification brief

You are fact-checking content for an Android app that teaches 11–15-year-olds about the countries
of the world. Another agent wrote it. Your job is to find what is wrong, not to praise what is
right.

**Do not edit any file.** Report defects; the lead will apply the fixes. Do not write anywhere
except the review images the tool below produces.

## For each country code in your list

1. Read `/workspace/worldatlas/data-src/research/<CODE>.json`.

2. Build its image strip and look at it:

   ```
   python3 /workspace/worldatlas/tools/review_sheets.py --country <CODE>
   ```

   then Read `/workspace/worldatlas/data-src/review/<CODE>.png`. The strip shows, in order, the
   flag images the app displays for that country, each with the year and title printed under it.

3. Fetch the English Wikipedia article *Flag of <Country>* and check the flag story:

   ```
   curl -s -A "WorldAtlasBuilder/1.0" "https://en.wikipedia.org/w/api.php?action=query&prop=extracts&explaintext=1&redirects=1&format=json&titles=Flag_of_France"
   ```

   (If the API returns 429, wait a few seconds and retry, or use WebFetch on the article URL.)

   * **Timeline** – are the years right, in the right order, and does each `story` correctly
     explain *why* the flag changed? Report a milestone that contradicts the article, a year that
     is wrong by more than a year or two, and any major flag change the article presents that is
     missing. Timelines are deliberately selective (3–9 milestones); leaving out a minor variant
     is not a defect.
   * **Images** – each picture must be the flag its title and story describe. Report an image that
     is a different flag, a coat of arms, a map or diagram, a modern flag used for an old
     milestone, or a flag of another country used without the story saying so.
   * **Meaning** – colours and symbols must match the article. Report invented symbolism.

4. Check `formation.summary` and `formation.moments` against the country's history article
   (*History of <Country>* or the country article): wrong dates, wrong names, invented events.
   The summaries are short by design; omissions are not defects.

5. Check each `trivia` item. It must be true and still valid today. Report anything you cannot
   confirm, anything outdated, and anything that is a commonly repeated myth.

6. Check `capital_note`: the city must be in the right part of the country and any distances or
   geography claims must be right.

7. Quick style check: British English, readable for 11–15-year-olds, no broken sentences, no text
   in another language, no placeholder text. Only report style problems that would actually bother
   a reader.

## Be efficient

One strip and one or two article fetches per country. Work through the list in order and keep
notes as you go. If you run short of budget, report what you have checked and what you have not.

## Report format (your final message)

One line per country: `<CODE>: OK` or `<CODE>: <n> issue(s)`.

Then, for each issue: country, the field (e.g. `flagStory.timeline[2].story`), what is wrong, the
corrected text (or a description of the correct image), and the source that supports it. Put
factual errors and image mismatches first.

End with a short list of anything you could not check.
