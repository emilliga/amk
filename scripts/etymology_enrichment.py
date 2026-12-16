"""Sourced origin (etymology) notes for language-packs-v7: word origins and proper-name origins.

Only Wiktionary text from pinned Kaikki dumps is used: the English edition (kaikki/en-<lang>) and
the word's native edition (kaikki/<lang>-extract). Nothing is translated or generated.

- entry_texts(): an entry's etymology paragraphs, with never-target paragraphs dropped
  (origin_order.clean).
- cap(): a long text cut at the last sentence end before 1,500 characters (owner, 1 Dec 2026).
- boilerplate(): native-edition placeholders such as "Si puedes, incorpórala" carry no origin.
- name_kind(): given name, country, city or other place, from the entry's categories, topics
  and gloss starts. Surnames and other names (people, deities, languages, stars) are dropped.
"""
import re

CAP = 1500
MIN_LENGTH = 6
WORD_POS = {'noun', 'verb', 'adj', 'adv', 'pron', 'num', 'conj', 'prep', 'intj', 'particle', 'det', 'article', 'postp'}
NAME_POS = {'name', 'proper noun', 'proper name'}

# Edition codes as stored in origin_editions.edition / name_origins.edition.
EDITIONS = {'en': 'English Wiktionary', 'es': 'Spanish Wiktionary', 'de': 'German Wiktionary', 'fr': 'French Wiktionary',
            'it': 'Italian Wiktionary', 'pt': 'Portuguese Wiktionary', 'tr': 'Turkish Wiktionary', 'ru': 'Russian Wiktionary',
            'pl': 'Polish Wiktionary', 'nl': 'Dutch Wiktionary', 'cs': 'Czech Wiktionary', 'el': 'Greek Wiktionary',
            'ja': 'Japanese Wiktionary'}


# A notice the Japanese edition appends to unfinished pages ("this page is a stub; contributors wanted"), removed from the text.
STUB = re.compile(r'\n?このページはスタブ[^\n]*')


def entry_texts(entry, pattern, clean):
    """The entry's etymology as one text (paragraphs joined by a blank line), cleaned; '' if none."""
    texts = entry.get('etymology_texts') or ([entry['etymology_text']] if entry.get('etymology_text') else [])
    text = '\n\n'.join(STUB.sub('', t).strip() for t in texts if isinstance(t, str) and STUB.sub('', t).strip())
    return clean(text, pattern) if text else ''


LANGUAGE_NAMES = {'en': 'English', 'es': 'Spanish', 'de': 'German', 'fr': 'French', 'it': 'Italian', 'hu': 'Hungarian',
                  'pt': 'Portuguese', 'tr': 'Turkish', 'ru': 'Russian', 'pl': 'Polish', 'nl': 'Dutch', 'cs': 'Czech',
                  'el': 'Greek', 'la': 'Latin', 'hi': 'Hindi', 'sa': 'Sanskrit', 'ja': 'Japanese'}


def strip_tree(text, code, word, fold):
    """The text without the English edition's flattened "Etymology tree" blocks.

    A block is a line "Etymology tree" followed by one node per line ("Latin mundusslbor."), ending
    with the word itself ("Spanish mundo"); the prose follows. The word can appear twice (English
    anchorage, then Anchorage), so the block ends after the last such line in the paragraph. When
    that line is missing, the block ends before the first line of four or more words.
    Returns (text, found, resolved)."""
    lines = text.split('\n'); found = resolved = False
    while 'Etymology tree' in lines:
        found = True; start = lines.index('Etymology tree'); end = None
        head = LANGUAGE_NAMES.get(code, '') + ' '
        stop = next((k for k in range(start + 1, len(lines)) if lines[k] in ('', 'Etymology tree')), len(lines))
        for k in range(start + 1, stop):
            if lines[k].startswith(head) and fold(lines[k][len(head):].lstrip('*')) == fold(word.lstrip('*')): end = k + 1
        if end is None:
            end = next((k for k in range(start + 1, len(lines)) if len(lines[k].split()) >= 4), None)
        if end is None: return text, True, False
        lines = lines[:start] + lines[end:]; resolved = True
    return re.sub(r'\n{3,}', '\n\n', '\n'.join(lines)).strip(), found, resolved


SENTENCE_END = re.compile(r'[.!?;](?=\s|$)|[。！？]|\n')  # Japanese writes no space after 。


def cap(text, limit=CAP):
    """text unchanged if short enough; otherwise cut after the last sentence end within limit, marked with an ellipsis."""
    if len(text) <= limit: return text
    head = text[:limit]
    ends = [m.end() for m in SENTENCE_END.finditer(head)]
    cut = ends[-1] if ends and ends[-1] >= limit // 3 else len(head.rsplit(' ', 1)[0])
    return head[:cut].rstrip() + ' …'


# Placeholder texts that say the origin is missing or ask for help, per native edition.
BOILERPLATE = re.compile('|'.join([
    r'si puedes,? incorp[oó]rala', r'etimolog[ií]a (?:desconocida|sin precisar)', r'falta (?:la )?etimolog',
    r'\bétymologie manquante\b', r'\bmanque l.étymologie\b', r'^\s*\(?\s*date à préciser\s*\)?\s*\.?\s*$',
    r'herkunft (?:ungeklärt|unbekannt)\b.{0,3}$', r'^\s*\[?\s*1\s*\]?\s*$',
    r'see the etymology of the (?:corresponding|main) (?:lemma|entry)', r'\betymolog(?:y|ie|ía) \d\b', r'^\s*\S+:\s*$',
    r'etimologia mancante', r'se vuoi,? aggiungila', r'^\s*(?:unknown|uncertain|desconocid[oa]|incierto|inconnue?|unbekannt|sconosciut[oa]|desconhecid[oa])\.?\s*$', r'etimologia (?:assente|non disponibile)', r'etimologia (?:em falta|não disponível|ausente)',
    r'\bköken(?:i)? (?:bilinmiyor|eklenmeli|belirtilmemiş)', r'köken kısmı (?:şimdilik )?eksik', r'для улучшения этой статьи желательно', r'происхождение неясно\.?$',
    r'^\s*от ?\?\s*$', r'^\s*(?:происходит\s+)?от\s*\?+\s*\.?\s*$', r'^\W*\?\?+\W*$', r'\bнужна этимология\b', r'brak etymologii', r'etymologie (?:ontbreekt|onbekend)\.?$',
    r'etymologie chybí', r'^\s*【[^】]*】\s*$', r'^\s*\(?\s*doplnit\s*\)?\s*$', r'λείπει η ετυμολογία', r'ετυμολογία (?:λείπει|άγνωστη)\.?$',
]), re.IGNORECASE)


def boilerplate(text):
    return len(text) < MIN_LENGTH or bool(BOILERPLATE.search(text))


def is_lemma_entry(entry):
    senses = entry.get('senses') or []
    return any(not s.get('form_of') and not s.get('alt_of') and 'form-of' not in (s.get('tags') or []) for s in senses)


# Name kinds. Matched as lowercase substrings of category names and topic tags ('^' anchors a key
# to the start), or as the lowercase start of a sense gloss. Checked in this order; the first kind found wins.
KINDS = [
    ('country', {
        'categories': ['countries', 'topic:countries', 'topic:country', 'países', '^pays d’', '^pays d\'', '^pays en ', 'staat (deutsch)',
                       'stati-', 'türkçede ülkeler', 'страны', 'państwa', '^land_in_het', 'státy', 'χώρες', 'の国名'],
        'glosses': ['país ', 'pays ', 'état ', 'staat in', 'staat im', 'stato ', 'ülke', 'страна', 'государство', 'państwo',
                    'wyspiarskie państwo', 'een land', 'land in', 'stát ', 'χώρα', 'κράτος', 'a country']}),
    ('city', {
        'categories': ['cities', 'national capitals', 'capital cities', 'towns in', 'ciudades', 'villes', 'städte', 'città',
                       'capoluoghi', 'cidades', 'município', 'topic:cities', 'türkçede ilçeler', 'türkçede beldeler', 'города',
                       'miasta', '^stad_in', '^plaats_in', 'města', 'πόλεις', 'πρωτεύουσες', '都市名', '都道府県庁所在地'],
        'glosses': ['ciudad', 'capital de', 'ville ', 'commune ', 'eine stadt', 'stadt ', 'hauptstadt', 'città', 'capoluogo',
                    'capitale ', 'comune ', 'cidade', 'município', 'şehir', 'город', 'miasto', 'stolica', 'een stad', 'stad in',
                    'hoofdstad', 'město', 'hlavní město', 'πόλη', 'πρωτεύουσα', 'a city', 'a town', 'the capital']}),
    ('place', {
        'categories': ['places in', 'islands', 'rivers', 'regions of', 'states of', 'provinces of', 'mountains', 'villages',
                       'counties of', 'continents', 'seas', 'lakes', 'municipalities', 'topónimos', 'toponymes', 'toponym',
                       'toponimi', 'topónimo', 'topic:geography', 'topic:continents', 'toponymic', 'geografia-', 'türkçede köyler',
                       'топоним', 'реки', 'rzeki', '^rivier_', '^eiland_', 'aardrijkskunde', 'τοπωνύμια', 'οικισμοί', 'ήπειροι', '地名', '旧国名'],
        'glosses': ['río ', 'isla ', 'región', 'provincia', 'fleuve', 'rivière', 'île ', 'région', 'ein fluss', 'fluss ', 'insel ',
                    'landschaft', 'region ', 'fiume', 'isola', 'regione', 'rio ', 'ilha', 'região', 'köy', 'ilçe', 'река', 'остров',
                    'область', 'rzeka', 'wyspa', 'kraina', 'wieś', 'stan w', 'region', 'rivier', 'eiland', 'provincie',
                    'řeka', 'ostrov', 'ποταμός', 'νησί', 'περιοχή', 'χωριό', 'a river', 'an island', 'a region', 'a village',
                    'a province', 'a state of']}),
    ('given', {
        'categories': ['given names', 'antropónimos', 'prénoms', 'vorname', 'antroponimi', 'antropônimo', 'erkek adları',
                       'kız adları', 'мужские имена', 'женские имена', 'imiona', 'mannelijke naam', 'vrouwelijke naam', 'voornaam',
                       'křestní jména', 'mužská jména', 'ženská jména', 'ανδρικά ονόματα', 'γυναικεία ονόματα'],
        'glosses': ['nombre de pila', 'nombre propio de', 'prénom', 'männlicher vorname', 'weiblicher vorname', 'vorname',
                    'nome proprio di persona', 'nome di persona', 'nome próprio', 'bir erkek', 'bir kız', 'мужское имя', 'женское имя',
                    'imię męskie', 'imię żeńskie', 'jongensnaam', 'meisjesnaam', 'mansnaam', 'vrouwennaam', 'mužské jméno',
                    'ženské jméno', 'ανδρικό όνομα', 'γυναικείο όνομα', 'a male given name', 'a female given name', 'a unisex given name']}),
]
# A name with any sense marked offensive, derogatory or humorous is not kept (for example
# slur blends that Wiktionary files under countries). Matched against tags and categories.
# Tags are Wiktextract's normalised English tags (exact); category keys are substrings. "Vulgar Latin"
# etymology categories must not count, so 'vulgar' is a tag only.
OFFENSIVE_TAGS = {'derogatory', 'offensive', 'slur', 'ethnic-slur', 'pejorative', 'vulgar', 'humorous', 'jocular'}
OFFENSIVE = ['derogatory', 'offensive', 'slurs', 'pejorativ', 'despectiv', 'peyorativ', 'péjoratif', 'injurieux', 'abwertend',
             'beleidigend', 'scherzhaft', 'spregiativ', 'dispregiativ', 'ofensiv', 'offensiv', 'aşağılayıcı', 'пренебр',
             'оскорб', 'шутл', 'obraźliw', 'pogardliw', 'żartobliw', 'scheldwoord', 'beledigend', 'schertsend', 'hanliv',
             'urážliv', 'υποτιμητικ', 'υβριστικ']
SURNAME = ['surname', 'apellido', 'nachname', 'familienname', 'nom de famille', 'noms de famille', 'cognome', 'sobrenome',
           'soyad', 'фамили', 'nazwisk', 'achternaam', 'familienaam', 'příjmení', 'επώνυμ', '_姓', ' 姓']


def name_signals(entry):
    """Lowercased category and topic strings, and sense gloss starts, of an entry."""
    cats = []; glosses = []
    for c in entry.get('categories') or []:
        cats.append((c if isinstance(c, str) else c.get('name', '')).lower())
    for t in entry.get('topics') or []: cats.append('topic:' + t.lower())
    for t in entry.get('tags') or []:
        if t.lower() in OFFENSIVE_TAGS: cats.append('tag:offensive')
    for sense in entry.get('senses') or []:
        for c in sense.get('categories') or []:
            cats.append((c if isinstance(c, str) else c.get('name', '')).lower())
        for t in sense.get('topics') or []: cats.append('topic:' + t.lower())
        for t in sense.get('tags') or []:
            if t in ('toponymic',): cats.append(t)
            if t.lower() in OFFENSIVE_TAGS: cats.append('tag:offensive')
        for g in (sense.get('glosses') or [])[:1]:
            glosses.append(g.strip().lower()[:60])
    return cats, glosses


def matches(key, value):
    return value.startswith(key[1:]) if key.startswith('^') else key in value


def name_kind(entry):
    """'country', 'city', 'place' or 'given'; 'offensive', 'surname' or None when the name is not kept."""
    cats, glosses = name_signals(entry)
    if 'tag:offensive' in cats or any(k in c for c in cats for k in OFFENSIVE): return 'offensive'
    for kind, keys in KINDS:
        if any(matches(k, c) for c in cats for k in keys['categories']) or any(g.startswith(k) for g in glosses for k in keys['glosses']):
            return kind
    if any(k in c for c in cats + glosses for k in SURNAME): return 'surname'
    return None
