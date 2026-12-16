"""Generate the iOS fallback from verified AMK vocabulary databases."""
import argparse
import hashlib
import json
from pathlib import Path
import sqlite3

root = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--combined', type=Path, help='Use the bundled, manifest-verified combined lexicon instead of separate language packs.')
args = parser.parse_args()
catalog = json.loads((root / 'assets/language-packs.json').read_text())['packs']
combined_hash = json.loads((root / 'assets/lexicon-parts.json').read_text())['database_sha256']
languages = ['es', 'en', 'de', 'fr', 'it', 'hu', 'pt', 'tr']
limit = 3000
result = {'schema': 1, 'packs': {}}
if args.combined:
    with args.combined.open('rb') as source:
        if hashlib.file_digest(source, 'sha256').hexdigest() != combined_hash:
            raise ValueError('Combined lexicon does not match assets/lexicon-parts.json')
    result['combined_sha256'] = combined_hash
for code in languages:
    path = args.combined or root / 'build/language-packs' / (code + '.sqlite')
    source_hash = combined_hash if args.combined else catalog[code]['database_sha256']
    if not args.combined:
        with path.open('rb') as source:
            if hashlib.file_digest(source, 'sha256').hexdigest() != source_hash:
                raise ValueError(f'{code} does not match assets/language-packs.json')
    words, seen = [], set()
    with sqlite3.connect(path.resolve().as_uri() + '?mode=ro', uri=True) as db:
        for word, rank in db.execute('SELECT word,rank FROM vocabulary WHERE language=? ORDER BY rank,word', (code,)):
            if word in seen or any(c.isspace() for c in word) or not any(c.isalpha() for c in word):
                continue
            seen.add(word)
            words.append([word, rank])
            if len(words) == limit:
                break
    if len(words) != limit:
        raise ValueError(f'{code} has only {len(words)} eligible starter words')
    result['packs'][code] = {'sha256': source_hash, 'words': words}
target = root / 'assets/starter-vocabulary.json'
target.write_text(json.dumps(result, ensure_ascii=False, separators=(',', ':')) + '\n', encoding='utf-8')
print('Wrote', sum(len(p['words']) for p in result['packs'].values()), 'ranked starter words')
