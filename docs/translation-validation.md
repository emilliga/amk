# Translation validation and the hola incident — 15 October 2026

## Verified cause

RC2's pinned Kaikki snapshot contains the English Coptic noun, sense `language`,
with Spanish `Hola` alongside legitimate `copto`. The source evidence fixture is
tests/fixtures/hola-source-evidence.json; source hashes are in lexicon-sources.json.
The Spanish headword hola is an interjection with greeting glosses. AMK imported
the erroneous edge, then its broad noun-first sense priority put Coptic above the
greeting. Case-insensitive lookup also matched sentence-initial Hola.

[Cambridge hola](https://dictionary.cambridge.org/us/dictionary/spanish-english/hola)
confirms the greeting. The [current Coptic page](https://en.wiktionary.org/wiki/Coptic)
lists the appropriate Spanish Coptic equivalents. This establishes a bad edge in
our pinned input; it does not establish whether the historical cause was editing,
extraction or postprocessing. No source history investigation or upstream report
has been made.

RC3 removes only the Coptic→Spanish Hola edge, preserving copto and legitimate
Coptic translations. The Spanish greeting lookup has an evidence-backed greeting
default. Both Android and iOS use native headword grammatical support before the
old part-of-speech priority. Grammar mismatches are demoted, not globally removed:
translation legitimately changes word class in some languages.

## What the previous checks missed

Checksums, source membership and correctly grouped labels cannot establish that
an input translation is true. A false source edge can pass all three. Our previous
tests covered selected meanings such as roundabout/bank/coffee and prefix ranking;
they did not test the complete Hola lookup path. New packaged-data regressions
execute the actual Android SQL for hola, Hola and HOLA, assert the greeting,
check equivalents across all eight languages and preserve legitimate Coptic.
The iOS lookup uses the same rules, but iOS runtime testing still requires Xcode.

## Present evidence and limits

translation-audit.json records the whole-library scan and coverage per language.
Native grammatical support is a consistency signal, not a semantic accuracy score.
Common-word mismatches are prioritized in translation-review-queue.csv. These are
suspicions, not confirmed errors; no audit flag is automatically deleted. A phrase
or a grammatical transformation can be valid despite a flag. A wrong translation
with matching grammar can still evade the scan.

translation-reviews.json is the versioned correction ledger. Its present status
is `source_checked`, not `native_speaker_reviewed`. There are currently zero
native-speaker approvals. No bulk proprietary dictionary data are imported.

## Workflow for the remaining vocabulary

1. Prioritize the most common 1,000 lookup words per language, then expand to 5,000.
   Check each sense, target equivalent, register and region. Include phone greetings,
   false friends, slang and inflections; examples must distinguish competing senses.
2. Compare against an independent editorial dictionary. Two sites repackaging the
   same Wiktionary data are not independent confirmation. Publisher reference
   checks establish individual decisions; bulk data integration needs appropriate
   redistribution rights. Keep URLs, dates and source versions with each decision.
3. Have fluent bilingual reviewers approve each target and sense, with a second
   review for ambiguous/disputed entries. Record actual reviewer/date/evidence;
   do not turn machine agreement into a human approval label. Independent greeting
   references used for the regression include
   [Collins](https://www.collinsdictionary.com/dictionary/english-portuguese/hello)
   and [Lingea Hungarian](https://szotar.lingea.hu/angol-magyar/hello).
4. Promote confirmed decisions to translation-reviews.json and add a regression
   for the full lookup/replacement behavior. Preserve alternatives that are valid
   in another sense or region. Keep unknown and unreviewed separate from rejected.
5. Track held-out accuracy by language pair and sense; separately report missing
   translations, wrong defaults and wrong equivalents. Sample the long tail as well
   as everyday words. A finite benchmark cannot prove every entry correct.
6. Before public launch, require native review of the common core, resolution of
   serious flags and phone acceptance. Consider a future explicit reviewed-only
   mode; it is not implemented by this patch. Broader vocabulary remains source
   derived, so the app must not be described as fully validated yet.

## Running the audit

After building the pinned lexicon, run `python scripts/audit-translations.py
<external-snapshot-cache> --apply`. It constructs native grammatical evidence,
applies narrowly scoped reviewed corrections, exports coverage/review candidates
and repacks the working database. Future full imports also apply the ledger.
Keep snapshots/build caches outside Git. Treat the CSV as a generated candidate
queue: preserve completed reviewer decisions in the versioned ledger before
regenerating. Do not count presence of a translation link as correct coverage.
