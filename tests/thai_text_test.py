"""scripts/thai_text.py against docs/thai-word-vectors.json, the contract shared with ThaiText.java and ThaiText.swift."""
import json, pathlib, sys, unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
import thai_text


class ThaiTextTest(unittest.TestCase):
    def test_vectors(self):
        contract = json.loads((ROOT / 'docs/thai-word-vectors.json').read_text(encoding='utf-8'))
        self.assertEqual((contract['longest'], contract['run']), (thai_text.LONGEST, thai_text.RUN))
        known = set(contract['known']).__contains__
        self.assertGreaterEqual(len(contract['vectors']), 25)
        for vector in contract['vectors']:
            if 'words' in vector: self.assertEqual(thai_text.words(vector['text'], known), vector['words'], vector['text'])
            self.assertEqual(thai_text.last_word(vector['text'], known), vector['last'], vector['text'])

    def test_never_cuts_inside_a_cluster(self):
        """Every piece starts where a word may start: no tone mark, vowel sign or following vowel opens a piece."""
        for text in ('น้ำแข็ง', 'เกี่ยว', 'ไก่ย่าง', 'สำคัญ'):
            for piece in thai_text.words(text, lambda w: False)[1:] + thai_text.words(text, {'น้ำ', 'ไก่'}.__contains__)[1:]:
                self.assertTrue(thai_text.boundary(text, text.index(piece)) if text.index(piece) else True, piece)


if __name__ == '__main__':
    unittest.main()
