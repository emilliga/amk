"""Enrich the Latin pack (language-packs-v10 candidate): meanings for Latin words that had none, missing origins, and
descendants in the origin notes.

  python -I -X utf8 scripts/build-latin-enrichment.py <source-cache> [--published <dir with la.sqlite>] [--out build/language-packs-v10]

Owner, 13 Dec 2026: "Let's also enrich our latin dictionaries and etymologies". Measured on the published la pack (v8
content): 28,075 Latin dictionary words in its vocabulary had no meaning (no term and no form), and only 1,423 of the 5,000
most common words had senses of their own, because Latin terms came only from English translation tables. English
Wiktionary's Latin entries (kaikki/en-la.jsonl.gz, pinned in docs/new-language-sources-el-la.json) give English
definitions for them, and list descendants (aqua: es agua, it acqua, pt água) for 16,929 words.

Added to the published pack, which is otherwise unchanged (hash-checked against assets/language-packs.json):
- gloss senses (source language "la", as for the Arabic pack and the Hindi/Japanese gloss senses) for Latin lemmas in the
  vocabulary that have neither a term nor a form row: up to 3 definitions per entry, form-of senses skipped;
- an origin note for vocabulary lemmas that had none;
- "Descendants: ..." appended to the word's first origin note: AMK languages only, one word per language (the first
  inherited word Wiktionary lists, regional and dialectal forms skipped, else a borrowing), at most 8.
Output: <out>/la.sqlite(.gz), the la entry in <out>/language-packs.json and docs/language-packs-v10-candidate.json, and
<out>/la-report.json. Nothing is published.
"""
import argparse, gzip, hashlib, json, pathlib, shutil, sqlite3, sys, unicodedata

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
from lookup_model import fold

RELEASE = 'language-packs-v10'
BASE = f'https://github.com/emilliga/amk-language-packs/releases/download/{RELEASE}/'
NAMES = {'en': 'English', 'es': 'Spanish', 'fr': 'French', 'it': 'Italian', 'pt': 'Portuguese', 'de': 'German', 'hu': 'Hungarian',
         'nl': 'Dutch', 'pl': 'Polish', 'cs': 'Czech', 'ru': 'Russian', 'tr': 'Turkish', 'el': 'Greek'}
ORDER = ['es', 'it', 'fr', 'pt', 'en', 'de', 'nl', 'pl', 'cs', 'ru', 'el', 'hu', 'tr']
SKIP = {'obsolete', 'archaic', 'rare', 'nonstandard', 'misspelling', 'error-unrecognized-form'}
MAX_GLOSSES, MAX_DESCENDANTS = 3, 8


def sha(path):
    with open(path, 'rb') as handle: return hashlib.file_digest(handle, 'sha256').hexdigest()


def source(cache, name):
    pins = {x['file']: x for x in json.loads((ROOT / 'docs/new-language-sources-el-la.json').read_text(encoding='utf-8'))['sources']}
    path = pathlib.Path(cache) / name
    if sha(path) != pins[name]['sha256']: raise SystemExit(f'Hash mismatch: {name}')
    return path


def descendants(entry):
    """AMK-language descendants, one per language: the first inherited word Wiktionary lists (regional, dialectal and
    obsolete forms skipped), else the first borrowing; no capitalised name variants for common words."""
    head_upper = (entry.get('word') or '')[:1].isupper()
    inherited, borrowed = {}, {}
    def walk(items):
        for item in items or []:
            code, word = item.get('lang_code'), (item.get('word') or '').strip()
            tags = set(item.get('tags') or []) | set(item.get('raw_tags') or [])
            usable = code in NAMES and word and 0 < len(word) <= 40 and not (word[:1].isupper() and not head_upper) \
                and not tags & {'regional', 'dialectal', 'obsolete', 'archaic', 'Old French', 'Old Spanish'}
            if usable:
                bucket = borrowed if tags & {'borrowed', 'learned', 'semi-learned'} else inherited
                bucket.setdefault(code, word)
            walk(item.get('descendants'))
    walk(entry.get('descendants'))
    found = [(code, inherited.get(code) or borrowed[code]) for code in ORDER if code in inherited or code in borrowed]
    return found[:MAX_DESCENDANTS]


def descendant_line(items):
    if not items: return ''
    return 'Descendants: ' + ', '.join(f'{NAMES[code]} {word}' for code, word in items) + '.'


def enrich(db, entries):
    vocabulary = {f for (f,) in db.execute("SELECT folded FROM vocabulary WHERE language='la'")}
    termed = {f for (f,) in db.execute("SELECT DISTINCT folded FROM terms WHERE language='la'")}
    formed = {f for (f,) in db.execute("SELECT DISTINCT folded FROM inflections WHERE language='la'")}
    origins = {f for (f,) in db.execute("SELECT DISTINCT folded FROM etymologies WHERE language='la'")}
    senses, terms, notes, lines, meaning_words = [], [], [], {}, set()
    for entry in entries:
        head = unicodedata.normalize('NFC', entry.get('word', '') or '').strip(); key = fold(head); pos = entry.get('pos', '')
        if not head or key not in vocabulary: continue
        lemma_senses = [s for s in entry.get('senses', []) or [] if s.get('glosses') and not s.get('form_of') and not SKIP & set(s.get('tags', []) or [])]
        if lemma_senses and key not in termed and key not in formed:
            for order, sense in enumerate(lemma_senses[:MAX_GLOSSES]):
                gloss = sense['glosses'][0].strip()
                if not gloss or len(gloss) > 160: continue
                identity = json.dumps(['la', head, pos, entry.get('etymology_number', 0), gloss], ensure_ascii=False)
                sid = hashlib.sha256(identity.encode()).hexdigest()[:24]
                senses.append((sid, gloss, pos, 'la', head, 300 + order)); terms.append((sid, 'la', head, key, 0, '')); meaning_words.add(key)
        if lemma_senses and key not in origins and entry.get('etymology_text'):
            notes.append(('la', key, head, entry['etymology_text'].strip()[:600], '')); origins.add(key)
        line = descendant_line(descendants(entry))
        if line and key not in lines: lines[key] = line
    db.executemany('INSERT OR IGNORE INTO senses VALUES(?,?,?,?,?,?)', senses)
    db.executemany('INSERT OR IGNORE INTO terms VALUES(?,?,?,?,?,?)', terms)
    db.executemany('INSERT OR IGNORE INTO etymologies VALUES(?,?,?,?,?)', notes)
    appended = 0
    for key, line in lines.items():
        first = db.execute("SELECT folded,text FROM etymologies WHERE language='la' AND folded=? ORDER BY text LIMIT 1", (key,)).fetchone()
        if not first or 'Descendants:' in first[1]: continue
        db.execute("UPDATE etymologies SET text=? WHERE language='la' AND folded=? AND text=?", (first[1].rstrip() + '\n' + line, key, first[1]))
        appended += 1
    return {'gloss_senses': len(senses), 'words_given_meanings': len(meaning_words), 'origins_added': len(notes), 'descendant_lines': appended}


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('cache')
    parser.add_argument('--published', type=pathlib.Path, default=pathlib.Path(r'C:/Users/emili/Documents/Codex/AMK/direct-dictionary-cache/packs-v9'))
    parser.add_argument('--out', type=pathlib.Path, default=ROOT / 'build/language-packs-v10')
    args = parser.parse_args()
    published = json.loads((ROOT / 'assets/language-packs.json').read_text(encoding='utf-8'))
    if sha(args.published / 'la.sqlite') != published['packs']['la']['database_sha256']: raise SystemExit('la.sqlite is not the published la pack')
    args.out.mkdir(parents=True, exist_ok=True)
    target = args.out / 'la.sqlite'; shutil.copyfile(args.published / 'la.sqlite', target)
    db = sqlite3.connect(target)
    with gzip.open(source(args.cache, 'kaikki/en-la.jsonl.gz'), 'rt', encoding='utf-8') as stream:
        report = enrich(db, (json.loads(line) for line in stream))
    db.commit()
    assert db.execute('PRAGMA integrity_check').fetchone()[0] == 'ok'
    counts = {t: db.execute(f'SELECT count(*) FROM {t}').fetchone()[0] for t in ('vocabulary', 'senses', 'terms', 'inflections', 'etymologies', 'direct_translations')}
    db.execute('VACUUM'); db.close()
    packed = args.out / 'la.sqlite.gz'
    with target.open('rb') as stream, packed.open('wb') as output:
        with gzip.GzipFile(filename='', fileobj=output, mode='wb', mtime=0, compresslevel=6) as zipped: shutil.copyfileobj(stream, zipped)
    catalog_path = args.out / 'language-packs.json'
    catalog = json.loads(catalog_path.read_text(encoding='utf-8')) if catalog_path.exists() else dict(published)
    catalog['packs']['la'] = dict(published['packs']['la'], version=10, url=BASE + 'la.sqlite.gz', database_bytes=target.stat().st_size,
                                  compressed_bytes=packed.stat().st_size, database_sha256=sha(target), compressed_sha256=sha(packed),
                                  counts=dict(published['packs']['la'].get('counts', {}), **counts))
    text = json.dumps(catalog, ensure_ascii=False, indent=2) + '\n'
    catalog_path.write_text(text, encoding='utf-8'); (ROOT / 'docs/language-packs-v10-candidate.json').write_text(text, encoding='utf-8')
    report.update(counts=counts, compressed_bytes=packed.stat().st_size, published_compressed_bytes=published['packs']['la']['compressed_bytes'])
    (args.out / 'la-report.json').write_text(json.dumps(report, indent=1) + '\n', encoding='utf-8')
    print(json.dumps(report))


if __name__ == '__main__':
    main()
