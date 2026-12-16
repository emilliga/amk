"""language-packs-v9: conjugated and declined forms reach their lemma's translations.

Runs on the local v9 build (AMK_V9_PACKS_DIR, default build/language-packs-v9); skipped when it is absent.
The lookup is lookup_model, which mirrors the apps (direct pairs first, form -> lemma fallback in the
contract order of docs/form-lemma-order-vectors.json).
"""
import json, os, pathlib, sqlite3, sys, unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
import lookup_model as lm

PACKS = pathlib.Path(os.environ.get('AMK_V9_PACKS_DIR', ROOT / 'build/language-packs-v9'))
EXCLUDED = frozenset(json.loads((ROOT / 'docs/shared-dictionary-repairs.json').read_text(encoding='utf-8'))['excludedSenses'])


@unittest.skipUnless((PACKS / 'hu.sqlite').exists(), 'no local v9 build')
class VerbForms(unittest.TestCase):
    def pack(self, code):
        return sqlite3.connect(f'file:{PACKS / (code + ".sqlite")}?mode=ro', uri=True)

    def targets(self, db, word, code, target):
        return lm.v2_targets(db, word, code, target, EXCLUDED)[0]

    def test_hungarian_utalunk_and_utalunk(self):
        hu = self.pack('hu')
        self.assertEqual(lm.form_lemmas(hu, 'utálunk', 'hu')[0], 'utál')   # we hate
        self.assertEqual(lm.form_lemmas(hu, 'utalunk', 'hu')[0], 'utal')   # we refer
        self.assertIn('odiar', self.targets(hu, 'utálunk', 'hu', 'es'))
        self.assertIn('hate', self.targets(hu, 'utálunk', 'hu', 'en'))
        self.assertIn('hassen', self.targets(hu, 'utálunk', 'hu', 'de'))
        self.assertIn('refer', self.targets(hu, 'utalunk', 'hu', 'en'))
        self.assertNotIn('odiar', self.targets(hu, 'utalunk', 'hu', 'es'))
        self.assertIn('olvas', lm.form_lemmas(hu, 'olvasunk', 'hu'))
        self.assertIn('read', self.targets(hu, 'olvasunk', 'hu', 'en'))

    def test_spanish_and_german_verbs(self):
        es, de = self.pack('es'), self.pack('de')
        self.assertEqual(lm.form_lemmas(es, 'comemos', 'es'), ['comer'])
        self.assertIn('eat', self.targets(es, 'comemos', 'es', 'en'))
        self.assertEqual(lm.form_lemmas(de, 'gehst', 'de'), ['gehen'])
        self.assertIn('go', self.targets(de, 'gehst', 'de', 'en'))

    def test_other_languages_reach_a_lemma(self):
        for code, form, lemma in (('fr', 'mangeons', 'manger'), ('it', 'mangiamo', 'mangiare'), ('pt', 'comemos', 'comer'),
                                  ('en', 'went', 'go'), ('tr', 'geliyorum', 'gelmek')):
            db = self.pack(code)
            if not db.execute('SELECT 1 FROM vocabulary WHERE language=? AND folded=?', (code, lm.fold(form))).fetchone(): continue
            self.assertIn(lemma, lm.form_lemmas(db, form, code), (code, form))

    def test_added_rows_never_feed_form_generation(self):
        for code in ('hu', 'es', 'de'):
            db = self.pack(code)
            self.assertEqual(db.execute("SELECT count(*) FROM inflections WHERE pos='verb' AND (gender<>'' OR number<>'')").fetchone()[0], 0, code)


if __name__ == '__main__':
    unittest.main()
