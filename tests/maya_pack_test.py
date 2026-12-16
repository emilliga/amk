"""Yucatec Maya and K'iche' pack candidates (scripts/build-wiktionary-pack.py --code yua / quc) and the Pío Pérez 1866
parser (scripts/pio_perez.py). Owner, 13 Dec 2026: "Yucatec Maya", "let's also do K'iche". The packs are checked when built.
"""
import json, pathlib, sqlite3, sys, unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
import pio_perez
from lookup_model import fold

OCR = '''NIPP: migaja, partícula, porcioncilla.

CEEKEN: cerdo, cochino, puerco.

POOPOOAHAAN: p. p. de Poopooah.

PPUZAH: V. a. encorvar, poner ó sacar.

CA 6 CAÁ: partícula duplicativa.
'''


def pack(code): return ROOT / f'build/language-packs-{code}/{code}.sqlite'


class PioPerez(unittest.TestCase):
    def test_colonial_spelling_becomes_the_modern_alphabet(self):
        for colonial, modern in (('CEEKEN', "keek'en"), ('NIPP', "nip'"), ('THAN', "t'an"), ('TZIIB', 'tsiib'), ('DZONOT', "ts'onot"),
                                 ('CHHAC', "ch'ak"), ('UAH', 'waj'), ('ZAC', 'sak')):
            self.assertEqual(pio_perez.modern(colonial), modern, colonial)

    def test_entries(self):
        entries = {h: (k, g, x) for h, k, g, x in pio_perez.entries(OCR)}
        self.assertEqual(entries["nip'"], ('', 'migaja, partícula, porcioncilla', ''))
        self.assertEqual(entries["keek'en"][1], 'cerdo, cochino, puerco')
        self.assertEqual(entries['poopooajaan'], ('form', '', 'poopooaj'))
        self.assertEqual(entries["p'usaj"][0], 'verb')
        self.assertIn('kaá', entries)  # "CA 6 CAÁ": both spellings

    def test_sources_are_pinned(self):
        sources = {s['file']: s for s in json.loads((ROOT / 'docs/new-language-sources-maya.json').read_text(encoding='utf-8'))['sources']}
        for name in ('kaikki/en-yua.jsonl.gz', 'kaikki/en-quc.jsonl.gz', 'pioperez/pio-perez-1866-djvu.txt', 'kaikki/en-en.jsonl.gz'):
            self.assertRegex(sources[name]['sha256'], r'^[0-9a-f]{64}$', name)


class Packs(unittest.TestCase):
    def first(self, db, code, word):
        row = db.execute("SELECT s.label FROM terms t JOIN senses s ON s.id=t.sense_id WHERE t.language=? AND t.folded=? ORDER BY t.priority, s.priority LIMIT 1", (code, fold(word))).fetchone()
        return row and row[0]

    def test_everyday_words_and_the_typed_apostrophe(self):
        for code, words in (('yua', (("ja'", 'water'), ("k'áat", 'ask'), ('meyaj', 'work'), ("k'eek'en", 'pig'))), ('quc', (("ja'", 'water'), ("tz'i'", 'dog'), ('ab', 'hammock')))):
            if not pack(code).exists(): continue
            with self.subTest(code=code):
                db = sqlite3.connect(f'file:{pack(code)}?mode=ro', uri=True)
                for word, meaning in words: self.assertIn(meaning, self.first(db, code, word) or '', word)
                # Wiktionary's modifier letter (jaʼ) reaches the typed spelling.
                self.assertEqual(db.execute("SELECT lemma FROM inflections WHERE language=? AND folded=?", (code, fold('jaʼ'))).fetchone(), ("ja'",))
                self.assertIsNone(db.execute("SELECT 1 FROM vocabulary WHERE language=? AND word LIKE '%ʼ%'", (code,)).fetchone())
                self.assertEqual(db.execute('PRAGMA integrity_check').fetchone()[0], 'ok')

    def test_pio_perez_meanings_need_two_agreeing_synonyms(self):
        if not pack('yua').exists(): self.skipTest('yua not built')
        db = sqlite3.connect(f'file:{pack("yua")}?mode=ro', uri=True)
        linked = db.execute("SELECT count(DISTINCT word) FROM terms WHERE language='yua' AND notes='Pío Pérez 1866'").fetchone()[0]
        self.assertGreater(linked, 150)
        self.assertIn('distant', self.first(db, 'yua', 'naach') or '')


if __name__ == '__main__':
    unittest.main()
