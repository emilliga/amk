"""Give every origin note of the language-packs-v10 packs its origin_editions row again.

  python -I -X utf8 scripts/repair-origin-editions.py [--packs build/language-packs-v10] [--check]

origin_editions names each etymologies row's Wiktionary edition by text_hash, the first 16 hex digits of the SHA-256
of the row's UTF-8 text. The v10 enrichment (build-etymology-enrichment.py, build-latin-enrichment.py) appended a
"Descendants: ..." line to a word's first origin note and added missing notes, but kept the old hashes, so 46,081
notes lost their edition (the app then cannot label or group them, and the iOS bundle drops them).

Per row without an edition row:
- text with a "Descendants:" line: the edition row of the text without that line moves to the new hash (same edition
  and position);
- otherwise (a note the enrichment added from English Wiktionary): edition "en", position unknown (NULL).
Afterwards the pack is vacuumed, recompressed (mtime 0, level 6, as the build scripts do) and its catalog entry in
docs/language-packs-v10-candidate.json updated. --check only counts and exits 1 when a row has no edition.
"""
import argparse, gzip, hashlib, json, pathlib, shutil, sqlite3, sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
CATALOG = ROOT / 'docs/language-packs-v10-candidate.json'
MARK = '\nDescendants: '


def text_hash(text):
    return hashlib.sha256(text.encode('utf-8')).hexdigest()[:16]


def missing(db):
    """(language, folded, text) of every etymologies row without an origin_editions row."""
    known = {(lang, folded, h) for lang, folded, h in db.execute('SELECT language, folded, text_hash FROM origin_editions')}
    return [(lang, folded, text) for lang, folded, text in db.execute('SELECT language, folded, text FROM etymologies')
            if (lang, folded, text_hash(text)) not in known]


def repair(db):
    moved = added = 0
    for lang, folded, text in missing(db):
        new = text_hash(text)
        old = None
        if MARK in text:
            base = text[:text.rindex(MARK)]
            for candidate in (base, base + '\n', base + ' '):
                row = db.execute('SELECT edition, position FROM origin_editions WHERE language=? AND folded=? AND text_hash=?',
                                 (lang, folded, text_hash(candidate))).fetchone()
                if row:
                    old = (text_hash(candidate), row); break
        if old:
            # Keep the old row too when another current note still has that text (the same note under two spellings).
            db.execute('INSERT OR IGNORE INTO origin_editions VALUES(?,?,?,?,?)', (lang, folded, new, old[1][0], old[1][1]))
            moved += 1
        else:
            db.execute('INSERT OR IGNORE INTO origin_editions VALUES(?,?,?,?,?)', (lang, folded, new, 'en', None))
            added += 1
    # Edition rows that no note's text matches any longer.
    current = {(lang, folded, text_hash(text)) for lang, folded, text in db.execute('SELECT language, folded, text FROM etymologies')}
    stale = [key for key in db.execute('SELECT language, folded, text_hash FROM origin_editions') if key not in current]
    db.executemany('DELETE FROM origin_editions WHERE language=? AND folded=? AND text_hash=?', stale)
    return moved, added, len(stale)


def sha_size(path):
    digest, size = hashlib.sha256(), 0
    with open(path, 'rb') as handle:
        for block in iter(lambda: handle.read(1 << 20), b''):
            digest.update(block); size += len(block)
    return digest.hexdigest(), size


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--packs', type=pathlib.Path, default=ROOT / 'build/language-packs-v10')
    parser.add_argument('--check', action='store_true')
    args = parser.parse_args()
    catalog = json.loads(CATALOG.read_text(encoding='utf-8'))
    failed = 0
    for database in sorted(args.packs.glob('*.sqlite')):
        code = database.stem
        db = sqlite3.connect(database)
        if not db.execute("SELECT 1 FROM sqlite_master WHERE name='origin_editions'").fetchone():
            db.close(); continue
        if args.check:
            count = len(missing(db)); db.close()
            print(f'{code}: {count} origin notes without an edition'); failed += count > 0
            continue
        entry = catalog['packs'][code]
        if missing(db):
            moved, added, stale = repair(db)
            db.commit()
            assert not missing(db), code
            db.execute('VACUUM')
            print(f'{code}: {moved} moved to the note with descendants, {added} English-edition notes added, {stale} stale rows removed', flush=True)
        assert db.execute('PRAGMA integrity_check').fetchone()[0] == 'ok', f'{code}: the database fails its integrity check'
        editions = db.execute('SELECT count(*) FROM origin_editions').fetchone()[0]
        db.close()
        packed = database.with_name(database.name + '.gz')
        database_sha, database_bytes = sha_size(database)
        if (database_sha, database_bytes) == (entry['database_sha256'], entry['database_bytes']) and \
                sha_size(packed) == (entry['compressed_sha256'], entry['compressed_bytes']):
            continue  # already repaired and recorded
        # This laptop has flipped bits in written files twice (th.sqlite, de.sqlite.gz on 15 Dec 2026): every
        # compressed file is read back and decompressed before it is recorded, and written again if that fails.
        for attempt in range(1, 4):
            with open(database, 'rb') as stream, open(packed, 'wb') as output:
                with gzip.GzipFile(filename='', fileobj=output, mode='wb', mtime=0, compresslevel=6) as zipped:
                    shutil.copyfileobj(stream, zipped)
            try:
                if hashlib.sha256(gzip.decompress(packed.read_bytes())).hexdigest() == database_sha: break
            except (OSError, EOFError) as error:
                print(f'{code}: compressed file failed its read-back ({error}), attempt {attempt}', flush=True)
        else:
            raise SystemExit(f'{code}: could not write a compressed file that reads back')
        entry['database_sha256'], entry['database_bytes'] = database_sha, database_bytes
        entry['compressed_sha256'], entry['compressed_bytes'] = sha_size(packed)
        entry.setdefault('counts', {})['origin_editions'] = editions
        CATALOG.write_text(json.dumps(catalog, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')  # after every pack
        print(f'{code}: recorded ({entry["compressed_bytes"]:,} bytes compressed)', flush=True)
    if not args.check:
        CATALOG.write_text(json.dumps(catalog, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
        shutil.copyfile(CATALOG, args.packs / 'language-packs.json')  # the build folder's copy, read by the pack tests
    return 1 if failed else 0


if __name__ == '__main__':
    sys.exit(main())
