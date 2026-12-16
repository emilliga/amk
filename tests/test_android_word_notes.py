import json, pathlib, unittest
ROOT=pathlib.Path(__file__).resolve().parents[1]
class WordNotesTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.data=json.loads((ROOT/'assets/android-word-notes.json').read_text(encoding='utf8'))
    def test_all_enabled_languages_have_sourced_notes(self):
        sources=json.loads((ROOT/'docs/lexicon-sources.json').read_text(encoding='utf8'))
        self.assertEqual(set(self.data['words']),{x['code'] for x in sources})
        for source in sources:
            code=source['code'];self.assertEqual(self.data['sources'][code],source['sha256'])
            self.assertGreater(len(self.data['words'][code]),1000)
            for entries in self.data['words'][code].values():
                self.assertTrue(entries)
                self.assertTrue(all(e['definition'] and e['word'] for e in entries))
    def test_reported_conjugations_keep_grammar_and_ambiguity(self):
        es=self.data['words']['es']
        self.assertEqual({tuple(e['lemmas']) for e in es['fuimos']},{('ir',),('ser',)})
        for e in es['fuimos']:
            self.assertTrue({'first-person','plural','preterite'}.issubset(e['tags']))
        self.assertEqual(es['estamos'][0]['lemmas'],['estar'])
    def test_german_op_has_distinct_definitions(self):
        notes=self.data['words']['de']['op']
        self.assertTrue(all(e['word']=='OP' for e in notes))
        self.assertIn('short for Operation',{e['definition'] for e in notes})
        self.assertIn('short for Operationssaal',{e['definition'] for e in notes})
if __name__=='__main__': unittest.main()
