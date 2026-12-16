"""Fetch the sources for AMK's direct per-pair dictionary into a cache outside the checkout.

Usage: python -I scripts/download-direct-sources.py <cache-directory> [--update-pins]

Sources (all pinned by SHA-256 in docs/direct-sources.json):
- Kaikki/Wiktextract raw dumps of the native Spanish, German, French, Italian,
  Portuguese and Turkish Wiktionaries (X->Y translation tables on native headwords).
- Kaikki English-Wiktionary per-language files (English glosses on foreign headwords).
- FreeDict X->EN and X->Y source archives (TEI).
- OPUS OpenSubtitles v2018 word-alignment dictionaries (ranking counts only).

Once docs/direct-sources.json exists, a download whose hash differs is rejected
unless --update-pins is given (a deliberate, reviewed source refresh).
"""
import concurrent.futures, hashlib, itertools, json, pathlib, sys, urllib.request

root = pathlib.Path(__file__).resolve().parents[1]
cache = pathlib.Path(sys.argv[1]).resolve()
update = '--update-pins' in sys.argv
pins_path = root / 'docs/direct-sources.json'
pins = {x['file']: x for x in json.loads(pins_path.read_text(encoding='utf-8'))['sources']} if pins_path.exists() else {}
AGENT = 'AMK-offline-dictionary/2.0 (+https://github.com/emilliga/adaptive-multilingual-keyboard)'
CODES = ['en', 'es', 'de', 'fr', 'it', 'hu', 'pt', 'tr']
NAMES = {'en': 'English', 'es': 'Spanish', 'de': 'German', 'fr': 'French', 'it': 'Italian',
         'hu': 'Hungarian', 'pt': 'Portuguese', 'tr': 'Turkish'}
ISO3 = {'en': 'eng', 'es': 'spa', 'de': 'deu', 'fr': 'fra', 'it': 'ita', 'hu': 'hun', 'pt': 'por', 'tr': 'tur'}
WIKT = 'CC BY-SA 4.0 / GFDL (Wiktionary)'

items = []
for code in ['es', 'de', 'fr', 'it', 'pt', 'tr']:
    items.append({'kind': 'native-wiktionary', 'language': code, 'file': f'kaikki/{code}-extract.jsonl.gz',
                  'url': f'https://kaikki.org/dictionary/downloads/{code}/{code}-extract.jsonl.gz',
                  'edition': f'{NAMES[code]} Wiktionary', 'license': WIKT,
                  'page': f'https://kaikki.org/{code}wiktionary/'})
for code in CODES[1:]:
    name = NAMES[code]
    items.append({'kind': 'english-wiktionary-glosses', 'language': code, 'file': f'kaikki/en-{code}.jsonl.gz',
                  'url': f'https://kaikki.org/dictionary/{name}/kaikki.org-dictionary-{name}.jsonl.gz',
                  'edition': 'English Wiktionary', 'license': WIKT,
                  'page': f'https://kaikki.org/dictionary/{name}/index.html'})
# FreeDict: only dictionaries whose source and target are both AMK languages.
freedict = json.loads(urllib.request.urlopen(urllib.request.Request(
    'https://freedict.org/freedict-database.json', headers={'User-Agent': AGENT}), timeout=120).read())
reverse = {v: k for k, v in ISO3.items()}
for entry in freedict:
    name = entry.get('name', '')
    if '-' not in name: continue
    a, b = name.split('-', 1)
    if a not in reverse or b not in reverse or a == 'eng': continue  # eng-XXX is the legacy pipeline
    src = [r for r in entry.get('releases', []) if r.get('platform') == 'src']
    if not src: continue
    release = src[0]
    items.append({'kind': 'freedict', 'language': reverse[a], 'target': reverse[b], 'file': f'freedict/{name}.src.tar.xz',
                  'url': release['URL'], 'version': release.get('version', ''), 'headwords': entry.get('headwords'),
                  'license': 'See archive COPYING (GPL/CC BY-SA per dictionary)',
                  'page': f'https://freedict.org/downloads/#{name}'})
for a, b in itertools.combinations(sorted(CODES), 2):
    items.append({'kind': 'opus-alignment', 'language': a, 'target': b, 'file': f'opus/{a}-{b}.dic.gz',
                  'url': f'https://object.pouta.csc.fi/OPUS-OpenSubtitles/v2018/dic/{a}-{b}.dic.gz',
                  'license': 'OPUS OpenSubtitles v2018 (opensubtitles.org); ranking signal only, not redistributed',
                  'page': 'https://opus.nlpl.eu/OpenSubtitles/corpus/version/OpenSubtitles'})


def fetch(item):
    path = cache / item['file']
    path.parent.mkdir(parents=True, exist_ok=True)
    temp = path.with_suffix(path.suffix + '.download')
    modified = pins.get(item['file'], {}).get('last_modified')
    if not path.exists():
        request = urllib.request.Request(item['url'], headers={'User-Agent': AGENT})
        try:
            with urllib.request.urlopen(request, timeout=300) as response, temp.open('wb') as out:
                if response.status != 200: raise RuntimeError(f"{item['file']}: HTTP {response.status}")
                modified = response.headers.get('Last-Modified')
                while chunk := response.read(1 << 20): out.write(chunk)
        except Exception as error:
            temp.unlink(missing_ok=True)
            return {**item, 'missing': str(error)}
        temp.replace(path)
    with path.open('rb') as f: digest = hashlib.file_digest(f, 'sha256').hexdigest()
    pinned = pins.get(item['file'])
    if pinned and pinned.get('sha256') and pinned['sha256'] != digest and not update:
        raise RuntimeError(f"Pinned source changed: {item['file']} (use --update-pins after review)")
    print(json.dumps({'ok': item['file'], 'bytes': path.stat().st_size}), flush=True)
    return {**item, 'bytes': path.stat().st_size, 'sha256': digest, 'last_modified': modified}


with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:
    results = list(pool.map(fetch, items))
missing = [r for r in results if 'missing' in r]
pins_path.write_text(json.dumps({
    'schema': 1,
    'note': 'Sources of the direct per-pair dictionary. OPUS counts only rank candidates; they never add translations.',
    'sources': [r for r in results if 'missing' not in r],
    'unavailable': [{'file': r['file'], 'url': r['url'], 'error': r['missing']} for r in missing],
}, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
print(json.dumps({'complete': True, 'sources': len(results) - len(missing), 'unavailable': len(missing)}), flush=True)
