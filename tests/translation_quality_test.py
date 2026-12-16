import pathlib,sqlite3,sys,unittest,json
root=pathlib.Path(__file__).resolve().parents[1];sys.path.insert(0,str(root/'scripts'))
from translation_quality import apply_reviews
class TranslationQualityTests(unittest.TestCase):
 def setUp(self):
  self.db=sqlite3.connect(':memory:');self.db.executescript("CREATE TABLE senses(id TEXT,source_language TEXT,source_word TEXT,label TEXT);CREATE TABLE terms(sense_id TEXT,language TEXT,word TEXT);INSERT INTO senses VALUES('bad','en','Coptic','language'),('good','en','hello','greeting');INSERT INTO terms VALUES('bad','es','Hola'),('bad','es','copto'),('good','es','hola');")
 def test_only_bad_edge_is_removed(self):
  apply_reviews(self.db,root);self.assertEqual(self.db.execute('SELECT word FROM terms ORDER BY word').fetchall(),[('copto',),('hola',)])
 def test_default_is_sense_specific(self):
  apply_reviews(self.db,root);self.assertEqual(self.db.execute('SELECT * FROM sense_preferences').fetchall(),[('es','hola','good')])
 def test_idempotent(self):
  apply_reviews(self.db,root);apply_reviews(self.db,root);self.assertEqual(self.db.execute('SELECT count(*) FROM sense_preferences').fetchone()[0],1)
 def test_no_fabricated_native_approval(self):
  records=json.loads((root/'docs/translation-reviews.json').read_text(encoding='utf-8'));self.assertTrue(all(x['status']=='source_checked' and x['evidence'] for x in records['rejections']+records['defaults']))
 def test_would_source_contamination_is_not_reimported(self):
  from lexicon_model import translation_groups
  fixture=json.loads((root/'tests/fixtures/would-source-evidence.json').read_text(encoding='utf-8'))
  self.assertTrue(any(t.get('word')=='In the winters' for e in fixture['entries'] for t in e.get('translations',[])))
  for entry in fixture['entries']:self.assertEqual(translation_groups(entry,'en'),[])
 def test_old_database_is_repaired_without_deleting_vocabulary(self):
  self.db.executescript("INSERT INTO senses VALUES('would-bad','en','would','habitual action');INSERT INTO terms VALUES('would-bad','en','would'),('would-bad','es','In the winters'),('would-bad','hu','és halásztunk.');")
  apply_reviews(self.db,root)
  self.assertEqual(self.db.execute("SELECT language,word FROM terms WHERE sense_id='would-bad'").fetchall(),[('en','would')])
 def test_runtime_guard_matches_reviewed_policy(self):
  reviewed=json.loads((root/'docs/translation-reviews.json').read_text(encoding='utf-8'))
  core=json.loads((root/'assets/conversation-core.json').read_text(encoding='utf-8'))
  self.assertEqual({(code,word) for code,words in core['contextRequired'].items() for word in words},{(r['source_language'],r['source_word']) for r in reviewed['context_required']})
if __name__=='__main__':unittest.main()
