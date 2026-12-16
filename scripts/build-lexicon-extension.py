"""Add Russian, Polish, Dutch and Czech to the pinned eight-language lexicon, additively.

Usage: python -X utf8 scripts/build-lexicon-extension.py <source-cache> <pinned-lexicon.sqlite> [--output PATH]

The pinned lexicon (assets/lexicon-parts.json, the shipped v1/v2 data) is never rebuilt: its October
2026 Kaikki snapshot is not reproducible from today's downloads, and rebuilding would silently change
all eight existing languages. Instead this writes build/lexicon/lexicon-12.sqlite = the pinned
lexicon plus, for each new language only:
  - vocabulary: the top 100,000 FrequencyWords (OpenSubtitles 2018) forms, then dictionary headwords
  - capitalization, native_pos and etymologies of its English-Wiktionary headwords
  - terms: its translations in English Wiktionary translation tables, attached to the existing
    English senses by the same sense id (lexicon_model.translation_groups). Senses missing from the
    pinned lexicon are not added, so existing sense ids, labels and priorities are unchanged.
  - inflections: plural and gendered forms as for the other languages, plus case, verb and other
    forms reduced to a lemma link (empty gender and number), kept only when the form is in the
    language's vocabulary. The lookup uses these to fall back from a typed form to its lemma.
Every source is pinned in docs/new-language-sources.json and verified before use.

Second stage (language-packs-v6): --stage el-la with build/lexicon/lexicon-12.sqlite as <lexicon>
adds Greek and Latin the same way on top of the 12-language lexicon, whose hash must match
docs/lexicon-extension-manifest.json. Sources are pinned in docs/new-language-sources-el-la.json;
the result is build/lexicon/lexicon-14.sqlite, recorded in docs/lexicon-extension-14-manifest.json.
Latin is limited to lemmas plus attested forms, like the other languages: the vocabulary is the
frequency list plus lemma headwords, and forms are kept only when the frequency list attests them.
Latin j/v spellings of attested words (justitia, uita) become form rows pointing at the
Wiktionary lemma (iustitia, vita), because the fold has no i/j or u/v rule (docs/fold-rules.md).

Third stage (language-packs-v8): --stage v8 with build/lexicon/lexicon-14.sqlite adds Hindi, Sanskrit
and Japanese (docs/new-language-sources-v8.json; result build/lexicon/lexicon-17.sqlite, recorded in
docs/lexicon-extension-17-manifest.json). Differences from the earlier stages:
  - Words may contain combining signs (Devanagari vowel signs and virama are marks, not letters).
  - Frequency: Hindi uses the FrequencyWords subtitle list, then Hindi Wikipedia counts from rank
    30,000; Sanskrit uses Sanskrit Wikipedia counts; Japanese ranks the words of the published
    JMdict pack (--ja-pack, language-packs-v6 ja) by the better of their FrequencyWords position and
    their JMdict priority band (v8_languages.jmdict_rank). Words with neither rank from 200,000.
  - Hindi forms written in Urdu script, and Japanese kana, kanji, romaji, old-character and
    literary forms, are not inflections. Japanese conjugations are kept for frequent lemmas
    (rank under 100,000) even when the subtitle list, which is segmented, does not attest them.
  - Hindi and Sanskrit words get spelling-variant form rows (v8_languages.spelling_variants:
    nukta-less, anusvara and nasal + virama spellings), which find the word on fold-version-2 apps.
"""
import argparse, collections, gzip, hashlib, json, pathlib, shutil, sqlite3, sys, unicodedata

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
import lexicon_model, v8_languages

STAGES = {'p4': {'ru': 'Russian', 'pl': 'Polish', 'nl': 'Dutch', 'cs': 'Czech'}, 'el-la': {'el': 'Greek', 'la': 'Latin'},
          'v8': {'hi': 'Hindi', 'sa': 'Sanskrit', 'ja': 'Japanese'}}
NEW = STAGES['p4']
LANGUAGES = {**lexicon_model.LANGUAGES, **NEW}
ALLOWED = {'noun', 'verb', 'adj', 'adv', 'name', 'pron', 'num', 'conj', 'prep', 'intj', 'particle', 'det', 'article', 'postp'}
SKIP_FORM_TAGS = {'contraction', 'abbreviation', 'obsolete', 'archaic', 'nonstandard', 'rare', 'dated', 'misspelling',
                  'table-tags', 'inflection-template', 'class', 'romanization', 'transliteration', 'canonical', 'error-unrecognized-form'}
VOCABULARY = 100000


# The app's fold (LanguageEngine.fold): marks are dropped only after Latin letters, so Cyrillic
# й and ё stay distinct from и and е. build-lexicon.py's fold strips every mark; the two agree for
# the eight Latin-script languages, and the new languages must match what the app looks up.
from lookup_model import fold

STRESS = {'́', '̀'}


def clean(code, value):
    """Drop the stress accents Russian Wiktionary writes on forms (соба́ка); keep ё and й."""
    if code != 'ru' or not isinstance(value, str): return value
    return unicodedata.normalize('NFC', ''.join(c for c in unicodedata.normalize('NFD', value) if c not in STRESS))


MARKS = False  # v8: Devanagari vowel signs and virama are combining marks inside words


def word(s):
    if not (isinstance(s, str) and 0 < len(s) <= 48 and any(c.isalpha() for c in s)): return False
    if MARKS: return s[0].isalpha() and all(c.isalpha() or c in "'’-" or unicodedata.category(c)[0] == 'M' for c in s)
    return all(c.isalpha() or c in "'’-" for c in s)


# v8: form tags that are other spellings, not inflections (Urdu script, kana/kanji/romaji, old characters).
V8_SKIP_TAGS = {'Urdu', 'hiragana', 'katakana', 'kanji', 'kyūjitai', 'shinjitai', 'alternative', 'historical', 'literary', 'stem'}
V8_ATTESTED = 200000


def digest(path):
    with path.open('rb') as f: return hashlib.file_digest(f, 'sha256').hexdigest()


def inflection(code, form, lemma, tags, pos):
    """(language, folded, word, lemma, gender, number, pos) or None.

    Plural and gendered forms keep gender/number, like extend-word-forms.py. Case, verb and other
    forms keep only the lemma link (gender and number empty), so they never feed form generation.
    """
    form, lemma = clean(code, form), clean(code, lemma)
    if not word(form) or not word(lemma) or form == lemma: return None
    tags = set(tags)
    if tags & SKIP_FORM_TAGS or MARKS and tags & V8_SKIP_TAGS: return None
    cases = {'accusative', 'dative', 'genitive', 'instrumental', 'locative', 'ablative', 'vocative', 'prepositional'}
    gender = 'feminine' if 'feminine' in tags else 'masculine' if 'masculine' in tags else 'neuter' if 'neuter' in tags else ''
    number = 'plural' if 'plural' in tags else 'singular' if 'singular' in tags else ''
    if pos in {'noun', 'adj'} and not tags & cases and (number == 'plural' or pos == 'adj' and (gender or number)):
        return code, fold(form), form, lemma, gender if gender != 'neuter' or pos == 'adj' else '', number, pos
    return code, fold(form), form, lemma, '', '', pos


def latin_key(folded):
    return folded.replace('j', 'i').replace('v', 'u')


def latin_spellings(db, frequency_rows):
    """Form rows for attested Latin j/v spellings (justitia, uidetur) whose i/u key matches exactly one
    known Latin lemma, or failing that one lemma through its forms. Ambiguous and short keys are skipped."""
    lemmas = collections.defaultdict(set)   # key -> {(lemma, pos)} from headwords
    via_forms = collections.defaultdict(set)
    spelled = {f: w for f, w in db.execute("SELECT folded,word FROM capitalization WHERE language='la'")}
    for folded, pos in db.execute("SELECT folded,pos FROM native_pos WHERE language='la'"):
        lemmas[latin_key(folded)].add((spelled.get(folded, folded), pos))
    for folded, lemma, pos in db.execute("SELECT folded,lemma,pos FROM inflections WHERE language='la'"):
        via_forms[latin_key(folded)].add((lemma, pos))
    known = {f for (f,) in db.execute("SELECT folded FROM inflections WHERE language='la'")} | {f for (f,) in db.execute("SELECT folded FROM native_pos WHERE language='la'")}
    rows = []
    for _, value, folded, _ in frequency_rows:
        if len(folded) < 4 or folded in known or not set(folded) & set('jvu'): continue
        key = latin_key(folded)
        options = {lemma for lemma, _ in lemmas.get(key, ())} or {lemma for lemma, _ in via_forms.get(key, ())}
        if len(options) != 1: continue
        lemma = options.pop()
        pos = next(iter(sorted(p for l, p in lemmas.get(key, set()) | via_forms.get(key, set()) if l == lemma)), '')
        if fold(lemma) != folded: rows.append(('la', folded, value, lemma, '', '', pos))
    db.executemany('INSERT OR IGNORE INTO inflections VALUES(?,?,?,?,?,?,?)', rows)
    print(json.dumps({'latin_spelling_forms': len(rows), 'examples': [r[2] + '>' + r[3] for r in rows[:20]]}, ensure_ascii=False), flush=True)
    return rows


def v8_frequency(code, source, ja_pack):
    """(language, word, folded, rank) vocabulary rows of a v8 language, most frequent first. See the module notes."""
    def listed(name, limit):
        out = []; seen = set()
        for line in source(name).read_text(encoding='utf-8').splitlines():
            value = unicodedata.normalize('NFC', line.rsplit(' ', 1)[0])
            if word(value) and (code == 'ja' or v8_languages.is_devanagari(value)) and value not in seen:
                seen.add(value); out.append(value)
            if len(out) == limit: break
        return out
    rows = []; seen = set()

    def add(value, rank):
        if value not in seen: seen.add(value); rows.append((code, value, fold(value), rank))
    if code == 'hi':
        for n, value in enumerate(listed('frequency/frequency-hi-full.txt', VOCABULARY), 1): add(value, n)
        for n, value in enumerate(listed('frequency/frequency-hi-wiki.txt', VOCABULARY), 1):
            if len(rows) >= VOCABULARY: break
            add(value, 30000 + n)
    elif code == 'sa':
        for n, value in enumerate(listed('frequency/frequency-sa-wiki.txt', VOCABULARY), 1): add(value, n)
    elif code == 'ja':
        if not ja_pack: raise SystemExit('--stage v8 needs --ja-pack (the language-packs-v6 ja.sqlite)')
        pinned = json.loads((ROOT / 'assets/language-packs.json').read_text(encoding='utf-8'))['packs']['ja']['database_sha256']
        if digest(pathlib.Path(ja_pack)) != pinned: raise SystemExit('--ja-pack does not match the catalog ja pack')
        subtitles = {value: n for n, value in enumerate(listed('frequency/frequency-ja-full.txt', VOCABULARY), 1)}
        bands = {}
        for _, kebs, rebs, _ in v8_languages.jmdict_entries(source('jmdict/JMdict.gz')):
            for value, tags in [(k, p) for k, p in kebs] + [(r, p) for r, p, _, _ in rebs]:
                rank = v8_languages.jmdict_rank(tags)
                if rank is not None and rank < bands.get(value, V8_ATTESTED): bands[value] = rank
        pack = sqlite3.connect(f'file:{ja_pack}?mode=ro', uri=True)
        words = [w for (w,) in pack.execute("SELECT word FROM vocabulary WHERE language='ja' ORDER BY rank,word")]
        ranked = sorted((min(subtitles.get(w, V8_ATTESTED), bands.get(w, V8_ATTESTED)), n, w) for n, w in enumerate(words))
        unranked = 0
        for rank, n, value in ranked:
            if rank >= V8_ATTESTED: unranked += 1; rank = V8_ATTESTED + unranked
            if word(value): add(value, rank)
    print(json.dumps({'language': code, 'frequency_rows': len(rows), 'ranked': sum(r[3] < V8_ATTESTED for r in rows)}), flush=True)
    return rows


def devanagari_spellings(db, code):
    """Form rows for the other spellings of each Hindi/Sanskrit word (v8_languages.spelling_variants),
    unless that spelling is a word of its own."""
    own = {w for (w,) in db.execute('SELECT word FROM vocabulary WHERE language=?', (code,))}
    pos = dict(db.execute('SELECT folded,pos FROM native_pos WHERE language=?', (code,)).fetchall())
    rows = []
    for (value,) in db.execute('SELECT word FROM vocabulary WHERE language=? ORDER BY rank', (code,)).fetchall():
        for variant in v8_languages.spelling_variants(value):
            if variant not in own and word(variant):
                rows.append((code, fold(variant), variant, value, '', '', pos.get(fold(value), '')))
    db.executemany('INSERT OR IGNORE INTO inflections VALUES(?,?,?,?,?,?,?)', rows)
    print(json.dumps({'devanagari_spelling_forms': len(rows), 'language': code, 'examples': [r[2] + '>' + r[3] for r in rows[:10]]}, ensure_ascii=False), flush=True)
    return rows


def main():
    parser = argparse.ArgumentParser(); parser.add_argument('cache'); parser.add_argument('lexicon')
    parser.add_argument('--output', default=None)
    parser.add_argument('--stage', choices=sorted(STAGES), default='p4')
    parser.add_argument('--ja-pack', default=None, help='v8: the published language-packs-v6 ja.sqlite (decompressed), checked against assets/language-packs.json')
    options = parser.parse_args(); cache = pathlib.Path(options.cache)
    global NEW, LANGUAGES, MARKS
    second = options.stage == 'el-la'; third = options.stage == 'v8'; MARKS = third
    NEW = STAGES[options.stage]; LANGUAGES = {**lexicon_model.LANGUAGES, **STAGES['p4'], **NEW}
    size = 17 if third else 14 if second else 12
    output = pathlib.Path(options.output or ROOT / f"build/lexicon/lexicon-{size}.sqlite")
    pin_file = {'p4': 'docs/new-language-sources.json', 'el-la': 'docs/new-language-sources-el-la.json', 'v8': 'docs/new-language-sources-v8.json'}[options.stage]
    pins = {}
    for name in ('docs/direct-sources.json', 'docs/new-language-sources.json', pin_file):
        pins.update({x['file']: x for x in json.loads((ROOT / name).read_text(encoding='utf-8'))['sources']})

    def source(name):
        path = cache / name
        if digest(path) != pins[name]['sha256']: raise SystemExit(f'Hash mismatch: {name}')
        return path

    base_sha = (json.loads((ROOT / 'docs/lexicon-extension-14-manifest.json').read_text(encoding='utf-8'))['sha256'] if third else
                json.loads((ROOT / 'docs/lexicon-extension-manifest.json').read_text(encoding='utf-8'))['sha256'] if second
                else json.loads((ROOT / 'assets/lexicon-parts.json').read_text())['database_sha256'])
    if digest(pathlib.Path(options.lexicon)) != base_sha: raise SystemExit('Base lexicon hash mismatch')
    output.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(options.lexicon, output)
    if digest(output) != base_sha: raise SystemExit('Copied lexicon hash mismatch')
    db = sqlite3.connect(output)
    db.executescript('PRAGMA journal_mode=OFF;PRAGMA synchronous=OFF;PRAGMA temp_store=FILE;')
    senses = {sid for (sid,) in db.execute('SELECT id FROM senses')}
    counts = collections.Counter()
    for code in NEW:
        rows = []
        if third: rows = v8_frequency(code, source, options.ja_pack)
        else:
            for rank, line in enumerate(source(f'frequency/frequency-{code}-full.txt').read_text(encoding='utf-8').splitlines(), 1):
                value = line.rsplit(' ', 1)[0]
                if word(value): rows.append((code, value, fold(value), rank))
                if len(rows) == VOCABULARY: break
        db.executemany('INSERT OR IGNORE INTO vocabulary VALUES(?,?,?,?)', rows)
        common = {r[2] for r in rows if r[3] < V8_ATTESTED}
        frequent_lemmas = {r[2] for r in rows if r[3] <= 100000}
        vocabulary, caps, histories, native, forms = [], [], [], [], []
        n = 0
        with gzip.open(source(f'kaikki/en-{code}.jsonl.gz'), 'rt', encoding='utf-8') as f:
            for line in f:
                entry = json.loads(line); n += 1
                if entry.get('lang_code', code) != code: continue
                head = clean(code, entry.get('word', '')); pos = entry.get('pos', ''); entry_senses = entry.get('senses', []) or []
                lemma_entry = pos in ALLOWED and any(not s.get('form_of') and not s.get('alt_of') and 'form-of' not in (s.get('tags') or []) for s in entry_senses)
                if word(head) and lemma_entry:
                    vocabulary.append((code, head, fold(head), 200000 + n)); native.append((code, fold(head), pos))
                    caps.append((code, fold(head), head, 0 if head[0].isupper() else 1))
                    text = (entry.get('etymology_text') or '').strip()
                    if len(text) >= 24:
                        if len(text) > 3000: text = text[:3000].rsplit(' ', 1)[0] + '… [continued in source]'
                        histories.append((code, fold(head), head, text, head))
                for sense in entry_senses:
                    for lemma in sense.get('form_of', []) or []:
                        row = inflection(code, head, lemma.get('word', ''), sense.get('tags', []) or [], pos)
                        if row and row[1] in common: forms.append(row)
                for form in entry.get('forms', []) or []:
                    row = inflection(code, form.get('form', ''), head, form.get('tags', []) or [], pos)
                    if row and (row[1] in common or code == 'ja' and fold(head) in frequent_lemmas): forms.append(row)
        db.executemany('INSERT OR IGNORE INTO vocabulary VALUES(?,?,?,?)', vocabulary)
        db.executemany('INSERT OR IGNORE INTO native_pos VALUES(?,?,?)', native)
        db.executemany('INSERT OR IGNORE INTO capitalization VALUES(?,?,?,?)', caps)
        db.executemany('INSERT OR IGNORE INTO etymologies VALUES(?,?,?,?,?)', histories)
        db.executemany('INSERT OR IGNORE INTO inflections VALUES(?,?,?,?,?,?,?)', forms)
        if code == 'la': forms += latin_spellings(db, rows)
        if code in ('hi', 'sa'): forms += devanagari_spellings(db, code)
        db.commit()
        counts.update({f'{code}_vocabulary': len(set((r[1]) for r in rows + vocabulary)), f'{code}_etymologies': len(histories),
                       f'{code}_inflections': len(set(forms))})
        print(json.dumps({'language': code, 'entries': n, 'inflections': len(set(forms))}), flush=True)
    # Terms: the new languages' translations in English translation tables, on existing senses only.
    terms = []; n = 0
    with gzip.open(source('kaikki/en-en.jsonl.gz'), 'rt', encoding='utf-8') as f:
        for line in f:
            entry = json.loads(line)
            if entry.get('lang_code', 'en') != 'en': continue
            n += 1
            for sid, label, pos, src, head, priority, values in lexicon_model.translation_groups(entry, 'en', LANGUAGES):
                if sid not in senses: counts['new_language_senses_skipped'] += 1; continue
                for language, value, rank, notes in values:
                    if language in NEW:
                        value = clean(language, value); terms.append((sid, language, value, fold(value), rank, notes))
            if len(terms) > 50000: db.executemany('INSERT OR IGNORE INTO terms VALUES(?,?,?,?,?,?)', terms); terms.clear()
    db.executemany('INSERT OR IGNORE INTO terms VALUES(?,?,?,?,?,?)', terms); db.commit()
    counts.update({f'{code}_terms': db.execute('SELECT count(*) FROM terms WHERE language=?', (code,)).fetchone()[0] for code in NEW})
    excluded = set(json.loads((ROOT / 'docs/shared-dictionary-repairs.json').read_text(encoding='utf-8'))['excludedSenses'])
    marks = ','.join('?' * len(NEW))
    db.executemany(f'DELETE FROM terms WHERE sense_id=? AND language IN ({marks})', [(sid, *NEW) for sid in excluded])
    manifest = json.loads(db.execute("SELECT value FROM metadata WHERE key='manifest'").fetchone()[0])
    manifest.update(**{'extension-v8' if third else 'extension-el-la' if second else 'extension': {'languages': sorted(NEW), 'base_sha256': base_sha,
                                                                    'counts': dict(counts), 'sources': pin_file}})
    db.execute('INSERT OR REPLACE INTO metadata VALUES(?,?)', ('manifest', json.dumps(manifest, ensure_ascii=False)))
    assert db.execute('PRAGMA integrity_check').fetchone()[0] == 'ok'
    db.commit(); db.execute('VACUUM'); db.close()
    result = {'output': str(output), 'bytes': output.stat().st_size, 'sha256': digest(output), 'counts': dict(counts)}
    (ROOT / (f'docs/lexicon-extension-{size}-manifest.json' if third or second else 'docs/lexicon-extension-manifest.json')).write_text(json.dumps(result, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    print(json.dumps(result, ensure_ascii=False))


if __name__ == '__main__':
    main()
