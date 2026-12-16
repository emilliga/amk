# Language packs v4 release · 27 November 2026

[`language-packs-v4`](https://github.com/emilliga/amk-language-packs/releases/tag/language-packs-v4) is published in `emilliga/amk-language-packs`. The owner approved publishing on 27 November 2026 ("Yes, publish v4"), after seeing the phase-2 results and the 532 → 692 MB catalog size; the planning session relayed the approval.

## What changed

- **Assets:** 18, totalling 691,852,938 bytes (691.9 MB) compressed.
- **New packs:** ru, pl, nl and cs, pack schema 2: vocabulary and frequency, senses, etymologies, inflections and direct translations to and from all twelve word-pack languages. See [P4 phase 2 in the dictionary evaluation](dictionary-evaluation.md#p4-phase-2-russian-polish-dutch-and-czech-as-pack-languages-language-packs-v4-candidate-27-november-2026).
- **Rebuilt packs:** es, en, de, fr, it, hu, pt and tr gain ru, pl, nl and cs targets (+9.8% compressed overall). No existing direction lost P@1.
- **Unchanged packs:** zh-Hans, zh-Hant, ja, ja-Hira, ja-Kana and hi are the v1 files, byte for byte.
- **Catalog:** `assets/language-packs.json` is now this release's catalog (a copy of [`language-packs-v4-candidate.json`](language-packs-v4-candidate.json)), with release and API fallback URLs.
- **Bundled data:** `assets/common-dictionary.amkdict`, `assets/common-dictionary.json` and `assets/bundled-dictionary.json` are rebuilt from the v4 direct table and packs. They keep the eight keyboard languages as sources and targets; the ru/pl/nl/cs keyboard side is P6, and those languages come from the packs.

## Earlier releases are unchanged

`language-packs-v1` keeps the "Latest" label, and the v1, v2 and v3 assets are untouched. The schema and client code are unchanged, so schema-2 apps read v4 packs as they are. An app picks up v4 when it ships with this catalog. Offering ru, pl, nl and cs as keyboard languages is P6.

## Verification

- **Before upload:** the 18 staged files were re-hashed, and each matched the candidate catalog's compressed SHA-256 and size. The six script packs were downloaded from v3 and checked the same way.
- **After upload:** each asset was downloaded without signing in, through both its release URL and its API fallback URL. Every download was checked against the compressed SHA-256 and size, and the release-URL downloads were also decompressed and checked against the database SHA-256 and size. Result: **36/36 verified**.
- **This laptop corrupts data in memory:** during the release, a cached lexicon copy had a single-bit flip (bit 0x10, as before), one hash came out wrong in memory, a local copy of `ru.sqlite.gz` changed on disk after staging, and the first `en.sqlite.gz` upload was corrupt inside (one flipped bit from compression). That asset was recompressed, re-verified and replaced before the catalog switch; the table shows the replacement. These are recorded in the handover. Each failure was caught by a hash or checksum and retried, and a random fault cannot make a wrong file match its SHA-256.
- **Checks:** `scripts/guardrails.ps1`, the dictionary tests and `scripts/build.ps1`, recorded in the handover.

| Pack | Schema | Compressed bytes | Compressed SHA-256 | API asset id | Change |
|---|---|---|---|---|---|
| zh-Hans | 1 | 27,688,063 | `ec2b53bfd4e865be690ad567e9bcab927e8a55c8824df3744601792bdd52f3ba` | 800588422 | unchanged from v1 |
| zh-Hant | 1 | 27,759,856 | `6c9b309e77e1d71073e47bbfef710e0ade2de68309556496235daedd8b7b2c00` | 800588431 | unchanged from v1 |
| ja | 1 | 54,052,067 | `c6f21727c5d38e468c6d9cc65466cf1e517328faa84831c1f0a4cc3627269372` | 800586979 | unchanged from v1 |
| ja-Hira | 1 | 45,895,675 | `fcc014cbc5317cd034f9380b441626ec9b9fe24b0de34117af9e3d93b18e7278` | 800586818 | unchanged from v1 |
| ja-Kana | 1 | 45,930,930 | `481622423574538c1425b8430fc0af20576d4ba1760644dae0c0b36fa6d2c6a0` | 800586843 | unchanged from v1 |
| hi | 1 | 8,573,852 | `fcf42681d51abc6487e49b3c7c3ba20fde1237f9bce5a75f090068bfb2397e42` | 800586258 | unchanged from v1 |
| es | 2 | 42,419,311 | `645bdce66fa28c7b6bfb3b5161603bfb0f1a3adb2f724d98ce76f4d4b2aa9faf` | 800585571 | +10.2% vs v3 |
| en | 2 | 112,107,008 | `9906960b42726d84078e0322ecc8950a47d6f8d372329f5664ff49e23966ee91` | 800617155 | +7.6% vs v3 |
| de | 2 | 47,645,638 | `dcd9950f347692d68b10fd52fd95e430d82e9cc65c4ec3072f85cbe6ecaf1b70` | 800585575 | +14.3% vs v3 |
| fr | 2 | 43,501,633 | `53b7904a193a7a430ae3105fae814f59b777ae07087ccb90f35384cd43da6bd0` | 800585572 | +13.1% vs v3 |
| it | 2 | 38,698,802 | `0c7cf0e2b2948f2d5d59f92f10b2bb499727a1fe79d4c156728c6fc2eef16ae3` | 800586707 | +9.3% vs v3 |
| hu | 2 | 21,834,913 | `c78fa02d36df633baacbf7d16eec55646bc1a7f5dec501a0b49e860612bfb070` | 800586404 | +8.3% vs v3 |
| pt | 2 | 31,173,700 | `0ca814365f9b96d94653714f831eb4b1ecdb0cefa900d6605fa5957df4f5e474` | 800587803 | +7.4% vs v3 |
| tr | 2 | 16,098,764 | `14dc18ca595a4b2ae80da50ab91a9135a26bc617e6c33ffe3d84091aea04d6df` | 800588062 | +9.8% vs v3 |
| ru | 2 | 35,754,038 | `efb415d73e23a5f205f781e1758f9f6be3dd2a0a39c87dbcc3cb8d9103a5e653` | 800588044 | new |
| pl | 2 | 39,777,553 | `e41cecb72e6745db4a911ac7ee6e6d042e5e1e01797252e7a44feb5d69ea1456` | 800587763 | new |
| nl | 2 | 29,504,685 | `3491be01bfd9da5222f9ee4e0b74ba3a2ebb11021f88ca35a85eebd7da5ac9bc` | 800587481 | new |
| cs | 2 | 23,436,450 | `37ab5891a08e90ba5a6d410f6cc50ec0b5d66c4821f4ffe741591e3b1c4469b3` | 800585586 | new |
