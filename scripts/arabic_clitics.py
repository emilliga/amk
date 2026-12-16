"""Arabic clitic stems: the words a typed Arabic word may be, once its attached prefixes and pronouns are removed.

Owner, 13 Dec 2026: "Prefixes first" (docs/arabic-plan.md phase 3). Arabic writes conjunctions (و ف), prepositions
(ب ك ل), the article (ال; ل + ال is written لل) and the future marker (س) onto the word, and pronouns (ها هم ني ...) after
it, so وبالكتاب ("and with the book") must reach كتاب. Lookups try these stems only after the exact word and its forms
fail, and only for Arabic. The input is the folded word (fold version 3: ة is ه, أ is ا).

Contract: docs/arabic-clitic-vectors.json, shared with ArabicClitics.java and ArabicClitics.swift.
"""

# Costs in tenths, so the three implementations sort identically.
CONJUNCTIONS = (('', 0), ('و', 12), ('ف', 12))
PREPOSITIONS = (('', 0), ('ب', 15), ('ك', 15), ('ل', 15))
ARTICLE = (('', 0), ('ال', 5))
FUTURE = ('س', 15)
SUFFIX_LETTER = 10
SUFFIXES = ('كما', 'هما', 'ني', 'نا', 'ها', 'هم', 'هن', 'كم', 'كن', 'ه', 'ك', 'ي')
MIN_STEM = 2


def prefixes():
    """(prefix, cost) for every attached prefix. The article is cheap (reliable); single letters (و ف ب ك ل س) cost more,
    because they are often the word's own first letter (كتاب, بيت)."""
    out = {}
    for conjunction, c1 in CONJUNCTIONS:
        for preposition, c2 in PREPOSITIONS:
            for article, c3 in ARTICLE:
                joined = 'لل' if preposition == 'ل' and article == 'ال' else preposition + article
                cost = c1 + c2 + c3 - (10 if preposition == 'ل' and article == 'ال' else 0)  # لل is nearly always li + al
                out.setdefault(conjunction + joined, cost)
        out.setdefault(conjunction + FUTURE[0], c1 + FUTURE[1])
    return sorted(out.items(), key=lambda item: (item[1], -len(item[0]), item[0]))


PREFIXES = prefixes()


def stems(folded):
    """Candidate stems of a folded Arabic word, cheapest strip first (prefix cost plus one per pronoun letter; ties: the
    longer stem first). Never the word itself; each stem keeps at least MIN_STEM letters. A stem left ending in ت after a
    pronoun also yields its ة (folded ه) spelling, right after it: مدرستها → مدرسه."""
    found = []
    for prefix, cost in PREFIXES:
        if not folded.startswith(prefix): continue
        base = folded[len(prefix):]
        for suffix in ('',) + SUFFIXES:
            if suffix and not base.endswith(suffix): continue
            stem = base[:len(base) - len(suffix)]
            if len(stem) < MIN_STEM or stem == folded: continue
            total = cost + SUFFIX_LETTER * len(suffix)
            found.append((total, -len(stem), len(found), stem))
            if suffix and stem.endswith('ت'): found.append((total, -len(stem), len(found), stem[:-1] + 'ه'))
    out = []
    for _total, _length, _order, stem in sorted(found):
        if stem not in out: out.append(stem)
    return out
