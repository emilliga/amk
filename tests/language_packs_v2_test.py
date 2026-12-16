"""Locally built pack-schema-2 word packs: integrity, budget, harm removal and regressions.

Run after scripts/build-direct-translations.py and scripts/build-language-packs.py.
Skips when build/language-packs has no v2 catalog (CI does not build packs).
"""
import collections, gzip, hashlib, json, os, pathlib, sqlite3, sys, unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
import lookup_model as lm

# AMK_PACKS_DIR selects another build, e.g. build/language-packs-12 (with ru, pl, nl, cs).
OUT = pathlib.Path(os.environ.get('AMK_PACKS_DIR', ROOT / 'build/language-packs'))
CATALOG = OUT / 'language-packs.json'
WORD_PACKS = ['en', 'es', 'de', 'fr', 'it', 'hu', 'pt', 'tr', 'ru', 'pl', 'nl', 'cs', 'el', 'la']
CODES = [c for c in WORD_PACKS if CATALOG.exists() and c in json.loads(CATALOG.read_text(encoding='utf-8'))['packs']]
NEW = [c for c in ('ru', 'pl', 'nl', 'cs', 'el', 'la') if c in CODES]


def sha(path):
    with path.open('rb') as f: return hashlib.file_digest(f, 'sha256').hexdigest()


@unittest.skipUnless(CATALOG.exists(), 'v2 packs not built')
class PacksV2(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.catalog = json.loads(CATALOG.read_text(encoding='utf-8'))
        # One combined read-only view, like Android's aggregate. SQLite attaches at most 10
        # databases, so a larger set (12 word packs) is merged into a temporary file instead.
        tables = ['vocabulary', 'senses', 'terms', 'inflections', 'native_pos', 'sense_preferences', 'direct_translations']
        if len(CODES) <= 9:
            cls.db = sqlite3.connect(':memory:')
            for code in CODES:
                cls.db.execute(f'ATTACH DATABASE ? AS p_{code}', (str(OUT / (code + '.sqlite')),))
            for table in tables:
                union = ' UNION ALL '.join(f'SELECT * FROM p_{c}.{table}' for c in CODES)
                cls.db.execute(f'CREATE TEMP VIEW {table} AS {union}')
        else:
            cls.merged = OUT / 'combined-test.sqlite'
            if cls.merged.exists(): cls.merged.unlink()
            cls.db = sqlite3.connect(cls.merged)
            cls.db.executescript('PRAGMA journal_mode=OFF;PRAGMA synchronous=OFF;')
            with sqlite3.connect(f'file:{OUT / (CODES[0] + ".sqlite")}?mode=ro', uri=True) as first:
                schema = [(t, n, q) for t, n, q in first.execute('SELECT type,tbl_name,sql FROM sqlite_master WHERE sql IS NOT NULL')]
            for kind, table, sql in schema:
                if kind == 'table' and table in tables: cls.db.execute(sql)
            for code in CODES:
                cls.db.execute('ATTACH DATABASE ? AS p', (str(OUT / (code + '.sqlite')),))
                for table in tables: cls.db.execute(f'INSERT OR IGNORE INTO main.{table} SELECT * FROM p.{table}')
                cls.db.commit(); cls.db.execute('DETACH DATABASE p')
            for kind, table, sql in schema:
                if kind == 'index' and table in tables: cls.db.execute(sql)
            cls.db.commit()
        cls.excluded = frozenset(json.loads((ROOT / 'docs/shared-dictionary-repairs.json').read_text(encoding='utf-8'))['excludedSenses'])

    @classmethod
    def tearDownClass(cls):
        cls.db.close()
        if getattr(cls, 'merged', None) and cls.merged.exists(): cls.merged.unlink()

    def test_catalog_and_hashes(self):
        self.assertEqual(self.catalog['schema'], 2)
        releases = {self.catalog['packs'][c]['url'].rsplit('/', 2)[-2] for c in CODES}
        self.assertEqual(len(releases), 1, releases); release = releases.pop()
        self.assertTrue(release.startswith('language-packs-v'), release)
        for code in CODES:
            info = self.catalog['packs'][code]
            path = OUT / (code + '.sqlite'); packed = OUT / (code + '.sqlite.gz')
            self.assertEqual(info['schema'], 2)
            self.assertTrue(info['url'].endswith(f'/{release}/' + packed.name))
            self.assertEqual((path.stat().st_size, sha(path)), (info['database_bytes'], info['database_sha256']), code)
            self.assertEqual((packed.stat().st_size, sha(packed)), (info['compressed_bytes'], info['compressed_sha256']), code)
            # The .gz must decompress to the database itself, not only match its own catalog hash.
            check = hashlib.sha256()
            with gzip.open(packed, 'rb') as stream:
                for block in iter(lambda: stream.read(1 << 20), b''): check.update(block)
            self.assertEqual(check.hexdigest(), info['database_sha256'], code + '.sqlite.gz')
            with sqlite3.connect(f'file:{path}?mode=ro', uri=True) as db:
                self.assertEqual(db.execute('PRAGMA quick_check').fetchone()[0], 'ok')
                self.assertEqual(db.execute('SELECT count(*) FROM direct_translations WHERE src_lang!=?', (code,)).fetchone()[0], 0)
                self.assertGreater(db.execute('SELECT count(*) FROM direct_translations').fetchone()[0], 50000, code)
        # Script packs: carried over from v1 (schema 1), or rebuilt with direct rows in language-packs-v8
        # (hi, sa, ja: schema 2). A rebuilt pack present in this build must match its catalog entry too.
        for code in set(self.catalog['packs']) - set(CODES):
            info = self.catalog['packs'][code]
            self.assertIn(info['schema'], (1, 2), code)
            packed = OUT / (code + '.sqlite.gz')
            if info['url'].rsplit('/', 2)[-2] == release and packed.exists():
                self.assertEqual((packed.stat().st_size, sha(packed)), (info['compressed_bytes'], info['compressed_sha256']), code)
                self.assertEqual(sha(OUT / (code + '.sqlite')), info['database_sha256'], code)

    def test_growth_budget(self):
        growth = json.loads((OUT / 'growth.json').read_text(encoding='utf-8'))
        self.assertLessEqual(growth['database'], 0.25)
        self.assertLessEqual(growth['compressed'], 0.25)

    def test_harmful_senses_removed_from_data(self):
        marks = ','.join('?' * len(self.excluded))
        self.assertEqual(self.db.execute(f'SELECT count(*) FROM terms WHERE sense_id IN ({marks})', tuple(self.excluded)).fetchone()[0], 0)
        self.assertEqual(self.db.execute(f'SELECT count(*) FROM senses WHERE id IN ({marks})', tuple(self.excluded)).fetchone()[0], 0)

    def first(self, word, src, tgt):
        return lm.v2_targets(self.db, word, src, tgt, self.excluded)[0][:1]

    def test_harmful_incident_words_in_every_direction(self):
        expected = {('es', 'mono'): 'monkey', ('pt', 'macaco'): 'monkey', ('es', 'gorila'): 'gorilla',
                    ('es', 'negro'): 'black', ('pt', 'preto'): 'black'}
        for (src, word), english in expected.items():
            self.assertEqual(self.first(word, src, 'en'), [english], (src, word))
        slurs = {'negro', 'negra', 'nigger', 'nigga', 'spade', 'neger', 'negerin', 'negre', 'negresse',
                 'негр', 'негритянка', 'черномазый', 'негритос', 'murzyn', 'murzynka', 'czarnuch', 'neger', 'negerin', 'nikker', 'negr', 'negryně',
                 'νεγροσ', 'νεγρα', 'αραπησ', 'αραπισσα'}
        for src, word in expected:
            for tgt in CODES:
                if tgt == src: continue
                values = {lm.fold(v) for v in lm.v2_targets(self.db, word, src, tgt, self.excluded)[0]}
                if tgt != 'es' and tgt != 'pt':
                    self.assertFalse(values & slurs, (src, word, tgt, values))
        # Every other language reaches the animal, never a slur, for mono/macaco.
        for tgt, animal in [('de', 'Affe'), ('fr', 'singe'), ('it', 'scimmia'), ('tr', 'maymun')]:
            self.assertEqual(self.first('mono', 'es', tgt), [animal])
        for tgt, animal in [('ru', 'обезьяна'), ('pl', 'małpa'), ('nl', 'aap'), ('cs', 'opice'), ('el', 'μαϊμού')]:
            if tgt in NEW: self.assertIn(animal, lm.v2_targets(self.db, 'mono', 'es', tgt, self.excluded)[0][:2], tgt)

    def test_never_targets_are_unreachable(self):
        """Owner decision 1 Dec 2026: no word reaches a reviewed never-target (en 'nigger') except the
        same word quoted, in the direct rows or through the English-sense fallback (it negra incident)."""
        policy = json.loads((ROOT / 'docs/sensitive-terms.json').read_text(encoding='utf-8'))['never_target']
        never = collections.defaultdict(set)
        for item in policy: never[item['language']].add(lm.fold(item['word']))
        for tgt, words in never.items():
            rows = self.db.execute(f"SELECT src_lang,src_folded,tgt_word FROM direct_translations WHERE tgt_lang=? AND lower(tgt_word) IN ({','.join('?' * len(words))})",
                                   (tgt, *words)).fetchall()
            self.assertEqual([r for r in rows if lm.fold(r[2]) != r[1]], [], tgt)
        sources = [('it', 'negra'), ('cs', 'negr'), ('nl', 'nikker'), ('nl', 'roetmop'), ('pl', 'czarnuch'), ('ru', 'ниггер'),
                   ('ru', 'черномазый'), ('fr', 'nègre'), ('el', 'αράπης'), ('es', 'negra'), ('pt', 'negra'), ('it', 'nera')]
        for src, word in sources:
            if src not in CODES: continue
            values = {lm.fold(v) for v in lm.v2_targets(self.db, word, src, 'en', self.excluded)[0]}
            self.assertFalse(values & never['en'], (src, word, values))

    def test_new_languages_reach_ordinary_words(self):
        cases = [('ru', 'собака', 'en', 'dog'), ('ru', 'дом', 'de', 'Haus'), ('pl', 'dom', 'en', 'house'),
                 ('pl', 'pies', 'es', 'perro'), ('nl', 'huis', 'en', 'house'), ('nl', 'hond', 'fr', 'chien'),
                 ('cs', 'pes', 'en', 'dog'), ('cs', 'dům', 'it', 'casa'), ('en', 'dog', 'ru', 'собака'),
                 ('de', 'Hund', 'pl', 'pies'), ('hu', 'kutya', 'nl', 'hond'), ('tr', 'köpek', 'cs', 'pes'),
                 # Greek and Latin (language-packs-v6). Unaccented and capitalised Greek fold to the same key.
                 ('el', 'σκύλος', 'en', 'dog'), ('el', 'σπιτι', 'en', 'house'), ('el', 'ΝΕΡΟ', 'en', 'water'),
                 ('el', 'σπίτι', 'de', 'Haus'), ('en', 'dog', 'el', 'σκύλος'), ('es', 'perro', 'el', 'σκύλος'),
                 ('la', 'aqua', 'en', 'water'), ('la', 'canis', 'en', 'dog'), ('la', 'domus', 'en', 'house'),
                 ('la', 'aqua', 'it', 'acqua'), ('en', 'water', 'la', 'aqua'), ('de', 'Wasser', 'la', 'aqua')]
        for src, word, tgt, value in cases:
            if src not in CODES or tgt not in CODES: continue
            values, via = lm.v2_targets(self.db, word, src, tgt, self.excluded)
            self.assertIn(value, values[:3], (src, word, tgt, values))

    def test_reverse_directions_now_direct(self):
        cases = [('de', 'laufen', 'en', 'walk'), ('de', 'Haus', 'en', 'house'), ('fr', 'maison', 'es', 'casa'),
                 ('it', 'correre', 'de', 'laufen'), ('tr', 'ev', 'en', 'house'), ('hu', 'ház', 'en', 'house'),
                 ('es', 'hola', 'en', 'hello'), ('pt', 'obrigado', 'en', 'thank you')]
        for src, word, tgt, value in cases:
            values, via = lm.v2_targets(self.db, word, src, tgt, self.excluded)
            self.assertIn(value, values[:3], (src, word, tgt, values))
            self.assertFalse(via, (src, word, tgt))

    def test_no_spelling_variant_answers_for_another(self):
        # tr adil (fair) once showed es 'pronombre' from the rare adıl (pronoun) sharing its fold;
        # ABD (USA) showed de 'Sklave' from obsolete abd; hu mi showed 'AI' from MI.
        # es pilla (a form of pillar and pillo) showed only '(Ecuador) prostitute', and other harmless forms
        # showed a slang sense of their own: direct_edges.offensive_narrow_labels.
        cases = [('pilla', 'es', 'en', 'prostitute'), ('socia', 'es', 'en', 'whore'), ('cariñosa', 'es', 'en', 'prostitute'),
                 ('cubana', 'es', 'en', 'tit fuck'), ('rusa', 'es', 'en', 'titwank'), ('ero', 'it', 'en', 'heroin'),
                 ('adil', 'tr', 'es', 'pronombre'), ('adil', 'tr', 'fr', 'pronom'), ('ABD', 'tr', 'de', 'Sklave'),
                 ('ABD', 'tr', 'hu', 'rabszolga'), ('mi', 'hu', 'en', 'AI'), ('eau', 'fr', 'en', 'UAE')]
        if 'ru' in CODES: cases += [('по', 'ru', 'en', 'software'), ('курса', 'ru', 'en', 'prostitute')]
        for word, src, tgt, wrong in cases:
            self.assertNotIn(wrong, lm.v2_targets(self.db, word, src, tgt, self.excluded)[0], (word, src, tgt))
        self.assertIn('USA', lm.v2_targets(self.db, 'ABD', 'tr', 'it', self.excluded)[0])
        # The build's final pass (direct_edges.variant_drops) must find nothing left to drop in any pack.
        import direct_edges as de
        for code in CODES:
            attested = {}
            for word, best in self.db.execute('SELECT word,min(rank) FROM vocabulary WHERE language=? AND rank<? GROUP BY word', (code, de.ATTESTED)):
                key = de.lower(word, code); attested[key] = min(best, attested.get(key, best))
            groups = self.db.execute('''SELECT src_folded FROM (SELECT DISTINCT src_folded,src_word FROM direct_translations WHERE src_lang=?)
                GROUP BY 1 HAVING count(*)>1''', (code,)).fetchall()
            left = []
            for folded, in groups:
                spellings = collections.defaultdict(lambda: collections.defaultdict(set))
                for word, tgt, value in self.db.execute('SELECT src_word,tgt_lang,tgt_word FROM direct_translations WHERE src_lang=? AND src_folded=?', (code, folded)):
                    spellings[word][tgt].add(de.fold(value))
                left += sorted(de.variant_drops(code, spellings, lambda low: attested.get(low, 10**7)))
            self.assertEqual(left, [], code)
            self.assertFalse(self.db.execute('''SELECT 1 FROM direct_translations d WHERE src_lang=? AND NOT EXISTS (SELECT 1 FROM direct_translations
                z WHERE z.src_lang=d.src_lang AND z.src_folded=d.src_folded AND z.tgt_lang=d.tgt_lang AND z.rank=0) LIMIT 1''', (code,)).fetchone(), code)

    def test_forms_answer_with_their_common_meaning(self):
        # language-packs-v6: a form's own rare sense no longer outranks its lemma's reading
        # (direct_edges.merge_form_reading), and glosses that label a name are not answers.
        cases = [('barata', 'es', 'en', 'cheap'), ('barata', 'pt', 'en', 'cheap'), ('zorra', 'es', 'en', 'fox')]
        if 'cs' in CODES: cases.append(('fena', 'cs', 'en', 'dog'))
        for word, src, tgt, value in cases:
            if src in CODES: self.assertEqual(self.first(word, src, tgt), [value], (word, src, tgt))
        for word, src in [('Becker', 'de'), ('Altmann', 'de'), ('Ricci', 'it')]:
            if src in CODES: self.assertNotIn('Apellido', lm.v2_targets(self.db, word, src, 'es', self.excluded)[0], word)

    def test_english_roundabout_and_hola_regressions(self):
        self.assertIn('rotonda', lm.v2_targets(self.db, 'roundabout', 'en', 'es', self.excluded)[0][:3])
        self.assertNotIn('Hola', lm.v2_targets(self.db, 'Coptic', 'en', 'es', self.excluded)[0])
        self.assertIn('bonjour', lm.v2_targets(self.db, 'hola', 'es', 'fr', self.excluded)[0][:3])


if __name__ == '__main__':
    unittest.main()
