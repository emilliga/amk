"""Fetch the pinned Turkish frequency list into an external frequency cache."""
import hashlib,json,pathlib,sys,urllib.request
root=pathlib.Path(__file__).resolve().parents[1]
source=json.loads((root/'docs/turkish-frequency-source.json').read_text(encoding='utf-8'))
cache=pathlib.Path(sys.argv[1]).resolve();cache.mkdir(parents=True,exist_ok=True)
target=cache/source['file']
if not target.exists():
 with urllib.request.urlopen(urllib.request.Request(source['url'],headers={'User-Agent':'AMK-lexicon/1.0'}),timeout=180) as response:target.write_bytes(response.read())
with target.open('rb') as f:assert hashlib.file_digest(f,'sha256').hexdigest()==source['sha256'],'Turkish source hash changed'
print('Turkish frequency snapshot verified')
