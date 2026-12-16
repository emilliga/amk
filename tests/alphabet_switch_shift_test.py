"""Owner, 11 Dec 2026: "some languages start with upper case and some in lower case". Switching alphabets kept the old
layout's Shift: pinyin showed capitals after Latin, and Latin stayed lower case at a sentence start after pinyin. Both
keyboards must work Shift out again for the new alphabet when the script key is pressed."""
import pathlib, re, unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]


class AlphabetSwitchShift(unittest.TestCase):
    def test_android_recomputes_shift(self):
        source = (ROOT / 'src/com/emili/adaptivekeyboard/AdaptiveIme.java').read_text(encoding='utf-8')
        case = re.search(r'case KeyboardLayout\.SCRIPT:([^\n]*)', source).group(1)
        self.assertIn('alphabet++', case)
        self.assertRegex(case, r'updateShift\(\w+\);renderKeys\(\)')
        # The rule itself: no capitals in composing alphabets (pinyin, romaji), none automatic in Devanagari.
        self.assertIn('if(KeyboardLayout.composing(currentAlphabet()))next=false;', source)

    def test_ios_recomputes_shift(self):
        source = (ROOT / 'ios/Keyboard/KeyboardViewController.swift').read_text(encoding='utf-8')
        case = re.search(r'case KeyboardAppearance\.scriptKeyValue:([^\n]*)', source).group(1)
        self.assertIn('alphabet += 1', case)
        self.assertIn('refresh()', case)
        self.assertIn('!KeyboardAppearance.composing(currentAlphabet) && (caps', source)


if __name__ == '__main__':
    unittest.main()
