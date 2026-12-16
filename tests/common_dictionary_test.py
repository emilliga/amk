"""Validate the exact shipped Android expansion and attested sense boundaries."""
import gzip,hashlib,json,sqlite3,tempfile,unittest
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
class CommonDictionaryTests(unittest.TestCase):
 @classmethod
 def setUpClass(cls):
  cls.info=json.loads((ROOT/'assets/common-dictionary.json').read_text());cls.temp=tempfile.TemporaryDirectory();path=Path(cls.temp.name)/'common.sqlite'
  packed=(ROOT/'assets/common-dictionary.amkdict').read_bytes();assert len(packed)==cls.info['compressed_bytes'] and hashlib.sha256(packed).hexdigest()==cls.info['compressed_sha256']
  raw=gzip.decompress(packed);assert len(raw)==cls.info['database_bytes'] and hashlib.sha256(raw).hexdigest()==cls.info['database_sha256'];path.write_bytes(raw);cls.db=sqlite3.connect(path)
  cls.db.execute('CREATE INDEX test_term_word ON terms(language,word)');cls.db.execute('CREATE INDEX test_term_sense ON terms(sense_id,language)')
 @classmethod
 def tearDownClass(cls):cls.db.close();cls.temp.cleanup()
 def test_integrity_and_all_languages(self):
  self.assertEqual(self.db.execute('PRAGMA integrity_check').fetchone()[0],'ok');self.assertEqual(set(self.info['vocabulary']),{'es','en','de','fr','it','hu','pt','tr'})
  self.assertGreater(self.info['senses'],50000)
  for code,count in self.info['vocabulary'].items():self.assertGreater(count,20000,code)
  self.assertFalse(self.db.execute('SELECT 1 FROM terms t LEFT JOIN senses s ON s.id=t.sense_id WHERE s.id IS NULL LIMIT 1').fetchone())
 def test_contigo_is_complete_and_informal(self):
  sid='amk:with-you-informal-singular';terms=dict(self.db.execute('SELECT language,word FROM terms WHERE sense_id=?',(sid,)))
  self.assertEqual(len(terms),8);self.assertEqual(terms['es'],'contigo');self.assertEqual(terms['en'],'with you');self.assertEqual(terms['de'],'mit dir');self.assertNotIn('mit Ihnen',terms.values())
 def test_mejor_retains_three_distinct_meanings(self):
  senses=dict(self.db.execute('SELECT s.source_word,s.id FROM senses s JOIN terms t ON t.sense_id=s.id WHERE t.language=? AND t.word=?',('es','mejor')))
  self.assertIn('instead',senses);self.assertIn('better',senses);self.assertIn('best',senses);self.assertEqual(len(set(senses.values())),3)
 def test_reviewed_bad_hola_edge_stays_removed(self):
  self.assertFalse(self.db.execute("SELECT 1 FROM terms t JOIN senses s ON s.id=t.sense_id WHERE t.language='es' AND t.word='Hola' AND s.source_word='Coptic'").fetchone())
 def test_maybe_idiom_is_separate(self):
  self.assertEqual(self.db.execute("SELECT word FROM terms WHERE sense_id=? AND language=?",("amk:maybe-expression","en")).fetchone()[0],"maybe")
  self.assertFalse(self.db.execute("SELECT 1 FROM terms WHERE sense_id=? AND language=? AND word=?",("9fe9776b72bfc2e236fa4efb","es","a lo mejor")).fetchone())
 def test_preference_forms_have_eight_language_equivalents(self):
  for word in ['encanta','encantan','gusta','gustan','interesa','interesan','fascina','fascinan','me encanta','me encantan','me gusta','me gustan']:
   sid='amk:es-'+word.replace(' ','-');terms=dict(self.db.execute('SELECT language,word FROM terms WHERE sense_id=?',(sid,)))
   self.assertEqual(set(terms),{'en','es','de','fr','it','hu','pt','tr'},word)
   self.assertEqual(self.db.execute('SELECT sense_id FROM sense_preferences WHERE language=? AND folded=?',('es',word)).fetchone()[0],sid)
  self.assertEqual(self.db.execute('SELECT word FROM terms WHERE sense_id=? AND language=?',('amk:es-me-encanta','en')).fetchone()[0],'I love it')
  self.assertEqual(self.db.execute('SELECT lemma FROM inflections WHERE language=? AND word=? AND lemma=?',('es','encanta','encantar')).fetchone()[0],'encantar')
 def test_comparative_target_is_besser(self):
  self.assertIn(('besser',),self.db.execute('SELECT word FROM terms WHERE sense_id=? AND language=?',('b811b22017424dcb4bf97775','de')).fetchall())
if __name__=='__main__':unittest.main()
