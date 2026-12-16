"""Export optional SQLite dictionaries from the pinned, unpacked AMK lexicon."""

import argparse
import gzip
import hashlib
import json
from pathlib import Path
import shutil
import sqlite3
import tarfile


ROOT = Path(__file__).resolve().parents[1]
RELEASE = 'android-details-v1'
LANGUAGES = ('de', 'en', 'es', 'fr', 'hu', 'it', 'pt', 'tr')
WORDNET_SHA256 = '640db279c949a88f61f851dd54ebbb22d003f8b90b85267042ef85a3781d3a52'
QUERIES = {
    'etymology': '''SELECT e.language, e.folded, e.word, e.text, e.source_word
                    FROM etymologies e JOIN shortlist w USING (language, folded)''',
    'meanings': '''SELECT DISTINCT t.language, t.folded, s.label
                   FROM shortlist w JOIN terms t USING (language, folded)
                   JOIN senses s ON s.id=t.sense_id
                   WHERE s.label NOT IN ('', 'Translations') AND s.source_language='en' ''',
    'synonyms': '''SELECT DISTINCT t.language, t.folded, peer.word
                   FROM shortlist w JOIN terms t USING (language, folded)
                   JOIN terms peer ON peer.sense_id=t.sense_id AND peer.language=t.language
                   WHERE peer.folded<>t.folded''',
}


def digest(path):
    with path.open('rb') as source:
        return hashlib.file_digest(source, 'sha256').hexdigest()


def english_synonyms(wordnet, shortlist):
    with tarfile.open(wordnet, 'r:gz') as archive:
        for part in ('adj', 'adv', 'noun', 'verb'):
            with archive.extractfile(f'WordNet-3.0/dict/data.{part}') as data:
                for line in data:
                    if not line[:1].isdigit():
                        continue
                    fields = line.decode('ascii').split()
                    end = 4 + 2 * int(fields[3], 16)
                    words = [field.replace('_', ' ').split('(')[0] for field in fields[4:end:2]]
                    for word in words:
                        key = word.lower()
                        if key in shortlist:
                            yield from (('en', key, peer) for peer in words if peer.lower() != key)


def build(source, wordnet, output):
    output.mkdir(parents=True, exist_ok=True)
    schema = (ROOT / 'assets/pack-schema.sql').read_text(encoding='utf-8')
    catalog = {}
    with sqlite3.connect(source.as_uri() + '?mode=ro', uri=True) as lexicon:
        lexicon.execute('CREATE TEMP TABLE shortlist(language TEXT, folded TEXT, PRIMARY KEY(language, folded)) WITHOUT ROWID')
        for code in LANGUAGES:
            lexicon.execute('''INSERT OR IGNORE INTO shortlist
                               SELECT language, folded FROM vocabulary
                               WHERE language=? ORDER BY rank, word LIMIT 25000''', (code,))

        for kind, query in QUERIES.items():
            database = output / f'{kind}.sqlite'
            database.unlink(missing_ok=True)
            with sqlite3.connect(database) as pack:
                pack.executescript(schema)
                if kind == 'etymology':
                    pack.executemany('INSERT OR IGNORE INTO etymologies VALUES (?,?,?,?,?)', lexicon.execute(query))
                    table = 'etymologies'
                else:
                    pack.execute('''CREATE TABLE details(language TEXT, folded TEXT, value TEXT,
                                    PRIMARY KEY(language, folded, value)) WITHOUT ROWID''')
                    pack.executemany('INSERT INTO details VALUES (?,?,?)', lexicon.execute(query))
                    if kind == 'synonyms':
                        english = {row[0] for row in lexicon.execute("SELECT folded FROM shortlist WHERE language='en'")}
                        pack.executemany('INSERT OR IGNORE INTO details VALUES (?,?,?)', english_synonyms(wordnet, english))
                        pack.execute('CREATE TABLE attribution(source TEXT, notice TEXT)')
                        with tarfile.open(wordnet, 'r:gz') as archive:
                            notice = archive.extractfile('WordNet-3.0/LICENSE').read().decode('utf-8')
                        pack.execute('INSERT INTO attribution VALUES (?,?)', ('Princeton WordNet 3.0', notice))
                        (output / 'WordNet-LICENSE.txt').write_text(notice, encoding='utf-8')
                    table = 'details'
                counts = dict(pack.execute(f'SELECT language, count(*) FROM {table} GROUP BY language'))
                assert set(counts) == set(LANGUAGES), counts
                pack.commit()
                pack.execute('VACUUM')
                assert pack.execute('PRAGMA integrity_check').fetchone() == ('ok',)
            archive = database.with_suffix('.sqlite.gz')
            with database.open('rb') as data, archive.open('wb') as compressed:
                with gzip.GzipFile(filename='', fileobj=compressed, mode='wb', mtime=0) as stream:
                    shutil.copyfileobj(data, stream)
            catalog[kind] = {
                'schema': 1,
                'url': f'https://github.com/emilliga/amk-language-packs/releases/download/{RELEASE}/{archive.name}',
                'database_bytes': database.stat().st_size,
                'database_sha256': digest(database),
                'compressed_bytes': archive.stat().st_size,
                'compressed_sha256': digest(archive),
                'counts': counts,
            }
            print(kind, sum(counts.values()), archive.stat().st_size, flush=True)
    (output / 'android-detail-packs.json').write_text(json.dumps(catalog, indent=2) + '\n', encoding='utf-8')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('lexicon', type=Path)
    parser.add_argument('wordnet', type=Path, help='Official WordNet-3.0.tar.gz from wordnetcode.princeton.edu/3.0/')
    args = parser.parse_args()
    source = args.lexicon.resolve()
    manifest = json.loads((ROOT / 'assets/lexicon-parts.json').read_text(encoding='utf-8'))
    if digest(source) != manifest['database_sha256']:
        parser.error('lexicon does not match the pinned AMK manifest')
    if digest(args.wordnet) != WORDNET_SHA256:
        parser.error('WordNet archive does not match the pinned Princeton release')
    build(source, args.wordnet, ROOT / 'build/android-detail-packs')
