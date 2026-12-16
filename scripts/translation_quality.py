"""Versioned, evidence-backed edge rejections and lookup defaults.
Records are engineering source checks, never claims of native-speaker approval.
"""
import json
def apply_reviews(db,root,strict_defaults=True):
 reviews=json.loads((root/'docs/translation-reviews.json').read_text(encoding='utf-8'))
 db.execute('CREATE TABLE IF NOT EXISTS sense_preferences(language TEXT,folded TEXT,sense_id TEXT,PRIMARY KEY(language,folded,sense_id)) WITHOUT ROWID')
 policy=json.loads((root/'docs/shared-dictionary-repairs.json').read_text(encoding='utf-8'))
 db.executemany('DELETE FROM terms WHERE sense_id=?', [(sid,) for sid in policy.get('excludedSenses',[])])
 for item in reviews['rejections']:
  db.execute('DELETE FROM terms WHERE language=? AND word=? AND sense_id IN (SELECT id FROM senses WHERE source_language=? AND source_word=? AND label=?)',(item['target_language'],item['target_word'],item['source_language'],item['source_word'],item['sense']))
 for item in reviews.get('context_required',[]):
  db.execute('DELETE FROM terms WHERE language!=? AND sense_id IN (SELECT id FROM senses WHERE source_language=? AND source_word=?)',(item['source_language'],item['source_language'],item['source_word']))
 for item in reviews['defaults']:
  ids=db.execute('SELECT id FROM senses WHERE source_language=? AND source_word=? AND label=?',(item['source_language'],item['source_word'],item['sense'])).fetchall()
  if not ids and not strict_defaults:continue
  if len(ids)!=1:raise ValueError('Review default must identify exactly one sense: '+item['word'])
  for sid, in ids:db.execute('INSERT OR REPLACE INTO sense_preferences VALUES(?,?,?)',(item['language'],item['word'].casefold(),sid))
 db.commit()
 return reviews
