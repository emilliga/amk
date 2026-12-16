"""Assemble the language-packs-v8 candidate: full Hindi and Japanese, a new Sanskrit pack, and
direct translations into hi, sa and ja for the 14 word packs.

Usage:
  python -X utf8 scripts/build-v8-packs.py <source-cache> --lexicon build/lexicon/lexicon-17.sqlite
      --direct build/direct-v8/direct-translations.sqlite --v6 build/v8-inputs --v7 build/language-packs-v7
      --out build/language-packs-v8base

Packs, each checked against its catalog hash before use:
- The 14 word packs (en ... la): the published language-packs-v7 pack plus its direct_translations
  rows into hi, sa and ja. Nothing else changes, so their existing answers, origins and ranks stay
  byte-identical.
- hi, sa, ja: built from lexicon-17 like the other word packs (vocabulary, shared-sense terms,
  inflections, capitalization, native_pos, etymologies; translation reviews applied, excluded
  senses removed) plus every direct_translations row from that language. Then:
  - ja keeps the published v6 pack's readings (Hepburn romaji) and JMdict gloss senses; reading
    ranks follow the new frequency ranks.
  - hi keeps the v6 pack's IAST readings and Wiktionary gloss senses, except the form-of glosses
    ("vocative plural of ...", now inflection rows); Hindi and Sanskrit headwords get readings from
    their Wiktionary romanization, plus the everyday ASCII key (v8_languages.common_romanization).
- ja-Hira, ja-Kana: the v6 packs with ranks only: each kana word takes the best rank of its JMdict
  priority, its FrequencyWords position and the words it is a reading of.
Origin notes for hi, sa and ja are added afterwards by patch-etymology-packs.py (v7 tooling).
Writes <out>/language-packs.json (the base catalog for that patch) and <out>/v8-report.json.
"""
import argparse, collections, gzip, hashlib, json, pathlib, re, shutil, sqlite3, sys, unicodedata

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
import direct_edges as de, v8_languages as v8
import importlib.util
_spec = importlib.util.spec_from_file_location('patch_etymology', ROOT / 'scripts/patch-etymology-packs.py')
patch_etymology = importlib.util.module_from_spec(_spec); _spec.loader.exec_module(patch_etymology)
from translation_quality import apply_reviews

WORD_PACKS = ['en', 'es', 'de', 'fr', 'it', 'hu', 'pt', 'tr', 'ru', 'pl', 'nl', 'cs', 'el', 'la']
NEW_TARGETS = ('hi', 'sa', 'ja')
RELEASE = 'language-packs-v8'
BASE = f'https://github.com/emilliga/amk-language-packs/releases/download/{RELEASE}/'
ATTESTED = 200000
FORM_OF = re.compile(r'^(?:(?:alternative|inflection|inflected|form|forms|plural|singular|direct|oblique|vocative|feminine|masculine|'
                     r'neuter|perfective|imperfective|participle|stem|first|second|third|[123](?:st|nd|rd)|person|present|past|future|'
                     r'habitual|subjunctive|imperative|infinitive|conjunctive|causative|spelling|misspelling|romanization|'
                     r'nonstandard|obsolete|archaic|the|and|or|a|an)[\s,/()-]*)+of\b', re.I)


def sha(path):
    with open(path, 'rb') as handle: return hashlib.file_digest(handle, 'sha256').hexdigest()


def key(value):
    return ''.join(c for c in de.fold(value) if c.isalpha())


def pins():
    out = {}
    for name in ('docs/direct-sources.json', 'docs/new-language-sources.json', 'docs/new-language-sources-v8.json'):
        out.update({x['file']: x for x in json.loads((ROOT / name).read_text(encoding='utf-8'))['sources']})
    return out


def source(cache, name, pinned):
    path = pathlib.Path(cache) / name
    if sha(path) != pinned[name]['sha256']: raise SystemExit(f'Hash mismatch: {name}')
    return path


def variant_spellings(db, code):
    """(src_folded, src_word) spellings the direct build's final pass (direct_edges.variant_drops) would drop
    from this pack's direct rows, checked by tests/language_packs_v2_test.py."""
    attested = {}
    for word, best in db.execute('SELECT word,min(rank) FROM vocabulary WHERE language=? AND rank<? GROUP BY word', (code, de.ATTESTED)):
        low = de.lower(word, code); attested[low] = min(best, attested.get(low, best))
    found = []
    groups = db.execute('SELECT src_folded FROM (SELECT DISTINCT src_folded,src_word FROM direct_translations WHERE src_lang=?) '
                        'GROUP BY 1 HAVING count(*)>1', (code,)).fetchall()
    for folded, in groups:
        spellings = collections.defaultdict(lambda: collections.defaultdict(set))
        for word, tgt, value in db.execute('SELECT src_word,tgt_lang,tgt_word FROM direct_translations WHERE src_lang=? AND src_folded=?', (code, folded)):
            spellings[word][tgt].add(de.fold(value))
        found += [(folded, w) for w in sorted(de.variant_drops(code, spellings, lambda low: attested.get(low, 10**7)))]
    return found


def withhold_conflicting_rows(db, code):
    """New hi/sa/ja rows can put a second spelling beside a word that v7 already answers (cluster beside
    clúster, abs beside ABS), and the direct build's variant rule (variant_spellings) would then drop the v7
    spelling, which is often the correct one, with all its v7 answers. Keep v7 as published instead: in each
    fold the rule flags, withhold the new rows and repeat until nothing is flagged (v7 alone flags nothing).
    Returns {src_folded: {tgt_lang: rows withheld}} for the report."""
    withheld = {}
    while True:
        found = variant_spellings(db, code)
        if not found: return withheld
        removed = 0
        for folded in sorted({f for f, _ in found}):
            rows = dict(db.execute(f'SELECT tgt_lang,count(*) FROM direct_translations WHERE src_lang=? AND src_folded=? AND tgt_lang IN ({",".join("?" * len(NEW_TARGETS))}) GROUP BY 1',
                                   (code, folded, *NEW_TARGETS)).fetchall())
            for tgt, n in rows.items(): withheld.setdefault(folded, {})[tgt] = withheld.get(folded, {}).get(tgt, 0) + n
            removed += db.execute(f'DELETE FROM direct_translations WHERE src_lang=? AND src_folded=? AND tgt_lang IN ({",".join("?" * len(NEW_TARGETS))})',
                                  (code, folded, *NEW_TARGETS)).rowcount
        assert removed, f'{code}: the variant rule flags v7 rows only: {found[:5]}'


def publish(code, path, out, catalog, entry):
    db = sqlite3.connect(path)
    assert db.execute('PRAGMA integrity_check').fetchone()[0] == 'ok'
    present = {t for (t,) in db.execute("SELECT name FROM sqlite_master WHERE type='table'")}  # the kana packs have no direct table
    counts = {t: db.execute(f'SELECT count(*) FROM {t}').fetchone()[0] for t in ('vocabulary', 'terms', 'readings', 'direct_translations', 'inflections', 'etymologies') if t in present}
    db.execute('VACUUM'); db.close()
    packed = out / f'{code}.sqlite.gz'
    with path.open('rb') as stream, packed.open('wb') as output:
        with gzip.GzipFile(filename='', fileobj=output, mode='wb', mtime=0, compresslevel=6) as zipped: shutil.copyfileobj(stream, zipped)
    digest = sha(path); check = hashlib.sha256()
    with gzip.open(packed, 'rb') as stream:
        for block in iter(lambda: stream.read(1 << 20), b''): check.update(block)
    assert check.hexdigest() == digest, f'{packed.name} does not decompress to {path.name}'
    # ja-Hira and ja-Kana keep their published schema (kana typing packs without direct rows).
    catalog[code] = dict(entry, version=8, schema=entry.get('schema', 2) if code in ('ja-Hira', 'ja-Kana') else 2, url=BASE + packed.name, database_bytes=path.stat().st_size, compressed_bytes=packed.stat().st_size,
                         database_sha256=digest, compressed_sha256=sha(packed), counts=dict(entry.get('counts', {}), **counts))
    catalog[code].pop('fallback_url', None)
    print(json.dumps({code: {'compressed_bytes': packed.stat().st_size, 'counts': counts}}), flush=True)


def romanizations(cache, code, pinned):
    """{headword: [romanization]} from the English-Wiktionary dump of a Devanagari language."""
    out = collections.defaultdict(list)
    with gzip.open(source(cache, f'kaikki/en-{code}.jsonl.gz', pinned), 'rt', encoding='utf-8') as stream:
        for line in stream:
            entry = json.loads(line)
            if entry.get('lang_code', code) != code: continue
            head = unicodedata.normalize('NFC', entry.get('word', ''))
            for form in entry.get('forms', []) or []:
                tags = form.get('tags', []) or []
                if 'romanization' in tags and 'Urdu' not in tags and form.get('form') and form['form'] not in out[head]:
                    out[head].append(form['form'])
    return out


def add_readings(db, code, roman, base_rows=()):
    """readings rows: (word, romanization) and its everyday key, ranked like the word."""
    rank = dict(db.execute('SELECT word,min(rank) FROM vocabulary WHERE language=? GROUP BY word', (code,)).fetchall())
    rows = []
    for word, reading in list(base_rows) + [(w, r) for w, values in roman.items() for r in values]:
        if word not in rank or not reading: continue
        for value in dict.fromkeys([reading, v8.common_romanization(reading)]):
            if key(value): rows.append((code, word, value, key(value), rank[word]))
    db.executemany('INSERT OR IGNORE INTO readings VALUES(?,?,?,?,?)', rows)
    return len(rows)


def build_new(code, lexicon, direct, schema, path, extras):
    if path.exists(): path.unlink()
    db = sqlite3.connect(path); db.executescript(schema)
    db.execute('ATTACH DATABASE ? AS original', (str(lexicon),))
    for (table,) in db.execute("SELECT name FROM original.sqlite_master WHERE type='table' AND name NOT IN ('metadata','senses')").fetchall():
        db.execute(f'INSERT INTO {table} SELECT * FROM original.{table} WHERE language=?', (code,))
    excluded = json.loads((ROOT / 'docs/shared-dictionary-repairs.json').read_text(encoding='utf-8'))['excludedSenses']
    db.executemany('DELETE FROM terms WHERE sense_id=?', [(sid,) for sid in excluded])
    db.executemany('DELETE FROM sense_preferences WHERE sense_id=?', [(sid,) for sid in excluded])
    db.execute('INSERT INTO senses SELECT * FROM original.senses WHERE id IN (SELECT sense_id FROM terms)')
    db.commit(); db.execute('DETACH DATABASE original')
    db.execute('ATTACH DATABASE ? AS direct', (str(direct),))
    db.execute('INSERT INTO direct_translations SELECT * FROM direct.direct_translations WHERE src_lang=?', (code,))
    db.commit(); db.execute('DETACH DATABASE direct')
    report = extras(db) or {}
    db.commit(); db.close()
    return report


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('cache'); parser.add_argument('--lexicon', required=True); parser.add_argument('--direct', required=True)
    parser.add_argument('--v6', default=str(ROOT / 'build/v8-inputs')); parser.add_argument('--v7', default=str(ROOT / 'build/language-packs-v7'))
    parser.add_argument('--out', default=str(ROOT / 'build/language-packs-v8base')); parser.add_argument('--only', nargs='*')
    args = parser.parse_args()
    out = pathlib.Path(args.out); out.mkdir(parents=True, exist_ok=True)
    v6, v7 = pathlib.Path(args.v6), pathlib.Path(args.v7)
    lexicon_sha = json.loads((ROOT / 'docs/lexicon-extension-17-manifest.json').read_text(encoding='utf-8'))['sha256']
    if sha(args.lexicon) != lexicon_sha: raise SystemExit('lexicon-17 hash mismatch')
    published = json.loads((ROOT / 'assets/language-packs.json').read_text(encoding='utf-8'))['packs']
    pinned = pins()
    catalog_path = out / 'language-packs.json'
    catalog = json.loads(catalog_path.read_text(encoding='utf-8'))['packs'] if catalog_path.exists() else {}
    report_path = out / 'v8-report.json'
    report = json.loads(report_path.read_text(encoding='utf-8')) if report_path.exists() else {}
    wanted = args.only or WORD_PACKS + ['hi', 'sa', 'ja', 'ja-Hira', 'ja-Kana']
    marks = ','.join('?' * len(NEW_TARGETS))

    # Reviewed copy of the lexicon (apply_reviews edits the database it is given), as build-language-packs.py does.
    reviewed = out / 'lexicon-reviewed.sqlite'
    if not reviewed.exists() or (out / 'lexicon-reviewed.sha').read_text() != lexicon_sha:
        shutil.copyfile(args.lexicon, reviewed); db = sqlite3.connect(reviewed); apply_reviews(db, ROOT); db.close()
        (out / 'lexicon-reviewed.sha').write_text(lexicon_sha)
    schema = (ROOT / 'assets/pack-schema.sql').read_text(encoding='utf-8')

    for code in [c for c in WORD_PACKS if c in wanted]:
        source_path = v7 / f'{code}.sqlite'
        assert published[code]['version'] == 7 and sha(source_path) == published[code]['database_sha256'], f'{code}: not the published v7 pack'
        target = out / f'{code}.sqlite'; shutil.copyfile(source_path, target)
        db = sqlite3.connect(target); db.execute('ATTACH DATABASE ? AS direct', (args.direct,))
        before = {t: db.execute(f'SELECT count(*) FROM {t}').fetchone()[0] for t in ('vocabulary', 'terms', 'inflections', 'etymologies', 'direct_translations')}
        existing = db.execute(f'SELECT count(*) FROM direct_translations WHERE tgt_lang IN ({marks})', NEW_TARGETS).fetchone()[0]
        assert existing == 0, f'{code} already has hi/sa/ja rows'
        added = db.execute(f'INSERT INTO direct_translations SELECT * FROM direct.direct_translations WHERE src_lang=? AND tgt_lang IN ({marks})', (code, *NEW_TARGETS)).rowcount
        db.commit(); db.execute('DETACH DATABASE direct')
        # New rows whose sense label is a "Translations" heading get v7's relabelling (the origin step that
        # did this in v7 does not run on these packs in v8).
        headings = {}; patch_etymology.relabel_headings(db, headings); db.commit()
        withheld = withhold_conflicting_rows(db, code); db.commit()
        per = dict(db.execute('SELECT tgt_lang,count(*) FROM direct_translations WHERE tgt_lang IN (%s) GROUP BY 1' % marks, NEW_TARGETS).fetchall())
        db.close()
        publish(code, target, out, catalog, published[code])
        report[code] = {'rows_added': added, 'per_target': per, 'v7_compressed_bytes': published[code]['compressed_bytes'],
                        'growth': round(catalog[code]['compressed_bytes'] / published[code]['compressed_bytes'] - 1, 4), 'before': before, 'headings': headings, 'new_rows_withheld': withheld}
        report_path.write_text(json.dumps(report, ensure_ascii=False, indent=1) + '\n', encoding='utf-8')

    # Ranks of the new Japanese vocabulary, used for the ja readings and the kana packs.
    lex = sqlite3.connect(f'file:{reviewed}?mode=ro', uri=True)
    ja_rank = dict(lex.execute("SELECT word,min(rank) FROM vocabulary WHERE language='ja' GROUP BY word").fetchall())

    def check_v6(code):
        path = v6 / f'{code}.sqlite'
        assert sha(path) == published[code]['database_sha256'] and published[code]['version'] < 7, f'{code}: not the published pack'
        return path

    # JMdict readings: (word, kana) pairs for the ja kana-reading rows, and the best rank of each kana
    # (its own priority, its FrequencyWords position, the words it is a reading of) for ja-Hira/ja-Kana.
    kana_rank = {}; kana_pairs = []
    if {'ja', 'ja-Hira', 'ja-Kana'} & set(wanted):
        subtitles = {}
        for n, line in enumerate(source(args.cache, 'frequency/frequency-ja-full.txt', pinned).read_text(encoding='utf-8').splitlines(), 1):
            subtitles.setdefault(line.rsplit(' ', 1)[0], n)
        for _, kebs, rebs, _ in v8.jmdict_entries(source(args.cache, 'jmdict/JMdict.gz', pinned)):
            for reb, tags, restricted, nokanji in rebs:
                spelled = [k for k, _ in kebs if not restricted or k in restricted] if not nokanji else []
                kana_pairs += [(k, reb) for k in spelled or [reb]]
                best = min([v8.jmdict_rank(tags) or ATTESTED, subtitles.get(reb, ATTESTED)] + [ja_rank.get(k, ATTESTED) for k in spelled])
                hira = v8.kana_search(reb)
                if best < kana_rank.get(hira, ATTESTED + 1): kana_rank[hira] = best

    def kana_rows(db, code, pairs):
        """Kana-reading rows (P6 flick input, kana -> word): reading = the kana, search = its hiragana key
        (v8_languages.kana_search), rank = the word's rank, beside the romaji rows."""
        rank = dict(db.execute('SELECT word,min(rank) FROM vocabulary WHERE language=? GROUP BY word', (code,)).fetchall())
        rows = [(code, w, k, v8.kana_search(k), rank[w]) for w, k in pairs if w in rank and v8.is_kana(k)]
        # REPLACE: a v6 row with the same kana reading gets the documented search key (v6 had ゞ -> ゝ).
        return db.executemany('INSERT OR REPLACE INTO readings VALUES(?,?,?,?,?)', rows).rowcount

    if 'ja' in wanted:
        old = check_v6('ja')
        def ja_extras(db):
            db.execute('ATTACH DATABASE ? AS old', (str(old),))
            # Words of the published pack outside the lexicon's word rule (with ・, 〜 or digits) stay, ranked last.
            carried = db.execute('INSERT OR IGNORE INTO vocabulary SELECT language,word,folded,rank+%d FROM old.vocabulary' % ATTESTED).rowcount
            db.execute('INSERT OR IGNORE INTO capitalization SELECT * FROM old.capitalization')
            db.execute("INSERT OR IGNORE INTO senses SELECT * FROM old.senses WHERE id LIKE 'jmdict:%'")
            db.execute("INSERT OR IGNORE INTO terms SELECT * FROM old.terms WHERE sense_id LIKE 'jmdict:%'")
            db.execute('INSERT OR IGNORE INTO readings SELECT r.language,r.word,r.reading,r.search,coalesce(v.rank,r.rank+%d) FROM old.readings r '
                       "LEFT JOIN (SELECT word,min(rank) rank FROM vocabulary WHERE language='ja' GROUP BY word) v ON v.word=r.word" % ATTESTED)
            db.commit(); db.execute('DETACH DATABASE old')
            kana = kana_rows(db, 'ja', kana_pairs); db.commit()
            return {'readings': db.execute('SELECT count(*) FROM readings').fetchone()[0], 'kana_reading_rows': kana, 'v6_words_carried': carried}
        report['ja'] = build_new('ja', reviewed, args.direct, schema, out / 'ja.sqlite', ja_extras)
        publish('ja', out / 'ja.sqlite', out, catalog, dict(published['ja'], reading_rank='frequency',
                sources=published['ja']['sources'] + [{k: pinned[f][k] for k in ('url', 'sha256', 'license')} for f in
                        ('kaikki/en-ja.jsonl.gz', 'kaikki/ja-extract.jsonl.gz', 'jmdict/JMdict.gz', 'frequency/frequency-ja-full.txt')],
                license='CC BY-SA 4.0 (JMdict / EDRDG; Wiktionary / Kaikki; FrequencyWords)'))

    if 'hi' in wanted or 'sa' in wanted:
        for code in [c for c in ('hi', 'sa') if c in wanted]:
            roman = romanizations(args.cache, code, pinned)
            old = check_v6('hi') if code == 'hi' else None
            def extras(db, code=code, roman=roman, old=old):
                stats = {}
                base_rows = ()
                if old:
                    db.execute('ATTACH DATABASE ? AS old', (str(old),))
                    stats['v6_words_carried'] = db.execute('INSERT OR IGNORE INTO vocabulary SELECT language,word,folded,rank+%d FROM old.vocabulary' % ATTESTED).rowcount
                    keep = [(sid, label) for sid, label in db.execute("SELECT s.id,s.label FROM old.senses s WHERE s.id LIKE 'hi:%'")]
                    drop = {sid for sid, label in keep if FORM_OF.match(label or '')}
                    words = {w for (w,) in db.execute("SELECT word FROM vocabulary WHERE language='hi'")}
                    rows = [r for r in db.execute("SELECT * FROM old.terms WHERE sense_id LIKE 'hi:%'") if r[0] not in drop and r[2] in words]
                    db.executemany('INSERT OR IGNORE INTO terms VALUES(?,?,?,?,?,?)', rows)
                    db.execute("INSERT OR IGNORE INTO senses SELECT * FROM old.senses WHERE id LIKE 'hi:%' AND id IN (SELECT sense_id FROM terms)")
                    base_rows = db.execute('SELECT word,reading FROM old.readings').fetchall()
                    stats.update(v6_gloss_senses=len(keep), form_of_dropped=len(drop), gloss_terms_kept=len(rows))
                    db.commit(); db.execute('DETACH DATABASE old')
                stats['readings'] = add_readings(db, code, roman, base_rows)
                return stats
            report[code] = build_new(code, reviewed, args.direct, schema, out / f'{code}.sqlite', extras)
            files = [f'kaikki/en-{code}.jsonl.gz', f'frequency/frequency-{code}-wiki.txt'] + (['frequency/frequency-hi-full.txt'] if code == 'hi' else [])
            entry = dict(published.get(code, {}), reading_rank='frequency', license='CC BY-SA 4.0 (Wiktionary / Kaikki; FrequencyWords; Wikipedia word counts)',
                         sources=[{k: pinned[f][k] for k in ('url', 'sha256', 'license') if k in pinned[f]} | {'file': f} for f in files])
            if code == 'sa': entry['rank_source'] = 'wikipedia'
            publish(code, out / f'{code}.sqlite', out, catalog, entry)
            report_path.write_text(json.dumps(report, ensure_ascii=False, indent=1) + '\n', encoding='utf-8')

    if 'ja-Hira' in wanted or 'ja-Kana' in wanted:
        for code in [c for c in ('ja-Hira', 'ja-Kana') if c in wanted]:
            target = out / f'{code}.sqlite'; shutil.copyfile(check_v6(code), target)
            db = sqlite3.connect(target)
            def rank_of(word):
                return kana_rank.get(v8.kana_search(word))
            words = db.execute('SELECT word,rank FROM vocabulary WHERE language=?', (code,)).fetchall()
            updates = [(rank_of(w) if rank_of(w) is not None and rank_of(w) < ATTESTED else (r if r <= 50 else ATTESTED + r), code, w) for w, r in words]
            db.executemany('UPDATE vocabulary SET rank=? WHERE language=? AND word=?', updates)  # the primary key
            db.execute('UPDATE readings SET rank=(SELECT v.rank FROM vocabulary v WHERE v.language=readings.language AND v.word=readings.word)')
            kana = kana_rows(db, code, [(w, w) for w, _ in words]); db.commit()
            report[code] = {'ranked': sum(1 for r, _, _ in updates if r < ATTESTED), 'words': len(updates), 'kana_reading_rows': kana}; db.close()
            publish(code, target, out, catalog, dict(published[code], reading_rank='frequency',
                    sources=published[code]['sources'] + [{k: pinned[f][k] for k in ('url', 'sha256', 'license')} for f in ('jmdict/JMdict.gz', 'frequency/frequency-ja-full.txt')]))
    report_path.write_text(json.dumps(report, ensure_ascii=False, indent=1) + '\n', encoding='utf-8')
    catalog_path.write_text(json.dumps({'schema': 2, 'packs': catalog}, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')


if __name__ == '__main__':
    main()
