# New dictionaries: Arabic, Vietnamese, Thai, Nahuatl, Purépecha · 13 December 2026

**Owner, 12–13 Dec 2026:** "Build a thai, nahuatl, purepecha, and vietnamese dictionaries and respective keyboards", "Let's start working also on the arabic dictionaries and keyboard", "let's wait for the other new dictionaries" (packs v10 held until these are ready), "let's make them all very complete".

## What "very complete" means here

Each language must reach the bar the existing packs meet:

1. **Vocabulary:** the common words, ranked.
2. **Meanings:** for those words, including forms that lead to their dictionary word.
3. **Translations:** to and from the 19 existing languages, through shared senses and direct pairs.
4. **Origins:** word origins where sources have them.
5. **Keyboard:** the language's own layout and script handling.
6. **Checks:** tests on real common words, and a device journey.

Measured targets:

- **Coverage:** at least 95% of the 5,000 most common words with a meaning or a form link.
- **Pairs:** at least 70% of those with a translation into English and Spanish.

## Sources found (checked 13 Dec 2026)

| Language | Dictionary | Frequency | Alignments (OPUS OpenSubtitles) | Outlook |
|---|---|---|---|---|
| Arabic (ar) | English Wiktionary, 72 MB (pack built). No Arabic-edition extract | FrequencyWords ar_full, 42 MB | ar-en 5.9 MB, ar-es 5.1 MB, … | **Complete is reachable.** Still to do: direct pairs, Latin readings, the RTL keyboard |
| Vietnamese (vi) | English Wiktionary, 12.8 MB, **plus the Vietnamese Wiktionary extract, 34 MB** | FrequencyWords vi_full (syllables) | en-vi 1.3 MB, es-vi 1.3 MB | **Complete is reachable.** Latin script with stacked tone marks. Words are several syllables, so suggestions must join them |
| Thai (th) | English Wiktionary, 8.6 MB, **plus the Thai Wiktionary extract, 76 MB** | FrequencyWords th_50k only (no full list) | en-th 0.26 MB | **Reachable with work.** Thai has no spaces, so it needs word segmentation for frequency and lookups (dictionary maximal matching). The frequency list may need a second source (Thai Wikipedia) |
| Nahuatl (nah) | English Wiktionary: Classical 0.9 MB, Central 0.18 MB, Eastern Huasteca 0.05 MB, plus Central Huasteca and Tetelcingo (small) | none | none | **Partial.** The open data is small and spread over varieties. Siméon's 1885 dictionary (public domain) could add about 30,000 Classical entries if parsed from a scan. The Amoxcalli project's 37,000-entry lexicon has no license file (only a README claim), so it is not usable until its author confirms a license |
| Purépecha (tsz) | **Nothing on English Wiktionary** (only a small appendix word list) | none | none | **Not reachable from open data.** It needs a partner: a community, university or publisher willing to license a dictionary, or a word list built with speakers |

## Owner decisions (13 Dec 2026, from PWL Studio)

1. **Vietnamese typing:** Telex. Plain letters plus tone keys: tooi + s → tối; aa â, aw ă, ee ê, oo ô, ow ơ, uw ư, dd đ; s f r x j for the tones, z to remove one.
2. **Nahuatl:** Classical Nahuatl, plus Siméon's 1885 dictionary OCR-parsed (public domain), plus a modern variety.
3. **Purépecha:** approach a community, university or publisher for a data licence. Outreach drafts are prepared here; each message needs the owner's OK before it is sent.
4. **rc58 and iOS 60:** build them after the new languages land.
5. **Owner, 14 Dec 2026: "Ship without Purépecha".** If no partner data has arrived by the time the other new languages are ready, rc58 and iOS 60 ship without Purépecha. It follows in a later release once data arrives.
   - **Owner, 14 Dec 2026: "Wait for the data".** No Purépecha keyboard on its own either: the keyboard comes with the dictionary, once a partner sends data.
6. **Owner, 14 Dec 2026: "Start building once we have all the languages we plan to have and there is nothing in our update lists".** rc58 and iOS 60 wait until every planned language is in (Purépecha excepted, decision 5) and the Android and iOS queues are empty.
7. **Owner, 14 Dec 2026: language search.** "a little nice looking search icon so users can find the languages … keep the 9 most spoken languages open as a list and a little search icon on top". The owner sees a preview before the builds. The preview shown on 14 Dec has three parts:
   - the languages switched on, at the top;
   - then the 9 most spoken AMK languages (English, Chinese (Simplified), Hindi, Spanish, Arabic, French, Portuguese, Russian, German);
   - a search icon at the top (and "Find N more languages" below the list) that opens a search box over all languages.
   Owner, 14 Dec 2026: "Yes, build it". Built on Android and iOS (handover 2026-12-14-1830-language-search).

## Progress

- **Vietnamese, 13 Dec: pack candidate built** with `scripts/build-vietnamese-pack.py`; sources pinned in `docs/new-language-sources-vi.json`; `tests/vietnamese_pack_test.py` passes.
  - Size: 11.5 MB compressed.
  - Contents: 80,579 words; 51,031 senses (13,277 shared, 37,754 Vietnamese definitions); 22,687 origins.
  - Coverage: 4,998 of the 5,000 most common words have a meaning, and 99% reach English.
  - Spanish reaches only about 52%, short of the 70% target. Next step: direct pairs from the Vietnamese Wiktionary's translation tables (vi-extract, 34 MB), with OPUS for ranking.
  - Native-speaker order: a word's main entry comes first, ahead of senses from English tables, for the exact spelling. tôi → "I/me", ăn → "to eat", nhà → "house".
  - Cleanup: alternative spellings link to the main spelling, and 25,653 subtitle-noise words were dropped (English words, syllable fragments).
  - The Arabic pack should get the same meaning-order rule.

## Mayan (owner, 13 Dec 2026: "let's Add mayan as well")

"Mayan" is a family of about 30 languages. The two largest:
- **Yucatec Maya** (yua; Yucatán, Mexico; about 800,000 speakers).
- **K'iche'** (quc; Guatemala; about 1 million speakers).

Open data checked 13 Dec 2026:
- **English Wiktionary:** Yucatec Maya has 603 distinct words (97 KB); K'iche' is also listed and small.
- **Frequency lists and aligned text:** none found.
- **Public-domain dictionaries:** Juan Pío Pérez's *Diccionario de la lengua maya* (1866–1877) for Yucatec could be OCR-parsed, as Siméon is for Nahuatl. Colonial vocabularies (Motul) exist in public-domain manuscripts, but their modern editions are copyrighted.

**Outlook:** like Nahuatl and Purépecha. A complete pack needs Pío Pérez (OCR) plus partners for modern vocabulary and testing.

**Partners to approach (to verify):**
- Yucatec: INDEMAYA (Yucatán), Universidad Autónoma de Yucatán (UADY), Universidad de Oriente (Valladolid), INALI.
- K'iche': Academia de Lenguas Mayas de Guatemala (ALMG).

**Owner, 13 Dec 2026: "let's also do K'iche".** K'iche' is added after Yucatec Maya.
- **Sources:** English Wiktionary (small), plus public-domain colonial vocabularies (for example Ximénez's *Tesoro de las tres lenguas*), whose OCR quality and orthography need review.
- **Orthography:** the modern ALMG alphabet (Academia de Lenguas Mayas de Guatemala), with apostrophes for glottalised consonants (k', q', ch', tz', t').
- **Partners:** ALMG, and Guatemalan universities with K'iche' programmes, to verify. They are needed for modern vocabulary and native testing.
- **Keyboard:** Latin letters with the apostrophe, as for Yucatec.

**Owner, 13 Dec 2026: "Yucatec Maya".** Chosen. Recommendation recorded: It fits the Mexican languages already planned (Nahuatl, Purépecha), and its orthography uses Latin letters with the apostrophe for glottal stops (k', ch', ts'). The keyboard is then a Latin layout with an apostrophe key.

## Order and next steps

1. **Vietnamese:** best sources, Latin keyboard. Generalise `build-arabic-pack.py` into a new-language builder, then add the native Vietnamese edition and multi-syllable suggestions.
2. **Arabic:** direct pairs from OPUS, Latin readings, then the RTL keyboard (Android first, checked on the Pixel).
3. **Thai:** a segmenter (shared Python, Java and Swift, with vectors, like the Arabic clitics), the native edition, then the keyboard.
4. **Nahuatl:** Classical plus modern varieties from Wiktionary, and Siméon 1885 if the owner agrees to an OCR-parsing effort. Decide which variety the keyboard and labels use.
5. **Purépecha:** waits for partner data (owner decision 3), and does not hold up rc58 or iOS 60 (owner decision 5). Partners are listed below.

Each pack follows the Arabic pattern: pinned sources, a builder script, a test file in `release-android.ps1`, and nothing published until the owner's OK. All new packs and v10 (Hungarian, Latin) go out in one release.

## Leads checked but not used

- [Wiktionary Purépecha word list](https://en.wiktionary.org/wiki/Appendix:Pur%C3%A9pecha_word_list): small, CC BY-SA. Usable as a seed only.
- [Endangered Languages: Vocabulario del Idioma Purépecha](https://endangeredlanguages.com/resource/vocabulario-del-idioma-purepecha): no license stated.
- [Amoxcalli Nahuatl project](https://github.com/samvillasmith/amoxcalli-nahuatl-project): the README claims CC BY-SA 4.0, but GitHub finds no license file.
- [LDC Highland Puebla Nahuat (LDC2021S06)](https://catalog.ldc.upenn.edu/LDC2021S06): paid licence, not open.

## Second batch: seven more languages · 15 December 2026

**Owner, 15 Dec 2026:** "let's add the suggested languages" (Indonesian, Korean, Ukrainian, Bengali, Urdu, Quechua, Guaraní).

Sources were checked by size only on 15 Dec, with nothing downloaded. Downloads wait for the owner's OK.

| Language | Wiktionary (kaikki) | Frequency (FrequencyWords 2018) | Keyboard | On-device translation (ML Kit) | Outlook |
|---|---|---|---|---|---|
| Indonesian (id) | 10.7 MB | full, 4.1 MB | Latin QWERTY, nothing new | yes | **Complete is reachable.** Quickest. |
| Ukrainian (uk) | 36.0 MB | full, 5.6 MB | Cyrillic ЙЦУКЕН, Ukrainian rows (і ї є, ґ on г, apostrophe) | yes | **Complete is reachable.** |
| Korean (ko) | 21.6 MB | full, 10.9 MB | Hangul 2-beolsik: jamo composed into syllables as you type (shared Java/Swift/Python logic with vectors, like ThaiText) | yes | **Reachable with work** (the composer). |
| Bengali (bn) | 5.2 MB | full, 2.4 MB | Layered alphabet, the Devanagari pattern in Bengali script | yes | **Reachable with work.** |
| Urdu (ur) | 5.3 MB | full, 0.12 MB (small) | Arabic-script RTL keyboard with Urdu letters (ٹ ڈ ڑ ں ے ہ ھ گ ک چ پ ژ) | yes | **Partial ranking:** the frequency list is small; ranks are topped up from Wikipedia, as for Nahuatl. |
| Quechua (qu) | 2.0 MB | none | Latin with ñ and the apostrophe key (p' ch' k'), like Maya | no (cloud only) | **Partial**, like Yucatec Maya: a keyboard-first language with a small dictionary. |
| Guaraní (gn) | Paraguayan Guaraní 0.27 MB (+ Mbya 0.05 MB) | none | Latin with nasal vowels (ã ẽ ĩ õ ũ ỹ, g̃) and the puso (apostrophe key) | no (cloud only) | **Keyboard-first**, like K'iche'. |

**Order:** Indonesian and Ukrainian first (existing keyboards), then Korean (the composer), Bengali and Urdu (new scripts), then Quechua and Guaraní (small packs, keyboard-first). Each follows the same pattern as the first batch: pinned sources, a builder entry, a pack test in `release-android.ps1`, both keyboards with tests, the language lists and the cloud mapping. Nothing is published until the owner's OK.

**Release timing (owner to decide):** rc58 and iOS 60 were to be built once the planned languages landed. This batch is several days of work: either it holds rc58 and iOS 60, or they ship now with the first batch and these seven follow in the next release.

**Progress, 15 Dec 2026 (afternoon):** all seven have keyboards on both platforms and pack candidates (see [the handover](handover/entries/2026-12-15-1400-seven-languages.md)). Still to do: device checks, publishing the packs (owner), the gateway redeploy, and the release-timing decision.
