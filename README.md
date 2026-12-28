# Country Compass

An offline Android app that helps young teenagers (roughly 11–15) understand the countries of the
world: where they are, how their flags changed through history and why, what their flag means
today, how they formed, and a few surprising facts about each one.

Everything is bundled in the app and works offline. The app checks GitHub for a newer release
when it starts, which uses the internet permission; installing that release uses Android's package
installer, which the user confirms (see [Automatic updates](#automatic-updates)).

## What is in it

* **Interactive world map** – drag to move, pinch or double-tap to zoom, tap a country to select
  it, then tap *Explore*. Countries are coloured by region, names appear as you zoom in, capital
  cities appear at higher zoom, and countries too small to draw are shown as dots you can tap.
  Search jumps straight to a country; region chips mute everything outside that region.
* **Time slider** – the bar at the bottom of the map runs from 1900 to today, with stops at 1900,
  1914, 1920, 1930, 1938, 1945, 1960, 1994, 2000, 2010 and the present day. Each stop changes the
  borders, country names, labels, search results and capital markers. Former states are selectable
  and have their own full country pages: Austria-Hungary, the Ottoman Empire, the Russian Empire,
  Czechoslovakia, the Soviet Union, Yugoslavia, East Germany and West Germany. Colonies that
  later became countries keep their own outline and show who ruled them, such as *Gold Coast (UK)*.
  Other historical territories are drawn with their names for context.
* **Flag grid** – all 195 flags, searchable by country or capital and filterable by region.
* **Country page** with three tabs:
  * *Flag story* – a timeline of every flag the country has used (3–9 milestones, each with the
    image, the year, and why it changed), followed by what the colours and symbols of today's
    flag mean.
  * *Country* – key facts (capital, population with its year, currency, area and population
    density, languages, region), a small map showing where the capital sits inside the country,
    tappable neighbours, and how the country formed with its turning points.
  * *Trivia* – four to six true, checkable facts.
* **About** – how to use the app, the sources, and a credit line with author and licence for
  every historical flag image.

The app covers the 193 UN member states plus the two observer states (Vatican City and Palestine).
Eight former states (Austria-Hungary, the Ottoman Empire, the Russian Empire, Czechoslovakia, the
Soviet Union, Yugoslavia, East Germany and West Germany) have their own pages on the historical
maps. Other territories and historical colonies are drawn on the map for context but are not
selectable.

## Install

Download the APK from the [latest release](https://github.com/alondero/country-compass/releases),
copy it to an Android phone or tablet (Android 8.0 or newer) and open it, or install it with:

```
adb install country-compass-v0.1.0.apk
```

The `.aab` in the same release is the bundle to upload to Google Play.

## Build and test

The project needs a JDK 17 or newer and the Android SDK (platform 35, build-tools 35.0.0).
The Gradle wrapper runs the required Gradle 8.11.1.

The flag images and the map are binary files that are not kept on `main`. Restore them from the
`assets` branch first. This archive pipeline assumes Git Bash or another POSIX-compatible shell;
on Windows, use Git Bash because Windows PowerShell 5.1 can corrupt binary data piped between
native programs:

```
mkdir -p .assets-branch
git archive origin/assets assets | tar -x -C .assets-branch
python3 tools/unpack_assets.py
```

Then:

```
./gradlew :app:assembleDebug                 # debug APK
./gradlew :app:testDebugUnitTest             # unit + Robolectric screen tests
./gradlew :app:assembleRelease :app:bundleRelease -PappVersion=0.1.0
```

Pass `-PapplicationIdSuffix=.wt1` (or set `COUNTRY_COMPASS_APPLICATION_ID_SUFFIX`) to install a
worktree-specific debug copy of the app side by side with the normal one. Release builds always use
the normal application ID.

The tests load the real asset bundle: they check that all 195 countries have their key facts,
that every timeline image exists and is credited, that the map covers every country, that tapping
a point on the map finds the right country (including enclaves), that capitals sit inside their
country, that north is up and that dragging moves the map with the finger, and they render the real
screens to `app/build/screenshots/`.

Gradle resolves Robolectric's Android runtime jar into `build/robolectric-jars/` before the
tests, and the tests then run offline.

## Releases

`.github/workflows/release.yml` builds a signed APK and AAB and publishes them as a GitHub
release. Run it from the Actions tab and give it a version such as `0.1.0`, or push a tag such as
`v0.1.0` and it releases that version. The version becomes the app's `versionName`, and the
`versionCode` is derived from it (major × 10000 + minor × 100 + patch).

Signing uses four repository secrets (Settings → Secrets and variables → Actions):

| Secret | Value |
| --- | --- |
| `KEYSTORE_BASE64` | the release keystore, base64-encoded |
| `KEYSTORE_PASSWORD` | the keystore password |
| `KEY_ALIAS` | the key alias inside the keystore |
| `KEY_PASSWORD` | the key password |

A release build without a key fails; it is never signed with the debug key. For local release
builds, put the same four values in `keystore.properties` instead:

```
storeFile=keystore/country-compass-release.jks
storePassword=...
keyAlias=countrycompass
keyPassword=...
```

Keep the keystore: an update to an installed app must be signed with the same key.

## Automatic updates

When the published release app starts, it asks the GitHub releases API for the latest release
(`https://api.github.com/repos/alondero/country-compass/releases/latest`). If the release's
version is newer than the installed `versionName`, the app downloads its
`country-compass-v<version>.apk` asset into the cache and opens it with Android's package
installer, which asks the user to confirm the install. If the check fails or there is no newer
release, the app starts normally.

Debug builds and worktree copies (`applicationIdSuffix`) skip the check: Android only installs an
update signed with the same key and package name as the installed app. Updates therefore use the
release APK from the release workflow above, and the release's version must be higher than the
installed one (for example `0.2.0` after `0.1.0`).

The app declares `INTERNET` for the release check and download, and `REQUEST_INSTALL_PACKAGES` so
Android will let the user allow installs from the app.

## Repository layout

```
main                      source, tools and the researched text
assets                    the binary assets, as base64 chunks of one tar.gz (see below)
app/src/main/java/com/countrycompass/app/
  data/      models and the repository that loads the bundled assets
  map/       Equal Earth projection, map decoder, pan/zoom controller
  ui/        Compose screens: map, flag grid, country page, capital map, about
  update/    update check, APK download and installer handoff
app/src/test/java/com/countrycompass/app/
  AtlasDataTest.kt   data, map and controller tests
  ScreenTest.kt      Robolectric screen tests that also save screenshots
data-src/    source data (text) and the researched content
tools/       the scripts in the table below
```

The `assets` branch exists because the GitHub App that created this repository cannot push binary
files. `tools/pack_assets.py` packs `app/src/main/assets` into a reproducible tar.gz, splits its
base64 encoding into chunks and writes them with a manifest; `tools/unpack_assets.py` verifies
the checksum and restores the files. Anyone pushing from a normal git client can replace this
with the real binaries on `main` and drop the branch.

## How the content was made

| Step | Script | Output |
| --- | --- | --- |
| Names, ISO codes, currencies, areas | `tools/build_dataset.py` (mledoze/countries) | `data-src/base.json` |
| Population, capital coordinates, languages | `tools/build_dataset.py` (Wikidata) | `data-src/base.json` |
| Map outlines | `tools/build_map.py` (Natural Earth 1:50m) | `app/src/main/assets/map.bin` |
| Historical map snapshots (1900–2010) | `tools/build_history.py`, from today's outlines and the dated changes in `data-src/historical/borders.json` | `app/src/main/assets/histmaps/` |
| Former-state pages and historical flags | `data-src/historical/countries/`, `tools/build_history.py` | `app/src/main/assets/historical.json`, `history/`, `histflags/` |
| Current flags | `tools/fetch_flags.py`, `tools/check_current_flags.py` | `data-src/flags/` |
| Flag history, symbolism, formation, trivia | researched per country with `tools/flaglab.py` | `data-src/research/<CCA3>.json` |
| Schema and length checks | `tools/validate_research.py` | – |
| Review strips for checking captions against images | `tools/review_sheets.py` | `data-src/review/` |
| Image credits | `tools/build_credits.py` | `app/src/main/assets/credits.json` |
| Bundle | `tools/assemble.py` | `app/src/main/assets/` |

Each historical map is today's map with every later border change undone. `borders.json` lists the
changes, former names and colonial rulers with their dates, and the exact date each slider stop
shows: 1 January 1900, 1 July 1914, and 31 December for the other years. A change only moves land
between owners, and the build fails if any land is gained or lost. To correct a border, edit that
file and add the place to `HistoricalBordersTest.kt`. The scripts need Python 3 with
`pip install pillow shapely`.

The maps live on the `assets` branch, so a border change needs a new asset pack there as well as a
change on `main`. The release workflow stops if the two do not match
(`tools/check_history_assets.py`).

To rebuild the content after editing anything under `data-src/`:

```
python3 tools/build_map.py
python3 tools/assemble.py
python3 tools/build_history.py        # historical maps, former-state pages and flags
python3 tools/build_history.py --maps-only   # only the snapshot maps and names, keeping the flags
python3 tools/build_credits.py
python3 tools/pack_assets.py          # if the binary assets changed
./gradlew :app:testDebugUnitTest
```

## Sources and licences

* **Text** – written for this app from the English Wikipedia articles listed in each country's
  `sources`, and shared under CC BY-SA 4.0.
* **Map outlines** – Natural Earth (public domain), simplified and projected with the Equal Earth
  projection.
* **Historical borders (1900–2010)** – Natural Earth countries and provinces (public domain),
  rearranged by the dated changes in `data-src/historical/borders.json`. Former borders that no
  modern province follows, such as interwar Poland's, come from Historical Basemaps by André
  Ourednik (https://github.com/aourednik/historical-basemaps) or are drawn approximately at a
  world-map scale. The historical country texts in `data-src/historical/countries/` were written
  for this app from Wikipedia and standard historical references and are shared under CC BY-SA 4.0.
* **Current flags** – flagcdn.com (public domain), replaced by the Wikimedia Commons version
  wherever the two differ.
* **Historical flag images** – Wikimedia Commons. Most are public domain; the rest are CC BY-SA
  or CC BY. Every image is credited with author and licence in the app's About screen and in
  `app/src/main/assets/credits.json`.
* **Capitals, populations, currencies** – Wikidata (CC0) and mledoze/countries (ODbL).

## Known limits

* Populations are the latest figures Wikidata records, so their reference year varies by country
  (shown next to the figure).
* The map is a 1:50m world map: very small islands are not drawn, so a few island capitals
  (Nassau, for example) are pinned in the sea beside their island.
* Antarctica is not shown.
* The time slider has eleven fixed stops (1900, 1914, 1920, 1930, 1938, 1945, 1960, 1994, 2000,
  2010 and today) rather than showing every border change on its exact date. Historical borders
  are simplified and approximate, and only the eight former states listed above have their own
  pages; colonies and other historical territories are context shapes that are not selectable.
  The source dataset does not draw every small state, so a few microstates are missing from
  some of the stops.
* Former-state populations and areas are approximate figures for a stated year and should be read
  as estimates.
