#!/usr/bin/env python3
"""Write the iOS copies of assets/bundled-dictionary.json: bundled-origins.tsv and bundled-dictionary-ios.json.

The iOS keyboard extension searches this file in place (memory-mapped, binary search) instead
of decoding 22,500 origins into memory for its whole life (9 Dec 2026 memory kills).
One line per origin: `<code>:<folded word>` TAB text, sorted by the key's UTF-8 bytes;
in the text, a backslash is written `\\` and a line break `\n`.
bundled-dictionary-ios.json holds only the keys the iOS DictionaryBundle decodes, without the origins and
without indentation: decoding the whole 7.8 MB file, twice, pushed the keyboard towards its 77 MB limit
(15 Dec 2026: the iPhone's daily logs show per-process-limit kills while the keyboard was visible).
Android keeps reading bundled-dictionary.json.

Usage: python scripts/build-ios-bundled-origins.py [--check]
"""
import json, pathlib, sys

root = pathlib.Path(__file__).resolve().parents[1]
bundle = json.loads((root / 'assets/bundled-dictionary.json').read_text(encoding='utf-8'))
origins = bundle['origins']
# The keys DeviceText.DictionaryBundle decodes (ios/Shared/DeviceText.swift); `direct` is read by OfflineDictionary.
IOS_KEYS = ['senses', 'defaults', 'languagePreferences', 'nounPlurals', 'excludedSenses', 'direct']
ios_content = json.dumps({key: bundle[key] for key in IOS_KEYS if key in bundle}, ensure_ascii=False, separators=(',', ':'), sort_keys=True) + '\n'
ios_target = root / 'assets/bundled-dictionary-ios.json'
lines = []
for key in sorted(origins, key=lambda k: k.encode('utf-8')):
    assert '\t' not in key and '\n' not in key, key
    text = origins[key].replace('\\', '\\\\').replace('\n', '\\n')
    assert '\t' not in text, key
    lines.append(key + '\t' + text + '\n')
content = ''.join(lines)
target = root / 'assets/bundled-origins.tsv'
if '--check' in sys.argv:
    assert target.read_text(encoding='utf-8') == content, 'assets/bundled-origins.tsv is stale: run scripts/build-ios-bundled-origins.py'
    assert ios_target.exists() and ios_target.read_text(encoding='utf-8') == ios_content, 'assets/bundled-dictionary-ios.json is stale: run scripts/build-ios-bundled-origins.py'
    print('bundled-origins.tsv and bundled-dictionary-ios.json are current:', len(lines), 'origins')
else:
    target.write_text(content, encoding='utf-8', newline='\n')
    ios_target.write_text(ios_content, encoding='utf-8', newline='\n')
    print('Wrote', len(lines), 'origins to', target.relative_to(root), 'and', ios_target.relative_to(root), f'({len(ios_content.encode()):,} bytes)')
