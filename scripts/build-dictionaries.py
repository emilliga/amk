"""Build the offline SQLite asset from locally downloaded, attributed sources.

Usage: python scripts/build-dictionaries.py <source-cache-directory>
Downloads are deliberately separate; preserve upstream source archive checksums.
"""
import gzip, hashlib, json, pathlib, re, sqlite3, sys, tarfile, unicodedata
import xml.etree.ElementTree as ET

root=pathlib.Path(__file__).resolve().parents[1]
cache=pathlib.Path(sys.argv[1])
asset=root/'assets'/'dictionaries.sqlite'
asset.parent.mkdir(exist_ok=True)
licenses=root/'assets'/'licenses'
licenses.mkdir(exist_ok=True)

def fold(s):
    return ''.join(c for c in unicodedata.normalize('NFD',s.lower()) if unicodedata.category(c)!='Mn').replace('ß','ss')
def word(s):
    return 0<len(s)<=48 and any(c.isalpha() for c in s) and all(c.isalpha() or c in "'’-" for c in s)
def text(e): return ' '.join(''.join(e.itertext()).split())
def tag(e): return e.tag.rsplit('}',1)[-1]

if asset.exists(): asset.unlink()
con=sqlite3.connect(asset)
con.executescript('''
PRAGMA journal_mode=OFF; PRAGMA synchronous=OFF;
CREATE TABLE vocabulary(language TEXT,word TEXT,folded TEXT,rank INTEGER,PRIMARY KEY(language,word));
CREATE TABLE translations(language TEXT,word TEXT,folded TEXT,english TEXT,priority INTEGER,
 PRIMARY KEY(language,word,english));
CREATE TABLE metadata(key TEXT PRIMARY KEY,value TEXT);
''')
counts={}
for lang in ['es','en','de','fr','it','hu','pt']:
    rows=[]
    full=cache/f'frequency-{lang}-full.txt'
    source=full if full.exists() else cache/f'frequency-{lang}.txt'
    for rank,line in enumerate(source.read_text(encoding='utf-8').splitlines()):
        value=line.rsplit(' ',1)[0]
        if word(value): rows.append((lang,value,fold(value),rank+1))
        if len(rows)>=100000:break
    con.executemany('INSERT OR IGNORE INTO vocabulary VALUES(?,?,?,?)',rows)
    counts[lang]=con.execute('SELECT COUNT(*) FROM vocabulary WHERE language=?',(lang,)).fetchone()[0]

mapping={'eng-deu':'de','eng-fra':'fr','eng-ita':'it','eng-hun':'hu','eng-por':'pt','eng-spa':'es'}
translation_counts={}
for name,lang in mapping.items():
    print('Parsing',name,flush=True)
    rows=[]
    with tarfile.open(cache/(name+'.tar.xz')) as archive:
        copy=next(m for m in archive if m.name.rsplit('/',1)[-1]=='COPYING')
        (licenses/(name+'-COPYING.txt')).write_bytes(archive.extractfile(copy).read())
        member=next(m for m in archive.getmembers() if m.name.endswith(name+'.tei'))
        with archive.extractfile(member) as stream:
            for _,e in ET.iterparse(stream,events=('end',)):
                if tag(e)=='teiHeader':
                    (licenses/(name+'-header.xml')).write_bytes(ET.tostring(e,encoding='utf-8'))
                    e.clear()
                elif tag(e)=='entry':
                    heads=[text(o).strip().lower() for f in e if tag(f)=='form' for o in f if tag(o)=='orth']
                    quotes=[text(q) for cit in e.iter() if tag(cit)=='cit' and cit.attrib.get('type')=='trans' for q in cit if tag(q)=='quote']
                    for head in heads:
                        if not word(head):continue
                        for value in quotes:
                            if not value or len(value)>80 or '\t' in value or '\n' in value:continue
                            rows.append((lang,value,fold(value),head,1))
                    if len(rows)>10000:
                        con.executemany('INSERT OR IGNORE INTO translations VALUES(?,?,?,?,?)',rows); rows=[]
                    e.clear()
    con.executemany('INSERT OR IGNORE INTO translations VALUES(?,?,?,?,?)',rows)
    translation_counts[lang]=con.execute('SELECT COUNT(*) FROM translations WHERE language=?',(lang,)).fetchone()[0]
    con.commit()

# Explicit common concepts keep the initial demo predictable and distinguish homonyms.
# Column order is English, Spanish, German, French, Italian, Hungarian, Portuguese.
concepts='''tomorrow|mañana|morgen|demain|domani|holnap|amanhã
morning|mañana|Morgen|matin|mattina|reggel|manhã
hello|hola|hallo|bonjour|ciao|szia|olá
thanks|gracias|danke|merci|grazie|köszönöm|obrigado
coffee|café|Kaffee|café|caffè|kávé|café
water|agua|Wasser|eau|acqua|víz|água
bread|pan|Brot|pain|pane|kenyér|pão
friend|amigo|Freund|ami|amico|barát|amigo
house|casa|Haus|maison|casa|ház|casa
today|hoy|heute|aujourd’hui|oggi|ma|hoje
night|noche|Nacht|nuit|notte|éjszaka|noite
yes|sí|ja|oui|sì|igen|sim
no|no|nein|non|no|nem|não
love|amor|Liebe|amour|amore|szerelem|amor
book|libro|Buch|livre|libro|könyv|livro
school|escuela|Schule|école|scuola|iskola|escola
work|trabajo|Arbeit|travail|lavoro|munka|trabalho
time|tiempo|Zeit|temps|tempo|idő|tempo
year|año|Jahr|année|anno|év|ano
child|niño|Kind|enfant|bambino|gyerek|criança
goodbye|adiós|tschüss|au revoir|arrivederci|viszlát|adeus
please|por favor|bitte|s’il vous plaît|per favore|kérlek|por favor
street|calle|Straße|rue|strada|utca|rua
beautiful|hermoso|schön|beau|bello|szép|bonito
world|mundo|Welt|monde|mondo|világ|mundo'''
for line in concepts.splitlines():
    values=line.split('|')
    for lang,value in zip(['en','es','de','fr','it','hu','pt'],values):
        con.execute('INSERT OR REPLACE INTO translations VALUES(?,?,?,?,0)',(lang,value,fold(value),values[0]))

con.executescript('''
CREATE INDEX vocabulary_prefix ON vocabulary(language,folded,rank);
CREATE INDEX vocabulary_folded ON vocabulary(folded);
CREATE INDEX translation_lookup ON translations(language,folded,priority);
CREATE INDEX translation_folded ON translations(folded);
CREATE INDEX translation_pivot ON translations(english,language,priority);
''')
manifest={
 'vocabulary_counts':counts,'translation_rows':translation_counts,
 'sources':json.loads((cache/'downloads.json').read_text(encoding='utf-8')),
 'notice':'Frequency lists include colloquial language, proper names and offensive terms. Coverage is not exhaustive. Translations are dictionary alternatives; non-English pairs use an English pivot and may not share the same sense.'
}
for src in manifest['sources']:
    src['sha256']=hashlib.sha256((cache/src['file']).read_bytes()).hexdigest()
con.execute('INSERT INTO metadata VALUES(?,?)',('manifest',json.dumps(manifest,ensure_ascii=False)))
con.commit();con.execute('VACUUM');con.close()
(licenses/'frequency-README.md').write_bytes((cache/'frequency-README.md').read_bytes())
(root/'docs'/'dictionary-manifest.json').write_text(json.dumps(manifest,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
print(json.dumps({'vocabulary':counts,'translations':translation_counts,'database_bytes':asset.stat().st_size}))
with asset.open('rb') as source, (asset.parent/'dictionaries.sqlite.gz').open('wb') as output:
    with gzip.GzipFile(fileobj=output,mode='wb',mtime=0) as compressed:
        while chunk:=source.read(1024*1024):compressed.write(chunk)
asset.unlink()
