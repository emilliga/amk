"""Juan Pío Pérez, Diccionario de la lengua maya (Mérida, 1866–1877; public domain): Yucatec Maya entries from the
Internet Archive's OCR text (diccionariodela00suasgoog_djvu.txt, pinned in docs/new-language-sources-yua.json).

Owner, 13 Dec 2026: "Yucatec Maya" (docs/new-languages-2026-12-plan.md: "Pío Pérez ... could be OCR-parsed, as Siméon is
for Nahuatl"). An entry is a line with its headword in capitals and a colon ("NIPP: migaja, partícula, porcioncilla.").
entries() yields (headword in the modern alphabet, kind, Spanish gloss, cross-reference):
- kind: 'verb' (v. a., v. n.), 'noun' (s.), 'adj', or 'form' for participles ("p. p. de Hukah"), else ''.
- the cross-reference is the headword a "V." entry or a participle points to.
modern() spells a colonial headword in the 1984 Yucatec alphabet that Wiktionary uses: c → k, k → k', pp → p', th → t',
chh → ch', tz → ts, dz/ɔ → ts', z → s, h → j, u before a vowel at a syllable start → w. Pío Pérez does not mark tone,
so a modern spelling with a tone mark (kʼáat) matches through fold, which drops the accent.
"""
import re, unicodedata
from simeon import join

UPPER = "A-ZÁÉÍÓÚÑÜ"
HEAD = re.compile(rf"^([{UPPER}][{UPPER}'\-]{{1,25}}(?: (?:[6óÓ] )?[{UPPER}'\-]{{1,25}}){{0,2}})\s*[:;]\s+(.*)$")
VOWELS = 'aeiouáéíóú'


def modern(colonial):
    word = unicodedata.normalize('NFC', colonial.lower()).replace('ɔ', 'dz')
    out, i = '', 0
    while i < len(word):
        rest = word[i:]
        for old, new in (('chh', "ch'"), ('ch', 'ch'), ('pp', "p'"), ('th', "t'"), ('tz', 'ts'), ('dz', "ts'"), ('c', 'k'), ('k', "k'"), ('z', 's'), ('h', 'j')):
            if rest.startswith(old): out += new; i += len(old); break
        else:
            c = word[i]
            if c == 'u' and i + 1 < len(word) and word[i + 1] in VOWELS and (i == 0 or word[i - 1] in VOWELS or word[i - 1] == ' '): out += 'w'
            else: out += c
            i += 1
    return out


def gloss_of(body):
    body = body.strip()
    # "V. Kenchahal" points to another entry; "V. a." and "v. n." mark a verb.
    xref = re.match(r"^(?:V|v)\.\s+([A-Za-zÀ-ÿ'\-]{2,})(?![\w.])", body) or re.match(r"^p\.\s*p\.\s*de\s*([A-Za-zÀ-ÿ'\-]+)", body)
    if xref: return ('form' if body.startswith('p') else ''), '', modern(xref.group(1))
    kind = ''
    m = re.match(r"^(?:v|V)\s*\.\s*(?:a|n|eu|r)\s*\.\s*", body)
    if m: kind, body = 'verb', body[m.end():]
    elif re.match(r"^s\.\s", body): kind, body = 'noun', body[3:]
    elif re.match(r"^adj\.\s", body): kind, body = 'adj', body[5:]
    clause = re.split(r"[;:|]|\.(?:\s|$)|\(", body, maxsplit=1)[0].strip(' ,.—-')
    if not clause or len(clause) > 120 or not re.search(r"[a-zá-ú]{2}", clause) or re.search(r"[\^*%$#@]", clause): clause = ''
    return kind, clause, ''


def entries(text):
    lines = text.split('\n')
    first = next((i for i, line in enumerate(lines) if HEAD.match(line.strip())), len(lines))
    current, parts = None, []
    def flush():
        if current is None: return []
        kind, gloss, xref = gloss_of(join(parts))
        return [(modern(h), kind, gloss, xref) for h in current]
    for line in lines[first:]:
        m = HEAD.match(line.strip())
        if m:
            yield from flush()
            heads = re.split(r"\s+[6óÓ]\s+", m.group(1))  # "CA 6 CAÁ": the OCR's 6 is ó, "or"
            current, parts = [h for h in heads if len(h) >= 2], [m.group(2)]
        elif current is not None:
            parts.append(line)
    yield from flush()
