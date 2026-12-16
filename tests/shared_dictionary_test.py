"""Semantic regressions for the one offline dictionary shipped on both platforms."""
import json
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
LANGUAGES = {'en', 'es', 'de', 'fr', 'it', 'hu', 'pt', 'tr'}


class SharedDictionaryTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.bundle = json.loads((ROOT / 'assets/bundled-dictionary.json').read_text(encoding='utf-8'))
        cls.senses = {s['id']: s for s in cls.bundle['senses']}

    def test_common_coverage_and_identity(self):
        self.assertGreater(len(self.senses), 4000)
        self.assertEqual(len(self.senses), len(self.bundle['senses']))
        self.assertEqual(set(self.bundle['packs']), LANGUAGES)
        self.assertTrue({'noun', 'verb', 'adj', 'adv', 'prep'} <= {s['pos'] for s in self.senses.values()})
        # The bundle ships with the app, so it must come from the packs the app's catalog installs.
        catalog = json.loads((ROOT / 'assets/language-packs.json').read_text(encoding='utf-8'))['packs']
        for code, digest in self.bundle['packs'].items():
            self.assertEqual(digest, catalog[code]['database_sha256'])

    def test_up_uses_direction_in_all_eight_languages(self):
        sense = self.senses[self.bundle['defaults']['en:up']]
        self.assertEqual(sense['pos'], 'adv')
        self.assertEqual(set(sense['terms']), LANGUAGES)
        for code, word in {'en': 'up', 'es': 'arriba', 'hu': 'fel', 'tr': 'yukarı'}.items():
            self.assertIn(word, sense['terms'][code])

    def test_simplified_and_literal_immerse(self):
        sense = self.senses['121598b66f8520672fd16e88']
        self.assertEqual(set(sense['terms']), LANGUAGES)
        self.assertIn('egyszerűsített', sense['terms']['hu'])
        self.assertIn('basitleştirilmiş', sense['terms']['tr'])
        literal = self.senses['0da07b634d03f075d610802e']
        figurative = self.senses['5fd93300a10046c0591c81a2']
        self.assertIn('merít', literal['terms']['hu'])
        self.assertIn('batırmak', literal['terms']['tr'])
        self.assertNotIn('batırmak', figurative['terms'].get('tr', []))
        self.assertFalse(any('imerse' in s['terms'].get('en', []) for s in self.senses.values()))

    def test_enchilada_is_spanish_first_and_french_remains_valid(self):
        self.assertEqual(self.bundle['languagePreferences']['enchilada'][0], 'es')
        dish = self.senses[self.bundle['defaults']['es:enchilada']]
        self.assertEqual(dish['definition'], 'Mexican dish')
        self.assertEqual(dish['terms']['es'][0], 'enchilada')
        self.assertIn('enchilada', dish['terms']['fr'])

    def test_repairs_have_evidence_and_keep_original_sense_ids(self):
        repairs = json.loads((ROOT / 'docs/shared-dictionary-repairs.json').read_text(encoding='utf-8'))
        for repair in repairs['senses']:
            self.assertTrue(repair['evidence'])
            sense = self.senses[repair['id']]
            self.assertEqual(sense['definition'], repair['definition'])
            for code, words in repair['terms'].items():
                self.assertTrue(set(words) <= set(sense['terms'][code]))

    def test_animal_and_colour_defaults_exclude_reviewed_discriminatory_senses(self):
        blocked = self.bundle['excludedSenses']
        self.assertEqual(len(blocked), 4)
        self.assertTrue(set(blocked).isdisjoint(self.senses))
        defaults = self.bundle['defaults']
        monkey = self.senses[defaults['es:mono']]
        self.assertEqual(defaults['es:mona'], monkey['id'])
        self.assertIn('mona', monkey['terms']['es'])
        for code, word in {'en': 'monkey', 'es': 'mono', 'de': 'Affe', 'fr': 'singe',
                           'it': 'scimmia', 'hu': 'majom', 'pt': 'macaco', 'tr': 'maymun'}.items():
            self.assertEqual(monkey['terms'][code][0], word)
        self.assertEqual(defaults['pt:macaco'], monkey['id'])
        self.assertIn('gorilla', self.senses[defaults['es:gorila']]['terms']['en'])
        for lookup in ('es:negro', 'pt:preto'):
            self.assertIn('black', self.senses[defaults[lookup]]['terms']['en'])


if __name__ == '__main__':
    unittest.main()
