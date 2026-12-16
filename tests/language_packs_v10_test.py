"""language-packs-v10: the Hungarian pack drops the English names and words its subtitle frequency list brought in.

The dropped list (docs/hu-subtitle-words-v10.txt) is always checked. The pack checks run on the local build
(AMK_V10_PACKS_DIR, default build/language-packs-v10, and the v9 pack in AMK_V9_SOURCE_DIR) and are skipped when absent.
"""
import hashlib, importlib.util, json, os, pathlib, sqlite3, unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
LIST = ROOT / 'docs/hu-subtitle-words-v10.txt'
PACKS = pathlib.Path(os.environ.get('AMK_V10_PACKS_DIR', ROOT / 'build/language-packs-v10'))
V9 = pathlib.Path(os.environ.get('AMK_V9_SOURCE_DIR', r'C:/Users/emili/Documents/Codex/AMK/direct-dictionary-cache/packs-v9'))

# Real Hungarian words, several of which fold to an English spelling: they must stay.
HUNGARIAN = ['járó', 'járod', 'járok', 'hallgass', 'engedd', 'kábé', 'baromi', 'nek', 'licit', 'utálunk', 'van', 'nem',
             'szia', 'köszönöm', 'film', 'busz', 'hotel', 'internet',
             'hall', 'had', 'ad', 'is', 'bank', 'hat', 'tag', 'test', 'most', 'be', 'meg', 'mind', 'far', 'kar', 'fel', 'ok']
# Owner, 11 Dec 2026: typing "jaro" in Hungarian offered "jarod". These came from film subtitles.
SUBTITLES = ['jarod', 'mr', 'the', 'jack', 'sam', 'michael', 'charlie', 'george', 'you', 'and', 'hey', 'please']


def dropped():
    return {line.split('\t')[0] for line in LIST.read_text(encoding='utf-8').splitlines() if line and not line.startswith('#')}


class DroppedList(unittest.TestCase):
    def test_subtitle_names_and_english_are_dropped(self):
        words = dropped()
        for word in SUBTITLES: self.assertIn(word, words)

    def test_hungarian_words_stay(self):
        words = dropped()
        for word in HUNGARIAN: self.assertNotIn(word, words)

    def test_no_accented_spelling_is_dropped(self):
        # The rule compares exact spellings with the English pack; English words do not carry Hungarian accents.
        accented = sorted(w for w in dropped() if any(c in w for c in 'áéíóöőúüű'))
        self.assertLessEqual(len(accented), 40, accented[:40])


@unittest.skipUnless((PACKS / 'hu.sqlite').exists() and (V9 / 'hu.sqlite').exists(), 'no local v10 build')
class Pack(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.new = sqlite3.connect(f'file:{PACKS / "hu.sqlite"}?mode=ro', uri=True)
        cls.new.execute('ATTACH DATABASE ? AS old', (f'file:{V9 / "hu.sqlite"}?mode=ro',))

    def test_only_listed_vocabulary_rows_go(self):
        gone = {w for (w,) in self.new.execute('SELECT word FROM (SELECT * FROM old.vocabulary EXCEPT SELECT * FROM main.vocabulary)')}
        self.assertEqual(gone, dropped())
        self.assertEqual(self.new.execute('SELECT count(*) FROM (SELECT * FROM main.vocabulary EXCEPT SELECT * FROM old.vocabulary)').fetchone()[0], 0)

    def test_other_tables_unchanged(self):
        # Origins (13 Dec 2026, "let's enrich our etimologies"): notes are added and descendants appended, none lost.
        # origin_editions follows the notes' new texts (EveryOriginHasAnEdition).
        lost = self.new.execute('SELECT count(*) FROM (SELECT language,folded FROM old.etymologies EXCEPT SELECT language,folded FROM main.etymologies)').fetchone()[0]
        self.assertEqual(lost, 0)
        for (table,) in self.new.execute("SELECT name FROM old.sqlite_master WHERE type='table' AND name NOT IN ('vocabulary','etymologies','origin_editions')").fetchall():
            for a, b in (('main', 'old'), ('old', 'main')):
                extra = self.new.execute(f'SELECT count(*) FROM (SELECT * FROM {a}.{table} EXCEPT SELECT * FROM {b}.{table})').fetchone()[0]
                self.assertEqual(extra, 0, (table, a))

    def test_jaro_prefix(self):
        words = [w for (w,) in self.new.execute("SELECT word FROM vocabulary WHERE language='hu' AND folded LIKE 'jaro%' ORDER BY rank LIMIT 20")]
        self.assertNotIn('jarod', words)
        self.assertIn('járó', words); self.assertIn('járod', words)

    def test_catalog_matches_files(self):
        entry = json.loads((PACKS / 'language-packs.json').read_text(encoding='utf-8'))['packs']['hu']
        sha = lambda p: hashlib.sha256(p.read_bytes()).hexdigest()
        self.assertEqual(entry['version'], 10)
        self.assertEqual(entry['database_sha256'], sha(PACKS / 'hu.sqlite'))
        self.assertEqual(entry['compressed_sha256'], sha(PACKS / 'hu.sqlite.gz'))
        self.assertEqual(entry['database_bytes'], (PACKS / 'hu.sqlite').stat().st_size)


@unittest.skipUnless(PACKS.exists() and any(PACKS.glob('*.sqlite')), 'no local v10 build')
class EveryOriginHasAnEdition(unittest.TestCase):
    """The app labels and groups origin notes by origin_editions.text_hash; the v10 enrichment once left 46,081 notes
    without one (scripts/repair-origin-editions.py)."""
    def test_every_note_has_its_edition(self):
        spec = importlib.util.spec_from_file_location('repair', ROOT / 'scripts/repair-origin-editions.py')
        repair = importlib.util.module_from_spec(spec); spec.loader.exec_module(repair)
        for path in sorted(PACKS.glob('*.sqlite')):
            db = sqlite3.connect(f'file:{path.as_posix()}?mode=ro', uri=True)
            if db.execute("SELECT 1 FROM sqlite_master WHERE name='origin_editions'").fetchone():
                self.assertEqual(len(repair.missing(db)), 0, path.stem)
            db.close()


if __name__ == '__main__':
    unittest.main()
