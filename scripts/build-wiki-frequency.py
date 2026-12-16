"""Hindi and Sanskrit word-frequency lists from the pinned Wikipedia dumps (language-packs-v8).

Usage: python -I scripts/build-wiki-frequency.py <source-cache>

FrequencyWords has a small Hindi subtitle list (about 21k forms) and no Sanskrit one, so AMK counts
word forms in the article namespace of the Hindi and Sanskrit Wikipedia dumps of 1 November 2026,
pinned in docs/new-language-sources-v8.json (CC BY-SA 4.0 / GFDL). Markup is stripped as in
build-latin-frequency.py. A word is a run of Devanagari letters and signs (U+0900-U+0963,
U+0971-U+097F) plus ZWJ/ZWNJ; digits, danda and Latin text are separators. Forms seen fewer than
MIN_COUNT times are dropped.

Writes <cache>/frequency/frequency-<code>-wiki.txt as 'word count' lines, most frequent first (the
FrequencyWords format), and records each as a derived source in the pin file.
"""
import bz2, collections, hashlib, json, pathlib, re, sys, unicodedata
import xml.etree.ElementTree as ET

ROOT = pathlib.Path(__file__).resolve().parents[1]
PINS = ROOT / 'docs/new-language-sources-v8.json'
DUMP = '20261101'
MIN_COUNT = 3
DEVANAGARI = re.compile('[ऀ-ॣॱ-ॿ‌‍]+')

TEMPLATE = re.compile(r'\{\{[^{}]*\}\}')
TABLE = re.compile(r'\{\|.*?\|\}', re.S)
REF = re.compile(r'<ref[^>/]*/>|<ref[^>]*>.*?</ref>', re.S)
TAG = re.compile(r'<[^>]+>')
FILE = re.compile(r'\[\[(?:File|Image|Category|Media|चित्र|श्रेणी|चित्रम्|वर्गः|सञ्चिका):[^\]]*\]\]', re.I)
LINK = re.compile(r'\[\[(?:[^|\]]*\|)?([^\]]*)\]\]')
EXTERNAL = re.compile(r'\[https?://[^\s\]]+\s*([^\]]*)\]')


def plain(text):
    text = REF.sub(' ', text)
    for _ in range(4):
        stripped = TEMPLATE.sub(' ', text)
        if stripped == text: break
        text = stripped
    text = TABLE.sub(' ', text); text = FILE.sub(' ', text)
    text = LINK.sub(r'\1', text); text = EXTERNAL.sub(r'\1', text); text = TAG.sub(' ', text)
    return text


def words(text):
    """Devanagari words of a text: NFC, joiners removed, at least one letter, 2-30 characters."""
    for token in DEVANAGARI.findall(unicodedata.normalize('NFC', text)):
        token = token.replace('‌', '').replace('‍', '')
        if 1 < len(token) <= 30 and any(unicodedata.category(c).startswith('L') for c in token) \
                and unicodedata.category(token[0]).startswith('L'):
            yield token


def main():
    cache = pathlib.Path(sys.argv[1])
    pins = json.loads(PINS.read_text(encoding='utf-8'))
    by_file = {x['file']: x for x in pins['sources']}
    for code, name in (('hi', 'Hindi'), ('sa', 'Sanskrit')):
        dump = f'wikimedia/{code}wiki-{DUMP}-pages-articles.xml.bz2'
        path = cache / dump
        with path.open('rb') as f:
            if hashlib.file_digest(f, 'sha256').hexdigest() != by_file[dump]['sha256']: raise SystemExit(f'Hash mismatch: {dump}')
        counts = collections.Counter(); pages = 0; ns = None
        for _, element in ET.iterparse(bz2.open(path), events=('end',)):
            tag = element.tag.rsplit('}', 1)[-1]
            if tag == 'ns': ns = element.text
            elif tag == 'text' and ns == '0' and element.text and not element.text.lstrip().lower().startswith(('#redirect', '#अनुप्रेषित', '#पुनर्निर्देशित')):
                counts.update(words(plain(element.text))); pages += 1
            elif tag == 'page':
                element.clear(); ns = None
        out = cache / f'frequency/frequency-{code}-wiki.txt'
        lines = [f'{w} {c}' for w, c in sorted(counts.items(), key=lambda x: (-x[1], x[0])) if c >= MIN_COUNT]
        out.write_text('\n'.join(lines) + '\n', encoding='utf-8', newline='\n')
        with out.open('rb') as f: digest = hashlib.file_digest(f, 'sha256').hexdigest()
        record = {'kind': 'derived-frequency', 'language': code, 'file': out.relative_to(cache).as_posix(), 'bytes': out.stat().st_size,
                  'sha256': digest, 'derived_from': [dump], 'generator': 'scripts/build-wiki-frequency.py', 'min_count': MIN_COUNT,
                  'forms': len(lines), 'pages': pages, 'license': f'CC BY-SA 4.0 (counts derived from {name} Wikipedia)'}
        pins['sources'] = [x for x in pins['sources'] if x['file'] != record['file']] + [record]
        print(json.dumps({'language': code, 'pages': pages, 'forms': len(lines), 'top': lines[:12]}, ensure_ascii=False), flush=True)
    PINS.write_text(json.dumps(pins, ensure_ascii=False, indent=1) + '\n', encoding='utf-8')


if __name__ == '__main__':
    main()
