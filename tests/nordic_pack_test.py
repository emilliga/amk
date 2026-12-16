"""Swedish, Norwegian (Bokmål), Danish, Icelandic and Valencian pack candidates (scripts/build-wiktionary-pack.py).

Owner, 13 Dec 2026: "let's add swedish, norwegian, danish, icelandish, valencian to our keyboard". Runs on the local builds
(build/language-packs-<code>); a language is skipped when its build is absent. The source pins are always checked.
"""
import json, pathlib, sqlite3, sys, unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
from lookup_model import fold

CODES = ('sv', 'nb', 'da', 'is', 'ca')
# Everyday words a native speaker expects to find with a meaning and an origin.
WORDS = {'sv': ('hus', 'och', 'tack', 'älska', 'mjölk'), 'nb': ('hus', 'og', 'takk', 'elske', 'melk'),
         'da': ('hus', 'og', 'tak', 'elske', 'mælk'), 'is': ('hús', 'og', 'takk', 'elska', 'mjólk'),
         'ca': ('casa', 'i', 'gràcies', 'estimar', 'llet')}


def pack(code):
    return ROOT / f'build/language-packs-{code}/{code}.sqlite'


class Pins(unittest.TestCase):
    def test_sources_are_pinned(self):
        sources = {s['file']: s for s in json.loads((ROOT / 'docs/new-language-sources-nordic.json').read_text(encoding='utf-8'))['sources']}
        for code in CODES:
            for name in (f'kaikki/en-{code}.jsonl.gz', f'frequency/frequency-{code}-full.txt'):
                self.assertRegex(sources[name]['sha256'], r'^[0-9a-f]{64}$')
                self.assertEqual(sources[name]['language'], code)


class Packs(unittest.TestCase):
    def test_everyday_words_have_meanings_and_common_words_have_origins(self):
        for code in CODES:
            if not pack(code).exists(): continue
            with self.subTest(code=code):
                db = sqlite3.connect(f'file:{pack(code)}?mode=ro', uri=True)
                for word in WORDS[code]:
                    meanings = db.execute('SELECT count(*) FROM terms WHERE language=? AND folded=?', (code, fold(word))).fetchone()[0]
                    self.assertGreater(meanings, 0, word)
                self.assertGreater(db.execute('SELECT count(*) FROM etymologies WHERE language=? AND folded=?', (code, fold(WORDS[code][0]))).fetchone()[0], 0)
                top = [f for (f,) in db.execute('SELECT folded FROM vocabulary WHERE language=? ORDER BY rank LIMIT 2000', (code,))]
                meant = sum(1 for f in top if db.execute('SELECT 1 FROM terms WHERE language=? AND folded=? UNION SELECT 1 FROM inflections WHERE language=? AND folded=? LIMIT 1', (code, f, code, f)).fetchone())
                self.assertGreater(meant / len(top), 0.85, f'{code}: {meant} of the 2000 most common words have a meaning')
                self.assertEqual(db.execute('PRAGMA integrity_check').fetchone()[0], 'ok')


if __name__ == '__main__':
    unittest.main()
