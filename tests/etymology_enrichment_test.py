"""language-packs-v7 origins: caps, placeholders, name kinds and the pack patch (no other table changes)."""
import importlib.util, pathlib, sqlite3, sys, unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
import direct_edges, etymology_enrichment as ee, origin_order as oo

spec = importlib.util.spec_from_file_location('patch_packs', ROOT / 'scripts/patch-etymology-packs.py')
patch_packs = importlib.util.module_from_spec(spec); spec.loader.exec_module(patch_packs)
PATTERN = oo.never_target_pattern()


def entry(word, pos='name', cats=(), glosses=(), topics=(), text=None):
    senses = [{'glosses': [g], 'categories': list(cats), 'topics': list(topics)} for g in glosses] or [{'categories': list(cats), 'topics': list(topics)}]
    out = {'word': word, 'pos': pos, 'senses': senses}
    if text: out['etymology_texts'] = [text]
    return out


class Texts(unittest.TestCase):
    def test_cap_cuts_at_a_sentence_end(self):
        text = ('Из праславянского *gordъ. ' * 80).strip()
        capped = ee.cap(text)
        self.assertLessEqual(len(capped), ee.CAP + 2)
        self.assertTrue(capped.endswith('*gordъ. …'), capped[-20:])
        self.assertEqual(ee.cap('Del latín rosa.'), 'Del latín rosa.')

    def test_cap_without_a_sentence_end_cuts_at_a_word(self):
        capped = ee.cap('palabra ' * 400)
        self.assertTrue(capped.endswith('palabra …'))

    def test_placeholders(self):
        for text in ['Si puedes, incorpórala: ver cómo.', 'Etimología sin precisar.', 'Brak etymologii.', 'Λείπει η ετυμολογία', 'Od', 'Происходит от ??', 'От ??']:
            self.assertTrue(ee.boilerplate(text), text)
        for text in ['Od funět.', 'Del latín rosa.', 'Von mittelhochdeutsch hūs.']:
            self.assertFalse(ee.boilerplate(text), text)

    def test_never_target_paragraph_is_dropped(self):
        e = {'etymology_texts': ['Compare nigger.', 'From Latin niger ("black").']}
        self.assertEqual(ee.entry_texts(e, PATTERN, oo.clean), 'From Latin niger ("black").')


MUNDO = 'Etymology tree\nLatin mundusslbor.\nOld Spanish mundo\nSpanish mundo\nInherited from Old Spanish mundo, from Latin mundus.'


class Trees(unittest.TestCase):
    def strip(self, text, code='es', word='mundo'):
        return ee.strip_tree(text, code, word, direct_edges.fold)

    def test_tree_is_stripped_to_the_prose(self):
        self.assertEqual(self.strip(MUNDO), ('Inherited from Old Spanish mundo, from Latin mundus.', True, True))

    def test_word_twice_in_the_tree_cuts_after_the_last(self):
        text = 'Etymology tree\nLatin arrogō\nPortuguese arrochar\nPortuguese -ar\nPortuguese arrochardeverb.\nPortuguese arrocha\nDeverbal from arrochar.'
        self.assertEqual(self.strip(text, 'pt', 'arrocha')[0], 'Deverbal from arrochar.')
        text = 'Etymology tree\nEnglish anchor\nEnglish anchorage\nEnglish Anchorage\nA proprialization from anchorage.'
        self.assertEqual(self.strip(text, 'en', 'Anchorage')[0], 'A proprialization from anchorage.')

    def test_word_spelled_with_marks_in_the_tree(self):
        text = 'Etymology tree\nProto-Italic *amāō\nLatin amō\nFrom Proto-Italic *amāō.'
        self.assertEqual(self.strip(text, 'la', 'amo')[0], 'From Proto-Italic *amāō.')

    def test_tree_without_the_word_ends_before_the_first_sentence(self):
        text = 'Etymology tree\nLatin aequusder.\nLatin aequilībriumlbor.\nLearned borrowing from Latin aequilībrium.'
        self.assertEqual(self.strip(text, 'es', 'equilibrios')[0], 'Learned borrowing from Latin aequilībrium.')

    def test_tree_after_a_paragraph_and_text_without_tree(self):
        self.assertEqual(self.strip('Compare casa.\n\n' + MUNDO)[0], 'Compare casa.\n\nInherited from Old Spanish mundo, from Latin mundus.')
        self.assertEqual(self.strip('Del latín mundus.'), ('Del latín mundus.', False, False))


class NameKinds(unittest.TestCase):
    def test_kinds(self):
        cases = [
            (entry('España', cats=['ES:Sustantivos propios'], topics=['countries'], glosses=['País ubicado en el suroeste de Europa', 'Apellido.']), 'country'),
            (entry('Florence', cats=['English given names', 'en:Cities in Italy']), 'city'),
            (entry('Paris', cats=['Villes de France en français']), 'city'),
            (entry('Rhein', glosses=['ein Fluss in Mitteleuropa']), 'place'),
            (entry('Akçay', cats=['Türkçede köyler']), 'place'),
            (entry('Emilia', cats=['Język polski - imiona żeńskie'], glosses=['imię żeńskie']), 'given'),
            (entry('Γιώργος', cats=['Ανδρικά ονόματα (νέα ελληνικά)']), 'given'),
            (entry('Müller', cats=['Nachname (Deutsch)'], glosses=['deutscher Nachname']), 'surname'),
            (entry('Иванов', cats=['Фамилии/ru'], glosses=['русская фамилия']), 'surname'),
            (entry('Zeus', cats=['Greek deities'], glosses=['The king of the gods']), None),
            (entry('Türkçe', cats=['Türkçede diller'], glosses=['Türk dili']), None),
            (entry('Kleine Huisjes', cats=['Plaats in Nederland_in_het Nederlands']), None),  # not '^land_in_het'
            (entry('Duitsland', cats=['Land_in_het_Nederlands']), 'country'),
            (entry('Heolgerrig', cats=['Localités du pays de Galles en français']), None),  # not a country
            (entry('Espagne', cats=['Pays d’Europe en français']), 'country'),
            (entry('Leonor', cats=['Spanish terms inherited from Vulgar Latin', 'Spanish female given names']), 'given'),
            (dict(entry('Burgerland', cats=['English countries'], glosses=['The United States.']),
                  senses=[{'glosses': ['The United States.'], 'tags': ['derogatory', 'slang']}]), 'offensive'),
            (entry('Spain', cats=['English ethnic slurs', 'en:Countries in Europe']), 'offensive'),
        ]
        for e, kind in cases:
            self.assertEqual(ee.name_kind(e), kind, e['word'])


class Patch(unittest.TestCase):
    def pack(self):
        db = sqlite3.connect(':memory:')
        db.executescript('''CREATE TABLE vocabulary(language TEXT,word TEXT,folded TEXT,rank INTEGER,PRIMARY KEY(language,word)) WITHOUT ROWID;
            CREATE TABLE inflections(language TEXT,folded TEXT,word TEXT,lemma TEXT,gender TEXT,number TEXT,pos TEXT,PRIMARY KEY(language,word,lemma,gender,number,pos)) WITHOUT ROWID;
            CREATE TABLE etymologies(language TEXT,folded TEXT,word TEXT,text TEXT,source_word TEXT,PRIMARY KEY(language,folded,text)) WITHOUT ROWID;
            CREATE TABLE senses(id TEXT PRIMARY KEY,label TEXT,pos TEXT,source_language TEXT,source_word TEXT,priority INTEGER) WITHOUT ROWID;
            CREATE TABLE direct_translations(src_lang TEXT,src_folded TEXT,src_word TEXT,tgt_lang TEXT,tgt_word TEXT,sense_id TEXT,sense_label TEXT,pos TEXT,rank INTEGER,source TEXT,confidence REAL);''')
        db.executemany('INSERT INTO senses VALUES(?,?,?,?,?,?)', [('s1', 'the Earth', 'noun', 'en', 'world', 1), ('s2', 'Translations', 'noun', 'en', 'mound royal', 7)])
        db.execute("INSERT INTO direct_translations VALUES('es','mundo','mundo','en','mound royal','s2','Translations','noun',3,'xwikt',NULL)")
        db.execute("INSERT INTO direct_translations VALUES('es','abeto','abeto','en','abies','d3452df44427','Translations','noun',2,'e',NULL)")
        db.executemany('INSERT INTO vocabulary VALUES(?,?,?,?)', [('es', w, w, i) for i, w in enumerate(['casa', 'rosa', 'perro'])])
        db.execute("INSERT INTO inflections VALUES('es','perros','perros','perro','','plural','noun')")
        db.execute("INSERT INTO etymologies VALUES('es','casa','casa','Inherited from Old Spanish casa, from Latin casa (“cottage”).','casa')")
        db.execute('INSERT INTO etymologies VALUES(?,?,?,?,?)', ('es', 'mundo', 'mundo', MUNDO, 'mundo'))
        db.execute('INSERT INTO etymologies VALUES(?,?,?,?,?)', ('es', 'perro', 'perro', 'Compare nigger.\n\nOf uncertain origin.', 'perro'))
        stage = sqlite3.connect(':memory:')
        stage.executescript('''CREATE TABLE words(edition TEXT, word TEXT, folded TEXT, pos TEXT, position INTEGER, text TEXT);
            CREATE TABLE names(edition TEXT, word TEXT, folded TEXT, kind TEXT, position INTEGER, text TEXT);''')
        stage.executemany('INSERT INTO words VALUES(?,?,?,?,?,?)', [
            ('en', 'casa', 'casa', 'noun', 0, 'Etymology tree\nLatin casa\nInherited from Old Spanish casa, from Latin casa (“cottage”).'),
            ('en', 'casa', 'casa', 'verb', 1, 'From casar.'),                        # casa already has an origin: no new English row
            ('en', 'rosa', 'rosa', 'noun', 0, 'From Old Spanish rosa, from Latin rosa.'),
            ('es', 'rosa', 'rosa', 'noun', 0, 'Del latín rosa.'),
            ('es', 'perro', 'perro', 'noun', 0, 'Si puedes, incorpórala: ver cómo.'),  # placeholder
            ('es', 'gato', 'gato', 'noun', 0, 'Del latín cattus.'),                  # not in the vocabulary
            ('es', 'casa', 'casa', 'noun', 0, 'Del latín casa ("choza").')])
        stage.executemany('INSERT INTO names VALUES(?,?,?,?,?,?)', [
            ('es', 'Rosa', 'rosa', 'given', 0, 'Del latín rosa.'), ('es', 'García', 'garcia', 'surname', 0, 'Del vasco.'),
            ('en', 'Madrid', 'madrid', 'city', 0, 'From Arabic مَجْرِيط (majrīṭ).')])
        return db, stage

    def test_patch(self):
        db, stage = self.pack(); stats = {}
        patch_packs.patch('es', db, stage, stats)
        rows = db.execute('SELECT folded, text FROM etymologies ORDER BY folded, text').fetchall()
        self.assertEqual(rows, [('casa', 'Del latín casa ("choza").'), ('casa', 'Inherited from Old Spanish casa, from Latin casa (“cottage”).'),
                                ('mundo', 'Inherited from Old Spanish mundo, from Latin mundus.'),
                                ('perro', 'Of uncertain origin.'),  # the old row's never-target paragraph is dropped
                                ('rosa', 'Del latín rosa.'), ('rosa', 'From Old Spanish rosa, from Latin rosa.')])
        editions = {(f, e, p) for f, e, p in db.execute('SELECT folded, edition, position FROM origin_editions')}
        self.assertEqual(editions, {('casa', 'en', 0), ('casa', 'es', 0), ('mundo', 'en', None), ('perro', 'en', None), ('rosa', 'en', 0), ('rosa', 'es', 0)})
        self.assertEqual(stats['v6_rows_cleaned'], {'found': 1, 'resolved': 1, 'never_target_cleaned': 1, 'left': 0})
        # The heading-labelled sense takes its English headword and ranks after glossed senses.
        self.assertEqual(db.execute('SELECT id, label, priority FROM senses ORDER BY priority').fetchall(), [('s1', 'the Earth', 1), ('s2', 'mound royal', 1007)])
        self.assertEqual(db.execute('SELECT src_word, sense_label FROM direct_translations ORDER BY src_word').fetchall(),
                         [('abeto', 'abies'), ('mundo', 'mound royal')])  # a direct-only sense takes its English target
        self.assertEqual((stats['heading_senses'], stats['heading_senses_left'], stats['heading_direct_rows_left']), (1, 0, 0))
        for folded, text in rows:  # every row has an edition, keyed by text_hash
            self.assertTrue(db.execute('SELECT 1 FROM origin_editions WHERE folded=? AND text_hash=?', (folded, patch_packs.text_sha(text))).fetchone())
        self.assertEqual(db.execute('SELECT name, kind, edition FROM name_origins ORDER BY name').fetchall(), [('Madrid', 'city', 'en'), ('Rosa', 'given', 'es')])
        self.assertEqual(db.execute('SELECT count(*) FROM vocabulary').fetchone()[0], 3)  # names never enter suggestions


if __name__ == '__main__':
    unittest.main()
