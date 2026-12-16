"""Export a useful offline core from the existing hash-verified licensed packs.

Full packs stay downloadable; this small bundle adds distinct noun senses and
language-specific etymologies before any download. Do not merge homographs.
"""
import argparse
import hashlib
import json
from pathlib import Path
import sqlite3
import sys
import unicodedata

sys.path.insert(0, str(Path(__file__).resolve().parent))
import origin_order

root = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser()
parser.add_argument('--packs-dir', type=Path, default=root / 'build/language-packs')
parser.add_argument('--direct-words', type=int, default=600, help='most frequent words per language given direct pairs')
parser.add_argument('--cache', type=Path, help='source cache holding the pinned English-edition Kaikki dumps (kaikki/en-*.jsonl.gz), '
                    'used to show origin notes in Wiktionary page order; without it the old text order is kept')
args = parser.parse_args()
# Origin notes: page order from the pinned dumps; paragraphs with a never-target term are dropped.
blocked = origin_order.never_target_pattern()
# Pack schema 2 builds write their catalog next to the packs; fall back to the app catalog.
built_catalog = args.packs_dir / 'language-packs.json'
catalog = json.loads((built_catalog if built_catalog.exists() else root / 'assets/language-packs.json').read_text(encoding='utf-8'))['packs']
languages = ['en', 'es', 'de', 'fr', 'it', 'hu', 'pt', 'tr']
concepts = 'water sun moon star earth sea river mountain tree flower bread milk coffee tea house school book music family friend mother father child day night morning evening time heart hand eye food city garden paradise carrot photograph etymology'.split()
preferred_senses = {
    'tea': '00799b094004a4acae297485',  # beverage rather than dried leaves
    'house': '1c2420e8e8b37f560fee6042',  # human abode
    'family': '05fa8cfebb13715a0206f70b',  # related people
    'star': 'c03d1b741b2b8b2f3f824c4d',  # celestial body
    'time': '609487c23c934adccb75c7f6',  # passing of events
    'garden': 'cffae617066531b094e18b19',  # flowers and plants
    'photograph': 'b9ea4618ccfd0c72dc1add06',  # picture; fotó in the Hungarian pack
    'etymology': '527ec9a2e40d8ee58d0fbe77',
}
preferred_terms = {('earth', 'de'): 'Erde', ('food', 'fr'): 'nourriture', ('photograph', 'tr'): 'fotoğraf'}

def fold(word):
    return ''.join(c for c in unicodedata.normalize('NFD', word.lower()) if not unicodedata.combining(c)).replace('ß', 'ss').replace('ı', 'i').replace('’', "'")

databases = {}
for code in languages:
    path = args.packs_dir / (code + '.sqlite')
    with path.open('rb') as stream:
        assert hashlib.file_digest(stream, 'sha256').hexdigest() == catalog[code]['database_sha256'], code
    databases[code] = sqlite3.connect(path.as_uri() + '?mode=ro', uri=True)
# Only headwords whose key has more than one origin note need an order.
wanted = {(code, word) for code, db in databases.items() for (word,) in db.execute(
    'SELECT DISTINCT word FROM etymologies WHERE folded IN (SELECT folded FROM etymologies GROUP BY folded HAVING count(*)>1)')}
order = origin_order.page_order(args.cache, languages, wanted) if args.cache else {}
# language-packs-v7 adds native-edition origins (origin_editions). The bundle keeps the English-edition
# rows only, as before v7, to stay within its size budget; the full packs carry every edition.
english = {}
for code, db in databases.items():
    if db.execute("SELECT 1 FROM sqlite_master WHERE name='origin_editions'").fetchone():
        english[code] = {(f, h) for f, h in db.execute("SELECT folded, text_hash FROM origin_editions WHERE edition='en'")}
def keep_for(code):
    if code not in english: return None
    return lambda folded, text: (folded, hashlib.sha256(text.encode('utf-8')).hexdigest()[:16]) in english[code]
if not args.cache: print('No --cache: origin notes keep the old (text) order', flush=True)

result = {'schema': 1, 'attribution': 'Wiktionary contributors via Kaikki/Wiktextract, CC BY-SA 4.0. Extracted from the verified AMK language packs; see language-packs.json and licenses/.', 'packs': {code: catalog[code]['database_sha256'] for code in languages}, 'senses': [], 'origins': {}}
for concept in concepts:
    sense = databases['en'].execute('SELECT s.id,s.label FROM terms t JOIN senses s ON s.id=t.sense_id WHERE t.language=? AND t.word=? AND s.pos=? ORDER BY s.priority,t.priority,s.id LIMIT 1', ('en', concept, 'noun')).fetchone()
    if not sense:
        raise ValueError(concept)
    if concept in preferred_senses:
        sense = databases['en'].execute('SELECT id,label FROM senses WHERE id=?', (preferred_senses[concept],)).fetchone()
    identifier, label = sense
    terms = {}
    for code, db in databases.items():
        words = [row[0] for row in db.execute('SELECT DISTINCT t.word FROM terms t WHERE t.sense_id=? AND t.language=? ORDER BY t.priority,COALESCE((SELECT min(v.rank) FROM vocabulary v WHERE v.language=t.language AND v.folded=t.folded),2000000000),length(t.word),t.word LIMIT 3', (identifier, code))]
        preferred = preferred_terms.get((concept, code))
        if preferred:
            assert db.execute('SELECT 1 FROM terms WHERE sense_id=? AND language=? AND word=?', (identifier, code, preferred)).fetchone()
            words = [preferred] + [word for word in words if word != preferred][:2]
        if words:
            terms[code] = words
            for word in words:
                notes = origin_order.notes(db, code, fold(word), word, order, blocked, keep=keep_for(code))
                if notes:
                    result['origins'][code + ':' + fold(word)] = '\n\n'.join(notes)
    result['senses'].append({'id': identifier, 'concept': concept, 'definition': label, 'terms': terms})

# Include a bounded common-word fallback across every part of speech, rather than
# shipping suggestions for words whose translations exist only in an optional pack.
# Sense IDs remain intact. Never infer equivalence from an English gloss.
selected = {sense['id'] for sense in result['senses']}
common = {}
for code, db in databases.items():
    for word, in db.execute('SELECT word FROM vocabulary WHERE language=? ORDER BY rank,word LIMIT 1000', (code,)):
        for sid, label in db.execute('SELECT s.id,s.label FROM terms t JOIN senses s ON t.sense_id=s.id WHERE t.language=? AND t.folded=? AND t.word=? ORDER BY s.priority,t.priority LIMIT 2', (code, fold(word), word)):
            common.setdefault(sid, label)
repairs = json.loads((root / 'docs/ios-dictionary-repairs.json').read_text(encoding='utf-8'))['repairs']
for repair in repairs:
    sid = repair['sense_id']
    label, = databases['en'].execute('SELECT label FROM senses WHERE id=?', (sid,)).fetchone()
    assert label == repair['sense_label']
    common[sid] = label
for sid, label in common.items():
    if sid in selected:
        continue
    terms = {}
    for code, db in databases.items():
        words = [row[0] for row in db.execute('SELECT t.word FROM terms t WHERE t.sense_id=? AND t.language=? ORDER BY t.priority,COALESCE((SELECT min(v.rank) FROM vocabulary v WHERE v.language=t.language AND v.folded=t.folded),2000000000),length(t.word),t.word LIMIT 3', (sid, code))]
        if words:
            terms[code] = words
    for repair in repairs:
        if repair['sense_id'] == sid:
            terms[repair['language']] = list(dict.fromkeys([repair['word']] + terms.get(repair['language'], [])))
            notes = origin_order.notes(databases[repair['language']], repair['language'], fold(repair['word']), repair['word'], order, blocked, limit=1, keep=keep_for(repair['language']))
            if notes:
                result['origins'][repair['language'] + ':' + fold(repair['word'])] = notes[0]
    if len(terms) >= 2:
        result['senses'].append({'id': sid, 'concept': label, 'definition': label, 'terms': terms, 'dictionaryOnly': not any(repair['sense_id'] == sid for repair in repairs)})
result['repairs'] = repairs
# Explicit repairs retain existing sense identity and carry reviewable evidence.
shared = json.loads((root / 'docs/shared-dictionary-repairs.json').read_text(encoding='utf-8'))
result['excludedSenses'] = shared.get('excludedSenses', [])
result['senses'] = [sense for sense in result['senses'] if sense['id'] not in result['excludedSenses']]
result['defaults'] = shared['defaults']
result['languagePreferences'] = shared['languagePreferences']
for repair in shared['senses']:
    sid = repair['id']
    row = databases['en'].execute('SELECT label,pos FROM senses WHERE id=?', (sid,)).fetchone()
    assert row and row[0] == repair['definition'], sid
    sense = next((s for s in result['senses'] if s['id'] == sid), None)
    if sense is None:
        terms = {code: [w[0] for w in db.execute('SELECT word FROM terms WHERE sense_id=? AND language=? ORDER BY priority,length(word),word LIMIT 3', (sid,code))] for code,db in databases.items()}
        sense = dict(id=sid, concept=repair['concept'], definition=row[0], terms={c:w for c,w in terms.items() if w}, dictionaryOnly=True)
        result['senses'].append(sense)
    for code, words in repair.get('terms', {}).items():
        sense['terms'][code] = list(dict.fromkeys(words + sense['terms'].get(code, [])))
    sense['evidence'] = repair['evidence']
# Keep grammatical metadata for the Android SQLite materialization.
for sense in result['senses']:
    row = databases['en'].execute('SELECT pos,priority FROM senses WHERE id=?', (sense['id'],)).fetchone()
    if row:
        sense['pos'], sense['priority'] = row


# Export attested noun plurals for bundled senses. Case endings are resolved only
# through these verified forms, never by unrestricted stemming or gloss joins.
result['nounPlurals'] = {}
for code, db in databases.items():
    plurals = {}
    for sense in result['senses']:
        for lemma in sense['terms'].get(code, []):
            form = db.execute("SELECT word FROM inflections WHERE language=? AND lemma=? AND pos='noun' AND number='plural' ORDER BY length(word),word LIMIT 1", (code, lemma)).fetchone()
            if form:
                plurals[lemma] = form[0]
    result['nounPlurals'][code] = plurals

# More everyday origins, including words in the existing conversational bundle.
core = json.loads((root / 'assets/conversation-core.json').read_text(encoding='utf-8'))
for sense in core['senses'] + result['senses']:
    for code, words in sense['terms'].items():
        for word in words:
            if code not in databases:
                continue
            rows = origin_order.notes(databases[code], code, fold(word), word, order, blocked, keep=keep_for(code))
            if rows and code + ':' + fold(word) not in result['origins']:
                result['origins'][code + ':' + fold(word)] = '\n\n'.join(rows)

# Direct per-pair translations for the most frequent words (pack schema 2), compact so
# the keyboard extension's bundle stays small: {lang: {folded: "de=Affe;en=monkey;..."}},
# the first-ranked target per language, exact source spelling preferred.
result['direct'] = {}
for code, db in databases.items():
    if not db.execute("SELECT 1 FROM sqlite_master WHERE name='direct_translations'").fetchone():
        continue
    entries = {}
    for word, in db.execute('SELECT word FROM vocabulary WHERE language=? AND rank<=100000 ORDER BY rank,word', (code,)):
        key = fold(word)
        if key in entries: continue
        pairs = []
        for target in languages:
            if target == code: continue
            row = db.execute('SELECT tgt_word FROM direct_translations WHERE src_lang=? AND src_folded=? AND tgt_lang=? ORDER BY (src_word=?) DESC,rank LIMIT 1', (code, key, target, word)).fetchone()
            if row and '=' not in row[0] and ';' not in row[0]: pairs.append(target + '=' + row[0])
        if pairs: entries[key] = ';'.join(pairs)
        if len(entries) >= args.direct_words: break
    result['direct'][code] = entries
if result['direct']: result['schema'] = 2

(root / 'assets/bundled-dictionary.json').write_text(json.dumps(result, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
print(f"Bundled {len(result['senses'])} senses, {sum(len(s['terms']) for s in result['senses'])} language/sense pairs and {len(result['origins'])} language-specific origins")
