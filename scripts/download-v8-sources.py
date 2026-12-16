"""Fetch the Hindi (hi), Sanskrit (sa) and Japanese (ja) sources of language-packs-v8, pinned by SHA-256.

Usage: python -I scripts/download-v8-sources.py <cache-directory> [--update-pins]

Writes docs/new-language-sources-v8.json. Once it exists, a download whose hash differs from its
pin is rejected unless --update-pins is given (a deliberate, reviewed refresh).

Sources (owner approval of the downloads: 1 December 2026, relayed by the planning session):
- Kaikki/Wiktextract: the English-Wiktionary Hindi, Sanskrit and Japanese files, and the native
  Japanese Wiktionary extract (CC BY-SA 4.0 / GFDL).
- JMdict (full, multilingual glosses; EDRDG, CC BY-SA 4.0): ja->de/fr/ru/es/hu/nl glosses and the
  nfXX/news/ichi/spec frequency bands.
- FrequencyWords (OpenSubtitles 2018, CC BY-SA 4.0) for Hindi and Japanese. There is none for Sanskrit.
- Hindi and Sanskrit Wikipedia article dumps of 1 November 2026 (CC BY-SA 4.0 / GFDL), for word counts.
- OPUS OpenSubtitles v2018 alignment dictionaries for hi and ja with the pack languages (ranking only).
"""
import concurrent.futures, datetime, hashlib, json, pathlib, sys, urllib.request

root = pathlib.Path(__file__).resolve().parents[1]
cache = pathlib.Path(sys.argv[1]).resolve()
update = '--update-pins' in sys.argv
pins_path = root / 'docs/new-language-sources-v8.json'
pins = {x['file']: x for x in json.loads(pins_path.read_text(encoding='utf-8'))['sources']} if pins_path.exists() else {}
AGENT = 'AMK-offline-dictionary/2.0'
WIKT = 'CC BY-SA 4.0 / GFDL (Wiktionary)'
PACK = ['en', 'es', 'de', 'fr', 'it', 'hu', 'pt', 'tr', 'ru', 'pl', 'nl', 'cs', 'el']
DUMP = '20261101'
FREQ = 'CC BY-SA 4.0 (FrequencyWords, OpenSubtitles 2018)'

items = [
    {'kind': 'english-wiktionary', 'language': 'hi', 'file': 'kaikki/en-hi.jsonl.gz',
     'url': 'https://kaikki.org/dictionary/Hindi/kaikki.org-dictionary-Hindi.jsonl.gz', 'license': WIKT},
    {'kind': 'english-wiktionary', 'language': 'sa', 'file': 'kaikki/en-sa.jsonl.gz',
     'url': 'https://kaikki.org/dictionary/Sanskrit/kaikki.org-dictionary-Sanskrit.jsonl.gz', 'license': WIKT},
    {'kind': 'english-wiktionary', 'language': 'ja', 'file': 'kaikki/en-ja.jsonl.gz',
     'url': 'https://kaikki.org/dictionary/Japanese/kaikki.org-dictionary-Japanese.jsonl.gz', 'license': WIKT},
    {'kind': 'native-wiktionary', 'language': 'ja', 'file': 'kaikki/ja-extract.jsonl.gz', 'edition': 'Japanese Wiktionary',
     'url': 'https://kaikki.org/dictionary/downloads/ja/ja-extract.jsonl.gz', 'license': WIKT},
    {'kind': 'dictionary', 'language': 'ja', 'file': 'jmdict/JMdict.gz',
     'url': 'https://www.edrdg.org/pub/Nihongo/JMdict.gz', 'license': 'CC BY-SA 4.0 (JMdict / EDRDG)'},
    {'kind': 'frequency', 'language': 'hi', 'file': 'frequency/frequency-hi-full.txt',
     'url': 'https://raw.githubusercontent.com/hermitdave/FrequencyWords/master/content/2018/hi/hi_full.txt', 'license': FREQ},
    {'kind': 'frequency', 'language': 'ja', 'file': 'frequency/frequency-ja-full.txt',
     'url': 'https://raw.githubusercontent.com/hermitdave/FrequencyWords/master/content/2018/ja/ja_full.txt', 'license': FREQ},
]
for code in ('hi', 'sa'):
    items.append({'kind': 'frequency-corpus', 'language': code, 'file': f'wikimedia/{code}wiki-{DUMP}-pages-articles.xml.bz2',
                  'url': f'https://dumps.wikimedia.org/{code}wiki/{DUMP}/{code}wiki-{DUMP}-pages-articles.xml.bz2',
                  'license': 'CC BY-SA 4.0 / GFDL (Wikipedia)'})
for new in ('hi', 'ja'):
    for code in PACK + (['ja'] if new == 'hi' else []):
        a, b = sorted([new, code])
        items.append({'kind': 'opus-alignment', 'language': new, 'target': code, 'file': f'opus/{a}-{b}.dic.gz',
                      'url': f'https://object.pouta.csc.fi/OPUS-OpenSubtitles/v2018/dic/{a}-{b}.dic.gz', 'license': 'OPUS (ranking counts only)'})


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
derived = [x for x in pins.values() if x.get('kind') == 'derived-frequency']
missing = [r for r in results if 'missing' in r]
pins_path.write_text(json.dumps({
    'description': 'Sources of the Hindi, Sanskrit and Japanese packs (language-packs-v8 candidate). OPUS counts only rank candidates.',
    'sources': [r for r in results if 'missing' not in r] + derived,
    'unavailable': [{'file': r['file'], 'url': r['url'], 'error': r['missing']} for r in missing],
}, ensure_ascii=False, indent=1) + '\n', encoding='utf-8')
print(json.dumps({'complete': True, 'sources': len(results) - len(missing), 'unavailable': len(missing)}), flush=True)
