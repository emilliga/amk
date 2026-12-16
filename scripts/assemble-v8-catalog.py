"""Assemble build/language-packs-v8: the origin-patched hi, sa and ja packs (already in --out) plus the other
v8 packs from --base, and the full candidate catalog.

  python -X utf8 scripts/assemble-v8-catalog.py --base build/language-packs-v8base --out build/language-packs-v8

- Packs other than hi, sa and ja are moved from --base to --out (same disk) after their hashes are checked.
- Catalog: the published catalog (assets/language-packs.json) with every v8 pack replaced; the
  Chinese packs keep their published entries. Written to --out/language-packs.json and
  docs/language-packs-v8-candidate.json. Fallback URLs are added when the release is published.
- growth.json: the 14 word packs against their published v7 sizes (read by language_packs_v2_test).
"""
import argparse, hashlib, json, os, pathlib

ROOT = pathlib.Path(__file__).resolve().parents[1]
WORD_PACKS = ['en', 'es', 'de', 'fr', 'it', 'hu', 'pt', 'tr', 'ru', 'pl', 'nl', 'cs', 'el', 'la']
PATCHED = ('hi', 'sa', 'ja')


def sha(path):
    with open(path, 'rb') as handle: return hashlib.file_digest(handle, 'sha256').hexdigest()


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--base', type=pathlib.Path, required=True); parser.add_argument('--out', type=pathlib.Path, required=True)
    args = parser.parse_args()
    published = json.loads((ROOT / 'assets/language-packs.json').read_text(encoding='utf-8'))
    base = json.loads((args.base / 'language-packs.json').read_text(encoding='utf-8'))['packs']
    patched = json.loads((args.out / 'language-packs.json').read_text(encoding='utf-8'))['packs']
    catalog = dict(published['packs'])
    for code, entry in base.items():
        if code in PATCHED:
            entry = patched[code]
        else:
            for name, key in ((f'{code}.sqlite', 'database_sha256'), (f'{code}.sqlite.gz', 'compressed_sha256')):
                source, target = args.base / name, args.out / name
                if source.exists(): os.replace(source, target)
                assert sha(target) == entry[key], f'{name} does not match the v8 base catalog'
        for name, key in ((f'{code}.sqlite', 'database_sha256'), (f'{code}.sqlite.gz', 'compressed_sha256')):
            assert sha(args.out / name) == entry[key], name
        assert entry['url'].endswith(f'/language-packs-v8/{code}.sqlite.gz') and 'fallback_url' not in entry, code
        catalog[code] = entry
    text = json.dumps({'schema': 2, 'packs': catalog}, ensure_ascii=False, indent=2) + '\n'
    (args.out / 'language-packs.json').write_text(text, encoding='utf-8')
    (ROOT / 'docs/language-packs-v8-candidate.json').write_text(text, encoding='utf-8')
    v7 = published['packs']
    before_db = sum(v7[c]['database_bytes'] for c in WORD_PACKS); before_gz = sum(v7[c]['compressed_bytes'] for c in WORD_PACKS)
    growth = {'database': round(sum(catalog[c]['database_bytes'] for c in WORD_PACKS) / before_db - 1, 4),
              'compressed': round(sum(catalog[c]['compressed_bytes'] for c in WORD_PACKS) / before_gz - 1, 4),
              'per_pack': {c: round(catalog[c]['compressed_bytes'] / v7[c]['compressed_bytes'] - 1, 4) for c in WORD_PACKS},
              'against': 'language-packs-v7'}
    (args.out / 'growth.json').write_text(json.dumps(growth, indent=2) + '\n', encoding='utf-8')
    sizes = {c: catalog[c]['compressed_bytes'] for c in catalog}
    print(json.dumps({'growth_word_packs': growth, 'catalog_compressed_total': sum(sizes.values()),
                      'v7_catalog_compressed_total': sum(p['compressed_bytes'] for p in v7.values()),
                      'new_or_rebuilt': {c: sizes[c] for c in ('hi', 'sa', 'ja', 'ja-Hira', 'ja-Kana') if c in sizes}}), flush=True)


if __name__ == '__main__':
    main()
