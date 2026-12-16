# Etymology enrichment: coverage today and estimate (language-packs-v7)

Owner request, 1 December 2026: "Enrich extensively and accurattely our etymologies in all the languages, include personal names and names of countries, cities, etc." This is the measurement and the estimate asked for before building. Nothing is built or published.

## Coverage today (published language-packs-v6)

"Effective" counts a word as covered when it or its attested lemma (`inflections`) has an origin, because both apps fall back to the lemma.

| Language | Top 5,000 own | Top 5,000 effective | All words own | All words effective |
|---|---|---|---|---|
| en | 76.0% | 86.4% | 38.7% | 40.4% |
| es | 47.2% | 60.4% | 25.4% | 31.8% |
| de | 48.9% | 54.2% | 25.3% | 28.0% |
| fr | 49.0% | 61.2% | 21.0% | 27.1% |
| it | 40.4% | 51.6% | 20.1% | 23.8% |
| hu | 34.8% | 36.5% | 21.4% | 23.2% |
| pt | 48.2% | 62.1% | 22.6% | 29.5% |
| tr | 32.9% | 34.0% | 14.7% | 16.4% |
| ru | 32.1% | 84.7% | 29.6% | 67.7% |
| pl | 33.5% | 90.7% | 36.8% | 70.4% |
| nl | 53.9% | 80.1% | 33.0% | 46.2% |
| cs | 28.9% | 76.7% | 16.0% | 43.8% |
| el | 30.1% | 83.6% | 12.9% | 43.3% |
| la | 27.5% | 90.5% | 23.5% | 69.1% |

## Sources surveyed

| Source | Languages | Pinning |
|---|---|---|
| English-edition Kaikki dumps (`kaikki/en-<lang>.jsonl.gz`) | all 14 | `docs/direct-sources.json`, `docs/new-language-sources.json` |
| Native-edition Kaikki dumps (`kaikki/<lang>-extract.jsonl.gz`), `etymology_texts` (el: `etymology_text`) | es, de, fr, it, pt, tr, ru, pl, nl, cs, el | same files |

hu, la and en have no separate native edition here. The never-target slur filter (`origin_order.clean`) was applied throughout. It dropped 150 English-edition texts for en, and at most 4 per edition elsewhere.

## Estimated gain (word origins only, not names)

| Language | New words, English edition | New words, native edition | Top 5,000 effective | All words effective |
|---|---|---|---|---|
| en | 171,467 | | 86.4% → 89.0% | 40.4% → 68.9% |
| es | 11,388 | 13,751 | 60.4% → 68.5% | 31.8% → 46.3% |
| de | 29,007 | 28,421 | 54.2% → 67.7% | 28.0% → 55.9% |
| fr | 17,269 | 39,414 | 61.2% → 77.5% | 27.1% → 59.2% |
| it | 28,638 | 58,086 | 51.6% → 85.7% | 23.8% → 57.0% |
| hu | 17,112 | | 36.5% → 77.7% | 23.2% → 36.9% |
| pt | 6,453 | 8,294 | 62.1% → 69.6% | 29.5% → 40.7% |
| tr | 2,108 | 2,624 | 34.0% → 41.1% | 16.4% → 20.3% |
| ru | 1,012 | 18,137 | 84.7% → 95.9% | 67.7% → 86.5% |
| pl | 8,884 | 2,978 | 90.7% → 94.0% | 70.4% → 80.8% |
| nl | 9,381 | 26,523 | 80.1% → 90.3% | 46.2% → 68.0% |
| cs | 4,713 | 1,941 | 76.7% → 83.9% | 43.8% → 52.8% |
| el | 454 | 17,949 | 83.6% → 91.7% | 43.3% → 65.3% |
| la | 4,565 | | 90.5% → 93.2% | 69.1% → 77.3% |

"New words" are vocabulary words that have no origin today.

## Proper names with an origin

| Language | English edition | Native edition |
|---|---|---|
| en | 70,209 | |
| es | 2,905 | 25,940 |
| de | 4,147 | 4,551 |
| fr | 5,147 | 53,377 |
| it | 6,287 | 2,567 |
| hu | 1,187 | |
| pt | 3,554 | 2 |
| tr | 2,594 | 4,794 |
| ru | 2,201 | 9,998 |
| pl | 7,699 | 3,337 |
| nl | 10,279 | 2,385 |
| cs | 1,869 | 2 |
| el | 1,132 | 337,510 |
| la | 6,054 | |

The native counts need filtering before use:

- el's 337,510 are mostly surnames.
- tr native "names" include suffixed forms such as *Çin'imin* (Çin + -imin).

Names would be limited to given names, countries, cities and other place names, recognised from the entries' sense tags and categories.

## Estimated size (compressed, at a ratio of about 0.35)

| Pack | Now | Word origins | Names |
|---|---|---|---|
| en | 114.9 MB | +7.6 MB (+7%) | +2.0 MB |
| es | 43.2 MB | +2.0 MB (+5%) | +0.2 MB |
| de | 48.9 MB | +5.0 MB (+10%) | +0.4 MB |
| fr | 45.3 MB | +6.8 MB (+15%) | +1.3 MB |
| it | 39.7 MB | +3.9 MB (+10%) | +0.2 MB |
| hu | 22.1 MB | +0.6 MB (+3%) | <0.1 MB |
| pt | 31.8 MB | +1.3 MB (+4%) | +0.1 MB |
| tr | 16.5 MB | +0.5 MB (+3%) | +0.3 MB |
| ru | 36.6 MB | +17.9 MB (+49%) | +0.3 MB |
| pl | 40.9 MB | +2.2 MB (+5%) | +0.3 MB |
| nl | 30.3 MB | +5.2 MB (+17%) | +0.6 MB |
| cs | 24.0 MB | +0.7 MB (+3%) | <0.1 MB |
| el | 22.4 MB | +4.2 MB (+19%) | up to +10.5 MB, before filtering surnames |
| la | 21.8 MB | +1.0 MB (+5%) | +0.2 MB |

Unfiltered, the total is about +75 MB on the 748.7 MB catalog (+10%).

- **ru:** the jump comes from the long native Russian etymologies. A per-text cap (for example 1,500 characters, cut at a sentence boundary) would bring it near +10%.
- **el:** the names jump disappears with the name-kind filter.

## Design constraints

- **Edition per origin.** Android copies the pack tables with `INSERT … SELECT *`, so a new column in `etymologies` would break the installed apps. The edition goes into a new table, `origin_editions(language, folded, text_sha, edition)`, which old apps ignore. Showing it in the apps is a small P6 change.
- **Proper names.** Name origins go into a new table, `name_origins(language, folded, name, kind, text, edition)`, not into `etymologies`. Otherwise the name *Rosa* would appear among the origins of es *rosa* (pink). A separate table never touches `vocabulary`, `terms` or `direct_translations`, so suggestions and translations are unaffected. The apps need P6 to show it.
- **Language of the text.** Native-edition origins are written in that edition's language. Which edition leads for a user is an app choice. For example: the UI language first, else the word's own language, else English.
- **Unchanged.** The page-order ranking (`origin_order`) and the never-target filter apply to everything added. No text is translated or generated.

## Plan and time, after a go

1. Extraction pass, about 30 minutes of compute: both editions, page order, slur filter, form-of entries skipped, name kinds classified. It records the edition and source hash of every row.
2. Patch the v6 packs into `build/language-packs-v7`. Only the origin tables change, so this needs no direct-table rebuild. About 30 minutes, with the usual hash checks.
3. Coverage before and after, the size per pack, and 20 random origins per language compared with the source text, 280 in total.
4. Tests and a report. About 3–4 hours of work in total. Candidate only, nothing published.
