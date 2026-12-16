"""Sensitive-term candidates for Hindi, Sanskrit and Japanese (language-packs-v8), for review.

  python -X utf8 scripts/export-sensitive-candidates-v8.py <source-cache> [--out docs/sensitive-candidates-v8.json]

Candidates: English-Wiktionary headwords with a sense tagged slur, ethnic slur, offensive, derogatory
or pejorative (or glossed so: direct_edges.HARMFUL_LABEL), and JMdict entries marked derogatory or
"rude or X-rated". Each is marked:
  blocked  every lexical sense is harmful: the direct build already treats the word as sensitive,
           so no ordinary word translates into it (build-direct-translations.sensitive_words);
  partial  some senses are harmful: those senses give no edge, the others still do.
Only reviewed entries go into docs/sensitive-terms.json (never_target or add); this file is the
review input, not a decision. It counts per language on stdout and lists no words there.
"""
import argparse, collections, gzip, json, pathlib, sys

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
import direct_edges as de, v8_languages as v8


def main():
    parser = argparse.ArgumentParser(); parser.add_argument('cache')
    parser.add_argument('--out', type=pathlib.Path, default=ROOT / 'docs/sensitive-candidates-v8.json')
    args = parser.parse_args(); cache = pathlib.Path(args.cache)
    out = {}
    for code in ('hi', 'sa', 'ja'):
        flags = collections.defaultdict(list); glosses = collections.defaultdict(list)
        with gzip.open(cache / f'kaikki/en-{code}.jsonl.gz', 'rt', encoding='utf-8') as stream:
            for line in stream:
                entry = json.loads(line)
                if entry.get('lang_code', code) != code: continue
                for sense in entry.get('senses', []) or []:
                    if sense.get('form_of') or sense.get('alt_of'): continue
                    gloss = ' '.join(sense.get('glosses', []) or [])
                    bad = de.harmful(sense.get('tags', []) or [], gloss)
                    flags[entry['word']].append(bad)
                    if bad: glosses[entry['word']].append(gloss[:160])
        rows = [{'word': w, 'status': 'blocked' if all(f) else 'partial', 'source': 'English Wiktionary', 'glosses': glosses[w][:3]}
                for w, f in sorted(flags.items()) if any(f)]
        if code == 'ja':
            for _, kebs, rebs, senses in v8.jmdict_entries(cache / 'jmdict/JMdict.gz'):
                marks = [any(m.startswith(v8.HARMFUL_MISC) for m in misc) for _, misc, _, _, _ in senses]
                if not any(marks): continue
                head = (kebs or [(r[0], None) for r in rebs])[0][0]
                harmful = [g.get('en', [''])[0][:160] for (_, misc, _, _, g), m in zip(senses, marks) if m]
                rows.append({'word': head, 'status': 'blocked' if all(marks) else 'partial', 'source': 'JMdict', 'glosses': harmful[:3]})
        out[code] = rows
        print(json.dumps({code: collections.Counter(r['status'] for r in rows)}), flush=True)
    args.out.write_text(json.dumps({'note': 'Review input, not decisions. See the script docstring.', 'candidates': out},
                                   ensure_ascii=False, indent=1) + '\n', encoding='utf-8')


if __name__ == '__main__':
    main()
