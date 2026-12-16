"""Origin notes: never-target paragraphs dropped, the word's own origin first (en good)."""
import gzip, json, pathlib, sqlite3, sys, tempfile, unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
import origin_order as oo

PATTERN = oo.never_target_pattern()
SNOWCLONE = 'Coined in reference to the phrase the only good nigger is a dead nigger, a popular saying among white supremacists.'
DIALECT = 'From English dialectal, from Middle English *goden, of North Germanic origin, related to Swedish göda ("to fatten").'
OWN = 'Inherited from Middle English good, from Old English gōd, from Proto-Germanic *gōdaz ("good").'


class Clean(unittest.TestCase):
    def test_paragraph_with_the_slur_is_dropped(self):
        self.assertEqual(oo.clean(SNOWCLONE, PATTERN), '')
        self.assertEqual(oo.clean(SNOWCLONE + '\n\n' + OWN, PATTERN), OWN)
        self.assertEqual(oo.clean('Plural: niggers.', PATTERN), '')
        self.assertEqual(oo.clean('Compare NIGGA in rap lyrics.', PATTERN), '')

    def test_unrelated_words_survive(self):
        for text in ['From Middle High German genoue; compare English niggardly ("stingy").',
                     'Nominalization of neu ("new"); compare Low German Nigges.', 'Use n-word instead.', OWN]:
            self.assertEqual(oo.clean(text, PATTERN), text)


class Order(unittest.TestCase):
    def db(self):
        db = sqlite3.connect(':memory:')
        db.execute('CREATE TABLE etymologies(language TEXT,folded TEXT,word TEXT,text TEXT,source_word TEXT,PRIMARY KEY(language,folded,text)) WITHOUT ROWID')
        db.executemany('INSERT INTO etymologies VALUES(?,?,?,?,?)', [('en', 'good', 'good', t, 'good') for t in (SNOWCLONE, DIALECT, OWN)]
                       + [('en', 'good', 'Good', '* As an English surname, from the adjective good.', 'Good')])
        return db

    def test_page_order_puts_the_own_origin_first_and_drops_the_slur(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = pathlib.Path(tmp) / 'kaikki'; path.mkdir()
            with gzip.open(path / 'en-en.jsonl.gz', 'wt', encoding='utf-8') as out:
                # Wiktionary page order; the newer dump prefixes the main entry with an etymology tree
                for text in ('Etymology tree\nProto-Germanic *gōdaz\nOld English gōd\n' + OWN, DIALECT, SNOWCLONE):
                    out.write(json.dumps({'word': 'good', 'etymology_text': text}) + '\n')
            import hashlib
            pins = pathlib.Path(tmp) / 'docs'; pins.mkdir()
            (pins / 'direct-sources.json').write_text(json.dumps([{'file': 'kaikki/en-en.jsonl.gz', 'sha256': hashlib.sha256((path / 'en-en.jsonl.gz').read_bytes()).hexdigest()}]))
            order = oo.page_order(tmp, ['en'], root=pathlib.Path(tmp))
        self.assertEqual(oo.notes(self.db(), 'en', 'good', 'good', order, PATTERN), [OWN, DIALECT])

    def test_without_order_the_slur_still_never_shows(self):
        notes = oo.notes(self.db(), 'en', 'good', 'good', {}, PATTERN)
        self.assertNotIn(SNOWCLONE, notes)
        self.assertEqual(len(notes), 2)

    def test_a_changed_dump_is_rejected(self):
        with tempfile.TemporaryDirectory() as tmp:
            (pathlib.Path(tmp) / 'kaikki').mkdir(); (pathlib.Path(tmp) / 'docs').mkdir()
            with gzip.open(pathlib.Path(tmp) / 'kaikki/en-en.jsonl.gz', 'wt', encoding='utf-8') as out: out.write('{}\n')
            (pathlib.Path(tmp) / 'docs/direct-sources.json').write_text(json.dumps([{'file': 'kaikki/en-en.jsonl.gz', 'sha256': '0' * 64}]))
            with self.assertRaises(SystemExit): oo.page_order(tmp, ['en'], root=pathlib.Path(tmp))


class Bundle(unittest.TestCase):
    def test_bundled_origins(self):
        origins = json.loads((ROOT / 'assets/bundled-dictionary.json').read_text(encoding='utf-8'))['origins']
        self.assertEqual([k for k, v in origins.items() if PATTERN.search(v)], [])
        self.assertTrue(origins['en:good'].startswith('Inherited from Middle English good, from Old English gōd'), origins['en:good'][:120])
        self.assertIn('niggardly', origins['de:genau'])  # an unrelated word stays


if __name__ == '__main__':
    unittest.main()
