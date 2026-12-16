"""Build the language-packs-v9 candidate: verb, case and other word forms for the eight original languages.

  python -X utf8 scripts/build-v9-packs.py <source-cache> [--v8 build/language-packs-v8] [--out build/language-packs-v9] [--only hu es]

en, es, de, fr, it, pt, tr and hu got their inflections from extend-word-forms.py, which keeps only noun
plurals and gendered adjectives (the rows that feed form generation). So conjugated verbs (hu utálunk,
es comemos, de gehst) and case forms never reached their lemma. The later languages (ru, pl, cs, nl, el,
la) use build-lexicon-extension.py's rule instead, and v9 applies that rule to these eight:

- every form the pinned English-Wiktionary dump (kaikki/en-<code>.jsonl.gz) lists, from its own form-of
  senses and from its lemma's forms table, filtered by build-lexicon-extension.inflection;
- forms in tables Wiktextract tags 'error-unrecognized-form' are included: it could not map their person
  and number labels (all Hungarian conjugation tables), but form and lemma are right, and a lemma link
  does not use the labels;
- kept only when the form is attested in the pack's vocabulary (rank under 200,000) and its lemma is in
  the vocabulary, and when the (word, lemma) pair is not already a row;
- added as lemma links only: gender and number empty, so they never feed form generation.

Everything else is the published v8 pack, unchanged (hash-checked against the v8 candidate catalog). The
other eleven packs stay on their v8 (or earlier) assets. Gates: scripts/check-v9-packs.py.
"""
import argparse, collections, gzip, hashlib, importlib.util, json, pathlib, shutil, sqlite3, sys

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))


def load(name, path):
    spec = importlib.util.spec_from_file_location(name, ROOT / path); module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module); return module


ext = load('lexicon_extension', 'scripts/build-lexicon-extension.py')
v8b = load('build_v8_packs', 'scripts/build-v8-packs.py')
CODES = ['en', 'es', 'de', 'fr', 'it', 'pt', 'tr', 'hu']
RELEASE = 'language-packs-v9'
BASE = f'https://github.com/emilliga/amk-language-packs/releases/download/{RELEASE}/'
ATTESTED = 200000
UNRECOGNIZED = 'error-unrecognized-form'


def candidate_rows(path, code):
    """(language, folded, word, lemma, pos) form links from one English-Wiktionary language dump."""
    rows = set()
    def add(form, lemma, tags, pos):
        tags = [t for t in tags or [] if t != UNRECOGNIZED]
        row = ext.inflection(code, form, lemma, tags, pos)
        if row: rows.add((row[0], row[1], row[2], row[3], row[6]))
    with gzip.open(path, 'rt', encoding='utf-8') as stream:
        for line in stream:
            entry = json.loads(line)
            if entry.get('lang_code', code) != code: continue
            head = entry.get('word', ''); pos = entry.get('pos', '')
            for sense in entry.get('senses', []) or []:
                for lemma in sense.get('form_of', []) or []: add(head, lemma.get('word', ''), sense.get('tags'), pos)
            for form in entry.get('forms', []) or []: add(form.get('form', ''), head, form.get('tags'), pos)
    return rows


def add_forms(db, code, rows):
    attested = {f for (f,) in db.execute('SELECT folded FROM vocabulary WHERE language=? AND rank<?', (code, ATTESTED))}
    lemmas = {f for (f,) in db.execute('SELECT folded FROM vocabulary WHERE language=?', (code,))}
    have = set(db.execute('SELECT word,lemma FROM inflections WHERE language=?', (code,)).fetchall())
    new = sorted({(c, f, w, l, '', '', p) for c, f, w, l, p in rows
                  if f in attested and ext.fold(l) in lemmas and (w, l) not in have})
    before = db.execute('SELECT count(*) FROM inflections').fetchone()[0]
    db.executemany('INSERT OR IGNORE INTO inflections VALUES(?,?,?,?,?,?,?)', new)
    added = db.execute('SELECT count(*) FROM inflections').fetchone()[0] - before
    return added, collections.Counter(r[6] for r in new)


def publish(code, path, out, catalog, entry):
    db = sqlite3.connect(path)
    assert db.execute('PRAGMA integrity_check').fetchone()[0] == 'ok'
    counts = {t: db.execute(f'SELECT count(*) FROM {t}').fetchone()[0] for t in ('vocabulary', 'terms', 'readings', 'direct_translations', 'inflections', 'etymologies')}
    db.execute('VACUUM'); db.close()
    packed = out / f'{code}.sqlite.gz'
    with path.open('rb') as stream, packed.open('wb') as output:
        with gzip.GzipFile(filename='', fileobj=output, mode='wb', mtime=0, compresslevel=6) as zipped: shutil.copyfileobj(stream, zipped)
    digest = v8b.sha(path); check = hashlib.sha256()
    with gzip.open(packed, 'rb') as stream:
        for block in iter(lambda: stream.read(1 << 20), b''): check.update(block)
    assert check.hexdigest() == digest, f'{packed.name} does not decompress to {path.name}'
    catalog[code] = dict(entry, version=9, url=BASE + packed.name, database_bytes=path.stat().st_size, compressed_bytes=packed.stat().st_size,
                         database_sha256=digest, compressed_sha256=v8b.sha(packed), counts=dict(entry.get('counts', {}), **counts))
    catalog[code].pop('fallback_url', None)


def carry_v8(v8, out, catalog, published):
    """v8 was not published on its own, so the v8 packs v9 does not rebuild ship as v9 assets: the same files
    (hash-checked), the v9 release URL, and their content version 8 (an app holding identical data has
    nothing new to fetch). Packs still on earlier releases (zh-Hans, zh-Hant) keep their entries."""
    carried = []
    for code, entry in published.items():
        if code in CODES or entry.get('version') != 8: continue
        for name, field in ((f'{code}.sqlite', 'database_sha256'), (f'{code}.sqlite.gz', 'compressed_sha256')):
            target = out / name
            if not target.exists() or v8b.sha(target) != entry[field]: shutil.copyfile(v8 / name, target)
            assert v8b.sha(target) == entry[field], f'{name} does not match the v8 candidate catalog'
        catalog[code] = dict(entry, url=BASE + f'{code}.sqlite.gz'); catalog[code].pop('fallback_url', None)
        carried.append(code)
    return carried


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('cache')
    parser.add_argument('--v8', type=pathlib.Path, default=ROOT / 'build/language-packs-v8')
    parser.add_argument('--v8-catalog', type=pathlib.Path, default=ROOT / 'docs/language-packs-v8-candidate.json')
    parser.add_argument('--out', type=pathlib.Path, default=ROOT / 'build/language-packs-v9')
    parser.add_argument('--only', nargs='*')
    parser.add_argument('--force', action='store_true', help='rebuild packs already built and verified in --out')
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)
    pinned = v8b.pins()
    published = json.loads(args.v8_catalog.read_text(encoding='utf-8'))['packs']
    catalog_path = args.out / 'language-packs.json'
    catalog = json.loads(catalog_path.read_text(encoding='utf-8'))['packs'] if catalog_path.exists() else dict(published)
    report_path = args.out / 'v9-report.json'
    report = json.loads(report_path.read_text(encoding='utf-8')) if report_path.exists() else {}
    for code in args.only or CODES:
        assert code in CODES, code
        done = catalog.get(code, {}); packed = args.out / f'{code}.sqlite.gz'
        if not args.force and done.get('version') == 9 and code in report and packed.exists() and v8b.sha(packed) == done['compressed_sha256']:
            print(json.dumps({code: 'already built'}), flush=True); continue
        source_path = args.v8 / f'{code}.sqlite'
        assert published[code]['version'] == 8 and v8b.sha(source_path) == published[code]['database_sha256'], f'{code}: not the verified v8 pack'
        rows = candidate_rows(v8b.source(args.cache, f'kaikki/en-{code}.jsonl.gz', pinned), code)
        target = args.out / f'{code}.sqlite'; shutil.copyfile(source_path, target)
        db = sqlite3.connect(target)
        added, by_pos = add_forms(db, code, rows); db.commit(); db.close()
        publish(code, target, args.out, catalog, published[code])
        report[code] = {'forms_added': added, 'by_pos': dict(by_pos.most_common()), 'v8_compressed_bytes': published[code]['compressed_bytes'],
                        'compressed_bytes': catalog[code]['compressed_bytes'],
                        'growth': round(catalog[code]['compressed_bytes'] / published[code]['compressed_bytes'] - 1, 4)}
        print(json.dumps({code: report[code]}, ensure_ascii=False), flush=True)
        report_path.write_text(json.dumps(report, ensure_ascii=False, indent=1) + '\n', encoding='utf-8')
        catalog_path.write_text(json.dumps({'schema': 2, 'packs': catalog}, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    report['carried_from_v8'] = carry_v8(args.v8, args.out, catalog, published)
    # Growth of the 14 word packs against language-packs-v7, the last published release (tests/language_packs_v2_test.py).
    v7 = json.loads((ROOT / 'docs/language-packs-v7-candidate.json').read_text(encoding='utf-8'))['packs']
    words = ['en', 'es', 'de', 'fr', 'it', 'hu', 'pt', 'tr', 'ru', 'pl', 'nl', 'cs', 'el', 'la']
    total = lambda packs, field: sum(packs[c][field] for c in words)
    (args.out / 'growth.json').write_text(json.dumps({
        'database': round(total(catalog, 'database_bytes') / total(v7, 'database_bytes') - 1, 4),
        'compressed': round(total(catalog, 'compressed_bytes') / total(v7, 'compressed_bytes') - 1, 4),
        'per_pack': {c: round(catalog[c]['compressed_bytes'] / v7[c]['compressed_bytes'] - 1, 4) for c in words},
        'against': 'language-packs-v7'}, indent=2) + '\n', encoding='utf-8')
    print(json.dumps({'carried_from_v8': report['carried_from_v8']}), flush=True)
    report_path.write_text(json.dumps(report, ensure_ascii=False, indent=1) + '\n', encoding='utf-8')
    catalog_path.write_text(json.dumps({'schema': 2, 'packs': catalog}, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')


if __name__ == '__main__':
    main()
