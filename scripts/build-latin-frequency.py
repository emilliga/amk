"""Build a Latin word-frequency list from the pinned Latin Wikipedia and Wikisource dumps.

Usage: python -I scripts/build-latin-frequency.py <source-cache>

There is no Latin subtitle corpus (FrequencyWords has no 'la'), so AMK counts word forms in the
article namespace of two Wikimedia dumps pinned in docs/new-language-sources-el-la.json:
  - Latin Wikisource: classical, medieval and church texts (mostly public domain);
  - Latin Wikipedia: modern prose (CC BY-SA 4.0).
Both are CC BY-SA 4.0 / GFDL as collections. Wikisource counts twice as much as Wikipedia, so
the list leans towards real Latin texts rather than encyclopedia names.

Markup is stripped roughly (templates, tables, references, tags, link targets). Words are
lowercased runs of Latin letters, macrons dropped. Writes <cache>/frequency/frequency-la-full.txt
as 'word count' lines, most frequent first (the FrequencyWords format), and records its SHA-256 in
the pin file.
"""
import bz2, collections, hashlib, json, pathlib, re, sys, unicodedata
import xml.etree.ElementTree as ET

ROOT = pathlib.Path(__file__).resolve().parents[1]
PINS = ROOT / 'docs/new-language-sources-el-la.json'
DUMP = '20261101'
WEIGHTS = {f'wikimedia/lawikisource-{DUMP}-pages-articles.xml.bz2': 2, f'wikimedia/lawiki-{DUMP}-pages-articles.xml.bz2': 1}
MIN_COUNT = 3

TEMPLATE = re.compile(r'\{\{[^{}]*\}\}')
TABLE = re.compile(r'\{\|.*?\|\}', re.S)
REF = re.compile(r'<ref[^>/]*/>|<ref[^>]*>.*?</ref>', re.S)
TAG = re.compile(r'<[^>]+>')
FILE = re.compile(r'\[\[(?:File|Fasciculus|Imago|Image|Categoria|Category|Media):[^\]]*\]\]', re.I)
LINK = re.compile(r'\[\[(?:[^|\]]*\|)?([^\]]*)\]\]')
EXTERNAL = re.compile(r'\[https?://[^\s\]]+\s*([^\]]*)\]')
WORD = re.compile(r"[^\W\d_]+")


def plain(text):
    text = REF.sub(' ', text)
    for _ in range(4):
        stripped = TEMPLATE.sub(' ', text)
        if stripped == text: break
        text = stripped
    text = TABLE.sub(' ', text); text = FILE.sub(' ', text)
    text = LINK.sub(r'\1', text); text = EXTERNAL.sub(r'\1', text); text = TAG.sub(' ', text)
    return text


def latin_word(token):
    token = ''.join(c for c in unicodedata.normalize('NFD', token.lower()) if not unicodedata.category(c).startswith('M'))
    return token if 1 < len(token) <= 30 and all('LATIN' in unicodedata.name(c, '') for c in token) else None


def main():
    cache = pathlib.Path(sys.argv[1])
    pins = json.loads(PINS.read_text(encoding='utf-8'))
    by_file = {x['file']: x for x in pins['sources']}
    counts = collections.Counter(); pages = collections.Counter()
    for name, weight in WEIGHTS.items():
        path = cache / name
        with path.open('rb') as f:
            if hashlib.file_digest(f, 'sha256').hexdigest() != by_file[name]['sha256']: raise SystemExit(f'Hash mismatch: {name}')
        namespace = None; ns = None
        for event, element in ET.iterparse(bz2.open(path), events=('end',)):
            tag = element.tag.rsplit('}', 1)[-1]
            if tag == 'ns': ns = element.text
            elif tag == 'text' and ns == '0' and element.text and not element.text.lstrip().lower().startswith('#redirect'):
                for token in WORD.findall(plain(element.text)):
                    value = latin_word(token)
                    if value: counts[value] += weight
                pages[name] += 1
            elif tag == 'page':
                element.clear(); ns = None
        print(json.dumps({'dump': name, 'pages': pages[name], 'forms': len(counts)}), flush=True)
    out = cache / 'frequency/frequency-la-full.txt'
    out.parent.mkdir(parents=True, exist_ok=True)
    lines = [f'{w} {c}' for w, c in sorted(counts.items(), key=lambda x: (-x[1], x[0])) if c >= MIN_COUNT]
    out.write_text('\n'.join(lines) + '\n', encoding='utf-8', newline='\n')
    with out.open('rb') as f: digest = hashlib.file_digest(f, 'sha256').hexdigest()
    record = {'kind': 'frequency', 'language': 'la', 'file': 'frequency/frequency-la-full.txt', 'bytes': out.stat().st_size,
              'sha256': digest, 'derived_from': sorted(WEIGHTS), 'generator': 'scripts/build-latin-frequency.py',
              'weights': WEIGHTS, 'min_count': MIN_COUNT, 'forms': len(lines),
              'license': 'CC BY-SA 4.0 (counts derived from Latin Wikipedia and Wikisource)'}
    pins['sources'] = [x for x in pins['sources'] if x['file'] != record['file']] + [record]
    PINS.write_text(json.dumps(pins, ensure_ascii=False, indent=1) + '\n', encoding='utf-8')
    print(json.dumps({'output': str(out), 'forms': len(lines), 'sha256': digest, 'top': lines[:15]}, ensure_ascii=False))


if __name__ == '__main__':
    main()
