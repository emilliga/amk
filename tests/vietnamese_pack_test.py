"""The Vietnamese pack candidate (scripts/build-wiktionary-pack.py --code vi; docs/new-languages-2026-12-plan.md).

Owner, 13 Dec 2026: "They are going to be tested by native speakers ... let's make them perfect". Runs on the local build
(AMK_VI_PACK_DIR, default build/language-packs-vi); skipped when absent. The source pins are always checked.
"""
import json, os, pathlib, sqlite3, sys, unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
from lookup_model import fold

PACK = pathlib.Path(os.environ.get('AMK_VI_PACK_DIR', ROOT / 'build/language-packs-vi')) / 'vi.sqlite'
# The first meaning a native speaker expects for the exact spelling.
FIRST = {'tôi': 'I/me', 'ăn': 'to eat', 'nhà': 'house', 'yêu': 'to love', 'đẹp': 'beautiful', 'người': 'person', 'tỏi': 'garlic', 'tối': 'dark'}


class Pins(unittest.TestCase):
    def test_sources_are_pinned(self):
        sources = {s['file']: s for s in json.loads((ROOT / 'docs/new-language-sources-vi.json').read_text(encoding='utf-8'))['sources']}
        for name in ('kaikki/en-vi.jsonl.gz', 'frequency/frequency-vi-full.txt', 'kaikki/en-en.jsonl.gz'):
            self.assertRegex(sources[name]['sha256'], r'^[0-9a-f]{64}$')


@unittest.skipUnless(PACK.exists(), 'no local vi build')
class Pack(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.db = sqlite3.connect(f'file:{PACK}?mode=ro', uri=True)

    def labels(self, word):
        return [l for (l,) in self.db.execute("SELECT s.label FROM terms t JOIN senses s ON s.id=t.sense_id WHERE t.language='vi' "
                                              "AND t.word=? ORDER BY s.priority,t.priority", (word,))]

    def test_main_meaning_first(self):
        wrong = {w: (self.labels(w) or [''])[0] for w, want in FIRST.items() if not (self.labels(w) or [''])[0].startswith(want)}
        self.assertEqual(wrong, {})

    def test_no_alternative_form_lines(self):
        self.assertEqual(self.db.execute("SELECT count(*) FROM senses WHERE source_language='vi' AND label LIKE 'alternative form of%'").fetchone()[0], 0)

    def test_common_words_have_meanings(self):
        top = [f for (f,) in self.db.execute("SELECT folded FROM vocabulary WHERE language='vi' ORDER BY rank LIMIT 5000")]
        meant = sum(1 for f in top if self.db.execute("SELECT 1 FROM terms WHERE language='vi' AND folded=? LIMIT 1", (f,)).fetchone())
        self.assertGreaterEqual(meant, 4750)  # 95% (13 Dec 2026: 4,998)

    def test_subtitle_noise_removed(self):
        for word in ('you', 'john', 'kh', 'th'):
            self.assertIsNone(self.db.execute("SELECT 1 FROM vocabulary WHERE language='vi' AND word=?", (word,)).fetchone(), word)
        # "ng" is the chat abbreviation of người in Wiktionary's forms (14 Dec 2026), so it stays and leads to người.
        self.assertIsNotNone(self.db.execute("SELECT 1 FROM inflections WHERE language='vi' AND folded='ng' AND lemma='người'").fetchone())
        for word in ('anh', 'con', 'em', 'hoạt', 'hoạch'):  # Vietnamese words and syllables stay
            self.assertIsNotNone(self.db.execute("SELECT 1 FROM vocabulary WHERE language='vi' AND word=?", (word,)).fetchone(), word)

    def test_compounds_rank_with_common_words(self):
        for word in ('cảm ơn', 'xin chào'):
            rank = self.db.execute("SELECT min(rank) FROM vocabulary WHERE language='vi' AND folded=?", (fold(word),)).fetchone()[0]
            self.assertIsNotNone(rank, word); self.assertLess(rank, 5000, word)


if __name__ == '__main__':
    unittest.main()
