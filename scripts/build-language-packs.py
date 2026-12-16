"""Split the pinned lexicon into independently installable, offline language packs.

Usage: python scripts/build-language-packs.py [--new-scripts]
Build products stay under build/language-packs; only schema/catalog enter the app.
New-script sources are cached and hashed, and must be attributed with the packs.
"""
import argparse, gzip, hashlib, json, pathlib, re, shutil, sqlite3, unicodedata
import urllib.request

ROOT = pathlib.Path(__file__).resolve().parents[1]
OUT = ROOT / 'build/language-packs'
OUT.mkdir(parents=True, exist_ok=True)
CODES = ['es','en','de','fr','it','hu','pt','tr']
# Pack languages added in P4 phase 2 (ru/pl/nl/cs, lexicon-12) and for language-packs-v6 (el/la,
# lexicon-14); --new-languages builds those present in --lexicon.
NEW_CODES = ['ru','pl','nl','cs','el','la']
# Pack schema 2 adds direct_translations; the catalog writes to build/ unless --write-catalog.
# RELEASE names the (future) release tag of this build. language-packs-v2 is published and live;
# a new build is a candidate for the next release and never overwrites the v2 candidate catalog.
RELEASE = 'language-packs-v3'
PACK_SCHEMA = 2


def base(release):
    return f'https://github.com/emilliga/amk-language-packs/releases/download/{release}/'


BASE = base(RELEASE)
PACK_VERSION = int(RELEASE.rsplit('-v', 1)[1])

def fold(value):
    output=[]; latin=False
    for c in unicodedata.normalize('NFD', value.lower()):
        mark=unicodedata.category(c).startswith('M')
        if mark and latin: continue
        if not mark: name=unicodedata.name(c,''); latin='LATIN' in name or 'GREEK' in name or 'ARABIC' in name
        output.append(c)
    # Fold version 3 (docs/fold-rules.md): Arabic vowel marks and hamza seats go with the marks; tatweel, alef maqsura,
    # ta marbuta and alef wasla here.
    return (unicodedata.normalize('NFC',''.join(output)).replace('ß','ss').replace('ı','i').replace('’',"'").replace('ς','σ')
            .replace('\u0640','').replace('\u0649','\u064a').replace('\u0629','\u0647').replace('\u0671','\u0627'))

def key(value):
    return ''.join(c for c in fold(value) if c.isalpha())

def sha(path):
    with path.open('rb') as f: return hashlib.file_digest(f, 'sha256').hexdigest()

def source(name, url):
    target = OUT / name
    if not target.exists():
        temp = target.with_suffix('.download')
        with urllib.request.urlopen(url, timeout=120) as stream, temp.open('wb') as output:
            shutil.copyfileobj(stream, output)
        temp.replace(target)
    sources[name] = {'url':url, 'sha256':sha(target)}
    return target

def create(path):
    if path.exists(): path.unlink()
    db = sqlite3.connect(path)
    db.executescript(schema)
    return db

def publish(code, db, path, license_name, source_info):
    db.commit()
    assert db.execute('PRAGMA integrity_check').fetchone()[0] == 'ok'
    counts = {table: db.execute('SELECT count(*) FROM '+table).fetchone()[0] for table in ['vocabulary','terms','readings','direct_translations']}
    db.execute('VACUUM'); db.close()
    packed = OUT / (code + '.sqlite.gz')
    with path.open('rb') as stream, packed.open('wb') as output:
        with gzip.GzipFile(filename='', fileobj=output, mode='wb', mtime=0, compresslevel=6) as zipped:
            shutil.copyfileobj(stream, zipped)
    digest = sha(path)
    # The catalog hashes the .gz as written, so a fault during compression would be signed off;
    # decompress it again and require the database hash (a bit flip once broke en.sqlite.gz).
    check = hashlib.sha256()
    with gzip.open(packed, 'rb') as stream:
        for block in iter(lambda: stream.read(1 << 20), b''): check.update(block)
    assert check.hexdigest() == digest, f'{packed.name} does not decompress to {path.name}'
    catalog[code] = dict(version=PACK_VERSION, schema=PACK_SCHEMA, url=BASE+packed.name, database_bytes=path.stat().st_size,
                         compressed_bytes=packed.stat().st_size, database_sha256=digest,
                         compressed_sha256=sha(packed), counts=counts, license=license_name, sources=source_info)
    print(code, counts, packed.stat().st_size, flush=True)

def entry(db, code, word, reading, rank, gloss='', identifier=None):
    if not word or len(word)>80: return
    db.execute('INSERT OR IGNORE INTO vocabulary VALUES(?,?,?,?)',(code,word,fold(word),rank))
    db.execute('INSERT OR IGNORE INTO capitalization VALUES(?,?,?,1)',(code,fold(word),word))
    if reading:
        db.execute('INSERT OR IGNORE INTO readings VALUES(?,?,?,?,?)',(code,word,reading,key(reading),rank))
    if gloss:
        sid = identifier or code+':'+hashlib.sha256((word+'|'+gloss).encode()).hexdigest()[:24]
        db.execute('INSERT OR IGNORE INTO senses VALUES(?,?,?,?,?,?)',(sid,gloss[:500],'','en',gloss[:80],rank))
        db.execute('INSERT OR IGNORE INTO terms VALUES(?,?,?,?,?,?)',(sid,code,word,fold(word),0,''))
        # A sourced gloss is an explanation, not a cross-dictionary sense join.

def tone(syllable):
    syllable = syllable.replace('u:','ü').replace('v','ü')
    match = re.fullmatch(r'(.+?)([1-5])', syllable)
    if not match: return syllable
    body, number = match[1], int(match[2])
    if number == 5: return body
    lower = body.lower(); index = next((lower.index(c) for c in ['a','e'] if c in lower), -1)
    if index < 0 and 'ou' in lower: index = lower.index('o')
    if index < 0: index = next((i for i in range(len(body)-1,-1,-1) if lower[i] in 'iouü'), -1)
    if index < 0: return body
    mark = ['\u0304','\u0301','\u030c','\u0300'][number-1]
    return unicodedata.normalize('NFC',body[:index]+body[index]+mark+body[index+1:])

def kana_alphabet():
    rows=[('あいうえお','a i u e o'),('かきくけこ','ka ki ku ke ko'),('さしすせそ','sa shi su se so'),('たちつてと','ta chi tsu te to'),('なにぬねの','na ni nu ne no'),('はひふへほ','ha hi fu he ho'),('まみむめも','ma mi mu me mo'),('やゆよ','ya yu yo'),('らりるれろ','ra ri ru re ro'),('わをん','wa wo n'),('がぎぐげご','ga gi gu ge go'),('ざじずぜぞ','za ji zu ze zo'),('だぢづでど','da ji zu de do'),('ばびぶべぼ','ba bi bu be bo'),('ぱぴぷぺぽ','pa pi pu pe po'),('ぁぃぅぇぉゃゅょっ','xa xi xu xe xo xya xyu xyo xtsu')]
    return [(kana,roman) for kana,roman in (pair for text,words in rows for pair in zip(text,words.split()))]

def scripts():
    from pykakasi import kakasi
    from xml.etree import ElementTree as ET
    import chinese_frequency as cf
    cedict = source('cedict.txt.gz','https://www.mdbg.net/chinese/export/cedict/cedict_1_0_ts_utf-8_mdbg.txt.gz')
    # Readings in frequency order (rank 1 = most frequent), from pinned jieba counts and Unihan Pinlu.
    pins=[cf.JIEBA,cf.UNIHAN]; files=[source(pin['name'],pin['url']) for pin in pins]
    counts,shares=cf.jieba_counts(files[0]),cf.pinlu(files[1]); simplified_by_rank={}
    for code, column in [('zh-Hans',2),('zh-Hant',1)]:
        path=OUT/(code+'.sqlite'); db=create(path)
        with gzip.open(cedict,'rt',encoding='utf-8-sig') as stream:
            for rank,line in enumerate(stream,1):
                match=re.match(r'^(\S+) (\S+) \[(.+?)\] /(.+)/',line)
                if not match: continue
                reading=' '.join(tone(s) for s in match[3].split())
                simplified_by_rank[20000+rank]=match[2]
                entry(db,code,match[column],reading,20000+rank,match[4].replace('/','; '))
        cf.rerank(db,code,counts,shares,None if code=='zh-Hans' else simplified_by_rank)
        publish(code,db,path,'CC BY-SA 4.0 (CC-CEDICT); frequency order: jieba (MIT), Unihan kHanyuPinlu (Unicode License v3)',
                [sources[cedict.name]]+[dict(sources[pin['name']],license=pin['license']) for pin in pins])
        catalog[code]['reading_rank']=cf.RANK_FLAG
    jmdict=source('JMdict_e.gz','https://www.edrdg.org/pub/Nihongo/JMdict_e.gz')
    romanizer=kakasi()
    japanese={code:(create(OUT/(code+'.sqlite')),OUT/(code+'.sqlite')) for code in ['ja','ja-Hira','ja-Kana']}
    with gzip.open(jmdict,'rb') as stream:
        for _,element in ET.iterparse(stream,events=['end']):
            if element.tag!='entry': continue
            identifier=element.findtext('ent_seq') or ''
            readings=element.findall('r_ele'); spellings=element.findall('k_ele')
            for reading in readings:
                kana=reading.findtext('reb') or ''
                romaji=''.join(part['hepburn'] for part in romanizer.convert(kana))
                restricted={x.text for x in reading.findall('re_restr')}
                words=[k.findtext('keb') or '' for k in spellings if not restricted or k.findtext('keb') in restricted]
                if reading.find('re_nokanji') is not None: words=[]
                rank=500 if reading.findall('re_pri') or any(k.findall('ke_pri') for k in spellings) else 20000
                senses=[]
                for sense in element.findall('sense'):
                    sk={x.text for x in sense.findall('stagk')}; sr={x.text for x in sense.findall('stagr')}
                    if sr and kana not in sr: continue
                    gloss='; '.join(g.text or '' for g in sense.findall('gloss'))
                    senses.append((gloss,sk))
                for code,(db,path) in japanese.items():
                    if code=='ja-Hira': variants=[''.join(chr(ord(c)-96) if 'ァ'<=c<='ヶ' else c for c in kana)]
                    elif code=='ja-Kana': variants=[''.join(chr(ord(c)+96) if 'ぁ'<=c<='ゖ' else c for c in kana)]
                    else: variants=words or [kana]
                    for word in variants:
                        gloss='; '.join(g for g,sk in senses if not sk or word in sk or code!='ja')
                        entry(db,code,word,romaji,rank+len(word),gloss, 'jmdict:'+identifier+':'+hashlib.sha256(gloss.encode()).hexdigest()[:12])
            element.clear()
    for code,(db,path) in japanese.items():
        if code!='ja':
            for kana,roman in kana_alphabet():
                word=kana if code=='ja-Hira' else ''.join(chr(ord(c)+96) if 'ぁ'<=c<='ゖ' else c for c in kana)
                entry(db,code,word,roman,50)
        publish(code,db,path,'CC BY-SA 4.0 (JMdict / EDRDG)',[sources[jmdict.name]])
    hindi=source('Hindi.jsonl','https://kaikki.org/dictionary/Hindi/kaikki.org-dictionary-Hindi.jsonl')
    path=OUT/'hi.sqlite'; db=create(path)
    with hindi.open(encoding='utf-8') as stream:
        for rank,line in enumerate(stream,1):
            value=json.loads(line); word=value.get('word','')
            roman=next((f.get('form','') for f in value.get('forms',[]) if 'romanization' in f.get('tags',[])), '')
            if not roman: roman=value.get('roman','')
            gloss='; '.join(g for sense in value.get('senses',[]) for g in sense.get('glosses',[]))
            entry(db,'hi',word,roman,20000+rank,gloss)
    publish('hi',db,path,'CC BY-SA 4.0 (Wiktionary / Kaikki)',[sources[hindi.name]])

if __name__=='__main__':
    args=argparse.ArgumentParser(); args.add_argument('--new-scripts',action='store_true'); args.add_argument('--only-new',action='store_true')
    args.add_argument('--direct',default=str(ROOT/'build/direct/direct-translations.sqlite'))
    args.add_argument('--write-catalog',action='store_true')
    args.add_argument('--new-languages',action='store_true',help='also build ru/pl/nl/cs packs from --lexicon (lexicon-12)')
    args.add_argument('--lexicon',default=None,help='lexicon to split instead of assets/lexicon-parts.json')
    args.add_argument('--release',default=RELEASE); args.add_argument('--out',default=None); options=args.parse_args()
    if options.out: OUT=pathlib.Path(options.out); OUT.mkdir(parents=True,exist_ok=True)
    if options.release!=RELEASE: RELEASE=options.release; BASE=base(RELEASE); PACK_VERSION=int(RELEASE.rsplit('-v',1)[1])
    if options.new_languages and not options.lexicon: raise SystemExit('--new-languages needs --lexicon build/lexicon/lexicon-12.sqlite')
    added=[c for c in NEW_CODES if sqlite3.connect(f'file:{options.lexicon}?mode=ro',uri=True).execute('SELECT 1 FROM vocabulary WHERE language=? LIMIT 1',(c,)).fetchone()] if options.new_languages else []
    direct=pathlib.Path(options.direct)
    if not options.only_new and not direct.exists(): raise SystemExit('Missing '+str(direct)+'; run scripts/build-direct-translations.py first')
    direct_schema=(ROOT/'scripts/build-direct-translations.py').read_text(encoding='utf-8').split("SCHEMA = '''")[1].split("'''")[0].strip()+'\n'
    excluded=json.loads((ROOT/'docs/shared-dictionary-repairs.json').read_text(encoding='utf-8'))['excludedSenses']
    original=OUT/'original.sqlite'
    if options.lexicon:
        # A copy: apply_reviews below edits the database it is given.
        shutil.copyfile(options.lexicon,original)
    elif not original.exists():
        joined=OUT/'original.gz'
        with joined.open('wb') as output:
            for part in json.loads((ROOT/'assets/lexicon-parts.json').read_text())['parts']:
                with (ROOT/'assets'/part).open('rb') as stream: shutil.copyfileobj(stream,output)
        with gzip.open(joined,'rb') as stream, original.open('wb') as output: shutil.copyfileobj(stream,output)
    source_db=sqlite3.connect(original)
    from translation_quality import apply_reviews
    apply_reviews(source_db,ROOT)
    definitions=source_db.execute("SELECT sql FROM sqlite_master WHERE sql IS NOT NULL AND name NOT LIKE 'sqlite_%' ORDER BY type DESC,name").fetchall()
    schema=';\n'.join(row[0] for row in definitions if not row[0].startswith('CREATE TABLE metadata'))+';\n'
    schema+='CREATE TABLE readings(language TEXT,word TEXT,reading TEXT,search TEXT,rank INTEGER,PRIMARY KEY(language,word,reading)) WITHOUT ROWID;\nCREATE INDEX reading_lookup ON readings(language,search,rank);\n'
    schema+=direct_schema
    (ROOT/'assets/pack-schema.sql').write_text(schema,encoding='utf-8')
    (ROOT/'language-packs/pack-schema.sql').write_text(schema,encoding='utf-8')
    previous=json.loads((ROOT/'assets/language-packs.json').read_text(encoding='utf-8'))['packs']
    catalog=dict(previous) if options.only_new else {}; sources={}
    # Script packs (zh/ja/hi) carry over unchanged (schema 1, same file and hashes) unless rebuilt.
    if not (options.new_scripts or options.only_new):
        catalog.update({code:pack for code,pack in previous.items() if code not in CODES})
    for code in ([] if options.only_new else CODES+added):
        path=OUT/(code+'.sqlite'); db=create(path)
        db.execute('ATTACH DATABASE ? AS original',(str(original),))
        for table, in source_db.execute("SELECT name FROM sqlite_master WHERE type='table' AND name NOT IN ('metadata','senses')"):
            db.execute(f'INSERT INTO {table} SELECT * FROM original.{table} WHERE language=?',(code,))
        # Harmful senses are removed from the data itself, not only hidden at runtime.
        db.executemany('DELETE FROM terms WHERE sense_id=?',[(sid,) for sid in excluded])
        db.executemany('DELETE FROM sense_preferences WHERE sense_id=?',[(sid,) for sid in excluded])
        db.execute('INSERT INTO senses SELECT * FROM original.senses WHERE id IN (SELECT sense_id FROM terms)')
        db.commit(); db.execute('ATTACH DATABASE ? AS direct',(str(direct),))
        db.execute('INSERT INTO direct_translations SELECT * FROM direct.direct_translations WHERE src_lang=?',(code,))
        db.commit(); db.execute('DETACH DATABASE direct')
        # Literal omissions of apostrophes need an indexed lookup independent of prefix matching.
        if code=='en':
            contractions=json.loads((ROOT/'assets/contractions.json').read_text(encoding='utf-8'))['words']
            for word in contractions:
                db.execute('INSERT OR IGNORE INTO readings VALUES(?,?,?,?,?)',(code,word,word,key(word),100))
        publish(code,db,path,'CC BY-SA 4.0',json.loads((ROOT/'docs/lexicon-sources.json').read_text(encoding='utf-8')))
    if options.new_scripts or options.only_new: scripts()
    for code,pack in catalog.items(): pack['url']=BASE+code+'.sqlite.gz'
    # Owner budget (22 Nov 2026): the direct tables may grow the word packs by at most 25%.
    if not options.only_new:
        existing=[c for c in CODES+added if c in previous]  # packs of the current catalog
        before=sum(previous[c]['database_bytes'] for c in existing); after=sum(catalog[c]['database_bytes'] for c in existing)
        before_gz=sum(previous[c]['compressed_bytes'] for c in existing); after_gz=sum(catalog[c]['compressed_bytes'] for c in existing)
        growth=dict(database=round(after/before-1,4),compressed=round(after_gz/before_gz-1,4))
        print(json.dumps({'pack_growth':growth}),flush=True)
        (OUT/'growth.json').write_text(json.dumps(dict(growth,per_pack={c:round(catalog[c]['compressed_bytes']/previous[c]['compressed_bytes']-1,4) for c in existing}),indent=2)+'\n',encoding='utf-8')
        added=[c for c in added if c not in previous]
        if added:
            new_sizes={c:{k:catalog[c][k] for k in ('database_bytes','compressed_bytes','counts')} for c in added}
            (OUT/'new-languages.json').write_text(json.dumps(dict(growth_existing=growth,new_packs=new_sizes,
                new_compressed_total=sum(catalog[c]['compressed_bytes'] for c in added)),indent=2)+'\n',encoding='utf-8')
            print(json.dumps({'new_packs':new_sizes}),flush=True)
        # New pack languages are a separate size decision (no budget applies to them yet).
        elif max(growth.values())>0.25: raise SystemExit('Pack growth above the 25% budget: '+json.dumps(growth))
    text=json.dumps(dict(schema=PACK_SCHEMA,packs=catalog),ensure_ascii=False,indent=2)+'\n'
    (OUT/'language-packs.json').write_text(text,encoding='utf-8')
    # Unpublished candidate catalog for RELEASE (fallback URLs are added once it is published).
    (ROOT/f'docs/{RELEASE}-candidate.json').write_text(text,encoding='utf-8')
    # The app catalog may only point at RELEASE once that release is published.
    if options.write_catalog: (ROOT/'assets/language-packs.json').write_text(text,encoding='utf-8')
    (OUT/'sources.json').write_text(json.dumps(sources,indent=2)+'\n',encoding='utf-8')
