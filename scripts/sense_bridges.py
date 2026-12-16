"""Shared-sense bridges: fill direct-pair gaps from translation tables that list both words.

A Wiktionary translation table lists, for one sense of one headword, its translations
into many languages. Two of those translations (es *perro* and hu *kutya* under the
German sense "Haustier, dessen Vorfahre der Wolf ist") are translations of the same
meaning, so they translate each other. This is a sense-level bridge, unlike the v1
word-level pivot, which joins every sense of a word.

A bridged pair is kept only when at least two independent families agree on it:
  - each Wiktionary edition whose sense-labelled tables list both words (en, de, fr, it, pt, tr, es,
    and the third-language editions cs, nl, pl and ru, used for their translation tables only)
  - OPUS OpenSubtitles alignments (at least OPUS_MIN aligned occurrences)
Tables without a sense label (most of the Spanish edition) mix meanings and are not used.
Bridges only fill (source word, target language) keys that have no direct row, for source
words in the top COMMON vocabulary forms. Rows carry source code 'B'.
"""
import collections, sqlite3

OPUS_MIN = 3
COMMON = 100000
KEEP = 2
CODE = 'B'
# Tags that keep a translation out of a group (same set as direct_edges.EXCLUDED_TAGS plus harm).
EXCLUDED = {'obsolete', 'archaic', 'dated', 'rare', 'nonstandard', 'misspelling', 'abbreviation', 'initialism',
            'acronym', 'historical', 'slur', 'derogatory', 'offensive', 'pejorative', 'ethnic', 'racist'}
# Third-language editions: translation tables of editions whose language is not a pack language.
# cs, nl, pl and ru were used this way before they became pack languages (native editions now).
THIRD_EDITIONS = ()

MEMBER = '''CREATE TABLE member(gid INTEGER, fam TEXT, lang TEXT, word TEXT, folded TEXT, pos TEXT, label TEXT);'''


def groups_from_rows(rows):
    """Native translation rows -> sense groups.

    rows: (edition, headword, tgt_lang, tgt_word, pos, label) with edition == headword language.
    Unlabelled rows are skipped: without a sense label one table mixes the headword's meanings.
    Yields (family, pos, label, [(lang, word), ...]) with the headword first.
    """
    current = None; members = []
    for edition, word, tgt_lang, value, pos, label in rows:
        if not label: continue
        key = (edition, word, pos, label)
        if key != current:
            if current and len(members) > 2: yield current[0], current[2], current[3], members
            current = key; members = [(edition, word)]
        if (tgt_lang, value) not in members: members.append((tgt_lang, value))
    if current and len(members) > 2: yield current[0], current[2], current[3], members


def edition_groups(entry, edition, langs, valid):
    """Sense groups from one entry of a third-language edition (cs, nl, pl, ru Wiktionary).

    The headword is not one of `langs`; only its translation table matters. A translation's
    sense is its `sense` label, or else its `sense_index` (the Polish edition numbers senses
    without labels). Translations with neither are skipped, as are excluded tags.
    """
    if entry.get('lang_code') != edition: return
    translations = list(entry.get('translations', []) or [])
    for sense in entry.get('senses', []) or []: translations += sense.get('translations', []) or []
    groups = collections.OrderedDict()
    for t in translations:
        target = t.get('lang_code'); value = (t.get('word') or '').strip()
        if target not in langs or not valid(value): continue
        if set(t.get('tags', []) or []) & EXCLUDED: continue
        label = (t.get('sense') or '').strip() or (f"#{t['sense_index']}" if t.get('sense_index') not in (None, '') else '')
        if not label: continue
        members = groups.setdefault(label[:200], [])
        if (target, value) not in members: members.append((target, value))
    for label, members in groups.items():
        if len({lang for lang, _ in members}) >= 2: yield edition, entry.get('pos', ''), label, members


def keep(families, opus_count):
    """Independent families agreeing on a bridged pair; None when too weak to keep."""
    agreeing = set(families)
    if opus_count >= OPUS_MIN: agreeing.add('opus')
    return agreeing if len(agreeing) >= 2 else None


def confidence(agreeing):
    return round(min(0.75, 0.45 + 0.1 * (len(agreeing) - 2)), 2)


def fill(scratch, groups, gaps, fold):
    """Write sense groups and gap keys to `scratch` and yield bridged candidates.

    groups: iterable of (family, pos, label, [(lang, word), ...]).
    gaps: iterable of (src_lang, src_folded, tgt_lang) keys to fill.
    Yields (src_lang, src_word, tgt_lang, tgt_word, families, pos, label).
    """
    scratch.executescript('PRAGMA journal_mode=OFF;PRAGMA synchronous=OFF;PRAGMA temp_store=FILE;'
                          'DROP TABLE IF EXISTS member;DROP TABLE IF EXISTS gap;' + MEMBER +
                          'CREATE TABLE gap(lang TEXT, folded TEXT, tgt TEXT, PRIMARY KEY(lang,folded,tgt)) WITHOUT ROWID;')
    batch = []
    for gid, (family, pos, label, members) in enumerate(groups):
        for lang, word in members:
            batch.append((gid, family, lang, word, fold(word), pos, label))
        if len(batch) > 100000:
            scratch.executemany('INSERT INTO member VALUES(?,?,?,?,?,?,?)', batch); batch.clear()
    scratch.executemany('INSERT INTO member VALUES(?,?,?,?,?,?,?)', batch)
    scratch.executemany('INSERT OR IGNORE INTO gap VALUES(?,?,?)', gaps)
    scratch.executescript('CREATE INDEX member_gid ON member(gid,lang);CREATE INDEX member_word ON member(lang,folded);')
    scratch.commit()
    query = '''SELECT a.lang,a.word,b.lang,b.word,group_concat(DISTINCT a.fam),
          max(CASE WHEN a.fam=a.lang THEN a.label END),max(a.pos)
        FROM gap g JOIN member a ON a.lang=g.lang AND a.folded=g.folded
        JOIN member b ON b.gid=a.gid AND b.lang=g.tgt
        GROUP BY a.lang,a.word,b.lang,b.word ORDER BY a.lang,a.folded,b.lang'''
    for src, word, tgt, value, fams, label, pos in scratch.execute(query):
        yield src, word, tgt, value, fams.split(','), pos or '', label or ''


def select(candidates, opus, frequency, fold, score, blocked):
    """Rank bridged candidates per (src_lang, src_folded, tgt_lang) and keep the best KEEP.

    blocked(src_lang, src_folded, tgt_lang, tgt_folded) -> reason or None (sensitive,
    suppressed or context-dependent pairs). Returns rows ready for direct_translations
    (rank assigned across the fold) and a Counter of filter reasons.
    """
    stats = collections.Counter(); rows = []; group = []; current = None

    def flush():
        group.sort(key=lambda x: (-x[0], x[1][3]))
        for position, (_, row) in enumerate(group[:KEEP]):
            rows.append(row[:8] + (position,) + row[9:])
        group.clear()

    for src, word, tgt, value, fams, pos, label in candidates:
        src_folded, tgt_folded = fold(word), fold(value)
        key = (src, src_folded, tgt)
        if key != current:
            flush(); current = key
        reason = blocked(src, src_folded, tgt, tgt_folded)
        if reason: stats[reason] += 1; continue
        count = opus.get((src, src_folded, tgt, tgt_folded), 0)
        agreeing = keep(fams, count)
        if not agreeing: stats['bridge_single_family'] += 1; continue
        tgt_rank = frequency.get((tgt, tgt_folded))
        if tgt_rank is None and count == 0: stats['bridge_unknown_target'] += 1; continue
        conf = confidence(agreeing)
        value_score = score(conf, count, tgt_rank, len(value.split()), 0, 0, len(agreeing))
        group.append((value_score, (src, src_folded, word, tgt, value, pos, label, conf, 0, len(agreeing))))
    flush()
    return rows, stats
