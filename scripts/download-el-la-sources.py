"""Fetch the Greek (el) and Latin (la) pack sources into the source cache, pinned by SHA-256.

Usage: python -I scripts/download-el-la-sources.py <cache-directory> [--update-pins]

Writes docs/new-language-sources-el-la.json. Once it exists, a download whose hash differs from
its pin is rejected unless --update-pins is given (a deliberate, reviewed refresh).

Sources:
- Kaikki/Wiktextract: the native Greek Wiktionary extract, and the English-Wiktionary Greek and
  Latin files (CC BY-SA 4.0 / GFDL).
- FrequencyWords (OpenSubtitles 2018, CC BY-SA 4.0) for Greek. There is no Latin subtitle list.
- Latin frequency: the Latin Wikipedia and Latin Wikisource article dumps of 1 November 2026
  (CC BY-SA 4.0 / GFDL; Wikisource texts are mostly public domain). scripts/build-latin-frequency.py
  turns them into frequency/frequency-la-full.txt, which is pinned here too.
- OPUS OpenSubtitles v2018 alignment dictionaries for el and the 12 pack languages (ranking only).
- FreeDict ell-* / *-ell and lat-* / *-lat dictionaries; ell-eng and lat-eng are held out for evaluation.
"""
import concurrent.futures, datetime, hashlib, json, pathlib, sys, urllib.request

root = pathlib.Path(__file__).resolve().parents[1]
cache = pathlib.Path(sys.argv[1]).resolve()
update = '--update-pins' in sys.argv
pins_path = root / 'docs/new-language-sources-el-la.json'
pins = {x['file']: x for x in json.loads(pins_path.read_text(encoding='utf-8'))['sources']} if pins_path.exists() else {}
AGENT = 'AMK-offline-dictionary/2.0'
WIKT = 'CC BY-SA 4.0 / GFDL (Wiktionary)'
PACK = ['en', 'es', 'de', 'fr', 'it', 'hu', 'pt', 'tr', 'ru', 'pl', 'nl', 'cs']
DUMP = '20261101'

items = [
    {'kind': 'native-wiktionary', 'language': 'el', 'file': 'kaikki/el-extract.jsonl.gz', 'edition': 'Greek Wiktionary',
     'url': 'https://kaikki.org/dictionary/downloads/el/el-extract.jsonl.gz', 'license': WIKT},
    {'kind': 'english-wiktionary', 'language': 'el', 'file': 'kaikki/en-el.jsonl.gz',
     'url': 'https://kaikki.org/dictionary/Greek/kaikki.org-dictionary-Greek.jsonl.gz', 'license': WIKT},
    {'kind': 'english-wiktionary', 'language': 'la', 'file': 'kaikki/en-la.jsonl.gz',
     'url': 'https://kaikki.org/dictionary/Latin/kaikki.org-dictionary-Latin.jsonl.gz', 'license': WIKT},
    {'kind': 'frequency', 'language': 'el', 'file': 'frequency/frequency-el-full.txt',
     'url': 'https://raw.githubusercontent.com/hermitdave/FrequencyWords/master/content/2018/el/el_full.txt',
     'license': 'CC BY-SA 4.0 (FrequencyWords, OpenSubtitles 2018)'},
    {'kind': 'frequency-corpus', 'language': 'la', 'file': f'wikimedia/lawiki-{DUMP}-pages-articles.xml.bz2',
     'url': f'https://dumps.wikimedia.org/lawiki/{DUMP}/lawiki-{DUMP}-pages-articles.xml.bz2', 'license': 'CC BY-SA 4.0 / GFDL (Wikipedia)'},
    {'kind': 'frequency-corpus', 'language': 'la', 'file': f'wikimedia/lawikisource-{DUMP}-pages-articles.xml.bz2',
     'url': f'https://dumps.wikimedia.org/lawikisource/{DUMP}/lawikisource-{DUMP}-pages-articles.xml.bz2',
     'license': 'CC BY-SA 4.0 / GFDL (Wikisource; most texts public domain)'},
]
for code in PACK:
    a, b = sorted(['el', code])
    items.append({'kind': 'opus-alignment', 'language': 'el', 'target': code, 'file': f'opus/{a}-{b}.dic.gz',
                  'url': f'https://object.pouta.csc.fi/OPUS-OpenSubtitles/v2018/dic/{a}-{b}.dic.gz', 'license': 'OPUS (ranking counts only)'})
FREEDICT = {'ell-eng': '2025.11.23', 'ell-deu': '2025.11.23', 'ell-fra': '2025.11.23', 'ell-ita': '2024.10.10', 'ell-pol': '2022.11.18',
            'ell-por': '2025.11.23', 'ell-rus': '2024.10.10', 'ell-spa': '2023.05.29', 'ell-tur': '2025.11.23', 'ell-ces': '2025.11.23',
            'ell-nld': '2025.11.23', 'ell-lat': '2022.04.06', 'deu-ell': '2025.11.23', 'fra-ell': '2025.11.23', 'ita-ell': '2025.11.23',
            'nld-ell': '2025.11.23', 'pol-ell': '2025.11.23', 'eng-ell': '0.1.1',
            'lat-eng': '0.1.2', 'lat-deu': '1.0.3', 'eng-lat': '0.1.2', 'fra-lat': '2025.11.23', 'nld-lat': '2024.10.10'}
for name, version in FREEDICT.items():
    items.append({'kind': 'freedict', 'file': f'freedict/{name}.src.tar.xz', 'version': version,
                  'url': f'https://download.freedict.org/dictionaries/{name}/{version}/freedict-{name}-{version}.src.tar.xz',
                  'license': 'See archive COPYING (GPL/CC BY-SA per dictionary)'})


def fetch(item):
    path = cache / item['file']
    path.parent.mkdir(parents=True, exist_ok=True)
    temp = path.with_suffix(path.suffix + '.download')
    modified = pins.get(item['file'], {}).get('last_modified')
    if not path.exists():
        request = urllib.request.Request(item['url'], headers={'User-Agent': AGENT})
        try:
            with urllib.request.urlopen(request, timeout=300) as response, temp.open('wb') as out:
                if response.status != 200: raise RuntimeError(f"HTTP {response.status}")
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
    downloaded = pinned.get('downloaded') if pinned else datetime.datetime.now(datetime.timezone.utc).strftime('%Y-%m-%dT%H:%M:%SZ')
    return {**item, 'bytes': path.stat().st_size, 'sha256': digest, 'last_modified': modified, 'downloaded': downloaded}


with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:
    results = list(pool.map(fetch, items))
derived = pins.get('frequency/frequency-la-full.txt')
missing = [r for r in results if 'missing' in r]
pins_path.write_text(json.dumps({
    'description': 'Sources of the Greek and Latin packs (language-packs-v6 candidate). OPUS counts only rank candidates.',
    'sources': [r for r in results if 'missing' not in r] + ([derived] if derived else []),
    'unavailable': [{'file': r['file'], 'url': r['url'], 'error': r['missing']} for r in missing],
}, ensure_ascii=False, indent=1) + '\n', encoding='utf-8')
print(json.dumps({'complete': True, 'sources': len(results) - len(missing), 'unavailable': len(missing)}), flush=True)
