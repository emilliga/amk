import gzip,hashlib,json,pathlib,sqlite3,tempfile,time,unicodedata,sys
root=pathlib.Path(__file__).resolve().parents[1];sys.path.insert(0,str(root/'scripts'));from lexicon_model import translation_groups
manifest=json.loads((root/'docs/lexicon-manifest.json').read_text(encoding='utf-8'));pack=json.loads((root/'assets/lexicon-parts.json').read_text());folder=root/'build/data-tests';folder.mkdir(parents=True,exist_ok=True)
def fold(s):return ''.join(c for c in unicodedata.normalize('NFD',s.lower()) if unicodedata.category(c)!='Mn').replace('ß','ss').replace('ı','i').replace('’',"'")
with tempfile.TemporaryDirectory(prefix='amk-v6-',dir=folder) as directory:
 joined=pathlib.Path(directory)/'joined.gz';database=pathlib.Path(directory)/'test.sqlite'
 with joined.open('wb') as out:
  for part in manifest['parts']:
   p=root/'assets'/part['file'];assert p.stat().st_size==part['bytes'] and hashlib.sha256(p.read_bytes()).hexdigest()==part['sha256'];out.write(p.read_bytes())
 assert pack['parts']==[p['file'] for p in manifest['parts']]
 with gzip.open(joined,'rb') as source,database.open('wb') as out:
  while chunk:=source.read(1024*1024):out.write(chunk)
 with database.open('rb') as f:assert hashlib.file_digest(f,'sha256').hexdigest()==pack['database_sha256']
 assert database.stat().st_size==manifest['database_bytes'];db=sqlite3.connect(database)
 assert db.execute('PRAGMA integrity_check').fetchone()[0]=='ok'
 assert not db.execute('SELECT t.sense_id FROM terms t LEFT JOIN senses s ON t.sense_id=s.id WHERE s.id IS NULL LIMIT 1').fetchone()
 assert not db.execute("SELECT s.id FROM senses s WHERE NOT EXISTS (SELECT 1 FROM terms t WHERE t.sense_id=s.id AND t.language=s.source_language AND t.word=s.source_word) LIMIT 1").fetchone()
 counts=dict(db.execute('SELECT language,count(*) FROM vocabulary GROUP BY language'));assert counts==manifest['vocabulary_counts'] and min(counts.values())>=100000
 assert dict(db.execute('SELECT language,count(*) FROM terms GROUP BY language'))==manifest['translation_terms'];assert manifest['translation_terms']['fr']>100000
 assert dict(db.execute('SELECT language,count(*) FROM etymologies GROUP BY language'))==manifest['etymology_counts']
 def senses(word):return db.execute('SELECT s.id,s.label FROM senses s JOIN terms t ON t.sense_id=s.id WHERE t.language=? AND t.word=? ORDER BY s.priority,t.priority',('en',word)).fetchall()
 def values(sid,code):return [x[0] for x in db.execute('SELECT t.word FROM terms t WHERE t.sense_id=? AND t.language=? ORDER BY t.priority,COALESCE((SELECT min(v.rank) FROM vocabulary v WHERE v.language=t.language AND v.folded=t.folded),2000000000),length(t.word),t.word',(sid,code))]
 sid,label=senses('roundabout')[0];assert 'road junction' in label
 for code,word in [('fr','rond-point'),('de','Kreisverkehr'),('es','rotonda'),('it','rotonda'),('hu','körforgalom'),('pt','rotunda')]:assert values(sid,code)[0]==word,(code,values(sid,code))
 assert 'Karussell' not in values(sid,'de')
 bank=dict((label,sid) for sid,label in senses('bank'));assert bank['institution']!=bank['edge of river or lake'];assert values(bank['institution'],'fr')[0]=='banque';assert 'rive' not in values(bank['institution'],'fr')
 coffee=dict((label,sid) for sid,label in senses('coffee'));assert senses('coffee')[0][1]=='beverage';assert values(coffee['beverage'],'de')[0]=='Kaffee';assert values(coffee['beverage'],'fr')[0]=='café'
 light=dict((label,sid) for sid,label in senses('light'));assert 'léger' in values(light['of low weight'],'fr') and 'lumière' not in values(light['of low weight'],'fr')
 # Execute the actual Android lookup SQL, including case and sense ranking.
 # Execute the Android lookup SQL (mirrored in lookup_model; every literal piece must still be in the Java source).
 import lookup_model
 source=(root/'src/com/emili/adaptivekeyboard/DictionaryStore.java').read_text(encoding='utf-8')
 for piece in lookup_model.ANDROID_SENSE_PARTS+(lookup_model.ANDROID_FORM_SQL,):assert piece in source,piece
 lookup=lookup_model.android_sense_sql()
 for spelling in ['hola','Hola','HOLA']:
  selected=[r for r in db.execute(lookup,('es',fold(spelling),'')).fetchall() if r[3].casefold()==spelling.casefold()]
  assert selected and selected[0][1]=='greeting' and selected[0][2]=='hello',selected[:3]
  assert all(row[2]!='Coptic' for row in selected)
  assert values(selected[0][0],'en')[0]=='hello'
  assert values(selected[0][0],'fr')[0]=='bonjour'
 assert db.execute("SELECT 1 FROM terms t JOIN senses s ON s.id=t.sense_id WHERE t.language='es' AND t.word='copto' AND s.source_word='Coptic'").fetchone()
 assert not db.execute("SELECT 1 FROM terms t JOIN senses s ON s.id=t.sense_id WHERE t.language='es' AND lower(t.word)='hola' AND s.source_word='Coptic'").fetchone()
 for language,native in [('en','hello'),('de','hallo'),('fr','bonjour'),('it','ciao'),('hu','szia'),('pt','olá'),('tr','merhaba'),('es','hola')]:assert native in values(selected[0][0],language),(language,values(selected[0][0],language))
 # Sourced adjective forms resolve through a matching grammatical lemma.
 forms=[r[1:] for r in db.execute(lookup_model.ANDROID_FORM_SQL,('fr',fold('merveilleuse'),'merveilleuse')).fetchall()]
 assert ('merveilleux','feminine','singular','adj') in forms,forms
 lemma_sql=lookup_model.android_sense_sql(True)
 mapped=db.execute(lemma_sql,('fr',fold('merveilleux'),'adj','')).fetchall()
 assert mapped and mapped[0][2] in {'marvelous','wonderful','wondrous'},mapped[:2]
 assert values(mapped[0][0],'en') and values(mapped[0][0],'es') and values(mapped[0][0],'fr')
 for code in ['es','fr','it','pt']:
  base=values(mapped[0][0],code)
  if base:
   sourced=db.execute('SELECT word FROM inflections WHERE language=? AND lemma=? AND pos=? AND number=? AND gender=? ORDER BY length(word),word LIMIT 1',(code,base[0],'adj','singular','feminine')).fetchone()
   assert sourced,(code,base)
   if code=='fr':assert sourced[0]=='merveilleuse'
 # Same spelling is native in both ES and PT; EN subtitle noise cannot add a label.
 native_sql='SELECT language FROM capitalization WHERE folded=? AND word=? COLLATE NOCASE'
 assert set(x[0] for x in db.execute(native_sql,('holanda','Holanda')))=={'es','pt'}
 assert db.execute(lookup,('en','only','only')).fetchone()
 for word in json.loads((root/'assets/contractions.json').read_text(encoding='utf-8'))['words']:
  assert db.execute("SELECT 1 FROM vocabulary WHERE language='en' AND folded=? AND word=?",(fold(word),word)).fetchone(),word
 assert dict(db.execute('SELECT language,count(*) FROM inflections GROUP BY language'))==manifest['inflection_counts']
 assert 'inflection_lookup' in ' '.join(str(x) for x in db.execute('EXPLAIN QUERY PLAN '+lookup_model.ANDROID_FORM_SQL,('fr','merveilleuse','merveilleuse')))
 traced=0
 for line in (root/'tests/fixtures/lexicon-senses.jsonl').read_text(encoding='utf-8').splitlines():
  for sid,label,pos,code,head,priority,terms in translation_groups(json.loads(line),'en'):
   assert db.execute('SELECT 1 FROM senses WHERE id=? AND label=?',(sid,label[:500])).fetchone(),(head,label)
   for language,word,rank,notes in terms:assert db.execute('SELECT 1 FROM terms WHERE sense_id=? AND language=? AND word=?',(sid,language,word)).fetchone(),(head,label,language,word)
   traced+=1
 for code,word in [('en','Paris'),('en','Germany'),('de','Deutschland'),('de','Haus'),('hu','Magyarország'),('pt','Portugal'),('it','Italia'),('es','España')]:assert db.execute('SELECT 1 FROM capitalization WHERE language=? AND word=? AND common=0',(code,word)).fetchone(),(code,word)
 assert db.execute("SELECT 1 FROM capitalization WHERE language='en' AND word='may' AND common=1").fetchone();assert db.execute("SELECT 1 FROM capitalization WHERE language='en' AND word='May' AND common=0").fetchone()
 assert db.execute("SELECT 1 FROM etymologies WHERE language='en' AND folded='robot' AND source_word='robot'").fetchone()
 assert not db.execute("SELECT 1 FROM etymologies WHERE folded='zorbelflix'").fetchone()
 for code,plain,accent in [('fr','cafe','café'),('hu','koszonom','köszönöm'),('it','caffe','caffè'),('pt','amanha','amanhã')]:assert db.execute('SELECT 1 FROM vocabulary WHERE language=? AND folded=? AND word=?',(code,fold(plain),accent)).fetchone()
 assert counts['tr']>=100000 and manifest['translation_terms']['tr']>40000
 for code,plain,accent in [('tr','isik','ışık'),('tr','tesekkur','teşekkür'),('tr','gunes','güneş')]:assert db.execute('SELECT 1 FROM vocabulary WHERE language=? AND folded=? AND word=?',(code,fold(plain),accent)).fetchone(),accent
 for term,target in [('hello','merhaba'),('coffee','kahve'),('water','su')]:assert any(target in values(identifier,'tr') for identifier,label in senses(term)),(term,target)
 assert db.execute("SELECT 1 FROM capitalization WHERE language='tr' AND word='İstanbul' AND common=0").fetchone()
 assert db.execute("SELECT 1 FROM etymologies WHERE language='tr' AND folded=?",(fold('merhaba'),)).fetchone()
 start=time.perf_counter()
 for code in counts:
  for prefix in ['a','co','mes','par']:
   query='SELECT word,rank FROM vocabulary WHERE language=? AND folded>=? AND folded<? ORDER BY rank LIMIT 60';args=(code,prefix,prefix+'\uffff');rows=db.execute(query,args).fetchall();assert len(rows)<=60 and all(fold(x[0]).startswith(prefix) for x in rows)
   assert any('vocabulary_prefix' in row[3] for row in db.execute('EXPLAIN QUERY PLAN '+query,args))
 summary={'integrity':'ok','total_word_forms':sum(counts.values()),'sense_groups':manifest['sense_count'],'French_terms':manifest['translation_terms']['fr'],'Turkish_word_forms':counts['tr'],'Turkish_translation_terms':manifest['translation_terms']['tr'],'sourced_origin_notes':sum(manifest['etymology_counts'].values()),'source_groups_traced':traced,'prefix_queries_desktop_seconds':round(time.perf_counter()-start,3),'checks':'part/database hashes, integrity, source membership, seven-language roundabout, homonym separation, standard/dialect ranking, proper capitals, origins, accents, index use'}
 print(json.dumps(summary),flush=True);(root/'build/dictionary-checks.json').write_text(json.dumps(summary,indent=2)+'\n');db.close()
