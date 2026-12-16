"""Nahuatl pack candidate (scripts/build-wiktionary-pack.py --code nah) and the Siméon 1885 parser (scripts/simeon.py).

Owner, 13 Dec 2026: "Classical Nahuatl, plus Siméon's 1885 dictionary OCR-parsed (public domain), plus a modern variety".
The parser is checked on synthetic entries written the way the OCR text has them; the pack only when it is built.
"""
import json, pathlib, sqlite3, sys, unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
import simeon
from lookup_model import fold

PACK = ROOT / 'build/language-packs-nah/nah.sqlite'
OCR = '''DICTIONNAIRE

A, adv., négation, mis en comp. pour amo, non;
marque privation.

TENAMITL, s. Mur, barrière, rempart de cité.

TLAXCALCHIUHQUI, s. Boulanger, celui ou celle qui pé-
trit, fait le pain. RR. tlaxcalli, chiua.

TEPILOLHUIA, P. OTEPILOLHUI : nitla — niveler, aplanir.

TLAYOLCEUILLI, adj. v. Apaisé, calmé, adouci.

TENENEUHCAUIA, Voy. NENEUHCAUIA.

XOXOUHQUI ou XUXUHQUI, adj. v. Vert, cru; bleu de ciel.
'''


class Simeon(unittest.TestCase):
    def test_entries_from_the_ocr_text(self):
        entries = {h: (k, g, x) for h, k, g, x in simeon.entries(OCR)}
        self.assertEqual(entries['tenamitl'], ('noun', 'Mur, barrière, rempart de cité', ''))
        self.assertEqual(entries['tlaxcalchiuhqui'][:2], ('noun', 'Boulanger, celui ou celle qui pétrit, fait le pain'))  # the line-end cut rejoined
        self.assertEqual(entries['tepilolhuia'][:2], ('verb', 'niveler, aplanir'))
        self.assertEqual(entries['tlayolceuilli'][:2], ('adj', 'Apaisé, calmé, adouci'))
        self.assertEqual(entries['teneneuhcauia'][2], 'neneuhcauia')
        self.assertEqual(entries['xoxouhqui'], entries['xuxuhqui'])  # "ou" gives both spellings

    def test_sources_are_pinned(self):
        sources = {s['file']: s for s in json.loads((ROOT / 'docs/new-language-sources-nah.json').read_text(encoding='utf-8'))['sources']}
        for name in ('kaikki/en-nci.jsonl.gz', 'kaikki/en-nhn.jsonl.gz', 'simeon/simeon-1885-djvu.txt', 'wikipedia/nahwiki-20261201-pages-articles.xml.bz2', 'kaikki/en-en.jsonl.gz'):
            self.assertRegex(sources[name]['sha256'], r'^[0-9a-f]{64}$', name)


@unittest.skipUnless(PACK.exists(), 'build/language-packs-nah not built')
class Pack(unittest.TestCase):
    @classmethod
    def setUpClass(cls): cls.db = sqlite3.connect(f'file:{PACK}?mode=ro', uri=True)

    def first(self, word):
        row = self.db.execute("SELECT s.label FROM terms t JOIN senses s ON s.id=t.sense_id WHERE t.language='nah' AND t.folded=? ORDER BY t.priority, s.priority LIMIT 1", (fold(word),)).fetchone()
        return row and row[0]

    def test_everyday_words(self):
        for word, meaning in (('ātl', 'water'), ('xōchitl', 'flower'), ('tlazohcamati', 'Thanks'), ('mētztli', 'moon'), ('tlaxcalli', 'tortilla'), ('quēmah', 'yes')):
            self.assertIn(meaning, self.first(word) or '', word)

    def test_simeon_reaches_other_languages_only_when_the_french_meaning_is_unambiguous(self):
        linked = self.db.execute("SELECT count(DISTINCT word) FROM terms WHERE language='nah' AND notes='Siméon 1885'").fetchone()[0]
        self.assertGreater(linked, 2000)
        self.assertIn('bread', self.first('tlaxcalchiuhqui') or '')  # Boulanger → a person who bakes bread
        self.assertGreater(self.db.execute("SELECT count(*) FROM vocabulary WHERE language='nah'").fetchone()[0], 25000)

    def test_wikipedia_ranks_keep_out_spanish(self):
        top = [w for (w,) in self.db.execute("SELECT word FROM vocabulary WHERE language='nah' ORDER BY rank LIMIT 30")]
        self.assertEqual(top[0], 'in')
        for spanish in ('que', 'con', 'de', 'la', 'el'): self.assertNotIn(spanish, top)
        ranked = [f for (f,) in self.db.execute("SELECT folded FROM vocabulary WHERE language='nah' ORDER BY rank LIMIT 1000")]
        meant = sum(1 for f in ranked if self.db.execute("SELECT 1 FROM terms WHERE language='nah' AND folded=? UNION SELECT 1 FROM inflections WHERE language='nah' AND folded=? LIMIT 1", (f, f)).fetchone())
        self.assertGreaterEqual(meant, 600)  # 14 Dec 2026: 665
        self.assertEqual(self.db.execute('PRAGMA integrity_check').fetchone()[0], 'ok')


if __name__ == '__main__':
    unittest.main()
