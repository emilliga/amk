# Arabic dictionary and keyboard: plan · 13 December 2026

The owner asked on 13 Dec 2026: "Let's start working also on the arabic dictionaries and keyboard". This updates the feasibility study [new-languages-feasibility-ar-el-la.md](new-languages-feasibility-ar-el-la.md) (28 Nov). Greek and Latin have shipped since; Arabic was left for last because it needs right-to-left (RTL) keyboard work.

## Sources (checked 13 Dec 2026)

| Source | Size | Use |
|---|---|---|
| English Wiktionary, Arabic entries (kaikki.org `kaikki.org-dictionary-Arabic.jsonl.gz`) | 72 MB compressed (868 MB raw) | Words, glosses, translation tables, forms and roots |
| FrequencyWords OpenSubtitles 2018 `ar_full.txt` | 42 MB | Vocabulary ranks. Mixed Modern Standard Arabic and dialect |
| OPUS alignments (the existing `opus/*-ar.dic.gz` route) | to fetch | Direct-pair ranking, as for the other packs |

There is no Arabic-edition Wiktionary extract, so Arabic→X pairs come from English glosses and other editions' tables. Coverage will be closer to Hungarian than to Russian.

## Phases, each with its check

1. **Spelling fold, version 3: done 13 Dec.**
   - Vowel marks are removed.
   - أ إ آ ٱ become ا, ؤ becomes و and ئ becomes ي.
   - ى becomes ي and ة becomes ه, and tatweel ـ is removed.
   - The fold is the same in the data build, Android and iOS. Check: 11 Arabic examples in `docs/fold-vectors.json`, run by FoldVectorsTest, direct_translation_test and AMKCoreTests.
2. **The ar pack: candidate built 13 Dec** with `scripts/build-arabic-pack.py`; sources pinned in `docs/new-language-sources-ar.json`.
   - Size: 14.0 MB compressed, 39 MB as a database.
   - Contents: 109,289 vocabulary words; 20,945 shared English senses plus 43,182 Arabic gloss senses; 73,500 terms; 57,403 form links; 10,497 origins.
   - `tests/arabic_pack_test.py` passes, and runs in `release-android.ps1`.
   - Lookups: شكرا → thanks / gracias, سلام → peace / paz, كتب → write / escribir.
   - Not yet in the pack: direct pairs (OPUS) and Latin readings.
   - Original phase text follows.
   **The ar pack (language-packs-v10 or v11):**
   - Contents: vocabulary from FrequencyWords, Wiktionary senses and terms, forms with their lemma, direct pairs to the 19 languages, and readings in Latin transliteration for search.
   - Gates: a `check-*-packs.py` like v9's.
   - Check: lookups for common words (كتاب، شكرا، مدرسة، يكتب) return their senses, and other packs are unchanged.
3. **Clitic lookup: done 13 Dec.**
   - The same rules run in `scripts/arabic_clitics.py`, `ArabicClitics.java` and `ArabicClitics.swift`. Lookups try them only for Arabic, after the exact word and its forms (DictionaryStore, OfflineDictionary, lookup_model).
   - Contract: `docs/arabic-clitic-vectors.json`, 17 examples. Checked by ArabicCliticsTest, AMKCoreTests and arabic_pack_test. The real-pack check covers phrases such as وبالكتاب, بيتنا, مدرستها, للبيت and والسلام.
   - Cheapest strip first. Costs in tenths: ال 5, لل 10, و and ف 12, ب ك ل and س 15, 10 per pronoun letter.
   - Original phase text follows.
   **Clitic lookup:**
   - The problem: ال، و، ف، ب، ل، ك and attached pronouns are written onto the word. وبالكتاب must reach كتاب.
   - The fix: an ordered strip list tried after the exact lookup fails, the same in lookup_model, DictionaryStore and OfflineDictionary.
   - Check: shared vectors file `docs/arabic-clitic-vectors.json`.
4. **RTL keyboard, Android first:**
   - Layout: the standard Arabic layout, the same as Gboard and iOS.
   - Script key: Arabic joins the alphabet cycle.
   - Shift: none at a sentence start, with Shift used as the second layer, as for Devanagari.
   - Punctuation and digits: Arabic comma ، and question mark ؟, and Arabic-Indic digits as an option.
   - Bidirectional text: correct direction in the suggestion bar, the meaning panels and the Owl, with mixed Arabic and Latin text.
   - Check: Pixel journeys with `scripts/amk_drive.py` (feature map `suggestions.md`): type كتاب, read the bar, and check the cursor and selection in a Keep note.
5. **iOS:** the same layout and bidirectional handling. XCTests run on Codemagic; the iPhone check is manual.
6. **Release:** pack release and app builds, both with the owner's OK.

## Decisions for the owner

- **Variety:** Modern Standard Arabic in the dictionary. The subtitle frequency list brings common Egyptian and Levantine forms into the ranking. Recommendation: keep them as suggestions, but put meanings first for Modern Standard Arabic.
- **Digits:** Western digits (0–9) by default, with Arabic-Indic (٠–٩) on long-press. Recommendation: Western by default, as Gboard does.
- **Order with the other new languages:** Thai, Vietnamese, Nahuatl and Purépecha (PWL answer of 12 Dec).
  - Vietnamese uses Latin script with stacked diacritics, so it is closest to the existing packs.
  - Thai needs word segmentation, because it has no spaces.
  - Nahuatl and Purépecha have little public data, so a survey comes first.
