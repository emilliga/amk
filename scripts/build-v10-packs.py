"""Build the language-packs-v10 candidate: the Hungarian pack without the English names and words its subtitle frequency list brought in.

  python -I -X utf8 scripts/build-v10-packs.py <source-cache> [--v9 <dir with hu.sqlite, en.sqlite>] [--out build/language-packs-v10]

hu's vocabulary ranks come from FrequencyWords/OpenSubtitles, so dubbed-film names and untranslated English made it into the
pack as common Hungarian words: mr (rank 106), the (719), jack, sam, jarod. Typed in Hungarian they came back as suggestions
(owner, 11 Dec 2026: "jaro" offered "jarod"). A vocabulary row is dropped when all of these hold:

- nothing else in the hu pack backs that exact spelling: no translation, form, capitalization, origin or direct-pair row;
- English Wiktionary's Hungarian dump (kaikki/en-hu, pinned in docs/direct-sources.json) has no headword or form spelled so;
- the English pack has the same spelling in its vocabulary under rank 50,000 (a common English word or name).

Spellings are compared exactly (lower-cased, accents kept): "jarod" goes, "járod" (you walk it) stays; kábé or baromi, which
fold to rare English spellings, stay. Only vocabulary rows change; every other table is the published v9 pack. The dropped
spellings are written to docs/hu-subtitle-words-v10.txt for review, and tests/language_packs_v10_test.py checks them.
Other packs keep their v9 catalog entries. Publishing the release and switching assets/language-packs.json need the owner.
"""
import argparse, gzip, hashlib, importlib.util, json, pathlib, shutil, sqlite3, sys

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
spec = importlib.util.spec_from_file_location('build_v8_packs', ROOT / 'scripts/build-v8-packs.py')
v8b = importlib.util.module_from_spec(spec); spec.loader.exec_module(v8b)

RELEASE = 'language-packs-v10'
BASE = f'https://github.com/emilliga/amk-language-packs/releases/download/{RELEASE}/'
ENGLISH_COMMON = 50000
LIST = ROOT / 'docs/hu-subtitle-words-v10.txt'


def wiktionary_spellings(path):
    words = set()
    with gzip.open(path, 'rt', encoding='utf-8') as stream:
        for line in stream:
            entry = json.loads(line)
            words.add(entry.get('word', '').lower())
            for form in entry.get('forms', []) or []: words.add(form.get('form', '').lower())
    return words


def backed(db, code):
    """Lower-cased spellings some other table of the pack describes."""
    out = set()
    for table in ('terms', 'inflections', 'capitalization', 'etymologies'):
        out |= {w for (w,) in db.execute(f'SELECT DISTINCT lower(word) FROM {table} WHERE language=?', (code,))}
    out |= {w for (w,) in db.execute('SELECT DISTINCT lower(src_word) FROM direct_translations WHERE src_lang=?', (code,))}
    return out


def subtitle_words(hu, en, wiktionary):
    """(word, rank) vocabulary rows of hu that are English names or words with nothing Hungarian behind them."""
    english = {w: r for w, r in en.execute("SELECT lower(word), min(rank) FROM vocabulary WHERE language='en' GROUP BY lower(word)")}
    described = backed(hu, 'hu')
    return sorted(((w, r) for w, r in hu.execute("SELECT word, rank FROM vocabulary WHERE language='hu'")
                   if w.lower() not in described and w.lower() not in wiktionary and english.get(w.lower(), ENGLISH_COMMON) < ENGLISH_COMMON),
                  key=lambda row: (row[1], row[0]))


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('cache')
    parser.add_argument('--v9', type=pathlib.Path, default=pathlib.Path(r'C:/Users/emili/Documents/Codex/AMK/direct-dictionary-cache/packs-v9'))
    parser.add_argument('--out', type=pathlib.Path, default=ROOT / 'build/language-packs-v10')
    args = parser.parse_args()
    published = json.loads((ROOT / 'assets/language-packs.json').read_text(encoding='utf-8'))
    packs = published['packs']
    for code in ('hu', 'en'):
        if v8b.sha(args.v9 / f'{code}.sqlite') != packs[code]['database_sha256']: raise SystemExit(f'{code}.sqlite is not the published v9 pack')
    wiktionary = wiktionary_spellings(v8b.source(args.cache, 'kaikki/en-hu.jsonl.gz', v8b.pins()))
    args.out.mkdir(parents=True, exist_ok=True)
    target = args.out / 'hu.sqlite'; shutil.copyfile(args.v9 / 'hu.sqlite', target)
    hu = sqlite3.connect(target); en = sqlite3.connect(f'file:{args.v9 / "en.sqlite"}?mode=ro', uri=True)
    dropped = subtitle_words(hu, en, wiktionary)
    hu.executemany("DELETE FROM vocabulary WHERE language='hu' AND word=?", [(w,) for w, _ in dropped])
    hu.commit()
    assert hu.execute('PRAGMA integrity_check').fetchone()[0] == 'ok'
    counts = {t: hu.execute(f'SELECT count(*) FROM {t}').fetchone()[0] for t in ('vocabulary', 'terms', 'readings', 'direct_translations', 'inflections', 'etymologies')}
    hu.execute('VACUUM'); hu.close()
    packed = args.out / 'hu.sqlite.gz'
    with target.open('rb') as stream, packed.open('wb') as output:
        with gzip.GzipFile(filename='', fileobj=output, mode='wb', mtime=0, compresslevel=6) as zipped: shutil.copyfileobj(stream, zipped)
    digest = v8b.sha(target)
    assert hashlib.sha256(gzip.decompress(packed.read_bytes())).hexdigest() == digest
    catalog = dict(packs)
    catalog['hu'] = dict(packs['hu'], version=10, url=BASE + packed.name, database_bytes=target.stat().st_size,
                         compressed_bytes=packed.stat().st_size, database_sha256=digest, compressed_sha256=v8b.sha(packed),
                         counts=dict(packs['hu'].get('counts', {}), **counts))
    text = json.dumps(dict(published, packs=catalog), ensure_ascii=False, indent=2) + '\n'
    (args.out / 'language-packs.json').write_text(text, encoding='utf-8')
    (ROOT / 'docs/language-packs-v10-candidate.json').write_text(text, encoding='utf-8')
    LIST.write_text('# hu vocabulary rows dropped in language-packs-v10 (scripts/build-v10-packs.py): word<TAB>v9 rank\n'
                    + ''.join(f'{w}\t{r}\n' for w, r in dropped), encoding='utf-8')
    print(json.dumps({'dropped': len(dropped), 'dropped_under_50000': sum(1 for _, r in dropped if r < 50000),
                      'vocabulary': counts['vocabulary'], 'compressed_bytes': catalog['hu']['compressed_bytes']}))


if __name__ == '__main__':
    main()
