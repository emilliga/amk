"""Hindi and Sanskrit on the Devanagari keyboard (owner, 1 Dec 2026): the Swift mirror matches the Java layout,
Sanskrit is listed everywhere a language is (apps, gateway), and the new texts are localized.
No Mac here, so this keeps ios/Shared/Devanagari.swift honest against tests/DevanagariTest.java.
"""
import json, pathlib, re, unittest
root = pathlib.Path(__file__).resolve().parents[1]
java = (root / 'src/com/emili/adaptivekeyboard/Devanagari.java').read_text(encoding='utf-8')
swift = (root / 'ios/Shared/Devanagari.swift').read_text(encoding='utf-8')

def java_array(name): return re.findall(r'"([^"]*)"', re.search(name + r' = \{([^}]*)\}', java).group(1))
def swift_array(name): return re.findall(r'"([^"]*)"', re.search(r'static let ' + name + r' = \[([^\]]*)\]', swift).group(1))
def unescape(value): return re.sub(r'\\u\{?([0-9A-Fa-f]{4})\}?', lambda m: chr(int(m.group(1), 16)), value)
NUKTA = '\u093c'
def java_holds(name):
    out = {}
    for key, values in re.findall(r'hold\(' + name + r', ([^,]+), (.*?)\);', java):
        key = {'DANDA': '।'}.get(key, key.strip('"'))
        items = [v.strip() for v in values.split(', ')]
        out.setdefault(key, []).extend(unescape(v.replace('" + NUKTA', NUKTA + '"').replace('NUKTA', '"' + NUKTA + '"').replace('OM', '"ॐ"').replace('AVAGRAHA', '"ऽ"').replace('DOUBLE_DANDA', '"॥"')).strip('"') for v in items)
    return out
def swift_holds(name):
    body = re.search(r'private static let ' + name + r': \[String: \[String\]\] = \[(.*?)\n    \]', swift, re.S).group(1)
    out = {}
    for key, values in re.findall(r'("[^"]+"|danda): \[([^\]]*)\]', body):
        key = '।' if key == 'danda' else key.strip('"')
        names = {'nukta': NUKTA, 'om': 'ॐ', 'avagraha': 'ऽ', 'doubleDanda': '॥'}
        items = []
        for v in [v.strip() for v in values.split(', ')]:
            v = re.sub(r'"([^"]*)" \+ nukta', lambda m: m.group(1) + NUKTA, v)
            items.append(names.get(v, unescape(v.strip('"'))))
        out[key] = items
    return out

class DevanagariMirror(unittest.TestCase):
    def test_rows_match(self):
        self.assertEqual(java_array('ROWS'), swift_array('rows'))
        self.assertEqual(java_array('SHIFT_ROWS'), swift_array('shiftRows'))
        self.assertEqual([len(r) for r in java_array('ROWS')], [11, 11, 8])

    def test_long_press_matches(self):
        self.assertEqual(java_holds('HOLD'), swift_holds('hold'))
        self.assertEqual(java_holds('SANSKRIT'), swift_holds('sanskrit'))
        self.assertIn('ज्ञ', java_holds('HOLD')['ज'])

    def test_sanskrit_is_listed_everywhere(self):
        engine = (root / 'src/com/emili/adaptivekeyboard/LanguageEngine.java').read_text(encoding='utf-8')
        core = (root / 'ios/Shared/AMKCore.swift').read_text(encoding='utf-8')
        cloud = (root / 'src/com/emili/adaptivekeyboard/TranslationLanguages.java').read_text(encoding='utf-8')
        server = (root / 'services/phrase-translation/server.mjs').read_text(encoding='utf-8')
        for text, pattern in [(engine, r'AVAILABLE_CODES = \{[^}]*"sa"'), (engine, r'String\[\] CODES = \{[^}]*"sa"'), (engine, r'NAMES = \{[^}]*"Sanskrit"'),
                              (core, r'availableLanguages = \[[^\]]*"sa"'), (core, r'static let languages = \[[^\]]*"sa"'), (core, r'names = \[[^\]]*"Sanskrit"'),
                              (cloud, r'CLOUD=[^;]*"sa"'), (server, r"languages = new Set\(\[[^\]]*'sa'")]:
            self.assertRegex(text, pattern)
        self.assertNotRegex(cloud, r'ML_KIT=[^;]*"sa"')

    def test_new_texts_are_localized(self):
        packs = json.loads((root / 'assets/ui-localizations.json').read_text(encoding='utf-8'))
        swift_message = re.search(r'onDeviceMessage = "([^"]+)"', swift).group(1)
        java_message = re.search(r'SANSKRIT="([^"]+)"', (root / 'src/com/emili/adaptivekeyboard/TranslationLanguages.java').read_text(encoding='utf-8')).group(1)
        for key in [swift_message, java_message, 'Devanagari letters', 'Keyboard ready · dictionary coming soon']:
            for code, pack in packs.items(): self.assertIn(key, pack, code)

if __name__ == '__main__': unittest.main(verbosity=1)
