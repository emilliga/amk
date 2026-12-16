"""Build a sense-preserving, attributed offline lexicon from pinned Kaikki snapshots.
Usage: python scripts/build-lexicon.py <snapshot-cache> <frequency-source-cache>
No English-spelling joins: a translation group is one source entry + labeled sense.
"""
import collections,gzip,hashlib,json,pathlib,sqlite3,sys,unicodedata
from lexicon_model import translation_groups
root=pathlib.Path(__file__).resolve().parents[1];cache=pathlib.Path(sys.argv[1]);freq=pathlib.Path(sys.argv[2])
asset=root/'assets';work=root/'build/lexicon';work.mkdir(parents=True,exist_ok=True)
database=work/'dictionary.sqlite'
if database.exists():database.unlink()
db=sqlite3.connect(database);db.executescript('''
PRAGMA journal_mode=OFF;PRAGMA synchronous=OFF;PRAGMA temp_store=FILE;
CREATE TABLE vocabulary(language TEXT,word TEXT,folded TEXT,rank INTEGER,PRIMARY KEY(language,word)) WITHOUT ROWID;
CREATE TABLE senses(id TEXT PRIMARY KEY,label TEXT,pos TEXT,source_language TEXT,source_word TEXT,priority INTEGER) WITHOUT ROWID;
CREATE TABLE terms(sense_id TEXT,language TEXT,word TEXT,folded TEXT,priority INTEGER,notes TEXT NOT NULL DEFAULT '',PRIMARY KEY(sense_id,language,word)) WITHOUT ROWID;
CREATE TABLE etymologies(language TEXT,folded TEXT,word TEXT,text TEXT,source_word TEXT,PRIMARY KEY(language,folded,text)) WITHOUT ROWID;
CREATE TABLE capitalization(language TEXT,folded TEXT,word TEXT,common INTEGER,PRIMARY KEY(language,folded,word)) WITHOUT ROWID;
CREATE TABLE native_pos(language TEXT,folded TEXT,pos TEXT,PRIMARY KEY(language,folded,pos)) WITHOUT ROWID;
CREATE TABLE metadata(key TEXT PRIMARY KEY,value TEXT) WITHOUT ROWID;
''')
codes=['es','en','de','fr','it','hu','pt','tr']
def fold(s):return ''.join(c for c in unicodedata.normalize('NFD',s.lower()) if unicodedata.category(c)!='Mn').replace('ß','ss').replace('ı','i').replace('’',"'")
def word(s):return isinstance(s,str) and 0<len(s)<=48 and any(c.isalpha() for c in s) and all(c.isalpha() or c in "'’-" for c in s)
def term(s):return isinstance(s,str) and 0<len(s)<=80 and any(c.isalpha() for c in s) and not any(c in s for c in '\n\t[]{}')
for code in codes:
 rows=[]
 for rank,line in enumerate((freq/f'frequency-{code}-full.txt').read_text(encoding='utf-8').splitlines(),1):
  value=line.rsplit(' ',1)[0]
  if word(value):rows.append((code,value,fold(value),rank))
  if len(rows)==100000:break
 db.executemany('INSERT OR IGNORE INTO vocabulary VALUES(?,?,?,?)',rows)
db.commit()
sources=json.loads((root/'docs/lexicon-sources.json').read_text(encoding='utf-8'))
allowed={'noun','verb','adj','adv','name','pron','num','conj','prep','intj','particle','det','article','postp'}
# Store language-specific native casing, without inferring capitalization from a
# translation gloss. Both common and proper forms can coexist (may / May).
for source in sources:
 code=source['code'];path=cache/source['file']
 with path.open('rb') as f:assert hashlib.file_digest(f,'sha256').hexdigest()==source['sha256']
 vocabulary=[];caps=[];histories=[];groups=[];terms=[];n=0
 def flush():
  db.executemany('INSERT OR IGNORE INTO vocabulary VALUES(?,?,?,?)',vocabulary)
  db.executemany('INSERT OR IGNORE INTO capitalization VALUES(?,?,?,?)',caps)
  db.executemany('INSERT OR IGNORE INTO etymologies VALUES(?,?,?,?,?)',histories)
  db.executemany('INSERT OR IGNORE INTO senses VALUES(?,?,?,?,?,?)',groups)
  db.executemany('INSERT OR IGNORE INTO terms VALUES(?,?,?,?,?,?)',terms)
  vocabulary.clear();caps.clear();histories.clear();groups.clear();terms.clear()
 with gzip.open(path,'rt',encoding='utf-8') as f:
  for line in f:
   entry=json.loads(line);n+=1;head=entry.get('word','');pos=entry.get('pos','')
   senses=entry.get('senses',[])
   root_entry=pos in allowed and any(not s.get('form_of') and not s.get('alt_of') and 'form-of' not in s.get('tags',[]) for s in senses)
   if word(head) and root_entry:
    vocabulary.append((code,head,fold(head),200000+n))
    db.execute("INSERT OR IGNORE INTO native_pos VALUES(?,?,?)",(code,fold(head),pos))
    # A name or a natively capitalized German noun retains dictionary spelling.
    cap=head[0].isupper()
    caps.append((code,fold(head),head,0 if cap else 1))
    text=entry.get('etymology_text','').strip()
    if len(text)>=24:
     if len(text)>3000:text=text[:3000].rsplit(' ',1)[0]+'… [continued in source]'
     histories.append((code,fold(head),head,text,head))
   for sid,label,source_pos,source_code,source_word,priority,values in translation_groups(entry,code):
    groups.append((sid,label[:500],source_pos,source_code,source_word,priority))
    terms.append((sid,code,source_word,fold(source_word),0,''))
    for language,value,rank,notes in values:terms.append((sid,language,value,fold(value),rank,notes))
   if n%5000==0:flush()
 flush();db.commit();print(json.dumps({'parsed':code,'entries':n,'vocabulary':db.execute('SELECT count(*) FROM vocabulary WHERE language=?',(code,)).fetchone()[0],'etymologies':db.execute('SELECT count(*) FROM etymologies WHERE language=?',(code,)).fetchone()[0]}),flush=True)
db.executescript('''
CREATE INDEX vocabulary_prefix ON vocabulary(language,folded,rank);
CREATE INDEX vocabulary_folded ON vocabulary(folded);
CREATE INDEX term_lookup ON terms(language,folded,priority);
CREATE INDEX term_folded ON terms(folded);
CREATE INDEX etymology_lookup ON etymologies(language,folded);
CREATE INDEX capitalization_lookup ON capitalization(language,folded,common);
''')
from translation_quality import apply_reviews
apply_reviews(db,root)
counts=dict(db.execute('SELECT language,count(*) FROM vocabulary GROUP BY language'));links=dict(db.execute('SELECT language,count(*) FROM terms GROUP BY language'))
manifest={'schema_version':7,'vocabulary_counts':counts,'translation_terms':links,'sense_count':db.execute('SELECT count(*) FROM senses').fetchone()[0],'etymology_counts':dict(db.execute('SELECT language,count(*) FROM etymologies GROUP BY language')),'sources':sources,'frequency_sources':json.loads((root/'docs/dictionary-manifest.json').read_text(encoding='utf-8'))['sources']+[json.loads((root/'docs/turkish-frequency-source.json').read_text(encoding='utf-8'))],'notice':'Translation terms share a labeled source-entry sense, never just an English spelling. Community/extraction errors remain possible; missing sense-specific translations are not filled by guessing.'}
db.execute('INSERT INTO metadata VALUES(?,?)',('manifest',json.dumps(manifest,ensure_ascii=False)));db.commit();db.execute('VACUUM');db.close()
from lexicon_pack import package
package(root,database,manifest)
