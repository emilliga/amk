# language-packs-v7 candidate: sourced etymology enrichment

**Owner request (1 Dec 2026):** "Enrich extensively and accurattely our etymologies in all the languages, include personal names and names of countries, cities, etc."

**Approved:** go, with the cap and the name filter.

**Status:** this is a candidate built locally in `build/language-packs-v7`. **It is not published.** One publish gate failed: per-pack size against the estimate (see Gates). The catalog is in `docs/language-packs-v7-candidate.json`.

## What changed

Every change was patched into the verified v6 packs. **Vocabulary, terms, inflections and direct_translations have the same rows**, so suggestions and translations are unaffected.

### Word origins
- New `etymologies` rows from the pinned Kaikki dumps:
  - **English edition:** words with no origin yet.
  - **Native edition** (es, de, fr, it, pt, tr, ru, pl, nl, cs, el): every vocabulary word or attested lemma, written in that language.
- **Limits:**
  - At most 3 texts per word and edition, in Wiktionary page order.
  - Each text is capped at 1,500 characters at a sentence end.
  - Placeholders are dropped, for example "Si puedes, incorpórala", "Etimologia mancante", "От ??" and "λείπει η ετυμολογία".
- **Not used:** form-of entries.
- **Nothing generated:** no text was translated or generated.

### origin_editions
- A new table recording the edition and page position of every origin row.
- The schema is in `scripts/patch-etymology-packs.py` and in the P6 note `etymology-v7-schema-for-p6.md`.

### name_origins
- A new table for given names, countries, cities and other places.
- **Classification:** each name's kind comes from the entry's categories, topics and gloss (`etymology_enrichment.name_kind`).
- **Left out:**
  - surnames;
  - other names (people, deities, stars, languages);
  - names with a sense tagged derogatory, offensive or humorous. For example, English Wiktionary files some slur blends under countries.
- **Kept apart:** the table is separate from vocabulary, terms and direct_translations.

### Etymology trees stripped
- The English edition's flattened "Etymology tree" blocks are removed from every text, old and new. One example is es *mundo*: "Etymology tree / Latin mundusslbor. / … / Spanish mundo / Inherited from …".
- A block ends after the last "<Language> <word>" node of its paragraph.
- Six v6 texts lost all content and were removed: they were tree only, or slur only.
- **Bundles:** the bundled apps' data still carries the trees until it is rebuilt from v7:
  - the iOS bundle has 2,802 tree texts and 26 "Translations" senses;
  - the Android common dictionary has 8,145 tree rows and 727 "Translations" senses.

### "Translations" senses relabelled
- A translation table without a gloss had its heading stored as the sense label, for example es *mundo* → "Translations" (English entry *mound royal*).
- **Senses:** these now take their English headword (`source_word`) and rank 1000 lower.
- **direct_translations:** these rows take the English target word, or are left blank.

### Never-target cleanup
- v6 rows that quoted a never-target term have that paragraph removed: en 59, de 2, ru 2, it 1, nl 1.
- No v7 text quotes one.

## Coverage, rows and names

"Effective" counts a word as covered when it, or its attested lemma, has an origin.

| Language | Top 5,000 effective, v6 → v7 (estimate) | All words effective, v6 → v7 | Word rows added (English / native edition) | Name rows added |
|---|---|---|---|---|
| en | 86.4% → 88.2% (89.0%) | 40.4% → 68.7% | 170,560 / 0 | 32,892 |
| es | 60.4% → 67.1% (68.5%) | 31.8% → 45.9% | 10,660 / 37,977 | 2,902 |
| de | 54.2% → 66.5% (67.7%) | 28.0% → 55.7% | 28,451 / 54,206 | 5,448 |
| fr | 61.2% → 76.3% (77.5%) | 27.1% → 58.8% | 17,068 / 69,893 | 39,895 |
| it | 51.6% → 71.4% (85.7%) | 23.8% → 46.6% | 27,553 / 45,712 | 3,351 |
| hu | 36.5% → 45.0% (77.7%) | 23.2% → 29.2% | 6,502 / 0 | 686 |
| pt | 62.1% → 67.5% (69.6%) | 29.5% → 40.0% | 5,554 / 25,107 | 2,436 |
| tr | 34.0% → 37.2% (41.1%) | 16.4% → 19.0% | 1,842 / 6,634 | 2,827 |
| ru | 84.7% → 91.6% (95.9%) | 67.7% → 78.3% | 544 / 33,016 | 1,291 |
| pl | 90.7% → 93.5% (94.0%) | 70.4% → 80.4% | 8,125 / 20,344 | 5,466 |
| nl | 80.1% → 90.2% (90.3%) | 46.2% → 66.6% | 9,162 / 51,531 | 10,122 |
| cs | 76.7% → 82.7% (83.9%) | 43.8% → 52.2% | 4,318 / 4,348 | 476 |
| el | 83.6% → 89.5% (91.7%) | 43.3% → 62.7% | 252 / 27,545 | 8,784 |
| la | 90.7% → 91.9% (93.2%) | 69.3% → 71.6% | 1,677 / 0 | 3,136 |

| Pack | v6 compressed | v7 compressed | Growth | Estimate (words + names) |
|---|---|---|---|---|
| en | 114.9 MB | 125.2 MB | +10.3 MB (+9.0%) | +9.6 MB (+8%) |
| es | 43.2 MB | 46.0 MB | +2.8 MB (+6.5%) | +2.2 MB (+5%) |
| de | 48.9 MB | 57.7 MB | +8.8 MB (+18.0%) | +5.4 MB (+11%) |
| fr | 45.3 MB | 56.1 MB | +10.8 MB (+23.8%) | +8.1 MB (+18%) |
| it | 39.7 MB | 45.3 MB | +5.6 MB (+14.2%) | +4.1 MB (+10%) |
| hu | 22.1 MB | 23.0 MB | +0.9 MB (+3.9%) | +0.6 MB (+3%) |
| pt | 31.8 MB | 33.6 MB | +1.8 MB (+5.7%) | +1.4 MB (+4%) |
| tr | 16.5 MB | 17.5 MB | +1.1 MB (+6.5%) | +0.8 MB (+5%) |
| ru | 36.6 MB | 48.1 MB | +11.5 MB (+31.3%) | +3.7 MB (+10%) |
| pl | 40.9 MB | 41.0 MB | +0.1 MB (+0.2%) | +2.5 MB (+6%) |
| nl | 30.3 MB | 36.8 MB | +6.5 MB (+21.4%) | +5.8 MB (+19%) |
| cs | 24.0 MB | 24.5 MB | +0.5 MB (+2.2%) | +0.7 MB (+3%) |
| el | 22.4 MB | 26.1 MB | +3.7 MB (+16.7%) | +4.2 MB (+19%) |
| la | 21.8 MB | 21.8 MB | +0.0 MB (+0.0%) | +1.2 MB (+6%) |
| **14 packs** | 538.3 MB | 602.6 MB | +64.4 MB (+12.0%) | +50.3 MB |

| Pack | Tree rows stripped (v6) | Never-target rows cleaned (v6) | "Translations" senses relabelled | "Translations" direct rows relabelled | Names kept: given / country / city / place |
|---|---|---|---|---|---|
| en | 44,649 | 59 | 13,582 | 13,915 | 5,558 / 417 / 11,539 / 15,378 |
| es | 18,768 | 0 | 4,375 | 223 | 1,136 / 168 / 916 / 682 |
| de | 252 | 2 | 4,081 | 126 | 2,017 / 155 / 1,047 / 2,229 |
| fr | 774 | 0 | 6,337 | 112 | 5,820 / 825 / 21,904 / 11,346 |
| it | 190 | 1 | 3,967 | 57 | 1,585 / 175 / 781 / 810 |
| hu | 15 | 0 | 785 | 34 | 270 / 131 / 144 / 141 |
| pt | 10,788 | 0 | 1,768 | 58 | 638 / 132 / 604 / 1,062 |
| tr | 224 | 0 | 697 | 39 | 1,061 / 137 / 1,083 / 546 |
| ru | 166 | 2 | 1,539 | 26 | 445 / 112 / 435 / 299 |
| pl | 39,370 | 0 | 3,979 | 67 | 1,753 / 251 / 1,737 / 1,725 |
| nl | 98 | 1 | 1,031 | 52 | 547 / 243 / 452 / 8,880 |
| cs | 12,615 | 0 | 422 | 12 | 157 / 91 / 99 / 129 |
| el | 63 | 0 | 649 | 14 | 3,755 / 664 / 922 / 3,443 |
| la | 14,308 | 0 | 405 | 33 | 484 / 129 / 1,360 / 1,163 |

**Coverage below the estimate** (hu 45% against 78%, it 71% against 86%, tr):
- The estimate counted form-of entries, such as hu *Abát* "Aba + -t (accusative suffix)".
- The build skips form-of entries, as designed, and drops placeholders.
- Allowing form-of entries for words without a lemma link would close most of the hu gap. That is a follow-up.

## Gates (`scripts/check-etymology-packs.py`, `tests/language_packs_v2_test.py`)

| Gate | Result |
|---|---|
| Pack tests: `AMK_PACKS_DIR=build/language-packs-v7` `tests/language_packs_v2_test.py` | Pass, 10/10. Total growth +12.0% compressed, under the 25% budget |
| Never-target texts in etymologies and name_origins | 0 in all 14 packs |
| Spot checks: 20 random added rows per language (14 word origins, 6 names), each found verbatim in its labelled edition's dump under the same headword | 280/280 (`docs/etymology-v7-report.json`) |
| "Etymology tree" residue, with or without its header line | 0 in all 14 packs |
| "Translations" senses and direct rows | 0 in all 14 packs |
| Rows without an edition | 0 |
| Vocabulary, terms and direct_translations counts against v6 | Unchanged |
| **Size against the estimate** | **Fail per pack**, see below |

### Size

- **Total:** +64.4 MB for the 14 packs, against an estimate of about +75 MB unfiltered (+50 MB as I later claimed for the capped build).
- **Over the per-pack estimate:**
  - ru: +31%, against "near +10% with the cap";
  - de: +18%, against 11%;
  - fr: +24%, against 18%;
  - it: +14%, against 10%.
- **Why the estimate was wrong:**
  - **ru:** the Russian native texts average about 350 characters, so the 1,500-character cap rarely applies.
  - **Native texts:** they are added for every word, including words that already had an English-edition origin. The estimate counted only new words.
- **Option 1:** native texts only for words without an origin. This keeps the English-edition text for words that have one, and lands near the estimate.
- **Option 2:** a shorter cap for ru. This would change the owner's 1,500-character decision.
- **Option 3:** accept the size as it is.

## Openly licensed etymology sources (for the owner's question)

| Source | Licence | Notes |
|---|---|---|
| Wiktionary, all editions, via Kaikki/Wiktextract | CC BY-SA 4.0 | Used. Other Kaikki editions (zh, ja, ko and more) could serve future packs. Kaikki has no Hungarian or Latin edition |
| Wikidata, including Lexemes | CC0 | "named after" (P138) for places; lexeme "derived from" (P5191) and "combines lexemes" (P5238). Structured but sparse |
| EtymDB 2.x (Fourrier and Sagot) | CC BY-SA 4.0 | Etymological links extracted from Wiktionary. Mostly overlaps what we have |
| Etymological WordNet (de Melo) | CC BY-SA 3.0 | 2013 Wiktionary links. Old |
| Wikipedia "Etymology" or "Name" sections (countries, cities) | CC BY-SA 4.0 | Would need text extraction and attribution per article |
| etimologias.dechile.net, Online Etymology Dictionary, Behind the Name, TLFi/CNRTL, Treccani, Vasmer (Russian) | Not openly licensed, or unclear | Not usable for bundling |

## Rebuild

```powershell
python -X utf8 scripts/extract-etymologies.py --cache <cache> --out build/etymology-v7   # ~25 min, resumable per language
python -X utf8 scripts/patch-etymology-packs.py                                          # ~20 min
python -X utf8 scripts/report-etymology-v7.py --cache <cache>                            # coverage + spot checks
python -X utf8 scripts/check-etymology-packs.py                                          # publish gates
```
