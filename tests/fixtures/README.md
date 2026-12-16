# Source-entry regression fixtures

lexicon-senses.jsonl contains selected real English Wiktionary entries from the
Kaikki snapshots pinned in docs/lexicon-sources.json. Only fields needed for sense
grouping tests and the seven AMK languages are retained; extraction hints are kept
to verify they cannot overwrite translation sense labels. Entries preserve source
headwords and sense labels. See assets/licenses/WIKTIONARY-NOTICE.txt and
CC-BY-SA-4.0.txt for attribution/license and contributor/source access. Fixtures
are data tests, not a comprehensive linguistic review.

The separate tests/hola-candidates.tsv fixture is an actual vocabulary query from the RC2 packaged database for the folded prefix hola. Its ranks are traced to the pinned frequency snapshots. It verifies common literal hola wins and rare accent variants do not crowd the top matches.

The refreshed mes-candidates.tsv fixture includes up to 60 real vocabulary candidates per each of the eight languages from the same RC2 database.

hola-source-evidence.json preserves the actual erroneous Coptic→Spanish Hola translation and Spanish hola greeting glosses from the pinned Kaikki snapshots. Fields are reduced for regression/provenance. CC BY-SA 4.0 contributor/source credits are in assets/licenses/WIKTIONARY-NOTICE.txt.
