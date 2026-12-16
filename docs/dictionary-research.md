# AMK 1.0.0-rc2 dictionary sources and accuracy

The previous English-spelling pivot was replaced. It could combine unrelated
meanings (for example traffic and playground senses of roundabout). The current
library keeps translations inside an explicitly labeled sense of one source entry.
The entry, language, part of speech, etymology number and translation sense label
define the group. No joining of separate entries merely by English spelling occurs.
Nested translation lists and top-level lists both use each translation's own sense
label; extraction disambiguation hints do not override that label. Unlabeled
translations are skipped. Missing targets are not filled from another meaning.

## Source and reproducibility

[Kaikki](https://kaikki.org/dictionary/English/index.html) publishes structured
English Wiktionary entries extracted with
[Wiktextract](https://github.com/tatuylonen/wiktextract). AMK uses eight language
subsets of the English Wiktionary 2026-09-02 dump, extracted 2026-10-03. Pinned
download URLs, SHA-256 hashes and dates are in lexicon-sources.json. Build scripts,
data hashes, six part hashes and language counts are committed. Rebuilding requires
the exact snapshots; a later mutable download is rejected if its hash changes.
Subtitle frequency lists from the earlier import remain ranking signals; their
URLs and checksums are retained in dictionary-manifest.json. They do not establish
translation correctness or override lexical capitalization. FreeDict data are not
part of this candidate's database.

[Wiktionary attribution/license terms](https://en.wiktionary.org/wiki/Wiktionary%3ACopyrights)
and contributor access links accompany the app in assets/licenses/WIKTIONARY-NOTICE.txt,
AMK-DATA-NOTICE.txt and CC-BY-SA-4.0.txt. Origin notes retain source text, with a
3,000-character limit and continuation notice. Source page names are stored.
No generated etymology or guessed translation is added.

## Coverage and checks

1,718,904 word forms: DE 174,823; EN 635,580; ES 168,114; FR 151,419;
HU 120,253; IT 214,271; PT 141,690; TR 112,754. There are 161,114 sense groups and
474,802 sourced etymology notes. French translation terms rose from 13,446 in
the earlier pivot library to 127,875 in this library; coverage is still finite.

Package checks reconstruct all six parts, verify every part/database hash,
SQLite integrity and index use, confirm source membership, and trace 152 source
sense groups from committed real-entry fixtures. Ten importer regressions verify
homonym separation, nested translations, missing labels and dialect priorities.
Tests use actual source entries for roundabout, bank, light and coffee. The first
traffic roundabout sense yields rotonda / Kreisverkehr / rond-point / rotonda /
körforgalom / rotunda, with regional alternatives available. The French traffic
meaning was independently checked against
[Cambridge's roundabout entry](https://dictionary.cambridge.org/us/dictionary/english-french/roundabout);
Cambridge data are not bulk imported or redistributed.

Within a sense, standard usage precedes marked dialect/rare alternatives, then
frequency ranks choices. Available regional/usage notes appear alongside alternate
words. The user can choose a different sense by tapping the original word. Proper
names and German nouns use the source's native casing, while ambiguous common/name
spellings remain choices. Not every person, place, multiword name or inflected form
is covered; personal vocabularies let users explicitly save missing spellings.

This removes a known class of cross-sense errors; it does not prove every community
entry or extraction correct. Public launch still needs fluent review in all eight
languages, focusing on false friends, slang, regional variants, capitalization and
multiword expressions. Desktop timing is not a phone performance benchmark.

## Online option

Android's explicit Google Translate screen opens Google's HTTPS site only after
the user reviews the text and target and taps Open. AMK has no INTERNET permission,
API key, automatic translation request or returned in-strip online result. Direct
Cloud Translation integration would require an authenticated backend, billing,
consent/privacy design and separate implementation; it is not enabled in this build.
