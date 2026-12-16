"""language-packs-v8 helpers: Devanagari spellings, romanization keys, JMdict ranks and edges, Japanese glosses."""
import gzip, io, pathlib, sys, tempfile, unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
import direct_edges as de
import etymology_enrichment as ee
import v8_languages as v8

JMDICT = '''<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE JMdict [
<!ENTITY n "noun (common) (futsuumeishi)">
<!ENTITY v1 "Ichidan verb">
<!ENTITY derog "derogatory">
<!ENTITY uk "word usually written using kana alone">
<!ENTITY arch "archaic">
]>
<JMdict>
<entry><ent_seq>1</ent_seq><k_ele><keb>犬</keb><ke_pri>ichi1</ke_pri><ke_pri>nf04</ke_pri></k_ele>
<r_ele><reb>いぬ</reb><re_pri>ichi1</re_pri></r_ele>
<sense><pos>&n;</pos><gloss>dog</gloss><gloss xml:lang="ger">Hund</gloss><gloss xml:lang="fre">chien</gloss></sense>
<sense><gloss>(fig.) spy</gloss></sense>
<sense><pos>&n;</pos><misc>&derog;</misc><gloss>cur (insult)</gloss></sense>
<sense><misc>&arch;</misc><gloss>hound of old</gloss></sense></entry>
<entry><ent_seq>2</ent_seq><k_ele><keb>食べる</keb></k_ele><r_ele><reb>たべる</reb></r_ele>
<sense><pos>&v1;</pos><misc>&uk;</misc><gloss>to eat</gloss><gloss xml:lang="spa">comer</gloss></sense></entry>
</JMdict>'''


class Devanagari(unittest.TestCase):
    def test_spellings(self):
        self.assertEqual(v8.spelling_variants('ज़रूर'), ['जरूर'])            # nukta dropped
        self.assertEqual(v8.spelling_variants('हँसना'), ['हंसना'])          # chandrabindu -> anusvara
        self.assertEqual(v8.spelling_variants('हिन्दी'), ['हिंदी'])          # nasal + virama -> anusvara
        self.assertEqual(v8.spelling_variants('हिंदी'), ['हिन्दी'])          # and back
        self.assertEqual(v8.spelling_variants('सम्बन्ध'), ['संबंध'])
        self.assertEqual(v8.spelling_variants('भवत्'), [])                 # final virama kept
        self.assertEqual(v8.spelling_variants('दुःख'), [])                 # visarga kept
        self.assertEqual(v8.spelling_variants('dog'), [])

    def test_romanization(self):
        self.assertEqual(v8.common_romanization('viśva'), 'vishva')
        self.assertEqual(v8.common_romanization('kṛṣṇa'), 'krishna')
        self.assertEqual(de.fold(v8.common_romanization('acchā')), 'achchha')
        self.assertEqual(v8.common_romanization('namaste'), 'namaste')

    def test_fold_keeps_devanagari_signs(self):
        # The apps' fold version 2 drops marks only after Latin and Greek letters.
        self.assertEqual(de.fold('हिंदी'), 'हिंदी'); self.assertNotEqual(de.fold('ज़रूर'), de.fold('जरूर'))


class Japanese(unittest.TestCase):
    def entries(self):
        with tempfile.TemporaryDirectory() as folder:
            path = pathlib.Path(folder) / 'JMdict.gz'
            with gzip.open(path, 'wb') as out: out.write(JMDICT.encode('utf-8'))
            return list(v8.jmdict_entries(path))

    def test_ranks(self):
        self.assertEqual(v8.jmdict_rank(['nf01']), 250)
        self.assertEqual(v8.jmdict_rank(['ichi1', 'nf04']), 1750)
        self.assertEqual(v8.jmdict_rank(['news2']), 40000)
        self.assertIsNone(v8.jmdict_rank([]))

    def test_entries_and_edges(self):
        dog, eat = self.entries()
        self.assertEqual(dog[1], [('犬', ['ichi1', 'nf04'])])
        edges = [(e[1], e[2], e[3], e[4]) for e in v8.jmdict_edges(dog, de.gloss_terms, de.LANGS)]
        self.assertIn(('犬', 'en', 'dog', 'noun'), edges); self.assertIn(('犬', 'de', 'Hund', 'noun'), edges)
        self.assertIn(('犬', 'fr', 'chien', 'noun'), edges)
        self.assertIn(('犬', 'en', 'spy', 'noun'), edges)                 # pos carries over to the next sense
        self.assertNotIn('cur', [e[2] for e in edges])                  # derogatory sense: no edge
        self.assertNotIn('hound of old', [e[2] for e in edges])         # archaic sense: no edge
        heads = {(e[1], e[3]) for e in v8.jmdict_edges(eat, de.gloss_terms, de.LANGS)}
        self.assertEqual(heads, {('食べる', 'eat'), ('たべる', 'eat'), ('食べる', 'comer'), ('たべる', 'comer')})  # usually kana

    def test_japanese_gloss_terms(self):
        self.assertEqual(de.gloss_terms('犬、イヌ', 'ja'), ['犬', 'イヌ'])
        self.assertEqual(de.gloss_terms('（動物）犬', 'ja'), ['犬'])
        self.assertEqual(de.gloss_terms('愛する', 'ja'), ['愛する'])
        self.assertEqual(de.gloss_terms('ネコ科の動物の一種', 'ja'), [])
        self.assertEqual(de.gloss_terms('走ること', 'ja'), [])

    def test_kana_search_vectors(self):
        import json
        data = json.loads((ROOT / 'docs/fold-vectors.json').read_text(encoding='utf-8'))
        self.assertGreaterEqual(len(data['kana_search']), 10)
        for vector in data['kana_search']:
            self.assertEqual(v8.kana_search(vector['input']), vector['search'], vector['input'])
        self.assertTrue(v8.is_kana('コーヒー')); self.assertFalse(v8.is_kana('kanji')); self.assertFalse(v8.is_kana('漢字'))
        self.assertEqual(data['fold_version'], 3)  # the kana key is separate from the word fold (v3 added Arabic, 13 Dec 2026)

    def test_source_codes(self):
        self.assertEqual(de.SOURCE_CODES['jmdict'], 'J'); self.assertEqual(de.FAMILY['jmdict-rev'], 'jmdict')
        self.assertIn('ja', de.LANGS); self.assertIn('hi', de.LANGS); self.assertIn('sa', de.LANGS)


class Origins(unittest.TestCase):
    def test_japanese_stub_notice_and_cap(self):
        entry = {'etymology_texts': ['英語 inverter からの借用語\nこのページはスタブ（書きかけ）です。協力者を求めています。']}
        self.assertEqual(ee.entry_texts(entry, None, lambda text, pattern: text), '英語 inverter からの借用語')
        self.assertTrue(ee.boilerplate('【白文】'))
        text = 'あ' * 700 + '。' + 'い' * 900
        self.assertEqual(ee.cap(text), 'あ' * 700 + '。 …')

    def test_japanese_name_kinds(self):
        self.assertEqual(ee.name_kind({'categories': ['日本語_ヨーロッパの国名'], 'senses': []}), 'country')
        self.assertEqual(ee.name_kind({'categories': ['日本語 都市名'], 'senses': []}), 'city')
        self.assertEqual(ee.name_kind({'categories': ['日本の旧国名'], 'senses': []}), 'place')
        self.assertEqual(ee.name_kind({'categories': ['日本語_姓'], 'senses': []}), 'surname')


if __name__ == '__main__':
    unittest.main()
