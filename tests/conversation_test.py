"""Source membership, default data and privacy checks for the conversational overlay."""
import gzip,json,pathlib,shutil,sqlite3,tempfile,unittest
root=pathlib.Path(__file__).resolve().parents[1]
class ConversationTests(unittest.TestCase):
 @classmethod
 def setUpClass(cls):
  # A fresh clone has packaged assets, not the importer's disposable build database.
  cache=root/'build/data-tests';cache.mkdir(parents=True,exist_ok=True)
  cls.temporary=tempfile.TemporaryDirectory(prefix='amk-conversation-',dir=cache)
  folder=pathlib.Path(cls.temporary.name)
  packed=folder/'lexicon.gz';database=folder/'lexicon.sqlite'
  pack=json.loads((root/'assets/lexicon-parts.json').read_text())
  with packed.open('wb') as out:
   for name in pack['parts']:
    with (root/'assets'/name).open('rb') as source:shutil.copyfileobj(source,out)
  with gzip.open(packed,'rb') as source,database.open('wb') as out:shutil.copyfileobj(source,out)
  packed.unlink()
  cls.db=sqlite3.connect(database.as_uri()+'?mode=ro',uri=True)
  cls.core=json.loads((root/'assets/conversation-core.json').read_text(encoding='utf-8'))
 @classmethod
 def tearDownClass(cls):
  cls.db.close();cls.temporary.cleanup()
 def test_no_invented_equivalents_or_approvals(self):
  for s in self.core['senses']:
   self.assertFalse(s['native_speaker_approved']);self.assertTrue(s['evidence'])
   self.assertEqual(self.db.execute('SELECT pos FROM senses WHERE id=?',(s['id'],)).fetchone()[0],s['pos'])
   for code,terms in s['terms'].items():
    for word in terms:self.assertTrue(self.db.execute('SELECT 1 FROM terms WHERE sense_id=? AND language=? AND word=?',(s['id'],code,word)).fetchone(),(s['concept'],code,word))
 def test_daily_defaults_and_missing_languages(self):
  senses={s['concept']:s for s in self.core['senses']}
  self.assertEqual(senses['where']['terms']['hu'][0],'hol');self.assertEqual(senses['where']['terms']['tr'][0],'nerede')
  self.assertEqual(senses['goodbye']['terms']['hu'][0],'viszlát')
  self.assertEqual(senses['quite']['terms']['de'][0],'ziemlich');self.assertEqual(senses['quite']['terms']['es'][0],'bastante')
  self.assertNotEqual(senses['quite']['id'],senses['enough']['id'])
  for word in ['thank you','see you later',"you're welcome",'how much']:self.assertIn(word,senses)
 def test_labels(self):
  self.assertEqual(self.core['labels']['hola'],['es']);self.assertEqual(self.core['labels']['amigo'],['es','pt'])
 def test_export_has_no_surrounding_context_fields(self):
  source=(root/'src/com/emili/adaptivekeyboard/FeedbackActivity.java').read_text(encoding='utf-8')
  self.assertNotIn('getTextBeforeCursor',source);self.assertNotIn('getTextAfterCursor',source)
  self.assertNotIn('ACTION_SEND',source);self.assertIn('ACTION_CREATE_DOCUMENT',source)
if __name__=='__main__':unittest.main()
