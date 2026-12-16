"""Which origin (etymology) notes a word shows, and in what order.

The packs' etymologies table keeps one row per distinct etymology text of a headword, keyed
(language, folded, text). It records neither the part of speech nor the entry order, so
"the first rows" of a word were its texts in alphabetical order. English *good* showed a
snowclone note ("Coined in reference to the phrase ...") and a dialectal verb ("to fatten")
before the adjective's own origin (Old English gōd).

page_order() recovers Wiktionary's page order from the pinned English-edition Kaikki dumps:
an entry's position on its page, where the main etymology comes first. rank_key() sorts
by exact spelling first, then that order. Texts the dump does not have go last, in the
old order.

clean() drops every paragraph that contains a reviewed never-target term
(docs/sensitive-terms.json 'never_target') as a whole word, with plural or possessive.
Unrelated words that only start the same way, such as *niggardly*, are kept.
"""
import gzip, hashlib, json, pathlib, re

ROOT = pathlib.Path(__file__).resolve().parents[1]


def never_target_pattern(path=ROOT / 'docs/sensitive-terms.json'):
    words = sorted({item['word'].lower() for item in json.loads(pathlib.Path(path).read_text(encoding='utf-8')).get('never_target', [])})
    if not words: return None
    return re.compile(r"(?<![\w])(?:" + '|'.join(map(re.escape, words)) + r")(?:s|'s|s')?(?![\w])", re.IGNORECASE)


def clean(text, pattern):
    """The text without its paragraphs that contain a never-target term; '' when none remain."""
    if pattern is None: return text
    return '\n\n'.join(p for p in text.split('\n\n') if not pattern.search(p)).strip()


def tokens(text):
    return frozenset(re.findall(r'\w+', text.lower()))


MATCH = 0.6  # share of a pack note's words that its dump entry must contain


def dump_pins(root=ROOT):
    """Pinned English-edition Kaikki dumps per language: {code: (file, sha256)}."""
    pins = {}
    for name in ('docs/direct-sources.json', 'docs/new-language-sources.json'):
        path = root / name
        if not path.exists(): continue
        data = json.loads(path.read_text(encoding='utf-8'))
        for item in (data if isinstance(data, list) else data.get('sources', [])):
            file = item.get('file', '')
            if file.startswith('kaikki/en-') and item.get('sha256'):
                pins[file[len('kaikki/en-'):].split('.')[0]] = (file, item['sha256'])
    return pins


def page_order(cache, codes, wanted=None, root=ROOT):
    """{(code, headword): [word sets of its etymology texts, in page order]} from the pinned dumps.

    The dumps are newer than the packs (texts gained an "Etymology tree" prefix, for one), so a
    pack note is matched to the dump entry containing most of its words, not by exact text.
    wanted limits the scan to those (code, headword) keys, to keep memory small."""
    order = {}; pins = dump_pins(root)
    for code in codes:
        if code not in pins: continue
        file, pin = pins[code]; path = pathlib.Path(cache) / file
        with path.open('rb') as handle:
            if hashlib.file_digest(handle, 'sha256').hexdigest() != pin: raise SystemExit(f'{path} does not match its pinned SHA-256')
        with gzip.open(path, 'rt', encoding='utf-8') as stream:
            for line in stream:
                entry = json.loads(line); key = (code, entry.get('word', ''))
                if wanted is not None and key not in wanted: continue
                text = (entry.get('etymology_text') or '').strip()
                if not text: continue
                words = tokens(text); seen = order.setdefault(key, [])
                if words not in seen: seen.append(words)
    return order


def position(text, entries):
    """Page position of the dump entry that best contains the note's words, or None."""
    words = tokens(text)
    if not words or not entries: return None
    share = [len(words & e) / len(words) for e in entries]
    best = max(share)
    return share.index(best) if best >= MATCH else None


def rank_key(word, row_word, text, order, code):
    """Exact spelling first, then Wiktionary page order, then the old (text) order."""
    at = position(text, order.get((code, row_word), []))
    return (row_word != word, at is None, at if at is not None else 0, text)


def notes(db, code, folded, word, order, pattern, limit=2, keep=None):
    """The word's origin notes in display order, cleaned, at most `limit`. keep(folded, text), when
    given, selects rows (the iOS bundle keeps English-edition rows only)."""
    rows = db.execute('SELECT word, text FROM etymologies WHERE language=? AND folded=?', (code, folded)).fetchall()
    if keep is not None: rows = [r for r in rows if keep(folded, r[1])]
    out = []
    for row_word, text in sorted(rows, key=lambda r: rank_key(word, r[0], r[1], order, code)):
        kept = clean(text, pattern)
        if kept and kept not in out: out.append(kept)
        if len(out) == limit: break
    return out
