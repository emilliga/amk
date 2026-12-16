"""Before/after translation accuracy for every direction between AMK's eight languages.

Usage: python -I -X utf8 scripts/evaluate-translations.py <source-cache> <lexicon.sqlite> <direct-translations.sqlite>
       [--work work.sqlite] [--words 5000] [--out docs/translation-accuracy-2026-11]

"before" is the v1 English-sense lookup the apps run today (lookup_model.v1_targets).
"after" is the pack-schema-2 lookup: direct pairs first, v1 per target language when a
pair has no direct entry (lookup_model.v2_targets).

References, and what each can and cannot show:
  heldout   FreeDict deu-eng (Ding) and hun-eng, never ingested by the build; checked
            in both directions (de>en, en>de, hu>en, en>hu). Independent of both lookups.
  consensus Target words that at least two independent source families agree on
            (native table of X, native table of Y reversed, FreeDict, English Wiktionary).
            Fair to v1; NOT independent of v2, which is built from these sources.
  opus      Top-3 OpenSubtitles alignments of the source word. Independent of v1; v2
            uses alignment counts for ranking (never for adding pairs), so it favours v2.
Metrics per direction: coverage of the top-N frequent source words, P@1 and P@3
against each reference (only words the reference knows), and X>EN>X round trip.

Resume: every finished direction and round trip is appended to <out>.partial.jsonl,
after a header that identifies the inputs (SHA-256 of both databases and of the
lookup code, plus --words and --only). A rerun with the same inputs skips what is
already there, so a crash costs only the direction that was running. A header that
does not match starts the checkpoint afresh. The file is removed once the report is
written.
"""
import argparse, collections, gzip, hashlib, json, os, pathlib, sqlite3, sys, tarfile, time
import xml.etree.ElementTree as ET

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import lookup_model as lm
from direct_edges import LANGS, fold, valid_term

ROOT = pathlib.Path(__file__).resolve().parents[1]
FAMILY = {'xwikt': 'native-x', 'xwikt-rev': 'native-y', 'freedict': 'freedict', 'freedict-rev': 'freedict',
          'enwikt': 'enwiktionary', 'enwikt-rev': 'enwiktionary', 'enwikt-gloss': 'enwiktionary',
          'enwikt-gloss-rev': 'enwiktionary', 'xwikt-gloss': 'native-gloss', 'xwikt-gloss-rev': 'native-gloss'}


def tei_pairs(path):
    def tag(e): return e.tag.rsplit('}', 1)[-1]
    with tarfile.open(path) as archive:
        member = next(m for m in archive.getmembers() if m.name.endswith('.tei'))
        with archive.extractfile(member) as stream:
            for _, e in ET.iterparse(stream, events=('end',)):
                if tag(e) != 'entry': continue
                heads = [''.join(o.itertext()).strip() for f in e if tag(f) == 'form' for o in f if tag(o) == 'orth']
                quotes = [''.join(q.itertext()).strip() for cit in e.iter() if tag(cit) == 'cit' and cit.attrib.get('type') == 'trans' for q in cit if tag(q) == 'quote']
                for head in heads[:1]:
                    for quote in quotes:
                        if valid_term(head) and valid_term(quote): yield head, quote
                e.clear()


def heldout(cache):
    refs = collections.defaultdict(lambda: collections.defaultdict(set))
    for name, a in (('deu-eng', 'de'), ('hun-eng', 'hu'), ('rus-eng', 'ru'), ('pol-eng', 'pl'), ('ell-eng', 'el'), ('lat-eng', 'la')):
        if not (cache / f'freedict/{name}.src.tar.xz').exists(): continue
        for head, quote in tei_pairs(cache / f'freedict/{name}.src.tar.xz'):
            refs[(a, 'en')][fold(head)].add(fold(quote))
            refs[('en', a)][fold(quote)].add(fold(head))
    return refs


def consensus(work):
    refs = collections.defaultdict(lambda: collections.defaultdict(set))
    query = 'SELECT src_lang,src_word,tgt_lang,tgt_word,group_concat(DISTINCT source) FROM cand GROUP BY src_lang,src_word,tgt_lang,tgt_word'
    for src, word, tgt, value, sources in work.execute(query):
        families = {FAMILY.get(s, s) for s in sources.split(',')}
        if len(families) >= 2: refs[(src, tgt)][fold(word)].add(fold(value))
    return refs


def opus_refs(cache):
    refs = collections.defaultdict(lambda: collections.defaultdict(list))
    for path in sorted((cache / 'opus').glob('*.dic.gz')):
        a, b = path.name.split('.')[0].split('-')
        with gzip.open(path, 'rt', encoding='utf-8', errors='replace') as f:
            for line in f:
                parts = line.rstrip('\n').split('\t')
                if len(parts) < 4 or not parts[0].isdigit() or int(parts[0]) < 5: continue
                count = int(parts[0]); x, y = fold(parts[2]), fold(parts[3])
                refs[(a, b)][x].append((count, y)); refs[(b, a)][y].append((count, x))
    return {k: {w: {y for _, y in sorted(v, reverse=True)[:3]} for w, v in d.items()} for k, d in refs.items()}


def frequent_words(db, code, n):
    # Frequency-list words only (rank <= 100000), most frequent first, letters only.
    rows = db.execute('SELECT word FROM vocabulary WHERE language=? AND rank<=100000 ORDER BY rank', (code,))
    out = []
    for (word,) in rows:
        if valid_term(word, 1) and len(word) > 1: out.append(word)
        if len(out) == n: break
    return out


def file_sha256(path):
    digest = hashlib.sha256()
    with open(path, 'rb') as handle:
        for block in iter(lambda: handle.read(1 << 20), b''): digest.update(block)
    return digest.hexdigest()


def run_identity(lexicon, direct, words, only):
    code = sorted(pathlib.Path(__file__).resolve().parent / n
                  for n in ('evaluate-translations.py', 'lookup_model.py', 'direct_edges.py'))
    return {'lexicon': file_sha256(lexicon), 'direct': file_sha256(direct), 'words': words, 'only': only,
            'code': {p.name: file_sha256(p) for p in code}}


def load_checkpoint(path, identity):
    """Finished directions and round trips from a checkpoint written for these inputs."""
    results, trips = {}, {}
    path = pathlib.Path(path)
    if not path.exists(): return results, trips
    lines = path.read_text(encoding='utf-8').splitlines()
    try: header = json.loads(lines[0]) if lines else None
    except ValueError: header = None
    if not header or header.get('checkpoint') != identity: return results, trips
    for line in lines[1:]:
        try: record = json.loads(line)
        except ValueError: continue  # a line cut short by a crash
        if 'round_trip' in record:
            trips[record['round_trip']] = {k: v for k, v in record.items() if k != 'round_trip'}
        elif len(record) == 1:
            results.update(record)
    return results, trips


class Checkpoint:
    def __init__(self, path, identity, keep):
        self.path = pathlib.Path(path)
        if not keep:
            self.path.write_text(json.dumps({'checkpoint': identity}) + '\n', encoding='utf-8')

    def add(self, record):
        with open(self.path, 'a', encoding='utf-8') as handle:
            handle.write(json.dumps(record, ensure_ascii=False) + '\n')
            handle.flush(); os.fsync(handle.fileno())


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('cache'); parser.add_argument('lexicon'); parser.add_argument('direct')
    parser.add_argument('--work'); parser.add_argument('--words', type=int, default=2000)
    parser.add_argument('--out', default=str(ROOT / 'docs/translation-accuracy-2026-11'))
    parser.add_argument('--only', help='comma-separated directions such as es>en,es>de')
    options = parser.parse_args()
    cache = pathlib.Path(options.cache)
    db = sqlite3.connect(':memory:')
    db.execute('ATTACH DATABASE ? AS lex', (options.lexicon,))
    db.execute('ATTACH DATABASE ? AS d', (options.direct,))
    for table in ('vocabulary', 'senses', 'terms', 'inflections', 'native_pos', 'sense_preferences'):
        db.execute(f'CREATE TEMP VIEW {table} AS SELECT * FROM lex.{table}')
    db.execute('CREATE TEMP VIEW direct_translations AS SELECT * FROM d.direct_translations')
    excluded = frozenset(json.loads((ROOT / 'docs/shared-dictionary-repairs.json').read_text(encoding='utf-8'))['excludedSenses'])
    started = time.time()
    references = {'heldout': heldout(cache), 'opus': opus_refs(cache)}
    if options.work:
        references['consensus'] = consensus(sqlite3.connect(f'file:{options.work}?mode=ro', uri=True))
    print(json.dumps({'references_loaded': round(time.time() - started)}), flush=True)
    directions = [(a, b) for a in LANGS for b in LANGS if a != b]
    if options.only: directions = [tuple(x.split('>')) for x in options.only.split(',')]
    words = {code: frequent_words(db, code, options.words) for code in LANGS}
    out_path = pathlib.Path(options.out)
    partial = out_path.with_name(out_path.name + '.partial.jsonl')
    identity = run_identity(options.lexicon, options.direct, options.words, options.only)
    results, trips = load_checkpoint(partial, identity)
    checkpoint = Checkpoint(partial, identity, keep=bool(results or trips))
    print(json.dumps({'resumed_directions': len(results), 'resumed_round_trips': len(trips)}), flush=True)
    v1_cache = {}; senses = {}

    def before(word, a, b):
        key = (word, a, b)
        if key not in v1_cache: v1_cache[key] = lm.v1_targets(db, word, a, b, excluded, cache=senses)
        return v1_cache[key]

    def after(word, a, b):
        return lm.v2_targets(db, word, a, b, excluded, cache=senses)

    for a, b in directions:
        if f'{a}>{b}' in results: continue
        row = {'words': len(words[a])}
        outputs = {'before': {}, 'after': {}}; via = 0
        for word in words[a]:
            outputs['before'][word] = [fold(x) for x in before(word, a, b)]
            after_values, english = after(word, a, b)
            outputs['after'][word] = [fold(x) for x in after_values]
            via += bool(after_values) and english
        for phase in ('before', 'after'):
            out = outputs[phase]
            row[phase] = {'coverage': round(sum(bool(v) for v in out.values()) / max(1, len(out)), 4)}
            for name, ref in references.items():
                gold = ref.get((a, b), {})
                judged = [(w, out[w]) for w in out if fold(w) in gold and out[w]]
                if not judged: continue
                row[phase][name] = {'n': len(judged),
                                    'p1': round(sum(v[0] in gold[fold(w)] for w, v in judged) / len(judged), 4),
                                    'p3': round(sum(bool(set(v[:3]) & gold[fold(w)]) for w, v in judged) / len(judged), 4)}
        row['after']['via_english_share'] = round(via / max(1, len(words[a])), 4)
        results[f'{a}>{b}'] = row
        checkpoint.add({f'{a}>{b}': row})
        print(json.dumps({f'{a}>{b}': row}, ensure_ascii=False), flush=True)
    # Round trip X > EN > X on the 1,000 most frequent words.
    for a in LANGS[1:]:
        if a in trips: continue
        row = {}
        for phase in ('before', 'after'):
            ok = n = 0
            for word in words[a][:1000]:
                first = before(word, a, 'en') if phase == 'before' else after(word, a, 'en')[0]
                if not first: continue
                back = before(first[0], 'en', a) if phase == 'before' else after(first[0], 'en', a)[0]
                n += 1; ok += fold(word) in {fold(x) for x in back[:3]}
            row[phase] = {'n': n, 'rate': round(ok / max(1, n), 4)}
        trips[a] = row
        checkpoint.add({'round_trip': a, **row})
        print(json.dumps({'round_trip': a, **row}), flush=True)
    report = {'generated_seconds': round(time.time() - started), 'words_per_language': options.words,
              'references': {'heldout': 'FreeDict deu-eng (Ding), hun-eng, rus-eng and pol-eng, excluded from the build',
                             'consensus': '>=2 independent source families agree; not independent of v2',
                             'opus': 'top-3 OpenSubtitles alignments; v2 ranks with these counts'},
              'directions': {f'{a}>{b}': results[f'{a}>{b}'] for a, b in directions},
              'round_trip': {a: trips[a] for a in LANGS[1:]}}
    out_path.with_suffix('.json').write_text(json.dumps(report, ensure_ascii=False, indent=1) + '\n', encoding='utf-8')
    out_path.with_suffix('.md').write_text(markdown(report), encoding='utf-8')
    partial.unlink()
    print(json.dumps({'complete': True, 'seconds': report['generated_seconds']}), flush=True)


def markdown(report):
    def cell(row, phase, ref, key='p1'):
        value = row[phase].get(ref)
        return f"{value[key]:.2f}" if value else '–'

    lines = ['# Translation accuracy before and after direct per-pair dictionaries', '',
             f"Generated by `scripts/evaluate-translations.py` over the {report['words_per_language']} most frequent words of each source language.",
             '"Before" is the v1 English-sense lookup the apps run today; "after" is pack schema 2 (direct pairs, then v1 per target language).', '',
             '**References.** *Held-out* = FreeDict deu-eng (Ding) and hun-eng, never used by the build, so it is independent of both lookups. '
             '*Consensus* = targets that two or more independent source families agree on; fair to v1 but not independent of v2, which is built from those sources. '
             '*OPUS* = top-3 OpenSubtitles alignments; v2 uses alignment counts for ordering, so this favours v2. '
             'None of these is a native-speaker judgement; the review workbooks are.', '',
             '| Direction | Coverage before | after | Held-out P@1 before | after | Consensus P@1 before | after | Consensus P@3 before | after | OPUS P@1 before | after | Via English |',
             '|---|---|---|---|---|---|---|---|---|---|---|---|']
    for direction, row in report['directions'].items():
        lines.append('| ' + ' | '.join([direction.replace('>', ' → '),
            f"{row['before']['coverage']:.2f}", f"{row['after']['coverage']:.2f}",
            cell(row, 'before', 'heldout'), cell(row, 'after', 'heldout'),
            cell(row, 'before', 'consensus'), cell(row, 'after', 'consensus'),
            cell(row, 'before', 'consensus', 'p3'), cell(row, 'after', 'consensus', 'p3'),
            cell(row, 'before', 'opus'), cell(row, 'after', 'opus'),
            f"{row['after']['via_english_share']:.2f}"]) + ' |')
    lines += ['', '## Round trip X → EN → X (top 1,000 words)', '', '| Language | Before | After |', '|---|---|---|']
    for code, row in report['round_trip'].items():
        lines.append(f"| {code} | {row['before']['rate']:.2f} (n={row['before']['n']}) | {row['after']['rate']:.2f} (n={row['after']['n']}) |")
    regressions = [d for d, row in report['directions'].items()
                   if any(row['after'].get(r) and row['before'].get(r) and row['after'][r]['p1'] < row['before'][r]['p1'] for r in ('heldout', 'consensus'))]
    lines += ['', '## Regressions', '', ('Directions where a P@1 fell: ' + ', '.join(regressions)) if regressions else 'No direction lost P@1 against the held-out or consensus references.', '']
    return '\n'.join(lines)


if __name__ == '__main__':
    main()
