# Contracts between areas

A contract is any format one area produces and another reads: a pack table, a normalisation rule, a word list, a request shape.

**The rule:** every contract has one written definition and one shared test file that **both sides** run. Prose alone isn't enough. In v7, the origin-editions reader expected a 64-digit `text_sha` while the pack builder wrote a 16-digit `text_hash`. Both sides' own tests passed, and only a manual grep before merging caught it.

| Contract | Definition | Producer | Consumers | Shared test both sides run |
| --- | --- | --- | --- | --- |
| Word folding (fold v2: accents, Greek, final ς) | [fold-rules.md](../fold-rules.md) | Pack builds (P4, Python) | Android, iOS (P6) | [fold-vectors.json](../fold-vectors.json): `FoldVectorsTest.java`, `AMKCoreTests.swift`, `direct_translation_test.py` |
| Kana reading search (v8: katakana and half-width → hiragana) | [fold-rules.md](../fold-rules.md), "Kana reading search" | Pack builds (P4) | Android, iOS Japanese input (P6) | `kana_search` in fold-vectors.json (arrives with v8): `v8_languages_test.py`, `JapaneseInputTest.java`, `japanese_mirror_test.py` |
| Origin tables (`origin_editions.text_hash` = the first 16 hex digits of SHA-256, `position`; `name_origins`) | `scripts/patch-etymology-packs.py` SCHEMA | Pack builds (P4) | Android, iOS origins (P6) | `origin_tables_test.py`, `OriginEditionsTest.java`, `AMKCoreTests.swift` |
| Spelling before fold (v9: when the typed spelling is itself a form or a direct source, only its lemmas and rows; hu utálunk → utál, utalunk → utal, never each other's translations) | [form-lemma-order-vectors.json](../form-lemma-order-vectors.json) `doc` | Pack builds and `lookup_model.form_lemmas` / `spelling_rows` (P4) | Android `DictionaryStore` direct lookup and fallback, iOS `OfflineDictionary` (P6) | form-lemma-order-vectors.json: `form_lemma_order_test.py`; Android and iOS tests to read the same file |
| Word erase (rc45 undo arrow: word by word once the undo steps are used up) | [word-erase-vectors.json](../word-erase-vectors.json) `doc` | Android `WordErase.java` (P6) | iOS `WordErase.swift` (P6 mirror) | word-erase-vectors.json: `Rc45FeedbackTest.java`, `AMKCoreTests.swift` `testWordEraseVectors` |
| Pack catalog (`assets/language-packs.json`, schema 2: URLs, digests, sizes, `reading_rank`) | `language_packs_v2_test.py` | P4 release | Android, iOS downloaders | `language_packs_v2_test.py`, `PackDownloadTest.java`, `LanguagePackInputTest.java` |
| Never-target slur list | [sensitive-terms.json](../sensitive-terms.json) | — | Pack builds, `SensitiveTerms.java` / `.swift` | `SensitiveTermsTest.java`, `guardrails_test.py`, `language_packs_v2_test.py` |
| Gateway language set and routes | `services/phrase-translation/server.mjs` `languages` | Gateway (P2 / coordinator) | `TranslationLanguages.java` CLOUD, iOS mirror | `server.test.mjs` (the route count is derived from the list) |

## Adding or changing a contract

1. **The producer writes the definition and the test cases first** (a vectors or fixture file), in the same commit as the code.
2. **The brief to the consumer pastes the definition and names the test file.** The consumer's tests must read that same file, not a copy.
3. **Before merging either side, the coordinator checks** that both branches run the shared test against the same file version.
4. **A format change bumps a version field** (like `fold_version`), and the consumers handle both versions until the old packs are gone.
