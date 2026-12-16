"""Hindi, Sanskrit and Japanese helpers for language-packs-v8. Pure functions, covered by tests/v8_languages_test.py.

Devanagari
- plain_spelling(): the spelling typists often use: nukta dropped (ज़रूर -> जरूर), chandrabindu written
  as anusvara (हँसना -> हंसना), a homorganic nasal + virama before a consonant of its class written as
  anusvara (हिन्दी -> हिंदी), ZWJ/ZWNJ removed. Virama elsewhere, visarga and avagraha are kept.
- nasal_spelling(): the reverse of the nasal rule (हिंदी -> हिन्दी).
  The apps keep fold version 2, so instead of a new fold the packs carry these spellings as
  inflection rows pointing at the dictionary word (the Latin j/v precedent): typing either spelling
  finds the word on today's apps.
- common_romanization(): the everyday ASCII spelling of a Wiktionary (IAST-style) romanization:
  viśva -> vishva, acchā -> achchhā (folded: achchha), kṛṣṇa -> krishna.

Japanese
- jmdict_rank(): a frequency rank from JMdict priority tags (nf01 = the 500 most frequent words).
- jmdict_entries(): (headwords, kana, senses) per JMdict entry, with each sense's glosses by language.
"""
import gzip, re, unicodedata
import xml.etree.ElementTree as ET

NUKTA, CHANDRABINDU, ANUSVARA, VIRAMA = '़', 'ँ', 'ं', '्'
# Nasal consonant of each class, and the class's consonants (velar ... labial).
CLASSES = [('ङ', 'कखगघ'), ('ञ', 'चछजझ'), ('ण', 'टठडढ'), ('न', 'तथदध'), ('म', 'पफबभ')]
NASAL_OF = {c: nasal for nasal, members in CLASSES for c in members}
NASALS = {nasal: set(members) for nasal, members in CLASSES}


def is_devanagari(text):
    return any('ऀ' <= c <= 'ॿ' for c in text)


def plain_spelling(word):
    text = unicodedata.normalize('NFD', word).replace('‌', '').replace('‍', '')
    text = text.replace(NUKTA, '').replace(CHANDRABINDU, ANUSVARA)
    out = []; i = 0
    while i < len(text):
        c = text[i]
        if c in NASALS and i + 2 < len(text) and text[i + 1] == VIRAMA and text[i + 2] in NASALS[c]:
            out.append(ANUSVARA); i += 2; continue
        out.append(c); i += 1
    return unicodedata.normalize('NFC', ''.join(out))


def nasal_spelling(word):
    """Anusvara before a stop written as its class nasal + virama; the word unchanged when there is none."""
    text = unicodedata.normalize('NFC', word); out = []
    for i, c in enumerate(text):
        following = text[i + 1] if i + 1 < len(text) else ''
        out.append(NASAL_OF[following] + VIRAMA if c == ANUSVARA and following in NASAL_OF else c)
    return ''.join(out)


def spelling_variants(word):
    """Other spellings of a Devanagari word that should find it, in order, without the word itself."""
    if not is_devanagari(word): return []
    found = []
    for value in (plain_spelling(word), nasal_spelling(word), nasal_spelling(plain_spelling(word))):
        if value != word and value not in found: found.append(value)
    return found


_ROMAN = [('ś', 'sh'), ('ṣ', 'sh'), ('ṛ', 'ri'), ('ṝ', 'ri'), ('ḷ', 'li'), ('ṅ', 'n'), ('ñ', 'n'), ('ṇ', 'n'),
          ('ṃ', 'n'), ('m̐', 'n'), ('ṁ', 'n'), ('ḥ', 'h'), ('ṭ', 't'), ('ḍ', 'd'), ('ẏ', 'y'), ('ḳ', 'q')]


def common_romanization(roman):
    """viśva -> vishva; c -> ch and ch -> chh (IAST c is the English 'ch'); macrons are left to the fold."""
    text = unicodedata.normalize('NFC', roman.lower())
    for a, b in _ROMAN: text = text.replace(a, b)
    return re.sub(r'ch|c', lambda m: 'chh' if m.group() == 'ch' else 'ch', text)


def kana_search(text):
    """readings.search for a kana reading (docs/fold-rules.md, "Kana reading search"): NFKC (half-width
    katakana to full-width), then katakana -> hiragana (U+30A1-U+30F6 minus 0x60, ヽヾ -> ゝゞ). The long
    vowel mark ー and ヷ-ヺ (no hiragana form) are kept. Typed katakana and hiragana find the same rows."""
    out = []
    for c in unicodedata.normalize('NFKC', text):
        if 'ァ' <= c <= 'ヶ' or c in 'ヽヾ': c = chr(ord(c) - 0x60)
        out.append(c)
    return ''.join(out)


def is_kana(text):
    return bool(text) and all('ぁ' <= c <= 'ゟ' or '゠' <= c <= 'ヿ' or 'ｦ' <= c <= 'ﾟ' for c in text)


# JMdict priority tags (http://www.edrdg.org/jmdict/edict_doc.html): nfXX is the XXth band of 500
# words in a newspaper frequency list; news1/ichi1/spec1/gai1 mark the top 12-24k words, the *2 tags lesser ones.
PRIORITY_RANK = {'news1': 15000, 'ichi1': 15000, 'spec1': 15000, 'gai1': 15000, 'spec2': 30000, 'news2': 40000, 'ichi2': 40000, 'gai2': 40000}


def jmdict_rank(tags):
    """Best rank from a word's priority tags, or None. nf01 -> 250, nf48 -> 23,750."""
    ranks = [500 * int(t[2:]) - 250 for t in tags if re.fullmatch(r'nf\d\d', t)]
    ranks += [PRIORITY_RANK[t] for t in tags if t in PRIORITY_RANK]
    return min(ranks) if ranks else None


ISO3 = {'eng': 'en', 'ger': 'de', 'fre': 'fr', 'rus': 'ru', 'spa': 'es', 'hun': 'hu', 'dut': 'nl', 'slv': 'sl', 'swe': 'sv'}
POS_MAP = [('noun', 'noun'), ('pronoun', 'pron'), ('godan verb', 'verb'), ('ichidan verb', 'verb'), ('suru verb', 'verb'),
           ('kuru verb', 'verb'), ('transitive verb', 'verb'), ('intransitive verb', 'verb'), ('verb', 'verb'),
           ('adjective', 'adj'), ('adverb', 'adv'), ('conjunction', 'conj'), ('interjection', 'intj'), ('particle', 'particle'),
           ('numeric', 'num'), ('counter', 'noun'), ('expressions', 'phrase'), ('auxiliary', 'verb')]
# Misc entities (expanded text) that never give an edge or mark a register.
HARMFUL_MISC = ('derogatory', 'rude or x-rated', 'sensitive')
REGISTER_MISC = {'vulgar expression or word': 'vulgar', 'slang': 'slang', 'colloquial': 'colloquial', 'familiar language': 'informal',
                 'male term or language': '', 'female term or language': '', 'humble (kenjougo) language': '', 'honorific or respectful (sonkeigo) language': ''}
EXCLUDED_MISC = ('archaic', 'obsolete term', 'rare term', 'dated term', 'historical term')
USUALLY_KANA = 'word usually written using kana alone'


def jmdict_pos(texts):
    for text in texts:
        low = text.lower()
        for key, pos in POS_MAP:
            if low.startswith(key) or key in low.split(' (')[0]: return pos
    return ''


def jmdict_entries(path):
    """Yield (seq, [(keb, [pri])], [(reb, [pri], restrictions, nokanji)], senses) per JMdict entry.
    senses: [(pos, misc texts, stagk set, stagr set, {lang: [gloss]})]; a sense without pos inherits the previous one."""
    lang_attr = '{http://www.w3.org/XML/1998/namespace}lang'
    with gzip.open(path, 'rb') as stream:
        for _, element in ET.iterparse(stream, events=['end']):
            if element.tag != 'entry': continue
            seq = element.findtext('ent_seq') or ''
            kebs = [(k.findtext('keb') or '', [p.text for p in k.findall('ke_pri')]) for k in element.findall('k_ele')]
            rebs = [(r.findtext('reb') or '', [p.text for p in r.findall('re_pri')], {x.text for x in r.findall('re_restr')},
                     r.find('re_nokanji') is not None) for r in element.findall('r_ele')]
            senses = []; pos = ''
            for sense in element.findall('sense'):
                pos = jmdict_pos([p.text or '' for p in sense.findall('pos')]) or pos
                glosses = {}
                for gloss in sense.findall('gloss'):
                    code = ISO3.get(gloss.get(lang_attr, 'eng'))
                    if code and gloss.text: glosses.setdefault(code, []).append(gloss.text)
                senses.append((pos, [(m.text or '').lower() for m in sense.findall('misc')],
                               {x.text for x in sense.findall('stagk')}, {x.text for x in sense.findall('stagr')}, glosses))
            yield seq, kebs, rebs, senses
            element.clear()


def jmdict_edges(entry, gloss_terms, langs):
    """Direct edges (src, word, tgt, value, pos, label, order, 'jmdict', tags) of one JMdict entry, ja -> each gloss language.
    The headwords are the kanji spellings, plus the kana when there are none or the sense is usually written in kana."""
    seq, kebs, rebs, senses = entry
    for order, (pos, misc, stagk, stagr, glosses) in enumerate(senses):
        if any(m.startswith(HARMFUL_MISC) for m in misc) or any(m in EXCLUDED_MISC for m in misc): continue
        tags = sorted({REGISTER_MISC[m] for m in misc if REGISTER_MISC.get(m)})
        heads = [k for k, _ in kebs if not stagk or k in stagk]
        if not kebs or USUALLY_KANA in misc: heads += [r for r, _, _, _ in rebs if not stagr or r in stagr]
        for lang, texts in glosses.items():
            if lang not in langs: continue
            for gloss in texts:
                for value in gloss_terms(gloss, lang, pos):
                    for head in dict.fromkeys(heads):
                        yield ('ja', head, lang, value, pos, gloss[:200], order, 'jmdict', tags)
