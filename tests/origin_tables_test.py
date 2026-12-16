"""language-packs-v7 origin tables (owner, 1 Dec 2026) against the schema P4 published, with the apps' own SQL.

P4's CREATE statements below are copied verbatim from scripts/patch-etymology-packs.py (claude/etymology-enrichment,
53bdb18), and text_hash is computed exactly as P4 does: sha256(text.encode('utf-8')).hexdigest()[:16].
Checks Android's aggregate copy (LanguagePacks.copyOrigins with OriginEditions' constants), the lookups both apps
run (OriginEditions.EDITION_QUERY / NAME_QUERY and their Swift twins), and the edition order they produce.
v6 packs have neither table and must merge and read exactly as before.

Set AMK_V7_PACK to a published v7 es.sqlite to also check real rows (mundo: es edition, then en).
"""
import hashlib, os, pathlib, re, sqlite3, unittest
root = pathlib.Path(__file__).resolve().parents[1]
java = (root / 'src/com/emili/adaptivekeyboard/OriginEditions.java').read_text(encoding='utf-8')
store = (root / 'src/com/emili/adaptivekeyboard/DictionaryStore.java').read_text(encoding='utf-8')
packs = (root / 'src/com/emili/adaptivekeyboard/LanguagePacks.java').read_text(encoding='utf-8')
swift = (root / 'ios/Shared/OriginEditions.swift').read_text(encoding='utf-8')
dictionary = (root / 'ios/Shared/OfflineDictionary.swift').read_text(encoding='utf-8')
SCHEMA = (root / 'assets/pack-schema.sql').read_text(encoding='utf-8')

# Verbatim from P4's scripts/patch-etymology-packs.py (53bdb18).
P4_SCHEMA = '''
CREATE TABLE IF NOT EXISTS origin_editions(language TEXT,folded TEXT,text_hash TEXT,edition TEXT,position INTEGER,
 PRIMARY KEY(language,folded,text_hash)) WITHOUT ROWID;
CREATE TABLE IF NOT EXISTS name_origins(language TEXT,folded TEXT,name TEXT,kind TEXT,text TEXT,edition TEXT,position INTEGER,
 PRIMARY KEY(language,folded,name,edition,text)) WITHOUT ROWID;
CREATE INDEX IF NOT EXISTS name_origin_lookup ON name_origins(language,folded);
'''
def text_sha(text): return hashlib.sha256(text.encode('utf-8')).hexdigest()[:16]  # P4's own function
def constant(source, name): return re.search(name + r'="([^"]+)"', source).group(1)
def swift_constant(name): return re.search(r'static let ' + name + r' = "([^"]+)"', swift).group(1)
EDITION_QUERY, NAME_QUERY = constant(java, 'EDITION_QUERY'), constant(java, 'NAME_QUERY')
EDITION_COLUMNS, NAME_COLUMNS = constant(java, 'EDITION_COLUMNS'), constant(java, 'NAME_COLUMNS')

ROWS = [  # (text, edition, position)
    ('Inherited from Old Spanish mundo, from Latin mundus.', 'en', 0),
    ('Del latín mundus.', 'es', 0),
    ('Del latín mundus, segunda acepción.', 'es', 1),
    ('Compare Portuguese mundo.', 'en', None),
]
def pack(v7):
    db = sqlite3.connect(':memory:'); db.executescript(SCHEMA)
    for text, _, _ in ROWS:
        db.execute("INSERT INTO etymologies(language,folded,word,text,source_word) VALUES('es','mundo','mundo',?,'mundo')", (text,))
    if v7:
        db.executescript(P4_SCHEMA)
        db.executemany('INSERT OR IGNORE INTO origin_editions VALUES(?,?,?,?,?)', [('es', 'mundo', text_sha(t), e, p) for t, e, p in ROWS])
        db.executemany('INSERT OR IGNORE INTO name_origins VALUES(?,?,?,?,?,?,?)', [
            ('es', 'madrid', 'Madrid', 'city', 'Formerly Magerit; etymology uncertain.', 'en', 0),
            ('es', 'madrid', 'Madrid', 'city', 'Del castellano antiguo Magerit.', 'es', 0),
            ('es', 'rosa', 'Rosa', 'given', 'Del latín Rosa.', 'es', None)])
    return db

def aggregate(source):
    """Android's aggregateLocked for one pack: the schema, the v7 tables, the old copy, then copyOrigins."""
    merged = sqlite3.connect(':memory:'); merged.executescript(SCHEMA)
    for name in ('CREATE_EDITIONS', 'CREATE_NAMES', 'INDEX_NAMES'): merged.execute(constant(java, name))
    rows = source.execute('SELECT * FROM etymologies').fetchall()
    merged.executemany('INSERT OR IGNORE INTO etymologies VALUES(' + ','.join('?' * len(rows[0])) + ')', rows)
    for table, columns in (('origin_editions', EDITION_COLUMNS), ('name_origins', NAME_COLUMNS)):
        if not source.execute("SELECT 1 FROM sqlite_master WHERE type='table' AND name=?", (table,)).fetchone(): continue
        rows = source.execute('SELECT ' + columns + ' FROM ' + table).fetchall()
        merged.executemany('INSERT OR IGNORE INTO ' + table + '(' + columns + ') VALUES(' + ','.join('?' * len(columns.split(','))) + ')', rows)
    return merged

def origins(db, ui, word='mundo'):
    """The apps' order: edition rows by OriginEditions' rules (UI edition, en, others; position inside), via their SQL."""
    editions = db.execute(EDITION_QUERY, ('es', word)).fetchall()
    def row(text):
        full = hashlib.sha256(text.encode('utf-8')).hexdigest()
        return next(((e, None if p is None or int(p) < 0 else int(p)) for h, e, p in editions if len(h) >= 8 and full.startswith(h.lower())), (None, None))
    texts = [t for (t,) in db.execute("SELECT text FROM etymologies WHERE language='es' AND folded=?", (word,))]
    first_seen = {}
    for t in texts: first_seen.setdefault(row(t)[0] or 'en', len(first_seen))
    def key(item):
        index, t = item; e, p = row(t); e = e or 'en'
        rank = 0 if e == ui else 1 if e == 'en' else 2
        return (rank, first_seen[e] if rank == 2 else 0, p if p is not None else 1 << 31, index)
    return [(row(t)[0], t) for _, t in sorted(enumerate(texts), key=key)]

class OriginTables(unittest.TestCase):
    def test_constants_are_p4s_schema(self):
        for name in ('CREATE_EDITIONS', 'CREATE_NAMES'):
            ours = re.sub(r'\s+', ' ', constant(java, name).replace(', ', ','))
            self.assertIn(ours, re.sub(r'\s+', ' ', P4_SCHEMA.replace(',\n ', ',').replace(', ', ',')), name)
        self.assertEqual(EDITION_COLUMNS, 'language,folded,text_hash,edition,position')
        self.assertEqual(NAME_COLUMNS, 'language,folded,name,kind,text,edition,position')
        self.assertIn('name_origin_lookup', constant(java, 'INDEX_NAMES'))
        # Both apps run the same lookups, and neither still asks for the old text_sha column.
        self.assertEqual(swift_constant('editionQuery'), EDITION_QUERY); self.assertEqual(swift_constant('nameQuery'), NAME_QUERY)
        self.assertIn('OriginEditions.EDITION_QUERY', store); self.assertIn('OriginEditions.NAME_QUERY', store)
        self.assertIn('OriginEditions.editionQuery', dictionary); self.assertIn('OriginEditions.nameQuery', dictionary)
        for source in (java, store, swift, dictionary): self.assertNotIn('text_sha,', source)
        self.assertIn('TEXT_HASH_DIGITS=16', java); self.assertIn('textHashDigits = 16', swift)

    def test_android_copies_only_what_the_pack_has(self):
        self.assertIn('copyOrigins(db,"pack")', packs); self.assertIn('copyOrigins(db,"common")', packs)
        self.assertIn('"INSERT OR IGNORE INTO "+table[0]+"("+table[1]+") SELECT "+table[1]+" FROM "+schema+"."+table[0]', packs)
        self.assertIn('";origins-v7-p4"', packs)
        v6 = aggregate(pack(False))
        self.assertEqual(v6.execute('SELECT count(*) FROM origin_editions').fetchone()[0], 0)
        self.assertEqual(v6.execute('SELECT count(*) FROM etymologies').fetchone()[0], len(ROWS))
        v7 = aggregate(pack(True))
        self.assertEqual(v7.execute('SELECT count(*) FROM origin_editions').fetchone()[0], len(ROWS))
        self.assertEqual(v7.execute('SELECT count(*) FROM name_origins').fetchone()[0], 3)
        self.assertEqual(v7.execute('SELECT count(*) FROM origin_editions WHERE position IS NULL').fetchone()[0], 1, 'NULL positions survive the copy')

    def test_edition_order_from_real_hashes(self):
        for db in (pack(True), aggregate(pack(True))):
            es = origins(db, 'es')
            self.assertEqual([e for e, _ in es], ['es', 'es', 'en', 'en'])
            self.assertEqual([t for _, t in es], ['Del latín mundus.', 'Del latín mundus, segunda acepción.', 'Inherited from Old Spanish mundo, from Latin mundus.', 'Compare Portuguese mundo.'])
            self.assertEqual([e for e, _ in origins(db, 'en')], ['en', 'en', 'es', 'es'])
            self.assertEqual([e for e, _ in origins(db, 'hu')], ['en', 'en', 'es', 'es'])
        names = pack(True).execute(NAME_QUERY, ('es', 'madrid')).fetchall()
        self.assertEqual(sorted((n, k, e, p) for n, _, k, e, p in names), [('Madrid', 'city', 'en', 0), ('Madrid', 'city', 'es', 0)])
        self.assertEqual(pack(True).execute(NAME_QUERY, ('es', 'rosa')).fetchall()[0][4], -1, 'NULL position reads as -1')
        # Names never reach the common word's origins: etymologies holds no name row.
        self.assertFalse(pack(True).execute("SELECT 1 FROM etymologies WHERE text LIKE '%Magerit%'").fetchone())

    def test_v6_packs_have_no_tables(self):
        v6 = pack(False)
        for sql in (EDITION_QUERY, NAME_QUERY):
            with self.assertRaises(sqlite3.OperationalError): v6.execute(sql, ('es', 'mundo'))
        self.assertEqual([e for e, _ in origins_v6(v6)], [None] * len(ROWS))
        self.assertIn('catch(RuntimeException missing){rows.clear();} // v6 packs: no table.', store)
        self.assertIn('catch(RuntimeException missing){return;} // v6 packs: no table.', store)

    @unittest.skipUnless(os.environ.get('AMK_V7_PACK'), 'set AMK_V7_PACK to a published v7 es.sqlite')
    def test_published_es_pack(self):
        db = sqlite3.connect('file:' + os.environ['AMK_V7_PACK'] + '?mode=ro', uri=True)
        schema = ' '.join(r[0] for r in db.execute("SELECT sql FROM sqlite_master WHERE name IN ('origin_editions','name_origins')"))
        self.assertIn('text_hash TEXT', schema); self.assertIn('position INTEGER', schema)
        es = origins(db, 'es')
        self.assertEqual(es[0][0], 'es'); self.assertIn('Del latín mundus', es[0][1])
        self.assertIn('en', [e for e, _ in es]); self.assertEqual(origins(db, 'en')[0][0], 'en')
        self.assertTrue(any(k == 'city' for _, _, k, _, _ in db.execute(NAME_QUERY, ('es', 'madrid'))))

def origins_v6(db):
    texts = [t for (t,) in db.execute("SELECT text FROM etymologies WHERE language='es' AND folded='mundo'")]
    return [(None, t) for t in texts]

if __name__ == '__main__': unittest.main(verbosity=1)
