#!/usr/bin/env python3
"""Sweep: does the typing language's accented word lead when it is typed without accents?

For each of the most frequent accented words of a language, types its unaccented form as a whole
word with that language detected, gathers candidates the way iOS OfflineDictionary.suggestions does
(60 prefix rows and 12 exact rows per enabled pack, AMKCore.score with the detected bonus) and ranks
them with the iOS AMKCore.top rule before and after the 10 Dec 2026 change. Reports how often the
intended word is first and in the top three, and how many strips show case-only duplicates.

Usage: python -X utf8 scripts/sweep-accent-ranking.py <packs dir> [languages=hu,es] [enabled=es,en,hu] [words=3000]
Packs are the shipped language-packs-v9 databases (<code>.sqlite).
"""
import sqlite3, sys, pathlib
sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
from lookup_model import fold

packs = pathlib.Path(sys.argv[1])
languages = (sys.argv[2] if len(sys.argv) > 2 else 'hu,es').split(',')
enabled = (sys.argv[3] if len(sys.argv) > 3 else 'es,en,hu').split(',')
limit = int(sys.argv[4]) if len(sys.argv) > 4 else 3000
db = {c: sqlite3.connect(f'file:{packs / (c + ".sqlite")}?mode=ro', uri=True) for c in enabled}
DETECTED = 150_000


def score(word, token, rank, detected):
    frequency = 100_000 - rank if rank < 100_000 else -100_000 - min(rank, 1_000_000)
    exact = 10_000 if word.lower() == token.lower() else 0
    accent = 15_000 if rank < 5_000 and fold(word) == fold(token) and word.lower() != token.lower() else 0
    return frequency + exact + accent + (DETECTED if detected else 0)


def candidates(token, detected):
    folded = fold(token); out = []
    for code in enabled:
        rows = db[code].execute('SELECT word,rank FROM vocabulary WHERE language=? AND folded>=? AND folded<? ORDER BY rank LIMIT 60', (code, folded, folded + '￿')).fetchall()
        rows += db[code].execute('SELECT word,rank FROM vocabulary WHERE language=? AND folded=? ORDER BY rank LIMIT 12', (code, folded)).fetchall()
        for word, rank in rows:
            if ' ' not in word: out.append((word, code, score(word, token, rank, code == detected), rank))
    return out


def top(pool, prefix, new):
    fp, lp = fold(prefix), prefix.lower()
    literal = max([c[2] for c in pool if c[0].lower() == lp], default=None)
    marks = fp != lp
    restore = (not marks) if new else (literal is None and fp == lp)
    kept = [c for c in pool if fold(c[0]).startswith(fp) and not (literal is not None and fold(c[0]) == fp and c[0].lower() != lp and literal - c[2] >= 20_000)]
    def key(c):
        lit = c[0].lower() == lp
        whole = restore and fold(c[0]) == fp
        # new: among whole-word forms typed without accents, frequency (and the detected language) decides,
        # without the fixed exact (+10,000) and accent (+15,000) bonuses that made "qué" beat "que".
        adjusted = c[2] - (10_000 if lit else 0) - (15_000 if (whole and not lit and c[3] < 5_000) else 0) if (new and whole) else c[2]
        return ((0 if lit else 1) if (marks or not new) else 0, 0 if whole else 1, -adjusted)
    kept.sort(key=key)
    seen, result = set(), []
    for word, code, s, rank in kept:
        # new: a rare form (rank >= 50,000) that differs only by capitals takes no slot next to a shown spelling.
        if new and rank >= 50_000 and any(w.lower() == word.lower() for w, _ in result): continue
        if word not in seen: seen.add(word); result.append((word, code))
        if len(result) == 3: break
    return result


for language in languages:
    words = []
    for (w,) in db[language].execute('SELECT word FROM vocabulary WHERE language=? AND rank<50000 ORDER BY rank', (language,)):
        if w != w.lower() or fold(w) == w: continue
        # The intended word: the language's most frequent lowercase form of these letters ("que" for que/qué, "rá" for ra/rá).
        best = db[language].execute('SELECT word FROM vocabulary WHERE language=? AND folded=? AND word=lower(word) ORDER BY rank LIMIT 1', (language, fold(w))).fetchone()[0]
        if best not in words: words.append(best)
        if len(words) == limit: break
    stats = {False: [0, 0, 0], True: [0, 0, 0]}; examples = []
    for word in words:
        typed = fold(word); pool = candidates(typed, language)
        for new in (False, True):
            shown = top(pool, typed, new)
            stats[new][0] += bool(shown) and shown[0][0] == word
            stats[new][1] += any(w == word for w, _ in shown)
            stats[new][2] += len({w.lower() for w, _ in shown}) < len(shown)
        if len(examples) < 12 and top(pool, typed, False)[:1] != top(pool, typed, True)[:1]:
            examples.append((typed, top(pool, typed, False), top(pool, typed, True)))
    n = len(words)
    print(f'{language}: {n} words whose letters have an accented form, typed without accents (target: the most frequent form), {language} detected, enabled {",".join(enabled)}')
    for new in (False, True):
        first, three, dup = stats[new]
        print(f'  {"after " if new else "before"}: intended word first {first}/{n} ({100 * first / n:.1f}%), in top 3 {three}/{n} ({100 * three / n:.1f}%), strips with case-only duplicates {dup}')
    for typed, before, after in examples:
        print('   ', typed, '| before:', ' '.join(f'{w}({c})' for w, c in before), '| after:', ' '.join(f'{w}({c})' for w, c in after))
