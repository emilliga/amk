"""Semantic importer regressions using real attributed snapshot records."""
import json,pathlib,sys,unittest
root=pathlib.Path(__file__).resolve().parents[1];sys.path.insert(0,str(root/'scripts'))
from lexicon_model import translation_groups
fixtures=[json.loads(line) for line in (root/'tests/fixtures/lexicon-senses.jsonl').read_text(encoding='utf-8').splitlines()]
class LexiconModelTests(unittest.TestCase):
 def groups(self,word):return [g for entry in fixtures if entry['word']==word for g in translation_groups(entry,'en')]
 def test_nested_roundabout(self):
  traffic=[g for g in self.groups('roundabout') if 'road junction' in g[1]]
  self.assertEqual(len(traffic),1);values=traffic[0][6]
  for code,word in [('fr','rond-point'),('de','Kreisverkehr'),('es','rotonda'),('it','rotatoria'),('hu','körforgalom'),('pt','rotunda')]:self.assertIn((code,word),[(v[0],v[1]) for v in values])
 def test_roundabout_senses_separate(self):
  groups=self.groups('roundabout');traffic=next(g for g in groups if 'road junction' in g[1]);indirect=next(g for g in groups if g[1]=='circuitous');play=next(g for g in groups if 'play apparatus' in g[1])
  self.assertEqual(len({traffic[0],indirect[0],play[0]}),3);self.assertNotIn('Karussell',[v[1] for v in traffic[6]])
 def test_bank_senses_separate(self):
  groups=self.groups('bank');money=next(g for g in groups if g[1]=='institution');river=next(g for g in groups if g[1]=='edge of river or lake')
  self.assertNotEqual(money[0],river[0]);self.assertIn('banque',[v[1] for v in money[6]]);self.assertNotIn('rive',[v[1] for v in money[6]]);self.assertIn('rive',[v[1] for v in river[6]])
 def test_light_weight_not_illumination(self):
  groups=self.groups('light');weight=next(g for g in groups if g[1]=='of low weight');self.assertIn('léger',[v[1] for v in weight[6]]);self.assertNotIn('lumière',[v[1] for v in weight[6]])
 def test_coffee_standard_before_dialect(self):
  group=next(g for g in self.groups('coffee') if g[1]=='beverage');german={v[1]:v for v in group[6] if v[0]=='de'}
  self.assertLess(german['Kaffee'][2],german['Kafää'][2]);self.assertIn('Bavarian',german['Kafää'][3])
 def test_coffee_beverage_before_beans(self):
  groups=self.groups('coffee');self.assertLess(next(g[5] for g in groups if g[1]=='beverage'),next(g[5] for g in groups if g[1]=='beans'))
 def test_unlabeled_translations_not_guessed(self):
  self.assertEqual(translation_groups({'word':'bank','pos':'noun','senses':[{'glosses':['money or river']}],'translations':[{'lang_code':'fr','word':'banque'}]},'en'),[])
 def test_distinct_etymologies_do_not_merge(self):
  entry={'word':'bank','pos':'noun','etymology_number':1,'translations':[{'lang_code':'fr','lang':'French','sense':'example','word':'banque'}]};a=translation_groups(entry,'en')[0][0];entry['etymology_number']=2;self.assertNotEqual(a,translation_groups(entry,'en')[0][0])
 def test_duplicate_nested_translation_kept_once(self):
  t={'lang_code':'fr','lang':'French','sense':'greeting','word':'bonjour'};g=translation_groups({'word':'hello','pos':'intj','translations':[t],'senses':[{'translations':[t]}]},'en');self.assertEqual(len(g[0][6]),1)
 def test_source_fixture_language_matrix(self):
  self.assertGreater(len(fixtures),30);self.assertGreater(sum(len(translation_groups(e,'en')) for e in fixtures),100)
if __name__=='__main__':unittest.main()
