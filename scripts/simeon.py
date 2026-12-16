"""Rémi Siméon, Dictionnaire de la langue nahuatl ou mexicaine (Paris, 1885; public domain): entries from the Internet
Archive's OCR text (dictionnairedela00sime_djvu.txt, pinned in docs/new-language-sources-nah.json).

Owner, 13 Dec 2026: "Classical Nahuatl, plus Siméon's 1885 dictionary OCR-parsed (public domain), plus a modern variety".
An entry starts on a line with its headword in capitals and a comma ("TENAMITL, s. Mur, barrière, rempart de cité.") and
runs to the next one. entries() yields (headword, kind, French gloss, cross-reference):
- kind: 'noun' (s.), 'verb' (a preterite "p. O…" or an object prefix "nitla —"), 'adj', 'adv', 'name' (places, people,
  gods: "v. de l'État…", capitalised descriptions), else ''.
- the gloss is the definition's first clause, without the grammar notes and roots (R., RR.).
- the cross-reference is the headword a "Voy." entry points to.
The OCR text is the source of truth; damaged entries are skipped rather than guessed.
"""
import re, unicodedata

UPPER = "A-ZÁÉÍÓÚÀÈÌÒÙÂÊÎÔÛÄËÏÖÜÇ"
HEAD = re.compile(rf"^([{UPPER}][{UPPER}'\-]{{1,40}})(?: ou ([{UPPER}][{UPPER}'\-]{{1,40}}))?\s*[,.]\s+(.*)$")
# The 5 is the OCR's reading of s.; y. of v.
NOUN = re.compile(r"^(?:s|5|S)\.\s*(?:(?:v|y|V|Y)\.\s*|dim\.\s*(?:de\s+\S+)?\s*|plur\.\s*|pl\.\s*|rév\.\s*|ou\s+s\.\s*|n\.\s*d'instr\.\s*)*", re.I)
VERB = re.compile(r"^(?:P|p)[.,]\s*O[\w-]*(?:,\s*etc\.)?\s*(?:,\s*v\.\s*n\.)?\s*(?:\([^)]*\)\s*)?[:;]?\s*(?:\S{1,8}\s+(?:ou\s+\S{1,8}\s+)?[—-]+\s*)?")
PREFIX = re.compile(r"^(?:ni|nite|nitla|nino|nic|niqu|mo|tla|te)\w{0,4}\s+(?:ou\s+\S{1,8}\s+)?[—-]+\s*")
ADJ = re.compile(r"^adj\.\s*(?:(?:v|y|n|d|poss)\.\s*)*")
ADV = re.compile(r"^adv\.\s*")
NAME = re.compile(r"^(?:v\.|ville|prov\.|province|n\. pr|nom|surnom|dieu|déesse|roi|seigneur|village|bourg|montagne|rivière)\b", re.I)
ROOTS = re.compile(r"\s*\bR{1,2}\.\s.*$")


def lines_of(text):
    start = text.find('A, adv., négation')
    return text[start:].split('\n') if start >= 0 else []


def join(parts):
    """The entry's lines as one text, words cut at line ends (dou-\\nblé) rejoined."""
    out = ''
    for part in parts:
        part = part.strip()
        if not part: continue
        if out.endswith('-') and part[:1].islower(): out = out[:-1] + part
        else: out = (out + ' ' + part).strip()
    return out


def gloss_of(body):
    """(kind, gloss, cross-reference) of an entry's text after the headword."""
    body = body.strip()
    if body.startswith(('Voy.', 'Voy ', 'V. ', 'voy.')):
        target = re.match(r"^(?:Voy|V|voy)\.?\s+([A-Za-zÀ-ÿ'\-]+)", body)
        return '', '', target.group(1).upper() if target else ''
    kind = ''
    for pattern, name in ((NOUN, 'noun'), (ADJ, 'adj'), (ADV, 'adv'), (VERB, 'verb')):
        m = pattern.match(body)
        if m and m.end() > 0: kind, body = name, body[m.end():]; break
    m = PREFIX.match(body)
    if m: kind, body = 'verb', body[m.end():]
    if NAME.match(body): kind = 'name'
    body = ROOTS.sub('', body)
    clause = re.split(r"[;:]|\.(?:\s|$)|\(", body, maxsplit=1)[0].strip(' ,.—-')
    if not clause or len(clause) > 120 or not re.search(r"[a-zà-ÿ]{2}", clause): clause = ''
    return kind, clause, ''


def plain(word):
    """Siméon's capitals as a lower-case headword (TENAMITL → tenamitl; Ç → ç as he writes it)."""
    return unicodedata.normalize('NFC', word.lower())


def entries(text):
    current, parts = None, []
    def flush():
        if current is None: return None
        kind, gloss, xref = gloss_of(join(parts))
        return [(plain(h), kind, gloss, plain(xref) if xref else '') for h in current]
    for line in lines_of(text):
        m = HEAD.match(line.strip())
        if m and len(m.group(1)) >= 2 and not m.group(1).endswith('-'):
            done = flush()
            if done:
                yield from done
            current = [m.group(1)] + ([m.group(2)] if m.group(2) else []); parts = [m.group(3)]
        elif current is not None:
            parts.append(line)
    done = flush()
    if done:
        yield from done
