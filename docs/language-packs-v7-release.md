# Language packs v7 release · 1 December 2026

[`language-packs-v7`](https://github.com/emilliga/amk-language-packs/releases/tag/language-packs-v7) is published in `emilliga/amk-language-packs`.

## Approval

The owner approved it in this session on 1 December 2026 ("Yes, publish v7"). The planning session had relayed the same decision: "Push it as it is", with the current sizes and no trimming.

## What changed

- **Assets:** 14 word packs (en, es, de, fr, it, hu, pt, tr, ru, pl, nl, cs, el, la), 602,638,641 bytes compressed.
- **Contents:** sourced etymology enrichment. See [the candidate report](etymology-v7-candidate.md).
  - Origin notes from English Wiktionary and 11 native Wiktionary editions.
  - The new tables `origin_editions` and `name_origins`.
  - "Etymology tree" residue stripped.
  - "Translations" heading senses relabelled.
  - Never-target paragraphs removed from origin notes.
- **Unchanged:** vocabulary, terms, inflections and direct translations keep the same rows.
- **Packs left on v6:** zh-Hans, zh-Hant, ja, ja-Hira, ja-Kana and hi, with the same files and URLs.
- **Catalog:** `assets/language-packs.json` has the v7 entries (from [`language-packs-v7-candidate.json`](language-packs-v7-candidate.json)), with release and API fallback URLs.
- **Bundled data, rebuilt:**
  - `assets/bundled-dictionary.json` (iOS) is built from the v7 packs. Its origin notes stay English-edition only (`origin_editions.edition='en'`), to keep the bundle within its 9 MB budget: 7.85 MB.
  - `assets/common-dictionary.amkdict` and `common-dictionary.json` (Android) are rebuilt from the pinned lexicon and the v6 direct table (H, SHA-256 `0ef92adc…`), with the same cleanup: 728 heading senses and 51 direct rows were relabelled, and 99 tree texts were stripped.
  - Both bundles have 0 tree texts, 0 "Translations" senses and 0 never-target origins.

## Earlier releases are unchanged

`language-packs-v1` keeps the "Latest" label. The v1 to v6 assets are untouched.

## Verification

- **Before upload:** the 14 staged files were re-hashed and decompressed. Each matched the candidate catalog's compressed and database SHA-256 and sizes (14/14).
- **After upload:**
  - The GitHub-side `digest` and size of all 14 assets match the catalog (14/14).
  - Each asset was downloaded without signing in, through both its release URL and its API fallback URL (28/28). Each download was checked against the compressed SHA-256 and size.
  - The release-URL downloads were also decompressed and checked against the database SHA-256 and size.
- **Checks:**
  - `scripts/check-etymology-packs.py`: every gate at 0 in all 14 packs.
  - `language_packs_v2_test.py` on the v7 build: 10/10.
  - Spot checks: 280/280 found in source.
  - Python suites, including `etymology_enrichment_test.py`, `origin_order_test.py`, `ios_dictionary_fallback_test.py`, `common_dictionary_test.py` and `shared_dictionary_test.py`.
  - Guardrails.
  - `scripts/build.ps1`.

| Pack | Compressed bytes | Compressed SHA-256 | API asset id | Change vs v6 |
|---|---|---|---|---|
| ru | 48,101,095 | `ab6e7a46ed7c12bfd696b4c24b4ced96f76847cdf41d2a85840777c11c3247d3` | 817510553 | +31.3% |
| pl | 40,956,697 | `f820b952fa1b0a302d3f35f8b57e6b0eadbd8da7a9ff67f1fd3fac165717b02e` | 817509815 | +0.2% |
| nl | 36,757,432 | `12678e33549e1e1a0333df8cfb63cbfe85b786a3e37993ace1bdb999b12d5d17` | 817509494 | +21.4% |
| cs | 24,513,511 | `e85b4b8d274201eb064dd6d4762d598b3ddf86c62508bd1e45917fac425f049f` | 817505750 | +2.2% |
| es | 45,962,876 | `28dd66e1a6801ce479ef324fedc541ed76780fef3bce5c4618ab84172910aada` | 817507584 | +6.5% |
| en | 125,247,234 | `248347248b7b2901327172c64941403318caa141a2aab423815c6dd84af68f83` | 817506846 | +9.0% |
| de | 57,691,837 | `a6839a1b2d312779b80c2b27c75e49ea06fbe835241a60720d360e311561b2c7` | 817506164 | +18.0% |
| fr | 56,142,934 | `4740ed2607ad56bef079bbfa2c078e83cf4a038350281311a084a0797c56bced` | 817507973 | +23.8% |
| it | 45,298,797 | `920008df4a207d27983650fd00f6e668d9345bec981dffaf43cdbcb746a38531` | 817508865 | +14.2% |
| hu | 22,995,266 | `6dcbafe106cbf2991f92ebf5e80ffdf12e040bd5cdcd5b82726bd9ed56b5b7c0` | 817508502 | +3.9% |
| pt | 33,575,262 | `53c56f02483a0d4d163f9a56f86e1d1c0e0356d468cd1673b6d67d4fce42ea89` | 817510160 | +5.7% |
| tr | 17,523,838 | `2ec3473b1c53f00feaaf9e01db1034fb01c39b3132f5a657a9604885de8770f3` | 817511036 | +6.5% |
| el | 26,105,221 | `2372e4b3f273d4354bba01f8b81415ea93c08c560cc33bc4bc661cf83734b160` | 817506615 | +16.7% |
| la | 21,766,641 | `cb3ed4e63c3d3c666f5e3b57754fe167922e2c591a5e3d858115ee07dcf293d6` | 817509230 | +0.0% |
