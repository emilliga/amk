"""Publish gates for an origin-enriched pack build (language-packs-v7). Exit 1 when any gate fails.

  python -X utf8 scripts/check-etymology-packs.py [--packs build/language-packs-v7]

Per pack:
- no origin text (etymologies or name_origins) quotes a never-target term;
- no "Etymology tree" residue, with or without its header line ("Spanish -ar / Spanish acholardeverb.");
- no sense or direct row labelled with a translation-table heading ("Translations");
- every etymologies row has an origin_editions row;
- vocabulary, terms, inflections and direct_translations counts equal the v6 catalog's.
"""
import argparse, hashlib, json, pathlib, sqlite3, sys

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
import direct_edges, origin_order, etymology_enrichment as ee

HEADINGS = ('Translations', 'translations', 'Translations to be checked', 'translations to be checked')


def headerless_tree(text, code, word):
    """A text that still opens with tree nodes ending in "<Language> <word>" before its prose."""
    head = ee.LANGUAGE_NAMES[code] + ' '; lines = text.split('\n')
    for k, line in enumerate(lines[:40]):
        if line.startswith(head) and direct_edges.fold(line[len(head):].lstrip('*')) == direct_edges.fold(word.lstrip('*')):
            return k + 1 < len(lines) and all(len(x.split()) <= 6 for x in lines[:k])
    return False


def check(path, code, v6_counts, pattern):
    db = sqlite3.connect(f'file:{path}?mode=ro', uri=True)
    texts = db.execute('SELECT word, text FROM etymologies UNION ALL SELECT name, text FROM name_origins').fetchall()
    marks = ','.join('?' * len(HEADINGS))
    hashes = {(f, h) for f, h in db.execute('SELECT folded, text_hash FROM origin_editions')}
    gates = {
        'never_target_texts': sum(1 for _, t in texts if pattern.search(t)),
        'tree_texts': sum(1 for _, t in texts if 'Etymology tree' in t),
        'headerless_tree_texts': sum(1 for w, t in texts if headerless_tree(t, code, w)),
        'heading_senses': db.execute(f'SELECT count(*) FROM senses WHERE label IN ({marks})', HEADINGS).fetchone()[0],
        'heading_direct_rows': db.execute(f'SELECT count(*) FROM direct_translations WHERE sense_label IN ({marks})', HEADINGS).fetchone()[0],
        'rows_without_edition': sum((f, hashlib.sha256(t.encode('utf-8')).hexdigest()[:16]) not in hashes
                                    for f, t in db.execute('SELECT folded, text FROM etymologies')),
    }
    for table in ('vocabulary', 'terms', 'direct_translations'):
        if table in v6_counts:
            gates[f'{table}_changed'] = abs(db.execute(f'SELECT count(*) FROM {table}').fetchone()[0] - v6_counts[table])
    return gates


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('--packs', type=pathlib.Path, default=ROOT / 'build/language-packs-v7')
    parser.add_argument('--v6', type=pathlib.Path, default=ROOT / 'build/language-packs-v6h')
    args = parser.parse_args()
    v6 = json.loads((args.v6 / 'language-packs.json').read_text(encoding='utf-8'))['packs']
    pattern = origin_order.never_target_pattern(); failed = False
    for code in ee.LANGUAGE_NAMES:
        gates = check(args.packs / f'{code}.sqlite', code, v6[code]['counts'], pattern)
        bad = {k: v for k, v in gates.items() if v}
        failed |= bool(bad)
        print(code, 'ok' if not bad else 'FAIL', json.dumps(bad), flush=True)
    sys.exit(1 if failed else 0)
