# Dictionary evaluation: direct per-pair translations (pack schema 2)

Branch `claude/dictionary-overhaul-5ea940`, evaluated 25 November 2026. Engineering evaluation only; no native-speaker review yet (the review workbooks are built, see [Reproduce](#reproduce)).

## Status: merged; P4 bridges published as language-packs-v3; ru/pl/nl/cs published as language-packs-v4

The direct tables improve every direction against every reference. The first evaluation (run 1, `a2f6537`) found two ranking defects that gave visible wrong top-1 answers, German *soll* → "Austria" and Portuguese *altura* → "time". Both are fixed in `8fb16ca`, and this report is the re-run (run 2). The Portuguese round trip no longer falls. See [Ranking fixes](#ranking-fixes-run-1--run-2). On 25 November 2026 the owner approved the merge and the ~40% growth of the de and fr packs.

## v6: common meanings first, Greek and Latin (language-packs-v6 candidate, 30 November 2026)

Branch `claude/p5-direct-cleanup`. **Not published.** v5 was never published, so v6 includes it. Publishing `language-packs-v6` needs the owner's yes. The candidate catalog is `docs/language-packs-v6-candidate.json`, and the packs are in `build/language-packs-v6`.

- **Direct table:** `build/direct-14g`, SHA-256 `1e02fbfe…a4d73fb5`, recorded in `docs/direct-manifest-v6.json`.
- **Lexicon:** lexicon-14 (`a68c1ee2…`).
- **Report:** [translation-accuracy-v6-2026-11.md](translation-accuracy-v6-2026-11.md), with the full data in its `.json`.

### Cause: a form or a rare sense outranked the common meaning

A word form's own rows came only from what English Wiktionary says about that exact spelling. That is often a rare noun, a name or a slang sense, while the common meaning sits on the lemma:

- es *barata* → "cockroach", not "cheap".
- fr *bonne* → "maid", not "good".
- de *gute* → "goodness".
- es *zorra* → "bitch", not "fox".
- it *occhi* → "peeper".
- nl *ga* → "spouse".

The apps show a form's own rows first and fall back to the lemma only when there are none. So the common reading never appeared.

### Rules (`resolve_form_readings` in `build-direct-translations.py`, `direct_edges.merge_form_reading`)

1. **Lemma reading of a form (source code `L`).** A form gets its lemma's targets when the lemma's targets are more frequent in the OPUS alignments of the form than its own rows. They are merged by count, keeping up to 3.
2. **Most frequent spelling only.** Lemma rows come only from the most frequent spelling of a fold key, and only from the lemma's own exact spelling. Without this, es *anos* read as *ano* ("anus").
3. **Fallback guard.** A lemma's own first row stays first when a frequent form with no rows of its own falls back to that lemma and is not a form of the reading's lemma. Without this, cs *mohl* (could) showed "power", through *moc*.
4. **Offensive lead rule.** When a form's first English target is offensive and its lemma's harmless reading is confirmed by the form's own sources, the harmless reading leads: es *zorra* → fox. Name labels never count as translations.
5. **Own reading kept.** Object pronouns keep their own English reading over a subject-pronoun lemma reading: ru *мне* → me, *кого* → whom, pl *kogo*, cs *koho*. Adverbial phrases (at/in/on/by …) keep theirs over a noun lemma: ru *дома* → at home, *утром* → in the morning, *силой* → by force.
6. **Register of a pair.** A pair's register is the minimum over the source word's own rows, else over all its rows. This fixed es *bueno* → "okay", it *te* → "tea" and tr *sizi* → "pain".

The rules are covered by `tests/direct_translation_test.py` (48 tests), including an in-memory run of the whole pass. The pass test checks moci → can, anos → year, barata → cheap and дома → at home.

### Top 5,000 words per language: first answer, v5 → v6 (`scripts/compare-first-answers.py`)

| Language | Words changed | First answers changed | Through a lemma reading (`L`) |
|---|---|---|---|
| en | 265 | 346 | 188 |
| es | 195 | 338 | 282 |
| de | 153 | 279 | 241 |
| fr | 239 | 408 | 371 |
| it | 245 | 412 | 302 |
| hu | 24 | 31 | 11 |
| pt | 162 | 300 | 252 |
| tr | 15 | 17 | 6 |
| ru | 397 | 727 | 627 |
| pl | 374 | 745 | 612 |
| nl | 230 | 370 | 335 |
| cs | 230 | 592 | 546 |

Examples into English (v5 → v6):

- **es:** barata cockroach → cheap; zorra bitch → fox; seria somber → serious; mala suitcase → bad; vieja wife → old; sola surname → only.
- **de:** gute goodness → good; augen sight → eye; jungen pup → boy; herzen hug → heart.
- **fr:** bonne maid → good; petite twerp → little; jolie lush → pretty; pieds souse → foot.
- **it:** occhi peeper → eye; cara sweetheart → dear; spalle back → shoulder; stati surname → state.
- **pt:** barata cockroach → cheap; nova nova → new; proxima neighbour → next; primeira prime → first.
- **hu:** meleg gay → hot; szemet bastard → garbage; elmegy come → leave.
- **ru:** со off → with; этим hereby → this; ним neem → him; ней ney → her.
- **pl:** tym the → this; dobra goods → good; kim what → who.
- **nl:** moet spot → must; ga spouse → go; luister splendor → listen; geef gift → give.
- **cs:** musi fly → must; praci washing → job; videl handsaw → see; ruce swiftly → hand.

Changes from the previous candidate F to the final G: 13 words, all from rule 5 and all correct.

- **ru:** мне, нам, дома, кого, кем, вечером, ночью, утром, днём, силой, летом.
- **pl:** kogo.
- **cs:** koho.

**Still wrong in v6 (also wrong in v5):**
- fr *monte* → copulation
- pt *da* → Dan
- nl *m* → tear
- tr *görür* → silo
- cs *máš* → mass

**Offensive to offensive:** es *puta*, hu *kurva* and tr *lanet* now lead with "fucking" (the adjectival use) instead of the noun "whore"/"bitch"/"damn". Both are in the same register.

### Evaluation against v5 (`scripts/evaluate-translations.py`, top 2,000 words, 132 shared directions)

| Reference | Up | Down | Mean change | Largest drop |
|---|---|---|---|---|
| OPUS P@1 (132) | 112 | 5 | +0.60 pp | en→pl −0.33 pp |
| Held-out P@1 (8) | 3 | 4 | −0.51 pp | ru→en −2.47 pp, pl→en −1.83 pp |
| Consensus P@1 (130) | 2 | 94 | −0.58 pp | pl→fr −4.05 pp, cs→en −3.72 pp |
| Coverage | | | 0.00 | −0.15 pp |

**What the drops are.** The held-out dictionaries (FreeDict) give the adverb or the inflected reading; v6 now answers with the lemma's reading. All 20 ru→en held-out losses are of this kind:

- кажется "it seems" → "seem"
- важно "grandly" → "important"
- невозможно "impossibly" → "impossible"
- осторожно "carefully" → "careful"

Russian short-form adverbs and predicatives are usually translated with the adjective in context ("это невозможно" = "it is impossible"), so most are acceptable.

pl→en loses 14 and wins 1:
- Losses: tym "the" → "this"; ze "about" → "with"; słowa "lyrics" → "word"; górę "alas" → "mountain".
- Win: gość "guy" → "guest".

Several of the "losses" improve on the reference. Consensus agreement is not independent of v5, which was built from the same sources, so it favours the old order. OPUS is partly circular, because v6 ranks with OPUS counts.

**Round trip** (X → EN → X, top 1,000), v5 → v6:

| Language | v5 | v6 |
|---|---|---|
| es | 0.861 | 0.858 |
| de | 0.856 | 0.854 |
| fr | 0.869 | 0.863 |
| it | 0.837 | 0.833 |
| hu | 0.859 | 0.858 |
| pt | 0.846 | 0.838 |
| tr | 0.902 | 0.900 |
| ru | 0.518 | 0.485 |
| pl | 0.481 | 0.461 |
| nl | 0.760 | 0.746 |
| cs | 0.522 | 0.491 |

Lemma readings return the lemma, not the inflected source form, so the strict "same form back" test counts them as misses.

### Greek and Latin (new pack languages)

**Sources:** Greek and Latin Wiktionary entries from Kaikki (English edition), the native editions' tables reversed, OPUS for Greek ranking, and FreeDict ell-eng and lat-eng held out. All are pinned in `docs/lexicon-sources.json` and `docs/lexicon-extension-14-manifest.json`. The fold contract with P6 (version 2: Greek marks dropped, final sigma folded, Latin j/v) is in `docs/fold-rules.md` and `docs/fold-vectors.json`.

| | Coverage before → after | Consensus P@1 | OPUS P@1 | Held-out → en P@1 |
|---|---|---|---|---|
| el → 13 languages | 0.867 → 0.938 | 0.946 | 0.569 | 0.741 → 0.884 (n=863) |
| 13 languages → el | 0.710 → 0.776 | 0.954 | 0.560 | |
| la → 13 languages | 0.808 → 0.896 | 0.997 | (no OPUS) | 0.559 → 0.929 (n=281) |
| 13 languages → la | 0.685 → 0.751 | 0.989 | (no OPUS) | |

"Before" is the English-sense lookup; "after" is the v6 direct lookup.

Round trip:
- **Greek:** 0.496 → 0.520.
- **Latin:** 0.411 → 0.375. Latin's many case forms answer with the lemma, so the strict test counts them as misses.

**Safety:**
- `docs/sensitive-terms.json` has reviewed el and la entries.
- The build blocked 19,930 direct and 15,199 bridged edges to sensitive targets.
- The pack tests check the incident words in every direction, including el *μαϊμού* (monkey), which never reaches a slur.

### Size

- The 12 existing word packs grow by 2.64% (database) and 2.52% (compressed), within the 25% budget. Per pack, compressed growth ranges from hu +1.4% to fr +4.2% (`build/language-packs-v6/growth.json`).
- **New packs, for a separate decision:**

  | Pack | Database | Compressed | Direct rows |
  |---|---|---|---|
  | el | 78.0 MB | 22.4 MB | 259,564 |
  | la | 72.2 MB | 21.8 MB | 103,478 |

- **Chinese** (`reading_rank: frequency`, see below): zh-Hans +0.8% and zh-Hant +0.9% compressed.
- All 20 packs: 748.7 MB compressed, against 691.5 MB for v5 (+8.3%, of which el and la are 44.1 MB).

### Chinese readings in frequency order (requested by P6)

The zh-Hans and zh-Hant packs order `readings.rank` by frequency (1 = most frequent, one scale for characters and words). CC-CEDICT line order used to put 伱 and 伲 before 你.

- **Sources:**
  - Counts: jieba `dict.txt` (MIT, commit 67fa2e3).
  - Reading shares of polyphonic characters: Unihan 16.0.0 kHanyuPinlu (Unicode License v3).
  - Both are pinned by SHA-256 in `scripts/chinese_frequency.py`.
- **Traditional pack:** zh-Hant counts each word through the simplified word of the same CEDICT line. Traditional variant spellings get 1% of the count.
- **Catalog:** the entries carry `"reading_rank": "frequency"`. The CEDICT content is unchanged: the published v1 packs were reranked after a hash check, by `scripts/rerank-chinese-packs.py`.
- **Tests:** `tests/chinese_frequency_test.py`. ni → 你, de → 的, di → 地, shijie → 世界, zhongguo → 中国/中國, zh-Hant hou → 後.
- **Known limitation:** zh-Hant "li" still ranks 里 before 裡.

### Checks run

- **Pack tests:** `tests/language_packs_v2_test.py` (9) passes on `build/language-packs-v6`, covering hashes, quick_check, budget, harm removal, incident words, spelling variants, forms and the hola/roundabout regressions.
- **Unit tests:** `tests/direct_translation_test.py` (48) and `tests/chinese_frequency_test.py` (5) pass.
- **Guardrails** pass.
- **Hash checks during the build:** the inputs' SHA-256 were checked before every build stage, because this laptop once flipped bit 0x10 in page-cache reads. The baseline lexicon, lexicon-14 and the direct table matched at every stage.
- **Resume:** `evaluate-translations.py` now checkpoints each direction, so a crash resumes instead of restarting the ~9-hour evaluation.

### Open for the owner

- Publish `language-packs-v6` (v5 content + form readings + el/la + Chinese frequency order)?
- The el and la pack sizes (44 MB compressed together).
- it *negra* → "nigger" is a dictionary-correct translation of an offensive Italian word, and policy allows it. The owner decides whether to suppress it.

## P5: rare spelling variants answering for common words (language-packs-v5 candidate, 28 November 2026)

Branch `claude/p5-direct-cleanup`, commit `68f42a3`. **Not published.** Publishing `language-packs-v5` needs the owner's yes. The candidate catalog is `docs/language-packs-v5-candidate.json` and the packs are in `build/language-packs-v5`.

### Cause

The apps look up `direct_translations` by `src_folded`. The fold lowercases, maps ı to i and strips marks in Latin script. So different words that share a fold key mix:

- Turkish *adıl* (pronoun) answered for *adil* (fair): adil→es "pronombre".
- Turkish *abd* (obsolete "slave") answered for *ABD* (USA).
- Acronyms answered for common words, for example hu *MI*→"AI" for *mi* (what) and fr *EAU*→"UAE" for *eau*.

Android tries exact spelling first, but that check ignores case. iOS only orders by exact spelling, without filtering. The fix is in the data, so both apps benefit without an app change.

### Rules (`direct_edges.variant_drops`, run by `build-direct-translations.py` as the last pass)

For each fold key with more than one spelling:

- **Rule A:** drop a spelling that is not in the frequency list when another spelling of the same key is (with Turkish-aware lowercase).
- **Rule B:** drop an all-caps word of 2–6 letters when its lowercase form is common (rank ≤ 20,000), shares no target with it and has more targets.
- A reviewed `suppress_source` override removes tr *abd* (evidence in `docs/translation-overrides.json`).
- Ranks are renumbered so that each key keeps a rank-0 row.

The result: 4,614 spellings and 12,575 rows dropped (0.28% of rows). Real homographs with their own frequency (año/ano, Platz/platz) and acronyms whose lowercase is not a different common word (OK/TV in most languages, NATO, ДНК) are kept. One known residual remains: Czech *DNA* still shares a key with *dna* (gout).

### Checks

- `tests/direct_translation_test.py` (`SpellingVariants`, 5 cases) covers the rules.
- `tests/language_packs_v2_test.py::test_no_spelling_variant_answers_for_another` covers the packs. It fails on v4 (`pronombre` for adil→es) and passes on v5. It recomputes the rules over every pack, so a rebuild cannot bring such rows back.

### Offensive narrow senses of word forms (second pass, 28 November 2026)

The owner reported that Spanish *pilla* translated to "prostitute". *Pilla* is mainly a form of *pillar* (catches) and the feminine of *pillo* (crook). English Wiktionary's only lexical sense for it is "(Ecuador) prostitute", and the apps answer from a word's own rows before its base form's. So that regional sense was the only answer.

A new final pass, `resolve_narrow_forms`, handles this case (rules in `direct_edges.narrow_form_senses` and `offensive_narrow_labels`). It drops a sense of a word when all of the following hold:

- The word has a form-of sense.
- Every lexical sense of the word is regional (a capitalised region tag) or register-marked.
- The sense's English targets are sexual, vulgar, a slur or a drug (`OFFENSIVE_EN`).
- Only English Wiktionary supports the sense: its gloss or translation table, which count as one family.
- The base form has English rows and none of them is offensive.

The sense's rows go in every target language, together with their reversed English gloss rows.

**Result:** 49 words, 79 rows. Examples:

| Word | Dropped answer | Answer now |
|---|---|---|
| es *pilla* | prostitute | from *pillo*: sneak, clever |
| es *socia* | whore | from *socio*: partner |
| es *cariñosa* | prostitute | from *cariñoso*: affectionate |
| es *cubana*, *rusa*, pt *espanhola* | titwank | from the nationality |
| ru *курса* | prostitute | from *курс*: course |
| it *ero* | heroin | from *essere*: be |
| es *ovejita* | hooker | from *oveja*: sheep |
| pt *passarinha* | vagina | from *passarinho*: little bird |

**Kept on purpose:**

- Words whose base form is itself vulgar, for example es *jodido* under *joder*.
- Senses that another source family confirms, for example es *teta* "tit".
- Forms without base-form rows to fall back on.
- Ordinary informal senses such as pt *equipa* "team" and pl *koleś* "dude". A broader first draft would have dropped these, so the rule only covers offensive targets.

**Not fixed by this pass:**

- es *zorra* still shows "bitch" first. That answer comes from a different, English-table-backed sense.
- Rows that are not offensive but are still wrong, such as es *barata* "cockroach", are untouched.

**Checks:**

- `tests/direct_translation_test.py` (`NarrowFormSenses`) covers the rules.
- The pack incident test now also asserts the cases *pilla*, *socia*, *cariñosa*, *cubana*, *rusa*, *ero* and *курса*. All 8 pack tests pass on the rebuilt v5 packs.
- Only it *ero* is in the top 2,000 words, and its dropped row was rank 1, so the evaluation above was not re-run.
- The rebuilt direct database SHA-256 is `521370dc…a7116e86`.

### Evaluation against v4 (exact delta)

The 838 top-2000 words whose own or lemma rows changed were re-scored. All other words are unchanged by construction. The result is `docs/translation-accuracy-v5-2026-11.json`.

| Reference (132 directions) | Up | Down | Mean change | Largest drop |
|---|---|---|---|---|
| Held-out P@1 (8) | 0 | 0 | 0 | |
| OPUS P@1 | 24 | 15 | +0.007 pp | tr→ru −0.15 pp |
| Consensus P@1 | 0 | 26 | −0.04 pp | hu→cs −1.1 pp (1 of 93 words) |
| Coverage | 0 | 24 | −0.01 pp | fr→ru −0.15 pp |

The consensus and coverage drops are tr and hu words that were answered only through a dropped variant, for example unaccented hu *halal* for *halál*. The round trip moves by at most 0.15 pp (it), with one word fewer measured in fr, it and pt.

### Size

- The packs total 691,465,509 bytes, against 691,852,938 in v4 (−0.06%).
- The script packs are byte-identical.
- The direct database SHA-256 was `f4d1e9d8…2984aecf` before the second pass, which removed about 15 kB more (sizes above are before it).

## P4 phase 2: Russian, Polish, Dutch and Czech as pack languages (language-packs-v4 candidate, 27 November 2026)

This work is on branch `claude/p4-new-languages`. It covers the data side only. The pack schema is unchanged (schema 2), and the keyboard side is P6.

**Published as `language-packs-v4`** on 27 November 2026, with the owner's approval. See the [release record](language-packs-v4-release.md). The catalog is `docs/language-packs-v4-candidate.json`, copied to `assets/language-packs.json`.

### What was built

- **Lexicon.** The new lexicon is `build/lexicon/lexicon-12.sqlite`. It was built by `scripts/build-lexicon-extension.py` and is recorded in `docs/lexicon-extension-manifest.json`.
  - It is the pinned eight-language lexicon plus data for the four new languages only.
  - For each new language it adds vocabulary: the top 100,000 FrequencyWords forms, then the Wiktionary headwords.
  - It also adds capitalization, native part of speech and etymologies.
  - Inflections are reduced to links to their lemma.
  - New terms are attached to the existing English senses.
  - Existing senses, labels and priorities are unchanged.
- **Sources.** 98 files are pinned in `docs/new-language-sources.json`, and each one is checked by SHA-256 before use:

  | Count | Source | Use |
  |---|---|---|
  | 5 | English Wiktionary extracts | |
  | 4 | FrequencyWords lists (OpenSubtitles 2018, CC BY-SA 4.0) | |
  | 38 | OPUS alignment files | Ranking only |
  | 51 | FreeDict archives | |

  The Russian, Polish, Dutch and Czech Wiktionary editions now count as native editions. Their translation tables supply direct edges, and their numbered senses supply sense labels.
- **Direct table.** It holds 4,515,913 rows, 431 MB uncompressed, and its manifest is `docs/direct-manifest-12.json`.
  - 550,951 rows are bridged (source code `B`).
  - The four new languages also count as bridge evidence for the old directions.
- **Held-out references.** FreeDict rus-eng and pol-eng are kept out of the build, like deu-eng and hun-eng, so they stay independent references.
- **Everyday subset.** There are 12 files, 493.9 MB in total, against 8 files and 217.5 MB in v3. Its manifest is `docs/everyday-manifest-12.json`; the data files are not committed.

### Harmful senses and incident words

The first 12-language build failed the incident test. These are some of the leaks it found:

| Source | Reached | Problem |
|---|---|---|
| es and pt *negro* | ru *негр* | slur |
| pt *negro* | pl *czarnuch* | slur |
| de *Nix* | nl *nikker* | slur reached from an ordinary word |
| de *Ghostwriter* | ru *негр* | slur reached from an ordinary word |

The list computed from the sources missed these words, because each one also has neutral or non-person senses in English Wiktionary. Twelve reviewed words were added to `docs/sensitive-terms.json`:

| Language | Words added |
|---|---|
| ru | негр, негритянка, негритос, черномазый |
| pl | murzyn, murzynka, czarnuch |
| nl | neger, negerin, nikker |
| cs | negr, negryně |

Polish *asfalt* and *bambus* were left out: their main senses are asphalt and bamboo.

After the rebuild:
- 18,248 direct edges and 13,042 bridged candidates are blocked as sensitive.
- es and pt *negro* now lead only to colour words: чёрный, czarny, zwart and černý.
- The edges that still lead to those words all start from sensitive words. The policy allows this so that a user can still look up a slur.
- `tests/language_packs_v2_test.py` passes 7 of 7 tests on the 12 packs. It covers:
  - the incident words, in every direction
  - slurs in all four new languages
  - es *mono* → обезьяна, małpa, aap and opice
  - ordinary words to and from the new languages

**Harmful hits: 0.**

### Quality

`scripts/evaluate-translations.py` scored the top 2,000 words in all 132 directions.

- **Before** is the English-sense lookup that the apps used before the direct tables (the v1 SQL). **After** is the v4 candidate.
- P@1 is weighted by the number of words evaluated.
- The consensus reference comes from the same source families as the build. The held-out and OPUS figures are the independent ones.

| Directions | Held-out P@1 | Consensus P@1 | OPUS P@1 | Via-English share |
|---|---|---|---|---|
| 76 new directions (to or from ru, pl, nl or cs) | 0.707 → **0.877** | 0.689 → **0.952** | 0.451 → **0.613** | 0.023 |
| 44 from a new language | 0.687 → 0.904 | 0.689 → 0.956 | 0.424 → 0.569 | 0.021 |
| 32 from an old language into a new one | 0.717 → 0.864 | 0.690 → 0.948 | 0.499 → 0.690 | 0.025 |

Held-out results by direction:

| Direction | Held-out P@1 | Held-out P@3 |
|---|---|---|
| ru→en | 0.660 → 0.906 | 0.869 → 0.973 |
| pl→en | 0.717 → 0.901 | 0.886 → 0.958 |
| en→ru | 0.691 → 0.849 | 0.873 → 0.963 |
| en→pl | 0.744 → 0.879 | 0.913 → 0.981 |

**The 56 existing directions show no P@1 regression against v3.** The v3 figures are in `docs/translation-accuracy-2026-11.json`.
- Coverage, held-out P@1 and consensus P@1 are equal to or above v3 in every direction.
- OPUS P@1 falls by at most 0.0017, in pt→fr, where 2 more words were evaluated.
- The mean changes against v3 are +0.25 points of coverage, +0.0011 held-out P@1 and +0.0022 OPUS P@1.

Round trip X → EN → X for the new languages:

| Language | Round-trip rate |
|---|---|
| ru | 0.476 → 0.518 |
| pl | 0.431 → 0.481 |
| nl | 0.688 → 0.761 |
| cs | 0.484 → 0.522 |

The Slavic rates are low because their frequency lists are dominated by case forms. A case form comes back as its lemma, not as the form itself, so it counts as a miss.

Six old languages round-trip 0.1–0.7 points below v3:

| Language | Change against v3 |
|---|---|
| es | −0.54 |
| de | −0.72 |
| fr | −0.19 |
| it | −0.42 |
| hu | −0.26 |
| tr | −0.14 |

In each of these, the new evidence covers 5–9 more words, so the measured set is larger, and the added words round-trip less often. Portuguese is unchanged.

The per-direction results are in `docs/translation-accuracy-12-2026-11.json`. The evaluation ran in two passes, because the laptop stalled after 98 directions. The inputs were checked by hash before each pass.

### Coverage

`scripts/measure-direct-coverage.py` gives the share of the top N source forms that have a direct row.

| Directions | Top 1k | Top 5k | Top 20k |
|---|---|---|---|
| All 132 | 79.0% | 70.5% | 59.3% |
| 56 existing (v3: 70.9%, 61.8%, 49.9%) | 71.6% | 62.4% | 50.5% |
| 44 from a new language | 94.0% | 86.8% | 77.1% |
| 32 from an old language into a new one | 71.4% | 62.1% | 50.0% |

By new language:

| Language | From it: 1k | 5k | 20k | Into it: 1k | 5k | 20k |
|---|---|---|---|---|---|---|
| ru | 93.9% | 87.2% | 80.7% | 78.3% | 70.0% | 58.6% |
| pl | 96.3% | 90.4% | 83.2% | 78.5% | 69.4% | 58.0% |
| nl | 94.9% | 84.3% | 68.8% | 76.4% | 67.7% | 56.3% |
| cs | 91.1% | 85.2% | 76.0% | 77.4% | 68.3% | 56.1% |

The thinnest directions are still those from and into Hungarian and Turkish. At the top 5,000 forms:

| Direction | Top 5k |
|---|---|
| hu→tr | 30.2% |
| hu→nl | 32.9% |
| tr→hu | 33.3% |
| hu→cs | 33.4% |

The per-direction figures are in `docs/direct-coverage-12.json`.

### Size, per pack, for a separate decision

| Pack | v3 compressed | v4 candidate compressed | Change | Database |
|---|---|---|---|---|
| en | 104.2 MB | 112.1 MB | +7.6% | 373.3 MB |
| es | 38.5 MB | 42.4 MB | +10.2% | 130.4 MB |
| de | 41.7 MB | 47.6 MB | +14.3% | 136.6 MB |
| fr | 38.5 MB | 43.5 MB | +13.1% | 126.6 MB |
| it | 35.4 MB | 38.7 MB | +9.3% | 118.5 MB |
| hu | 20.2 MB | 21.8 MB | +8.3% | 55.8 MB |
| pt | 29.0 MB | 31.2 MB | +7.4% | 90.9 MB |
| tr | 14.7 MB | 16.1 MB | +9.8% | 41.6 MB |
| **ru** | new | **35.8 MB** | | 128.0 MB |
| **pl** | new | **39.8 MB** | | 138.7 MB |
| **nl** | new | **29.5 MB** | | 82.5 MB |
| **cs** | new | **23.4 MB** | | 67.4 MB |
| zh-Hans, zh-Hant, ja, ja-Hira, ja-Kana, hi | unchanged | unchanged | 0% | |

- The eight existing word packs grow 9.8% compressed (10.2% uncompressed), because they gain Russian, Polish, Dutch and Czech targets.
- The whole catalog grows from 532.0 MB to 691.9 MB compressed.
- A user downloads only the packs for their own languages. For example, English, German and Russian together come to 195.5 MB, against 145.9 MB for English and German in v3.

## P4: direct coverage (language-packs-v3 candidate, 26 November 2026)

Branch `claude/p4-direct-coverage`. It fills direct-pair gaps with **shared-sense bridges** (`scripts/sense_bridges.py`, source code `B`). Two translations listed under the same sense-labelled Wiktionary translation table translate each other. The rules for keeping a bridged pair:

- **Agreement:** at least two independent families must agree. A family is a Wiktionary edition, or OPUS with at least 3 alignments.
- **Scope:** bridges fill only (word, target) keys that have no direct row, for the top 100,000 source forms.
- **Limit:** at most 2 rows per key.
- **Filters:** the same sensitive-term, suppression and context filters as the direct rows.

The v3 candidate adds 230,277 bridged rows. The filters dropped:

| Reason | Candidate pairs dropped |
|---|---|
| Only one family agreed | 772,754 |
| Sensitive target | 4,517 |
| Unknown target | 8,377 |
| Context-dependent | 46 |

The evaluated build is `build/direct/direct-translations.sqlite` (200.0 MB), the same build the v3 candidate packs were made from.

### Sources and licences

| Source | Use | Licence |
|---|---|---|
| es, de, fr, it, pt, tr Wiktionary (Kaikki extracts, pinned in `docs/direct-sources.json`) | translation tables, already used by v2 | CC BY-SA 4.0 / GFDL |
| English Wiktionary (pinned lexicon) | sense groups of the English senses | CC BY-SA 4.0 / GFDL |
| OPUS OpenSubtitles v2018 | agreement and ranking signal only, never redistributed | OPUS / opensubtitles.org |
| cs, nl, pl, ru Wiktionary (Kaikki extracts, pinned in `docs/direct-sources.json`, kind `bridge-wiktionary`) | optional third-language bridge evidence (`--third-editions`), **not used in the candidate** | CC BY-SA 4.0 / GFDL |

Hungarian and Turkish gain the most, because their native data is thinnest. There is still no openly licensed hu↔Y dictionary beyond Wiktionary. FreeDict hun-* pairs are English-only, and the FreeDict tur-* pairs are tiny.

### Coverage (share of the top N source forms with a direct row, by fold or inflection lemma)

`scripts/measure-direct-coverage.py`, all 56 directions:

| Group | top 1,000 v2 → v3 | top 5,000 v2 → v3 | top 20,000 v2 → v3 |
|---|---|---|---|
| All 56 directions | 61.9% → 70.9% | 54.0% → 61.8% | 42.5% → 49.9% |
| 42 non-English X→Y | 54.8% → 66.7% | 46.7% → 57.0% | 35.3% → 45.0% |
| From hu | 30.4% → 52.8% | 19.7% → 34.7% | 13.2% → 24.4% |
| From tr | 43.7% → 54.5% | 29.9% → 36.7% | 19.2% → 24.5% |
| To hu | 42.4% → 67.3% | 34.9% → 59.1% | 23.7% → 44.7% |
| To tr | 56.8% → 67.3% | 49.5% → 59.3% | 36.2% → 45.3% |

With the optional cs/nl/pl/ru evidence, coverage rises by a further 0.6–0.8 points (all directions: 71.7%, 62.5% and 50.5%). Bridge precision falls from 95.8% to 95.4% with it, and the packs grow. The evidence stays off until those languages become pack languages.

The per-direction table is in [P4 coverage per direction](#p4-coverage-per-direction).

### Bridge precision

`scripts/evaluate-bridges.py`, top 5,000 forms. The bridge is run on 88,984 keys that already have a direct row backed by at least two families, as if each key were a gap. Its rank-0 target is one of the existing top-3 direct targets in **95.8%** of cases. The lowest directions are fr→hu 85.1%, tr→hu 86.6% and tr→es 88.6%. Most misses are synonyms, or existing bad direct rows such as tr *adil* → "pronombre", which predate this work.

### Quality against v2 (`scripts/evaluate-translations.py`, top 2,000 words)

| Reference | Directions | Mean P@1 v2 → v3 | Largest drop in one direction |
|---|---|---|---|
| held-out | 4 | 0.744 → 0.744 | hu→en −0.0014 (1 word in 927) |
| consensus | 54 | 0.9585 → 0.9584 | pt→tr −0.0033 (1 word in 304) |
| OPUS | 56 | 0.706 → 0.750 | es→en −0.0001 |

- **Coverage:** in the 2,000-word evaluation it rose or held in all 56 directions, with a mean of 0.701 → 0.707.
- **Via English:** the mean share of answers that fall back to English fell from **0.107 to 0.030**. Non-English pairs involving Hungarian fell from 0.16–0.50 to 0.05–0.09.
- **P@1:** no direction lost more than one word. Bridges never replace an existing row, so the changes are denominator effects: newly covered words enter the reference sets.
- **Word level:** the top-500 regression report (`docs/translation-regressions-2026-11.json`) is byte-identical to v2, because the top-500 words already had direct rows.
- **Round trip:** es 0.866, de 0.863, fr 0.870, it 0.843, hu 0.862, pt 0.846, tr 0.903. Each is within 0.01 of v2, on 3–8 more words per language.

### Harmful senses and incident words

- **Hits from ordinary words into reviewed slurs: 0.** The build gate still holds. 6,705 direct edges and 4,517 bridged candidates were blocked as sensitive.
- **Incident words** reach the animal or the colour, never a slur, in every direction (`test_harmful_incident_words_in_every_direction`, run on the v3 candidate packs). The incident words are es *mono*, pt *macaco*, es *gorila*, es *negro* and pt *preto*.
- `direct_translation_test`, `language_packs_v2_test`, `translation_contamination_test`, `translation_quality_test`, `sense_bridges_test` and `shared_dictionary_test` all pass.

### Size

| Pack (compressed) | Growth vs v2 |
|---|---|
| es | +2.4% |
| en | +0.1% |
| de | +1.3% |
| fr | +1.4% |
| it | +2.2% |
| hu | +4.9% |
| pt | +3.1% |
| tr | +2.9% |
| **All packs** | **+1.6% vs v2, +25.4% vs v1** (322.1 MB compressed) |

On 26 November 2026 the owner approved the +25.4% total growth against v1 for this phase, for size only. **Published as `language-packs-v3` on 26 November 2026** ([release record](language-packs-v3-release.md)). `assets/language-packs.json` is the v3 catalog, and the bridged common dictionary and iOS bundle are committed.

### P4 coverage per direction

| Direction | top 1000 v2 → v3 | top 5000 v2 → v3 | top 20000 v2 → v3 |
|---|---|---|---|
| en → es | 93.2 → 93.2 | 90.3 → 90.6 | 78.1 → 78.6 |
| en → de | 93.1 → 93.5 | 89.5 → 89.7 | 77.5 → 77.7 |
| en → fr | 93.7 → 93.8 | 91.1 → 91.3 | 80.8 → 81.1 |
| en → it | 94.7 → 94.7 | 90.3 → 90.5 | 77.7 → 78.2 |
| en → hu | 89.8 → 90.2 | 83.4 → 83.9 | 66.8 → 67.7 |
| en → pt | 91.7 → 92.1 | 87.2 → 87.5 | 74.0 → 74.5 |
| en → tr | 88.4 → 88.9 | 80.6 → 80.9 | 64.0 → 64.7 |
| es → en | 78.6 → 78.9 | 71.2 → 71.4 | 61.0 → 61.2 |
| es → de | 73.0 → 75.6 | 65.5 → 67.7 | 54.4 → 56.8 |
| es → fr | 75.4 → 76.9 | 66.8 → 68.7 | 55.0 → 57.8 |
| es → it | 67.0 → 74.0 | 60.3 → 66.3 | 46.2 → 55.2 |
| es → hu | 22.0 → 68.8 | 16.7 → 60.8 | 9.5 → 46.0 |
| es → pt | 69.5 → 75.5 | 58.8 → 67.3 | 44.5 → 55.8 |
| es → tr | 51.2 → 66.6 | 44.5 → 59.5 | 31.8 → 45.2 |
| de → en | 78.7 → 79.4 | 74.0 → 74.3 | 64.0 → 64.2 |
| de → es | 72.3 → 74.2 | 66.5 → 68.6 | 53.3 → 56.4 |
| de → fr | 75.8 → 76.8 | 70.5 → 71.5 | 59.1 → 60.4 |
| de → it | 71.3 → 73.8 | 65.5 → 68.1 | 51.4 → 55.0 |
| de → hu | 50.8 → 63.1 | 43.6 → 56.2 | 29.4 → 42.3 |
| de → pt | 69.2 → 71.7 | 60.1 → 64.6 | 44.6 → 51.2 |
| de → tr | 66.8 → 68.6 | 60.0 → 62.1 | 44.7 → 47.8 |
| fr → en | 82.2 → 82.8 | 78.8 → 79.1 | 70.5 → 70.7 |
| fr → es | 77.5 → 79.7 | 71.8 → 74.7 | 60.5 → 64.4 |
| fr → de | 80.5 → 81.2 | 75.9 → 77.0 | 65.6 → 66.8 |
| fr → it | 77.7 → 79.8 | 73.3 → 75.4 | 62.5 → 65.1 |
| fr → hu | 52.2 → 70.0 | 40.0 → 64.0 | 25.6 → 49.4 |
| fr → pt | 76.4 → 78.3 | 71.4 → 74.0 | 59.0 → 63.2 |
| fr → tr | 66.0 → 70.7 | 58.5 → 64.7 | 41.6 → 49.3 |
| it → en | 75.2 → 75.3 | 70.5 → 70.8 | 61.5 → 61.9 |
| it → es | 62.8 → 69.1 | 59.2 → 65.4 | 46.5 → 54.9 |
| it → de | 68.8 → 71.0 | 64.4 → 66.5 | 53.1 → 56.0 |
| it → fr | 72.0 → 74.3 | 66.9 → 68.8 | 56.7 → 58.9 |
| it → hu | 21.0 → 62.8 | 16.4 → 57.2 | 8.8 → 42.7 |
| it → pt | 61.5 → 68.2 | 57.3 → 64.4 | 43.5 → 53.1 |
| it → tr | 60.5 → 65.1 | 56.9 → 61.7 | 43.8 → 48.9 |
| hu → en | 63.9 → 64.6 | 44.3 → 44.7 | 32.5 → 32.8 |
| hu → es | 14.0 → 51.4 | 8.9 → 33.2 | 5.4 → 23.4 |
| hu → de | 42.4 → 54.2 | 28.1 → 35.9 | 19.1 → 25.2 |
| hu → fr | 34.8 → 52.7 | 20.1 → 34.2 | 12.4 → 23.9 |
| hu → it | 14.0 → 51.2 | 8.6 → 32.9 | 4.9 → 22.6 |
| hu → pt | 22.6 → 50.6 | 14.6 → 32.6 | 9.6 → 23.1 |
| hu → tr | 21.3 → 45.2 | 13.2 → 29.0 | 8.1 → 19.9 |
| pt → en | 78.8 → 78.9 | 70.5 → 70.7 | 59.8 → 60.0 |
| pt → es | 70.7 → 77.1 | 58.7 → 68.2 | 43.7 → 55.7 |
| pt → de | 73.6 → 75.9 | 64.0 → 67.4 | 48.8 → 54.3 |
| pt → fr | 76.1 → 77.5 | 67.0 → 68.9 | 53.3 → 57.0 |
| pt → it | 68.1 → 74.5 | 58.5 → 66.6 | 43.2 → 53.6 |
| pt → hu | 36.3 → 67.6 | 28.2 → 59.2 | 16.9 → 44.3 |
| pt → tr | 43.4 → 66.3 | 32.8 → 56.9 | 19.6 → 41.3 |
| tr → en | 62.1 → 62.3 | 42.8 → 42.9 | 29.5 → 29.7 |
| tr → es | 38.6 → 51.9 | 27.1 → 35.0 | 17.3 → 23.4 |
| tr → de | 57.4 → 60.3 | 38.6 → 40.0 | 25.8 → 27.1 |
| tr → fr | 47.8 → 53.9 | 32.8 → 36.6 | 21.1 → 24.4 |
| tr → it | 46.4 → 54.1 | 31.4 → 36.2 | 20.3 → 24.0 |
| tr → hu | 25.0 → 48.9 | 16.0 → 32.4 | 8.8 → 20.6 |
| tr → pt | 28.9 → 50.4 | 20.3 → 33.6 | 12.0 → 22.2 |

## What was compared

| | Before (v1) | After (schema 2) |
|---|---|---|
| Code revision | `58b3d45` (main at the branch point) | `8fb16ca` on this branch, rebased onto `968cc81` (run 1 was `a2f6537`, before the ranking fixes) |
| Data | v1 lexicon from `assets/lexicon-parts.json` (sha256 `50853561ce10…`), the dataset the apps ship | the same lexicon **plus** `direct_translations` (`build/direct/direct-translations.sqlite`, sha256 `60dab6cf5a47…`, 182.2 MB, 1,930,775 rows) |
| Lookup | `lookup_model.v1_targets`: English-sense pivot, as in `DictionaryStore.collectSenses` and `OfflineDictionary.swift` | `lookup_model.v2_targets`: direct rows first, then v1 per target language when a pair has none ("via English") |

The baseline is the original v1 lexicon, kept byte for byte in the source cache (`baseline/lexicon.sqlite`), so the comparison does not depend on rebuilt data. The evaluation covers all 56 directions between en, es, de, fr, it, hu, pt and tr, over the 2,000 most frequent words of each source language. The round trip uses the top 1,000.

Three references are used:

- **Held-out:** FreeDict deu-eng (Ding) and hun-eng, which the build never ingested. It is independent of both lookups and covers 4 directions. It is the only reference that is fair to both sides.
- **Consensus:** targets that at least two independent source families agree on. It is fair to v1 but **not** independent of v2.
- **OPUS:** the top 3 OpenSubtitles alignments. v2 uses these counts for ordering, so this reference favours v2.

## Headline

| Reference | Directions | Mean P@1 before → after | Mean P@3 before → after |
|---|---|---|---|
| heldout | 4 | 0.688 → 0.744 | 0.830 → 0.847 |
| consensus | 54 | 0.688 → 0.958 | 0.869 → 0.999 |
| opus | 56 | 0.545 → 0.706 | 0.702 → 0.740 |

- **P@1:** no direction lost P@1 against any reference.
- **P@3:** it fell only against OPUS, in 12 pairs involving Turkish, Hungarian, Italian or Portuguese; the largest drop is it→tr, −0.054. v2 keeps at most 3 targets, where v1 listed up to 6.
- **Coverage:** it rose or held in all 56 directions.
- **Via English:** on average 0.107 of answers fall back to English. Hungarian to non-English targets is 0.16–0.39, because Hungarian has the thinnest native data.
- **Word level:** on the top 500 words, against held-out ∪ consensus, 3,862 top-1 answers became correct and 250 became wrong, about 15 to 1.

## Held-out (independent) results

| Direction | n before/after | P@1 before → after | P@3 before → after |
|---|---|---|---|
| en → de | 1652/1754 | 0.736 → 0.788 | 0.858 → 0.881 |
| en → hu | 1296/1378 | 0.760 → 0.773 | 0.873 → 0.872 |
| de → en | 1325/1410 | 0.682 → 0.773 | 0.848 → 0.863 |
| hu → en | 880/925 | 0.574 → 0.642 | 0.741 → 0.771 |

## Round trip X → EN → X (top 1,000 words)

| Language | Before | After | Words both versions translate, before → after |
|---|---|---|---|
| es | 0.820 (n=745) | 0.870 (n=790) | not computed |
| de | 0.823 (n=729) | 0.868 (n=787) | not computed |
| fr | 0.848 (n=775) | 0.875 (n=825) | not computed |
| it | 0.833 (n=700) | 0.843 (n=756) | not computed |
| hu | 0.793 (n=608) | 0.871 (n=651) | not computed |
| pt | 0.843 (n=752) | 0.846 (n=793) | 0.843 → 0.864 |
| tr | 0.927 (n=550) | 0.903 (n=627) | 0.927 → 0.936 |

### Portuguese (and Turkish) round trip

The 200-word smoke run showed Portuguese falling from 0.92 to 0.86, which was treated as a regression to investigate. These are the results on the full 1,000 words:

| Language | Before (v1) | Run 1 | Run 2 (fixed) | Same words, before → run 1 → run 2 |
|---|---|---|---|---|
| pt | 0.843 | 0.840 | **0.846** | 0.843 → 0.862 → 0.864 |
| tr | 0.927 | 0.903 | 0.903 | 0.927 → 0.942 → 0.936 |

- **Portuguese no longer regresses.** After the ranking fix it is above the v1 baseline overall, and also on the words both versions translate.
- **The Turkish fall is a denominator effect.** v2 translates 77 more Turkish words than v1. These are rarer forms, and many of them fail the round trip. On the 550 words both versions translate, Turkish rises from 0.927 to 0.936.
- **Remaining pt losses (33 words):** most return the lemma for the inflected form, which the exact-form check counts as wrong, for example linda → beautiful → *lindo*. The rest are better forward answers that do not map back. For example, essa now gives "that", where v1 gave "catafalque".

## Ranking fixes (run 1 → run 2)

1. **Agreeing source families.** `direct_edges.score` adds 1.5 for each independent source family beyond the first. The families are the source edition, the target edition, English Wiktionary and FreeDict. A single source with OPUS counts no longer outranks a translation that several dictionaries agree on.
2. **Shared folded spellings.** Ranks are now assigned across all spellings that share one folded form, and the typed spelling earns a frequency bonus.
   - **Dropped:** a spelling is dropped when a well-attested spelling exists and it has only one source family plus either low confidence or only a proper-name sense. This removed 14,250 rows.
   - **Client query:** unchanged.

| Word → target | Run 1 top-1 | Run 2 top-1 |
|---|---|---|
| de *soll* → en | Austria (place name *Söll*) | debit (*Soll*); the verb *sollen* has no inflection link yet |
| de *zeit* → en | during | time |
| pt *altura* → en | time | height |
| pt *bebé* → es | churumbel | bebé |
| it *faccia* → tr | surat (rude) | yüz |
| pt *conseguir* → en | make it | make it (succeed and achieve follow) |
| pt *miúda* → en | shorty | shorty (no better-attested alternative) |

**Rank inversions** are (word, target) groups in the top 2,000 words whose rank-0 row has at least two fewer source families than an alternative. Both runs use the same measure:

| | en | es | de | fr | it | hu | pt | tr |
|---|---|---|---|---|---|---|---|---|
| Run 1 | 4.1% | 1.6% | 1.4% | 1.9% | 1.9% | 0.0% | 1.5% | 1.7% |
| Run 2 | 2.2% | 0.7% | 1.0% | 1.2% | 1.1% | 0.0% | 0.6% | 1.1% |

The inversions that remain are mostly rows with strong OPUS alignment counts.

**Run 1 → run 2:**

- **Mean P@1:**
  - held-out 0.740 → 0.744
  - consensus 0.937 → 0.959
  - OPUS 0.707 → 0.706
- **Directions more than 1 point below run 1:** only en → it against OPUS, 0.814 → 0.800.
- **Word level:** regressions fell from 361 to 250, and improvements rose from 3,645 to 3,862.

## Harmful senses

- **Hits from ordinary words into reviewed slurs: 0.**
  - The rank step blocked 6,705 edges into sensitive targets.
  - 24 edges still reach a listed slur, and all of them start from a slur, for example *Neger* → *nègre*. The policy allows these, so the source word can still be looked up.
- **Excluded senses are deleted, not just hidden.** The four `excludedSenses` are now deleted from the pack, common-dictionary and bundle data, rather than only filtered at runtime (`tests/language_packs_v2_test.py`).
- **Incident words** reach the animal or the colour, never a slur, in every direction (`test_harmful_incident_words_in_every_direction`). The incident words are es *mono*, pt *macaco*, es *gorila*, es *negro* and pt *preto*.

## Size against the ~25% budget

| Asset | Before | After | Growth |
|---|---|---|---|
| Language packs, all 8, database | 773.9 MB | 956.1 MB | +23.5% |
| Language packs, all 8, compressed | 256.8 MB | 317.0 MB | +23.4% |
| Android common dictionary (`assets/common-dictionary.amkdict`) | 23.5 MB | 27.3 MB | +16.1% |
| iOS bundle (`assets/bundled-dictionary.json`, cap 9 MB) | 7.92 MB | 8.44 MB | +6.6% |

Per pack, compressed: es +20.0%, en +16.9%, de +37.3%, fr +39.8%, it +23.2%, hu +15.4%, pt +23.2%, tr +21.8%.

The budget holds overall, but the **de and fr packs exceed 25% individually**, because their native editions are the richest. The owner accepted this on 25 November 2026.

The common dictionary first came out at +73% with two rows per direction for the top 20,000 forms. It was cut back to the rank-0 row for the top 5,000 forms per language.

## Final schema (confirmed)

```sql
CREATE TABLE direct_translations(src_lang TEXT,src_folded TEXT,src_word TEXT,tgt_lang TEXT,tgt_word TEXT,
 sense_id TEXT,sense_label TEXT,pos TEXT,rank INTEGER,source TEXT,confidence REAL,
 PRIMARY KEY(src_lang,src_folded,tgt_lang,src_word,tgt_word)) WITHOUT ROWID;
```

- **Lookup:** there is no separate index, because the primary-key prefix serves the lookup. Rows are ordered by `(src_word=?) DESC, rank, tgt_word`, with a retry from the inflection to its lemma.
- **Catalog:** pack catalog schema 2 is in `docs/language-packs-v2-candidate.json`. `assets/language-packs.json` stays at v1 until the `language-packs-v2` release is approved.
- **Common dictionary:** it holds the rank-0 rows for the top 5,000 forms per language.
- **iOS bundle:** it is schema 2 and has a `direct` map for the top 600 words per language.
- **Clients:** the Android and iOS client sessions were told this schema is final. iOS confirmed its client already matches.

## Known gaps

- **Verb forms without an inflection link**, such as de *soll* → *sollen*, fall back to a noun spelling. This needs an inflection fix, not a ranking fix.
- **The review workbooks in `build/review/` were built from run 1.** Rebuild them with `scripts/export-direct-review.py` before sending them to native reviewers.
- **Packs are not published.** `assets/language-packs.json` stays at v1 until the owner approves the `language-packs-v2` release.

## 10 worst regressions per direction

Top 500 words per source language. A regression means the v1 top-1 was in the reference (held-out ∪ consensus) and the v2 top-1 is not. Regressions are listed by word frequency. The full data is in `docs/translation-regressions-2026-11.json`.

| Direction | Regressed / improved | Most frequent regressions (word: before → after) |
|---|---|---|
| en → es | 10 / 70 | wanted: buscado → querido; found: fundar → encontrado; hold: bodega → espera; bit: bocado → poco; myself: me → yo mismo; saying: dicho → diciendo; phone: fono → teléfono; few: poco → pocas; worry: preocupación → preocuparse; set: conjunto → set |
| en → de | 7 / 58 | sir: Herr → Sir; ok: gut → meinetwegen; might: Macht → könnte; matter: Materie → Frage; saying: Sprichwort → Sagen; women: Frauen → Damenwelt; able: fähig → in der Lage |
| en → fr | 11 / 61 | these: celles-ci → ces; lot: lot → beaucoup; wanted: recherché → voulu; found: fonder → trouvé; used: occasion → utilisé; bit: mors → peu; matter: matière → question; few: peu → quelques; until: jusque → avant; its: son → ses |
| en → it | 9 / 75 | it: la → lo; are: ara → sono; from: di → da; lot: destino → molto; saw: sega → visto; since: da → da quando; alone: solo → da solo; myself: mi → me stesso; set: insieme → set |
| en → hu | 41 / 52 | to: -ni → hogy; it: fogó → ez; in: -ban → be; can: kanna → tud; so: úgy → szóval; right: jog → igaz; will: szándék → fog; look: pillantás → nézze; say: beleszólás → mond; need: szükség → kell |
| en → pt | 12 / 73 | down: penugem → baixo; mean: meio → dizer; sure: certo → claro; ever: de sempre → alguma vez; through: por → através; found: fundar → encontrado; together: junto → juntos; days: vida → dias; myself: me → mim mesmo; worry: preocupação → preocupar |
| en → tr | 14 / 86 | oh: aman → oh; them: onlar → onları; need: ihtiyaç → gerek; over: tamam → bitti; thank: teşekkür etmek → şükür; next: ertesi → gelecek; phone: aramak → telefon; few: az → birkaç; case: durum → dava; stuff: şey → şeyler |
| es → en | 9 / 93 | se: yourself → they; mira: sight → look; mal: disease → wrong; cierto: sure → true; dicho: saying → said; ustedes: you → you guys; llegar: arrive → reach; mas: but → else; habla: speech → speaking |
| es → de | 3 / 108 | esa: jener → diese; demasiado: zu viel → zu; suficiente: genügend → genug |
| es → fr | 1 / 96 | dicho: dicton → dit |
| es → it | 0 / 81 | – |
| es → hu | 0 / 5 | – |
| es → pt | 1 / 83 | sobre: envelope → sobre |
| es → tr | 1 / 59 | idea: düşünce → fikir |
| de → en | 6 / 62 | den: whom → the; dem: whom → to; leid: grief → unpleasant; davon: thereof → about it; rein: pure → in; daran: thereon → on it |
| de → es | 3 / 117 | gerade: recta → justo; rein: puro → adentro; kurz: breve → poco |
| de → fr | 1 / 113 | deshalb: donc → voilà pourquoi |
| de → it | 8 / 90 | los: destino → avanti; wieder: ancora → di nuovo; über: sopra → su; leid: dolore → noioso; wegen: a causa di → per; rein: puro → dentro; allein: solo → da solo; dank: ringraziamento → grazie a |
| de → hu | 2 / 33 | einfach: könnyű → egyszerű; zwei: kettő → két |
| de → pt | 10 / 86 | ihr: seu → vocês; vor: antes de → há; los: destino → acontecendo; ab: desde → a partir de; durch: por → através; paar: casal → poucos; wegen: por causa de → por; weit: largo → longe; woher: donde → de onde; etwa: aproximadamente → cerca |
| de → tr | 8 / 90 | sie: o → onu; selbst: kendi → kendim; natürlich: tabii → elbette; recht: hak → haklı; scheiße: bok → siktir; junge: oğlan → çocuk; wahr: gerçek → doğru; fall: hâl → dava |
| fr → en | 3 / 80 | entendu: OK → heard; parlé: colloquial → spoken; voici: here you are → this is |
| fr → es | 1 / 118 | une: portada → una |
| fr → de | 1 / 119 | sa: ihr → sein |
| fr → it | 2 / 103 | donc: dunque → quindi; envie: invidia → voglia |
| fr → hu | 0 / 69 | – |
| fr → pt | 2 / 101 | bonne: empregada → boa; putain: puta → caralho |
| fr → tr | 4 / 86 | pas: adım → değil; rien: hiç → hiçbir şey; aider: yardım etmek → yardım; exactement: tam → aynen |
| it → en | 7 / 94 | in: into → in; era: era → was; detto: saying → said; quindi: then → so; visto: visa → saw; ah: ha → ah; sacco: sack → lot |
| it → es | 1 / 80 | via: calle → fuera |
| it → de | 3 / 77 | nuovo: neu → Neue; appena: kaum → gerade; andato: vergangen → gegangen |
| it → fr | 1 / 104 | si: si → se |
| it → hu | 0 / 17 | – |
| it → pt | 1 / 57 | volta: abóbada → vez |
| it → tr | 1 / 47 | modo: kip → yol |
| hu → en | 23 / 48 | hogy: that → to; van: there is → have; te: thou → you; majd: then → later; talán: perhaps → maybe; köszönöm: thanks → thank you; hát: back → well; milyen: what → how; persze: of course → sure; baj: trouble → problem |
| hu → es | 0 / 4 | – |
| hu → de | 1 / 23 | áll: Kinn → steht |
| hu → fr | 1 / 40 | haza: patrie → maison |
| hu → it | 0 / 8 | – |
| hu → pt | 0 / 7 | – |
| hu → tr | 0 / 24 | – |
| pt → en | 6 / 88 | assim: thus → like this; boa: boa → good; chegar: arrive → get; cuidado: care → watch out; maior: major → greater; buscar: search → get |
| pt → es | 1 / 81 | nova: nova → nueva |
| pt → de | 5 / 89 | certo: sicher → richtig; nem: noch → auch nicht; embora: obwohl → weg; senhora: Frau → Dame; longe: fern → weit |
| pt → fr | 4 / 97 | até: jusque → même; nossa: mon Dieu → notre; altura: taille → moment; maior: majeur → plus grand |
| pt → it | 2 / 83 | era: epoca → era; atrás: indietro → dietro |
| pt → hu | 0 / 15 | – |
| pt → tr | 1 / 32 | número: sayı → numara |
| tr → en | 9 / 96 | artık: surplus → now; demek: say → mean; selam: greeting → hi; kimse: somebody → nobody; olmak: happen → be; ilgili: relevant → about; sağ: right → sağ; merak: curiosity → worry; ancak: but → however |
| tr → es | 0 / 53 | – |
| tr → de | 7 / 111 | şu: jener → diese; siz: Sie → ihr; eski: alt → Alte; hoş: angenehm → nett; merak: Neugier → Sorge; farklı: verschieden → anders; süre: Dauer → Weile |
| tr → fr | 4 / 104 | kimse: quelqu'un → personne; hala: tante → encore; çabuk: rapide → vite; boyunca: le long de → pendant |
| tr → it | 1 / 56 | insan: uomo → persona |
| tr → hu | 0 / 33 | – |
| tr → pt | 1 / 27 | insan: homem → humano |

Many of the listed regressions are shifts in register or idiom towards everyday usage, where both answers are defensible: well → *bueno*, right → *bien*, ok → *okay*.

## Reproduce

`<C>` is the source cache, `C:/Users/emili/Documents/Codex/AMK/direct-dictionary-cache`, outside the repo.

```
python -X utf8 scripts/build-direct-translations.py <C> <C>/baseline/lexicon.sqlite --work <C>/work.sqlite --skip-ingest
cp <C>/baseline/lexicon.sqlite build/language-packs/original.sqlite
python -X utf8 scripts/build-language-packs.py
python -X utf8 tests/language_packs_v2_test.py
cp <C>/baseline/lexicon.sqlite build/common-dictionary/pinned.sqlite
python -X utf8 scripts/build-android-common-dictionary.py
python -X utf8 scripts/build-ios-bundled-dictionary.py
python -X utf8 scripts/evaluate-translations.py <C> <C>/baseline/lexicon.sqlite build/direct/direct-translations.sqlite --work <C>/work.sqlite --words 2000
python -X utf8 scripts/evaluate-word-regressions.py <C> <C>/baseline/lexicon.sqlite build/direct/direct-translations.sqlite <C>/work.sqlite docs/translation-regressions-2026-11.json 500
```

Two more scripts are optional:

- `scripts/build-everyday-subset.py` builds the everyday subset; `docs/everyday-manifest.json` records its files, 19–31 MB each and not committed.
- `scripts/export-direct-review.py` builds the review workbooks, the top 5,000 words per language with a verdict column, in `build/review/`. `scripts/import-direct-review.py` turns the verdicts into overrides.
