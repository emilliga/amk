#!/usr/bin/env python3
# Measure how many first answers change between two direct tables (for example v5 -> v6) for the
# 5,000 most frequent words of each existing language, the way the apps look up: the word's own
# rows first, then its lemmas' rows. Writes counts per language and up to 25 to-English examples.
# Usage: compare-first-answers.py lexicon.sqlite before.sqlite after.sqlite out.json
import sqlite3, sys, json, collections
sys.path.insert(0, 'scripts'); import direct_edges as de
lexicon, before, after, out = sys.argv[1:5]
OLD = ('en', 'es', 'de', 'fr', 'it', 'hu', 'pt', 'tr', 'ru', 'pl', 'nl', 'cs')
lex = sqlite3.connect(f'file:{lexicon}?mode=ro', uri=True)
dbs = {k: sqlite3.connect(f'file:{p}?mode=ro', uri=True) for k, p in (('before', before), ('after', after))}
lemmas = collections.defaultdict(list)
for lang, folded, lemma in lex.execute('SELECT language,folded,lemma FROM inflections'):
    if lang in OLD: lemmas[(lang, folded)].append(de.fold(lemma))


def first(db, lang, folded, tgt):
    row = db.execute('SELECT tgt_word,source FROM direct_translations WHERE src_lang=? AND src_folded=? AND tgt_lang=? ORDER BY rank LIMIT 1', (lang, folded, tgt)).fetchone()
    if row: return row
    for lemma in lemmas.get((lang, folded), [])[:12]:
        row = db.execute('SELECT tgt_word,source FROM direct_translations WHERE src_lang=? AND src_folded=? AND tgt_lang=? ORDER BY rank LIMIT 1', (lang, lemma, tgt)).fetchone()
        if row: return (row[0], 'lemma:' + row[1])
    return None


report = {}; examples = collections.defaultdict(list)
for lang in OLD:
    words = [w for (w,) in lex.execute('SELECT folded FROM vocabulary WHERE language=? ORDER BY rank LIMIT 5000', (lang,))]
    changed = set(); per = collections.Counter()
    for folded in words:
        for tgt in OLD:
            if tgt == lang: continue
            a, b = first(dbs['before'], lang, folded, tgt), first(dbs['after'], lang, folded, tgt)
            if (a and a[0]) != (b and b[0]):
                changed.add(folded); per['L' if b and b[1].startswith('L') else 'other'] += 1
                if tgt == 'en' and len(examples[lang]) < 25: examples[lang].append([folded, a and a[0], b and b[0], b and b[1]])
    report[lang] = {'words': len(words), 'words_changed': len(changed), 'first_answers_changed': sum(per.values()), 'by_cause': dict(per)}
    print(lang, report[lang], flush=True)
json.dump({'report': report, 'examples_to_en': examples}, open(out, 'w', encoding='utf-8'), ensure_ascii=False, indent=1)
