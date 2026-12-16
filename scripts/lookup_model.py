"""Python mirror of the apps' offline word lookup, used by evaluation and tests.

`v1_targets` reproduces the English-sense path in DictionaryStore.collectSenses /
OfflineDictionary.swift (exact spelling, then the inflection -> lemma fallback; sense
order by preference, native part-of-speech agreement, sense priority, term priority;
targets by term priority then target frequency).
`v2_targets` adds the direct per-pair table first and falls back to v1 per target
language, which is the shipped behaviour of pack schema 2.
"""
import unicodedata

def fold(value):
    """Same fold as LanguageEngine.fold / build-language-packs.fold."""
    output = []; latin = False
    for c in unicodedata.normalize('NFD', value.lower()):
        mark = unicodedata.category(c).startswith('M')
        if mark and latin: continue
        if not mark: name = unicodedata.name(c, ''); latin = 'LATIN' in name or 'GREEK' in name or 'ARABIC' in name
        output.append(c)
    # Fold version 3 (docs/fold-rules.md): Arabic vowel marks and hamza seats go with rule 3; tatweel, alef maqsura, ta marbuta, alef wasla here.
    return (unicodedata.normalize('NFC', ''.join(output)).replace('ß', 'ss').replace('ı', 'i').replace('’', "'").replace('ς', 'σ')
            .replace('\u0640', '').replace('\u0649', '\u064a').replace('\u0629', '\u0647').replace('\u0671', '\u0627'))

# The literal pieces DictionaryStore.collectSenses concatenates; tests assert each one
# still appears verbatim in the Java source, so this mirror cannot drift silently.
ANDROID_SENSE_PARTS = (
    'SELECT s.id,s.label,s.source_word,t.word FROM terms t JOIN senses s ON s.id=t.sense_id WHERE t.language=? AND t.folded=?',
    ' AND s.pos=?',
    ' ORDER BY (s.id=?) DESC',
    ',EXISTS(SELECT 1 FROM sense_preferences p WHERE p.language=t.language AND p.folded=t.folded AND p.sense_id=s.id) DESC,(EXISTS(SELECT 1 FROM native_pos n WHERE n.language=t.language AND n.folded=t.folded) AND NOT EXISTS(SELECT 1 FROM native_pos n WHERE n.language=t.language AND n.folded=t.folded AND n.pos=s.pos))',
    ',s.priority,t.priority',
)
ANDROID_FORM_SQL = 'SELECT word,lemma,gender,number,pos FROM inflections WHERE language=? AND folded=? ORDER BY (word=? COLLATE NOCASE) DESC'


def android_sense_sql(with_pos=False):
    """Exactly the query Android runs: args (language, folded[, pos], locked_sense)."""
    select, pos, lock, preference, priority = ANDROID_SENSE_PARTS
    return select + (pos if with_pos else '') + lock + ('' if with_pos else preference) + priority


SENSE_SQL = '''SELECT s.id,t.word FROM terms t JOIN senses s ON s.id=t.sense_id
 WHERE t.language=? AND t.folded=? {pos}
 ORDER BY EXISTS(SELECT 1 FROM sense_preferences p WHERE p.language=t.language AND p.folded=t.folded AND p.sense_id=s.id) DESC,
 (EXISTS(SELECT 1 FROM native_pos n WHERE n.language=t.language AND n.folded=t.folded)
  AND NOT EXISTS(SELECT 1 FROM native_pos n WHERE n.language=t.language AND n.folded=t.folded AND n.pos=s.pos)),
 s.priority,t.priority LIMIT 200'''
TARGET_SQL = '''SELECT t.word FROM terms t WHERE t.sense_id=? AND t.language=?
 ORDER BY t.priority,COALESCE((SELECT min(v.rank) FROM vocabulary v WHERE v.language=t.language AND v.folded=t.folded),2000000000),length(t.word),t.word LIMIT 12'''


def _senses(db, word, code, excluded, pos=None):
    sql = SENSE_SQL.format(pos='AND s.pos=?' if pos else '')
    args = (code, fold(word)) + ((pos,) if pos else ())
    seen = []
    for sid, term in db.execute(sql, args):
        if sid in excluded or sid in seen: continue
        if term.casefold() != word.casefold(): continue  # exact-spelling pass
        seen.append(sid)
        if len(seen) == 24: break
    return seen


def v1_senses(db, word, code, excluded=frozenset()):
    senses = _senses(db, word, code, excluded)
    if senses: return senses
    out = []
    for lemma, pos in db.execute('SELECT lemma,pos FROM inflections WHERE language=? AND folded=? ORDER BY (word=? COLLATE NOCASE) DESC LIMIT 12', (code, fold(word), word)):
        for sid in _senses(db, lemma, code, excluded, pos):
            if sid not in out: out.append(sid)
    return out


def v1_targets(db, word, code, target, excluded=frozenset(), limit=6, cache=None):
    """Distinct target words in display order: first sense's words, then later senses.

    `cache` (a dict) memoises the sense list per (word, language) across target languages.
    """
    if cache is None: senses = v1_senses(db, word, code, excluded)
    else:
        key = (word, code)
        if key not in cache: cache[key] = v1_senses(db, word, code, excluded)
        senses = cache[key]
    out = []
    for sid in senses:
        for (value,) in db.execute(TARGET_SQL, (sid, target)):
            if value not in out: out.append(value)
        if len(out) >= limit: break
    return out[:limit]


DIRECT_SQL = '''SELECT tgt_word FROM direct_translations WHERE src_lang=? AND src_folded=? AND tgt_lang=?
 ORDER BY (src_word=?) DESC,rank,tgt_word'''


FORM_LEMMA_SQL = ('SELECT lemma,max(word=? COLLATE NOCASE) FROM inflections WHERE language=? AND folded=? GROUP BY lemma '
                  'ORDER BY 2 DESC, lemma LIMIT ?')


def form_lemmas(db, word, code, limit=6):
    """Lemmas of a typed form. When the typed spelling is itself a form (utalunk of utal, utálunk of utál), only
    the lemmas of that spelling; otherwise (typed without its accents, say) every lemma of the fold, by lemma.
    Contract: docs/form-lemma-order-vectors.json (docs/contracts/README.md)."""
    rows = db.execute(FORM_LEMMA_SQL, (word, code, fold(word), limit)).fetchall()
    exact = [lemma for lemma, match in rows if match]
    return exact or [lemma for lemma, _ in rows]


SPELLING_SQL = 'SELECT 1 FROM direct_translations WHERE src_lang=? AND src_folded=? AND src_word=? COLLATE NOCASE LIMIT 1'


def spelling_rows(db, word, code, target):
    """Direct targets for one spelling. Several spellings can share a fold (hu utal 'refer' and utál 'hate'):
    when the typed spelling is itself a direct-translation source (in any target language), only its rows;
    otherwise (typed without accents, say) every spelling of the fold, the typed one first.
    Contract: docs/form-lemma-order-vectors.json, "direct" cases."""
    rows = db.execute('SELECT tgt_word,src_word FROM direct_translations WHERE src_lang=? AND src_folded=? AND tgt_lang=? '
                      'ORDER BY (src_word=?) DESC,rank,tgt_word', (code, fold(word), target, word)).fetchall()
    if db.execute(SPELLING_SQL, (code, fold(word), word)).fetchone():
        low = word.lower()
        return [value for value, source in rows if source.lower() == low]
    return [value for value, _ in rows]


def clitic_stem(db, word, code):
    """Arabic only: the cheapest clitic stem the pack knows as a term or a form (arabic_clitics; mirrors the apps)."""
    if code != 'ar': return None
    import arabic_clitics
    for stem in arabic_clitics.stems(fold(word)):
        if db.execute("SELECT 1 FROM terms WHERE language=? AND folded=? LIMIT 1", (code, stem)).fetchone(): return stem
        if db.execute("SELECT 1 FROM inflections WHERE language=? AND folded=? LIMIT 1", (code, stem)).fetchone(): return stem
    return None


def direct_targets(db, word, code, target, limit=6):
    rows = spelling_rows(db, word, code, target)
    if not rows:
        for lemma in form_lemmas(db, word, code):
            rows = spelling_rows(db, lemma, code, target)
            if rows: break
    if not rows and code == 'ar':
        stem = clitic_stem(db, word, code)
        if stem:
            rows = spelling_rows(db, stem, code, target)
            for lemma in ([] if rows else form_lemmas(db, stem, code)):
                rows = spelling_rows(db, lemma, code, target)
                if rows: break
    out = []
    for value in rows:
        if value not in out: out.append(value)
    return out[:limit]


def v2_targets(db, word, code, target, excluded=frozenset(), limit=6, cache=None):
    """Returns (targets, via_english)."""
    direct = direct_targets(db, word, code, target, limit)
    if direct: return direct, False
    return v1_targets(db, word, code, target, excluded, limit, cache), True
