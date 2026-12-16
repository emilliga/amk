"""Patch the verified v6 packs into the language-packs-v7 candidate (step 2): more sourced origin notes.

Only origin data and heading-labelled senses change. Vocabulary, terms, inflections and
direct_translations keep the same rows, so suggestions and translations cannot change.

- Etymology trees: the English edition's flattened "Etymology tree" blocks ("Latin mundusslbor.")
  are stripped from every origin text, old and new, so each starts at its prose
  (etymology_enrichment.strip_tree).
- Heading senses: senses labelled "Translations" (a translation table without a gloss) are
  relabelled with their English headword (senses.source_word). Their priority is raised by 1000,
  so they rank after glossed senses. direct_translations.sense_label follows.

- etymologies: new rows only, for vocabulary words and attested lemmas.
  - English edition: words that have no origin note yet.
  - Native edition: every such word, written in that language.
  - At most 3 texts per word and edition, in Wiktionary page order.
  - Each text capped at 1,500 characters at a sentence end. Placeholders are dropped.
  - Existing v6 rows are kept, with only their etymology trees stripped.
- origin_editions(language, folded, text_hash, edition, position): the edition of every
  etymologies row, matched by text_hash, the first 16 hex digits of the SHA-256 of its UTF-8 text, with its page position (NULL when
  unknown). It is a new table, so installed apps, which copy only the tables they know, are
  unaffected.
- name_origins(language, folded, name, kind, text, edition, position): origins of given names,
  countries, cities and other places. Surnames and other names are left out. The table is kept
  apart from vocabulary, terms and direct_translations.

  python -X utf8 scripts/patch-etymology-packs.py --packs build/language-packs-v6h --staging build/etymology-v7 --out build/language-packs-v7
"""
import argparse, collections, gzip, hashlib, json, pathlib, shutil, sqlite3, sys

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
import direct_edges, origin_order, etymology_enrichment as ee

VERSION = 7
BASE = 'https://github.com/emilliga/amk-language-packs/releases/download/language-packs-v7/'
PER_WORD = 3
PER_NAME = 2
KEPT_KINDS = ('country', 'city', 'place', 'given')
# A translation table's heading used as a gloss. Case-sensitive: lower-case 'translation' is a real gloss.
HEADINGS = ('Translations', 'translations', 'Translations to be checked', 'translations to be checked')
HEADING_PENALTY = 1000
SCHEMA = '''
CREATE TABLE IF NOT EXISTS origin_editions(language TEXT,folded TEXT,text_hash TEXT,edition TEXT,position INTEGER,
 PRIMARY KEY(language,folded,text_hash)) WITHOUT ROWID;
CREATE TABLE IF NOT EXISTS name_origins(language TEXT,folded TEXT,name TEXT,kind TEXT,text TEXT,edition TEXT,position INTEGER,
 PRIMARY KEY(language,folded,name,edition,text)) WITHOUT ROWID;
CREATE INDEX IF NOT EXISTS name_origin_lookup ON name_origins(language,folded);
'''


def sha(path):
    with open(path, 'rb') as handle: return hashlib.file_digest(handle, 'sha256').hexdigest()


def text_sha(text):
    """origin_editions.text_hash: the first 16 hex digits of the SHA-256 of the row's UTF-8 text."""
    return hashlib.sha256(text.encode('utf-8')).hexdigest()[:16]


def staged(stage, table, columns):
    return stage.execute(f'SELECT {columns} FROM {table} ORDER BY edition!="en", folded, position, word').fetchall()


def relabel_headings(db, stats):
    marks = ','.join('?' * len(HEADINGS))
    stats['heading_senses'] = db.execute(f'SELECT count(*) FROM senses WHERE label IN ({marks})', HEADINGS).fetchone()[0]
    stats['heading_direct_rows'] = db.execute(f'SELECT count(*) FROM direct_translations WHERE sense_label IN ({marks})', HEADINGS).fetchone()[0]
    db.execute(f"UPDATE senses SET label=source_word, priority=priority+{HEADING_PENALTY} WHERE label IN ({marks}) AND source_word<>''", HEADINGS)
    db.execute(f'UPDATE direct_translations SET sense_label=(SELECT s.label FROM senses s WHERE s.id=direct_translations.sense_id) '
               f'WHERE sense_label IN ({marks}) AND sense_id IN (SELECT id FROM senses)', HEADINGS)
    # Direct-only senses (reversed English-edition rows, "e"): the table belonged to the English target
    # word, so that word is the label; elsewhere the label is left blank (the apps skip blank labels).
    db.execute(f"UPDATE direct_translations SET sense_label=CASE WHEN tgt_lang='en' THEN tgt_word ELSE '' END WHERE sense_label IN ({marks})", HEADINGS)
    stats['heading_senses_left'] = db.execute(f'SELECT count(*) FROM senses WHERE label IN ({marks})', HEADINGS).fetchone()[0]
    stats['heading_direct_rows_left'] = db.execute(f'SELECT count(*) FROM direct_translations WHERE sense_label IN ({marks})', HEADINGS).fetchone()[0]


def tidy(text, code, word):
    """Text with its etymology trees stripped; '' when a tree cannot be separated from the prose."""
    kept = ee.strip_tree(text, code, word, direct_edges.fold)[0]
    return '' if 'Etymology tree' in kept else kept


def clean_existing(code, db, stats, pattern):
    """Strip etymology trees and never-target paragraphs from the pack's existing rows
    (delete and reinsert: the text is in the key)."""
    tree = collections.Counter(); rows = db.execute('SELECT folded, word, text, source_word FROM etymologies WHERE language=?', (code,)).fetchall()
    for folded, word, text, source_word in rows:
        kept, found, resolved = ee.strip_tree(text, code, word, direct_edges.fold)
        if 'Etymology tree' in kept: kept = ''; tree['unresolved_dropped'] += 1
        tree['found'] += found; tree['resolved'] += resolved
        cleaned = origin_order.clean(kept, pattern)
        if cleaned != kept: tree['never_target_cleaned'] += 1
        kept = cleaned
        if kept == text: continue
        db.execute('DELETE FROM etymologies WHERE language=? AND folded=? AND text=?', (code, folded, text))
        if kept: db.execute('INSERT OR IGNORE INTO etymologies VALUES(?,?,?,?,?)', (code, folded, word, kept, source_word))
        else: tree['emptied'] += 1
    tree['left'] = db.execute("SELECT count(*) FROM etymologies WHERE language=? AND text LIKE '%Etymology tree%'", (code,)).fetchone()[0]
    stats['v6_rows_cleaned'] = dict(tree)


def patch(code, db, stage, stats):
    db.executescript(SCHEMA)
    relabel_headings(db, stats)
    clean_existing(code, db, stats, origin_order.never_target_pattern())
    existing = collections.defaultdict(list)
    for folded, word, text in db.execute('SELECT folded, word, text FROM etymologies WHERE language=?', (code,)): existing[folded].append((word, text))
    wanted = {f for (f,) in db.execute('SELECT DISTINCT folded FROM vocabulary WHERE language=?', (code,))}
    wanted |= {direct_edges.fold(l) for (l,) in db.execute('SELECT DISTINCT lemma FROM inflections WHERE language=?', (code,))}
    rows = [(e, w, f, p, tidy(t, code, w)) for e, w, f, p, t in staged(stage, 'words', 'edition, word, folded, position, text')]
    # Page order of the English-edition entries, to place the v6 rows (from an older dump of the same edition).
    pages = collections.defaultdict(list)
    for edition, word, folded, position, text in rows:
        if edition == 'en': pages[word].append((position, origin_order.tokens(text)))
    editions = []
    for folded, notes in existing.items():
        for word, text in notes:
            entries = [t for _, t in sorted(pages.get(word, []), key=lambda p: p[0])]
            at = origin_order.position(text, entries)
            editions.append((code, folded, text_sha(text), 'en', at))
    stats['v6_rows'] = len(editions); stats['v6_rows_placed'] = sum(e[4] is not None for e in editions)
    had_origin = set(existing)
    added = collections.Counter(); dropped = collections.Counter(); taken = collections.Counter(); capped = 0; new = []
    for edition, word, folded, position, text in rows:
        if folded not in wanted: dropped['not_in_vocabulary'] += 1; continue
        if edition == 'en' and folded in had_origin: dropped['already_has_origin'] += 1; continue
        if taken[(edition, folded)] >= PER_WORD: dropped['over_limit'] += 1; continue
        if not text or ee.boilerplate(text): dropped['placeholder'] += 1; continue
        kept = ee.cap(text); capped += kept != text
        if any(kept == t for _, t in existing.get(folded, [])): dropped['duplicate'] += 1; continue
        taken[(edition, folded)] += 1; added[edition] += 1
        existing.setdefault(folded, []).append((word, kept))
        new.append((code, folded, word, kept, word)); editions.append((code, folded, text_sha(kept), edition, position))
    db.executemany('INSERT OR IGNORE INTO etymologies VALUES(?,?,?,?,?)', new)
    db.executemany('INSERT OR IGNORE INTO origin_editions VALUES(?,?,?,?,?)', editions)
    stats.update(word_rows_added=dict(added), word_rows_dropped=dict(dropped), word_texts_capped=capped)
    names = collections.Counter(); taken.clear(); name_rows = []; kinds = collections.Counter()
    for edition, word, folded, kind, position, text in stage.execute(
            'SELECT edition, word, folded, kind, position, text FROM names ORDER BY edition!="en", folded, position, word'):
        if kind not in KEPT_KINDS: kinds['dropped_' + (kind or 'other')] += 1; continue
        text = tidy(text, code, word)
        if not text: kinds['dropped_limit_or_placeholder'] += 1; continue
        if taken[(edition, folded)] >= PER_NAME or ee.boilerplate(text): kinds['dropped_limit_or_placeholder'] += 1; continue
        taken[(edition, folded)] += 1; kinds[kind] += 1; names[edition] += 1
        name_rows.append((code, folded, word, kind, ee.cap(text), edition, position))
    db.executemany('INSERT OR IGNORE INTO name_origins VALUES(?,?,?,?,?,?,?)', name_rows)
    stats.update(name_rows_added=dict(names), name_kinds=dict(kinds))


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--packs', type=pathlib.Path, default=ROOT / 'build/language-packs-v6h')
    parser.add_argument('--staging', type=pathlib.Path, default=ROOT / 'build/etymology-v7')
    parser.add_argument('--out', type=pathlib.Path, default=ROOT / 'build/language-packs-v7')
    parser.add_argument('--only', nargs='*')
    parser.add_argument('--release', default='language-packs-v7', help='release the patched packs belong to (v8: language-packs-v8)')
    args = parser.parse_args()
    version = int(args.release.rsplit('-v', 1)[1]); base_url = f'https://github.com/emilliga/amk-language-packs/releases/download/{args.release}/'
    args.out.mkdir(parents=True, exist_ok=True)
    catalog_path = args.out / 'language-packs.json'
    base = json.loads((args.packs / 'language-packs.json').read_text(encoding='utf-8'))
    catalog = json.loads(catalog_path.read_text(encoding='utf-8')) if catalog_path.exists() else json.loads(json.dumps(base))
    report_path = args.out / 'etymology-report.json'
    report = json.loads(report_path.read_text(encoding='utf-8')) if report_path.exists() else {}
    codes = args.only or [p.stem for p in sorted(args.staging.glob('*.sqlite'))]
    for code in codes:
        source = args.packs / f'{code}.sqlite'; entry = base['packs'][code]
        assert sha(source) == entry['database_sha256'], f'{source} does not match the v6 catalog'
        stage = sqlite3.connect(f'file:{args.staging / (code + ".sqlite")}?mode=ro', uri=True)
        assert stage.execute("SELECT value FROM meta WHERE key='complete'").fetchone(), f'{code} staging incomplete'
        target = args.out / f'{code}.sqlite'; shutil.copyfile(source, target)
        db = sqlite3.connect(target); stats = {'v6_database_sha256': entry['database_sha256']}
        before = {t: db.execute(f'SELECT count(*) FROM {t}').fetchone()[0] for t in ('vocabulary', 'terms', 'inflections', 'direct_translations', 'etymologies')}
        patch(code, db, stage, stats); db.commit()
        after = {t: db.execute(f'SELECT count(*) FROM {t}').fetchone()[0] for t in before}
        assert all(before[t] == after[t] for t in before if t != 'etymologies'), (before, after)
        assert db.execute('PRAGMA integrity_check').fetchone()[0] == 'ok'
        counts = dict(entry['counts'], etymologies=after['etymologies'],
                      origin_editions=db.execute('SELECT count(*) FROM origin_editions').fetchone()[0],
                      name_origins=db.execute('SELECT count(*) FROM name_origins').fetchone()[0])
        db.execute('VACUUM'); db.close()
        packed = args.out / f'{code}.sqlite.gz'
        with target.open('rb') as stream, packed.open('wb') as output:
            with gzip.GzipFile(filename='', fileobj=output, mode='wb', mtime=0, compresslevel=6) as zipped: shutil.copyfileobj(stream, zipped)
        digest = sha(target); check = hashlib.sha256()
        with gzip.open(packed, 'rb') as stream:
            for block in iter(lambda: stream.read(1 << 20), b''): check.update(block)
        assert check.hexdigest() == digest, f'{packed.name} does not decompress to {target.name}'
        sources = [{'edition': ee.EDITIONS[k.split(':')[0]], 'file': stage.execute('SELECT value FROM meta WHERE key=?', (k.split(':')[0] + ':file',)).fetchone()[0], 'sha256': v}
                   for k, v in stage.execute("SELECT key, value FROM meta WHERE key LIKE '%:sha256'")]
        catalog['packs'][code] = dict(entry, version=version, url=base_url + packed.name, database_bytes=target.stat().st_size,
                                      compressed_bytes=packed.stat().st_size, database_sha256=digest, compressed_sha256=sha(packed),
                                      counts=counts, origin_sources=sources, origin_tables=['origin_editions', 'name_origins'])
        stats.update(database_bytes=target.stat().st_size, compressed_bytes=packed.stat().st_size, v6_compressed_bytes=entry['compressed_bytes'],
                     growth=round(packed.stat().st_size / entry['compressed_bytes'] - 1, 4), counts=counts)
        report[code] = stats
        catalog_path.write_text(json.dumps(catalog, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
        report_path.write_text(json.dumps(report, ensure_ascii=False, indent=1) + '\n', encoding='utf-8')
        print(json.dumps({code: {k: stats[k] for k in ('word_rows_added', 'name_rows_added', 'growth')}}, ensure_ascii=False), flush=True)
    write_growth(args.out, report, base)


def write_growth(out, report, base):
    """growth.json against v6 (read by tests/language_packs_v2_test.py), over every patched pack."""
    v6_db = sum(base['packs'][c]['database_bytes'] for c in report); v6_gz = sum(r['v6_compressed_bytes'] for r in report.values())
    growth = {'database': round(sum(r['database_bytes'] for r in report.values()) / v6_db - 1, 4),
              'compressed': round(sum(r['compressed_bytes'] for r in report.values()) / v6_gz - 1, 4),
              'per_pack': {c: r['growth'] for c, r in report.items()}, 'against': 'language-packs-v6'}
    (out / 'growth.json').write_text(json.dumps(growth, indent=2) + '\n', encoding='utf-8')


if __name__ == '__main__':
    main()
