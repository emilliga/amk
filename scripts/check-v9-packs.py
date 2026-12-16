"""Publish gates for the language-packs-v9 candidate (word forms for en, es, de, fr, it, pt, tr, hu). Exit 1 on any failure.

  python -X utf8 scripts/check-v9-packs.py [--packs build/language-packs-v9] [--v8 build/language-packs-v8]

Per rebuilt pack, against the verified v8 pack:
- every table except inflections is unchanged (row count and content digest), direct_translations included;
- every v8 inflections row is still present, unchanged;
- every added inflections row is a lemma link: gender and number empty, the form's fold is its folded column,
  the form is attested in the vocabulary (rank under 200,000) and its lemma is a vocabulary word;
- PRAGMA quick_check is ok, and the catalog entry matches the files (sizes and SHA-256).
The catalog's other packs are exactly the v8 candidate's entries.
"""
import argparse, gzip, hashlib, importlib.util, json, pathlib, sqlite3, sys

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
from lookup_model import fold
spec = importlib.util.spec_from_file_location('check_v8_packs', ROOT / 'scripts/check-v8-packs.py')
gates_v8 = importlib.util.module_from_spec(spec); spec.loader.exec_module(gates_v8)
CODES = ['en', 'es', 'de', 'fr', 'it', 'pt', 'tr', 'hu']


def sha(path):
    with open(path, 'rb') as handle: return hashlib.file_digest(handle, 'sha256').hexdigest()


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--packs', type=pathlib.Path, default=ROOT / 'build/language-packs-v9')
    parser.add_argument('--v8', type=pathlib.Path, default=ROOT / 'build/language-packs-v8')
    parser.add_argument('--v8-catalog', type=pathlib.Path, default=ROOT / 'docs/language-packs-v8-candidate.json')
    args = parser.parse_args()
    v8_catalog = json.loads(args.v8_catalog.read_text(encoding='utf-8'))['packs']
    catalog = json.loads((args.packs / 'language-packs.json').read_text(encoding='utf-8'))['packs']
    report = {}; failed = False
    for code in CODES:
        path = args.packs / f'{code}.sqlite'
        new = sqlite3.connect(f'file:{path}?mode=ro', uri=True)
        old = sqlite3.connect(f'file:{args.v8 / (code + ".sqlite")}?mode=ro', uri=True)
        gates = {'v8_pack_not_verified': int(sha(args.v8 / f'{code}.sqlite') != v8_catalog[code]['database_sha256'])}
        tables = [t for (t,) in old.execute("SELECT name FROM sqlite_master WHERE type='table' ORDER BY name")]
        gates['tables_differ'] = int(tables != [t for (t,) in new.execute("SELECT name FROM sqlite_master WHERE type='table' ORDER BY name")])
        for table in tables:
            if table != 'inflections':
                gates[f'{table}_changed'] = int(gates_v8.table_digest(new, table) != gates_v8.table_digest(old, table))
        new.execute('ATTACH DATABASE ? AS old', (f'file:{args.v8 / (code + ".sqlite")}?mode=ro',))
        gates['v8_inflections_missing'] = new.execute('SELECT count(*) FROM (SELECT * FROM old.inflections EXCEPT SELECT * FROM main.inflections)').fetchone()[0]
        added = new.execute('SELECT * FROM (SELECT * FROM main.inflections EXCEPT SELECT * FROM old.inflections)').fetchall()
        attested = {f for (f,) in new.execute('SELECT folded FROM vocabulary WHERE language=? AND rank<200000', (code,))}
        vocabulary = {f for (f,) in new.execute('SELECT folded FROM vocabulary WHERE language=?', (code,))}
        gates['added_not_lemma_link'] = sum(1 for r in added if r[4] or r[5])
        gates['added_other_language'] = sum(1 for r in added if r[0] != code)
        gates['added_fold_mismatch'] = sum(1 for r in added if fold(r[2]) != r[1])
        gates['added_unattested_form'] = sum(1 for r in added if r[1] not in attested)
        gates['added_unknown_lemma'] = sum(1 for r in added if fold(r[3]) not in vocabulary)
        gates['quick_check'] = int(new.execute('PRAGMA quick_check').fetchone()[0] != 'ok')
        packed = args.packs / f'{code}.sqlite.gz'; entry = catalog[code]
        gates['catalog_mismatch'] = int(entry['version'] != 9 or sha(path) != entry['database_sha256'] or path.stat().st_size != entry['database_bytes']
                                        or sha(packed) != entry['compressed_sha256'] or packed.stat().st_size != entry['compressed_bytes']
                                        or hashlib.sha256(gzip.decompress(packed.read_bytes())).hexdigest() != entry['database_sha256'])
        gates['forms_added'] = 0  # informational, reported below
        report[code] = gates; report[code]['forms_added'] = len(added)
    # Packs v9 does not rebuild: the v8 files under the v9 release URL (content version 8), or, for packs on
    # earlier releases (zh-Hans, zh-Hant), the v8 catalog entry unchanged.
    carried_bad = 0
    for code, entry in catalog.items():
        if code in CODES: continue
        before = v8_catalog.get(code, {})
        if before.get('version') != 8:
            carried_bad += entry != before; continue
        rest = lambda e: {k: v for k, v in e.items() if k not in ('url', 'fallback_url')}
        files_ok = all((args.packs / name).exists() and sha(args.packs / name) == entry[field]
                       for name, field in ((f'{code}.sqlite', 'database_sha256'), (f'{code}.sqlite.gz', 'compressed_sha256')))
        carried_bad += rest(entry) != rest(before) or entry['url'] != f'https://github.com/emilliga/amk-language-packs/releases/download/language-packs-v9/{code}.sqlite.gz' or not files_ok
    report['catalog'] = {'other_packs_changed': carried_bad, 'packs_missing': sum(1 for c in v8_catalog if c not in catalog),
                         'rebuilt_url_not_v9': sum(1 for c in CODES if not catalog[c]['url'].startswith('https://github.com/emilliga/amk-language-packs/releases/download/language-packs-v9/'))}
    for code, gates in report.items():
        bad = {k: v for k, v in gates.items() if v and k != 'forms_added'}
        failed |= bool(bad)
        print(code, 'ok' if not bad else 'FAIL', json.dumps(bad), gates.get('forms_added', ''), flush=True)
    (args.packs / 'v9-gates.json').write_text(json.dumps(report, indent=1) + '\n', encoding='utf-8')
    sys.exit(1 if failed else 0)


if __name__ == '__main__':
    main()
