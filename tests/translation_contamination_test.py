import importlib.util,json,pathlib,sqlite3,sys,unittest
ROOT=pathlib.Path(__file__).resolve().parents[1];sys.path.insert(0,str(ROOT/'scripts'))
spec=importlib.util.spec_from_file_location('audit',ROOT/'scripts/audit-translation-contamination.py');audit=importlib.util.module_from_spec(spec);spec.loader.exec_module(audit)
from lexicon_model import translation_groups

class ContaminationTests(unittest.TestCase):
 def test_copied_examples_and_grammar_notes_are_flagged(self):
  db=sqlite3.connect(':memory:');db.executescript('CREATE TABLE senses(id TEXT,source_language TEXT,source_word TEXT,label TEXT);CREATE TABLE terms(sense_id TEXT,language TEXT,word TEXT);')
  db.execute('INSERT INTO senses VALUES(?,?,?,?)',('bad','en','would','habitual action'))
  for code in ['es','de','hu']:db.execute('INSERT INTO terms VALUES(?,?,?)',('bad',code,'In the winters'))
  db.execute('INSERT INTO terms VALUES(?,?,?)',('bad','es','conditional tense'))
  flags=audit.scan(db)
  self.assertTrue(any(f['target_word']=='In the winters' and f['reason']=='copied_phrase_across_languages' for f in flags))
  self.assertTrue(any(f['reason']=='grammar_instruction_as_word' for f in flags))
  self.assertTrue(all(f['status']=='needs_source_review' for f in flags))
  self.assertEqual(db.execute('SELECT count(*) FROM terms').fetchone()[0],4) # audit never mutates data
 def test_direct_pairs_are_audited_without_mutation(self):
  db=sqlite3.connect(':memory:')
  db.execute('CREATE TABLE direct_translations(src_lang,src_folded,src_word,tgt_lang,tgt_word,sense_id,sense_label,pos,rank,source,confidence)')
  db.executemany('INSERT INTO direct_translations VALUES(?,?,?,?,?,?,?,?,?,?,?)',[
   ('en','will','will','es','future tense','d','','verb',0,'enwikt',0.8),
   ('es','mono','mono','de','Affe','d','','noun',0,'xwikt',0.8),
   ('de','Haus','Haus','en','Go to the house now please.','d','','noun',1,'xwikt',0.8)])
  reasons={(f['target_word'],f['reason']) for f in audit.scan_direct(db)}
  self.assertIn(('future tense','grammar_instruction_as_word'),reasons)
  self.assertIn(('Go to the house now please.','sentence_punctuation'),reasons)
  self.assertNotIn('Affe',{w for w,_ in reasons})
  self.assertEqual(db.execute('SELECT count(*) FROM direct_translations').fetchone()[0],3)
  self.assertEqual(audit.scan_direct(sqlite3.connect(':memory:')),[]) # v1 database without the table
 def test_reviewed_grammar_rejected_but_genuine_will_sense_retained(self):
  entry={'word':'will','pos':'verb','translations':[
   {'lang_code':'de','sense':'indicating future action','word':'present tense form is often used'},
   {'lang_code':'de','sense':'indicating future action','word':'werden'}]}
  values=[value[1] for group in translation_groups(entry,'en') for value in group[6]]
  self.assertEqual(values,['werden'])
 def test_same_phrase_in_different_languages_is_not_blindly_removed(self):
  entry={'word':'prior','pos':'adj','translations':[{'lang_code':code,'sense':'before evidence','word':'a priori'} for code in ['de','fr','it']]}
  self.assertEqual(len(translation_groups(entry,'en')[0][6]),3)
 def test_reviewed_edges_have_evidence(self):
  reviews=json.loads((ROOT/'docs/translation-reviews.json').read_text(encoding='utf-8'))
  for record in reviews['rejections']+reviews['context_required']:
   self.assertEqual(record['status'],'source_checked');self.assertTrue(record['evidence'])
if __name__=='__main__':unittest.main()
