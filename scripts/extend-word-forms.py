"""Add sourced adjective/noun inflections and common English contractions.
Run after building the base lexicon: python scripts/extend-word-forms.py <snapshot-cache>
No verb-tense or contraction expansion is guessed for translation.
"""
import gzip,hashlib,json,pathlib,sqlite3,sys,unicodedata
root=pathlib.Path(__file__).resolve().parents[1];cache=pathlib.Path(sys.argv[1]);db=sqlite3.connect(root/'build/lexicon/dictionary.sqlite')
def fold(s):return ''.join(c for c in unicodedata.normalize('NFD',s.lower()) if unicodedata.category(c)!='Mn').replace('ß','ss').replace('ı','i').replace('’',"'")
def valid(s):return isinstance(s,str) and 0<len(s)<=48 and any(c.isalpha() for c in s) and all(c.isalpha() or c in "'’-" for c in s)
db.execute('DROP TABLE IF EXISTS inflections')
db.execute('CREATE TABLE IF NOT EXISTS inflections(language TEXT,folded TEXT,word TEXT,lemma TEXT,gender TEXT,number TEXT,pos TEXT,PRIMARY KEY(language,word,lemma,gender,number,pos)) WITHOUT ROWID')
def item(code,word,lemma,tags,pos):
 if not valid(word) or not valid(lemma) or word==lemma or pos not in {'adj','noun'}:return None
 if any(t not in {'form-of','feminine','masculine','singular','plural','nominative','positive'} for t in tags):return None
 if any(t in tags for t in ['contraction','abbreviation','obsolete','archaic','nonstandard','accusative','dative','genitive','instrumental','locative','ablative','vocative']):return None
 gender='feminine' if 'feminine' in tags else 'masculine' if 'masculine' in tags else ''
 number='plural' if 'plural' in tags else 'singular' if 'singular' in tags or pos=='adj' and gender else ''
 if pos=='noun' and number!='plural' or pos=='adj' and not gender and not number:return None
 return code,fold(word),word,lemma,gender,number,pos
sources=json.loads((root/'docs/lexicon-sources.json').read_text(encoding='utf-8'))
for source in sources:
 path=cache/source['file'];rows=[]
 with path.open('rb') as f:assert hashlib.file_digest(f,'sha256').hexdigest()==source['sha256']
 with gzip.open(path,'rt',encoding='utf-8') as file:
  for line in file:
   e=json.loads(line);head=e.get('word','');pos=e.get('pos','');code=source['code']
   for sense in e.get('senses',[]):
    for lemma in sense.get('form_of',[]):
     row=item(code,head,lemma.get('word',''),sense.get('tags',[]),pos)
     if row:rows.append(row)
   for form in e.get('forms',[]):
    row=item(code,form.get('form',''),head,form.get('tags',[]),pos)
    if row:rows.append(row)
   if len(rows)>=5000:db.executemany('INSERT OR IGNORE INTO inflections VALUES(?,?,?,?,?,?,?)',rows);rows.clear()
 db.executemany('INSERT OR IGNORE INTO inflections VALUES(?,?,?,?,?,?,?)',rows);db.commit();print('Inflections: '+code,flush=True)
db.executescript('CREATE INDEX IF NOT EXISTS inflection_word ON inflections(folded);CREATE INDEX IF NOT EXISTS inflection_lookup ON inflections(language,folded);CREATE INDEX IF NOT EXISTS inflection_generate ON inflections(language,lemma,pos,gender,number);')
for table in ['vocabulary','terms','capitalization','etymologies','native_pos']:
 db.execute('UPDATE OR IGNORE '+table+' SET folded=replace(folded,?,?) WHERE instr(folded,?)>0',('’',"'",'’'))
contractions=json.loads((root/'assets/contractions.json').read_text(encoding='utf-8'))['words']
for word in contractions:
 spelling=fold(word);rank=db.execute("SELECT min(rank) FROM vocabulary WHERE language='en' AND folded=?",(spelling,)).fetchone()[0] or 5000
 db.execute("INSERT OR IGNORE INTO vocabulary VALUES('en',?,?,?)",(word,spelling,rank))
 db.execute("INSERT OR IGNORE INTO capitalization VALUES('en',?,?,?)",(spelling,word,0 if word.startswith("I'") else 1))
db.commit();manifest=json.loads((root/'docs/lexicon-manifest.json').read_text(encoding='utf-8'));manifest.update(schema_version=8,vocabulary_counts=dict(db.execute('SELECT language,count(*) FROM vocabulary GROUP BY language')),inflection_counts=dict(db.execute('SELECT language,count(*) FROM inflections GROUP BY language')),contractions=len(contractions))
db.execute('INSERT OR REPLACE INTO metadata VALUES(?,?)',('manifest',json.dumps(manifest,ensure_ascii=False)));db.commit();db.close()
sys.path.insert(0,str(root/'scripts'));from lexicon_pack import package
package(root,root/'build/lexicon/dictionary.sqlite',manifest)
