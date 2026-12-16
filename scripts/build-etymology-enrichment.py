"""Enrich a published pack's origins (language-packs-v10 candidate): missing origin notes and descendants, from English Wiktionary.

  python -I -X utf8 scripts/build-etymology-enrichment.py <source-cache> --code <code> [--published <dir>] [--out build/language-packs-v10]

Owner, 13 Dec 2026: "let's enrich our etimologies repertoires for all the languages". Generalises the Latin enrichment
(scripts/build-latin-enrichment.py, origins and descendants only):
- an origin note (English Wiktionary's etymology, up to 600 characters) for each vocabulary lemma that had none;
- "Descendants: ..." appended to the word's first origin note: AMK languages only, one word per language (the first inherited
  word Wiktionary lists, regional and dialectal forms skipped, else a borrowing), at most 8.
The base is the v10 candidate when one exists (hu, la), else the published pack (hash-checked against
assets/language-packs.json). Sources: kaikki/en-<code>.jsonl.gz, pinned in any docs/*sources*.json file. Output:
<out>/<code>.sqlite(.gz), the entry in <out>/language-packs.json and docs/language-packs-v10-candidate.json, and
<out>/<code>-etymology-report.json. Nothing is published.
"""
import argparse, gzip, hashlib, json, pathlib, shutil, sqlite3, sys, unicodedata

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
from lookup_model import fold

RELEASE = 'language-packs-v10'
BASE = f'https://github.com/emilliga/amk-language-packs/releases/download/{RELEASE}/'
NAMES = {'en': 'English', 'es': 'Spanish', 'fr': 'French', 'it': 'Italian', 'pt': 'Portuguese', 'de': 'German', 'hu': 'Hungarian',
         'nl': 'Dutch', 'pl': 'Polish', 'cs': 'Czech', 'ru': 'Russian', 'tr': 'Turkish', 'el': 'Greek', 'la': 'Latin', 'sv': 'Swedish',
         'nb': 'Norwegian', 'da': 'Danish', 'is': 'Icelandic', 'ca': 'Catalan', 'vi': 'Vietnamese', 'ar': 'Arabic', 'hi': 'Hindi'}
ORDER = ['es', 'it', 'fr', 'pt', 'ca', 'en', 'de', 'nl', 'sv', 'nb', 'da', 'is', 'pl', 'cs', 'ru', 'el', 'la', 'hu', 'tr', 'ar', 'hi', 'vi']
SKIP = {'obsolete', 'archaic', 'rare', 'nonstandard', 'misspelling', 'error-unrecognized-form'}
MAX_DESCENDANTS = 8


def sha(path):
    with open(path, 'rb') as handle: return hashlib.file_digest(handle, 'sha256').hexdigest()


def source(cache, name):
    pins = {}
    def walk(node):
        if isinstance(node, dict):
            if node.get('file') and node.get('sha256'): pins.setdefault(node['file'], node['sha256'])
            for value in node.values(): walk(value)
        elif isinstance(node, list):
            for value in node: walk(value)
    for pin_file in sorted((ROOT / 'docs').glob('*sources*.json')): walk(json.loads(pin_file.read_text(encoding='utf-8')))
    path = pathlib.Path(cache) / name
    if name not in pins: raise SystemExit(f'Not pinned: {name}')
    if sha(path) != pins[name]: raise SystemExit(f'Hash mismatch: {name}')
    return path


def descendants(entry, code):
    """AMK-language descendants other than the word's own language, one per language: the first inherited word, else the
    first borrowing; regional, dialectal and obsolete forms and capitalised variants of common words skipped."""
    head_upper = (entry.get('word') or '')[:1].isupper()
    inherited, borrowed = {}, {}
    def walk(items):
        for item in items or []:
            language, word = item.get('lang_code'), (item.get('word') or '').strip()
            if language == 'no': language = 'nb'
            tags = set(item.get('tags') or []) | set(item.get('raw_tags') or [])
            usable = language in NAMES and language != code and word and 0 < len(word) <= 40 and not (word[:1].isupper() and not head_upper) \
                and not tags & {'regional', 'dialectal', 'obsolete', 'archaic'} and not any(t.startswith('Old ') or t.startswith('Middle ') for t in tags)
            if usable: (borrowed if tags & {'borrowed', 'learned', 'semi-learned'} else inherited).setdefault(language, word)
            walk(item.get('descendants'))
    walk(entry.get('descendants'))
    return [(c, inherited.get(c) or borrowed[c]) for c in ORDER if c in inherited or c in borrowed][:MAX_DESCENDANTS]


def enrich(db, code, entries):
    vocabulary = {f for (f,) in db.execute('SELECT folded FROM vocabulary WHERE language=?', (code,))}
    origins = {f for (f,) in db.execute('SELECT DISTINCT folded FROM etymologies WHERE language=?', (code,))}
    before = len(origins)
    notes, lines = [], {}
    for entry in entries:
        if entry.get('lang_code') != code: continue
        head = unicodedata.normalize('NFC', entry.get('word', '') or '').strip(); key = fold(head)
        if not head or key not in vocabulary: continue
        lemma = any(s.get('glosses') and not s.get('form_of') and not SKIP & set(s.get('tags', []) or []) for s in entry.get('senses', []) or [])
        text = (entry.get('etymology_text') or '').strip()
        if lemma and text and key not in origins:
            notes.append((code, key, head, text[:600], '')); origins.add(key)
        found = descendants(entry, code)
        if found and key not in lines: lines[key] = 'Descendants: ' + ', '.join(f'{NAMES[c]} {w}' for c, w in found) + '.'
    db.executemany('INSERT OR IGNORE INTO etymologies VALUES(?,?,?,?,?)', notes)
    appended = 0
    for key, line in lines.items():
        first = db.execute('SELECT text FROM etymologies WHERE language=? AND folded=? ORDER BY text LIMIT 1', (code, key)).fetchone()
        if not first or 'Descendants:' in first[0]: continue
        db.execute('UPDATE etymologies SET text=? WHERE language=? AND folded=? AND text=?', (first[0].rstrip() + '\n' + line, code, key, first[0]))
        appended += 1
    return {'origins_before': before, 'origins_added': len(notes), 'descendant_lines': appended}


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('cache')
    parser.add_argument('--code', required=True)
    parser.add_argument('--published', type=pathlib.Path, default=pathlib.Path(r'C:/Users/emili/Documents/Codex/AMK/direct-dictionary-cache/packs-v9'))
    parser.add_argument('--out', type=pathlib.Path, default=ROOT / 'build/language-packs-v10')
    args = parser.parse_args(); code = args.code
    published = json.loads((ROOT / 'assets/language-packs.json').read_text(encoding='utf-8'))
    args.out.mkdir(parents=True, exist_ok=True)
    target = args.out / f'{code}.sqlite'
    if not target.exists():
        if sha(args.published / f'{code}.sqlite') != published['packs'][code]['database_sha256']: raise SystemExit(f'{code}.sqlite is not the published pack')
        shutil.copyfile(args.published / f'{code}.sqlite', target)
    db = sqlite3.connect(target)
    with gzip.open(source(args.cache, f'kaikki/en-{code}.jsonl.gz'), 'rt', encoding='utf-8') as stream:
        report = enrich(db, code, (json.loads(line) for line in stream))
    db.commit()
    assert db.execute('PRAGMA integrity_check').fetchone()[0] == 'ok'
    counts = {t: db.execute(f'SELECT count(*) FROM {t}').fetchone()[0] for t in ('vocabulary', 'senses', 'terms', 'inflections', 'etymologies', 'direct_translations')}
    db.execute('VACUUM'); db.close()
    packed = args.out / f'{code}.sqlite.gz'
    with target.open('rb') as stream, packed.open('wb') as output:
        with gzip.GzipFile(filename='', fileobj=output, mode='wb', mtime=0, compresslevel=6) as zipped: shutil.copyfileobj(stream, zipped)
    catalog_path = args.out / 'language-packs.json'
    catalog = json.loads(catalog_path.read_text(encoding='utf-8')) if catalog_path.exists() else dict(published)
    catalog['packs'][code] = dict(published['packs'][code], version=10, url=BASE + f'{code}.sqlite.gz', database_bytes=target.stat().st_size,
                                  compressed_bytes=packed.stat().st_size, database_sha256=sha(target), compressed_sha256=sha(packed),
                                  counts=dict(published['packs'][code].get('counts', {}), **counts))
    text = json.dumps(catalog, ensure_ascii=False, indent=2) + '\n'
    catalog_path.write_text(text, encoding='utf-8'); (ROOT / 'docs/language-packs-v10-candidate.json').write_text(text, encoding='utf-8')
    report.update(counts=counts, compressed_bytes=packed.stat().st_size)
    (args.out / f'{code}-etymology-report.json').write_text(json.dumps(report, indent=1) + '\n', encoding='utf-8')
    print(code, json.dumps(report))


if __name__ == '__main__':
    main()
