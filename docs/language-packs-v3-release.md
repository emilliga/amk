# Language packs v3 release · 26 November 2026

[`language-packs-v3`](https://github.com/emilliga/amk-language-packs/releases/tag/language-packs-v3) is published in `emilliga/amk-language-packs`. The owner approved publishing on 26 November 2026 ("Yes, merge and publish", confirmed again in this session before upload).

## What changed

- **Assets:** 14, totalling 531,953,933 bytes (532.0 MB) compressed.
- **Rebuilt packs:** es, en, de, fr, it, hu, pt and tr are still pack schema 2. Their `direct_translations` tables add 230,277 shared-sense bridge rows (source code `B`), which fill direct-pair gaps. See [P4 in the dictionary evaluation](dictionary-evaluation.md#p4-direct-coverage-language-packs-v3-candidate-26-november-2026).
- **Unchanged packs:** zh-Hans, zh-Hant, ja, ja-Hira, ja-Kana and hi are the v1 files, byte for byte.
- **Catalog:** `assets/language-packs.json` is now this release's catalog (a copy of [`language-packs-v3-candidate.json`](language-packs-v3-candidate.json)), with release and API fallback URLs.
- **Bundled data:** `assets/common-dictionary.amkdict`, `assets/common-dictionary.json` and `assets/bundled-dictionary.json` are rebuilt from the v3 packs.
- **Size:** +1.6% vs v2 and +25.4% vs v1 for the eight word packs. The owner approved this.

## Earlier releases are unchanged

`language-packs-v1` keeps the "Latest" label, and `language-packs-v1` and `language-packs-v2` assets are untouched. The schema and the client code are unchanged from v2, so installed schema-2 apps read v3 packs without changes. An app picks up v3 when it ships with this catalog.

## Verification

- **Before upload:** the 14 staged files were re-hashed, and each matched the candidate catalog's compressed SHA-256 and size. This guards against single-bit flips on this laptop.
- **After upload:** each asset was downloaded without signing in, through both its release URL and its API fallback URL.
  - All 28 downloads matched the compressed SHA-256 and size.
  - The release-URL downloads were also decompressed, and each matched the database SHA-256 and size. Result: **28/28 verified**.
- **Checks:** `scripts/guardrails.ps1`, the dictionary tests and `scripts/build.ps1`, recorded in the handover.

| Pack | Schema | Compressed bytes | Compressed SHA-256 | API asset id | Change |
|---|---|---|---|---|---|
| zh-Hans | 1 | 27,688,063 | `ec2b53bfd4e865be690ad567e9bcab927e8a55c8824df3744601792bdd52f3ba` | 797063424 | unchanged from v2 |
| zh-Hant | 1 | 27,759,856 | `6c9b309e77e1d71073e47bbfef710e0ade2de68309556496235daedd8b7b2c00` | 797063771 | unchanged from v2 |
| ja | 1 | 54,052,067 | `c6f21727c5d38e468c6d9cc65466cf1e517328faa84831c1f0a4cc3627269372` | 797062449 | unchanged from v2 |
| ja-Hira | 1 | 45,895,675 | `fcc014cbc5317cd034f9380b441626ec9b9fe24b0de34117af9e3d93b18e7278` | 797061603 | unchanged from v2 |
| ja-Kana | 1 | 45,930,930 | `481622423574538c1425b8430fc0af20576d4ba1760644dae0c0b36fa6d2c6a0` | 797062436 | unchanged from v2 |
| hi | 1 | 8,573,852 | `fcf42681d51abc6487e49b3c7c3ba20fde1237f9bce5a75f090068bfb2397e42` | 797059926 | unchanged from v2 |
| es | 2 | 38,502,226 | `a074b2bfc975e01a771e1ebe3ca461c4a9b7b4f539cd13931a8c4ba5ad9a2d99` | 797059916 | +2.4% vs v2 |
| en | 2 | 104,160,750 | `cadb1a2f0cfc55883781676720c68f7b03d1ec0dc483dda2d4beb3ba354885de` | 797059915 | +0.1% vs v2 |
| de | 2 | 41,671,731 | `9e7d98491492a82ab8bc800b348f3b7c04843ba9ce41166093b5688470d58318` | 797059914 | +1.3% vs v2 |
| fr | 2 | 38,452,565 | `5b98ee7246dcfa50399e7364418b0f92949403983a75b03d250889b1929ad8f8` | 797059913 | +1.4% vs v2 |
| it | 2 | 35,410,681 | `8217df41cda0fd4ac666dd35366554fb067fdb26e42d0ff701724096fb3e8a2a` | 797060990 | +2.2% vs v2 |
| hu | 2 | 20,164,621 | `bdbb0e96ea69cfeeb9a760882e1e6264759d1a8d1a0983e75f048c9927416136` | 797060492 | +4.9% vs v2 |
| pt | 2 | 29,033,400 | `9a02eca96d7afdea1c5ad5d39f1c2a47a6d80f1132a2570f21f5fd8ba61f5ec8` | 797062668 | +3.0% vs v2 |
| tr | 2 | 14,657,516 | `30203ff08ff5f2eea34cc66ba73bc57f39a5b686216c35430b6411ff188da894` | 797062773 | +2.9% vs v2 |
