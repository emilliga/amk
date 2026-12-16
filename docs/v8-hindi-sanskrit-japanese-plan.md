# language-packs-v8 plan: full Hindi, new Sanskrit, full Japanese · 1 December 2026

## The request

**Owner requests (1 Dec 2026):**
- "let's add hindi sanscrit, there's a huge market in india that we cannot miss … with it's proper keyboard"
- "Let's add also japanese with their proper keyboards"

**Scope of this document:**
- It is a design with size and time estimates. Nothing is built or downloaded yet.
- v8 is queued after v7. v7's size decision is still with the owner.
- **This plan covers data only.** The Devanagari and Japanese keyboards are P6 work (see "Keyboards: what the data gives P6").

## Where each language stands today (published language-packs-v6 catalog)

| Pack | Schema | Size | Contents | What is missing |
|---|---|---|---|---|
| `hi` | v1 (built for v4, carried over) | 8.6 MB | 35,881 words, ranked by dump order. Readings: IAST and folded (`visva`), so *namaste* finds नमस्ते. Each Wiktionary gloss is its own sense; none is linked to the shared English senses | Frequency ranks, inflections, shared senses, direct translations, etymologies, origin_editions |
| `ja` | v1 | 54.1 MB | JMdict_e: 303k words (kanji and kana) and 322k romaji readings. English glosses only. Ranks are two-level (500 for priority-tagged entries, otherwise 20000) | Real frequency ranks, shared senses, direct translations, inflections, etymologies |
| `ja-Hira` | v1 | 45.9 MB | Kana-only variant for kana typing | |
| `ja-Kana` | v1 | 45.9 MB | Same as `ja-Hira`, in katakana | |
| `sa` | none | | | Everything |

## Sources (checked 1 Dec 2026; none downloaded yet)

| Source | Size | Gives | Licence |
|---|---|---|---|
| Kaikki English edition, Hindi | 18.3 MB gz, 36,106 words | Headwords, POS, forms (inflections), glosses (hi→en), etymologies, IAST romanization | CC BY-SA 4.0 |
| Kaikki English edition, Sanskrit | 16.3 MB gz, 11,760 words | The same. Coverage is thin, but every entry has a declension or conjugation table | CC BY-SA 4.0 |
| Kaikki English edition, Japanese | 48.6 MB gz, 175,524 words | Kanji and kana headwords, readings, forms (verb and adjective conjugation), glosses, etymologies | CC BY-SA 4.0 |
| Kaikki native Japanese edition (`ja-extract`) | 65.0 MB gz | Translation tables from Japanese headwords to other languages (direct ja→X), Japanese etymologies | CC BY-SA 4.0 |
| JMdict (full multilingual, `JMdict.gz`) | 22.3 MB gz | Japanese glosses in German, French, Russian, Spanish, Hungarian, Dutch and Swedish, besides English: direct ja→de/fr/ru/es/hu/nl edges. Priority tags (`news1`, `ichi1`, `spec`, `nf01`–`nf48`) give frequency bands | CC BY-SA 4.0 (EDRDG), already used |
| Native Hindi and Sanskrit Wiktionary editions | Kaikki has no extract (404) | Running Wiktextract ourselves on the dumps would take about 1 extra day. The editions are largely bot-made. **Not recommended for v8** | CC BY-SA |
| FrequencyWords (OpenSubtitles 2018) `hi_full` | 21,309 words | Conversational Hindi frequency | CC BY-SA 4.0 (content), MIT (code) |
| FrequencyWords `ja_full` | 403 KB | Japanese subtitle frequency (pre-segmented) | CC BY-SA 4.0 |
| FrequencyWords `sa` | none (404) | | |
| Hindi Wikipedia dump (`hiwiki` pages-articles) | 243 MB bz2 | Word counts for the long tail beyond subtitles | CC BY-SA 4.0 |
| Sanskrit Wikipedia dump (`sawiki`) | 20 MB bz2 | Word counts, the only open Sanskrit running text of any size found | CC BY-SA 4.0 |
| Digital Corpus of Sanskrit (Hellwig, GitHub `OliverHellwig/sanskrit`) | | Lemmatised classical corpus; the best Sanskrit frequency | **The repository states no licence.** Needs the author's confirmation before use |
| Cologne Digital Sanskrit Dictionaries (Monier-Williams and others) | | About 190k Sanskrit headwords with (1899) English glosses: the only way to "full" Sanskrit vocabulary | **Licence to verify** (the csl-orig data). Archaic English glosses |
| OPUS OpenSubtitles alignment dictionaries `*-hi` | 11–24 KB each | Very small, so a weak ranking signal | Open |
| OPUS `en-ja` | 1.1 MB | Usable ranking signal | Open |

### Hindi and Sanskrit translations already in our pinned dumps

These dumps are the sources for direct X↔hi/sa edges, as for el and la in v6. Counts are translation rows / distinct words:

| Dump | hi | sa |
|---|---|---|
| English edition (en-en) | 37,901 / 24,705 | 6,302 / 4,361 |
| ru native | 7,328 / 6,550 | 1,458 / 1,351 |
| pt native | 2,388 / 2,270 | 1,145 / 1,102 |
| de native | 1,887 / 1,709 | 677 / 566 |
| pl native | 1,597 / 1,474 | 1,962 / 1,348 |
| fr native | 1,978 / 1,787 | 733 / 655 |
| tr native | 785 / 710 | 282 / 255 |
| nl native | 742 / 708 | 202 / 191 |
| es native | 716 / 567 | 482 / 230 |
| el native | 519 / 500 | 91 / 88 |
| it native | 460 / 292 | 59 / 42 |
| cs native | 320 / 299 | 95 / 94 |

## Design

### 1. Hindi to the full schema

Build Hindi as a lexicon-extension stage `hi-sa`, in `scripts/build-lexicon-extension.py`, like `el-la` in v6.

- **Vocabulary:**
  - Wiktionary lemma headwords.
  - Attested forms from the entries' `forms` tables, as inflections pointing to the lemma. Verb, noun and adjective forms come with gender, number and case tags.
- **Ranks:**
  1. FrequencyWords `hi_full` (spoken) first.
  2. Then Hindi Wikipedia counts, scaled below the subtitle band.
  3. Words in neither list rank by dump order last.
- **Shared senses:** Hindi terms join the English senses through the English edition's translation tables (`lexicon_model.translation_groups`), by sense id, as every pack language does.
- **The v1 gloss-senses (`hi:…` ids):**
  - They are kept, so pinned behaviour does not regress.
  - The ones that duplicate a shared sense are dropped.
  - Form-of glosses ("vocative plural of भाषा") become inflection rows instead of meanings.
- **Direct translations:** `build-direct-translations.py` with `hi` added:
  - hi→en from glosses;
  - X↔hi from the English edition's tables (by sense) and reversed native-edition tables;
  - FreeDict has no hin pairs.
  - OPUS hi counts are tiny, so ranking leans on source agreement and target frequency.
- **Etymologies:** the v7 tooling as it stands. The English edition only, since there is no native edition. Trees are stripped, `origin_editions` is written, and names go to `name_origins`.
- **Readings:** kept.
  - IAST (`viśva`) and its fold (`visva`) as today.
  - A common-romanisation key is added (ś/ṣ→sh, c→ch, ṛ→ri, a trailing schwa dropped), so *vishva*, *namaste* and *achchha* also find their words.
  - Only keys derived from the Wiktionary romanisation are used; nothing else is generated.

### 2. Sanskrit as a new `sa` pack

- **Script and headwords:** Devanagari headwords from the English edition, through the same `hi-sa` stage. Readings in IAST, IAST-folded and the ITRANS-style key above.
- **Inflections:** declension and conjugation forms are kept from the entries' own tables. The Latin precedent applies here: attested forms only, no generated paradigms.
- **Frequency:**
  - Wikipedia counts (`sawiki`).
  - Then DCS lemma frequencies, if the author confirms a licence.
  - Words in neither list rank in dump order.
  - The catalog marks the pack `"rank_source": "wikipedia+dictionary"` so the apps can damp predictions.
- **Coverage warning:** English Wiktionary has only about 11,800 Sanskrit words. "Full" Sanskrit vocabulary needs Monier-Williams (Cologne). If its licence is confirmed, it can be added as a gloss-only source (sa→en), like FreeDict, in v8 or later.

### 3. Fold rules: Devanagari (fold version 3)

The fold stays language-independent. New Devanagari steps go after step 3, before NFC recomposition:

| Rule | Example | Reason |
|---|---|---|
| Drop nukta U+093C. NFD has already split क़ (U+0958) into क + ़, and U+0958–095F do not recompose in NFC | ज़रूर = जरूर, फ़ोन = फोन | Nukta is often omitted in typing |
| Chandrabindu U+0901 → anusvara U+0902 | हँसना = हंसना | Widely interchanged in typing |
| Homorganic nasal + virama before a consonant of its class → anusvara: ङ्क/ङ्ग, ञ्च/ञ्ज, ण्ट/ण्ड, न्त/न्द, म्प/म्ब → ं + consonant | हिन्दी = हिंदी, सम्बन्ध = संबंध | Two standard spellings of the same word |
| Remove ZWJ U+200D and ZWNJ U+200C | | Invisible joiners from some keyboards |
| **Keep** virama elsewhere, including word-final (Sanskrit भवत्) | | It changes the word |
| **Keep** visarga, avagraha and the independent vowels | | |

**Compatibility:**
- These rules change only Devanagari text, so only the hi and sa packs.
- An app with fold version 2 still finds every Hindi word typed without nukta or chandrabindu. Words typed with them need the version 3 apps.
- So v8 ships with the P6 fold change, in Android `LanguageEngine.fold` and iOS `AMKCore.fold`.
- `docs/fold-rules.md` and `fold-vectors.json` get the version 3 vectors: about 15 Devanagari cases plus the unchanged Latin, Greek and Cyrillic ones.

Japanese needs no fold change. Kana are not folded, and kanji have no marks; the lookup matches by exact word or by reading.

### 4. Japanese to the full schema

- **Data:** extend the JMdict build rather than replacing it. JMdict stays the vocabulary and reading backbone, since it is better curated than Wiktionary for Japanese.
- **Ranks:**
  1. JMdict `nfXX` bands (nf01 = top 500 … nf48), with `news1`, `ichi1` and `spec1` as tie-breaks.
  2. Then FrequencyWords `ja_full`.
  3. Unranked words go after these.
- **Readings (kana → kanji candidates):** readings ranked by the same frequency, so the reading table doubles as the conversion dictionary for the keyboard: かんじ → 漢字, 感じ, 幹事…
- **Shared senses:** Japanese terms from the English edition's translation tables, by sense id. The JMdict gloss-senses are kept as today.
- **Direct translations:**
  - ja→en, ja→de, ja→fr, ja→ru, ja→es, ja→hu and ja→nl from the multilingual JMdict glosses, using the same short-gloss cleaner as `enwikt-gloss`;
  - ja→X from the native Japanese edition's translation tables;
  - X↔ja reversed from the other editions;
  - OPUS `en-ja` for ranking.
- **Inflections:** verb and adjective conjugations from the English edition's `forms`, so 食べた and 食べない find 食べる.
- **Etymologies:** the English edition plus the native Japanese edition, through the v7 tooling.
- **ja-Hira and ja-Kana:** they stay kana-only typing packs. Their words get the same ranks.

### 5. Sensitive terms (hi, sa, ja)

- **Candidates:**
  - Every headword the English edition tags `slur`, `ethnic slur`, `offensive` or `derogatory`, or files under "… ethnic slurs" or "… offensive terms". For Hindi this includes caste and communal slurs, which Wiktionary tags.
  - JMdict entries marked `derog`, `vulg` or `X` for Japanese.
- **Review:** the build writes the candidates to a review file. Only reviewed entries go into `docs/sensitive-terms.json` `never_target`, as for the English list.
- **Before review:**
  - The existing rule blocks every edge to a `sensitive` word from a non-sensitive source.
  - Origin texts are cleaned by the same pattern.
- **No slurs in this document or in chat.**

## Size estimates (compressed)

| Pack | v6 (today) | v8 estimate | How |
|---|---|---|---|
| hi | 8.6 MB (v1) | **14–20 MB** | Like cs (70k words, 24 MB) at half the words, plus about 200k inflection rows and direct rows to 16 languages |
| sa | | **6–10 MB** | 11.8k words, but large form tables (the la pack is 21.8 MB from a dump 7× larger) |
| ja | 54.1 MB | **70–85 MB** | Plus direct rows (multilingual JMdict and the native edition), inflections and etymologies, on a large base |
| ja-Hira, ja-Kana | 45.9 MB each | **about 46 MB each** | Ranks only |
| 14 existing word packs | 602.6 MB (v7 candidate) | **+3–5%, about +20–30 MB** | New target languages hi, sa and ja (each pack gains X→hi/sa/ja rows). In v5, ru/pl/nl/cs added about 2.5% per language; hi and sa have fewer rows, ja many |
| **Catalog** | about 813 MB with the v7 candidate (748.7 MB in v6) | **about 870–910 MB** | Users download only their languages |

## Timeline (data side, once approved)

| Day | Work |
|---|---|
| 0.5 | Pin and download the sources (about 130 MB; the downloads need the owner's yes). Frequency: hi subtitle + hiwiki counts, sawiki counts, JMdict bands. Fold v3 with vectors and tests |
| 1 | The `hi-sa` lexicon stage, the Japanese JMdict extension, the inflections, readings and romanisation keys |
| 1 (mostly unattended) | Direct-translation rebuild with hi, sa and ja for all 17 word packs, evaluation (held-out FreeDict where available; ja→de/fr against JMdict), and the sensitive-term pass |
| 0.5 | Etymologies (v7 tooling), packs, gates, report |

That is **about 3 working days**, ending in a v8 candidate. Publishing needs the owner's yes. The steps resume after a crash, as in v6 and v7.

## Keyboards: what the data gives P6

- **Hindi:**
  - Devanagari InScript layout.
  - Romanised (transliteration) typing over the reading table: *namaste* → नमस्ते, with candidates ranked by frequency.
  - Fold v3 for nukta and chandrabindu tolerance.
- **Sanskrit:** the same Devanagari layout, plus avagraha (ऽ), visarga and the Vedic marks on long-press, and IAST/ITRANS romanised typing.
- **Japanese:**
  - Romaji→kana, and 12-key flick kana.
  - Kana→kanji conversion, with candidates from the ranked reading table.
  - Phrase-level conversion (segmenting a whole sentence) is beyond a word list. Word-level conversion is what the packs support; full IME-grade conversion would need a separate dictionary and model.

## Order and dependencies

1. **v7 size decision first.** v8 builds on the v7 packs: origin tables, cleanup.
2. **Japanese, Hindi and Sanskrit in one direct-table rebuild.** The rebuild is the expensive step, and it touches every pack.
3. **Ship together:** the fold v3 app change (P6) ships with v8. Old apps keep working, without nukta and chandrabindu tolerance.
