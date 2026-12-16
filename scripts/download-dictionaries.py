"""Download pinned offline dictionary sources; verify checksums before building.

python scripts/download-dictionaries.py <cache-directory>
python scripts/build-dictionaries.py <cache-directory>
"""
import concurrent.futures,hashlib,json,pathlib,sys,urllib.request
root=pathlib.Path(__file__).resolve().parents[1]
cache=pathlib.Path(sys.argv[1]).resolve();cache.mkdir(parents=True,exist_ok=True)
sources=json.loads((root/'docs'/'dictionary-manifest.json').read_text(encoding='utf-8'))['sources']
def download(item):
    target=cache/item['file']
    if not target.exists():
        req=urllib.request.Request(item['url'],headers={'User-Agent':'AMK-offline-dictionary-builder/0.2'})
        with urllib.request.urlopen(req,timeout=180) as response:target.write_bytes(response.read())
    if hashlib.sha256(target.read_bytes()).hexdigest()!=item['sha256']:
        raise ValueError('Source checksum mismatch: '+item['file'])
    return item['file']
with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:
    for filename in pool.map(download,sources):print(filename,flush=True)
(cache/'downloads.json').write_text(json.dumps(sources,ensure_ascii=False,indent=2),encoding='utf-8')
