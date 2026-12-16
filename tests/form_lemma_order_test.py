"""Contract test: spelling before fold in form and direct lookups (docs/form-lemma-order-vectors.json).
Android and iOS run the same vectors."""
import json, pathlib, sqlite3, sys, unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
import lookup_model as lm

VECTORS = json.loads((ROOT / 'docs/form-lemma-order-vectors.json').read_text(encoding='utf-8'))


class SpellingBeforeFold(unittest.TestCase):
    def setUp(self):
        self.db = sqlite3.connect(':memory:')
        self.db.execute('CREATE TABLE inflections(language TEXT,folded TEXT,word TEXT,lemma TEXT,gender TEXT,number TEXT,pos TEXT,'
                        'PRIMARY KEY(language,word,lemma,gender,number,pos)) WITHOUT ROWID')
        self.db.execute('CREATE TABLE direct_translations(src_lang TEXT,src_folded TEXT,src_word TEXT,tgt_lang TEXT,tgt_word TEXT,'
                        'sense_id TEXT,sense_label TEXT,pos TEXT,rank INTEGER,source TEXT,confidence REAL,'
                        'PRIMARY KEY(src_lang,src_folded,tgt_lang,rank,tgt_word)) WITHOUT ROWID')
        self.db.executemany('INSERT INTO inflections VALUES(?,?,?,?,?,?,?)',
                            [(r['language'], r['folded'], r['word'], r['lemma'], '', '', r['pos']) for r in VECTORS['inflections']])
        self.db.executemany('INSERT INTO direct_translations VALUES(?,?,?,?,?,?,?,?,?,?,?)',
                            [(r['src_lang'], r['src_folded'], r['src_word'], r['tgt_lang'], r['tgt_word'], '', '', '', r['rank'], 'x', 1.0)
                             for r in VECTORS['direct_translations']])

    def test_form_lemmas(self):
        self.assertGreaterEqual(len(VECTORS['cases']), 5)
        for case in VECTORS['cases']:
            self.assertEqual(lm.form_lemmas(self.db, case['typed'], case['language']), case['lemmas'], case['typed'])

    def test_direct_targets(self):
        self.assertGreaterEqual(len(VECTORS['direct_cases']), 5)
        for case in VECTORS['direct_cases']:
            self.assertEqual(lm.direct_targets(self.db, case['typed'], case['language'], case['target']), case['targets'],
                             (case['typed'], case['target']))

    def test_vector_folds_match_the_fold(self):
        for row in VECTORS['inflections']:
            self.assertEqual(lm.fold(row['word']), row['folded'], row['word'])
        for row in VECTORS['direct_translations']:
            self.assertEqual(lm.fold(row['src_word']), row['src_folded'], row['src_word'])


if __name__ == '__main__':
    unittest.main()
