"""Precision of shared-sense bridges on words that already have well-attested direct pairs.

Usage: python -X utf8 scripts/evaluate-bridges.py <source-cache> <lexicon.sqlite> <direct.sqlite> <work.sqlite> [out.json] [--top N] [--third-editions]

For each (source word, target language) among the top N forms whose direct rows include one
backed by at least two independent source families, the bridge is run as if the key were a
gap. Precision@1 = the bridged rank-0 target is one of the existing top-3 direct targets
(compared folded). This measures the bridge rule against evidence it never used: the
reference rows come from direct tables of the pair itself, the bridge from third-language
tables. Agreement is a lower bound (a correct synonym outside the existing top 3 counts as a miss).
"""
import collections, importlib.util, json, pathlib, sqlite3, sys

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
import direct_edges as de
import sense_bridges as sb

spec = importlib.util.spec_from_file_location('build_direct', ROOT / 'scripts/build-direct-translations.py')
build = importlib.util.module_from_spec(spec); spec.loader.exec_module(build)


def main():
    args = [a for a in sys.argv[1:] if not a.startswith('--')]
    top = int(sys.argv[sys.argv.index('--top') + 1]) if '--top' in sys.argv else 5000
    if '--top' in sys.argv: args.remove(str(top))
    cache, lexicon_path, direct_path, work_path = (pathlib.Path(a) for a in args[:4])
    out_path = pathlib.Path(args[4]) if len(args) > 4 else None
    lexicon = sqlite3.connect(f'file:{lexicon_path}?mode=ro', uri=True)
    direct = sqlite3.connect(f'file:{direct_path}?mode=ro', uri=True)
    work = sqlite3.connect(f'file:{work_path}?mode=ro', uri=True)
    pins = build.load_pins()
    reference = collections.defaultdict(list); strong = set()
    for lang in de.LANGS:
        words = {f for (f,) in lexicon.execute('SELECT folded FROM vocabulary WHERE language=? ORDER BY rank LIMIT ?', (lang, top))}
        for folded, tgt, value, source, rank in direct.execute(
                "SELECT src_folded,tgt_lang,tgt_word,source,rank FROM direct_translations WHERE src_lang=? AND source!=? ORDER BY rank", (lang, sb.CODE)):
            if folded not in words: continue
            key = (lang, folded, tgt)
            if len(reference[key]) < 3: reference[key].append(de.fold(value))
            if de.families(de.source_names(source)) >= 2: strong.add(key)
    gaps = sorted(strong)
    print(json.dumps({'reference_keys': len(gaps)}), flush=True)
    opus = build.load_opus(cache, pins); frequency = build.load_frequency(lexicon)
    scratch_path = direct_path.with_name('bridge-eval-scratch.sqlite')
    if scratch_path.exists(): scratch_path.unlink()
    scratch = sqlite3.connect(scratch_path)
    rows, _ = sb.select(sb.fill(scratch, build.bridge_groups(work, lexicon, cache if "--third-editions" in sys.argv else None, pins), gaps, de.fold), opus, frequency, de.fold, de.score, lambda *a: None)
    scratch.close(); scratch_path.unlink()
    hits = collections.Counter(); totals = collections.Counter(); examples = collections.defaultdict(list)
    for src, folded, word, tgt, value, pos, label, conf, position, agreeing in rows:
        if position: continue
        direction = f'{src}>{tgt}'; totals[direction] += 1
        if de.fold(value) in reference[(src, folded, tgt)]: hits[direction] += 1
        elif len(examples[direction]) < 8: examples[direction].append(f'{word} -> {value} (direct: {", ".join(reference[(src, folded, tgt)])})')
    result = {'top': top, 'directions': {d: {'n': totals[d], 'p1': round(hits[d] / totals[d], 4), 'misses': examples[d]} for d in sorted(totals)}}
    result['overall'] = {'n': sum(totals.values()), 'p1': round(sum(hits.values()) / max(1, sum(totals.values())), 4)}
    text = json.dumps(result, ensure_ascii=False, indent=1)
    if out_path: out_path.write_text(text + '\n', encoding='utf-8')
    print(json.dumps(result['overall']))
    for d, v in result['directions'].items(): print(d, v['n'], v['p1'])


if __name__ == '__main__':
    main()
