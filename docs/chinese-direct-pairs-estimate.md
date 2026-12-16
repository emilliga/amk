# Estimate: direct Chinese pairs from the native zh Wiktionary · 28 November 2026

An estimate only; nothing is built. The figures were read on 28 November 2026 from the Kaikki indexes (dumps of 30 October 2026).

## Today

- zh-Hans and zh-Hant are schema-1 script packs built from CC-CEDICT.
- Every translation to or from Chinese goes through English: es→zh, for example, uses the English senses.
- There are no direct pairs.

## Sources

| Source | Size | What it gives |
|---|---|---|
| Native Chinese Wiktionary extract | 234 MB compressed, 3.44 million senses | 漢語 headwords (312,000 senses, plus 83,000 under 官話) with translation tables. Foreign headwords with Chinese glosses: it 204,000 senses, es 172,000, de 156,000, pt 121,000 + 35,000, ru 98,000 + 94,000, fr 101,000 + 87,000, pl 35,000, nl 16,000, cs 15,000, tr 9,000, el 8,000, la 180,000 + 9,000 |
| English Wiktionary Chinese entries | 309,000 word forms | Chinese→English glosses and English→Chinese tables, which are already used for the current English senses |
| OPUS OpenSubtitles 2018 | | zh_cn and zh_tw alignments with all 12 pack languages, for ranking |
| FrequencyWords | | zh_cn and zh_tw lists |
| CC-CEDICT | | Already pinned. It pairs Traditional and Simplified spellings, which links the two scripts |

## Data quality

- **X→zh:** good for es, de, fr, it, pt and ru, because the Chinese edition glosses those languages' words with Chinese words. Expect quality similar to P4 phase 2.
- **zh→X:** medium. It comes from the Chinese edition's translation tables, which are thinner than the European editions, and from reversed X→zh edges.
- **Weaker targets:** hu, tr, cs and nl, closer to Hungarian today.
- **Labels and pronunciations:** sense labels would be in Chinese, and the edition has many 成語 idioms and readings.
- **Glosses:** they are often short definitions, not single words, so the gloss cleaner needs a Chinese rule. There are no commas or semicolons as separators; the separators are `、` and `；`.
- **Check:** CEDICT can be held out as an independent zh→en reference.

## Can zh-Hans and zh-Hant share one table?

Yes, and they should.

- The edition mixes headwords in both scripts and lists the other-script form under `forms`. CEDICT gives the same pairing.
- A single `zh` direct table would hold each edge once, keyed by both spellings. A Traditional and a Simplified row would point at the same targets.
- Two separate tables would double the size for no gain.
- **App side:** both script packs would read one shared `zh-direct` pack. Alternatively, each would carry rows only for its script; that costs about 1.6× rather than 2× because many words are the same in both scripts.

## Size

| Item | Size |
|---|---|
| Shared zh direct table | about 25–40 MB compressed |
| Existing word packs | about +2.5% each, for zh as a new target |
| Whole catalog | about +45–60 MB |

## Effort

| Part | Effort | What it covers |
|---|---|---|
| Data | 2–3 days | A Chinese gloss cleaner, the script mapping, word segmentation for gloss splitting, the CEDICT hold-out evaluation, and the safety review of Chinese slurs, which the sensitive-terms list doesn't cover yet |
| App | 1–2 days | A shared pack (or per-script rows), moving zh to schema 2, the lookup by committed word and not by keystroke, and a device check |

## Recommendation

It's feasible, and worth doing after Greek and Latin ship.

- Build one shared table for both scripts.
- Ask the owner first whether zh→X matters as much as X→zh. X→zh is the stronger direction.
