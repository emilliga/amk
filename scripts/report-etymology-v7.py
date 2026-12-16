"""Coverage before and after, size per pack, and spot checks against the source dumps (step 3 of v7).

  python -X utf8 scripts/report-etymology-v7.py --cache <cache> [--before build/language-packs-v6h] [--after build/language-packs-v7]

Spot checks: 20 random added rows per language (14 word origins, 6 name origins, fixed seed).
Each must appear verbatim (minus the cap's trailing " …") in the etymology of an entry with the
same headword in the dump of the edition it is labelled with, in that language. Writes
docs/etymology-v7-report.json and prints the samples for reading.
"""
import argparse, collections, gzip, hashlib, json, pathlib, random, sqlite3, sys
from concurrent.futures import ProcessPoolExecutor

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
import direct_edges

LANGUAGES = ['en', 'es', 'de', 'fr', 'it', 'hu', 'pt', 'tr', 'ru', 'pl', 'nl', 'cs', 'el', 'la']


def coverage(path, code):
    db = sqlite3.connect(f'file:{path}?mode=ro', uri=True)
    have = {f for (f,) in db.execute('SELECT DISTINCT folded FROM etymologies WHERE language=?', (code,))}
    lemmas = collections.defaultdict(set)
    for f, l in db.execute('SELECT folded, lemma FROM inflections WHERE language=?', (code,)): lemmas[f].add(direct_edges.fold(l))
    words = [f for f, _ in db.execute('SELECT folded, min(rank) r FROM vocabulary WHERE language=? GROUP BY folded ORDER BY r', (code,))]
    own = lambda f: f in have
    effective = lambda f: f in have or any(l in have for l in lemmas.get(f, ()))
    share = lambda test, items: round(sum(map(test, items)) / len(items), 4)
    return {'top5000_own': share(own, words[:5000]), 'top5000_effective': share(effective, words[:5000]),
            'all_own': share(own, words), 'all_effective': share(effective, words), 'words': len(words)}


def samples(before, after, code):
    """20 rows added in v7: 14 word origins and 6 name origins, fixed seed."""
    db = sqlite3.connect(f'file:{after}?mode=ro', uri=True); rng = random.Random(7); added = []
    editions = {(f, h): e for f, h, e in db.execute('SELECT folded, text_hash, edition FROM origin_editions WHERE language=?', (code,))}
    v6 = sqlite3.connect(f'file:{before}?mode=ro', uri=True)
    old = {(f, t) for f, t in v6.execute('SELECT folded, text FROM etymologies WHERE language=?', (code,))}
    for folded, word, text in db.execute('SELECT folded, word, text FROM etymologies WHERE language=?', (code,)):
        if (folded, text) in old: continue
        added.append(('word', word, text, editions[(folded, hashlib.sha256(text.encode('utf-8')).hexdigest()[:16])], ''))
    names = [('name', n, t, e, k) for n, t, e, k in db.execute('SELECT name, text, edition, kind FROM name_origins WHERE language=?', (code,))]
    added.sort(); names.sort()
    return rng.sample(added, min(14, len(added))) + rng.sample(names, min(6, len(names)))


def verify(code, cache, picks):
    """Each pick: does its text appear in the labelled edition's dump, under the same headword?"""
    need = collections.defaultdict(list)
    for i, (_, word, text, edition, _) in enumerate(picks): need[(edition, word)].append(i)
    found = [False] * len(picks)
    for edition in {e for e, _ in need}:
        file = pathlib.Path(cache) / ('kaikki/' + (f'en-{code}.jsonl.gz' if edition == 'en' else f'{code}-extract.jsonl.gz'))
        with gzip.open(file, 'rt', encoding='utf-8') as stream:
            for line in stream:
                entry = json.loads(line); word = entry.get('word')
                if (edition, word) not in need or entry.get('lang_code', code) != code: continue
                raw = '\n\n'.join(t for t in (entry.get('etymology_texts') or [entry.get('etymology_text') or '']) if t)
                for i in need[(edition, word)]:
                    body = picks[i][2][:-2] if picks[i][2].endswith(' …') else picks[i][2]
                    if all(part.strip() in raw for part in body.split('\n\n')): found[i] = True
    return found


def one(code, cache, before, after):
    result = {'before': coverage(before / f'{code}.sqlite', code), 'after': coverage(after / f'{code}.sqlite', code)}
    picks = samples(before / f'{code}.sqlite', after / f'{code}.sqlite', code)
    ok = verify(code, cache, picks)
    result['spot_checks'] = [{'kind': k, 'headword': w, 'edition': e, 'name_kind': nk, 'text': t[:400], 'in_source': f}
                             for (k, w, t, e, nk), f in zip(picks, ok)]
    return code, result


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('--cache', required=True)
    parser.add_argument('--before', type=pathlib.Path, default=ROOT / 'build/language-packs-v6h')
    parser.add_argument('--after', type=pathlib.Path, default=ROOT / 'build/language-packs-v7')
    parser.add_argument('--only', nargs='*'); parser.add_argument('--jobs', type=int, default=6)
    parser.add_argument('--out', type=pathlib.Path, default=ROOT / 'docs/etymology-v7-report.json', help='v8: docs/etymology-v8-report.json')
    args = parser.parse_args()
    codes = args.only or LANGUAGES
    out_path = args.out
    report = json.loads(out_path.read_text(encoding='utf-8')) if out_path.exists() else {}
    patch = json.loads((args.after / 'etymology-report.json').read_text(encoding='utf-8'))
    with ProcessPoolExecutor(args.jobs) as pool:
        for code, result in pool.map(one, codes, [args.cache] * len(codes), [args.before] * len(codes), [args.after] * len(codes)):
            result['patch'] = patch[code]; report[code] = result
            out_path.write_text(json.dumps(report, ensure_ascii=False, indent=1) + '\n', encoding='utf-8')
            checks = result['spot_checks']
            print(code, json.dumps({'before': result['before'], 'after': result['after'], 'in_source': f"{sum(c['in_source'] for c in checks)}/{len(checks)}"}), flush=True)
