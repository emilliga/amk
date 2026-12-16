"""Direct per-pair translation candidates: extraction, reversal and ranking.

Every function here is pure (no network, no global state) so tests can feed it
real-entry fixtures. scripts/build-direct-translations.py drives it over the
pinned sources listed in docs/direct-sources.json.

An edge is (src_lang, src_word, tgt_lang, tgt_word, pos, label, order, source, tags).
`source` names where the pair came from:
  xwikt         translation table of a native headword in its own Wiktionary
  xwikt-gloss   foreign headword glossed in another edition's language
  enwikt        English Wiktionary translation table (English headword)
  enwikt-gloss  English Wiktionary gloss of a foreign headword
  freedict      FreeDict dictionary
  jmdict        JMdict gloss of a Japanese headword, in English, German, French, Russian, Spanish, Hungarian or Dutch
A `-rev` suffix marks the reversed direction of one of these.
"""
import collections, hashlib, json, math, re, unicodedata

LANGS = ('en', 'es', 'de', 'fr', 'it', 'hu', 'pt', 'tr', 'ru', 'pl', 'nl', 'cs', 'el', 'la', 'hi', 'sa', 'ja')
# Editions whose translation tables often carry only a sense number (Polish always does):
# the label is then the gloss of that numbered sense.
INDEXED_EDITIONS = {'ru', 'pl', 'nl', 'cs'}
EXCLUDED_TAGS = {'obsolete', 'archaic', 'dated', 'rare', 'nonstandard', 'error-unrecognized-form',
                 'misspelling', 'abbreviation', 'initialism', 'acronym', 'historical'}
REGISTER_TAGS = {'informal', 'slang', 'colloquial', 'vulgar', 'derogatory', 'offensive', 'pejorative',
                 'ethnic', 'slur', 'figuratively', 'humorous'}
DIALECT_TAGS = {'dialectal', 'regional', 'Austrian', 'Swiss', 'Switzerland', 'Viennese', 'Brazil',
                'Portugal', 'Latin-America', 'Spain', 'Mexico', 'Argentina', 'Canada', 'Quebec',
                'Belgium', 'US', 'UK', 'British', 'American', 'Australia'}
POS = {'noun', 'verb', 'adj', 'adv', 'name', 'pron', 'num', 'conj', 'prep', 'intj', 'particle',
       'det', 'article', 'postp', 'phrase', 'contraction'}
# A sense labelled or tagged like this never yields an edge, in any direction.
# Labels are written in each edition's own language.
HARMFUL_TAGS = {'slur', 'derogatory', 'offensive', 'pejorative', 'ethnic', 'racist', 'scornfully'}
HARMFUL_LABEL = re.compile(r'(?i)\b(?:derogatory|slur|offensive|pejorative|racist|ethnic slur|'
                           r'abwertend|beleidigend|rassistisch|herabsetzend|schimpfwort|'
                           r'despectivo|despectiva|peyorativo|ofensivo|insultante|racista|'
                           r'p[ée]joratif|injurieux|insultant|offensant|raciste|'
                           r'peggiorativo|spregiativo|dispregiativo|offensivo|razzista|'
                           r'pejorativo|depreciativo|ofensivo|'
                           r'a[şs]a[ğg][ıi]lay[ıi]c[ıi]|hakaret|'
                           r's[ée]rt[őo]|pejorat[íi]v|becsm[ée]rl[őo]|'
                           r'уничиж|оскорбит|оскорб(?=\.)|бранн|бран(?=\.)|презрит|презр(?=\.)|пренебр|расист|'
                           r'obra[źz]liw|obra[źz](?=\.)|pogardliw|pogard(?=\.)|pejor|rasistowsk|obel[żz]yw|'
                           r'denigrerend|beledigend|scheldwoord|scheldw(?=\.)|pejoratief|racistisch|kleinerend|'
                           r'hanliv|hanl(?=\.)|ur[áa][žz]liv|pejorativn|rasistick|nad[áa]vk)\w*')


def never_target_blocked(src_lang, src_folded, tgt_lang, tgt_folded, never):
    """A reviewed never-target (docs/sensitive-terms.json 'never_target', e.g. en 'nigger') is reached
    by no other word, whatever the source's own register; only the same word quoted (same fold) may."""
    return tgt_folded in never.get(tgt_lang, ()) and src_folded != tgt_folded


def harmful(tags, label):
    return bool(HARMFUL_TAGS.intersection(tags)) or bool(label and HARMFUL_LABEL.search(label))


def _harmful_tags(tags):
    """Normalised or edition-language raw tags (Russian 'пренебр.', 'бранное') marking a harmful sense."""
    return bool(HARMFUL_TAGS.intersection(tags)) or any(HARMFUL_LABEL.search(t) for t in tags)


def _edge_tags(tags, sense_tags=()):
    """Penalty tags for an edge; a harmful translation or sense adds 'derogatory', so the edge is dropped."""
    out = _penalty_tags(tags)
    if _harmful_tags(tags) or _harmful_tags(sense_tags): out = sorted(set(out) | {'derogatory'})
    return out


# Weight of one piece of evidence for an edge, by source.
WEIGHT = {'xwikt': 0.8, 'enwikt': 0.8, 'enwikt-gloss': 0.75, 'jmdict': 0.75, 'freedict': 0.55, 'xwikt-gloss': 0.5}
REVERSED_FACTOR = 0.8


def fold(value):
    """Identical to lookup_model.fold / LanguageEngine.fold."""
    output = []; latin = False
    for c in unicodedata.normalize('NFD', value.lower()):
        mark = unicodedata.category(c).startswith('M')
        if mark and latin: continue
        if not mark: name = unicodedata.name(c, ''); latin = 'LATIN' in name or 'GREEK' in name or 'ARABIC' in name
        output.append(c)
    # Fold version 3 (docs/fold-rules.md): Arabic vowel marks and hamza seats go with rule 3; tatweel, alef maqsura, ta marbuta, alef wasla here.
    return (unicodedata.normalize('NFC', ''.join(output)).replace('ß', 'ss').replace('ı', 'i').replace('’', "'").replace('ς', 'σ')
            .replace('\u0640', '').replace('\u0649', '\u064a').replace('\u0629', '\u0647').replace('\u0671', '\u0627'))


def valid_term(value, max_words=3):
    if not isinstance(value, str): return False
    value = value.strip()
    if not 0 < len(value) <= 48: return False
    if any(c in value for c in '\n\t[]{}()<>=/\\|#@*_"0123456789:;'): return False
    if not any(c.isalpha() for c in value): return False
    return len(value.split()) <= max_words


_PAREN = re.compile(r'\([^()]*\)|\[[^\[\]]*\]')
_LEADING = {
    'en': re.compile(r'^(?:to |a |an |the |one who |somebody |someone )', re.I),
    'es': re.compile(r'^(?:el |la |los |las |un |una )', re.I),
    'it': re.compile(r"^(?:il |lo |la |i |gli |le |un |uno |una |l')", re.I),
    'fr': re.compile(r"^(?:le |la |les |un |une |l')", re.I),
    'pt': re.compile(r'^(?:o |a |os |as |um |uma )', re.I),
    'de': re.compile(r'^(?:der |die |das |ein |eine |sich )', re.I),
    'nl': re.compile(r"^(?:de |het |een |'t |zich )", re.I),
    'el': re.compile(r'^(?:ο |η |το |οι |τα |ένας |μια |μία |ένα )', re.I),
}
# Descriptions, not translations: the Greek edition glosses foreign names as 'male name', 'surname'.
_NOT_TERMS = {'etc', 'e.g', 'i.e', 'or', 'and', 'something', 'someone',
              'ανδρικό όνομα', 'γυναικείο όνομα', 'επώνυμο', 'όνομα', 'κύριο όνομα'}
# On a proper-name headword these glosses label the name instead of translating it: the Spanish
# edition glosses 465 surnames (de Altmann, Becker) as 'Apellido.', which became es answers.
_NAME_LABELS = {'apellido', 'nombre', 'nombre propio', 'cognome', 'nome', 'nome proprio', 'nom',
                'nom de famille', 'prénom', 'sobrenome', 'nachname', 'familienname', 'vorname',
                'eigenname', 'surname', 'given name', 'first name', 'nazwisko', 'imię', 'achternaam',
                'voornaam', 'příjmení', 'jméno', 'фамилия', 'имя', 'soyadı', 'vezetéknév', 'keresztnév'}


def _sentence_case(value, lang, pos):
    # 'Casa.' in a gloss is sentence case, not a name; German nouns keep capitals.
    if lang != 'de' and pos != 'name' and value[:1].isupper() and value[1:] == value[1:].lower():
        return value[0].lower() + value[1:]
    return value


def gloss_terms(gloss, lang, pos=''):
    """Short lexical equivalents in a gloss, or [] when the gloss is a definition.

    'house, building' -> ['house', 'building']; 'to walk; to jog; to run (to move on
    foot)' -> ['walk', 'jog', 'run']. A long description yields nothing rather than
    a fragment of it.
    """
    if not isinstance(gloss, str): return []
    if lang == 'ja': return _japanese_gloss_terms(gloss)
    text = _PAREN.sub(' ', gloss)
    text = text.replace('…', ' ').strip().rstrip('.!')
    out = []
    for part in re.split(r'[;,]', text):
        part = ' '.join(part.split())
        pattern = _LEADING.get(lang)
        if pattern: part = pattern.sub('', part).strip()
        if not part or not valid_term(part, 3): continue
        if part.casefold() in _NOT_TERMS: continue
        if pos == 'name' and part.casefold() in _NAME_LABELS: continue
        part = _sentence_case(part, lang, pos)
        if part not in out: out.append(part)
    # A gloss with many fragments is usually a definition broken by commas.
    return out if len(out) <= 6 else []


_JA_PAREN = re.compile(r'[（(［\[「『【][^）)］\]」』】]*[）)］\]」』】]')
_JA_SPLIT = re.compile(r'[;；,，、。・/／]')
_JA_DESCRIPTION = re.compile(r'の|こと|もの|ような|ように|された|である|という|における')


def _japanese_gloss_terms(gloss):
    """Short Japanese equivalents in a Japanese-edition gloss of a foreign word ('犬、イヌ' -> ['犬', 'イヌ']).
    Japanese has no spaces, so a description ('…の一種') would pass the word-count test: only parts of
    at most 8 characters that read as a word (no の, こと, もの… descriptions, no Latin letters) count."""
    out = []
    for part in _JA_SPLIT.split(_JA_PAREN.sub('', gloss)):
        part = part.strip(' 　.。')
        if not part or len(part) > 8 or any(c.isascii() for c in part) or not valid_term(part, 1): continue
        if len(part) > 2 and _JA_DESCRIPTION.search(part): continue
        if part not in out: out.append(part)
    return out if len(out) <= 4 else []


def _tags(item):
    return set(item.get('tags', []) or []) | {t.strip('()') for t in item.get('raw_tags', []) or []}


def _penalty_tags(tags):
    return sorted(t for t in tags if t in REGISTER_TAGS or t in DIALECT_TAGS)


def native_edges(entry, edition):
    """Edges from one entry of the `edition` language's own Wiktionary (Kaikki raw dump)."""
    head = entry.get('word', ''); pos = entry.get('pos', ''); code = entry.get('lang_code')
    if pos not in POS or not valid_term(head): return
    senses = entry.get('senses', []) or []
    if all(s.get('form_of') or s.get('alt_of') or 'form-of' in (s.get('tags') or []) for s in senses) and senses:
        return
    if code == edition:
        translations = [(t, ()) for t in entry.get('translations', []) or []]
        for sense in senses: translations += [(t, _tags(sense)) for t in sense.get('translations', []) or []]
        labels = {}
        numbered = {str(s.get('sense_index')): (s.get('glosses') or [''])[-1] for s in senses
                    if s.get('sense_index') not in (None, '')} if edition in INDEXED_EDITIONS else {}
        for t, sense_tags in translations:
            target = t.get('lang_code'); value = (t.get('word') or '').strip()
            if target not in LANGS or target == edition or not valid_term(value): continue
            tags = _tags(t)
            if tags & EXCLUDED_TAGS: continue
            label = (t.get('sense') or numbered.get(str(t.get('sense_index')), '') or '').strip()[:200]
            order = labels.setdefault(label, len(labels))
            yield (edition, head, target, value, pos, label, order, 'xwikt', _edge_tags(tags, sense_tags))
    elif code in LANGS and code != edition:
        for order, sense in enumerate(senses):
            if sense.get('form_of') or sense.get('alt_of') or _tags(sense) & EXCLUDED_TAGS: continue
            for gloss in sense.get('glosses', []) or []:
                for value in gloss_terms(gloss, edition, pos):
                    yield (code, head, edition, value, pos, gloss[:200], order, 'xwikt-gloss', _edge_tags(_tags(sense)))


def english_gloss_edges(entry, lang):
    """X->EN edges from an English-Wiktionary entry whose headword is in language `lang`."""
    head = entry.get('word', ''); pos = entry.get('pos', '')
    if pos not in POS or not valid_term(head): return
    for order, sense in enumerate(entry.get('senses', []) or []):
        tags = _tags(sense)
        if sense.get('form_of') or sense.get('alt_of') or 'form-of' in tags or tags & EXCLUDED_TAGS: continue
        glosses = sense.get('glosses', []) or []
        if not glosses: continue
        gloss = glosses[-1]  # the most specific gloss of a nested sense
        for value in gloss_terms(gloss, 'en', pos):
            region = {x for x in sense.get('tags') or [] if x[:1].isupper()}  # Ecuador, Rioplatense: regional
            yield (lang, head, 'en', value, pos, gloss[:200], order, 'enwikt-gloss', sorted(set(_edge_tags(tags)) | region))


def reverse(edge):
    src, word, tgt, value, pos, label, order, source, tags = edge
    return (tgt, value, src, word, pos, word if source.endswith('gloss') else label, order, source + '-rev', tags)


def sense_id(source_edition, src_lang, src_word, pos, label):
    identity = json.dumps(['direct', source_edition, src_lang, src_word, pos, label], ensure_ascii=False)
    return 'd' + hashlib.sha256(identity.encode()).hexdigest()[:11]


# One letter per evidence source in direct_translations.source; lower case = reversed.
SOURCE_CODES = {'xwikt': 'X', 'xwikt-rev': 'x', 'enwikt': 'E', 'enwikt-rev': 'e', 'enwikt-gloss': 'G',
                'enwikt-gloss-rev': 'g', 'xwikt-gloss': 'N', 'xwikt-gloss-rev': 'n', 'freedict': 'F', 'freedict-rev': 'f',
                'lemma-form': 'L', 'jmdict': 'J', 'jmdict-rev': 'j'}  # L: the lemma's reading added to an inflected form (merge_form_reading)
SOURCE_NAMES = {v: k for k, v in SOURCE_CODES.items()}
# Register of a (source word, target) pair from its candidate rows: the minimum over the rows about the
# source word itself (not reversed '-rev' rows), else over all rows. register_of mirrors it for tests.
REGISTER_SQL = "coalesce(min(CASE WHEN source NOT LIKE '%-rev' THEN register END),min(register))"


def register_of(rows):
    """rows: (source name, register). See REGISTER_SQL."""
    own = [r for s, r in rows if not s.endswith('-rev')]
    return min(own or [r for _, r in rows])


def source_codes(sources):
    return ''.join(sorted(SOURCE_CODES.get(s, '?') for s in set(sources)))


def source_names(codes):
    return [SOURCE_NAMES.get(c, c) for c in codes]


def confidence(sources):
    """Combine independent evidence: 1 - prod(1 - w)."""
    miss = 1.0
    for source in sources:
        base = source[:-4] if source.endswith('-rev') else source
        weight = WEIGHT.get(base, 0.4) * (REVERSED_FACTOR if source.endswith('-rev') else 1)
        miss *= 1 - weight
    return round(1 - miss, 4)


# Independent evidence families. Several sources from one family are one vote.
FAMILY = {'xwikt': 'source-edition', 'xwikt-gloss': 'source-edition', 'xwikt-rev': 'target-edition',
          'xwikt-gloss-rev': 'target-edition', 'enwikt': 'english', 'enwikt-rev': 'english',
          'enwikt-gloss': 'english', 'enwikt-gloss-rev': 'english', 'freedict': 'freedict', 'freedict-rev': 'freedict',
          'jmdict': 'jmdict', 'jmdict-rev': 'jmdict'}
AGREEMENT = 1.5  # score per extra agreeing family; outweighs OPUS and frequency for one-source candidates


def families(sources):
    return len({FAMILY.get(s, s) for s in sources})


def score(conf, opus_count, target_rank, words, register, order, agreeing=1):
    """Higher is better. Alignment counts dominate when present; evidence otherwise."""
    frequency = max(0.0, 7 - math.log10(target_rank)) / 7 if target_rank else 0.0
    return (4 * conf + 1.2 * math.log1p(opus_count) + 1.0 * frequency
            + AGREEMENT * (agreeing - 1)
            - 0.6 * (words - 1) - 1.5 * register - 0.05 * min(order, 20))


# Spellings that share a fold (adil/adıl, mi/MI) share one lookup key in the apps, so a rare
# spelling's rows answer for the common one wherever the common one has none (tr adil → es
# "pronombre" from adıl, hu mi → "AI" from MI). The frequency lists are lowercase and cover
# the top ~100k forms; headwords seen only in Wiktionary rank from 200,000.
ATTESTED = 200000
ACRONYM_COMMON = 20000  # rule B protects only lowercase words this frequent


def lower(value, lang):
    return value.replace('I', 'ı').replace('İ', 'i').lower() if lang == 'tr' else value.lower()


def variant_drops(lang, spellings, attested_rank):
    """Spellings of one fold whose rows should go. spellings: {src_word: {tgt_lang: {folded tgt words}}}.
    attested_rank(lowercase spelling) gives the best frequency rank of that spelling in any case.

    A. A spelling that differs in letters, not only case, from an attested spelling of the same
       fold, and is itself unattested (adıl beside adil, sombréro beside sombrero).
    B. An all-caps acronym beside a frequent lowercase word with a different meaning (no shared
       target) and more distinct targets than the acronym (MI beside mi, ПО beside по). When the
       acronym is the main reading (OK, TV, DNA beside dna) it has the wider evidence and stays.
    """
    drop = set()
    low = {w: lower(w, lang) for w in spellings}
    rank = {w: attested_rank(low[w]) for w in spellings}
    for w in spellings:
        if rank[w] >= ATTESTED and any(rank[d] < ATTESTED and low[d] != low[w] for d in spellings):
            drop.add(w)
    targets = {w: set().union(*spellings[w].values()) if spellings[w] else set() for w in spellings}
    for a in spellings:
        if a in drop or not (2 <= len(a) <= 6 and a.isupper()): continue
        for b in spellings:
            if b in drop or b == a or b != low[b] or not targets[b] or not targets[a]: continue
            if rank[b] <= ACRONYM_COMMON and not targets[a] & targets[b] and len(targets[b]) > len(targets[a]):
                drop.add(a); break
    return drop



# A word that is mainly a form of another word (Spanish pilla: "catches", feminine of pillo
# "crook") can still carry one narrow sense of its own ("(Ecuador) prostitute"). The apps answer
# from the surface word's own rows before its lemma's, so that sense would hide the common reading.
# Region names are capitalised tags in the extracts (Ecuador, Rioplatense, ...).
def narrow_sense(tags):
    return any(t[:1].isupper() for t in tags) or bool(tags & (DIALECT_TAGS | REGISTER_TAGS))


def narrow_form_senses(entries):
    """{head: (narrow gloss labels, lemmas)} for headwords that have a form-of sense and whose every
    lexical sense is regional or register-marked. Entries: English-Wiktionary extract, one language."""
    heads = {}
    for entry in entries:
        head = entry.get('word', '')
        h = heads.setdefault(head, [set(), set(), set()])  # lemmas, narrow, plain
        for sense in entry.get('senses', []) or []:
            tags = _tags(sense)
            if sense.get('form_of') or sense.get('alt_of') or 'form-of' in tags:
                h[0] |= {x.get('word', '') for x in (sense.get('form_of') or []) + (sense.get('alt_of') or [])} - {'', head}
                if not h[0]: h[0].add('')  # a form-of sense without a named lemma still counts
                continue
            if tags & EXCLUDED_TAGS or not sense.get('glosses'): continue
            (h[1] if narrow_sense(tags) else h[2]).add(sense['glosses'][-1][:200])
    return {head: (narrow, lemmas - {''}) for head, (lemmas, narrow, plain) in heads.items() if lemmas and narrow and not plain}


# English targets that are sexual, vulgar, slurs or drugs. A form word's narrow sense with such a
# target is dropped when only English Wiktionary attests it and its lemma reads harmlessly
# (es socia 'whore' under socio 'partner', ru курса 'prostitute' under курс, it ero 'heroin').
OFFENSIVE_EN = re.compile(r"(?i)\b(?:prostitut\w*|whor\w*|slut\w*|hookers?|harlot|bitch\w*|cunt\w*|puss(?:y|ies)\w*|"
                          r"dick\w*|cock(?!roach)\w*|prick\w*|penis\w*|vagina\w*|vulva|clitoris|fag\w*|dyke|lesbian|"
                          r"homosexual|gay|queer|tit\w*|boob\w*|breasts?|ass|arse\w*|butt\w*|fuck\w*|shit\w*|wank\w*|"
                          r"sex\w*|testic\w*|balls|scrotum|anus|turd|piss\w*|fart\w*|pimp\w*|brothel|heroin|cocaine|"
                          r"marijuana|nigg\w*|negro|retard\w*|gypsy)\b")
ENGLISH_FAMILY = set('GgEe')  # source codes of English Wiktionary (one family, one vote)


def offensive_narrow_labels(rows, lemma_targets):
    """Labels to drop from a narrow_form_senses head. rows: (tgt_lang, tgt_word, source codes, label)
    of its narrow senses; lemma_targets: English top targets of its lemmas."""
    if not lemma_targets or any(OFFENSIVE_EN.search(t) for t in lemma_targets): return set()
    english = collections.defaultdict(list)
    for tgt_lang, tgt_word, source, label in rows:
        if tgt_lang == 'en': english[label].append((tgt_word, source))
    return {label for label, found in english.items()
            if any(OFFENSIVE_EN.search(w) for w, _ in found) and all(set(s) <= ENGLISH_FAMILY for _, s in found)}


# A typed form answers from its own rows before its lemma's (the apps), and form-of senses never
# give a translation, so a form's own rare sense used to be its only answer (es barata 'cockroach',
# not 'cheap' from barato). The build adds the lemma's reading to the form's own rows wherever the
# aligned corpus uses that reading for the form more often than the form's own sense.
FORM_READING_MIN = 5     # OPUS alignments of the form with the lemma's target
FORM_READINGS = 2        # lemma targets added per (form, target language)
# A form's own English reading that a lemma reading never displaces: an object pronoun (ru мне
# 'me', not я 'I') or an adverbial phrase (ru дома 'at home', утром 'in the morning', not дом
# 'house'). Plain adverbs are not covered: the fold merges cs krásné/krásně, and ru важно is also
# the predicative 'important'.
OBJECT_PRONOUNS_EN = frozenset({'me', 'us', 'him', 'her', 'them', 'whom'})
SUBJECT_PRONOUNS_EN = frozenset({'i', 'we', 'he', 'she', 'they', 'who', 'you'})


def keeps_own_reading(pos, target, lemma_target):
    """pos, target: the form's own first English row; lemma_target: the lemma's first reading
    (folded). The pronoun case needs a subject-pronoun lemma reading: el την keeps 'the' (article ο)
    over its own 'her', and a stray 'them' row on a noun form does not count."""
    return ((target in OBJECT_PRONOUNS_EN and lemma_target in SUBJECT_PRONOUNS_EN)
            or (pos == 'adv' and ' ' in target and target.split(' ', 1)[0] in {'at', 'in', 'on', 'by'}))


def merge_form_reading(own, lemma, count, attested=frozenset(), keep_first=False):
    """Order a form's rows with its lemma's reading. own, lemma: folded targets in rank order;
    count(folded target) -> OPUS alignments of the form. Returns [(target, from_lemma)].

    Harmless reading first: when the form's first own target is offensive English (es zorra
    'bitch', which subtitles use far more than 'fox'), the lemma's first target leads, whatever the
    corpus count, if the form's own source candidates also give it (attested: zorra has 'fox' from
    the English tables) and none of the lemma's targets is offensive. The offensive rows stay after
    it. A lemma link the form's own sources don't confirm (es teta, wrongly linked to teto
    'ceiling'), a target language other than English (attested is empty: the list is English),
    a lemma that is vulgar itself (ru трахаться, трахать) and a lemma's minor sense
    (pl ciota, ciotka: 'menstruation') never lead this way.

    keep_first: the form is also the lemma that frequent forms without rows of their own fall back
    to in the apps (cs moci 'can' answers for mohl, můžeš), so a reading of its other lemma (moc
    'power') joins after its own first row, never before it."""
    lead = (bool(attested) and bool(own) and bool(OFFENSIVE_EN.search(own[0])) and bool(lemma) and lemma[0] in attested
            and not any(OFFENSIVE_EN.search(t) for t in lemma))
    first = lemma[:1] if lead else []
    rest = [t for t in own if t not in first]
    present = set(rest) | set(first); added = []
    for target in lemma:
        if target in present or count(target) < FORM_READING_MIN: continue
        added.append(target); present.add(target)
        if len(added) == FORM_READINGS - len(first): break
    merged = [(t, False) for t in rest]
    for target in added:
        at = next((i for i, (t, _) in enumerate(merged) if count(t) < count(target) and (i or not keep_first)), len(merged))
        merged.insert(at, (target, True))
    return [(t, t not in own) for t in first] + merged

