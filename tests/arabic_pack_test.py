"""The Arabic pack candidate (scripts/build-arabic-pack.py; docs/arabic-plan.md phase 2).

Runs on the local build (AMK_AR_PACK_DIR, default build/language-packs-ar) and the published en pack (AMK_EN_PACK_DIR);
skipped when they are absent. The source pins are always checked.
"""
import json, os, pathlib, sqlite3, sys, unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
from lookup_model import fold

PACK = pathlib.Path(os.environ.get('AMK_AR_PACK_DIR', ROOT / 'build/language-packs-ar')) / 'ar.sqlite'
EN = pathlib.Path(os.environ.get('AMK_EN_PACK_DIR', r'C:/Users/emili/Documents/Codex/AMK/direct-dictionary-cache/packs-v9')) / 'en.sqlite'
# Everyday words typed without vowel marks, and an English word one of their shared senses must reach.
COMMON = {'كتاب': 'book', 'شكرا': 'thank', 'مدرسة': 'school', 'بيت': 'house', 'ماء': 'water', 'كبير': 'big', 'يوم': 'day'}


class Pins(unittest.TestCase):
    def test_sources_are_pinned(self):
        sources = {s['file']: s for s in json.loads((ROOT / 'docs/new-language-sources-ar.json').read_text(encoding='utf-8'))['sources']}
        for name in ('kaikki/en-ar.jsonl.gz', 'frequency/frequency-ar-full.txt', 'kaikki/en-en.jsonl.gz'):
            self.assertRegex(sources[name]['sha256'], r'^[0-9a-f]{64}$')


class Clitics(unittest.TestCase):
    """docs/arabic-clitic-vectors.json is the contract shared with ArabicClitics.java and ArabicClitics.swift."""
    def test_stems_match_the_vectors(self):
        import arabic_clitics
        contract = json.loads((ROOT / 'docs/arabic-clitic-vectors.json').read_text(encoding='utf-8'))
        self.assertEqual([list(p) for p in arabic_clitics.PREFIXES], contract['prefixes'])
        for v in contract['vectors']:
            self.assertEqual(fold(v['input']), v['folded'])
            self.assertEqual(arabic_clitics.stems(v['folded']), v['stems'], v['input'])

    @unittest.skipUnless(PACK.exists(), 'no local ar build')
    def test_phrases_reach_their_words_meanings(self):
        import lookup_model
        db = sqlite3.connect(f'file:{PACK}?mode=ro', uri=True)
        def ids(folded):
            found = {i for (i,) in db.execute("SELECT sense_id FROM terms WHERE language='ar' AND folded=?", (folded,))}
            for (lemma,) in db.execute("SELECT lemma FROM inflections WHERE language='ar' AND folded=?", (folded,)):
                found |= {i for (i,) in db.execute("SELECT sense_id FROM terms WHERE language='ar' AND folded=?", (fold(lemma),))}
            return found
        contract = json.loads((ROOT / 'docs/arabic-clitic-vectors.json').read_text(encoding='utf-8'))
        misses = []
        for phrase, word in contract['finds'].items():
            stem = lookup_model.clitic_stem(db, phrase, 'ar')
            if not stem or not ids(stem) & ids(fold(word)): misses.append((phrase, stem, word))
        self.assertEqual(misses, [])


@unittest.skipUnless(PACK.exists(), 'no local ar build')
class Pack(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.db = sqlite3.connect(f'file:{PACK}?mode=ro', uri=True)

    def meanings(self, word):
        return self.db.execute("SELECT s.id,s.label,s.source_language FROM terms t JOIN senses s ON s.id=t.sense_id "
                               "WHERE t.language='ar' AND t.folded=?", (fold(word),)).fetchall()

    def test_common_words_have_meanings(self):
        missing = [w for w in COMMON if not self.meanings(w)]
        self.assertEqual(missing, [])

    def test_vowelled_and_plain_spellings_meet(self):
        self.assertEqual(self.meanings('كِتَاب'), self.meanings('كتاب'))
        self.assertEqual(self.meanings('أحمد'), self.meanings('احمد'))

    def test_folded_columns_use_fold_v3(self):
        for table, column in (('vocabulary', 'word'), ('terms', 'word'), ('inflections', 'word')):
            wrong = [w for (w, f) in self.db.execute(f"SELECT {column},folded FROM {table} WHERE language='ar' LIMIT 50000") if fold(w) != f]
            self.assertEqual(wrong[:5], [], table)

    def test_words_are_stored_as_typed(self):
        marked = self.db.execute("SELECT count(*) FROM terms WHERE language='ar' AND (word GLOB '*[ً-ٰ]*')").fetchone()[0]
        self.assertEqual(marked, 0)

    def test_common_words_rank_high(self):
        for word in ('كتاب', 'شكرا', 'بيت', 'يوم'):
            rank = self.db.execute("SELECT min(rank) FROM vocabulary WHERE language='ar' AND folded=?", (fold(word),)).fetchone()[0]
            self.assertIsNotNone(rank, word); self.assertLess(rank, 20000, word)

    @unittest.skipUnless(EN.exists(), 'no local en pack')
    def test_shared_senses_reach_english(self):
        en = sqlite3.connect(f'file:{EN}?mode=ro', uri=True)
        misses = []
        for word, english in COMMON.items():
            ids = [sid for sid, _label, source in self.meanings(word) if source == 'en']
            words = {w.lower() for sid in ids for (w,) in en.execute("SELECT word FROM terms WHERE sense_id=? AND language='en'", (sid,))}
            labels = ' '.join(label.lower() for _sid, label, _s in self.meanings(word))
            if not any(english in w for w in words) and english not in labels: misses.append((word, english))
        self.assertEqual(misses, [])


if __name__ == '__main__':
    unittest.main()
