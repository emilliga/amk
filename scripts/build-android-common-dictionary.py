"""Reproducible indexed Android vocabulary expansion from the pinned licensed lexicon.
No gloss joins, machine-generated bulk translations or changes to published packs.
"""
import argparse,gzip,hashlib,json,shutil,sqlite3,sys,unicodedata
from pathlib import Path
sys.path.insert(0,str(Path(__file__).resolve().parent))
import origin_order
ROOT=Path(__file__).resolve().parents[1]
CODES=['en','es','de','fr','it','hu','pt','tr']
def fold(word):return ''.join(c for c in unicodedata.normalize('NFD',word.lower()) if not unicodedata.combining(c)).replace('ß','ss').replace('ı','i').replace('’',"'")
def sha(path):
    with path.open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
def build(limit=20000,direct_words=5000,direct=None):
    work=ROOT/'build/common-dictionary';work.mkdir(parents=True,exist_ok=True)
    manifest=json.loads((ROOT/'assets/lexicon-parts.json').read_text())
    source=work/'pinned.sqlite'
    if not source.exists():
        joined=work/'pinned.gz'
        with joined.open('wb') as out:
            for name in manifest['parts']:
                with (ROOT/'assets'/name).open('rb') as part:shutil.copyfileobj(part,out)
        with gzip.open(joined,'rb') as stream,source.open('wb') as out:shutil.copyfileobj(stream,out)
    assert source.stat().st_size==manifest['database_bytes'] and sha(source)==manifest['database_sha256']
    path=work/'common.sqlite'
    if path.exists():path.unlink()
    db=sqlite3.connect(path);db.executescript((ROOT/'assets/pack-schema.sql').read_text())
    db.execute('ATTACH DATABASE ? AS src',(str(source),))
    db.executescript('CREATE TEMP TABLE common(language TEXT,folded TEXT,PRIMARY KEY(language,folded)) WITHOUT ROWID; CREATE TEMP TABLE selected(id TEXT PRIMARY KEY) WITHOUT ROWID;')
    for code in CODES:
        db.execute('INSERT OR IGNORE INTO common SELECT language,folded FROM src.vocabulary WHERE language=? ORDER BY rank,word LIMIT ?', (code,limit))
    print('Ranked common forms selected',flush=True)
    # Include every attested sense of these common forms, preserving polysemy.
    db.execute('INSERT OR IGNORE INTO selected SELECT DISTINCT t.sense_id FROM common c JOIN src.terms t ON t.language=c.language AND t.folded=c.folded')
    db.executescript('CREATE TEMP TABLE lemma_terms AS SELECT t.language,t.word,t.sense_id,s.pos FROM src.terms t JOIN src.senses s ON s.id=t.sense_id; CREATE INDEX lemma_term_lookup ON lemma_terms(language,word,pos);')
    db.execute('INSERT OR IGNORE INTO selected SELECT DISTINCT t.sense_id FROM common c JOIN src.inflections f ON f.language=c.language AND f.folded=c.folded JOIN lemma_terms t ON t.language=f.language AND t.word=f.lemma AND t.pos=f.pos')
    print('Common senses selected',flush=True)
    db.execute('INSERT INTO senses SELECT * FROM src.senses WHERE id IN (SELECT id FROM selected) ORDER BY id')
    db.execute('INSERT INTO terms SELECT t.* FROM src.terms t JOIN selected s ON s.id=t.sense_id ORDER BY t.sense_id,t.language,t.word')
    db.execute('INSERT INTO vocabulary SELECT v.* FROM src.vocabulary v JOIN common c ON c.language=v.language AND c.folded=v.folded ORDER BY v.language,v.word')
    db.execute('INSERT OR IGNORE INTO vocabulary SELECT language,word,folded,50000+priority FROM terms ORDER BY language,word,priority')
    for table in ['capitalization','native_pos','etymologies']:
        db.execute(f'INSERT INTO {table} SELECT x.* FROM src.{table} x WHERE EXISTS(SELECT 1 FROM common c WHERE c.language=x.language AND c.folded=x.folded) ORDER BY language,folded')
    # Origin paragraphs that contain a reviewed never-target term (docs/sensitive-terms.json) are dropped.
    blocked=origin_order.never_target_pattern()
    for language,folded,word,text,source_word in db.execute('SELECT language,folded,word,text,source_word FROM etymologies').fetchall():
        kept=origin_order.clean(text,blocked)
        if kept==text:continue
        db.execute('DELETE FROM etymologies WHERE language=? AND folded=? AND text=?',(language,folded,text))
        if kept:db.execute('INSERT OR IGNORE INTO etymologies VALUES(?,?,?,?,?)',(language,folded,word,kept,source_word))
    db.executescript('CREATE TEMP TABLE known_lemmas(language TEXT,word TEXT,PRIMARY KEY(language,word)) WITHOUT ROWID; INSERT OR IGNORE INTO known_lemmas SELECT language,word FROM terms;')
    print('Exporting inflections',flush=True)
    db.execute('INSERT INTO inflections SELECT f.* FROM src.inflections f WHERE EXISTS(SELECT 1 FROM common c WHERE c.language=f.language AND c.folded=f.folded) OR EXISTS(SELECT 1 FROM known_lemmas t WHERE t.language=f.language AND t.word=f.lemma) ORDER BY language,word,lemma,gender,number,pos')
    # Direct per-pair translations (pack schema 2): the best target per direction for the most
    # frequent forms only, so the bundled asset stays within the 25% growth budget; packs carry the rest.
    direct=Path(direct) if direct else ROOT/'build/direct/direct-translations.sqlite'
    if direct.exists():
        db.execute('ATTACH DATABASE ? AS direct',(str(direct),))
        db.execute('CREATE TEMP TABLE direct_common AS SELECT language,folded FROM (SELECT language,folded,row_number() OVER (PARTITION BY language ORDER BY rank,word) n FROM src.vocabulary) WHERE n<=?',(direct_words,))
        db.execute('INSERT OR IGNORE INTO direct_translations SELECT x.* FROM direct.direct_translations x JOIN direct_common c ON c.language=x.src_lang AND c.folded=x.src_folded WHERE x.rank=0 AND x.tgt_lang IN ('+','.join('?'*len(CODES))+') ORDER BY x.src_lang,x.src_folded,x.tgt_lang,x.rank',CODES)
        db.commit();db.execute('DETACH DATABASE direct')
        print('Direct pairs:',db.execute('SELECT count(*) FROM direct_translations').fetchone()[0],flush=True)
    else:print('No build/direct/direct-translations.sqlite: common dictionary keeps v1 content',flush=True)
    from translation_quality import apply_reviews
    apply_reviews(db,ROOT,strict_defaults=False)
    # Hand-reviewed short expressions retain their own identities, not a merged gloss.
    reviewed=json.loads((ROOT/'docs/common-expression-repairs.json').read_text(encoding='utf8'))
    for sense in reviewed['senses']:
        db.execute('INSERT OR IGNORE INTO senses VALUES(?,?,?,?,?,?)',(sense['id'],sense['definition'],sense['pos'],'en',sense['terms']['en'][0],30))
        for code,words in sense['terms'].items():
            for rank,word in enumerate(words):
                db.execute('INSERT OR IGNORE INTO terms VALUES(?,?,?,?,?,?)',(sense['id'],code,word,fold(word),rank,''))
                db.execute('INSERT OR IGNORE INTO vocabulary VALUES(?,?,?,?)',(code,word,fold(word),1000+rank))
        for code,word in sense.get('defaultFor',[]):
            db.execute('INSERT OR REPLACE INTO sense_preferences VALUES(?,?,?)',(code,fold(word),sense['id']))
        for code,word,lemma in sense.get('lemmaFor',[]):
            db.execute('INSERT OR IGNORE INTO inflections VALUES(?,?,?,?,?,?,?)',(code,fold(word),word,lemma,'','',sense['pos']))
    db.execute("DELETE FROM terms WHERE sense_id='9fe9776b72bfc2e236fa4efb' AND language='es' AND word='a lo mejor'")
    # language-packs-v7 cleanup, the same as the packs: "Etymology tree" residue stripped from origin
    # notes, and "Translations" heading senses relabelled with their English headword.
    import importlib.util
    spec=importlib.util.spec_from_file_location('patch_etymology_packs',ROOT/'scripts/patch-etymology-packs.py')
    patch=importlib.util.module_from_spec(spec);spec.loader.exec_module(patch)
    cleanup={}
    patch.relabel_headings(db,cleanup)
    for code in CODES:patch.clean_existing(code,db,cleanup,blocked)
    print('v7 cleanup:',json.dumps({k:v for k,v in cleanup.items() if k.startswith(('heading','v6_rows'))}),flush=True)
    db.commit()
    assert db.execute('PRAGMA integrity_check').fetchone()[0]=='ok'
    report={'schema':1,'expressions':reviewed['senses'],'selection_limit_per_language':limit,'source_sha256':manifest['database_sha256'],'license':'CC BY-SA 4.0; Wiktionary / Kaikki and FrequencyWords; see lexicon-sources.json and assets/licenses','vocabulary':dict(db.execute('SELECT language,count(*) FROM vocabulary GROUP BY language')),'terms':dict(db.execute('SELECT language,count(*) FROM terms GROUP BY language')),'senses':db.execute('SELECT count(*) FROM senses').fetchone()[0],'inflections':db.execute('SELECT count(*) FROM inflections').fetchone()[0]}
    # The asset is an import source, not the live query database. Avoid shipping duplicate indexes.
    indexes=[row[0] for row in db.execute("SELECT name FROM sqlite_master WHERE type='index' AND sql IS NOT NULL")]
    for name in indexes:db.execute('DROP INDEX '+name)
    db.commit();db.execute('VACUUM');db.close()
    # Android's asset merger expands .gz names; preserve this gzip stream verbatim.
    target=ROOT/'assets/common-dictionary.amkdict'
    with path.open('rb') as source,target.open('wb') as raw:
        with gzip.GzipFile(filename='',mode='wb',fileobj=raw,mtime=0,compresslevel=9) as out:shutil.copyfileobj(source,out)
    report.update(database_bytes=path.stat().st_size,database_sha256=sha(path),compressed_bytes=target.stat().st_size,compressed_sha256=sha(target))
    (ROOT/'assets/common-dictionary.json').write_text(json.dumps(report,indent=2,ensure_ascii=False)+'\n',encoding='utf8')
    print(json.dumps(report,indent=2),flush=True)
if __name__=='__main__':
    parser=argparse.ArgumentParser();parser.add_argument('--limit',type=int,default=20000);parser.add_argument('--direct-words',type=int,default=5000);parser.add_argument('--direct',help='direct-translations.sqlite to draw from (default build/direct)');args=parser.parse_args();build(args.limit,args.direct_words,args.direct)
