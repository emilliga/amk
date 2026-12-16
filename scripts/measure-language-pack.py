"""Measure a disposable EN/ES pack prototype: python scripts/measure-language-pack.py <empty-output-directory>. Never used as a runtime pack."""
from pathlib import Path
import sqlite3,gzip,json,hashlib,sys
root=Path(__file__).resolve().parents[1];folder=Path(sys.argv[1]);folder.mkdir(parents=True,exist_ok=True)
if (folder/'en-es.sqlite').exists():raise SystemExit('Use an empty output directory for this disposable measurement.')
db=sqlite3.connect((folder/'en-es.sqlite').as_posix())
db.execute('ATTACH DATABASE ? AS source',((root/'build/lexicon/dictionary.sqlite').as_posix(),))
db.executescript('PRAGMA journal_mode=OFF; PRAGMA synchronous=OFF;')
for name,sql in db.execute("SELECT name,sql FROM source.sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%'").fetchall():
 db.execute(sql)
 if name=='senses':where="id IN (SELECT sense_id FROM source.terms WHERE language='es')"
 elif name=='terms':where="language IN ('en','es') AND sense_id IN (SELECT id FROM main.senses)"
 elif name in {'vocabulary','capitalization','native_pos','etymologies','inflections'}:where="language IN ('en','es')"
 elif name=='sense_preferences':where="language IN ('en','es')"
 else:where='1=1'
 db.execute('INSERT INTO main.'+name+' SELECT * FROM source.'+name+' WHERE '+where);db.commit()
for sql, in db.execute("SELECT sql FROM source.sqlite_master WHERE type='index' AND sql IS NOT NULL").fetchall():db.execute(sql)
db.commit();db.execute('VACUUM');assert db.execute('PRAGMA integrity_check').fetchone()[0]=='ok';db.close()
p=folder/'en-es.sqlite';compressed=folder/'en-es.sqlite.gz'
with p.open('rb') as f,compressed.open('wb') as o:
 with gzip.GzipFile(fileobj=o,mode='wb',mtime=0,compresslevel=6) as z:
  while b:=f.read(1048576):z.write(b)
base=json.loads((root/'docs/lexicon-manifest.json').read_text(encoding='utf-8'))
result={'scope':'Desktop prototype: English + Spanish records and senses with a Spanish equivalent, retaining corresponding English terms. Same indexes. Not an installable pack; metadata intentionally not rebuilt.','full_database_bytes':base['database_bytes'],'full_compressed_bytes':base['compressed_bytes'],'prototype_database_bytes':p.stat().st_size,'prototype_compressed_bytes':compressed.stat().st_size,'integrity':'ok','limitation':'No phone latency/memory tests. Selecting other languages requires rebuilding/replacing packs and preserving sense references, licenses, offline first-use and migration handling. Prototype is excluded from Git and distribution.'}
(root/'docs/language-pack-study.json').write_text(json.dumps(result,indent=2)+'\n',encoding='utf-8');print(json.dumps(result))
