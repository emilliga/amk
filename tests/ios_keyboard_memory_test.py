"""The iOS keyboard keeps one dictionary per process, and a keystroke stops the lookup before it.

Owner, 10 Dec 2026: the keyboard was killed in Duolingo at 78.8 MB (iOS limit 77 MB) when it reopened while
still holding 70 MB: every opening built its own OfflineDictionary and typo word lists. While typing fast,
the strip stayed two or three words behind, because a stale lookup ran to the end before the next one.
Swift tests need a Mac; this check runs on Windows.
"""
import json, pathlib, re, subprocess, sys, unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
KEYBOARD = (ROOT / 'ios/Keyboard/KeyboardViewController.swift').read_text(encoding='utf-8')
SHARED = {path.name: path.read_text(encoding='utf-8') for path in (ROOT / 'ios/Shared').glob('*.swift')}


class KeyboardMemoryTest(unittest.TestCase):
    def test_one_dictionary_per_process(self):
        created = re.findall(r'^\s*(.*?)OfflineDictionary\(', KEYBOARD, re.M)
        self.assertEqual(created, ['private static let sharedDictionary = '],
                         'each keyboard opening must reuse the process dictionary, not build its own')
        self.assertIn('private static let sharedWorker = DispatchQueue', KEYBOARD,
                      'the shared dictionary is used on one serial worker shared by every opening')
        self.assertNotRegex(KEYBOARD, r'private let worker = DispatchQueue')

    def test_keystroke_stops_the_previous_lookup(self):
        self.assertIn('store.stop = { [weak operation] in operation?.isCancelled ?? true }', KEYBOARD)
        self.assertIn('defer { store.stop = { false } }', KEYBOARD)


    def test_hidden_keyboard_releases_its_caches(self):
        hide = KEYBOARD[KEYBOARD.index('override func viewWillDisappear'):KEYBOARD.index('override func didReceiveMemoryWarning')]
        self.assertIn('worker.async { store.releaseMemory() }', hide)


class BundledDictionaryMemoryTest(unittest.TestCase):
    """15 Dec 2026: the iPhone's daily logs show iOS killing the visible keyboard at its memory limit (no crash file).
    The keyboard decoded the whole 7.8 MB bundled-dictionary.json twice, origins included, which iOS never uses."""

    def test_ios_reads_only_the_compact_copy_once(self):
        readers = [name for name, text in SHARED.items() if 'forResource: "bundled-dictionary' in text]
        self.assertEqual(readers, ['DeviceText.swift'], 'one decode of the bundled dictionary per process')
        self.assertIn('forResource: "bundled-dictionary-ios", withExtension: "json"', SHARED['DeviceText.swift'])
        self.assertNotIn('forResource: "bundled-dictionary", withExtension', KEYBOARD)
        project = (ROOT / 'ios/AMK.xcodeproj/project.pbxproj').read_text(encoding='utf-8')
        self.assertIn('../assets/bundled-dictionary-ios.json', project)
        self.assertNotIn('../assets/bundled-dictionary.json"', project)

    def test_compact_copy_is_current_and_small(self):
        subprocess.run([sys.executable, str(ROOT / 'scripts/build-ios-bundled-origins.py'), '--check'], check=True, capture_output=True)
        compact = ROOT / 'assets/bundled-dictionary-ios.json'
        self.assertLess(compact.stat().st_size, 3_000_000)
        data = json.loads(compact.read_text(encoding='utf-8'))
        self.assertNotIn('origins', data)
        self.assertTrue({'senses', 'defaults', 'languagePreferences', 'nounPlurals', 'direct'} <= set(data))


if __name__ == '__main__':
    unittest.main()
