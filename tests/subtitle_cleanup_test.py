"""Names and English words from subtitle frequency lists, and Wiktionary misspellings, out of the v10 candidates
(scripts/build-subtitle-cleanup.py). Queue items: "Names and English words in other packs" ("Jarod" also from ES and PT)
and "Misspelled accent variants take slots" (Perchè). The review lists are always checked; the packs when built."""
import pathlib, sqlite3, sys, unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
from lookup_model import fold

CODES = ('es', 'fr', 'it', 'pt', 'de', 'tr', 'pl', 'nl', 'cs')
LISTS = ROOT / 'docs/subtitle-words-v10'
PACKS = ROOT / 'build/language-packs-v10'
# Everyday words of each language that are also English spellings: they must stay.
KEEP = {'es': ('no', 'me', 'a', 'come', 'dime', 'once', 'real', 'son'), 'fr': ('a', 'on', 'pour', 'son', 'mais', 'fin'),
        'it': ('a', 'come', 'dove', 'case', 'pare'), 'pt': ('a', 'more', 'come', 'pode', 'nada'), 'de': ('also', 'was', 'man', 'hand', 'bin'),
        'tr': ('bir', 'ama', 'can', 'son'), 'pl': ('a', 'to', 'go', 'nie'), 'nl': ('is', 'en', 'door', 'hand', 'over'), 'cs': ('a', 'to', 'je', 'ten')}


def dropped(code):
    return {line.split('\t')[0] for line in (LISTS / f'{code}.txt').read_text(encoding='utf-8').splitlines()[1:]}


class Lists(unittest.TestCase):
    def test_names_and_english_out_everyday_words_kept(self):
        for code in CODES:
            with self.subTest(code=code):
                words = dropped(code)
                self.assertGreater(len(words), 5000)
                for word in KEEP[code]: self.assertNotIn(word, words)
        self.assertIn('jarod', dropped('es')); self.assertIn('jarod', dropped('pt'))


class Packs(unittest.TestCase):
    def vocabulary(self, code, word):
        db = sqlite3.connect(f'file:{PACKS / f"{code}.sqlite"}?mode=ro', uri=True)
        return db.execute('SELECT 1 FROM vocabulary WHERE language=? AND word=?', (code, word)).fetchone() is not None

    @unittest.skipUnless((PACKS / 'it.sqlite').exists() and (PACKS / 'pl.sqlite').exists(), 'no local v10 build')
    def test_misspellings_leave_the_suggestions_real_words_stay(self):
        self.assertFalse(self.vocabulary('it', 'perchè')); self.assertTrue(self.vocabulary('it', 'perché'))
        self.assertTrue(self.vocabulary('pl', 'dziękuje'))  # "he thanks", a real word
        self.assertFalse(self.vocabulary('es', 'jarod')); self.assertTrue(self.vocabulary('es', 'hola'))


if __name__ == '__main__':
    unittest.main()
