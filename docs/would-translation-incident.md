# “would” → “In the winters” — 20 October 2026

## Cause and correction

The report was reproduced against the pinned library. English `would` had five
source senses. The highest-ranked sense (habitual past action) linked the literal
English example fragment `In the winters` to seven different target languages.
Other senses contained `We sat on the bench`, translated sentence fragments,
grammar descriptions and bound conditional suffixes. AMK trusted a populated
translation `word` field and ranked the broadest sense first. The UI faithfully
showed corrupt source data; it was not generating these strings or translating
the user's surrounding message over a network.

The current [Kaikki would record](https://kaikki.org/dictionary/English/meaning/w/wo/would.html)
still exposes these fragments. It is based on Wiktionary extraction, where usage
examples and grammatical explanations can be mistaken for translation terms.
The reduced real-source regression fixture records its URL, date and SHA-256.
Wiktionary/Kaikki attribution and CC BY-SA 4.0 apply to the fixture.

`would` is an auxiliary whose equivalent depends on the clause. The repair does
not invent a universal word substitution. Android and iOS display “This word
needs sentence context”, retaining the original word. Reviewed cross-language
edges for this source headword are removed from downloadable packs. Suggestions
and personal vocabulary remain available. Explicit personal meanings bypass the
dictionary lookup guard. Import and packaged-policy tests prevent reintroduction.

## Wider verification

The new full-library audit checks copied phrases across target languages,
sentence punctuation, long sentence fragments, and grammar instructions in
translation fields. The initial scan covered 928,745 links and 161,114 senses.
It flagged 6,104 rows across 2,595 senses. These are review candidates, not 2,595
proven errors: proper names, shared phrases, borrowings and genuine longer
translations can trigger the same patterns. The audit never deletes data.

Source review also confirmed instruction text under `will` and example pointers
under `-fold`. Exact reviewed edges are rejected while valid senses such as
`will` → German `werden` remain. Existing Coptic/hola safeguards are retained.
No source check is labeled as native-speaker approval.

To repeat on a prepared complete database:

```powershell
python scripts/audit-translation-contamination.py build/language-packs/original.sqlite
python tests/translation_contamination_test.py
python tests/translation_quality_test.py
python scripts/repair-language-packs.py
python tests/language_packs_test.py
```

Review the CSV against source entries. Add only confirmed decisions to
`translation-reviews.json`, rerun import/pack regressions, then produce a new
immutable release. The importer and repair step both apply the same decisions.
CI runs the source regression suite on relevant changes. These checks detect
this class of extraction error; they do not establish semantic accuracy for the
entire library or replace native-language review.

Legacy bundled chunks remain historical inputs in Git; RC12 excludes them from
app packages. The application guard also protects against stale dictionaries.
