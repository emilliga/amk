"""Build the direct per-pair translation table from pinned sources.

Usage: python -I -X utf8 scripts/build-direct-translations.py <source-cache> <lexicon.sqlite> [--output PATH]

<source-cache> is the folder filled by download-direct-sources.py. <lexicon.sqlite> is
the joined lexicon (assets/lexicon-*.gzpart). The result is a standalone SQLite file
(default build/direct/direct-translations.sqlite) holding only `direct_translations`;
build-language-packs.py copies each source language's rows into that pack.

FreeDict deu-eng, hun-eng, rus-eng and pol-eng are never ingested: they are held out as independent
references for scripts/evaluate-translations.py.
"""
import argparse, collections, gzip, hashlib, json, math, pathlib, re, sqlite3, sys, tarfile, time
import xml.etree.ElementTree as ET

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import direct_edges as de
import sense_bridges as sb
import v8_languages as v8

ROOT = pathlib.Path(__file__).resolve().parents[1]
HOLDOUT = {'deu-eng', 'hun-eng', 'rus-eng', 'pol-eng', 'ell-eng', 'lat-eng'}
ISO3 = {'eng': 'en', 'spa': 'es', 'deu': 'de', 'fra': 'fr', 'ita': 'it', 'hun': 'hu', 'por': 'pt', 'tur': 'tr',
        'rus': 'ru', 'pol': 'pl', 'nld': 'nl', 'ces': 'cs', 'ell': 'el', 'lat': 'la', 'hin': 'hi', 'san': 'sa', 'jpn': 'ja'}
NATIVE_EDITIONS = ['es', 'de', 'fr', 'it', 'pt', 'tr', 'ru', 'pl', 'nl', 'cs', 'el', 'ja']
TOP = 3  # targets kept per (frequent source word, target language)
RARE_CONFIDENCE = 0.9  # outside the top-100k source words: one target, multi-source only
LABEL = 48  # characters of meaning label kept
HARMFUL_LABEL = de.HARMFUL_LABEL
HARMFUL_TAGS = de.HARMFUL_TAGS
SCHEMA = '''CREATE TABLE direct_translations(src_lang TEXT,src_folded TEXT,src_word TEXT,tgt_lang TEXT,tgt_word TEXT,
 sense_id TEXT,sense_label TEXT,pos TEXT,rank INTEGER,source TEXT,confidence REAL,
 PRIMARY KEY(src_lang,src_folded,tgt_lang,src_word,tgt_word)) WITHOUT ROWID;'''
# The primary key already serves the lookup (src_lang,src_folded,tgt_lang); a separate
# rank index would only add about a quarter to the pack size for at most 4 rows per key.


def log(**values):
    """One JSON line; escaped ASCII when the console cannot encode it (a cp1252 Windows console)."""
    try: print(json.dumps(values, ensure_ascii=False), flush=True)
    except UnicodeEncodeError: print(json.dumps(values), flush=True)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('cache'); parser.add_argument('lexicon')
    parser.add_argument('--output', default=str(ROOT / 'build/direct/direct-translations.sqlite'))
    parser.add_argument('--work', default=None)
    parser.add_argument('--skip-ingest', action='store_true', help='reuse the candidate table of a previous run')
    parser.add_argument('--no-bridges', action='store_true', help='skip shared-sense bridges (sense_bridges.py)')
    parser.add_argument('--bridges-only', action='store_true', help='redo only the bridges of an existing --output table')
    parser.add_argument('--third-editions', action='store_true', help='also use the cs/nl/pl/ru translation tables as bridge evidence')
    parser.add_argument('--variants-only', action='store_true', help='redo only the final passes (narrow form senses, spelling variants) on an existing --output table')
    parser.add_argument('--never-targets-only', action='store_true', help='apply only the reviewed never-target pass to an existing --output table')
    options = parser.parse_args()
    if options.never_targets_only:
        output = pathlib.Path(options.output); out = sqlite3.connect(output); stats = collections.Counter()
        resolve_never_targets(out, stats)
        assert out.execute('PRAGMA integrity_check').fetchone()[0] == 'ok'
        out.execute('VACUUM'); out.close(); write_manifest(output, stats, 0); return
    if options.variants_only:
        output = pathlib.Path(options.output); lexicon = sqlite3.connect(f'file:{options.lexicon}?mode=ro', uri=True)
        out = sqlite3.connect(output); stats = collections.Counter()
        resolve_narrow_forms(out, pathlib.Path(options.cache), load_pins(), stats); resolve_variants(out, lexicon, stats); resolve_never_targets(out, stats)
        out.execute('VACUUM'); out.close(); write_manifest(output, stats, 0); return
    cache = pathlib.Path(options.cache); output = pathlib.Path(options.output); output.parent.mkdir(parents=True, exist_ok=True)
    work_path = pathlib.Path(options.work) if options.work else output.with_name('work.sqlite')
    pins = load_pins()
    lexicon = sqlite3.connect(f'file:{options.lexicon}?mode=ro', uri=True)
    if not options.skip_ingest and work_path.exists(): work_path.unlink()
    work = sqlite3.connect(work_path)
    work.executescript('PRAGMA journal_mode=OFF;PRAGMA synchronous=OFF;PRAGMA temp_store=FILE;PRAGMA cache_size=-400000;')
    if not options.skip_ingest:
        ingest(work, cache, pins, lexicon)
    sensitive = sensitive_words(cache, pins, lexicon)
    if options.bridges_only:
        out = sqlite3.connect(output); stats = collections.Counter()
        out.execute('DELETE FROM direct_translations WHERE source=?', (sb.CODE,)); out.commit()
        add_bridges(out, work, lexicon, load_opus(cache, pins), load_frequency(lexicon), sensitive, load_overrides(), stats, output, cache if options.third_editions else None, pins)
        resolve_narrow_forms(out, cache, pins, stats); resolve_variants(out, lexicon, stats); resolve_never_targets(out, stats)
        out.execute('VACUUM'); out.close(); write_manifest(output, stats, 0); return
    rank(work, cache, pins, lexicon, output, sensitive, bridges=not options.no_bridges, third=options.third_editions)


def load_pins():
    """Pinned sources: the eight-language set plus the ru/pl/nl/cs and el/la additions."""
    pins = {}
    for name in ('docs/direct-sources.json', 'docs/new-language-sources.json', 'docs/new-language-sources-el-la.json',
                 'docs/new-language-sources-v8.json'):
        path = ROOT / name
        if path.exists(): pins.update({x['file']: x for x in json.loads(path.read_text(encoding='utf-8'))['sources']})
    return pins


class OpusCounts:
    """Alignment counts stored once per unordered pair, keyed by one joined string (half the memory)."""
    def __init__(self): self.counts = collections.defaultdict(int)
    @staticmethod
    def _key(a, x, b, y): return f'{a}{x}{b}{y}' if a <= b else f'{b}{y}{a}{x}'
    def add(self, a, x, b, y, count): self.counts[self._key(a, x, b, y)] += count
    def get(self, key, default=0): return self.counts.get(self._key(*key), default)
    def __getitem__(self, key): return self.counts[self._key(*key)]
    def __contains__(self, key): return self._key(*key) in self.counts
    def __len__(self): return len(self.counts)


def verify(path, pins, cache):
    rel = path.relative_to(cache).as_posix()
    pin = pins.get(rel)
    if not pin: raise SystemExit(f'Unpinned source: {rel}')
    with path.open('rb') as f:
        if hashlib.file_digest(f, 'sha256').hexdigest() != pin['sha256']: raise SystemExit(f'Hash mismatch: {rel}')


def ingest(work, cache, pins, lexicon):
    work.execute('''CREATE TABLE cand(src_lang TEXT,src_word TEXT,tgt_lang TEXT,tgt_word TEXT,pos TEXT,label TEXT,
        ord INTEGER,source TEXT,edition TEXT,register INTEGER)''')
    batch = []

    def add(edge, edition):
        src, word, tgt, value, pos, label, order, source, tags = edge
        if src == tgt or word == value and source.startswith('xwikt-gloss'): return
        if de.harmful(tags, label): return  # a derogatory sense never produces an edge, in any direction
        register = 1 if tags else 0
        batch.append((src, word, tgt, value, pos, label, order, source, edition, register))
        if len(batch) >= 50000: flush()

    def flush():
        work.executemany('INSERT INTO cand VALUES(?,?,?,?,?,?,?,?,?,?)', batch); batch.clear()

    # 1. Native Wiktionary editions.
    for code in NATIVE_EDITIONS:
        path = cache / f'kaikki/{code}-extract.jsonl.gz'
        if not path.exists(): log(missing=str(path)); continue
        verify(path, pins, cache); started = time.time(); n = 0
        with gzip.open(path, 'rt', encoding='utf-8') as f:
            for line in f:
                entry = json.loads(line); n += 1
                for edge in de.native_edges(entry, code):
                    add(edge, code); add(de.reverse(edge), code)
        flush(); work.commit(); log(native=code, entries=n, seconds=round(time.time() - started))
    # 2. English-Wiktionary glosses of foreign headwords.
    for code in de.LANGS[1:]:
        path = cache / f'kaikki/en-{code}.jsonl.gz'
        verify(path, pins, cache); n = 0
        with gzip.open(path, 'rt', encoding='utf-8') as f:
            for line in f:
                entry = json.loads(line)
                if entry.get('lang_code', code) != code: continue
                n += 1
                for edge in de.english_gloss_edges(entry, code):
                    add(edge, 'en'); add(de.reverse(edge), 'en')
        flush(); work.commit(); log(english_glosses=code, entries=n)
    # 3. English translation tables already in the lexicon (EN -> X, and reversed).
    excluded = set(json.loads((ROOT / 'docs/shared-dictionary-repairs.json').read_text(encoding='utf-8'))['excludedSenses'])
    rows = lexicon.execute('''SELECT s.id,s.source_word,s.pos,s.label,t.language,t.word,t.priority,t.notes
        FROM senses s JOIN terms t ON t.sense_id=s.id WHERE s.source_language='en' AND t.language!='en' ''')
    n = 0
    for sid, word, pos, label, language, value, priority, notes in rows:
        if sid in excluded: continue
        tags = [x.strip() for x in (notes or '').split(',') if x.strip()]
        edge = ('en', word, language, value, pos, label, priority, 'enwikt', tags)
        add(edge, 'en'); add(de.reverse(edge), 'en'); n += 1
    flush(); work.commit(); log(lexicon_edges=n)
    # 4. FreeDict (TEI), except the held-out references.
    for path in sorted((cache / 'freedict').glob('*.src.tar.xz')):
        name = path.name.split('.')[0]
        if name in HOLDOUT: continue
        a, b = (ISO3[x] for x in name.split('-'))
        verify(path, pins, cache); n = 0
        for word, pos, value in freedict_pairs(path):
            edge = (a, word, b, value, pos, '', 0, 'freedict', [])
            add(edge, 'freedict'); add(de.reverse(edge), 'freedict'); n += 1
        flush(); work.commit(); log(freedict=name, pairs=n)
    # 5. JMdict glosses of Japanese headwords (ja -> en/de/fr/ru/es/hu/nl, and reversed).
    path = cache / 'jmdict/JMdict.gz'
    if path.exists():
        verify(path, pins, cache); n = 0
        for entry in v8.jmdict_entries(path):
            for edge in v8.jmdict_edges(entry, de.gloss_terms, de.LANGS):
                add(edge, 'jmdict'); add(de.reverse(edge), 'jmdict'); n += 1
        flush(); work.commit(); log(jmdict_edges=n)
    else: log(missing=str(path))
    work.execute('CREATE INDEX cand_key ON cand(src_lang,src_word,tgt_lang,tgt_word)')
    work.commit()


FREEDICT_POS = {'n': 'noun', 'v': 'verb', 'adj': 'adj', 'adv': 'adv', 'pron': 'pron', 'num': 'num', 'conj': 'conj',
                'prep': 'prep', 'int': 'intj', 'intj': 'intj', 'art': 'article', 'pn': 'name', 'noun': 'noun',
                'verb': 'verb', 'adjective': 'adj', 'adverb': 'adv', 'propn': 'name', 'det': 'det'}


def freedict_pairs(path):
    def tag(e): return e.tag.rsplit('}', 1)[-1]
    with tarfile.open(path) as archive:
        member = next(m for m in archive.getmembers() if m.name.endswith('.tei'))
        with archive.extractfile(member) as stream:
            for _, e in ET.iterparse(stream, events=('end',)):
                if tag(e) != 'entry':
                    if tag(e) == 'teiHeader': e.clear()
                    continue
                heads = [''.join(o.itertext()).strip() for f in e if tag(f) == 'form' for o in f if tag(o) == 'orth']
                pos_values = [''.join(p.itertext()).strip().lower() for p in e.iter() if tag(p) == 'pos']
                pos = FREEDICT_POS.get(pos_values[0] if pos_values else '', '')
                quotes = []
                for cit in e.iter():
                    if tag(cit) == 'cit' and cit.attrib.get('type') == 'trans':
                        quotes += [''.join(q.itertext()).strip() for q in cit if tag(q) == 'quote']
                for head in heads[:1]:
                    if not de.valid_term(head): continue
                    for value in dict.fromkeys(quotes):
                        if de.valid_term(value): yield head, pos, value
                e.clear()


def sensitive_words(cache, pins, lexicon):
    """Words whose every non-form sense is a slur or derogatory term, per language.

    Computed from the sources rather than hand-listed: an ordinary word is never
    allowed to translate into one of these. docs/sensitive-terms.json adds reviewed
    extra words and removes reviewed false positives.
    """
    out = collections.defaultdict(set)
    for code in de.LANGS[1:]:
        senses = collections.defaultdict(list)
        with gzip.open(cache / f'kaikki/en-{code}.jsonl.gz', 'rt', encoding='utf-8') as f:
            for line in f:
                entry = json.loads(line)
                for sense in entry.get('senses', []) or []:
                    if sense.get('form_of') or sense.get('alt_of'): continue
                    tags = set(sense.get('tags', []) or [])
                    gloss = ' '.join(sense.get('glosses', []) or [])
                    senses[entry.get('word', '')].append(bool(tags & HARMFUL_TAGS) or bool(HARMFUL_LABEL.search(gloss)))
        out[code] = {word for word, flags in senses.items() if flags and all(flags)}
    english = collections.defaultdict(list)
    for word, label in lexicon.execute("SELECT source_word,label FROM senses WHERE source_language='en'"):
        english[word].append(bool(HARMFUL_LABEL.search(label or '')))
    out['en'] = {word for word, flags in english.items() if flags and all(flags)}
    reviewed = ROOT / 'docs/sensitive-terms.json'
    if reviewed.exists():
        data = json.loads(reviewed.read_text(encoding='utf-8'))
        for item in data.get('add', []): out[item['language']].add(item['word'])
        for item in data.get('allow', []): out[item['language']].discard(item['word'])
    log(sensitive={k: len(v) for k, v in out.items()})
    return {k: {de.fold(w) for w in v} for k, v in out.items()}


def load_overrides():
    path = ROOT / 'docs/translation-overrides.json'
    data = json.loads(path.read_text(encoding='utf-8')) if path.exists() else {'overrides': []}
    suppress = set(); prefer = {}
    for item in data['overrides']:
        if item['action'] == 'suppress_source': continue  # whole spellings: resolve_variants
        key = (item['src_lang'], de.fold(item['src_word']), item['tgt_lang'], de.fold(item['tgt_word']))
        if item['action'] == 'suppress':
            suppress.add(key); suppress.add((key[2], key[3], key[0], key[1]))  # symmetric
        elif item['action'] == 'prefer':
            prefer[key] = item.get('rank', 0)
        # 'suppress_source' (whole spellings) is applied by resolve_variants.
    # Words whose meaning depends on the clause (e.g. English 'would') get no direct pairs at all.
    reviews = json.loads((ROOT / 'docs/translation-reviews.json').read_text(encoding='utf-8'))
    context = {(x['source_language'], de.fold(x['source_word'])) for x in reviews.get('context_required', [])}
    return suppress, prefer, context


STAGE = """CREATE TABLE stage(src_lang TEXT,src_folded TEXT,src_word TEXT,tgt_lang TEXT,tgt_word TEXT,sense_id TEXT,
 sense_label TEXT,pos TEXT,position INTEGER,source TEXT,confidence REAL,score REAL,agreeing INTEGER,
 PRIMARY KEY(src_lang,src_folded,tgt_lang,src_word,tgt_word)) WITHOUT ROWID;"""
SPELLING = 1.5  # score for the most frequent exact spelling among words that share a fold


def resolve_spellings(out, stats):
    """Rank every spelling that shares a fold together, and drop weak spellings that would hijack it.

    The apps look up by fold and prefer the typed spelling. A typed spelling without rows (soll,
    zeit) then sees all spellings ordered by rank, so ranks are assigned across the fold. A
    spelling whose rows are all single-family and weak, or proper names only, is dropped when
    another spelling of the same fold has agreeing evidence: Söll (a place) and the rare
    preposition zeit no longer answer for soll and Zeit.
    """
    weak = out.execute('''WITH g AS (SELECT src_lang,src_folded,tgt_lang,src_word,max(agreeing) f,max(confidence) c,
          sum(pos!='name') common_rows FROM stage GROUP BY 1,2,3,4),
        strong AS (SELECT DISTINCT src_lang,src_folded,tgt_lang FROM g WHERE f>=2)
        SELECT g.src_lang,g.src_folded,g.tgt_lang,g.src_word FROM g JOIN strong USING(src_lang,src_folded,tgt_lang)
        WHERE g.f<2 AND (g.c<0.8 OR g.common_rows=0)''').fetchall()
    out.executemany('DELETE FROM stage WHERE src_lang=? AND src_folded=? AND tgt_lang=? AND src_word=?', weak)
    stats['weak_spelling_rows'] = len(weak)
    out.execute('''INSERT INTO direct_translations SELECT src_lang,src_folded,src_word,tgt_lang,tgt_word,sense_id,sense_label,pos,
        row_number() OVER (PARTITION BY src_lang,src_folded,tgt_lang ORDER BY score DESC,position,tgt_word)-1,source,confidence
        FROM stage''')
    out.execute('DROP TABLE stage'); out.commit()


def renumber(out, keys):
    """Ranks 0.. per (src_lang, src_folded, tgt_lang), keeping the existing order."""
    for key in sorted(keys):
        rows = out.execute('SELECT src_word,tgt_word FROM direct_translations WHERE src_lang=? AND src_folded=? AND tgt_lang=? ORDER BY rank,tgt_word', key).fetchall()
        out.executemany('UPDATE direct_translations SET rank=? WHERE src_lang=? AND src_folded=? AND tgt_lang=? AND src_word=? AND tgt_word=?',
                        [(n, *key, w, t) for n, (w, t) in enumerate(rows)])


def resolve_narrow_forms(out, cache, pins, stats):
    """Final pass: a headword that is mainly a form of another word (direct_edges.narrow_form_senses,
    e.g. es pilla, a form of pillar and pillo) loses a narrow sense whose English targets are offensive
    and attested only by English Wiktionary while its lemma reads harmlessly
    (direct_edges.offensive_narrow_labels: pilla -> '(Ecuador) prostitute'). The rows of that sense go
    in every target language, with the reversed English gloss rows, so the apps answer from the lemma.
    """
    def rows(lang, word):
        return out.execute('SELECT tgt_lang,tgt_word,source,sense_label FROM direct_translations WHERE src_lang=? AND src_folded=? AND src_word=?',
                           (lang, de.fold(word), word)).fetchall()
    removed = heads = 0; affected = set(); examples = []
    for code in de.LANGS[1:]:
        path = cache / f'kaikki/en-{code}.jsonl.gz'
        verify(path, pins, cache)
        with gzip.open(path, 'rt', encoding='utf-8') as f:
            found = de.narrow_form_senses(e for e in map(json.loads, f) if e.get('lang_code', code) == code)
        for head, (labels, lemmas) in sorted(found.items()):
            own = [r for r in rows(code, head) if r[3] in labels]
            if not own: continue
            lemma_targets = [w for lemma in sorted(lemmas) for t, w, _, _ in rows(code, lemma) if t == 'en']
            drop = de.offensive_narrow_labels(own, lemma_targets)
            if not drop: continue
            heads += 1; folded = de.fold(head); marks = ','.join('?' * len(drop))
            affected |= {(code, folded, t) for t, _, _, label in own if label in drop}
            removed += out.execute(f'DELETE FROM direct_translations WHERE src_lang=? AND src_folded=? AND src_word=? AND sense_label IN ({marks})',
                                   (code, folded, head, *sorted(drop))).rowcount
            for value in sorted({w for t, w, _, label in own if t == 'en' and label in drop}):
                back = out.execute("SELECT src_folded FROM direct_translations WHERE src_lang='en' AND src_folded=? AND src_word=? AND tgt_lang=? AND tgt_word=? AND source='g'",
                                   (de.fold(value), value, code, head)).fetchall()
                affected |= {('en', f, code) for f, in back}
                removed += out.execute("DELETE FROM direct_translations WHERE src_lang='en' AND src_folded=? AND src_word=? AND tgt_lang=? AND tgt_word=? AND source='g'",
                                       (de.fold(value), value, code, head)).rowcount
            if len(examples) < 40: examples.append(f'{code}:{head}')
        log(narrow_forms=code, candidates=len(found))
    renumber(out, affected); out.commit()
    stats['narrow_form_words'] = heads; stats['narrow_form_rows_dropped'] = removed
    log(narrow_form_words=heads, rows_dropped=removed, examples=examples)


def resolve_form_readings(out, lexicon, opus, stats, work=None):
    """Final pass: give an inflected form its lemma's reading (direct_edges.merge_form_reading).
    A form with rows of its own answers only from them in the apps, so es barata ('cheap', a form
    of barato) showed only its own sense 'cockroach'. The lemma's top targets join the form's rows
    (source 'L', with the lemma's sense) when OPUS aligns the form with them, ahead of every own row
    the corpus uses less. Forms come from the lexicon's inflections; only frequent forms count.
    A form whose first English target is offensive leads with a harmless lemma reading that its own
    source candidates (work.cand) also give: es zorra 'fox' (zorro) before 'bitch'.
    Lemma readings come from the fold's most frequent spelling only (es anos: años 'year', not the
    rare anos, plural of ano 'anus'). A word that a frequent row-less form falls back to keeps its
    own first row when that form is not also a form of the reading's lemma (merge_form_reading
    keep_first: cs moci 'can' for mohl, not moc 'power'; es barata still leads with barato 'cheap',
    since baratas is a form of barato too). So does a form whose own first English row is an
    object pronoun or an adverbial phrase (direct_edges.keeps_own_reading: ru мне 'me', дома 'at home').
    """
    frequent = set(lexicon.execute('SELECT language,folded FROM vocabulary WHERE rank<=100000'))
    spelling_rank = {(language, de.lower(word, language)): rank for language, word, rank in lexicon.execute(
        'SELECT language,word,rank FROM vocabulary ORDER BY rank DESC')}
    keys = collections.defaultdict(set)
    for lang, folded, tgt_lang in out.execute('SELECT DISTINCT src_lang,src_folded,tgt_lang FROM direct_translations'):
        keys[(lang, folded)].add(tgt_lang)
    spellings = collections.defaultdict(set)
    for language, folded, word, lemma in lexicon.execute('SELECT language,folded,word,lemma FROM inflections'):
        lemma_folded = de.fold(lemma)
        if lemma_folded == folded or (language, folded) not in frequent: continue
        spellings[(language, folded)].add((word, lemma_folded, de.lower(lemma, language)))
    fallback = collections.defaultdict(list)  # (lang, lemma, tgt) -> lemma sets of the row-less forms that fall back to it
    for (language, folded), pairs in spellings.items():
        form_lemmas = frozenset(l for _, l, _ in pairs)
        for lemma_folded in form_lemmas:
            for tgt in keys.get((language, lemma_folded), set()) - keys.get((language, folded), set()):
                fallback[(language, lemma_folded, tgt)].append(form_lemmas)
    forms = {}
    for key, pairs in spellings.items():
        best = min(spelling_rank.get((key[0], de.lower(w, key[0])), 10**7) for w, *_ in pairs)
        forms[key] = {p for p in pairs if spelling_rank.get((key[0], de.lower(p[0], key[0])), 10**7) == best}
    select = 'SELECT * FROM direct_translations WHERE src_lang=? AND src_folded=? AND tgt_lang=? ORDER BY rank'
    added = changed = 0; examples = []
    for (lang, folded), lemmas in sorted(forms.items()):
        targets = [t for (t,) in out.execute('SELECT DISTINCT tgt_lang FROM direct_translations WHERE src_lang=? AND src_folded=?', (lang, folded))]
        word = sorted(lemmas)[0][0]; reading = {l for _, l, _ in lemmas}
        for tgt_lang in targets:
            own = out.execute(select, (lang, folded, tgt_lang)).fetchall()
            info = {}
            for _, lemma_folded, lemma in sorted(lemmas):
                rows = out.execute(select, (lang, lemma_folded, tgt_lang)).fetchall()
                exact = [r for r in rows if de.lower(r[2], lang) == lemma]  # the lemma's own spelling (año, not ano)
                for row in (exact or rows)[:3]:
                    info.setdefault(de.fold(row[4]), row)
            if not info: continue
            own_order = list(dict.fromkeys(de.fold(r[4]) for r in own))
            attested = frozenset()
            if work is not None and tgt_lang == 'en' and own_order and de.OFFENSIVE_EN.search(own_order[0]):
                words = {r[2] for r in own} | {word}
                attested = frozenset(de.fold(w) for src in words for (w,) in work.execute(
                    'SELECT DISTINCT tgt_word FROM cand WHERE src_lang=? AND src_word=? AND tgt_lang=?', (lang, src, tgt_lang)))
            merged = de.merge_form_reading(own_order, list(info), lambda t: opus.get((lang, folded, tgt_lang, t), 0), attested,
                                          any(not reading & s for s in fallback.get((lang, folded, tgt_lang), ()))
                                          or (tgt_lang == 'en' and bool(own) and de.keeps_own_reading(own[0][7], de.fold(own[0][4]), next(iter(info)))))
            if [target for target, _ in merged] == own_order: continue  # unchanged (cs fena: own 'dog' moves up)
            rows = []
            for target, from_lemma in merged:
                if from_lemma:
                    lemma_row = info[target]
                    rows.append((lang, folded, word, tgt_lang, lemma_row[4], lemma_row[5], lemma_row[6], lemma_row[7], 0, 'L', lemma_row[10]))
                    added += 1
                else:
                    rows += [r for r in own if de.fold(r[4]) == target]
            out.execute('DELETE FROM direct_translations WHERE src_lang=? AND src_folded=? AND tgt_lang=?', (lang, folded, tgt_lang))
            out.executemany('INSERT OR IGNORE INTO direct_translations VALUES(?,?,?,?,?,?,?,?,?,?,?)',
                            [(*r[:8], position, *r[9:]) for position, r in enumerate(rows)])
            changed += 1
            if merged[0][1] and len(examples) < 60: examples.append(f'{lang}:{word}>{tgt_lang}:{rows[0][4]}')
    out.commit()
    stats['form_reading_rows_added'] = added; stats['form_reading_keys'] = changed
    log(form_reading_rows=added, keys=changed, examples=examples)


def never_targets():
    data = json.loads((ROOT / 'docs/sensitive-terms.json').read_text(encoding='utf-8'))
    out = collections.defaultdict(set)
    for item in data.get('never_target', []): out[item['language']].add(de.fold(item['word']))
    return out


def resolve_never_targets(out, stats):
    """Last pass: delete every row that reaches a reviewed never-target from another word
    (direct_edges.never_target_blocked), in all directions and from every source code, then
    renumber the affected keys so rank 0 stays the best remaining target."""
    never = never_targets(); affected = set(); removed = []
    for tgt_lang, words in never.items():
        for row in out.execute('SELECT src_lang,src_folded,src_word,tgt_word FROM direct_translations WHERE tgt_lang=?', (tgt_lang,)).fetchall():
            if de.never_target_blocked(row[0], row[1], tgt_lang, de.fold(row[3]), never):
                out.execute('DELETE FROM direct_translations WHERE src_lang=? AND src_folded=? AND src_word=? AND tgt_lang=? AND tgt_word=?', (*row[:3], tgt_lang, row[3]))
                affected.add((row[0], row[1], tgt_lang)); removed.append(f'{row[0]}:{row[2]}>{row[3]}')
    renumber(out, affected); out.commit()
    stats['never_target_rows_dropped'] = len(removed)
    log(never_target_rows=len(removed), examples=removed[:20])


def resolve_variants(out, lexicon, stats):
    """Final pass, after the bridges: drop source spellings that would answer for another spelling of
    the same fold (direct_edges.variant_drops), and reviewed whole spellings ('suppress_source' in
    docs/translation-overrides.json, e.g. archaic tr abd 'slave' under the common ABD). Ranks are then
    renumbered per (src_lang, src_folded, tgt_lang), so rank 0 stays the best remaining target.
    """
    reviewed = json.loads((ROOT / 'docs/translation-overrides.json').read_text(encoding='utf-8'))['overrides']
    drop = {(x['src_lang'], x['src_word']) for x in reviewed if x['action'] == 'suppress_source'}
    stats['suppressed_source_rows'] = sum(out.execute('SELECT count(*) FROM direct_translations WHERE src_lang=? AND src_word=?', k).fetchone()[0] for k in drop)
    attested = {}
    for language, word, best in lexicon.execute('SELECT language,word,min(rank) FROM vocabulary WHERE rank<? GROUP BY 1,2', (de.ATTESTED,)):
        key = (language, de.lower(word, language)); attested[key] = min(best, attested.get(key, best))
    groups = out.execute('''SELECT src_lang,src_folded FROM (SELECT DISTINCT src_lang,src_folded,src_word FROM direct_translations)
        GROUP BY 1,2 HAVING count(*)>1''').fetchall()
    variants = 0
    for lang, folded in groups:
        spellings = collections.defaultdict(lambda: collections.defaultdict(set))
        for word, tgt_lang, tgt_word in out.execute('SELECT src_word,tgt_lang,tgt_word FROM direct_translations WHERE src_lang=? AND src_folded=?', (lang, folded)):
            if (lang, word) not in drop: spellings[word][tgt_lang].add(de.fold(tgt_word))
        if len(spellings) < 2: continue
        found = de.variant_drops(lang, spellings, lambda low: attested.get((lang, low), 10**7))
        drop |= {(lang, w) for w in found}; variants += len(found)
    affected = set(); removed = 0
    for lang, word in sorted(drop):
        rows = out.execute('SELECT DISTINCT src_folded,tgt_lang FROM direct_translations WHERE src_lang=? AND src_word=?', (lang, word)).fetchall()
        affected |= {(lang, f, t) for f, t in rows}
        removed += out.execute('DELETE FROM direct_translations WHERE src_lang=? AND src_word=?', (lang, word)).rowcount
    renumber(out, affected); out.commit()
    stats['variant_spellings_dropped'] = variants; stats['variant_rows_dropped'] = removed
    log(variant_spellings=variants, suppressed_sources=len(drop) - variants, rows_dropped=removed)


def load_frequency(lexicon):
    """Best vocabulary rank per (language, folded)."""
    frequency = {}
    for language, folded, best in lexicon.execute('SELECT language,folded,min(rank) FROM vocabulary GROUP BY language,folded'):
        frequency[(language, folded)] = best
    log(frequency_keys=len(frequency))
    return frequency


def load_opus(cache, pins):
    """OPUS alignment counts, keyed by folded words in both directions."""
    opus = OpusCounts()
    for path in sorted((cache / 'opus').glob('*.dic.gz')):
        verify(path, pins, cache)
        a, b = path.name.split('.')[0].split('-')
        with gzip.open(path, 'rt', encoding='utf-8', errors='replace') as f:
            for line in f:
                parts = line.rstrip('\n').split('\t')
                if len(parts) < 4 or not parts[0].isdigit(): continue
                count = int(parts[0])
                if count < 2: continue
                x, y = de.fold(parts[2]), de.fold(parts[3])
                opus.add(a, x, b, y, count)
    log(opus_pairs=len(opus))
    return opus


def bridge_groups(work, lexicon, cache=None, pins=None):
    """Sense groups: sense-labelled native translation tables, English Wiktionary senses, then third editions."""
    excluded = set(json.loads((ROOT / 'docs/shared-dictionary-repairs.json').read_text(encoding='utf-8'))['excludedSenses'])
    yield from sb.groups_from_rows(work.execute(
        "SELECT edition,src_word,tgt_lang,tgt_word,pos,label FROM cand WHERE source='xwikt' ORDER BY edition,src_word,pos,label"))
    current = None; members = []; meta = None
    for sid, word, pos, label, language, value, notes in lexicon.execute('''SELECT s.id,s.source_word,s.pos,s.label,t.language,t.word,t.notes
          FROM senses s JOIN terms t ON t.sense_id=s.id WHERE s.source_language='en' ORDER BY s.id'''):
        if sid in excluded: continue
        if sid != current:
            if meta and len(members) > 2: yield meta + (members,)
            current = sid; members = [('en', word)]; meta = ('en', pos or '', label or '')
        tags = [x.strip() for x in (notes or '').split(',') if x.strip()]
        if de.harmful(tags, label or ''): continue
        if (language, value) not in members: members.append((language, value))
    if meta and len(members) > 2: yield meta + (members,)
    for code in sb.THIRD_EDITIONS if cache else ():
        path = cache / f'kaikki/{code}-extract.jsonl.gz'
        if not path.exists(): log(missing=str(path)); continue
        verify(path, pins, cache); n = 0
        with gzip.open(path, 'rt', encoding='utf-8') as f:
            for line in f:
                for group in sb.edition_groups(json.loads(line), code, de.LANGS, de.valid_term):
                    n += 1; yield group
        log(bridge_edition=code, groups=n)


def add_bridges(out, work, lexicon, opus, frequency, sensitive, overrides, stats, output, cache=None, pins=None):
    """Fill direct-pair gaps of frequent words from shared translation-table senses (sense_bridges.py)."""
    started = time.time(); suppress, _, context = overrides
    have = set(out.execute('SELECT DISTINCT src_lang,src_folded,tgt_lang FROM direct_translations'))
    gaps = []
    for src in de.LANGS:
        common = {f for (f,) in lexicon.execute('SELECT folded FROM vocabulary WHERE language=? ORDER BY rank LIMIT ?', (src, sb.COMMON))}
        gaps += [(src, f, tgt) for f in common for tgt in de.LANGS if tgt != src and (src, f, tgt) not in have]
    log(bridge_gaps=len(gaps))

    def blocked(src, src_folded, tgt, tgt_folded):
        if (src, src_folded, tgt, tgt_folded) in suppress: return 'suppressed'
        if (src, src_folded) in context or (tgt, tgt_folded) in context: return 'context_required'
        if tgt_folded in sensitive.get(tgt, set()) and src_folded not in sensitive.get(src, set()): return 'sensitive_blocked'
        return None

    scratch_path = output.with_name('bridges-scratch.sqlite')
    if scratch_path.exists(): scratch_path.unlink()
    scratch = sqlite3.connect(scratch_path)
    rows, filtered = sb.select(sb.fill(scratch, bridge_groups(work, lexicon, cache, pins), gaps, de.fold), opus, frequency, de.fold, de.score, blocked)
    scratch.close(); scratch_path.unlink()
    out.executemany('INSERT OR IGNORE INTO direct_translations VALUES(?,?,?,?,?,?,?,?,?,?,?)',
                    [(src, folded, word, tgt, value, de.sense_id('bridge', src, word, pos, label), (label or word)[:LABEL], pos,
                      position, sb.CODE, conf) for src, folded, word, tgt, value, pos, label, conf, position, _ in rows])
    out.commit()
    for key, value in filtered.items(): stats['bridge_' + key if not key.startswith('bridge') else key] += value
    stats['bridged_rows'] = len(rows)
    for src, _, _, tgt, *_ in rows: stats[f'bridge {src}>{tgt}'] += 1
    log(bridged=len(rows), seconds=round(time.time() - started), filtered=dict(filtered))


def rank(work, cache, pins, lexicon, output, sensitive, bridges=True, third=False):
    frequency = load_frequency(lexicon)
    spelling_rank = {(language, word): best for language, word, best in lexicon.execute('SELECT language,word,min(rank) FROM vocabulary GROUP BY language,word')}
    opus = load_opus(cache, pins)
    # Inflected target forms (running, walking) yield to their lemma when both are candidates.
    lemma_of = collections.defaultdict(set)
    for language, folded, lemma in lexicon.execute('SELECT language,folded,lemma FROM inflections'):
        lemma_folded = de.fold(lemma)
        if lemma_folded != folded: lemma_of[(language, folded)].add(lemma_folded)
    log(inflected_forms=len(lemma_of))
    suppress, prefer, context = load_overrides()
    preferred_seen = set()
    if output.exists(): output.unlink()
    out = sqlite3.connect(output)
    out.executescript('PRAGMA journal_mode=OFF;PRAGMA synchronous=OFF;' + SCHEMA + STAGE)
    stats = collections.Counter(); kept = []

    def emit(group):
        src_lang, src_word, tgt_lang = group[0][0], group[0][1], group[0][2]
        src_folded = de.fold(src_word)
        src_rank = frequency.get((src_lang, src_folded))
        common_source = src_rank is not None and src_rank <= 100000
        # Frequency of this exact spelling (Zeit vs zeit, Soll vs Söll) orders spellings that share a fold.
        exact_rank = spelling_rank.get((src_lang, src_word))
        spelling_score = max(0.0, 7 - math.log10(exact_rank)) / 7 if exact_rank else 0.0
        scored = []
        for row in group:
            _, _, _, value, sources, pos, label, ord_, edition, register = row
            tgt_folded = de.fold(value)
            key = (src_lang, src_folded, tgt_lang, tgt_folded)
            if key in suppress: stats['suppressed'] += 1; continue
            if (src_lang, src_folded) in context or (tgt_lang, tgt_folded) in context:
                stats['context_required'] += 1; continue
            if tgt_folded in sensitive.get(tgt_lang, set()) and src_folded not in sensitive.get(src_lang, set()):
                stats['sensitive_blocked'] += 1; continue
            source_set = sorted(set(sources.split('|')))
            conf = de.confidence(source_set)
            count = opus.get(key, 0)
            tgt_rank = frequency.get((tgt_lang, tgt_folded))
            if tgt_rank is None and len(source_set) == 1 and count == 0: stats['unknown_target'] += 1; continue
            if not common_source and len(source_set) == 1 and count == 0: stats['rare_single'] += 1; continue
            agreeing = de.families(source_set)
            value_score = de.score(conf, count, tgt_rank, len(value.split()), register, ord_, agreeing)
            if key in prefer: value_score = 1000 - prefer[key]; preferred_seen.add(key)
            scored.append([value_score, value, pos, label, edition, de.source_codes(source_set), conf, count, tgt_folded, agreeing])
        present = {item[8] for item in scored}
        for item in scored:
            if lemma_of.get((tgt_lang, item[8]), set()) & present: item[0] -= 2.5
        scored.sort(key=lambda x: (-x[0], x[1]))
        position = 0
        # Size budget (pack growth <= 25%): frequent source words keep TOP targets; rarer
        # words keep one, and only when independent sources agree on it.
        limit = TOP if common_source else 1
        for value_score, value, pos, label, edition, sources, conf, count, _, agreeing in scored:
            if position >= limit: break
            if not common_source and conf < RARE_CONFIDENCE and value_score < 900: stats['rare_unconfirmed'] += 1; continue
            # Alternatives need corroboration: two sources, or usage in the aligned corpus.
            if position and conf < 0.6 and count == 0 and value_score < 900: stats['weak_alternative'] += 1; continue
            sid = de.sense_id(edition, src_lang, src_word, pos, label)
            kept.append((src_lang, src_folded, src_word, tgt_lang, value, sid, (label or src_word)[:LABEL], pos, position, sources, round(conf, 2),
                         value_score + SPELLING * spelling_score, agreeing))
            stats[f'{src_lang}>{tgt_lang}'] += 1; position += 1
        if len(kept) >= 50000:
            out.executemany('INSERT OR IGNORE INTO stage VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?)', kept); kept.clear()

    # The lowest-order evidence (native tables first) names the meaning and its edition. A pair is
    # register- or region-marked when every row about the source word itself (its own glosses and
    # tables; register_sql) is marked: one plain sense clears it (es bueno 'good' has 18 plain rows and
    # one tagged), but a reversed English row describes the English word, so it can't clear a mark the
    # source word's own gloss carries (es zorra 'bitch'). A max over all rows let one tagged sense
    # outrank the common reading (it te 'tea' over 'you', tr sizi 'pain' over 'you').
    query = f'''WITH ranked AS (SELECT *, row_number() OVER (PARTITION BY src_lang,src_word,tgt_lang,tgt_word ORDER BY
          CASE WHEN source='xwikt' THEN 0 WHEN source='enwikt' THEN 1 WHEN source='enwikt-gloss' THEN 2 ELSE 3 END, ord) AS pick
        FROM cand),
      agg AS (SELECT src_lang,src_word,tgt_lang,tgt_word,group_concat(DISTINCT source) AS sources,{de.REGISTER_SQL} AS register,min(ord) AS ord
        FROM cand GROUP BY src_lang,src_word,tgt_lang,tgt_word)
      SELECT a.src_lang,a.src_word,a.tgt_lang,a.tgt_word,replace(a.sources,',','|'),r.pos,r.label,a.ord,r.edition,a.register
      FROM agg a JOIN ranked r ON r.src_lang=a.src_lang AND r.src_word=a.src_word AND r.tgt_lang=a.tgt_lang AND r.tgt_word=a.tgt_word AND r.pick=1
      ORDER BY a.src_lang,a.src_word,a.tgt_lang'''
    group = []; current = None; started = time.time()
    for row in work.execute(query):
        key = row[:3]
        if key != current:
            if group: emit(group)
            group = []; current = key
        group.append(row)
    if group: emit(group)
    if kept: out.executemany('INSERT OR IGNORE INTO stage VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?)', kept)
    out.commit()
    resolve_spellings(out, stats)
    if bridges: add_bridges(out, work, lexicon, opus, frequency, sensitive, (suppress, prefer, context), stats, output, cache if third else None, pins)
    resolve_narrow_forms(out, cache, pins, stats)
    resolve_form_readings(out, lexicon, opus, stats, work)
    resolve_variants(out, lexicon, stats)
    resolve_never_targets(out, stats)
    missing = sorted('|'.join(k) for k in set(prefer) - preferred_seen)
    if missing: raise SystemExit('Reviewed preferences without a sourced pair: ' + ', '.join(missing))
    assert out.execute('PRAGMA integrity_check').fetchone()[0] == 'ok'
    out.execute('VACUUM'); out.close()
    write_manifest(output, stats, time.time() - started)


def write_manifest(output, stats, seconds):
    with output.open('rb') as f: digest = hashlib.file_digest(f, 'sha256').hexdigest()
    path = ROOT / 'docs/direct-manifest.json'
    previous = json.loads(path.read_text(encoding='utf-8')) if path.exists() else {}
    directions = {k: v for k, v in sorted(stats.items()) if '>' in k and not k.startswith('bridge ')}
    bridged = {k[7:]: v for k, v in sorted(stats.items()) if k.startswith('bridge ')}
    filtered = {k: v for k, v in stats.items() if '>' not in k}
    if not directions:  # --bridges-only keeps the ranking step's counts
        directions = previous.get('edges_per_direction', {})
        filtered = {**{k: v for k, v in previous.get('filtered', {}).items() if not k.startswith('bridge')}, **filtered}
        seconds = seconds or previous.get('seconds', 0)
    manifest = {'schema': 2, 'database_sha256': digest, 'database_bytes': output.stat().st_size,
                'top_per_direction': TOP, 'holdout_references': sorted(HOLDOUT),
                'source_codes': {**de.SOURCE_CODES, 'shared-sense-bridge': sb.CODE},
                'edges_per_direction': directions, 'bridged_per_direction': bridged, 'filtered': filtered,
                'sources': 'docs/direct-sources.json', 'seconds': round(seconds)}
    path.write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    log(complete=True, bytes=manifest['database_bytes'], edges=sum(directions.values()), bridged=sum(bridged.values()), filtered=filtered)


if __name__ == '__main__':
    main()
