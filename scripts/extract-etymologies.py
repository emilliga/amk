"""Stage sourced origin notes per language from the pinned Kaikki dumps (step 1 of language-packs-v7).

Writes <out>/<lang>.sqlite with every lemma entry's etymology from the English edition and the
native edition, in Wiktionary page order, never-target paragraphs already dropped:

  words(edition, word, folded, pos, position, text)        position: entry order on the word's page
  names(edition, word, folded, kind, position, text)       kind from etymology_enrichment.name_kind
  meta(key, value)                                         dump files and SHA-256

Nothing is capped or filtered for placeholders here: patch-etymology-packs.py does that, so the
rules can change without a new pass. Each language is one resumable unit (rerun skips finished ones).

  python -X utf8 scripts/extract-etymologies.py --cache <cache> --out build/etymology-v7 [--only es de] [--jobs 6]
"""
import argparse, gzip, hashlib, json, os, pathlib, sqlite3, sys, time
from concurrent.futures import ProcessPoolExecutor

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
import direct_edges, origin_order, etymology_enrichment as ee

LANGUAGES = ['en', 'es', 'de', 'fr', 'it', 'hu', 'pt', 'tr', 'ru', 'pl', 'nl', 'cs', 'el', 'la', 'hi', 'sa', 'ja']
PIN_FILES = ['docs/direct-sources.json', 'docs/new-language-sources.json', 'docs/new-language-sources-el-la.json',
             'docs/new-language-sources-v8.json']


def pins():
    out = {}
    for name in PIN_FILES:
        data = json.loads((ROOT / name).read_text(encoding='utf-8'))
        for item in (data if isinstance(data, list) else data.get('sources', [])):
            if str(item.get('file', '')).startswith('kaikki/') and item.get('sha256'): out[item['file']] = item['sha256']
    return out


def dumps(code, pinned):
    """[(edition, file)] for a language: the English edition, then the native edition when pinned."""
    found = [('en', f'kaikki/en-{code}.jsonl.gz')]
    if f'kaikki/{code}-extract.jsonl.gz' in pinned: found.append((code, f'kaikki/{code}-extract.jsonl.gz'))
    return found


def sha256(path):
    with open(path, 'rb') as handle: return hashlib.file_digest(handle, 'sha256').hexdigest()


def stage(code, cache, out_dir):
    target = pathlib.Path(out_dir) / f'{code}.sqlite'
    if target.exists():
        with sqlite3.connect(target) as db:
            if db.execute("SELECT value FROM meta WHERE key='complete'").fetchone(): return code, 'already staged'
    partial = target.with_suffix('.partial'); partial.unlink(missing_ok=True)
    pattern = origin_order.never_target_pattern(); pinned = pins(); t0 = time.time()
    db = sqlite3.connect(partial)
    db.executescript('''CREATE TABLE words(edition TEXT, word TEXT, folded TEXT, pos TEXT, position INTEGER, text TEXT);
                        CREATE TABLE names(edition TEXT, word TEXT, folded TEXT, kind TEXT, position INTEGER, text TEXT);
                        CREATE TABLE meta(key TEXT PRIMARY KEY, value TEXT);''')
    counts = {}
    for edition, file in dumps(code, pinned):
        path = pathlib.Path(cache) / file
        digest = sha256(path)
        if digest != pinned[file]: raise SystemExit(f'{path} does not match its pinned SHA-256')
        db.execute('INSERT INTO meta VALUES(?,?)', (f'{edition}:file', file)); db.execute('INSERT INTO meta VALUES(?,?)', (f'{edition}:sha256', digest))
        seen = {}; words = []; names = []; blocked = 0
        with gzip.open(path, 'rt', encoding='utf-8') as stream:
            for line in stream:
                entry = json.loads(line)
                if entry.get('lang_code', code) != code: continue
                head = (entry.get('word') or '').strip(); pos = entry.get('pos', '')
                if not head or not (pos in ee.WORD_POS or pos in ee.NAME_POS): continue
                raw = entry.get('etymology_texts') or entry.get('etymology_text')
                text = ee.entry_texts(entry, pattern, origin_order.clean)
                if raw and not text: blocked += 1
                if not text: continue
                at = seen[head] = seen.get(head, -1) + 1
                if pos in ee.NAME_POS:
                    names.append((edition, head, direct_edges.fold(head), ee.name_kind(entry) or '', at, text))
                elif ee.is_lemma_entry(entry):
                    words.append((edition, head, direct_edges.fold(head), pos, at, text))
        db.executemany('INSERT INTO words VALUES(?,?,?,?,?,?)', words); db.executemany('INSERT INTO names VALUES(?,?,?,?,?,?)', names)
        counts[edition] = {'words': len(words), 'names': len(names), 'blocked': blocked}
    db.execute("INSERT INTO meta VALUES('counts',?)", (json.dumps(counts),)); db.execute("INSERT INTO meta VALUES('complete','1')")
    db.commit(); db.close(); os.replace(partial, target)
    return code, {'counts': counts, 'seconds': round(time.time() - t0)}


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('--cache', required=True); parser.add_argument('--out', default=str(ROOT / 'build/etymology-v7'))
    parser.add_argument('--only', nargs='*'); parser.add_argument('--jobs', type=int, default=6)
    args = parser.parse_args()
    pathlib.Path(args.out).mkdir(parents=True, exist_ok=True)
    codes = args.only or LANGUAGES
    codes = sorted(codes, key=lambda c: c != 'en')  # the largest dump first
    with ProcessPoolExecutor(args.jobs) as pool:
        for code, result in pool.map(stage, codes, [args.cache] * len(codes), [args.out] * len(codes)):
            print(json.dumps({'language': code, 'result': result}, ensure_ascii=False), flush=True)
