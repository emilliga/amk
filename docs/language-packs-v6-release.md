# Language packs v6 release · 1 December 2026

[`language-packs-v6`](https://github.com/emilliga/amk-language-packs/releases/tag/language-packs-v6) is published in `emilliga/amk-language-packs`. The owner approved it on 1 December 2026 ("Yes, block then publish", relayed by the planning session, then confirmed in this session: "Yes, publish v6"). v5 was never published; its content is part of v6.

## What changed

- **Assets:** 20, totalling 748,657,550 bytes (748.7 MB) compressed.
- **New packs:** el (Greek) and la (Latin), pack schema 2, with direct translations to and from all fourteen word-pack languages.
- **Rebuilt word packs:** the twelve existing word packs carry the v5 and v6 fixes.
  - Rare spelling variants no longer answer for common words.
  - Offensive regional senses of ordinary forms are removed.
  - A form's rare sense no longer hides its lemma's common meaning: barata → cheap, zorra → fox, bonne → good.
- **Slur block:** no word reaches the English slur "nigger" (or "nigga", "niggerboy") except the same word quoted. This is the reviewed `never_target` list in `docs/sensitive-terms.json`, and it removed 13 rows. See [the dictionary evaluation](dictionary-evaluation.md#v6-common-meanings-first-greek-and-latin-language-packs-v6-candidate-30-november-2026).
- **Chinese:** zh-Hans and zh-Hant keep their CC-CEDICT content, with readings ranked by frequency (`"reading_rank": "frequency"`).
- **Unchanged packs:** ja, ja-Hira, ja-Kana and hi are the v1 files, byte for byte.
- **Catalog:** `assets/language-packs.json` is now this release's catalog (a copy of [`language-packs-v6-candidate.json`](language-packs-v6-candidate.json)), with release and API fallback URLs.
- **Bundled data:** `assets/common-dictionary.amkdict`, `common-dictionary.json` and `bundled-dictionary.json` are rebuilt from the v6 direct table and packs.

## Earlier releases are unchanged

`language-packs-v1` keeps the "Latest" label. The v1 to v4 assets are untouched.

## Verification

- **Before upload:** the 20 staged files were re-hashed and decompressed. Each matched the candidate catalog's compressed and database SHA-256 and sizes.
- **After upload:**
  - The GitHub-side `digest` of all 20 assets matches the catalog's compressed SHA-256 (20/20).
  - Each asset was downloaded without signing in, through both its release URL and its API fallback URL. Each download was checked against the compressed SHA-256 and size. The release-URL downloads were also decompressed and checked against the database SHA-256 and size. Result: **40/40 verified**, with no retries.
- **Build:** the direct table and packs were rebuilt with every input re-hashed before each stage, because this laptop has flipped bit 0x10 before. Only the 7 packs with a blocked row changed (ru, pl, nl, cs, fr, it, el); the other 13 are byte-identical to the evaluated build.
- **Checks:**
  - `language_packs_v2_test.py`: 10/10, including the new never-target test.
  - `chinese_frequency_test.py`, `direct_translation_test.py` (51), `shared_dictionary_test.py`, `common_dictionary_test.py`, `ios_dictionary_fallback_test.py` and the translation quality and contamination tests.
  - `scripts/guardrails.ps1`.
  - `scripts/build.ps1` (exit 0, all regression suites; 40/40 APK assets verified).

| Pack | Schema | Compressed bytes | Compressed SHA-256 | API asset id | Change |
|---|---|---|---|---|---|
| zh-Hans | 1 | 27,921,876 | `709670f5b25154c969fee419470c3c9f49fa33c540ef8c274a6c7b8f4e97e0a0` | 816297045 | +0.8% vs v4 |
| zh-Hant | 1 | 28,022,289 | `4966d9556720a0aa12a8a77b039a037553e1592c5597505fc2c78b165b7adb14` | 816297075 | +0.9% vs v4 |
| ja | 1 | 54,052,067 | `c6f21727c5d38e468c6d9cc65466cf1e517328faa84831c1f0a4cc3627269372` | 816295723 | unchanged from v1 |
| ja-Hira | 1 | 45,895,675 | `fcc014cbc5317cd034f9380b441626ec9b9fe24b0de34117af9e3d93b18e7278` | 816295334 | unchanged from v1 |
| ja-Kana | 1 | 45,930,930 | `481622423574538c1425b8430fc0af20576d4ba1760644dae0c0b36fa6d2c6a0` | 816295407 | unchanged from v1 |
| hi | 1 | 8,573,852 | `fcf42681d51abc6487e49b3c7c3ba20fde1237f9bce5a75f090068bfb2397e42` | 816294769 | unchanged from v1 |
| ru | 2 | 36,626,324 | `989a55912df067426c36e972a9a6aa0576d9d5dd5b4c45399b3c43929ce876b5` | 816296790 | +2.4% vs v4 |
| pl | 2 | 40,866,630 | `ba0a38c49707415d57f77045838a667e7189f76dbf72827fdd7cb4dea11055b0` | 816296190 | +2.7% vs v4 |
| nl | 2 | 30,285,631 | `6c2d2e4e66321bb0cff5913ac7dbc07fd68c93825fff1e782b2bf5ae95fca31d` | 816296156 | +2.6% vs v4 |
| cs | 2 | 23,973,249 | `2341b06e0a8f0f6aff860cbbb8836f79768e7b4dad835847770cec01a1f8b89f` | 816294104 | +2.3% vs v4 |
| es | 2 | 43,174,946 | `7f85ca9cd2cc72ef49c40a3fa1183331407d8b5235aafa3875f35c08ef184fe0` | 816294112 | +1.8% vs v4 |
| en | 2 | 114,931,693 | `4208951af84aef0e69730f5e6a72d95e4163e25b181ca0a8281a323a101cfc11` | 816294119 | +2.5% vs v4 |
| de | 2 | 48,894,670 | `b1a92cd042e2ebbb752e788e1dfcc7a8680a1a4d18e4019d6a7ae9f3a75adfec` | 816294109 | +2.6% vs v4 |
| fr | 2 | 45,335,285 | `da5452c31ff11c379b73b99832e112ceb9bca5c78f47e038ddfc062369aee722` | 816294749 | +4.2% vs v4 |
| it | 2 | 39,675,507 | `676dc54146d0fa8ef7f468a6a713ee42bf932fbd8241057894c07c1811ec782c` | 816295269 | +2.5% vs v4 |
| hu | 2 | 22,137,775 | `f81b65a028a74673f6e65616d33348644b3f9ced1a04f5e87c3bb57439c6776a` | 816294920 | +1.4% vs v4 |
| pt | 2 | 31,757,460 | `e7db29b1aa2a8cbe127c9ae6b60166b81650813ce582d2e831ad817fb04958f0` | 816296316 | +1.9% vs v4 |
| tr | 2 | 16,460,504 | `8eb0ef53df492ae7519d4456a35dcb5dbc994351ab96251470456ed491392745` | 816296800 | +2.2% vs v4 |
| el | 2 | 22,379,113 | `47a785773537bafba4a6606fe42ce2345c3a91a02b7a0f7720d63403a7cfa561` | 816294101 | new |
| la | 2 | 21,762,074 | `875b0c1b89fa194cdb178b425a75aa051813de6dd211351d6bd388d1c22978ed` | 816295918 | new |
