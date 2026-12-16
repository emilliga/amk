"""Publish gates for the language-packs-v8 candidate. Exit 1 when any gate fails.

  python -X utf8 scripts/check-v8-packs.py --cache <source-cache> [--packs build/language-packs-v8] [--v7 build/language-packs-v7]

The 14 word packs (v7 plus direct rows into hi, sa and ja):
- every table except direct_translations has exactly the v7 rows (count and content hash);
- direct_translations rows into other languages are exactly v7's; new rows go only into hi, sa or ja (the
  build withholds new rows that would make the variant rule drop a v7 spelling: new_rows_withheld);
- the v7 origin gates still hold (scripts/check-etymology-packs.py).
hi, sa, ja (new builds):
- the v7 origin gates: no never-target quote, no "Etymology tree" residue, no "Translations" heading
  sense or direct row, every origin row has its edition;
- no direct row reaches a reviewed never-target word, or a word the build marks sensitive (every
  sense a slur or derogatory term) from a word that is not itself sensitive;
- readings and vocabulary agree (every reading's word is in the pack's vocabulary);
- ja-Hira and ja-Kana: the v6 rows with new ranks only.
"""
import argparse, time, gzip, hashlib, importlib.util, io, json, pathlib, shutil, sqlite3, sys, tempfile

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
import direct_edges as de, origin_order, v8_languages as v8

spec = importlib.util.spec_from_file_location('check_etymology_packs', ROOT / 'scripts/check-etymology-packs.py')
gates_v7 = importlib.util.module_from_spec(spec); spec.loader.exec_module(gates_v7)
WORD_PACKS = ['en', 'es', 'de', 'fr', 'it', 'hu', 'pt', 'tr', 'ru', 'pl', 'nl', 'cs', 'el', 'la']
NEW = ('hi', 'sa', 'ja')


def table_digest(db, table, where=''):
    h = hashlib.sha256(); n = 0
    columns = len(db.execute(f'PRAGMA table_info({table})').fetchall())
    order = ','.join(str(i) for i in range(1, min(columns, 5) + 1))
    for row in db.execute(f'SELECT * FROM {table} {where} ORDER BY {order}'):
        h.update(repr(row).encode('utf-8')); n += 1
    return n, h.hexdigest()[:16]


def kana_size(path):
    """Kana-reading rows of a pack and their size: the pack's sizes with and without them (a scratch copy)."""
    with tempfile.TemporaryDirectory(dir=path.parent) as folder:
        copy = pathlib.Path(folder) / 'without-kana.sqlite'; shutil.copyfile(path, copy)
        db = sqlite3.connect(copy); db.create_function('is_kana', 1, lambda r: int(v8.is_kana(r)))
        rows = db.execute('DELETE FROM readings WHERE is_kana(reading)').rowcount; db.commit(); db.execute('VACUUM'); db.close()
        def gz(p):
            buffer = io.BytesIO()
            with p.open('rb') as stream, gzip.GzipFile(fileobj=buffer, mode='wb', mtime=0, compresslevel=6) as out: shutil.copyfileobj(stream, out)
            return buffer.tell()
        with_gz, without_gz = gz(path), gz(copy)
        return {'rows': rows, 'database_bytes_added': path.stat().st_size - copy.stat().st_size, 'compressed_bytes_added': with_gz - without_gz,
                'compressed_share': round(with_gz / without_gz - 1, 4)}


def never_targets():
    data = json.loads((ROOT / 'docs/sensitive-terms.json').read_text(encoding='utf-8'))
    out = {}
    for item in data.get('never_target', []): out.setdefault(item['language'], set()).add(de.fold(item['word']))
    return out


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--packs', type=pathlib.Path, default=ROOT / 'build/language-packs-v8')
    parser.add_argument('--v7', type=pathlib.Path, default=ROOT / 'build/language-packs-v7')
    parser.add_argument('--v6', type=pathlib.Path, default=ROOT / 'build/v8-inputs')
    parser.add_argument('--cache', required=True, help='source cache, to recompute the words the direct build treats as sensitive')
    parser.add_argument('--lexicon', default=str(ROOT / 'build/lexicon/lexicon-17.sqlite'))
    parser.add_argument('--build-report', type=pathlib.Path, default=ROOT / 'build/language-packs-v8base/v8-report.json')
    args = parser.parse_args()
    pattern = origin_order.never_target_pattern(); never = never_targets(); failed = False; report = {}; kana_impact = {}
    spec = importlib.util.spec_from_file_location('build_direct', ROOT / 'scripts/build-direct-translations.py')
    build = importlib.util.module_from_spec(spec); spec.loader.exec_module(build)
    sensitive = build.sensitive_words(pathlib.Path(args.cache), build.load_pins(), sqlite3.connect(f'file:{args.lexicon}?mode=ro', uri=True))
    marks = ','.join('?' * len(NEW))
    build_report = json.loads(args.build_report.read_text(encoding='utf-8')); withheld = {}
    for code in WORD_PACKS:
        new = sqlite3.connect(f'file:{args.packs / (code + ".sqlite")}?mode=ro', uri=True)
        old = sqlite3.connect(f'file:{args.v7 / (code + ".sqlite")}?mode=ro', uri=True)
        tables = [t for (t,) in old.execute("SELECT name FROM sqlite_master WHERE type='table' ORDER BY name")]
        gates = {}
        for table in tables:
            # direct_translations: every v7 row unchanged; new rows only into hi, sa or ja.
            where = "WHERE tgt_lang NOT IN ('hi','sa','ja')" if table == 'direct_translations' else ''
            gates[f'{table}_changed'] = int(table_digest(new, table, where) != table_digest(old, table, where))
        gates['new_rows_to_never_target'] = sum(1 for t, f, s in new.execute(f'SELECT tgt_lang,tgt_word,src_folded FROM direct_translations WHERE tgt_lang IN ({marks})', NEW)
                                                if de.never_target_blocked(code, s, t, de.fold(f), never))
        gates['new_rows_to_sensitive'] = sum(1 for t, f, s in new.execute(f'SELECT tgt_lang,tgt_word,src_folded FROM direct_translations WHERE tgt_lang IN ({marks})', NEW)
                                             if de.fold(f) in sensitive.get(t, ()) and s not in sensitive.get(code, ()))
        gates.update(gates_v7.check(args.packs / f'{code}.sqlite', code, {}, pattern))
        rows = build_report.get(code, {}).get('new_rows_withheld', {})
        if rows: withheld[code] = {'folds': len(rows), 'rows': sum(sum(v.values()) for v in rows.values())}
        report[code] = gates; print(code, 'checked', time.strftime('%H:%M:%S'), flush=True)
    for code in NEW:
        path = args.packs / f'{code}.sqlite'
        db = sqlite3.connect(f'file:{path}?mode=ro', uri=True)
        gates = gates_v7.check(path, code, {}, pattern)
        rows = db.execute('SELECT src_folded,tgt_lang,tgt_word FROM direct_translations').fetchall()
        gates['rows_to_never_target'] = sum(1 for s, t, w in rows if de.never_target_blocked(code, s, t, de.fold(w), never))
        gates['rows_to_sensitive'] = sum(1 for s, t, w in rows if de.fold(w) in sensitive.get(t, ()) and s not in sensitive.get(code, ()))
        gates['readings_without_word'] = db.execute('SELECT count(*) FROM readings r WHERE NOT EXISTS(SELECT 1 FROM vocabulary v WHERE v.language=r.language AND v.word=r.word)').fetchone()[0]  # uses the primary key
        gates['quick_check'] = int(db.execute('PRAGMA quick_check').fetchone()[0] != 'ok')
        report[code] = gates
    for code in ('ja-Hira', 'ja-Kana'):
        new = sqlite3.connect(f'file:{args.packs / (code + ".sqlite")}?mode=ro', uri=True)
        old = sqlite3.connect(f'file:{args.v6 / (code + ".sqlite")}?mode=ro', uri=True)
        gates = {}
        for table, columns in (('vocabulary', 'language,word,folded'), ('readings', 'language,word,reading,search'), ('terms', '*'), ('senses', 'id,label,pos,source_language,source_word')):
            q = f'SELECT {columns} FROM {table} ORDER BY 1,2,3'
            keep = (lambda r: not v8.is_kana(r[2])) if table == 'readings' else (lambda r: True)  # v8 adds kana-reading rows
            rows = lambda db: [r for r in db.execute(q) if keep(r)]
            gates[f'{table}_rows_changed'] = int(rows(new) != rows(old))
        report[code] = gates
    for code in ('ja', 'ja-Hira', 'ja-Kana'):
        db = sqlite3.connect(f'file:{args.packs / (code + ".sqlite")}?mode=ro', uri=True)
        bad = sum(1 for _, r, s in db.execute('SELECT word,reading,search FROM readings') if v8.is_kana(r) and s != v8.kana_search(r))
        report[code]['kana_search_not_hiragana'] = bad
        kana_impact[code] = kana_size(args.packs / f'{code}.sqlite')
    for code, gates in report.items():
        bad = {k: v for k, v in gates.items() if v}
        failed |= bool(bad)
        print(code, 'ok' if not bad else 'FAIL', json.dumps(bad), flush=True)
    print('kana reading rows', json.dumps(kana_impact), flush=True)
    print('new rows withheld (variant conflicts)', json.dumps(withheld), flush=True)
    (args.packs / 'v8-gates.json').write_text(json.dumps({'gates': report, 'kana_reading_impact': kana_impact, 'new_rows_withheld': withheld}, ensure_ascii=False, indent=1) + '\n', encoding='utf-8')
    sys.exit(1 if failed else 0)


if __name__ == '__main__':
    main()
