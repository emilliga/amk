# Licensing

AMK combines its own code with open data. Each part keeps the licence below.

| What | Where | Licence |
|---|---|---|
| AMK source code: Android, iOS, the translation gateway, scripts and tests | `src/`, `android/`, `ios/`, `services/`, `scripts/`, `tests/`, build files | [Apache License 2.0](LICENSE) |
| Keyboard layouts (key rows, long-press variants, shift layers) | defined in the source code | Apache License 2.0; the owner also offers them under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) for keyboard collections such as CLDR and Keyman |
| Documentation | `docs/`, `README*.md` | [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) |
| Language packs and bundled dictionaries built from Wiktionary and other open data | `assets/bundled-dictionary*.json`, `assets/*origins*`, the `amk-language-packs` releases | [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/), plus each source's own terms |
| Synonym data from open wordnets and OpenThesaurus | `android-details-v2` release | per source, listed in [assets/licenses/SYNONYM-SOURCES.txt](assets/licenses/SYNONYM-SOURCES.txt); the combined pack is CC BY-SA 4.0 |
| Third-party components (fonts, Unicode data, jieba, FreeDict and others) | `assets/licenses/` | the licence file next to each |

**Names and logos.** "AMK", "Adaptive Multilingual Keyboard", the Eye of Horus and Owl icons and the store listings are not covered by these licences (Apache 2.0, section 6). Forks must use their own name and icon.

**Changing licences.** Code before 16 December 2026 was published privately under CC BY 4.0. On that date the copyright holder relicensed the source code under Apache 2.0 so that it can be published as free and open-source software.
