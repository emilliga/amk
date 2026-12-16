"""Build the android-details-v2 synonyms pack from the pinned open sources in docs/synonym-sources.json.

Owner, 16 Dec 2026: "find a trustable open ... source for every language ... Do the same for synonyms", then
"Yes, synonyms first". The v1 pack (Wiktionary senses and Princeton WordNet, 8 languages) is kept and the open wordnets
(OMW 2.0, Open English WordNet) and OpenThesaurus are added. A single word keeps at most 10 synonyms of up to two words,
those sharing the most senses with it first (the app's query shows up to 16).

Usage: build-synonym-pack.py <source dir> [--out build/android-detail-packs-v2]
The output is deterministic: run it twice and compare the hashes (the laptop's memory is faulty).
"""

import argparse
from contextlib import closing
import gzip
import hashlib
import io
import json
import lzma
import re
import shutil
import sqlite3
import tarfile
import unicodedata
import xml.etree.ElementTree as ET
import zipfile
from collections import defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
MANIFEST = ROOT / 'docs/synonym-sources.json'
PER_WORD = 10
MAX_PEER_WORDS = 2  # a synonym of up to two words; a typed word is never a phrase, so phrases are not keys


def fold(value):
    """LanguageEngine.fold, fold version 3 (docs/fold-rules.md); same as scripts/build-language-packs.py."""
    output = []; latin = False
    for c in unicodedata.normalize('NFD', value.lower()):
        mark = unicodedata.category(c).startswith('M')
        if mark and latin:
            continue
        if not mark:
            name = unicodedata.name(c, ''); latin = 'LATIN' in name or 'GREEK' in name or 'ARABIC' in name
        output.append(c)
    return (unicodedata.normalize('NFC', ''.join(output)).replace('ß', 'ss').replace('ı', 'i').replace('’', "'").replace('ς', 'σ')
            .replace('ـ', '').replace('ى', 'ي').replace('ة', 'ه').replace('ٱ', 'ا'))


def digest(path):
    with path.open('rb') as source:
        return hashlib.file_digest(source, 'sha256').hexdigest()


def clean(word):
    word = re.sub(r'\s*\([^)]*\)', '', word.replace('_', ' ')).strip()
    return ' '.join(word.split())


def wordnet_groups(path, lexicon):
    """Synsets of one WN-LMF lexicon: {synset id: [lemma, ...]} and its LICENSE text."""
    if path.name.endswith('.tar.xz'):
        with tarfile.open(path, 'r:xz') as archive:
            xml = archive.extractfile(f'{lexicon}/{lexicon}.xml').read()
            notice = archive.extractfile(f'{lexicon}/LICENSE').read().decode('utf-8', 'replace')
    else:
        xml = gzip.decompress(path.read_bytes())
        notice = 'Open English WordNet, https://en-word.net, licensed under CC BY 4.0 (https://creativecommons.org/licenses/by/4.0/).'
    groups = defaultdict(list)
    for _, element in ET.iterparse(io.BytesIO(xml), events=('end',)):
        if element.tag == 'LexicalEntry':
            lemma = element.find('Lemma')
            word = clean(lemma.get('writtenForm', '')) if lemma is not None else ''
            if word:
                for sense in element.findall('Sense'):
                    groups[sense.get('synset')].append(word)
            element.clear()
    return groups, notice


def thesaurus_groups(path):
    with zipfile.ZipFile(path) as archive:
        text = archive.read('openthesaurus.txt').decode('utf-8')
        notice = archive.read('LICENSE.txt').decode('utf-8')
    groups = {}
    for number, line in enumerate(text.splitlines()):
        if line.startswith('#') or not line.strip():
            continue
        words = [clean(word) for word in line.split(';')]
        groups[f'ot-{number}'] = [word for word in words if word]
    return groups, notice


def add_groups(scores, language, groups):
    for words in groups.values():
        unique = list(dict.fromkeys(words))
        if len(unique) < 2:
            continue
        for word in unique:
            if ' ' in word:
                continue
            key = fold(word)
            for peer in unique:
                if fold(peer) != key and len(peer.split()) <= MAX_PEER_WORDS:
                    scores[(language, key)][peer] += 1


def build(sources, output):
    manifest = json.loads(MANIFEST.read_text(encoding='utf-8'))
    pinned = [manifest['base']] + manifest['wordnets'] + manifest['thesauri'] + [manifest['omw_index']]
    for item in pinned:
        found = digest(sources / item['file'])
        if found != item['sha256']:
            raise SystemExit(f"{item['file']}: {found} does not match the pinned {item['sha256']}")
    scores = defaultdict(lambda: defaultdict(int))
    notices = []
    base = gzip.decompress((sources / manifest['base']['file']).read_bytes())
    base_path = output / 'v1-synonyms.sqlite'
    output.mkdir(parents=True, exist_ok=True)
    base_path.write_bytes(base)
    with closing(sqlite3.connect(base_path)) as v1:
        for language, folded, value in v1.execute('SELECT language, folded, value FROM details'):
            scores[(language, folded)][value] += 1
        notices += [(source, notice) for source, notice in v1.execute('SELECT source, notice FROM attribution')]
    base_path.unlink()
    notices.insert(0, (manifest['base']['source'], 'Wiktionary content via Kaikki.org/Wiktextract, CC BY-SA 4.0 (https://creativecommons.org/licenses/by-sa/4.0/).'))
    for item in manifest['wordnets']:
        groups, notice = wordnet_groups(sources / item['file'], item['lexicon'])
        add_groups(scores, item['language'], groups)
        notices.append((f"{item['source']} ({item['license']})", notice))
        print(item['lexicon'], item['language'], len(groups), flush=True)
    for item in manifest['thesauri']:
        groups, notice = thesaurus_groups(sources / item['file'])
        add_groups(scores, item['language'], groups)
        notices.append((f"{item['source']} ({item['license']})", notice))
        print('openthesaurus', item['language'], len(groups), flush=True)

    database = output / 'synonyms.sqlite'
    database.unlink(missing_ok=True)
    counts = defaultdict(int)
    with closing(sqlite3.connect(database)) as pack:
        pack.executescript((ROOT / 'assets/pack-schema.sql').read_text(encoding='utf-8'))
        # rank: 0 is the synonym sharing the most senses; the app orders by it (v1 packs ordered by length).
        pack.execute('''CREATE TABLE details(language TEXT, folded TEXT, value TEXT, rank INTEGER NOT NULL,
                        PRIMARY KEY(language, folded, value)) WITHOUT ROWID''')
        pack.execute('CREATE TABLE attribution(source TEXT, notice TEXT)')
        rows = []
        for (language, folded), peers in sorted(scores.items()):
            best = sorted(peers.items(), key=lambda item: (-item[1], len(item[0]), item[0]))[:PER_WORD]
            for rank, (value, _) in enumerate(best):
                rows.append((language, folded, value, rank))
            counts[language] += len(best)
        pack.executemany('INSERT OR IGNORE INTO details VALUES (?,?,?,?)', rows)
        pack.executemany('INSERT INTO attribution VALUES (?,?)', notices)
        pack.commit()
        pack.execute('VACUUM')
        assert pack.execute('PRAGMA integrity_check').fetchone() == ('ok',)
        stored = dict(pack.execute('SELECT language, count(*) FROM details GROUP BY language'))
    archive = database.with_suffix('.sqlite.gz')
    with database.open('rb') as data, archive.open('wb') as compressed:
        with gzip.GzipFile(filename='', fileobj=compressed, mode='wb', mtime=0, compresslevel=9) as stream:
            shutil.copyfileobj(data, stream)
    if gzip.decompress(archive.read_bytes()) != database.read_bytes():
        raise SystemExit('read-back of the compressed pack failed')
    entry = {
        'schema': 1,
        'ranked': True,
        'url': f"https://github.com/emilliga/amk-language-packs/releases/download/{manifest['release']}/{archive.name}",
        'database_bytes': database.stat().st_size,
        'database_sha256': digest(database),
        'compressed_bytes': archive.stat().st_size,
        'compressed_sha256': digest(archive),
        'counts': dict(sorted(stored.items())),
    }
    (output / 'synonyms.json').write_text(json.dumps(entry, indent=2) + '\n', encoding='utf-8')
    print(json.dumps(entry, indent=2))


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('sources', type=Path)
    parser.add_argument('--out', type=Path, default=ROOT / 'build/android-detail-packs-v2')
    args = parser.parse_args()
    build(args.sources.resolve(), args.out.resolve())
