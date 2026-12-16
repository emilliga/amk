"""Thai pack candidate (scripts/build-wiktionary-pack.py --code th). Owner, 12 Dec 2026: "Build a thai ... dictionary and
respective keyboard". Runs on the local build (build/language-packs-th) when present; the source pins are always checked.
"""
import json, pathlib, sqlite3, sys, unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
from lookup_model import fold

PACK = ROOT / 'build/language-packs-th/th.sqlite'


class Pins(unittest.TestCase):
    def test_sources_are_pinned(self):
        sources = {s['file']: s for s in json.loads((ROOT / 'docs/new-language-sources-th.json').read_text(encoding='utf-8'))['sources']}
        for name in ('kaikki/en-th.jsonl.gz', 'frequency/frequency-th-50k.txt', 'kaikki/en-en.jsonl.gz'):
            self.assertRegex(sources[name]['sha256'], r'^[0-9a-f]{64}$')

    def test_fold_keeps_thai_marks(self):
        """กิน (eat) and กน are different words: folding must keep Thai vowel signs and tone marks."""
        for word in ('กิน', 'รัก', 'น้ำ', 'ไม่'): self.assertEqual(fold(word), word)


@unittest.skipUnless(PACK.exists(), 'build/language-packs-th not built')
class Pack(unittest.TestCase):
    @classmethod
    def setUpClass(cls): cls.db = sqlite3.connect(f'file:{PACK}?mode=ro', uri=True)

    def first(self, word):
        row = self.db.execute("SELECT s.label FROM terms t JOIN senses s ON s.id=t.sense_id WHERE t.language='th' AND t.folded=? ORDER BY s.priority LIMIT 1", (word,)).fetchone()
        return row and row[0]

    def test_everyday_words_have_their_main_meaning_first(self):
        for word, meaning in (('ขอบคุณ', 'thank'), ('กิน', 'consume'), ('น้ำ', 'water'), ('บ้าน', 'house'), ('ไม่', 'not'), ('รัก', 'love'), ('ภาษา', 'language')):
            self.assertIn(meaning, self.first(word) or '', word)

    def test_common_words_have_meanings(self):
        top = [f for (f,) in self.db.execute("SELECT folded FROM vocabulary WHERE language='th' ORDER BY rank LIMIT 2000")]
        meant = sum(1 for f in top if self.db.execute("SELECT 1 FROM terms WHERE language='th' AND folded=? UNION SELECT 1 FROM inflections WHERE language='th' AND folded=? LIMIT 1", (f, f)).fetchone())
        self.assertGreaterEqual(meant, 1900)  # 95% (14 Dec 2026: 1,998)

    def test_subtitle_phrases_and_fragments_are_gone(self):
        """Subtitle tokens that are phrases (ฉันรู้ "I know") give their rank to their words; fragments (เธ) are dropped."""
        for token in ('ฉันรู้', 'ขอบคุณครับ', 'เธ'):
            self.assertIsNone(self.db.execute("SELECT 1 FROM vocabulary WHERE language='th' AND word=?", (token,)).fetchone(), token)
        rank = dict(self.db.execute("SELECT word, rank FROM vocabulary WHERE language='th' AND word IN ('รู้', 'รัก', 'กิน')"))
        self.assertLess(rank['รู้'], 200); self.assertLess(rank['รัก'], 1000); self.assertLess(rank['กิน'], 2000)
        self.assertEqual(self.db.execute('PRAGMA integrity_check').fetchone()[0], 'ok')


if __name__ == '__main__':
    unittest.main()
