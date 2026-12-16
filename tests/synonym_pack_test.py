"""scripts/build-synonym-pack.py: fold matches the packs' fold, groups give ranked synonyms, sources are pinned."""
import importlib.util
import json
import unittest
from collections import defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def load(name):
    spec = importlib.util.spec_from_file_location(name.replace('-', '_'), ROOT / 'scripts' / f'{name}.py')
    module = importlib.util.module_from_spec(spec); spec.loader.exec_module(module); return module


class SynonymPack(unittest.TestCase):
    def setUp(self):
        self.build = load('build-synonym-pack')

    def test_fold_matches_language_packs(self):
        packs = load('build-language-packs')
        for word in ['Árbol', 'Straße', 'ÇOK', 'κόσμος', 'مدرسة', 'ёлка', '日本', 'ภาษา']:
            self.assertEqual(self.build.fold(word), packs.fold(word), word)

    def test_groups_rank_shared_senses_and_skip_phrases(self):
        scores = defaultdict(lambda: defaultdict(int))
        self.build.add_groups(scores, 'es', {'a': ['casa', 'hogar', 'domicilio'], 'b': ['casa', 'hogar'], 'c': ['casa rural', 'quinta', 'casa de campo']})
        self.assertEqual(scores[('es', 'casa')], {'hogar': 2, 'domicilio': 1})
        self.assertNotIn(('es', 'casa rural'), scores)
        self.assertEqual(scores[('es', 'quinta')], {'casa rural': 1})

    def test_clean(self):
        self.assertEqual(self.build.clean('Auto (ugs.)'), 'Auto')
        self.assertEqual(self.build.clean('make_up'), 'make up')

    def test_every_source_is_pinned_and_commercial(self):
        manifest = json.loads((ROOT / 'docs/synonym-sources.json').read_text(encoding='utf-8'))
        for item in [manifest['base']] + manifest['wordnets'] + manifest['thesauri'] + [manifest['omw_index']]:
            self.assertRegex(item['sha256'], '^[0-9a-f]{64}$', item['file'])
        for item in manifest['wordnets'] + manifest['thesauri']:
            self.assertNotRegex(item['license'], r'(?i)\bNC\b|non-?commercial|\bND\b', item['source'])
        self.assertTrue((ROOT / 'assets/licenses/SYNONYM-SOURCES.txt').exists())


if __name__ == '__main__':
    unittest.main()
