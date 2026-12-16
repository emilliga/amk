"""Memory budget for the iOS emoji picker (P6 item 5). Runs without Xcode.

Build 39 decoded the 3.8 MB multilingual emoji catalog the first time the emoji
button was tapped. Keyboard extensions are killed above roughly 48-70 MB, and
iOS then switches to the next keyboard. The grid now reads a small file and the
keywords load only on search. These checks keep it that way.

Run: python tests/ios_emoji_budget_test.py
"""
import json
import pathlib
import re
import sys
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
from lookup_model import fold  # search lines are folded when generated (9 Dec 2026 memory fix)
GRID_BUDGET_BYTES = 300_000      # was 3,840,885 bytes in build 39
SEARCH_BUDGET_BYTES = 4_000_000  # loaded on the first search only, as plain lines


class EmojiBudget(unittest.TestCase):
    def setUp(self):
        self.catalog = json.loads((ROOT / 'assets/emoji-catalog.json').read_text(encoding='utf-8'))
        self.grid_path = ROOT / 'assets/emoji-grid.json'
        self.search_path = ROOT / 'assets/emoji-search.txt'

    def test_grid_file_is_small_and_matches_catalog(self):
        self.assertLessEqual(self.grid_path.stat().st_size, GRID_BUDGET_BYTES)
        grid = json.loads(self.grid_path.read_text(encoding='utf-8'))
        self.assertEqual([[pair[0] for pair in g] for g in grid],
                         [[e['value'] for e in g] for g in self.catalog])
        self.assertTrue(all(len(pair) == 2 and pair[1] for g in grid for pair in g))

    def test_search_lines_follow_grid_order(self):
        self.assertLessEqual(self.search_path.stat().st_size, SEARCH_BUDGET_BYTES)
        lines = self.search_path.read_text(encoding='utf-8').split('\n')
        self.assertEqual(lines[-1], '')
        lines = lines[:-1]
        entries = [e for g in self.catalog for e in g]
        self.assertEqual(len(lines), len(entries))
        for line, entry in zip(lines, entries):
            self.assertTrue(line.startswith(fold(' '.join(entry['label'].split()))), entry['value'])

    def test_ios_never_loads_the_full_catalog(self):
        for path in (ROOT / 'ios').rglob('*.swift'):
            self.assertNotIn('"emoji-catalog"', path.read_text(encoding='utf-8'), path)
        project = (ROOT / 'ios/AMK.xcodeproj/project.pbxproj').read_text(encoding='utf-8')
        self.assertNotIn('emoji-catalog.json', project)

    def test_android_does_not_package_the_ios_split(self):
        gradle = (ROOT / 'build.gradle').read_text(encoding='utf-8')
        self.assertIn("exclude 'emoji-grid.json', 'emoji-search.txt'", gradle)

    def test_grid_does_not_build_the_search_index(self):
        picker = (ROOT / 'ios/Keyboard/EmojiPicker.swift').read_text(encoding='utf-8')
        init = picker[picker.index('    init(foreground'):picker.index('    required init?')]
        self.assertNotRegex(init, r'SearchIndex|EmojiCatalog\.search')
        catalog = (ROOT / 'ios/Shared/EmojiCatalog.swift').read_text(encoding='utf-8')
        groups = catalog[catalog.index('static func loadGroups'):catalog.index('final class SearchIndex')]
        self.assertEqual(re.findall(r'forResource: "([^"]+)"', groups), ['emoji-grid'])


if __name__ == '__main__':
    unittest.main()
