"""Fetch pinned Kaikki/Wiktionary snapshots outside the source checkout.
First import records hashes; subsequent imports verify the versioned manifest.
"""
import concurrent.futures,hashlib,json,pathlib,sys,urllib.request
root=pathlib.Path(__file__).resolve().parents[1]
cache=pathlib.Path(sys.argv[1]).resolve();cache.mkdir(parents=True,exist_ok=True)
manifest=root/'docs/lexicon-sources.json'
langs={'en':'English','fr':'French','es':'Spanish','de':'German','it':'Italian','hu':'Hungarian','pt':'Portuguese','tr':'Turkish'}
pinned=json.loads(manifest.read_text(encoding='utf-8')) if manifest.exists() else []
by_code={x['code']:x for x in pinned}
def get(code):
 name=langs[code];url=f'https://kaikki.org/dictionary/{name}/kaikki.org-dictionary-{name}.jsonl.gz?amk-snapshot=20261014'
 file=cache/f'kaikki-{code}.jsonl.gz';temp=cache/f'kaikki-{code}.download'
 if not file.exists():
  req=urllib.request.Request(url,headers={'User-Agent':'AMK-offline-lexicon/1.0 (+https://github.com/emilliga/adaptive-multilingual-keyboard)'})
  with urllib.request.urlopen(req,timeout=180) as response,temp.open('wb') as out:
   if response.status!=200:raise RuntimeError(f'Unexpected partial download {code}: {response.status}')
   modified=response.headers.get('Last-Modified')
   while chunk:=response.read(1024*1024):out.write(chunk)
  temp.replace(file)
 else:modified=by_code.get(code,{}).get('last_modified')
 digest=hashlib.file_digest(file.open('rb'),'sha256').hexdigest()
 if code in by_code and digest!=by_code[code]['sha256']:raise RuntimeError('Snapshot hash changed: '+code)
 result={'code':code,'language':name,'file':file.name,'url':url,'bytes':file.stat().st_size,'sha256':digest,'last_modified':modified,'edition':'English Wiktionary','dump_date':'2026-09-02','extraction_date':'2026-10-03','license':'CC BY-SA 4.0','page':'https://kaikki.org/dictionary/'+name+'/index.html'}
 print(json.dumps({'downloaded':code,'bytes':result['bytes']}),flush=True);return result
with concurrent.futures.ThreadPoolExecutor(max_workers=3) as pool:items=list(pool.map(get,langs))
manifest.write_text(json.dumps(items,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
print('Snapshot downloads and SHA-256 verification complete',flush=True)
