"""Assemble the language-packs-v10 release: the v10 candidate catalog plus the new-language packs.

  python -I -X utf8 scripts/assemble-v10-release.py [--write]

Reads docs/language-packs-v10-candidate.json (16 updated packs, built into build/language-packs-v10) and the
catalog fragment of every new-language pack in build/language-packs-<lang>/language-packs.json. Every file that
the release will host is hashed, compressed and decompressed, against its catalog entry. Nothing is uploaded.

With --write, the new packs are added to the candidate catalog with their language-packs-v10 URL, and the list
of files to upload is written to build/language-packs-v10-upload.txt.
"""
import argparse
import gzip
import hashlib
import json
import pathlib
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
RELEASE = 'language-packs-v10'
BASE = f'https://github.com/emilliga/amk-language-packs/releases/download/{RELEASE}/'
CANDIDATE = ROOT / 'docs/language-packs-v10-candidate.json'
NEW_LANGUAGES = ['ar', 'th', 'vi', 'sv', 'nb', 'da', 'is', 'ca', 'nah', 'quc', 'yua',
                 'id', 'uk', 'ko', 'bn', 'ur', 'qu', 'gn']


def sha_and_size(path, unzip=False):
    digest, size = hashlib.sha256(), 0
    opener = gzip.open if unzip else open
    with opener(path, 'rb') as handle:
        for block in iter(lambda: handle.read(1 << 20), b''):
            digest.update(block)
            size += len(block)
    return digest.hexdigest(), size


def check(name, entry, gz):
    problems = []
    sha, size = sha_and_size(gz)
    if (sha, size) != (entry['compressed_sha256'], entry['compressed_bytes']):
        problems.append(f'{name}: compressed file does not match its catalog entry')
    sha, size = sha_and_size(gz, unzip=True)
    if (sha, size) != (entry['database_sha256'], entry['database_bytes']):
        problems.append(f'{name}: database does not match its catalog entry')
    return problems


def add_fallbacks():
    """After publishing: every pack served from this release gets the API URL of its asset as fallback_url."""
    import subprocess
    listing = subprocess.run(['gh', 'api', f'repos/emilliga/amk-language-packs/releases/tags/{RELEASE}', '--jq',
                              '.assets[] | [.name, .id, .size] | @tsv'], check=True, capture_output=True, text=True).stdout
    assets = {name: (int(asset_id), int(size)) for name, asset_id, size in (line.split('\t') for line in listing.split('\n') if line)}
    catalog = json.loads(CANDIDATE.read_text(encoding='utf-8'))
    changed = 0
    for name, entry in catalog['packs'].items():
        if f'/{RELEASE}/' not in entry['url']:
            continue
        asset_id, size = assets[f'{name}.sqlite.gz']
        assert size == entry['compressed_bytes'], f'{name}: the published asset has another size'
        entry['fallback_url'] = f'https://api.github.com/repos/emilliga/amk-language-packs/releases/assets/{asset_id}'
        changed += 1
    CANDIDATE.write_text(json.dumps(catalog, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    print(f'fallback URLs set for {changed} packs')
    return 0


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--write', action='store_true')
    parser.add_argument('--fallbacks', action='store_true', help='after publishing: add each asset\'s API URL')
    args = parser.parse_args()
    if args.fallbacks:
        return add_fallbacks()
    catalog = json.loads(CANDIDATE.read_text(encoding='utf-8'))
    packs = catalog['packs']
    upload, problems = [], []
    for name, entry in packs.items():
        if f'/{RELEASE}/' in entry['url'] and name not in NEW_LANGUAGES:
            gz = ROOT / 'build' / RELEASE / f'{name}.sqlite.gz'
            problems += check(name, entry, gz)
            upload.append(gz)
    for name in NEW_LANGUAGES:
        folder = ROOT / f'build/language-packs-{name}'
        entry = json.loads((folder / 'language-packs.json').read_text(encoding='utf-8'))['packs'][name]
        entry['url'] = BASE + f'{name}.sqlite.gz'
        if name in packs and {k: v for k, v in packs[name].items() if k != 'fallback_url'} != entry:
            problems.append(f'{name}: already in the candidate with different contents')
        gz = folder / f'{name}.sqlite.gz'
        problems += check(name, entry, gz)
        packs[name] = {**entry, **({'fallback_url': packs[name]['fallback_url']} if 'fallback_url' in packs.get(name, {}) else {})}
        upload.append(gz)
    total = sum(path.stat().st_size for path in upload)
    print(f'{len(upload)} files, {total / 1e6:.1f} MB, {len(packs)} packs in the catalog')
    if problems:
        print('\n'.join(problems))
        return 1
    print('every file matches its catalog entry')
    if args.write:
        CANDIDATE.write_text(json.dumps(catalog, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
        (ROOT / 'build/language-packs-v10-upload.txt').write_text(
            '\n'.join(str(path) for path in upload) + '\n', encoding='utf-8')
        print(f'wrote {CANDIDATE.relative_to(ROOT)} and build/language-packs-v10-upload.txt')
    return 0


if __name__ == '__main__':
    sys.exit(main())
