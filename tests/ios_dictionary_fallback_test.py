"""Guard shipped coverage and explicit repairs without inventing translation joins."""
import json
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]

class DictionaryFallbackTests(unittest.TestCase):
    def test_adverb_repair_and_reciprocal_equivalents(self):
        data = json.loads((ROOT/'assets/bundled-dictionary.json').read_text(encoding='utf-8'))
        repair = data['repairs'][0]
        self.assertTrue(repair['evidence'])
        sense = next(s for s in data['senses'] if s['id'] == repair['sense_id'])
        self.assertEqual(sense['definition'], repair['sense_label'])
        self.assertEqual(sense['terms']['hu'][0], 'általánosan')
        self.assertEqual(sense['terms']['es'][0], 'generalmente')
        self.assertEqual(sense['terms']['en'][0], 'generally')
        self.assertEqual(len(sense['terms']), 8)
        self.assertGreater(len(data['senses']), 1000)
        self.assertEqual(len({s['id'] for s in data['senses']}), len(data['senses']))
        self.assertLess((ROOT/'assets/bundled-dictionary.json').stat().st_size, 9_000_000)
        self.assertGreater(len(data['origins']), 6000)
        for code in ['en','es','de','fr','it','hu','pt','tr']:
            self.assertGreater(sum(key.startswith(code + ':') for key in data['origins']), 20)

    def test_reported_origins_and_definitions_are_available_in_all_ui_languages(self):
        data = json.loads((ROOT/'assets/origins-localized.json').read_text(encoding='utf-8'))
        strings = json.loads((ROOT/'assets/ui-localizations.json').read_text(encoding='utf-8'))
        for alias in ['hu:altalanosan', 'es:maravilloso', 'es:etimologia']:
            notes = data['notes'][data['word_aliases'][alias]]
            self.assertEqual(set(notes), set(strings))
        for language in strings:
            for definition in ['popularly or widely', 'wonderful', 'marvellous']:
                self.assertTrue(strings[language][definition])

    def test_reported_photo_sense_and_attested_plurals(self):
        data = json.loads((ROOT/'assets/bundled-dictionary.json').read_text(encoding='utf-8'))
        sense = next(s for s in data['senses'] if s['id'] == 'b9ea4618ccfd0c72dc1add06')
        self.assertEqual(sense['terms']['hu'][0], 'fotó')
        for code, lemma, plural in [('hu','fotó','fotók'), ('es','fotografía','fotografías'), ('en','photograph','photographs')]:
            self.assertEqual(sense['terms'][code][0], lemma)
            self.assertEqual(data['nounPlurals'][code][lemma], plural)

if __name__ == '__main__':
    unittest.main()
