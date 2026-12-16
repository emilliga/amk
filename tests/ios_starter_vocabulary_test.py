"""Validate the shipped fallback provenance and the reported one-letter n case."""
import json
from pathlib import Path
import unittest

root = Path(__file__).resolve().parents[1]

class StarterVocabularyTests(unittest.TestCase):
    def test_source_hashes_and_common_single_words(self):
        starter = json.loads((root / 'assets/starter-vocabulary.json').read_text(encoding='utf-8'))
        catalog = json.loads((root / 'assets/language-packs.json').read_text())['packs']
        combined = json.loads((root / 'assets/lexicon-parts.json').read_text())['database_sha256']
        if 'combined_sha256' in starter:
            self.assertEqual(starter['combined_sha256'], combined)
        self.assertEqual(set(starter['packs']), {'es', 'en', 'de', 'fr', 'it', 'hu', 'pt', 'tr'})
        for code, pack in starter['packs'].items():
            self.assertEqual(pack['sha256'], combined if 'combined_sha256' in starter else catalog[code]['database_sha256'])
            self.assertEqual(len(pack['words']), 3000)
            self.assertEqual(len({word for word, rank in pack['words']}), 3000)
            ranks = [rank for word, rank in pack['words']]
            self.assertEqual(ranks, sorted(ranks))
            self.assertTrue(all(not any(c.isspace() for c in word) for word, rank in pack['words']))
        en = dict(starter['packs']['en']['words'])
        hu = dict(starter['packs']['hu']['words'])
        self.assertLess(en['no'], 1000)
        self.assertLess(en['not'], 1000)
        self.assertLess(hu['nem'], 1000)

if __name__ == '__main__':
    unittest.main()
