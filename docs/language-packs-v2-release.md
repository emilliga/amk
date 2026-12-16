# Language packs v2 release · 25 November 2026

[`language-packs-v2`](https://github.com/emilliga/amk-language-packs/releases/tag/language-packs-v2) is published in `emilliga/amk-language-packs`. The owner approved publishing on 25 November 2026.

## What changed

- **Assets:** 14, totalling 526,875,392 bytes (526.9 MB) compressed.
- **Rebuilt packs:** es, en, de, fr, it, hu, pt and tr are pack schema 2, with the new `direct_translations` table (see [dictionary evaluation](dictionary-evaluation.md)).
- **Unchanged packs:** zh-Hans, zh-Hant, ja, ja-Hira, ja-Kana and hi are the v1 files, byte for byte, re-uploaded under the new tag.
- **Catalog:** [`language-packs-v2-candidate.json`](language-packs-v2-candidate.json) pins every asset's SHA-256 and size, with its release URL and an API fallback URL.

## Installed apps are not affected

Android rc38 and iOS build 49 read only the catalog bundled in the app (`assets/language-packs.json`, loaded in `LanguagePacks.java` and `LanguagePacks.swift`). Neither fetches a remote catalog, and both accept only schema 1.

- **v1 is unchanged:** `language-packs-v1` and its 14 assets are untouched, and it keeps the "Latest" label.
- **`assets/language-packs.json` stays at v1 on main.** The clients on main still reject schema 2. Switch the catalog in the same change that merges the schema-2 clients:
  - Android: `claude/compassionate-mccarthy-af55fe`
  - iOS: `claude/sleepy-goldwasser-38cea1`
  - The switch is a copy of the candidate catalog.

## Verification

- **Before upload:** every staged file matched the catalog's compressed SHA-256 and size.
- **After upload:** each asset was downloaded without signing in, through both its release URL and its API fallback.
  - All 28 downloads matched the compressed SHA-256 and size.
  - The release-URL downloads were also decompressed, and each matched the database SHA-256 and size. Result: 28/28 verified.
- **Checks:**
  - `scripts/guardrails.ps1` passes. Its G4 check covers the v1 catalog, and the same pinning rules pass on the v2 catalog.
  - The dictionary tests pass.

| Pack | Schema | Compressed bytes | Compressed SHA-256 | API asset id |
|---|---|---|---|---|
| zh-Hans | 1 | 27,688,063 | `ec2b53bfd4e865be690ad567e9bcab927e8a55c8824df3744601792bdd52f3ba` | 791935654 |
| zh-Hant | 1 | 27,759,856 | `6c9b309e77e1d71073e47bbfef710e0ade2de68309556496235daedd8b7b2c00` | 791935678 |
| ja | 1 | 54,052,067 | `c6f21727c5d38e468c6d9cc65466cf1e517328faa84831c1f0a4cc3627269372` | 791934585 |
| ja-Hira | 1 | 45,895,675 | `fcc014cbc5317cd034f9380b441626ec9b9fe24b0de34117af9e3d93b18e7278` | 791934372 |
| ja-Kana | 1 | 45,930,930 | `481622423574538c1425b8430fc0af20576d4ba1760644dae0c0b36fa6d2c6a0` | 791934501 |
| hi | 1 | 8,573,852 | `fcf42681d51abc6487e49b3c7c3ba20fde1237f9bce5a75f090068bfb2397e42` | 791933418 |
| es | 2 | 37,595,275 | `82a723d8088967eefd5b6367cf3d91cd70f07d25ec4dd1743f8b91c7801fd363` | 791933419 |
| en | 2 | 104,076,558 | `08c11ec8d5d4aa0da71170a4df57eb9cd01c823d1fb9f59d29b93a99a4555bd1` | 791933422 |
| de | 2 | 41,119,380 | `fe4a196447a6d19d5a765160fac08582da82621b36f1291171d37bbb75da3b7d` | 791933412 |
| fr | 2 | 37,909,905 | `87647b4d252c5aacd361d4bd37ec01fc140702dd53b0eb866aed674791987c74` | 791933414 |
| it | 2 | 34,639,844 | `5330f728a1576bf757eccb19ed45f8af7e85c52e6305e025a2e1b7aefb35171e` | 791933914 |
| hu | 2 | 19,217,789 | `1909f5beb251145c3ee3e39e7d6e61d3658b9e279ecae85a69d80e46a5a681e7` | 791933680 |
| pt | 2 | 28,174,157 | `0ff07fc8c147042765e7fd4c3b6cd3f2c3b4a96e8546d2fdff1e01f5740ec609` | 791934890 |
| tr | 2 | 14,242,041 | `d3e738a90e26b9d0c8a9932cad5cb62aaff860fce61089796ae215a38138db5f` | 791935384 |
