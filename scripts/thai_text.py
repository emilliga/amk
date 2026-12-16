"""Thai words: Thai is written without spaces between words, so the keyboard splits a Thai run into words itself.

Owner, 12 Dec 2026: "Build a thai ... dictionary and respective keyboard" (docs/new-languages-2026-12-plan.md: "Thai has no
spaces, so it needs word segmentation for frequency and lookups (dictionary maximal matching)").

A run is cut only between letter clusters: never before a vowel sign, tone mark or other combining mark, nor before
ะ า ำ ๅ ๆ ฯ (they follow the syllable they belong to), and never after a leading vowel เ แ โ ใ ไ (it precedes its
consonant). Among the cuts, words() picks the split with the fewest letters outside known words, then the fewest pieces
(the longest words); ties keep the earliest-starting last piece. Neighbouring unknown clusters join into one piece, so a
word still being typed stays whole. last_word() is the piece the cursor is in: what suggestions complete and the
meanings panel looks up.

Contract: docs/thai-word-vectors.json, shared with ThaiText.java and ThaiText.swift.
"""
import json, pathlib, unicodedata

LONGEST = 20          # the longest Thai word tried, in code points
RUN = 30              # how far back from the cursor a run is read, in code points
FOLLOWING = set('ะาำๅๆฯ')
LEADING = set('เแโใไ')


def thai(c):
    return 'ก' <= c <= '๛'


def boundary(run, i):
    """True when a word may start at run[i] (0 < i < len(run))."""
    c, before = run[i], run[i - 1]
    return not (unicodedata.category(c) in ('Mn', 'Mc') or c in FOLLOWING or before in LEADING)


def words(run, known):
    """The run's words, in order."""
    n = len(run)
    cuts = [0] + [i for i in range(1, n) if boundary(run, i)] + [n]
    index = {p: k for k, p in enumerate(cuts)}
    best = {0: (0, 0, None, False)}   # cut -> (unknown letters, pieces, previous cut, piece known)
    for k in range(1, len(cuts)):
        end = cuts[k]
        for j in range(k):
            start = cuts[j]
            if start not in best: continue
            piece = run[start:end]
            is_known = end - start <= LONGEST and known(piece)
            if not is_known and j != k - 1: continue   # an unknown piece is one cluster
            unknown, pieces, _p, _k = best[start]
            candidate = (unknown + (0 if is_known else end - start), pieces + 1, start, is_known)
            if end not in best or candidate[:2] < best[end][:2]: best[end] = candidate
    out, end = [], n
    while end > 0:
        _u, _n, start, is_known = best[end]
        out.append((run[start:end], is_known)); end = start
    out.reverse()
    merged = []
    for piece, is_known in out:
        if merged and not is_known and not merged[-1][1]: merged[-1] = (merged[-1][0] + piece, False)
        else: merged.append((piece, is_known))
    return [p for p, _k in merged]


def last_word(text, known):
    """The Thai word at the end of text; text that doesn't end in Thai is returned as is."""
    if not text or not thai(text[-1]): return text
    start = len(text)
    while start > 0 and len(text) - start < RUN and thai(text[start - 1]): start -= 1
    # A run cut at RUN letters may start inside a cluster; begin at the first place a word may start.
    while start > 0 and thai(text[start - 1]) and start < len(text) - 1 and not boundary(text, start): start += 1
    return words(text[start:], known)[-1]

