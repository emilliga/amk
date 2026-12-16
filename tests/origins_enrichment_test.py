"""Origins and descendants added to every pack (scripts/build-etymology-enrichment.py).

Owner, 13 Dec 2026: "let's enrich our etimologies repertoires for all the languages". The rules run on synthetic entries; the
local v10 builds (build/language-packs-v10), when present, must keep every origin the published pack had.
"""
import importlib.util, json, pathlib, sqlite3, sys, unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
spec = importlib.util.spec_from_file_location('enrichment', ROOT / 'scripts/build-etymology-enrichment.py')
enrichment = importlib.util.module_from_spec(spec); spec.loader.exec_module(enrichment)
from lookup_model import fold

SCHEMA = (ROOT / 'language-packs/pack-schema.sql').read_text(encoding='utf-8')


def database():
    db = sqlite3.connect(':memory:'); db.executescript(SCHEMA)
    db.executemany('INSERT INTO vocabulary VALUES(?,?,?,?)', [('es', w, fold(w), r) for r, w in enumerate(['chocolate', 'casa', 'perro'], 1)])
    db.execute("INSERT INTO etymologies VALUES('es','casa','casa','Del latín casa.','')")
    return db


ENTRIES = [
    {'lang_code': 'es', 'word': 'chocolate', 'pos': 'noun', 'senses': [{'glosses': ['chocolate']}],
     'etymology_text': 'Borrowed from Nahuatl.',
     'descendants': [{'lang_code': 'en', 'word': 'chocolate', 'tags': ['borrowed']}, {'lang_code': 'fr', 'word': 'chocolat', 'tags': ['borrowed']},
                     {'lang_code': 'es', 'word': 'chocolate'}, {'lang_code': 'xx', 'word': 'nope'},
                     {'lang_code': 'it', 'word': 'cioccolata', 'tags': ['dialectal']}, {'lang_code': 'no', 'word': 'sjokolade', 'tags': ['borrowed']}]},
    {'lang_code': 'es', 'word': 'casa', 'pos': 'noun', 'senses': [{'glosses': ['house']}], 'etymology_text': 'Inherited from Latin casa.'},
    {'lang_code': 'es', 'word': 'perro', 'pos': 'noun', 'senses': [{'form_of': [{'word': 'x'}], 'glosses': ['form']}], 'etymology_text': 'Unknown.'},
    {'lang_code': 'pt', 'word': 'casa', 'pos': 'noun', 'senses': [{'glosses': ['house']}], 'etymology_text': 'Portuguese.'},
]


class Rules(unittest.TestCase):
    def test_origins_fill_gaps_only_and_descendants_follow_the_language_order(self):
        db = database()
        report = enrichment.enrich(db, 'es', iter(ENTRIES))
        notes = {f: t for f, t in db.execute("SELECT folded,text FROM etymologies WHERE language='es'")}
        self.assertEqual(notes['chocolate'], 'Borrowed from Nahuatl.\nDescendants: French chocolat, English chocolate, Norwegian sjokolade.')
        self.assertEqual(notes['casa'], 'Del latín casa.')  # an existing origin is kept, not doubled
        self.assertNotIn('perro', notes)  # a form-of entry is not a lemma
        self.assertEqual(report, {'origins_before': 1, 'origins_added': 1, 'descendant_lines': 1})
        enrichment.enrich(db, 'es', iter(ENTRIES))  # running again changes nothing
        self.assertEqual(db.execute("SELECT text FROM etymologies WHERE folded='chocolate'").fetchone()[0].count('Descendants:'), 1)


class Builds(unittest.TestCase):
    def test_v10_builds_keep_the_published_origins(self):
        built = ROOT / 'build/language-packs-v10'; published = pathlib.Path(r'C:/Users/emili/Documents/Codex/AMK/direct-dictionary-cache/packs-v9')
        checked = 0
        for path in sorted(built.glob('*.sqlite')):
            old = published / path.name
            if not old.exists(): continue
            code = path.stem
            new_db, old_db = sqlite3.connect(f'file:{path}?mode=ro', uri=True), sqlite3.connect(f'file:{old}?mode=ro', uri=True)
            count = lambda d: d.execute('SELECT count(DISTINCT folded) FROM etymologies WHERE language=?', (code,)).fetchone()[0]
            self.assertGreaterEqual(count(new_db), count(old_db), code); checked += 1
        if not checked: self.skipTest('no local v10 builds')


if __name__ == '__main__':
    unittest.main()
