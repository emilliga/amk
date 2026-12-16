"""Export the most frequent word forms per language for the typo and language tests.

Usage: python scripts/export-common-words-fixture.py [--max-rank N] [--output PATH] <db.sqlite> [<db.sqlite> ...]
Each database has the language packs' vocabulary table: one combined lexicon, or one
pack per language (for example build/language-packs/*.sqlite). Writes gzip text with
tab-separated language, word, folded, rank lines, sorted by language, rank and word.
"""
import argparse, gzip, pathlib, sqlite3
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('databases', nargs='+', type=pathlib.Path)
parser.add_argument('--max-rank', type=int, default=5000)
parser.add_argument('--output', type=pathlib.Path, default=pathlib.Path(__file__).resolve().parents[1] / 'tests/fixtures/common-words.tsv.gz')
args = parser.parse_args()
rows = set()
for source in args.databases:
    db = sqlite3.connect(f'file:{source.resolve().as_posix()}?mode=ro', uri=True)
    rows.update(db.execute('SELECT language, word, folded, rank FROM vocabulary WHERE rank < ? AND language IN '
                           "('es','en','de','fr','it','hu','pt','tr')", (args.max_rank,)).fetchall())
    db.close()
ordered = sorted(rows, key=lambda r: (r[0], r[3], r[1]))
text = ''.join(f'{l}\t{w}\t{f}\t{r}\n' for l, w, f, r in ordered if '\t' not in w and '\n' not in w)
with gzip.GzipFile(filename=str(args.output), mode='wb', mtime=0) as out:
    out.write(text.encode('utf-8'))
print(f'{len(ordered)} rows below rank {args.max_rank} -> {args.output} ({args.output.stat().st_size} bytes)')
