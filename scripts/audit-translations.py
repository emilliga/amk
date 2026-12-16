"""Build native grammatical evidence and audit translation links, not semantic truth.

python scripts/audit-translations.py <external-snapshot-cache> [--apply]
--apply applies versioned reviewed rejections/defaults and repacks the working DB.
Never automatically reject a link just because grammar differs across languages.
"""
import collections,csv,gzip,hashlib,json,pathlib,sqlite3,sys,time,unicodedata
root=pathlib.Path(__file__).resolve().parents[1]
cache=pathlib.Path(sys.argv[1]);db=sqlite3.connect(root/'build/lexicon/dictionary.sqlite');start=time.perf_counter()
sys.path.insert(0,str(root/'scripts'))
from translation_quality import apply_reviews
def fold(s):return ''.join(c for c in unicodedata.normalize('NFD',s.lower()) if unicodedata.category(c)!='Mn').replace('ß','ss').replace('ı','i').replace('’',"'")
db.execute('CREATE TABLE IF NOT EXISTS native_pos(language TEXT,folded TEXT,pos TEXT,PRIMARY KEY(language,folded,pos)) WITHOUT ROWID')
sources=json.loads((root/'docs/lexicon-sources.json').read_text(encoding='utf-8'))
for source in sources:
 path=cache/source['file']
 with path.open('rb') as f:assert hashlib.file_digest(f,'sha256').hexdigest()==source['sha256']
 rows=[]
 with gzip.open(path,'rt',encoding='utf-8') as stream:
  for line in stream:
   entry=json.loads(line);head=entry.get('word','');pos=entry.get('pos','')
   if not head or len(head)>48 or not all(c.isalpha() or c in "'’-" for c in head):continue
   if pos not in {'noun','verb','adj','adv','name','pron','num','conj','prep','intj','particle','det','article','postp'}:continue
   if not any(not s.get('form_of') and not s.get('alt_of') and 'form-of' not in s.get('tags',[]) for s in entry.get('senses',[])):continue
   rows.append((source['code'],fold(head),pos))
   if len(rows)>=5000:db.executemany('INSERT OR IGNORE INTO native_pos VALUES(?,?,?)',rows);rows.clear()
 db.executemany('INSERT OR IGNORE INTO native_pos VALUES(?,?,?)',rows);db.commit();print('Native evidence: '+source['code'],flush=True)
if '--apply' in sys.argv:reviews=apply_reviews(db,root)
else:reviews=json.loads((root/'docs/translation-reviews.json').read_text(encoding='utf-8'))
total=db.execute('SELECT count(*) FROM terms').fetchone()[0]
supported=db.execute('SELECT count(*) FROM terms t JOIN senses s ON s.id=t.sense_id WHERE EXISTS(SELECT 1 FROM native_pos n WHERE n.language=t.language AND n.folded=t.folded AND n.pos=s.pos)').fetchone()[0]
query='''SELECT t.language,t.word,s.source_word,s.pos,s.label,s.id,min(v.rank) FROM terms t JOIN senses s ON s.id=t.sense_id JOIN vocabulary v ON v.language=t.language AND v.folded=t.folded WHERE v.rank<=5000 AND EXISTS(SELECT 1 FROM native_pos n WHERE n.language=t.language AND n.folded=t.folded) AND NOT EXISTS(SELECT 1 FROM native_pos n WHERE n.language=t.language AND n.folded=t.folded AND n.pos=s.pos) GROUP BY t.language,t.word,s.id ORDER BY min(v.rank),t.language,t.word'''
flags=db.execute(query).fetchall()
queue=root/'docs/translation-review-queue.csv'
with queue.open('w',encoding='utf-8',newline='') as f:
 writer=csv.writer(f);writer.writerow(['language','word','source_word','source_pos','sense_label','sense_id','frequency_rank','review_status','independent_evidence_url','reviewer','decision'])
 for row in flags[:2000]:writer.writerow([*row,'unreviewed','','',''])
coverage={}
for source in sources:
 code=source['code'];words=db.execute('SELECT DISTINCT folded FROM vocabulary WHERE language=? AND rank<=5000',(code,)).fetchall();translated=sum(bool(db.execute('SELECT 1 FROM terms WHERE language=? AND folded=? LIMIT 1',(code,w)).fetchone()) for w, in words);coverage[code]={'frequent_spellings':len(words),'have_any_translation_link':translated,'semantically_validated_count':'not established'}
summary={'date':'2026-10-15','scope':'All packaged translation term links scanned for native grammatical support; frequent mismatches queued. This is not semantic validation.','term_links_scanned':total,'links_with_native_pos_support':supported,'common_word_pos_mismatch_flags':len(flags),'queue_rows_exported':min(2000,len(flags)),'flags_by_language':dict(collections.Counter(r[0] for r in flags)),'known_rejected_edges':len(reviews['rejections']),'source_checked_default_lookups':len(reviews['defaults']),'native_speaker_approvals':0,'common_word_translation_coverage':coverage,'elapsed_seconds':round(time.perf_counter()-start,1),'caution':'Supported grammar is not proof of meaning. Missing grammar or mismatched POS can be legitimate. No audit flag was automatically removed.'}
(root/'docs/translation-audit.json').write_text(json.dumps(summary,ensure_ascii=False,indent=2)+'\n',encoding='utf-8');print(json.dumps(summary),flush=True)
if '--apply' in sys.argv:
 manifest=json.loads((root/'docs/lexicon-manifest.json').read_text(encoding='utf-8'));manifest['schema_version']=7;manifest['translation_terms']=dict(db.execute('SELECT language,count(*) FROM terms GROUP BY language'));manifest['quality_review_sha256']=hashlib.sha256((root/'docs/translation-reviews.json').read_bytes()).hexdigest();manifest['native_pos_records']=db.execute('SELECT count(*) FROM native_pos').fetchone()[0]
 db.execute('INSERT OR REPLACE INTO metadata VALUES(?,?)',('manifest',json.dumps(manifest,ensure_ascii=False)));db.commit();db.close()
 from lexicon_pack import package
 package(root,root/'build/lexicon/dictionary.sqlite',manifest)
else:db.close()
