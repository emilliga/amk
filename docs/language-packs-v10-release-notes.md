Language packs v10: 18 new languages, an enriched Latin pack and a cleaner Hungarian pack.

- **New packs (version 1):** Arabic (ar), Thai (th), Vietnamese (vi), Swedish (sv), Norwegian Bokmål (nb), Danish (da), Icelandic (is), Catalan (ca), Nahuatl (nah), K'iche' (quc), Yucatec Maya (yua), Indonesian (id), Ukrainian (uk), Korean (ko), Bengali (bn), Urdu (ur), Quechua (qu) and Guaraní (gn).
  - Built from English Wiktionary (kaikki.org extracts) and, where available, FrequencyWords. Every source is pinned by SHA-256 in `docs/new-language-sources*.json`.
  - Licence: CC BY-SA 4.0 / GFDL (Wiktionary); CC BY-SA 4.0 (FrequencyWords).
- **Latin (la, version 10):** 34,673 English definitions for 27,659 words that had none, 384 more origins, and "Descendants" lines in 14,566 origin notes. Details: `docs/language-packs-v10-latin.md`.
- **Hungarian (hu, version 10):** 9,735 subtitle names and untranslated English words dropped from the vocabulary (for example *jarod*, *mr*, *the*). The dropped list is `docs/hu-subtitle-words-v10.txt`.
- **The other v10 packs (hi ru pl nl cs es en de fr it pt tr el sa):** served from this release as version 10, with the v10 changes recorded in the repository's release history.
- **Unchanged and still served from earlier releases:** zh-Hans, zh-Hant (v6), ja, ja-Hira, ja-Kana (v9).
- **Build:**
  - `scripts/build-v10-packs.py`, `scripts/build-latin-enrichment.py`, `scripts/build-arabic-pack.py` and `scripts/build-wiktionary-pack.py`.
  - The catalog and upload list come from `scripts/assemble-v10-release.py`, which hash-checks every file, compressed and decompressed, against the catalog.
  - The catalog is `docs/language-packs-v10-candidate.json`.
- **Checks:** `tests/language_packs_v10_test.py`, `latin_enrichment_test.py`, `arabic_pack_test.py`, `thai_pack_test.py`, `second_batch_pack_test.py` and the other pack tests in `release-android.ps1`.
- **Repair (15 Dec 2026, owner: "Yes, repair them"):** the 16 updated packs were replaced in this release the day they were published, before any app used them.
  - **What was wrong:** the origin enrichment had appended "Descendants:" lines and added notes without updating `origin_editions`. That left 46,081 origin notes with no Wiktionary edition.
  - **What changed:** each changed note now carries its old note's edition and position, and each added note is marked English edition.
  - **Script:** `scripts/repair-origin-editions.py`. `tests/language_packs_v10_test.py` checks that every note has an edition.
  - **Checks:** GitHub digests 34/34. All 16 replaced packs downloaded anonymously with the right SHA-256.
- **Owner:** "Upload v10" (15 Dec 2026), after "Publish it together with the new language packs" (13 Dec 2026).
