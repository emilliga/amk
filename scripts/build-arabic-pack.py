"""Build the Arabic (ar) pack candidate: vocabulary, shared senses, Arabic gloss senses, forms and origins.

  python -I -X utf8 scripts/build-arabic-pack.py <source-cache> [--en-pack <dir with en.sqlite>] [--out build/language-packs-ar]

Owner, 13 Dec 2026: "Let's start working also on the arabic dictionaries and keyboard", then "Yes, build the pack".
Plan: docs/arabic-plan.md, phase 2. Spelling: fold version 3 (docs/fold-rules.md).

Like every word pack, the ar pack holds its own words and joins the other packs through the shared English sense ids
(lexicon_model.translation_groups; the id depends only on the English headword, part of speech, etymology and sense
label, so an Arabic translation lands on the id the other 19 packs already use):
- terms: the Arabic translations in English Wiktionary's translation tables (kaikki/en-en.jsonl.gz, lang_code "ar" only:
  Modern Standard Arabic; Egyptian, Levantine and other varieties have their own codes), attached to the senses the
  published en pack has. Words are stored without vowel marks, the way people type them.
- gloss senses: each English-Wiktionary Arabic entry (kaikki/en-ar.jsonl.gz) gives its English definitions as senses of
  source language "ar", so a typed Arabic word has a meaning even when no English translation table names it.
- vocabulary: FrequencyWords (OpenSubtitles 2018) ar_full, Arabic-letter words only, top 100,000 by rank, then the
  dictionary headwords from rank 100,000.
- inflections: Wiktionary form-of senses and forms tables, as lemma links (gender and number empty), kept when the form
  is in the vocabulary; native_pos and etymologies from the headwords.
- direct_translations and readings are empty in this candidate (OPUS pairs and Latin search come later).
Sources are pinned in docs/new-language-sources-ar.json and hash-checked. Output: <out>/ar.sqlite(.gz),
<out>/language-packs.json (the ar entry) and <out>/ar-report.json. Nothing is published.
"""
import argparse, collections, gzip, hashlib, json, pathlib, re, shutil, sqlite3, sys, unicodedata

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
import lexicon_model
from lookup_model import fold

PINS = ROOT / 'docs/new-language-sources-ar.json'
TOP = 100000
HEADWORD_RANK = 100000
ARABIC = re.compile(r'^[\u0621-\u063a\u0641-\u064a\u0671-\u06d3\u064b-\u065f\u0670\u0640]+$')
HARAKAT = re.compile(r'[\u064b-\u065f\u0670\u0640]')
SKIP_TAGS = {'romanization', 'transliteration', 'table-tags', 'inflection-template', 'class', 'canonical', 'obsolete',
             'archaic', 'rare', 'nonstandard', 'misspelling', 'dated', 'error-unrecognized-form'}


def sha(path):
    with open(path, 'rb') as handle: return hashlib.file_digest(handle, 'sha256').hexdigest()


def plain(word):
    """The word as typed: Arabic vowel marks, shadda, superscript alef and tatweel removed; letters (with hamza) kept."""
    return unicodedata.normalize('NFC', HARAKAT.sub('', unicodedata.normalize('NFC', word or ''))).strip()


def arabic(word):
    return bool(word) and len(word) <= 40 and bool(ARABIC.match(word))


def source(cache, name):
    pins = {x['file']: x for x in json.loads(PINS.read_text(encoding='utf-8'))['sources']}
    path = pathlib.Path(cache) / name
    if sha(path) != pins[name]['sha256']: raise SystemExit(f'Hash mismatch: {name}')
    return path


def frequency(path):
    ranks = {}
    with open(path, encoding='utf-8') as stream:
        for line in stream:
            parts = line.split()
            if len(parts) != 2: continue
            word = plain(parts[0])
            if arabic(word) and word not in ranks: ranks[word] = len(ranks) + 1
            if len(ranks) >= TOP: break
    return ranks


def shared_terms(en_dump, senses):
    """{sense id: {arabic word: (priority, notes)}} from English entries' translation tables, for senses the en pack has."""
    languages = dict(lexicon_model.LANGUAGES, ar='Arabic')
    out = collections.defaultdict(dict)
    with gzip.open(en_dump, 'rt', encoding='utf-8') as stream:
        for line in stream:
            if '"ar"' not in line: continue
            entry = json.loads(line)
            if entry.get('lang_code', 'en') != 'en': continue
            for sid, _label, _pos, _code, _head, _priority, values in lexicon_model.translation_groups(entry, 'en', languages):
                if sid not in senses: continue
                for language, value, rank, notes in values:
                    word = plain(value)
                    if language == 'ar' and arabic(word):
                        previous = out[sid].get(word)
                        if previous is None or rank < previous[0]: out[sid][word] = (rank, notes)
    return out


def arabic_entries(ar_dump):
    with gzip.open(ar_dump, 'rt', encoding='utf-8') as stream:
        for line in stream:
            entry = json.loads(line)
            if entry.get('lang_code') == 'ar': yield entry


def build(cache, en_pack, out):
    en_path = en_pack / 'en.sqlite'
    catalog = json.loads((ROOT / 'assets/language-packs.json').read_text(encoding='utf-8'))
    if sha(en_path) != catalog['packs']['en']['database_sha256']: raise SystemExit('en.sqlite is not the published en pack')
    en = sqlite3.connect(f'file:{en_path}?mode=ro', uri=True)
    senses = {row[0]: row for row in en.execute('SELECT id,label,pos,source_language,source_word,priority FROM senses')}
    ranks = frequency(source(cache, 'frequency/frequency-ar-full.txt'))
    terms = shared_terms(source(cache, 'kaikki/en-en.jsonl.gz'), senses)
    glosses, forms, native, origins, headwords = {}, set(), set(), {}, []
    for entry in arabic_entries(source(cache, 'kaikki/en-ar.jsonl.gz')):
        head, pos = plain(entry.get('word', '')), entry.get('pos', '')
        if not arabic(head): continue
        lemma_entry = False
        for order, sense in enumerate(entry.get('senses', []) or []):
            tags = set(sense.get('tags', []) or [])
            for target in sense.get('form_of', []) or []:
                lemma = plain(target.get('word', ''))
                if arabic(lemma) and lemma != head and not tags & SKIP_TAGS: forms.add((head, lemma, pos))
            if sense.get('form_of') or tags & SKIP_TAGS: continue
            gloss = '; '.join(g.strip() for g in (sense.get('glosses') or [])[:1] if g.strip())
            if not gloss or len(gloss) > 160: continue
            lemma_entry = True
            identity = json.dumps(['ar', head, pos, entry.get('etymology_number', 0), gloss], ensure_ascii=False)
            sid = hashlib.sha256(identity.encode()).hexdigest()[:24]
            glosses.setdefault(sid, (sid, gloss, pos, 'ar', head, 300 + min(order, 50)))
        if lemma_entry:
            native.add((head, pos)); headwords.append(head)
            if entry.get('etymology_text') and head not in origins: origins[head] = entry['etymology_text'].strip()[:600]
        for form in entry.get('forms', []) or []:
            word, tags = plain(form.get('form', '')), set(form.get('tags', []) or [])
            if arabic(word) and word != head and not tags & SKIP_TAGS: forms.add((word, head, pos))
    rank = dict(ranks)
    for head in headwords:
        if head not in rank: rank[head] = HEADWORD_RANK + len(rank)
    out.mkdir(parents=True, exist_ok=True)
    path = out / 'ar.sqlite'
    if path.exists(): path.unlink()
    db = sqlite3.connect(path)
    db.executescript((ROOT / 'language-packs/pack-schema.sql').read_text(encoding='utf-8'))
    db.executemany('INSERT OR IGNORE INTO vocabulary VALUES(?,?,?,?)', [('ar', w, fold(w), r) for w, r in rank.items()])
    used = [senses[sid] for sid in terms] + list(glosses.values())
    db.executemany('INSERT OR IGNORE INTO senses VALUES(?,?,?,?,?,?)', used)
    rows = [(sid, 'ar', w, fold(w), p, n) for sid, words in terms.items() for w, (p, n) in words.items()]
    rows += [(sid, 'ar', head, fold(head), 0, '') for sid, _l, _p, _s, head, _pr in glosses.values()]
    db.executemany('INSERT OR IGNORE INTO terms VALUES(?,?,?,?,?,?)', rows)
    attested = set(rank)
    db.executemany('INSERT OR IGNORE INTO inflections VALUES(?,?,?,?,?,?,?)',
                   [('ar', fold(f), f, l, '', '', p) for f, l, p in forms if f in attested and l in attested])
    db.executemany('INSERT OR IGNORE INTO native_pos VALUES(?,?,?)', [('ar', fold(h), p) for h, p in native])
    db.executemany('INSERT OR IGNORE INTO etymologies VALUES(?,?,?,?,?)', [('ar', fold(h), h, t, '') for h, t in origins.items()])
    db.commit()
    assert db.execute('PRAGMA integrity_check').fetchone()[0] == 'ok'
    counts = {t: db.execute(f'SELECT count(*) FROM {t}').fetchone()[0] for t in ('vocabulary', 'senses', 'terms', 'inflections', 'native_pos', 'etymologies')}
    db.execute('VACUUM'); db.close()
    packed = out / 'ar.sqlite.gz'
    with path.open('rb') as stream, packed.open('wb') as output:
        with gzip.GzipFile(filename='', fileobj=output, mode='wb', mtime=0, compresslevel=6) as zipped: shutil.copyfileobj(stream, zipped)
    entry = {'version': 1, 'schema': 2, 'url': 'PENDING (not published)', 'database_bytes': path.stat().st_size,
             'compressed_bytes': packed.stat().st_size, 'database_sha256': sha(path), 'compressed_sha256': sha(packed),
             'counts': counts, 'fold_version': 3, 'license': 'CC BY-SA 4.0 / GFDL (Wiktionary); CC BY-SA 4.0 (FrequencyWords)'}
    (out / 'language-packs.json').write_text(json.dumps({'schema': 2, 'packs': {'ar': entry}}, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    report = {'counts': counts, 'shared_senses': len(terms), 'gloss_senses': len(glosses), 'frequency_words': len(ranks),
              'headwords_added': len(rank) - len(ranks), 'compressed_bytes': entry['compressed_bytes']}
    (out / 'ar-report.json').write_text(json.dumps(report, indent=1) + '\n', encoding='utf-8')
    print(json.dumps(report))


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('cache')
    parser.add_argument('--en-pack', type=pathlib.Path, default=pathlib.Path(r'C:/Users/emili/Documents/Codex/AMK/direct-dictionary-cache/packs-v9'))
    parser.add_argument('--out', type=pathlib.Path, default=ROOT / 'build/language-packs-ar')
    args = parser.parse_args()
    build(args.cache, args.en_pack, args.out)


if __name__ == '__main__':
    main()
