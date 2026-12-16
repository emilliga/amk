"""Drop the English names and words a subtitle frequency list brought into a v10 pack candidate (the hu rule, for the others).

  python -I -X utf8 scripts/build-subtitle-cleanup.py <source-cache> --code <code> [--out build/language-packs-v10] [--en <dir with en.sqlite>]

Owner, 11 Dec 2026 (language test): "Jarod" also came from the ES and PT packs; queue item "Names and English words in other
packs: apply the v10 hu rule (scripts/build-v10-packs.py) to the other subtitle-ranked packs, each against its
English-Wiktionary dump". The rule is build-v10-packs.subtitle_words: a vocabulary row goes when nothing else in the pack
backs that exact spelling, English Wiktionary's dump for the language has no headword or form spelled so, and the English
pack has the spelling under rank 50,000. It works on the v10 candidate in place (already enriched with origins) and updates
only that pack's entry in <out>/language-packs.json and docs/language-packs-v10-candidate.json.
Misspellings too (queue item "Misspelled accent variants take slots": Perchè): a spelling whose every Wiktionary sense is
"misspelling of X" leaves the vocabulary when X is in it, so it is no longer suggested; its form row stays, so typing it
still finds X. A real word spelled like a misspelling (Dziękuje, "he thanks") stays. The dropped spellings go to
docs/subtitle-words-v10/<code>.txt for review. Rerunning drops nothing new. Nothing is published.
"""
import argparse, gzip, hashlib, importlib.util, json, pathlib, shutil, sqlite3, sys

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
def load(name, file):
    spec = importlib.util.spec_from_file_location(name, ROOT / 'scripts' / file); module = importlib.util.module_from_spec(spec); spec.loader.exec_module(module); return module
v10 = load('build_v10_packs', 'build-v10-packs.py')
enrichment = load('etymology_enrichment', 'build-etymology-enrichment.py')

# Latin-script packs ranked by OpenSubtitles (FrequencyWords); hu was cleaned by build-v10-packs.py.
CODES = ('es', 'fr', 'it', 'pt', 'de', 'tr', 'pl', 'nl', 'cs')


def misspellings(path):
    """{spelling: correct spelling} for headwords whose every sense is a misspelling of another word."""
    out, real = {}, set()
    with gzip.open(path, 'rt', encoding='utf-8') as stream:
        for line in stream:
            entry = json.loads(line); word = entry.get('word', '').lower(); targets = []
            for sense in entry.get('senses', []) or []:
                if 'misspelling' in (sense.get('tags') or []) and (sense.get('alt_of') or sense.get('form_of')):
                    targets.append(((sense.get('alt_of') or sense.get('form_of'))[0].get('word') or '').lower())
                elif sense.get('glosses'): real.add(word)
            if targets and targets[0]: out.setdefault(word, targets[0])
    return {w: t for w, t in out.items() if w not in real and t != w}


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('cache')
    parser.add_argument('--code', required=True, choices=CODES)
    parser.add_argument('--out', type=pathlib.Path, default=ROOT / 'build/language-packs-v10')
    parser.add_argument('--en', type=pathlib.Path, default=pathlib.Path(r'C:/Users/emili/Documents/Codex/AMK/direct-dictionary-cache/packs-v9'))
    args = parser.parse_args(); code = args.code
    published = json.loads((ROOT / 'assets/language-packs.json').read_text(encoding='utf-8'))
    if enrichment.sha(args.en / 'en.sqlite') != published['packs']['en']['database_sha256']: raise SystemExit('en.sqlite is not the published pack')
    catalog_path = args.out / 'language-packs.json'
    catalog = json.loads(catalog_path.read_text(encoding='utf-8'))
    target = args.out / f'{code}.sqlite'
    if enrichment.sha(target) != catalog['packs'][code]['database_sha256']: raise SystemExit(f'{target} is not the v10 candidate in the catalog')
    dumped = enrichment.source(args.cache, f'kaikki/en-{code}.jsonl.gz')
    wrong = misspellings(dumped)
    wiktionary = v10.wiktionary_spellings(dumped) - set(wrong)
    db = sqlite3.connect(target); en = sqlite3.connect(f'file:{args.en / "en.sqlite"}?mode=ro', uri=True)
    english = {w: r for w, r in en.execute("SELECT lower(word), min(rank) FROM vocabulary WHERE language='en' GROUP BY lower(word)")}
    described = v10.backed(db, code)
    dropped = sorted(((w, r) for w, r in db.execute('SELECT word, rank FROM vocabulary WHERE language=?', (code,))
                      if w.lower() not in described and w.lower() not in wiktionary and english.get(w.lower(), v10.ENGLISH_COMMON) < v10.ENGLISH_COMMON),
                     key=lambda row: (row[1], row[0]))
    present = {w.lower() for (w,) in db.execute('SELECT word FROM vocabulary WHERE language=?', (code,))}
    dropped += sorted(((w, r) for w, r in db.execute('SELECT word, rank FROM vocabulary WHERE language=?', (code,))
                       if wrong.get(w.lower()) in present and (w, r) not in dropped), key=lambda row: (row[1], row[0]))
    db.executemany('DELETE FROM vocabulary WHERE language=? AND word=?', [(code, w) for w, _ in dropped])
    db.commit()
    assert db.execute('PRAGMA integrity_check').fetchone()[0] == 'ok'
    counts = {t: db.execute(f'SELECT count(*) FROM {t}').fetchone()[0] for t in ('vocabulary', 'senses', 'terms', 'inflections', 'etymologies', 'direct_translations')}
    db.execute('VACUUM'); db.close()
    packed = args.out / f'{code}.sqlite.gz'
    with target.open('rb') as stream, packed.open('wb') as output:
        with gzip.GzipFile(filename='', fileobj=output, mode='wb', mtime=0, compresslevel=6) as zipped: shutil.copyfileobj(stream, zipped)
    digest = enrichment.sha(target)
    assert hashlib.sha256(gzip.decompress(packed.read_bytes())).hexdigest() == digest
    catalog['packs'][code] = dict(catalog['packs'][code], database_bytes=target.stat().st_size, compressed_bytes=packed.stat().st_size,
                                  database_sha256=digest, compressed_sha256=enrichment.sha(packed), counts=dict(catalog['packs'][code].get('counts', {}), **counts))
    text = json.dumps(catalog, ensure_ascii=False, indent=2) + '\n'
    catalog_path.write_text(text, encoding='utf-8'); (ROOT / 'docs/language-packs-v10-candidate.json').write_text(text, encoding='utf-8')
    # The list keeps the rows earlier runs dropped (a rerun only adds what is new).
    listing = ROOT / f'docs/subtitle-words-v10/{code}.txt'; listing.parent.mkdir(exist_ok=True)
    earlier = [tuple(line.split('\t')) for line in listing.read_text(encoding='utf-8').splitlines()[1:]] if listing.exists() else []
    rows = sorted({(w, int(r)) for w, r in earlier} | set(dropped), key=lambda row: (row[1], row[0]))
    listing.write_text(f'# {code} vocabulary rows dropped in language-packs-v10 (scripts/build-subtitle-cleanup.py): word<TAB>v9 rank\n'
                       + ''.join(f'{w}\t{r}\n' for w, r in rows), encoding='utf-8')
    print(code, json.dumps({'dropped': len(dropped), 'dropped_under_50000': sum(1 for _, r in dropped if r < 50000), 'vocabulary': counts['vocabulary']}))


if __name__ == '__main__':
    main()
