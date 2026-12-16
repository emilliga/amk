# Language packs v10: the Latin pack enriched (candidate, not published)

- **Owner, 13 Dec 2026:** "Let's also enrich our latin dictionaries and etymologies".
- **Before (published la, v8 content):**
  - 28,075 Latin dictionary words in the vocabulary had no meaning.
  - Only 1,423 of the 5,000 most common words had senses of their own.
  - The reason: Latin terms came only from English translation tables.
- **Added** by `scripts/build-latin-enrichment.py`, from the pinned `kaikki/en-la.jsonl.gz`:
  - **English definitions:** 34,673 gloss senses, up to 3 per word, for the 27,659 vocabulary words that had neither a meaning nor a form link. Examples: admoveo "to move or bring up or forward", subolfacio "to detect, perceive".
  - **Origins:** 384 notes for vocabulary words that had none.
  - **Descendants:** 14,566 origin notes end with a "Descendants" line, listing AMK languages only, one word per language. The inherited word comes first; regional and dialectal forms are skipped, and a borrowing is used only when there is no inherited word. Examples:
    - aqua → Spanish agua, Italian acqua, Portuguese água
    - civitas → Spanish ciudad, Italian città, French cité, Portuguese cidade, English city
    - lupus → Spanish lobo, Italian lupo, French lupus, Portuguese lobo, English lupus
- **Unchanged:** vocabulary, forms, direct translations, readings and every existing sense and term.
- **Size:** 26,795,488 bytes compressed, against 21,980,355 published (+22%).
- **Check:** `tests/latin_enrichment_test.py` (in `release-android.ps1`).
- **Catalog:** in `docs/language-packs-v10-candidate.json`, with hu. Publishing needs the owner's OK; the owner said yes for v10 on 12 Dec, before la was added.
- **Owner, 13 Dec 2026:** "not yet, let's wait for the other new dictionaries". Hold v10. Publish it together with the new language packs: Arabic, then Thai, Vietnamese, Nahuatl and Purépecha.
