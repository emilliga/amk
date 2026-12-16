"""Korean 2-beolsik typing (scripts/hangul_input.py): docs/hangul-vectors.json is current and every vector holds.
The same vectors check HangulInput.java (HangulInputTest) and HangulInput.swift (AMKCoreTests)."""
import pathlib, subprocess, sys, unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
import hangul_input


class Hangul(unittest.TestCase):
    def test_vectors_are_current(self):
        subprocess.run([sys.executable, '-X', 'utf8', str(ROOT / 'scripts/hangul_input.py'), '--check'], check=True, capture_output=True)

    def test_everyday_words(self):
        for keys, text in (('ㅎㅏㄴㄱㅡㄹ', '한글'), ('ㄱㅏㅂㅅㅏ', '갑사'), ('ㄷㅏㄹㄱㅇㅣ', '닭이'), ('ㄱㅗㅏ', '과'), ('ㅏ', 'ㅏ')):
            self.assertEqual(hangul_input.type_keys(keys), text, keys)
        self.assertEqual(hangul_input.shifted('ㄱ'), 'ㄲ')


if __name__ == '__main__':
    unittest.main()
