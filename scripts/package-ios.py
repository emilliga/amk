"""Create a standalone Mac handoff with exact assets and checksums, without keys or binaries."""
import argparse, hashlib, json, pathlib, zipfile, zlib
root = pathlib.Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('output', type=pathlib.Path)
parser.add_argument('--release-label', default='RC12')
args = parser.parse_args()
assert args.release_label.isalnum(), 'Use an alphanumeric release label'
output = args.output.resolve()
archive_root = 'AMK-iOS-' + args.release_label + '/'
manifest = json.loads((root / 'assets/language-packs.json').read_text(encoding='utf-8'))
assert manifest['schema'] == 1 and len(manifest['packs']) == 14
files = [p for p in (root / 'ios').rglob('*') if p.is_file() and not any(x in p.parts for x in ['xcuserdata', '.DS_Store', 'build'])]
for name in ['language-packs.json', 'pack-schema.sql', 'fonts/NotoSansEgyptianHieroglyphs-Regular.ttf', 'ui-localizations.json', 'origins-localized.json', 'contractions.json', 'conversation-core.json', 'privacy-policy.txt', 'emoji-grid.json', 'emoji-search.txt', 'bundled-origins.tsv']:
    p = root / 'assets' / name
    assert p.is_file(), p
    files.append(p)
files += [p for p in (root / 'assets/licenses').iterdir() if p.is_file()]
files += [root / 'README-MAC.md', root / 'docs/android-rc12.md', root / 'docs/ios-cloud-build.md', root / 'LICENSE', root / 'LICENSING.md', root / 'NOTICE']
records = {p.relative_to(root).as_posix(): hashlib.sha256(p.read_bytes()).hexdigest() for p in sorted(files)}
output.parent.mkdir(parents=True, exist_ok=True)
with zipfile.ZipFile(output, 'w', compression=zipfile.ZIP_DEFLATED, compresslevel=6) as archive:
    for name in records:
        archive.write(root / name, archive_root + name)
    archive.writestr(archive_root + 'CHECKSUMS.sha256', ''.join(f'{digest}  {name}\n' for name, digest in records.items()))
with zipfile.ZipFile(output) as archive:
    assert archive.testzip() is None
    for name, expected in records.items():
        assert hashlib.sha256(archive.read(archive_root + name)).hexdigest() == expected, name
print(json.dumps({'archive': str(output), 'files': len(records), 'bytes': output.stat().st_size, 'sha256': hashlib.sha256(output.read_bytes()).hexdigest(), 'verified': True}))
