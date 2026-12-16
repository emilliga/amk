"""Rerank the readings of the published zh-Hans and zh-Hant packs in frequency order.

Usage: python -I -X utf8 scripts/rerank-chinese-packs.py <published-dir> <jieba dict.txt> <Unihan.zip>
       --out build/language-packs-v6 --release language-packs-v6

<published-dir> holds the zh-Hans/zh-Hant .sqlite.gz files that --out/language-packs.json
lists; both hashes must match that catalog. The CEDICT content is unchanged; only
readings.rank and vocabulary.rank change (see chinese_frequency.py). The catalog entries
gain "reading_rank": "frequency", the frequency sources, and the new release's version
and URL. The unpublished candidate catalog docs/<release>-candidate.json is rewritten.
"""
import argparse, gzip, hashlib, json, pathlib, shutil, sqlite3, sys

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import chinese_frequency as cf

ROOT = pathlib.Path(__file__).resolve().parents[1]


def sha(path):
    with open(path, 'rb') as f: return hashlib.file_digest(f, 'sha256').hexdigest()


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('published'); parser.add_argument('jieba'); parser.add_argument('unihan')
    parser.add_argument('--out', required=True); parser.add_argument('--release', required=True)
    options = parser.parse_args()
    out = pathlib.Path(options.out); catalog_path = out / 'language-packs.json'
    catalog = json.loads(catalog_path.read_text(encoding='utf-8'))
    counts, shares = cf.jieba_counts(options.jieba), cf.pinlu(options.unihan)
    simplified_by_rank = None
    for code in ('zh-Hans', 'zh-Hant'):
        entry = catalog['packs'][code]
        if entry.get('reading_rank') == cf.RANK_FLAG: raise SystemExit(f'{code} is already reranked in {catalog_path}')
        packed = pathlib.Path(options.published) / f'{code}.sqlite.gz'
        if sha(packed) != entry['compressed_sha256']: raise SystemExit(f'{packed} does not match the catalog')
        path = out / f'{code}.sqlite'
        with gzip.open(packed, 'rb') as stream, path.open('wb') as output: shutil.copyfileobj(stream, output)
        if sha(path) != entry['database_sha256']: raise SystemExit(f'{packed} does not decompress to the catalog database')
        db = sqlite3.connect(path)
        if code == 'zh-Hans':  # the CEDICT line of each simplified row, for the traditional pack
            simplified_by_rank = {rank: word for word, rank in db.execute('SELECT word, rank FROM readings')}
        counted = cf.rerank(db, code, counts, shares, None if code == 'zh-Hans' else simplified_by_rank)
        db.commit()
        assert db.execute('PRAGMA integrity_check').fetchone()[0] == 'ok'
        table_counts = {t: db.execute(f'SELECT count(*) FROM {t}').fetchone()[0] for t in ('vocabulary', 'terms', 'readings')}
        assert table_counts == entry['counts'], (table_counts, entry['counts'])
        db.execute('VACUUM'); db.close()
        target = out / f'{code}.sqlite.gz'
        with path.open('rb') as stream, target.open('wb') as output:
            with gzip.GzipFile(filename='', fileobj=output, mode='wb', mtime=0, compresslevel=6) as zipped:
                shutil.copyfileobj(stream, zipped)
        check = hashlib.sha256()
        with gzip.open(target, 'rb') as stream:
            for block in iter(lambda: stream.read(1 << 20), b''): check.update(block)
        digest = sha(path)
        assert check.hexdigest() == digest, f'{target.name} does not decompress to {path.name}'
        entry.pop('fallback_url', None)  # added once the release is published
        entry.update(version=int(options.release.rsplit('-v', 1)[1]),
                     url=f'https://github.com/emilliga/amk-language-packs/releases/download/{options.release}/{code}.sqlite.gz',
                     database_bytes=path.stat().st_size, compressed_bytes=target.stat().st_size,
                     database_sha256=digest, compressed_sha256=sha(target), reading_rank=cf.RANK_FLAG,
                     license=entry['license'] + '; frequency order: jieba (MIT), Unihan kHanyuPinlu (Unicode License v3)')
        entry['sources'] = entry['sources'] + [{k: pin[k] for k in ('url', 'sha256', 'license')} for pin in (cf.JIEBA, cf.UNIHAN)]
        print(json.dumps({code: {'rows_counted': counted, 'rows': table_counts['readings'],
                                 'compressed_bytes': entry['compressed_bytes']}}), flush=True)
    text = json.dumps(catalog, ensure_ascii=False, indent=2) + '\n'
    catalog_path.write_text(text, encoding='utf-8')
    (ROOT / f'docs/{options.release}-candidate.json').write_text(text, encoding='utf-8')


if __name__ == '__main__':
    main()
