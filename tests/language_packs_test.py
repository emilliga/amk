"""Check real published pack artifacts, query compatibility and selected-pack merges.
Run after scripts/build-language-packs.py --new-scripts.
"""
import gzip,hashlib,importlib.util,json,pathlib,re,sqlite3,tempfile
ROOT=pathlib.Path(__file__).resolve().parents[1]
spec=importlib.util.spec_from_file_location('packs',ROOT/'scripts/build-language-packs.py');packs=importlib.util.module_from_spec(spec);spec.loader.exec_module(packs)
built=ROOT/'build/language-packs/language-packs.json'
if built.exists() and json.loads(built.read_text(encoding='utf-8')).get('schema')==2:
    print('SKIP: local packs are pack schema 2; run tests/language_packs_v2_test.py (this test checks the published v1 artifacts)');raise SystemExit(0)
catalog=json.loads((ROOT/'assets/language-packs.json').read_text(encoding='utf-8'))['packs']
if any('/language-packs-v1/' not in info['url'] for info in catalog.values()):
    print('SKIP: the app catalog is past language-packs-v1; tests/language_packs_v2_test.py and guardrail G4 cover it (this test checks the v1 artifacts)');raise SystemExit(0)
assert len(catalog)==14
schema=(ROOT/'assets/pack-schema.sql').read_text(encoding='utf-8')
for code,info in catalog.items():
    path=ROOT/'build/language-packs'/(code+'.sqlite');compressed=path.with_suffix('.sqlite.gz')
    assert info['url']=='https://github.com/emilliga/amk-language-packs/releases/download/language-packs-v1/'+compressed.name
    assert path.stat().st_size==info['database_bytes'] and packs.sha(path)==info['database_sha256'],code
    assert compressed.stat().st_size==info['compressed_bytes'] and packs.sha(compressed)==info['compressed_sha256'],code
    hash=hashlib.sha256();count=0
    with gzip.open(compressed,'rb') as stream:
        while data:=stream.read(1024*1024):hash.update(data);count+=len(data)
    assert count==info['database_bytes'] and hash.hexdigest()==info['database_sha256']
    with sqlite3.connect(path) as db:
        assert db.execute('PRAGMA quick_check').fetchone()[0]=='ok',code
        assert db.execute('SELECT count(*) FROM vocabulary WHERE language!=?',(code,)).fetchone()[0]==0
        for table,value in info['counts'].items(): assert db.execute('SELECT count(*) FROM '+table).fetchone()[0]==value,(code,table)
        assert not db.execute('SELECT 1 FROM terms WHERE sense_id NOT IN (SELECT id FROM senses) LIMIT 1').fetchone()
        assert not db.execute("SELECT 1 FROM terms t JOIN senses s ON t.sense_id=s.id WHERE s.source_language='en' AND s.source_word='would' AND t.language!='en' LIMIT 1").fetchone()
        assert not db.execute("SELECT 1 FROM terms t JOIN senses s ON t.sense_id=s.id WHERE s.source_language='en' AND s.source_word='will' AND t.word IN ('future tense','present tense form is often used') LIMIT 1").fetchone()
        if code not in packs.CODES:
            native,folded=db.execute('SELECT word,folded FROM vocabulary ORDER BY length(word) DESC LIMIT 1').fetchone()
            assert packs.fold(native)==folded,(code,native)

def native(code,typed,expected):
    with sqlite3.connect(ROOT/'build/language-packs'/(code+'.sqlite')) as db:
        result=db.execute('SELECT word,reading FROM readings WHERE language=? AND search=? ORDER BY rank',(code,packs.key(typed))).fetchall()
        assert any(word==expected for word,reading in result),(code,typed,result[:5])
native('zh-Hans','nihao','你好');native('zh-Hant','xiexie','謝謝')
native('ja','arigatou','有難う');native('ja-Hira','arigatou','ありがとう');native('ja-Kana','arigatou','アリガトウ')
native('ja-Hira','ka','か');native('ja-Kana','ga','ガ');native('hi','namaste','नमस्ते')

tables=['vocabulary','senses','terms','etymologies','capitalization','native_pos','inflections','sense_preferences','readings']
with tempfile.TemporaryDirectory(dir=ROOT/'build',prefix='pack-test-') as temp:
    merged=sqlite3.connect(pathlib.Path(temp)/'selected.sqlite');merged.executescript(schema)
    for code in ['en','hu']:
        merged.execute('ATTACH DATABASE ? AS pack',(str(ROOT/'build/language-packs'/(code+'.sqlite')),))
        for table in tables:merged.execute('INSERT OR IGNORE INTO '+table+' SELECT * FROM pack.'+table)
        merged.commit();merged.execute('DETACH DATABASE pack')
    assert {r[0] for r in merged.execute('SELECT DISTINCT language FROM vocabulary')}=={'en','hu'}
    for typed,expected in [('koszonom','köszönöm'),('mukodik','működik')]:
        words=merged.execute('SELECT word FROM vocabulary WHERE language=? AND folded=? ORDER BY rank',('hu',typed)).fetchall()
        assert words[0][0]==expected,words[:5]
    assert merged.execute("SELECT 1 FROM terms a JOIN terms b ON a.sense_id=b.sense_id WHERE a.language='en' AND a.word='coffee' AND b.language='hu' AND b.word='kávé'").fetchone()
    # The exact production lookup runs against an installed-pack-only database.
    android=(ROOT/'src/com/emili/adaptivekeyboard/DictionaryStore.java').read_text(encoding='utf-8')
    query=re.search(r'db.rawQuery\("(SELECT s.id,s.label,s.source_word .*?LIMIT 24)"',android).group(1)
    assert merged.execute(query,('en','coffee','coffee')).fetchone()
    merged.close()
print('14 pack hashes, gzip round trips, SQLite checks, native/phonetic lookups and English/Hungarian merge passed')
