"""Build a word pack candidate from English Wiktionary: vocabulary, shared senses, gloss senses, forms and origins.

  python -I -X utf8 scripts/build-wiktionary-pack.py <source-cache> --code <vi|sv|nb|da|is|ca|th|nah|yua|quc|id|uk|ko|bn|ur|qu|gn> [--en-pack <dir>] [--out <dir>]

Owner, 13 Dec 2026: "Yes, Vietnamese", "let's make them all very complete", "They are going to be tested by native speakers
... let's make them perfect", and "let's add swedish, norwegian, danish, icelandish, valencian". Plans:
docs/new-languages-2026-12-plan.md. Like every word pack, a pack holds its own words and joins the others through the shared
English sense ids (lexicon_model.translation_groups):
- terms: the language's words in English Wiktionary's translation tables (kaikki/en-en.jsonl.gz), on the senses the
  published en pack has;
- gloss senses: each English-Wiktionary entry of the language gives its English definitions as senses, the main entry first
  (the one with the most definitions), then Wiktionary's order;
- vocabulary: FrequencyWords (OpenSubtitles 2018) <code>_full, top 100,000, then the dictionary headwords from rank 100,000;
  Vietnamese several-syllable words rank at twice their rarest syllable (Vietnamese writes each syllable apart);
- inflections: form-of and alternative-form senses and the entries' inflection tables as lemma links; native_pos and etymologies from the headwords.
- Norwegian is Bokmål (nb); translation tables also name it "no". Valencian uses the Catalan entries (ca), which include
  the Valencian forms Wiktionary lists.
Sources are pinned per language (LANGUAGES[code]['pins']) and hash-checked. Output: <out>/<code>.sqlite(.gz),
<out>/language-packs.json and <out>/<code>-report.json. Nothing is published.
"""
import argparse, collections, gzip, hashlib, json, pathlib, re, shutil, sqlite3, sys, unicodedata

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
import importlib.util, lexicon_model, pio_perez, simeon, thai_text
from lookup_model import fold

_spec = importlib.util.spec_from_file_location('etymology_enrichment', ROOT / 'scripts/build-etymology-enrichment.py')
etymology_enrichment = importlib.util.module_from_spec(_spec); _spec.loader.exec_module(etymology_enrichment)

TOP = 100000
HEADWORD_RANK = 100000
LANGUAGES = {
    'vi': {'name': 'Vietnamese', 'pins': 'docs/new-language-sources-vi.json', 'vowels': 'aăâeêioôơuưy', 'syllables': True},
    'sv': {'name': 'Swedish', 'pins': 'docs/new-language-sources-nordic.json', 'vowels': 'aeiouyåäöé'},
    'nb': {'name': 'Norwegian Bokmål', 'pins': 'docs/new-language-sources-nordic.json', 'vowels': 'aeiouyæøåé', 'aliases': ('no',)},
    'da': {'name': 'Danish', 'pins': 'docs/new-language-sources-nordic.json', 'vowels': 'aeiouyæøåé'},
    'is': {'name': 'Icelandic', 'pins': 'docs/new-language-sources-nordic.json', 'vowels': 'aeiouyáéíóúýæö'},
    'ca': {'name': 'Catalan', 'pins': 'docs/new-language-sources-nordic.json', 'vowels': 'aeiouàèéíïòóúü'},
    # Thai (owner, 12 Dec 2026): Thai script with its marks; only a 50k frequency list exists; subtitle tokens are kept
    # only when they split entirely into words with a meaning (scripts/thai_text.py), which drops fragments such as เธ.
    # Nahuatl (owner, 13 Dec 2026): "Classical Nahuatl, plus Siméon's 1885 dictionary OCR-parsed (public domain), plus a
    # modern variety". Wiktionary's Classical entries first, then four modern varieties (their definitions name the
    # variety); Siméon's headwords join the vocabulary and reach other languages through the French pack's meanings.
    # No subtitle list exists: words are ranked by Nahuatl Wikipedia, keeping only words the dictionaries know.
    'nah': {'name': 'Nahuatl', 'pins': 'docs/new-language-sources-nah.json', 'vowels': 'aeiouāēīō',
            'dumps': (('nci', ''), ('nhn', 'Central Nahuatl'), ('nhe', 'Eastern Huasteca Nahuatl'), ('nch', 'Central Huasteca Nahuatl'), ('nhg', 'Tetelcingo Nahuatl')),
            'aliases': ('nci', 'nhn', 'nhe', 'nch', 'nhg', 'nhw', 'nhx', 'ncj', 'ngu', 'azz', 'nlv', 'nah'),
            'alias_names': {'nci': 'Classical Nahuatl', 'nhn': 'Central Nahuatl', 'nhe': 'Eastern Huasteca Nahuatl', 'nch': 'Central Huasteca Nahuatl',
                            'nhg': 'Tetelcingo Nahuatl', 'nhw': 'Western Huasteca Nahuatl', 'nhx': 'Mecayapan Nahuatl', 'ncj': 'Northern Puebla Nahuatl',
                            'ngu': 'Guerrero Nahuatl', 'azz': 'Highland Puebla Nahuatl', 'nlv': 'Orizaba Nahuatl', 'nah': 'Nahuatl'},
            'wikipedia': 'wikipedia/nahwiki-20261201-pages-articles.xml.bz2', 'known_only': True, 'simeon': 'simeon/simeon-1885-djvu.txt'},
    # Yucatec Maya and K'iche' (owner, 13 Dec 2026): Wiktionary only has a few hundred entries each and there is no
    # frequency list, so words rank by how many shared meanings they have. The glottal stop is stored as typed (k'aat;
    # Wiktionary writes kʼaat, which becomes a form). Pío Pérez 1866 adds Yucatec meanings only where two of an entry's
    # Spanish synonyms share one meaning in the Spanish pack (scripts/pio_perez.py; its OCR is too damaged for more).
    'yua': {'name': 'Yucatec Maya', 'pins': 'docs/new-language-sources-maya.json', 'vowels': 'aeiouáéíóú', 'frequency': None, 'apostrophe': True,
            'pio_perez': 'pioperez/pio-perez-1866-djvu.txt'},
    'quc': {'name': "K'iche'", 'pins': 'docs/new-language-sources-maya.json', 'vowels': 'aeiouäëïöü', 'frequency': None, 'apostrophe': True},
    'th': {'name': 'Thai', 'pins': 'docs/new-language-sources-th.json', 'script': 'THAI', 'frequency': 'frequency-th-50k.txt', 'split': True},
    # Second batch (owner, 15 Dec 2026: "let's add the suggested languages"). Quechua and Guaraní have no frequency list,
    # so their words rank by shared meanings, like the Mayan languages; Guaraní is Paraguayan (gug) plus Mbya (gun).
    'id': {'name': 'Indonesian', 'pins': 'docs/new-language-sources-batch2.json', 'vowels': 'aeiou'},
    'uk': {'name': 'Ukrainian', 'pins': 'docs/new-language-sources-batch2.json', 'script': 'CYRILLIC', 'vowels': 'аеєиіїоуюя', 'not_russian': True},
    'ko': {'name': 'Korean', 'pins': 'docs/new-language-sources-batch2.json', 'script': 'HANGUL', 'vowels': ''},
    'bn': {'name': 'Bengali', 'pins': 'docs/new-language-sources-batch2.json', 'script': 'BENGALI', 'vowels': ''},
    'ur': {'name': 'Urdu', 'pins': 'docs/new-language-sources-batch2.json', 'script': 'ARABIC', 'vowels': ''},
    'qu': {'name': 'Quechua', 'pins': 'docs/new-language-sources-batch2.json', 'vowels': 'aeiou', 'frequency': None, 'apostrophe': True},
    'gn': {'name': 'Guaraní', 'pins': 'docs/new-language-sources-batch2.json', 'vowels': 'aeiouyãẽĩõũỹ', 'frequency': None, 'apostrophe': True,
           'dumps': (('gug', ''), ('gun', 'Mbya Guaraní')), 'aliases': ('gug', 'gun', 'grn'), 'alias_names': {'gug': 'Paraguayan Guaraní', 'gun': 'Mbya Guaraní', 'grn': 'Guaraní'}},
}
CODE = 'vi'
SKIP_TAGS = {'romanization', 'transliteration', 'table-tags', 'inflection-template', 'class', 'canonical', 'obsolete',
             'archaic', 'rare', 'nonstandard', 'misspelling', 'dated', 'error-unrecognized-form'}


def sha(path):
    with open(path, 'rb') as handle: return hashlib.file_digest(handle, 'sha256').hexdigest()


def plain(word):
    """The word as written (NFC), spaces collapsed; for the Mayan languages the glottal stop as typed (ʼ and ’ → ')."""
    word = ' '.join(unicodedata.normalize('NFC', word or '').split())
    return word.replace('ʼ', "'").replace('’', "'") if LANGUAGES[CODE].get('apostrophe') else word


def usable(word):
    """A usable word: letters of the language's script (Latin unless set; Thai with its vowel and tone marks), spaces,
    hyphens, apostrophes and the Catalan middle dot; at most 4 words."""
    if not word or len(word) > 40 or len(word.split()) > 4: return False
    script = LANGUAGES[CODE].get('script', 'LATIN')
    return all((c.isalpha() or unicodedata.category(c).startswith('M')) and script in unicodedata.name(c, '') or c in " -'’·ʼ" for c in word) and any(c.isalpha() for c in word)


def source(cache, name):
    pins = {x['file']: x for x in json.loads((ROOT / LANGUAGES[CODE]['pins']).read_text(encoding='utf-8'))['sources']}
    path = pathlib.Path(cache) / name
    if sha(path) != pins[name]['sha256']: raise SystemExit(f'Hash mismatch: {name}')
    return path


def repair(word):
    """The Icelandic subtitles were read as ISO-8859-4 (að → ađ, það → ūađ, góður → gķđur); undo it. Other languages as they are."""
    if CODE != 'is' or not any(c in word for c in 'đūķũĐŪĶŨ'): return word
    try: return word.encode('iso8859_4').decode('cp1252')
    except UnicodeError: return word


def frequency(path):
    ranks = {}
    with open(path, encoding='utf-8') as stream:
        for line in stream:
            parts = line.split()
            if len(parts) != 2: continue
            word = plain(repair(parts[0])).lower()
            if usable(word) and word not in ranks: ranks[word] = len(ranks) + 1
            if len(ranks) >= TOP: break
    return ranks


def shared_terms(en_dump, senses):
    """{sense id: {word: (priority, notes)}} from English entries' translation tables, for senses the en pack has."""
    config = LANGUAGES[CODE]; codes = (CODE,) + config.get('aliases', ())
    languages = dict(lexicon_model.LANGUAGES, **{c: config['name'] if c == CODE else config.get('alias_names', {}).get(c, 'Norwegian') for c in codes})
    needles = tuple(f'"{c}"' for c in codes)
    out = collections.defaultdict(dict)
    with gzip.open(en_dump, 'rt', encoding='utf-8') as stream:
        for line in stream:
            # The language's own code (the Arabic builder's '"ar"' filter was copied here by mistake until 13 Dec 2026).
            if not any(n in line for n in needles): continue
            entry = json.loads(line)
            if entry.get('lang_code', 'en') != 'en': continue
            for sid, _label, _pos, _code, _head, _priority, values in lexicon_model.translation_groups(entry, 'en', languages):
                if sid not in senses: continue
                for language, value, rank, notes in values:
                    word = plain(value)
                    if language in codes and usable(word):
                        previous = out[sid].get(word)
                        if previous is None or rank < previous[0]: out[sid][word] = (rank, notes)
    return out


def entries_of(ar_dump, code=None):
    with gzip.open(ar_dump, 'rt', encoding='utf-8') as stream:
        for line in stream:
            entry = json.loads(line)
            if entry.get('lang_code') == (code or CODE) and entry.get('pos') != 'character': yield entry


def all_entries(cache):
    """The language's Wiktionary entries; for Nahuatl each variety's, a modern variety's definitions naming it."""
    dumps = LANGUAGES[CODE].get('dumps')
    if not dumps:
        yield from entries_of(source(cache, f'kaikki/en-{CODE}.jsonl.gz')); return
    for code, variety in dumps:
        for entry in entries_of(source(cache, f'kaikki/en-{code}.jsonl.gz'), code):
            if variety:
                for sense in entry.get('senses', []) or []:
                    if sense.get('glosses'): sense['glosses'] = [f"{sense['glosses'][0]} ({variety})"] + sense['glosses'][1:]
            yield entry


def wikipedia_frequency(path):
    """Word ranks from a Wikipedia dump's article text (markup, links' targets and tables stripped)."""
    import bz2
    counts = collections.Counter()
    text = bz2.open(path, 'rt', encoding='utf-8').read()
    for page in re.findall(r'<text[^>]*>(.*?)</text>', text, re.S):
        if '#REDIRECT' in page[:20].upper(): continue
        page = re.sub(r'\{\{.*?\}\}|&lt;.*?&gt;|\[\[[^\]|]*\|', ' ', page, flags=re.S)
        for word in re.findall(r"[^\W\d_]+(?:[ʼ'][^\W\d_]+)*", page):
            counts[plain(word).lower()] += 1
    ranks = {}
    for word, _n in counts.most_common():
        if usable(word): ranks[word] = len(ranks) + 1
        if len(ranks) >= TOP: break
    return ranks


SIMEON_POS = {'noun': 'noun', 'verb': 'verb', 'adj': 'adj', 'adv': 'adv', 'name': 'name'}
FR_PACK = ROOT / 'build/language-packs-v10/fr.sqlite'
ES_PACK = ROOT / 'build/language-packs-v10/es.sqlite'


def russian_words():
    """The 20,000 most common Russian words, from the v10 Russian candidate (hash-checked): the Ukrainian subtitle list mixes
    in Russian (что, это), which stays only where it is also a Ukrainian word with a meaning."""
    pack = ROOT / 'build/language-packs-v10/ru.sqlite'
    if sha(pack) != json.loads((ROOT / 'docs/language-packs-v10-candidate.json').read_text(encoding='utf-8'))['packs']['ru']['database_sha256']: raise SystemExit('ru.sqlite is not the v10 candidate')
    ru = sqlite3.connect(f'file:{pack}?mode=ro', uri=True)
    return {w.lower() for (w,) in ru.execute("SELECT word FROM vocabulary WHERE language='ru' AND rank<=20000")}


def spanish_words():
    """The 5,000 most common Spanish words, from the v10 Spanish candidate (hash-checked)."""
    if sha(ES_PACK) != json.loads((ROOT / 'docs/language-packs-v10-candidate.json').read_text(encoding='utf-8'))['packs']['es']['database_sha256']: raise SystemExit('es.sqlite is not the v10 candidate')
    es = sqlite3.connect(f'file:{ES_PACK}?mode=ro', uri=True)
    return {w.lower() for (w,) in es.execute("SELECT word FROM vocabulary WHERE language='es' AND rank<=5000")}


def add_simeon(cache, rank, terms, senses, native, forms):
    """Siméon 1885 (scripts/simeon.py) into the pack: headwords not in Wiktionary join the vocabulary. One of a
    definition's first two comma-separated French segments (one or two words) gives the headword its meaning when the
    French pack has exactly one meaning for it with Siméon's part of speech (so it reaches every pack language): taking a
    French word's most common meaning instead was right only about half the time (14 Dec 2026 sample; tlateneuhtli came
    out "already involved in a telephone call"). "Voy." entries become forms of their target.
    A headword Wiktionary spells with macrons (ātl) takes Siméon's links under that spelling. Returns the headwords."""
    candidate = json.loads((ROOT / 'docs/language-packs-v10-candidate.json').read_text(encoding='utf-8'))['packs']['fr']
    if sha(FR_PACK) != candidate['database_sha256']: raise SystemExit('fr.sqlite is not the v10 candidate')
    fr = sqlite3.connect(f'file:{FR_PACK}?mode=ro', uri=True)
    spelled = {}
    for word in sorted(rank, key=lambda w: rank[w]): spelled.setdefault(fold(word), word)
    heads, linked = set(), 0
    for head, kind, gloss, xref in simeon.entries(source(cache, LANGUAGES[CODE]['simeon']).read_text(encoding='utf-8')):
        if len(head) < 3 or not usable(head) or head.startswith('rr'): continue
        word = spelled.get(fold(head), head)
        if word not in rank: rank[word] = HEADWORD_RANK + len(rank); spelled[fold(head)] = word
        heads.add(word)
        if kind in SIMEON_POS: native.add((word, SIMEON_POS[kind]))
        if xref and len(xref) >= 3: forms.add((word, spelled.get(fold(xref), xref), ''))
        pos = SIMEON_POS.get(kind)
        if pos not in ('noun', 'verb', 'adj', 'adv'): continue
        for segment in gloss.split(',')[:2]:
            segment = segment.strip().lower()
            for reflexive in ('se ', "s'", 's’'):
                if segment.startswith(reflexive): segment = segment[len(reflexive):]
            if not 0 < len(segment.split()) <= 2: continue
            rows = fr.execute("SELECT DISTINCT t.sense_id FROM terms t JOIN senses s ON s.id=t.sense_id WHERE t.language='fr' AND t.folded=? AND s.pos=?",
                              (fold(segment), pos)).fetchall()
            if len(rows) == 1 and rows[0][0] in senses:
                terms[rows[0][0]].setdefault(word, (5, 'Siméon 1885')); linked += 1; break
    print(json.dumps({'simeon_headwords': len(heads), 'simeon_linked': linked}))
    return heads


MAYA_LETTERS = re.compile(r"^(?:ch'|ch|k'|p'|t'|ts'|ts|[abeijklmnoprstuwxyáéíóú'])+$")


def add_pio_perez(cache, rank, terms, senses, forms):
    """Pío Pérez 1866 (scripts/pio_perez.py): an entry in the modern alphabet gets a meaning when two of its first three
    Spanish synonyms (one or two words each) share a meaning in the Spanish pack ("cerdo, cochino, puerco" → pig); right in
    about 24 of 25 sampled (14 Dec 2026). Only such entries, and entries Wiktionary also has, join the vocabulary: the
    OCR (Google scan) damages too many headwords to take the rest. Returns the headwords added."""
    if sha(ES_PACK) != json.loads((ROOT / 'docs/language-packs-v10-candidate.json').read_text(encoding='utf-8'))['packs']['es']['database_sha256']: raise SystemExit('es.sqlite is not the v10 candidate')
    es = sqlite3.connect(f'file:{ES_PACK}?mode=ro', uri=True)
    def meanings(segment): return {r[0] for r in es.execute("SELECT DISTINCT sense_id FROM terms WHERE language='es' AND folded=?", (fold(segment),))}
    spelled = {}
    for word in sorted(rank, key=lambda w: rank[w]): spelled.setdefault(fold(word), word)
    heads = set()
    for head, kind, gloss, xref in pio_perez.entries(source(cache, LANGUAGES[CODE]['pio_perez']).read_text(encoding='utf-8')):
        if not gloss or not MAYA_LETTERS.match(head) or re.search(r'(.)\1\1', head): continue
        segments = [s.strip().lower() for s in gloss.split(',') if 0 < len(s.split()) <= 2][:3]
        if len(segments) < 2: continue
        common = sorted((meanings(segments[0]) & (meanings(segments[1]) | (meanings(segments[2]) if len(segments) > 2 else set()))) & set(senses))
        if not common: continue
        word = spelled.get(fold(head), head)
        if word not in rank: rank[word] = HEADWORD_RANK + len(rank); spelled[fold(head)] = word
        terms[common[0]].setdefault(word, (5, 'Pío Pérez 1866')); heads.add(word)
    print(json.dumps({'pio_perez_linked': len(heads)}))
    return heads


def build(cache, en_pack, out):
    en_path = en_pack / 'en.sqlite'
    catalog = json.loads((ROOT / 'assets/language-packs.json').read_text(encoding='utf-8'))
    if sha(en_path) != catalog['packs']['en']['database_sha256']: raise SystemExit('en.sqlite is not the published en pack')
    en = sqlite3.connect(f'file:{en_path}?mode=ro', uri=True)
    senses = {row[0]: row for row in en.execute('SELECT id,label,pos,source_language,source_word,priority FROM senses')}
    config = LANGUAGES[CODE]
    ranks = wikipedia_frequency(source(cache, config['wikipedia'])) if config.get('wikipedia') else {} if 'frequency' in config and config['frequency'] is None \
        else frequency(source(cache, 'frequency/' + config.get('frequency', f'frequency-{CODE}-full.txt')))
    terms = shared_terms(source(cache, 'kaikki/en-en.jsonl.gz'), senses)
    glosses, forms, native, origins, headwords, lines = {}, set(), set(), {}, [], {}
    table_forms = []
    # A native speaker reads a word's main meaning first: its entries by how many definitions they have (the main entry
    # has the most: tôi "I/me" before "slave"), then Wiktionary's order, then the definitions' order within the entry.
    collected = list(all_entries(cache))
    def defined(entry):
        glosses = [s['glosses'][0] for s in entry.get('senses', []) or [] if s.get('glosses') and not s.get('form_of') and not s.get('alt_of')]
        # Thai: entries whose every definition is a labelled plant or part ((ต้น~) crown flower) go after the word's
        # everyday entries (รัก: "to love" before the crown flower), whatever their definition counts.
        if LANGUAGES[CODE].get('split') and glosses and all(g.startswith('(') and '~' in g.split(')')[0] for g in glosses): return -len(glosses)
        return len(glosses)
    by_word = collections.defaultdict(list)
    for index, entry in enumerate(collected): by_word[plain(entry.get('word', ''))].append((-defined(entry), index))
    entry_rank = {index: position for items in by_word.values() for position, (_d, index) in enumerate(sorted(items))}
    for index, entry in enumerate(collected):
        head, pos = plain(entry.get('word', '')), entry.get('pos', '')
        if not usable(head): continue
        lemma_entry = False
        # Inflection tables (Icelandic húsinu, Swedish huset → the headword); a form only counts once it is in the vocabulary.
        for item in entry.get('forms', []) or []:
            form, tags = plain(item.get('form', '')), set(item.get('tags', []) or [])
            if form and form != head and usable(form) and not tags & (SKIP_TAGS | {'romanization', 'table-tags', 'inflection-template'}): table_forms.append((form, head, pos))
        for order, sense in enumerate(entry.get('senses', []) or []):
            tags = set(sense.get('tags', []) or [])
            for target in (sense.get('form_of', []) or []) + (sense.get('alt_of', []) or []):
                lemma = plain(target.get('word', ''))
                if usable(lemma) and lemma != head and not tags & SKIP_TAGS: forms.add((head, lemma, pos))
            # Alternative spellings (cảm ơn of cám ơn) link to the main spelling instead of showing "alternative form of ...".
            if sense.get('form_of') or sense.get('alt_of') or tags & SKIP_TAGS: continue
            gloss = '; '.join(g.strip() for g in (sense.get('glosses') or [])[:1] if g.strip())
            # Korean Hanja entries carry a reading table, not a meaning ("More information(MC reading: …)"): 물 led with it.
            if not gloss or len(gloss) > 160 or gloss.startswith('More information'): continue
            lemma_entry = True
            identity = json.dumps([CODE, head, pos, entry.get('etymology_number', 0), gloss], ensure_ascii=False)
            sid = hashlib.sha256(identity.encode()).hexdigest()[:24]
            glosses.setdefault(sid, (sid, gloss, pos, CODE, head, 100 * entry_rank[index] + min(order, 99)))
        if lemma_entry:
            native.add((head, pos)); headwords.append(head)
            if entry.get('etymology_text') and head not in origins: origins[head] = entry['etymology_text'].strip()[:600]
            # What the word became in other AMK languages (Swedish kaffe → ...), the same rule as the v10 enrichment.
            found = etymology_enrichment.descendants(entry, CODE)
            if found and head not in lines: lines[head] = 'Descendants: ' + ', '.join(f'{etymology_enrichment.NAMES[c]} {w}' for c, w in found) + '.'
    native_heads = {h for h, _p in native}
    rank = dict(ranks)
    if not ranks:
        # No frequency list: a headword shared by more meanings is more common (kʼiinal "time" before a plant name).
        shared = collections.Counter(w for words in terms.values() for w in words)
        headwords = sorted(dict.fromkeys(headwords), key=lambda h: (-shared[h], h))
    for head in headwords:
        if head in rank: continue
        syllables = head.lower().split()
        if LANGUAGES[CODE].get('syllables') and len(syllables) > 1 and all(s in ranks for s in syllables): rank[head] = min(HEADWORD_RANK - 1, 2 * max(ranks[s] for s in syllables))
        else: rank[head] = HEADWORD_RANK + len(rank)
    known = set()
    if config.get('simeon'): known = add_simeon(cache, rank, terms, senses, native, forms)
    if config.get('pio_perez'): known = add_pio_perez(cache, rank, terms, senses, forms)
    # Subtitle noise: English words and names (oh, you, john) and syllable fragments (ng, th, kh) with no Vietnamese meaning.
    # A word with a meaning always stays (anh, con, em are Vietnamese words that are also spelled like English ones).
    # Table forms of real lemmas; the lemma's own spelling keeps its meaning.
    forms |= {(f, l, p) for f, l, p in table_forms if l in native_heads}
    meant = {plain(w).lower() for words in terms.values() for w in words} | {plain(g[4]).lower() for g in glosses.values()} | {f.lower() for f, _l, _p in forms}
    english = {w.lower() for (w,) in en.execute("SELECT word FROM vocabulary WHERE language='en' AND rank<50000")}
    spanish = spanish_words() if config.get('known_only') else set()
    vowels = set(LANGUAGES[CODE].get('vowels', ''))
    russian = russian_words() if config.get('not_russian') else set()
    def noise(word):
        low = word.lower()
        if low in meant: return False
        # Ukrainian (15 Dec 2026): Russian's own letters, or a common Russian word that is no Ukrainian word with a meaning.
        if config.get('not_russian') and (set(low) & set('ыэъё') or low in russian): return True
        # Other scripts (Korean, Bengali, Urdu, Ukrainian): a subtitle word in the language's script stays without a meaning of
        # its own (내가, আমার: inflected and particle forms people type); usable() already kept only the script's letters.
        if LANGUAGES[CODE].get('script', 'LATIN') != 'LATIN' and not LANGUAGES[CODE].get('split'): return False
        # Nahuatl Wikipedia mixes in Spanish (que, se, con, más): a common Spanish word stays only as a Wiktionary Nahuatl word.
        if config.get('known_only'): return low in spanish and low not in native_heads or low not in meant and low not in known and low not in native_heads
        if LANGUAGES[CODE].get('split'): return low in english or not all(piece in meant for piece in thai_text.words(low, meant.__contains__))
        letters = {unicodedata.normalize('NFD', c)[0] for c in low if c.isalpha()}
        return low in english or not letters & vowels
    if LANGUAGES[CODE].get('split'):
        # Subtitle tokens that are phrases (ฉันรู้ "I know", ขอบคุณครับ) give their frequency to their words and go;
        # a word keeps its best rank, then the counted words are renumbered in order (headwords stay after them).
        best = {}
        for word, value in sorted(rank.items(), key=lambda item: item[1]):
            pieces = thai_text.words(word, meant.__contains__) if word not in meant else [word]
            for piece in (pieces if len(pieces) > 1 and all(p in meant for p in pieces) else [word]): best.setdefault(piece, value)
        counted = sorted((w for w in best if best[w] < HEADWORD_RANK), key=lambda w: (best[w], w))
        rank = dict({w: i + 1 for i, w in enumerate(counted)}, **{w: v for w, v in best.items() if v >= HEADWORD_RANK})
    dropped = [w for w in rank if noise(w)]
    for w in dropped: del rank[w]
    # Spanish words that are also modern Nahuatl entries (se, más, libro) keep their entry but not Wikipedia's Spanish rank;
    # Classical Nahuatl words spelled like Spanish ones (in, the article) keep theirs.
    classical = {plain(e.get('word', '')).lower() for e in collected if e.get('lang_code') == 'nci'}
    for w in rank:
        if w in spanish and w not in classical and rank[w] < HEADWORD_RANK: rank[w] += HEADWORD_RANK // 2
    out.mkdir(parents=True, exist_ok=True)
    path = out / f'{CODE}.sqlite'
    if path.exists(): path.unlink()
    db = sqlite3.connect(path)
    db.executescript((ROOT / 'language-packs/pack-schema.sql').read_text(encoding='utf-8'))
    db.executemany('INSERT OR IGNORE INTO vocabulary VALUES(?,?,?,?)', [(CODE, w, fold(w), r) for w, r in rank.items()])
    # Senses from English translation tables come after the word's own definitions.
    used = [senses[sid][:5] + (10000 + senses[sid][5],) for sid in terms] + list(glosses.values())
    db.executemany('INSERT OR IGNORE INTO senses VALUES(?,?,?,?,?,?)', used)
    rows = [(sid, CODE, w, fold(w), p, n) for sid, words in terms.items() for w, (p, n) in words.items()]
    rows += [(sid, CODE, head, fold(head), 0, '') for sid, _l, _p, _s, head, _pr in glosses.values()]
    db.executemany('INSERT OR IGNORE INTO terms VALUES(?,?,?,?,?,?)', rows)
    attested = set(rank)
    db.executemany('INSERT OR IGNORE INTO inflections VALUES(?,?,?,?,?,?,?)',
                   [(CODE, fold(f), f, l, '', '', p) for f, l, p in forms if f in attested and l in attested])
    db.executemany('INSERT OR IGNORE INTO native_pos VALUES(?,?,?)', [(CODE, fold(h), p) for h, p in native])
    if LANGUAGES[CODE].get('apostrophe'):
        # Text written with the modifier letter (kʼaat, as Wiktionary and the ALMG write it) reaches the typed spelling.
        db.executemany('INSERT OR IGNORE INTO inflections VALUES(?,?,?,?,?,?,?)', [(CODE, fold(w.replace("'", 'ʼ')), w.replace("'", 'ʼ'), w, '', '', '') for w in attested if "'" in w])
    described = {h: t + '\n' + lines[h] if h in lines else t for h, t in origins.items()}
    db.executemany('INSERT OR IGNORE INTO etymologies VALUES(?,?,?,?,?)', [(CODE, fold(h), h, t, '') for h, t in described.items()])
    db.commit()
    assert db.execute('PRAGMA integrity_check').fetchone()[0] == 'ok'
    counts = {t: db.execute(f'SELECT count(*) FROM {t}').fetchone()[0] for t in ('vocabulary', 'senses', 'terms', 'inflections', 'native_pos', 'etymologies')}
    db.execute('VACUUM'); db.close()
    packed = out / f'{CODE}.sqlite.gz'
    with path.open('rb') as stream, packed.open('wb') as output:
        with gzip.GzipFile(filename='', fileobj=output, mode='wb', mtime=0, compresslevel=6) as zipped: shutil.copyfileobj(stream, zipped)
    entry = {'version': 1, 'schema': 2, 'url': 'PENDING (not published)', 'database_bytes': path.stat().st_size,
             'compressed_bytes': packed.stat().st_size, 'database_sha256': sha(path), 'compressed_sha256': sha(packed),
             'counts': counts, 'fold_version': 3, 'license': 'CC BY-SA 4.0 / GFDL (Wiktionary); CC BY-SA 4.0 (FrequencyWords)'}
    (out / 'language-packs.json').write_text(json.dumps({'schema': 2, 'packs': {CODE: entry}}, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    report = {'counts': counts, 'noise_dropped': len(dropped), 'shared_senses': len(terms), 'gloss_senses': len(glosses), 'frequency_words': len(ranks),
              'headwords_added': len(rank) - len(ranks), 'descendant_lines': sum(1 for h in origins if h in lines), 'compressed_bytes': entry['compressed_bytes']}
    (out / f'{CODE}-report.json').write_text(json.dumps(report, indent=1) + '\n', encoding='utf-8')
    print(json.dumps(report))


def main():
    global CODE
    parser = argparse.ArgumentParser()
    parser.add_argument('cache')
    parser.add_argument('--code', default='vi', choices=sorted(LANGUAGES))
    parser.add_argument('--en-pack', type=pathlib.Path, default=pathlib.Path(r'C:/Users/emili/Documents/Codex/AMK/direct-dictionary-cache/packs-v9'))
    parser.add_argument('--out', type=pathlib.Path)
    args = parser.parse_args()
    CODE = args.code
    args.out = args.out or ROOT / f'build/language-packs-{CODE}'
    build(args.cache, args.en_pack, args.out)


if __name__ == '__main__':
    main()
