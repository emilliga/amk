"""Export source-derived equivalents and every vocabulary form for human review.
Usage: python scripts/export-vocabulary-review.py <output-directory>
The ZIP is exhaustive for packaged senses/vocabulary/inflections, not verified semantics.
The JSON is an intermediate for the bounded 3,000-meaning review workbook.
"""
import csv,io,json,pathlib,sqlite3,sys,zipfile,collections,urllib.parse
root=pathlib.Path(__file__).resolve().parents[1];out=pathlib.Path(sys.argv[1]);out.mkdir(parents=True,exist_ok=True)
db=sqlite3.connect((root/'build/lexicon/dictionary.sqlite').as_uri()+'?mode=ro',uri=True)
codes=['en','es','de','fr','it','hu','pt','tr']
core={s['id']:s for s in json.loads((root/'assets/conversation-core.json').read_text(encoding='utf-8'))['senses']}
ranks={(c,w):r for c,w,r in db.execute('SELECT language,word,rank FROM vocabulary')}
priorities={}
groups=collections.defaultdict(lambda:collections.defaultdict(list));links=collections.defaultdict(list)
for sid,code,word,priority in db.execute('SELECT sense_id,language,word,priority FROM terms ORDER BY sense_id,language,priority,word'):
 groups[sid][code].append(word);links[code,word].append(sid);priorities[sid,code,word]=priority
rows=[]
for sid,label,pos,source_language,source_word in db.execute('SELECT id,label,pos,source_language,source_word FROM senses'):
 words={};frequency={};status={}
 for code in codes:
  terms=groups[sid][code]
  terms.sort(key=lambda w:(priorities[sid,code,w],ranks.get((code,w),2000000000),len(w),w))
  if sid in core and core[sid]['terms'][code]:
   preferred=core[sid]['terms'][code][0]
   if preferred in terms:terms.remove(preferred);terms.insert(0,preferred)
  words[code]=terms
  frequency[code]=ranks.get((code,terms[0])) if terms else None
  status[code]='source_checked' if sid in core and terms else 'source_derived' if terms else 'missing'
 rows.append(dict(id=sid,meaning=core.get(sid,{}).get('title',label),pos=pos,words=words,ranks=frequency,status=status,source='https://en.wiktionary.org/wiki/'+urllib.parse.quote(source_word.replace(' ','_')),example=core.get(sid,{}).get('example','')))
rows.sort(key=lambda r:(r['ranks']['en'] if r['ranks']['en'] is not None else 2000000000,r['id']))
def safe(x):
 if x is None:return ''
 if isinstance(x,str) and x.startswith(('=','+','-','@')):return "'"+x
 return x
with zipfile.ZipFile(out/'AMK-full-vocabulary-review.zip','w',zipfile.ZIP_DEFLATED,compresslevel=6) as z:
 def csvfile(name,header,data):
  with z.open(name,'w') as raw:
   with io.TextIOWrapper(raw,encoding='utf-8-sig',newline='') as stream:
    writer=csv.writer(stream);writer.writerow(header)
    for row in data:writer.writerow([safe(x) for x in row])
 header=['sense_id','meaning','part_of_speech']+codes+[c+'_rank' for c in codes]+[c+'_status' for c in codes]+[c+'_alternatives' for c in codes]+['source','native_speaker_approvals']
 csvfile('translation-senses.csv',header,([r['id'],r['meaning'],r['pos']]+[r['words'][c][0] if r['words'][c] else '' for c in codes]+[r['ranks'][c] for c in codes]+[r['status'][c] for c in codes]+[' | '.join(r['words'][c][1:]) for c in codes]+[r['source'],0] for r in rows))
 for code in codes:
  csvfile('vocabulary-'+code+'.csv',['language','word','frequency_rank','sense_ids','status'],([code,word,rank,' | '.join(links.get((code,word),[])),'frequency_source_only' if not links.get((code,word)) else 'source_derived'] for word,rank in db.execute('SELECT word,rank FROM vocabulary WHERE language=? ORDER BY rank,word',(code,))))
 csvfile('sourced-inflections.csv',['language','word','lemma','gender','number','pos','status'],([*r,'source_derived'] for r in db.execute('SELECT language,word,lemma,gender,number,pos FROM inflections ORDER BY language,word')))
 for notice in (root/'assets/licenses').iterdir():
  if notice.is_file():z.write(notice,'licenses/'+notice.name)
 for name in ['lexicon-sources.json','lexicon-manifest.json']:
  z.write(root/'docs'/name,'sources/'+name)
 z.writestr('READ-ME.txt','One row per imported meaning in translation-senses.csv. Eight equivalent columns and separate per-language ranks/statuses. Sort the entire table by the chosen language rank; never sort a single column in isolation. Lower rank means more frequent in the pinned subtitle corpus, not semantic quality or universal conversational frequency. Blank = no equivalent in this source sense. Alternatives retain source spellings. Source checked means engineering compared a source entry; no native-speaker approvals exist. Each vocabulary file includes ALL packaged word forms for that language, including forms without a translation link. Inflections are separate. No automatic English pivot joins or fabricated equivalents. The app uses the same frequency ranks for matching suggestions, with context/exact/accent adjustments. Human decisions must be recorded per equivalent with reviewer and independent evidence; worksheet edits do not automatically change the app. Dataset '+json.loads((root/'assets/lexicon-parts.json').read_text())['dataset_id'])
sample=rows[:3000]
for r in rows:
 if r['id'] in core and all(s['id']!=r['id'] for s in sample):sample.append(r)
sample.sort(key=lambda r:(r['ranks']['en'] if r['ranks']['en'] is not None else 2000000000,r['id']))
(out/'review-data.json').write_text(json.dumps(sample,ensure_ascii=False),encoding='utf-8')
summary={'senses':len(rows),'vocabulary_forms':sum(1 for _ in ranks),'sourced_inflections':db.execute('SELECT count(*) FROM inflections').fetchone()[0],'workbook_rows':len(sample),'source_checked_defaults':len(core),'native_speaker_approvals':0}
(out/'review-summary.json').write_text(json.dumps(summary,indent=2)+'\n',encoding='utf-8');print(json.dumps(summary))
