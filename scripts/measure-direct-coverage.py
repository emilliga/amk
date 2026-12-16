"""Share of frequent source words that get a direct (non-pivot) translation, per direction.

Usage: python -X utf8 scripts/measure-direct-coverage.py <lexicon.sqlite> <direct-translations.sqlite> [out.json]

A word is covered for a direction when the app's direct lookup returns at least one row:
rows for its folded form, or, when there are none, for one of its inflection lemmas
(the same rule as lookup_model.direct_targets and the Android/iOS clients). Words are
the top N distinct vocabulary forms of the source language by frequency rank. Words
without direct rows fall back to the English-sense pivot ("via English").
"""
import collections, json, pathlib, sqlite3, sys

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
from lookup_model import fold

from direct_edges import LANGS  # noqa: E402
TOPS = (1000, 5000, 20000)


def measure(lexicon_path, direct_path):
    lexicon = sqlite3.connect(f'file:{lexicon_path}?mode=ro', uri=True)
    direct = sqlite3.connect(f'file:{direct_path}?mode=ro', uri=True)
    keys = collections.defaultdict(set)  # (src_lang, tgt_lang) -> folded source words with rows
    for src, folded, tgt in direct.execute('SELECT DISTINCT src_lang,src_folded,tgt_lang FROM direct_translations'):
        keys[(src, tgt)].add(folded)
    out = {}
    for src in LANGS:
        words = []; seen = set()
        for (word,) in lexicon.execute('SELECT word FROM vocabulary WHERE language=? ORDER BY rank', (src,)):
            if word in seen: continue
            seen.add(word); words.append(word)
            if len(words) >= max(TOPS): break
        lemmas = collections.defaultdict(list)
        for folded, lemma in lexicon.execute('SELECT folded,lemma FROM inflections WHERE language=?', (src,)):
            lemmas[folded].append(fold(lemma))
        for tgt in LANGS:
            if tgt == src: continue
            have = keys[(src, tgt)]
            covered = [fold(w) in have or any(l in have for l in lemmas.get(fold(w), ())) for w in words]
            out[f'{src}>{tgt}'] = {str(n): round(sum(covered[:n]) / min(n, len(covered)), 4) for n in TOPS}
    return out


def main():
    result = measure(sys.argv[1], sys.argv[2])
    text = json.dumps(result, indent=1)
    if len(sys.argv) > 3: pathlib.Path(sys.argv[3]).write_text(text + '\n', encoding='utf-8')
    for direction, row in result.items():
        print(direction, ' '.join(f'{n}:{v:.0%}' for n, v in row.items()))


if __name__ == '__main__':
    main()
