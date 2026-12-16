"""Everyday offline subset: the most frequent lemmas of each language with their forms.

Usage: python -I -X utf8 scripts/build-everyday-subset.py <lexicon.sqlite> <direct-translations.sqlite>
       [--lemmas 4000] [--out build/everyday]

For each of AMK's eight languages, walks the frequency list (vocabulary.rank) and maps
every form to its lemma through `inflections` until --lemmas distinct lemmas are
collected. Each output database uses the pack schema 2 (assets/pack-schema.sql plus
direct_translations) and holds, for those lemmas:
  - vocabulary and capitalization rows of the lemmas and all their inflected forms,
  - their inflections and native parts of speech,
  - every direct pair whose source is the lemma or one of its forms (all 7 targets),
  - the English-sense fallback: every sense that contains the lemma, with the terms
    of all languages, and matching sense_preferences.
everyday-manifest.json records sizes, counts and SHA-256 for each file.
"""
import argparse, hashlib, json, pathlib, sqlite3, sys

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
from direct_edges import LANGS, fold

ROOT = pathlib.Path(__file__).resolve().parents[1]


def schema():
    text = (ROOT / 'assets/pack-schema.sql').read_text(encoding='utf-8')
    if 'direct_translations' not in text:
        text += (ROOT / 'scripts/build-direct-translations.py').read_text(encoding='utf-8').split("SCHEMA = '''")[1].split("'''")[0].strip() + '\n'
    return text


def lemmas_for(db, code, limit):
    chosen = []; seen = set()
    rows = db.execute('SELECT word,folded FROM vocabulary WHERE language=? AND rank<=100000 ORDER BY rank', (code,))
    for word, folded in rows:
        if not word.isalpha() and "'" not in word and '-' not in word: continue
        lemmas = [l for (l,) in db.execute('SELECT DISTINCT lemma FROM inflections WHERE language=? AND folded=? LIMIT 4', (code, folded))]
        for lemma in lemmas or [word]:
            key = fold(lemma)
            if key in seen: continue
            # Keep only lemmas that can be translated by either path.
            has = db.execute('SELECT 1 FROM d.direct_translations WHERE src_lang=? AND src_folded=? LIMIT 1', (code, key)).fetchone() or \
                db.execute('SELECT 1 FROM terms WHERE language=? AND folded=? LIMIT 1', (code, key)).fetchone()
            if not has: continue
            seen.add(key); chosen.append(lemma)
        if len(chosen) >= limit: break
    return chosen[:limit]


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('lexicon'); parser.add_argument('direct')
    parser.add_argument('--lemmas', type=int, default=4000)
    parser.add_argument('--out', default=str(ROOT / 'build/everyday'))
    options = parser.parse_args()
    out_dir = pathlib.Path(options.out); out_dir.mkdir(parents=True, exist_ok=True)
    db = sqlite3.connect(f'file:{options.lexicon}?mode=ro', uri=True)
    db.execute('ATTACH DATABASE ? AS d', (options.direct,))
    manifest = {'schema': 2, 'lemmas_per_language': options.lemmas, 'languages': {}}
    for code in LANGS:
        lemmas = lemmas_for(db, code, options.lemmas)
        path = out_dir / f'everyday-{code}.sqlite'
        if path.exists(): path.unlink()
        sub = sqlite3.connect(path); sub.executescript(schema())
        sub.execute('CREATE TEMP TABLE lemma(folded TEXT PRIMARY KEY, word TEXT)')
        sub.executemany('INSERT OR IGNORE INTO lemma VALUES(?,?)', [(fold(l), l) for l in lemmas])
        sub.execute('ATTACH DATABASE ? AS lex', (options.lexicon,))
        sub.execute('ATTACH DATABASE ? AS d', (options.direct,))
        sub.executescript(f'''
            INSERT OR IGNORE INTO inflections SELECT i.* FROM lex.inflections i WHERE i.language='{code}' AND i.lemma IN (SELECT word FROM lemma);
            CREATE TEMP TABLE form AS SELECT folded FROM lemma UNION SELECT folded FROM inflections;
            INSERT OR IGNORE INTO vocabulary SELECT v.* FROM lex.vocabulary v WHERE v.language='{code}' AND v.folded IN (SELECT folded FROM form);
            INSERT OR IGNORE INTO capitalization SELECT c.* FROM lex.capitalization c WHERE c.language='{code}' AND c.folded IN (SELECT folded FROM form);
            INSERT OR IGNORE INTO native_pos SELECT n.* FROM lex.native_pos n WHERE n.language='{code}' AND n.folded IN (SELECT folded FROM form);
            INSERT OR IGNORE INTO direct_translations SELECT x.* FROM d.direct_translations x WHERE x.src_lang='{code}' AND x.src_folded IN (SELECT folded FROM form);
            CREATE TEMP TABLE sense AS SELECT DISTINCT sense_id FROM lex.terms WHERE language='{code}' AND folded IN (SELECT folded FROM lemma);
            INSERT OR IGNORE INTO senses SELECT s.* FROM lex.senses s WHERE s.id IN (SELECT sense_id FROM sense);
            INSERT OR IGNORE INTO terms SELECT t.* FROM lex.terms t WHERE t.sense_id IN (SELECT sense_id FROM sense);
            INSERT OR IGNORE INTO sense_preferences SELECT p.* FROM lex.sense_preferences p WHERE p.sense_id IN (SELECT sense_id FROM sense);
        ''')
        excluded = json.loads((ROOT / 'docs/shared-dictionary-repairs.json').read_text(encoding='utf-8'))['excludedSenses']
        sub.executemany('DELETE FROM terms WHERE sense_id=?', [(s,) for s in excluded])
        sub.executemany('DELETE FROM senses WHERE id=?', [(s,) for s in excluded])
        sub.commit()
        counts = {t: sub.execute(f'SELECT count(*) FROM {t}').fetchone()[0] for t in
                  ('vocabulary', 'inflections', 'direct_translations', 'senses', 'terms')}
        counts['lemmas'] = len(lemmas)
        sub.execute('DETACH DATABASE lex'); sub.execute('DETACH DATABASE d')
        assert sub.execute('PRAGMA integrity_check').fetchone()[0] == 'ok'
        sub.execute('VACUUM'); sub.close()
        with path.open('rb') as f: digest = hashlib.file_digest(f, 'sha256').hexdigest()
        manifest['languages'][code] = {'file': path.name, 'bytes': path.stat().st_size, 'sha256': digest, 'counts': counts}
        print(json.dumps({code: manifest['languages'][code]}, ensure_ascii=False), flush=True)
    (ROOT / 'docs/everyday-manifest.json').write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')


if __name__ == '__main__':
    main()
