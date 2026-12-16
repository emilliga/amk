"""Second-batch pack candidates (scripts/build-wiktionary-pack.py --code id|uk|ko|bn|ur|qu|gn). Owner, 15 Dec 2026: "let's add
the suggested languages", then "Yes, download them". Sources are always checked; each pack is checked when built.
"""
import json, pathlib, sqlite3, sys, unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
from lookup_model import fold

# Everyday words and a word their first meaning must contain.
WORDS = {
    'id': (('rumah', 'house'), ('air', 'water'), ('makan', 'eat'), ('terima kasih', 'thank')),
    'uk': (('вода', 'water'), ('дім', 'house'), ('дякую', 'thank'), ('мама', 'mom')),
    'ko': (('물', 'water'), ('집', 'house'), ('학교', 'school'), ('감사합니다', 'thank')),
    'bn': (('জল', 'water'), ('বাড়ি', 'house'), ('বই', 'book')),
    'ur': (('پانی', 'water'), ('گھر', 'house'), ('کتاب', 'book'), ('محبت', 'love')),
    'qu': (('yaku', 'water'), ('wasi', 'house'), ('allqu', 'dog'), ('inti', 'sun')),
    'gn': (('y', 'water'), ('óga', 'house'), ('jagua', 'dog'), ("ñe'ẽ", 'language')),
}
# Words people type that have no dictionary entry of their own but must stay suggestible (Korean particles, Bengali forms).
TYPED = {'ko': ('내가', '거야'), 'bn': ('আমার', 'তোমার'), 'ur': ('ہے', 'نہیں')}


def pack(code): return ROOT / f'build/language-packs-{code}/{code}.sqlite'


class Sources(unittest.TestCase):
    def test_sources_are_pinned(self):
        sources = {s['file']: s for s in json.loads((ROOT / 'docs/new-language-sources-batch2.json').read_text(encoding='utf-8'))['sources']}
        for name in ['kaikki/en-' + c + '.jsonl.gz' for c in ('id', 'ko', 'uk', 'bn', 'ur', 'qu', 'gug', 'gun', 'en')] + ['frequency/frequency-' + c + '-full.txt' for c in ('id', 'ko', 'uk', 'bn', 'ur')]:
            self.assertRegex(sources[name]['sha256'], r'^[0-9a-f]{64}$', name)


class Packs(unittest.TestCase):
    def first(self, db, code, word):
        row = db.execute("SELECT s.label FROM terms t JOIN senses s ON s.id=t.sense_id WHERE t.language=? AND t.folded=? ORDER BY t.priority, s.priority LIMIT 1", (code, fold(word))).fetchone()
        return row and row[0]

    def test_everyday_words_have_their_meanings(self):
        for code, words in WORDS.items():
            if not pack(code).exists(): continue
            with self.subTest(code=code):
                db = sqlite3.connect(f'file:{pack(code)}?mode=ro', uri=True)
                for word, meaning in words: self.assertIn(meaning, (self.first(db, code, word) or '').lower(), word)
                self.assertNotIn('More information', self.first(db, code, words[0][0]) or '')
                self.assertEqual(db.execute('PRAGMA quick_check').fetchone()[0], 'ok')

    def test_typed_forms_stay_suggestible(self):
        for code, words in TYPED.items():
            if not pack(code).exists(): continue
            db = sqlite3.connect(f'file:{pack(code)}?mode=ro', uri=True)
            for word in words:
                rank = db.execute('SELECT min(rank) FROM vocabulary WHERE language=? AND folded=?', (code, fold(word))).fetchone()[0]
                self.assertIsNotNone(rank, word); self.assertLess(rank, 1000, word)

    def test_ukrainian_drops_the_russian_mixed_into_its_subtitles(self):
        if not pack('uk').exists(): self.skipTest('uk not built')
        db = sqlite3.connect(f'file:{pack("uk")}?mode=ro', uri=True)
        top = [w for (w,) in db.execute("SELECT word FROM vocabulary WHERE language='uk' ORDER BY rank LIMIT 300")]
        for russian in ('что', 'это', 'и', 'вы'): self.assertNotIn(russian, top)
        self.assertFalse([w for w in top if set(w) & set('ыэъё')])
        for ukrainian in ('що', 'це', 'і', 'ви'): self.assertIn(ukrainian, top)


if __name__ == '__main__':
    unittest.main()
