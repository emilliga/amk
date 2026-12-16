# Feasibility: Arabic, Greek and Latin as pack languages · 28 November 2026

An estimate only; nothing is built. Chinese is already offered as the zh-Hans and zh-Hant script packs (schema 1, CC-CEDICT). Those translate through English only. Giving Chinese direct pairs would be separate work: a native zh Wiktionary extract exists.

## Sources available

Source figures were read on 28 November 2026. The sense counts come from the English-Wiktionary extract index (kaikki.org, dump of 1 October 2026); the native-edition extracts from kaikki.org/dictionary/rawdata.html. For comparison:

| Language | English-edition senses | Native-edition extract (gz) | Frequency list (OpenSubtitles 2018) | FreeDict |
|---|---|---|---|---|
| Greek (el) | 113,000 | **110 MB** | yes | ell-eng, and 20+ other ell pairs |
| Arabic (ar) | 257,000 | **none** | yes | ara-eng, eng-ara (2017) |
| Latin (la) | 1,010,000 | **none** | **none** | lat-eng, lat-deu, eng-lat |
| Czech (cs, for comparison) | 86,000 | 38 MB | yes | |
| Turkish (tr, for comparison) | 61,000 | 44 MB | yes | |
| Hungarian (hu, for comparison) | 91,000 | none | yes | |

## Per language

### Greek: the easiest

- **Data quality:** expected to match Russian and Polish.
  - The native edition is large (110 MB compressed, more than Czech and Turkish together), so it gives direct edges and sense labels.
  - There are subtitle frequencies and OPUS alignments.
  - FreeDict ell-eng can be held out as an independent reference.
- **Pack size:** about 30–40 MB compressed.
- **Keyboard:**
  - A Greek layout.
  - Tonos and dialytika on long-press.
  - Final sigma ς at word end.
  - Uppercase drops the tonos.
  - The fold must treat accented and plain vowels as the same, and σ and ς as the same. Today the fold keeps marks outside Latin script, so this needs the same change in `direct_edges.fold`, `LanguageEngine.fold` and the Swift `AMKCore.fold`, limited to Greek.
- **Effort:**
  - Data: about 1–1.5 days, mostly unattended build and evaluation, like P4 phase 2.
  - App: about 1–2 days for the layout and fold, plus a device check.
- **Ancient Greek:** a separate language (92,000 senses, polytonic). If the owner means classical Greek, it is closer to Latin than to modern Greek.

### Latin: good words, no frequency data

- **Data quality:**
  - Words are excellent: English Wiktionary has very large Latin coverage, with full inflection tables.
  - There is no subtitle corpus, so there is neither a frequency list nor OPUS ranking evidence. Frequency would need a new pinned source, for example Latin Wikipedia or a classical corpus, with its licence checked.
  - FreeDict lat-eng can be held out.
  - Translations will reflect classical and church senses. That suits study, not conversation.
- **Pack size:** about 40–70 MB compressed if all inflected forms are kept. The 1.01 million senses are mostly form entries. It is about 25–35 MB if forms are limited to lemmas plus attested forms.
- **Keyboard:**
  - Latin script, so the existing layouts work.
  - Macrons optional on long-press. The fold already ignores them.
  - Spelling variants i/j and u/v need fold or inflection handling.
- **Effort:**
  - Data: about 1.5–2 days, including choosing and pinning a frequency source.
  - App: small.

### Arabic: the most work

- **Data quality:** medium.
  - English Wiktionary coverage is large.
  - There is no native edition, so Arabic→X pairs would come only from English glosses and reversed tables of other editions. Coverage from Arabic would be closer to Hungarian than to Russian.
  - FreeDict ara-eng is small and from 2017. The OpenSubtitles frequency list exists but mixes in dialect.
  - **Spelling:**
    - The fold must strip vowel marks (harakat) and tatweel.
    - It must also treat hamza alef forms (أ إ آ → ا), alef maqsura/ya and ta marbuta/ha as equivalent.
  - **Morphology:** clitics (al-, wa-, bi-, li-, attached pronouns) are written as part of the word. Typed words would miss unless lookups strip them, which is new logic in all three lookups.
- **Pack size:** about 25–40 MB compressed. The uncertainty is high because many English-edition senses are vocalised variants.
- **Keyboard:** the largest change. It needs:
  - an Arabic layout, right to left
  - correct bidirectional text in the suggestion strip and translation cards, mixing Arabic with Latin targets
  - cursor and selection behaviour
  - no capitalization
  - an option for Arabic-Indic digits
  - Arabic in the typo model
  - device verification of RTL on the Pixel
- **Effort:**
  - Data: about 2 days, including normalization and clitics.
  - App: about 3–5 days, mostly RTL and bidi, plus device testing.

## Effect on existing packs

Each new target language makes every existing word pack larger. Adding ru, pl, nl and cs grew the old packs by 9.8%, about 2.5% per language.

| | Today (v4) | With all three |
|---|---|---|
| Existing packs | | +7% |
| Whole catalog | 692 MB | about 800–850 MB |

A user still downloads only their own languages.

## Recommendation

1. **Greek first:** best data and moderate keyboard work. One small, shared fold change is needed for Greek.
2. **Latin next:** only once a frequency source is chosen.
3. **Arabic last:** plan it together with the RTL keyboard work (P6), because the data is only useful once the keyboard handles RTL and clitics.
