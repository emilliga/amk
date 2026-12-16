"""Japanese input (owner, rc43): ios/Shared/JapaneseInput.swift keeps the same tables as JapaneseInput.java
(flick sets, the pad's rows, 小゛゜ groups, particles, full-width punctuation, the rank formula), and both apps
offer Japanese. No Mac here, so this keeps the Swift mirror honest against tests/JapaneseInputTest.java.
"""
import pathlib, re, unittest
root = pathlib.Path(__file__).resolve().parents[1]
java = (root / 'src/com/emili/adaptivekeyboard/JapaneseInput.java').read_text(encoding='utf-8')
swift = (root / 'ios/Shared/JapaneseInput.swift').read_text(encoding='utf-8')

def java_flicks():
    body = re.search(r'String\[\]\[\] keys = \{(.*?)\};', java, re.S).group(1)
    return {('、。?!' if k == 'PUNCTUATION_KEY' else k.strip('"')): v for k, v in re.findall(r'\{("[^"]+"|PUNCTUATION_KEY), "([^"]+)"\}', body)}
def swift_flicks():
    body = re.search(r'private static let flicks: \[String: \[String\]\] = \[(.*?)\]\.mapValues', swift, re.S).group(1)
    return {('、。?!' if k == 'punctuationKey' else k.strip('"')): v for k, v in re.findall(r'("[^"]+"|punctuationKey): "([^"]+)"', body)}
def strings(pattern, text): return re.findall(r'"([^"]*)"', re.search(pattern, text, re.S).group(1))

class JapaneseMirror(unittest.TestCase):
    def test_flick_pad(self):
        self.assertEqual(java_flicks(), swift_flicks())
        self.assertEqual(len(java_flicks()), 11)
        java_rows = [strings(r'\{([^{}]*)\}', row) if False else re.findall(r'"([^"]+)"|(MODIFY|PUNCTUATION_KEY)', row) for row in re.findall(r'\{([^{}]*)\}', re.search(r'FLICK_ROWS = \{(.*?)\};', java, re.S).group(1))]
        swift_rows = [re.findall(r'"([^"]+)"|(modify|punctuationKey)', row) for row in re.findall(r'\[([^\[\]]*)\]', re.search(r'static let flickRows = \[(.*?)\]\n', swift, re.S).group(1))]
        norm = lambda rows: [[a or {'MODIFY': '小゛゜', 'modify': '小゛゜', 'PUNCTUATION_KEY': '、。?!', 'punctuationKey': '、。?!'}[b] for a, b in r] for r in rows]
        self.assertEqual(norm(java_rows), norm(swift_rows))
        self.assertEqual(norm(java_rows)[0], ['あ', 'か', 'さ', '⌫'])

    def test_small_tables(self):
        self.assertEqual(strings(r'MODIFIED = \{(.*?)\};', java), strings(r'private static let modified = \[(.*?)\]\.map', swift))
        self.assertEqual(strings(r'FULL_WIDTH = \{(.*?)\};', java), strings(r'static let fullWidth = \[(.*?)\]', swift))
        self.assertEqual(re.search(r'PARTICLES = "([^"]+)"', java).group(1), re.search(r'particles = "([^"]+)"', swift).group(1))
        self.assertIn('MODIFY = "小゛゜", PUNCTUATION_KEY = "、。?!"', java); self.assertIn('modify = "小゛゜", punctuationKey = "、。?!"', swift)
        for text in (java, swift):
            for piece in ('2_000_000', '1_000_000', '% 1000', '* 1000', 'proxy / 100', '0.9', '2.5', '100000'):
                self.assertIn(piece, text)

    def test_japanese_is_offered(self):
        engine = (root / 'src/com/emili/adaptivekeyboard/LanguageEngine.java').read_text(encoding='utf-8')
        core = (root / 'ios/Shared/AMKCore.swift').read_text(encoding='utf-8')
        self.assertRegex(engine, r'AVAILABLE_CODES = \{[^}]*"ja"[^}]*\}'); self.assertRegex(core, r'availableLanguages = \[[^\]]*"ja"[^\]]*\]')
        keyboard = (root / 'ios/Keyboard/KeyboardViewController.swift').read_text(encoding='utf-8')
        self.assertIn('if japaneseAlphabet { return japaneseKey(value) }', keyboard)
        self.assertIn('UIPanGestureRecognizer(target: self, action: #selector(flickKana(_:)))', keyboard)
        ime = (root / 'src/com/emili/adaptivekeyboard/AdaptiveIme.java').read_text(encoding='utf-8')
        self.assertIn('if(japaneseAlphabet())return japaneseKey(ic,value);', ime); self.assertIn('flickKey(b,raw);', ime)

class KanaKeyProbe(unittest.TestCase):
    """v8 kana rows are detected by one probe; v6 packs hold only the iteration marks ゝ ゞ (U+309D), which it skips."""
    def test_probe(self):
        import os, sqlite3
        store = (root / 'src/com/emili/adaptivekeyboard/DictionaryStore.java').read_text(encoding='utf-8')
        sql = re.search(r'JAPANESE_KANA_SQL="([^"]+)"', store).group(1)
        self.assertEqual(sql, re.search(r'static let japaneseKanaSQL = "([^"]+)"', (root / 'ios/Shared/OfflineDictionary.swift').read_text(encoding='utf-8')).group(1))
        db = sqlite3.connect(':memory:'); db.execute('CREATE TABLE readings(language TEXT,word TEXT,reading TEXT,search TEXT,rank INTEGER)')
        db.executemany('INSERT INTO readings VALUES(?,?,?,?,?)', [('ja', 'ゝ', 'ゝ', 'ゝ', 20001), ('ja', '今日', 'kyou', 'kyou', 502)])
        self.assertIsNone(db.execute(sql, ('ja',)).fetchone(), 'a v6 pack')
        db.execute("INSERT INTO readings VALUES('ja','今日','きょう','きょう',40)")
        self.assertIsNotNone(db.execute(sql, ('ja',)).fetchone(), 'a v8 pack')
        if os.environ.get('AMK_JA_PACK'):
            real = sqlite3.connect('file:' + os.environ['AMK_JA_PACK'] + '?mode=ro', uri=True)
            self.assertIsNone(real.execute(sql, ('ja',)).fetchone(), 'the published v6 ja pack')

class KanaSearchVectors(unittest.TestCase):
    """P4's v8 kana search key: the fixture holds P4's 12 kana_search vectors, the XCTest lists the same cases,
    and both apps implement the same steps (NFKC; U+30A1-U+30F6 minus 0x60; ヽヾ to ゝゞ)."""
    def test_vectors(self):
        import json, unicodedata
        fixture = [l.split('\t') for l in (root / 'tests/fixtures/kana-search-v8.tsv').read_text(encoding='utf-8').splitlines() if l and not l.startswith('#')]
        self.assertEqual(len(fixture), 12)
        tests = (root / 'ios/Tests/AMKCoreTests.swift').read_text(encoding='utf-8')
        swift_cases = re.findall(r'\("([^"]+)", "([^"]+)"\)', re.search(r'let kanaSearch: \[\(String, String\)\] = \[(.*?)\]\n', tests).group(1))
        self.assertEqual([tuple(r) for r in fixture], swift_cases)
        vectors = json.loads((root / 'docs/fold-vectors.json').read_text(encoding='utf-8')).get('kana_search')
        if vectors: self.assertEqual([(v['input'], v['search']) for v in vectors], [tuple(r) for r in fixture])
        def kana_search(text):  # the contract, step by step
            return ''.join(chr(ord(c) - 0x60) if 0x30A1 <= ord(c) <= 0x30F6 else {'ヽ': 'ゝ', 'ヾ': 'ゞ'}.get(c, c) for c in unicodedata.normalize('NFKC', text))
        for typed, key in fixture: self.assertEqual(kana_search(typed), key, typed)
        self.assertIn('Normalizer.Form.NFKC', java); self.assertIn('precomposedStringWithCompatibilityMapping', swift)
        for text in (java, swift): self.assertIn('return kanaSearch(buffer)', text.replace('kanaSearch(buffer) }', 'kanaSearch(buffer);'))

if __name__ == '__main__': unittest.main(verbosity=1)
