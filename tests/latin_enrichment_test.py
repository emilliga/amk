"""language-packs-v10 la: Latin words that had no meaning get English definitions; origins gain descendants.

Owner, 13 Dec 2026: "Let's also enrich our latin dictionaries and etymologies" (scripts/build-latin-enrichment.py). Runs on
the local build (AMK_V10_PACKS_DIR) and the published la pack (AMK_V9_SOURCE_DIR); skipped when absent.
"""
import os, pathlib, sqlite3, sys, unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
from lookup_model import fold

NEW = pathlib.Path(os.environ.get('AMK_V10_PACKS_DIR', ROOT / 'build/language-packs-v10')) / 'la.sqlite'
OLD = pathlib.Path(os.environ.get('AMK_V9_SOURCE_DIR', r'C:/Users/emili/Documents/Codex/AMK/direct-dictionary-cache/packs-v9')) / 'la.sqlite'


@unittest.skipUnless(NEW.exists() and OLD.exists(), 'no local la build')
class LatinEnrichment(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.db = sqlite3.connect(f'file:{NEW}?mode=ro', uri=True)
        cls.db.execute('ATTACH DATABASE ? AS old', (f'file:{OLD}?mode=ro',))

    def test_only_senses_terms_and_origins_change(self):
        for table in ('vocabulary', 'inflections', 'direct_translations', 'capitalization', 'native_pos', 'readings', 'sense_preferences'):
            for a, b in (('main', 'old'), ('old', 'main')):
                extra = self.db.execute(f'SELECT count(*) FROM (SELECT * FROM {a}.{table} EXCEPT SELECT * FROM {b}.{table})').fetchone()[0]
                self.assertEqual(extra, 0, (table, a))
        for table in ('senses', 'terms'):
            lost = self.db.execute(f'SELECT count(*) FROM (SELECT * FROM old.{table} EXCEPT SELECT * FROM main.{table})').fetchone()[0]
            self.assertEqual(lost, 0, table)

    def test_new_meanings_are_latin_gloss_senses(self):
        added = self.db.execute('SELECT s.source_language,count(*) FROM main.senses s WHERE s.id NOT IN (SELECT id FROM old.senses) GROUP BY 1').fetchall()
        self.assertEqual([lang for lang, _ in added], ['la'])
        self.assertGreater(added[0][1], 20000)

    def test_words_without_meaning_now_have_one(self):
        for word, part in (('admoveo', 'move'), ('subolfacio', 'detect')):
            labels = ' '.join(l for (l,) in self.db.execute("SELECT s.label FROM terms t JOIN senses s ON s.id=t.sense_id WHERE t.language='la' AND t.folded=?", (fold(word),)))
            self.assertIn(part, labels, word)

    def test_descendants_in_origins(self):
        def last(word):
            row = self.db.execute("SELECT text FROM etymologies WHERE language='la' AND folded=? ORDER BY text LIMIT 1", (fold(word),)).fetchone()
            return row[0].split('\n')[-1] if row else ''
        self.assertIn('Spanish agua', last('aqua')); self.assertIn('Italian acqua', last('aqua'))
        self.assertIn('Italian lupo', last('lupus')); self.assertNotIn('lopo', last('lupus'))
        self.assertIn('Spanish ciudad', last('civitas')); self.assertIn('English city', last('civitas'))
        self.assertEqual(self.db.execute("SELECT count(*) FROM etymologies WHERE language='la' AND text LIKE '%Descendants:%Descendants:%'").fetchone()[0], 0)


if __name__ == '__main__':
    unittest.main()
