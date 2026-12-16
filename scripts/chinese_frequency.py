"""Frequency order for the Chinese packs' readings (zh-Hans, zh-Hant).

readings.rank used to be CC-CEDICT line order, so rare variants outranked common
characters ("ni": 伱 and 伲 before 你). This module reranks every readings row on one
scale for characters and words, where 1 is the most frequent:

  count(word, reading) = jieba count of the simplified word
                         x share of this reading in Unihan kHanyuPinlu (single characters)
                         x 0.1 for a capitalised single-character reading (a surname line)

Rows with no count keep CEDICT order after all counted rows. zh-Hant rows are counted
through the simplified form of the same CEDICT line (no OpenCC); a traditional word
whose line has no zh-Hans row is converted character by character with the mapping
learned from the paired lines. Polyphonic characters split their count by Pinlu, so
的 leads "de" but not "di".

Sources (pinned; a different file is rejected):
  jieba dict.txt, fxsjy/jieba commit 67fa2e3, MIT licence (word counts)
  Unihan 16.0.0 Unihan_Readings.txt kHanyuPinlu, Unicode License v3 (reading shares)
"""
import collections, hashlib, io, pathlib, unicodedata, zipfile

JIEBA = {'name': 'jieba-dict.txt', 'license': 'MIT (jieba, Sun Junyi)',
         'url': 'https://raw.githubusercontent.com/fxsjy/jieba/67fa2e36e72f69d9134b8a1037b83fbb070b9775/jieba/dict.txt',
         'sha256': '7197c3211ddd98962b036cdf40324d1ea2bfaa12bd028e68faa70111a88e12a8'}
UNIHAN = {'name': 'Unihan-16.0.0.zip', 'license': 'Unicode License v3',
          'url': 'https://www.unicode.org/Public/16.0.0/ucd/Unihan.zip',
          'sha256': 'b8f000df69de7828d21326a2ffea462b04bc7560022989f7cc704f10521ef3e0'}
RANK_FLAG = 'frequency'  # catalog field reading_rank; absent means CEDICT order
MISSING_READING_SHARE = 0.001  # a reading Pinlu does not list for a character it does list
SURNAME_FACTOR = 0.1
VARIANT_FACTOR = 0.01  # a traditional variant spelling of a simplified word (zh-Hant)


def verified(path, pin):
    digest = hashlib.sha256(pathlib.Path(path).read_bytes()).hexdigest()
    if digest != pin['sha256']: raise SystemExit(f'{path}: sha256 {digest} is not the pinned {pin["sha256"]}')
    return pathlib.Path(path)


def jieba_counts(path):
    counts = {}
    for line in verified(path, JIEBA).read_text(encoding='utf-8').splitlines():
        parts = line.split(' ')
        if len(parts) >= 2 and parts[1].isdigit(): counts[parts[0]] = counts.get(parts[0], 0) + int(parts[1])
    return counts


def norm(reading):
    return unicodedata.normalize('NFC', reading.lower().replace(' ', ''))


def parse_pinlu(lines):
    """{character: {toned reading: count}} from Unihan kHanyuPinlu lines."""
    shares = {}
    for line in lines:
        parts = line.split('\t')
        if len(parts) != 3 or parts[1] != 'kHanyuPinlu': continue
        char = chr(int(parts[0][2:], 16)); readings = {}
        for item in parts[2].split():
            reading, _, count = item.partition('(')
            readings[norm(reading)] = readings.get(norm(reading), 0) + int(count.rstrip(')') or 0)
        shares[char] = readings
    return shares


def pinlu(path):
    with zipfile.ZipFile(verified(path, UNIHAN)) as archive:
        return parse_pinlu(io.TextIOWrapper(archive.open('Unihan_Readings.txt'), encoding='utf-8'))


def count(simplified, reading, counts, shares):
    value = counts.get(simplified, 0)
    if len(simplified) == 1:
        listed = shares.get(simplified)
        if listed and sum(listed.values()):
            value *= listed.get(norm(reading), 0) / sum(listed.values()) or MISSING_READING_SHARE
        if reading[:1].isupper(): value *= SURNAME_FACTOR
    return value


def char_map(pairs):
    """Most common simplified character per traditional character, from (trad, simp) word pairs."""
    seen = collections.defaultdict(collections.Counter)
    for trad, simp in pairs:
        if len(trad) == len(simp):
            for t, s in zip(trad, simp): seen[t][s] += 1
    return {t: c.most_common(1)[0][0] for t, c in seen.items()}


def rerank(db, language, counts, shares, simplified_by_rank=None):
    """Rewrite readings.rank (and vocabulary.rank as the word's best reading) in frequency order.

    simplified_by_rank maps a row's old CEDICT rank to the simplified word of that line;
    None means the pack is itself simplified. Returns the number of counted rows."""
    rows = db.execute('SELECT word, reading, rank FROM readings WHERE language=?', (language,)).fetchall()
    if simplified_by_rank is None:
        scored = [(-count(w, reading, counts, shares), r, w, reading) for w, reading, r in rows]
    else:
        pairs = [(w, simplified_by_rank[r]) for w, _, r in rows if r in simplified_by_rank]
        mapping = char_map(pairs); back = char_map((s, t) for t, s in pairs)
        simple = {(w, r): simplified_by_rank.get(r) or ''.join(mapping.get(c, c) for c in w) for w, _, r in rows}
        # Variant spellings (旹, 儗) share their simplified word's count with the usual
        # traditional spelling (時, 擬); only the usual one, its characters' commonest
        # traditional form, keeps the full count when a (simplified, reading) has several.
        group = collections.Counter((simple[w, r], norm(reading)) for w, reading, r in rows)
        def variant(w, reading, r):
            s = simple[w, r]
            return group[s, norm(reading)] > 1 and w != ''.join(back.get(c, c) for c in s)
        scored = [(-count(simple[w, r], reading, counts, shares) * (VARIANT_FACTOR if variant(w, reading, r) else 1), r, w, reading)
                  for w, reading, r in rows]
    scored.sort()
    db.executemany('UPDATE readings SET rank=? WHERE language=? AND word=? AND reading=?',
                   [(i, language, w, reading) for i, (_, _, w, reading) in enumerate(scored, 1)])
    db.execute('UPDATE vocabulary SET rank=(SELECT min(rank) FROM readings r WHERE r.language=vocabulary.language AND r.word=vocabulary.word) '
               'WHERE language=? AND word IN (SELECT word FROM readings WHERE language=?)', (language, language))
    return sum(1 for s in scored if s[0] < 0)
