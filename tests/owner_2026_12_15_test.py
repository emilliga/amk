"""Owner, 15 Dec 2026: "let's disable the function that when the user types a character section under 123 it goes back
automatically to the letter keyboard. also disable the automatic word save after the user types a word 3 times", "none of
the words typed should change automatically unless the user selects them from the suggestions" (html became HTML), and
"the arrow back should just be a ctrl+z sometimes it just erases everything"."""
import pathlib, re, unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]


class Owner15Dec(unittest.TestCase):
    def test_symbols_layer_stays_open_after_a_symbol(self):
        ios = (ROOT / 'ios/Keyboard/KeyboardViewController.swift').read_text(encoding='utf-8')
        self.assertNotIn('returnToLetters', ios)
        android = (ROOT / 'src/com/emili/adaptivekeyboard/AdaptiveIme.java').read_text(encoding='utf-8')
        # Android leaves the symbols layer only through ABC (and a new field).
        self.assertEqual(len(re.findall(r'\bsymbols=false', android)), 2)

    def test_automatic_word_learning_is_off_by_default(self):
        android = (ROOT / 'src/com/emili/adaptivekeyboard/PersonalVocabulary.java').read_text(encoding='utf-8')
        self.assertIn('getBoolean(LEARN_KEY,false)', android)
        ios = (ROOT / 'ios/Shared/AMKPreferences.swift').read_text(encoding='utf-8')
        self.assertIn('value("learn-words") as? Bool ?? false', ios)


    def test_typed_words_never_change_on_their_own(self):
        android = (ROOT / 'src/com/emili/adaptivekeyboard/AdaptiveIme.java').read_text(encoding='utf-8')
        self.assertNotIn('canonical.equalsIgnoreCase(target)', android)  # the swap to the dictionary's capitalization
        self.assertNotIn('nativeCase(source,target)', android)

    def test_the_arrow_undoes_and_never_erases(self):
        android = (ROOT / 'src/com/emili/adaptivekeyboard/AdaptiveIme.java').read_text(encoding='utf-8')
        ios = (ROOT / 'ios/Keyboard/KeyboardViewController.swift').read_text(encoding='utf-8')
        self.assertIn('else appUndo();', android); self.assertNotIn('WordErase.range(', android)
        self.assertNotIn('eraseWordAtCursor', ios); self.assertNotIn('WordErase.range(', ios)


if __name__ == '__main__':
    unittest.main()
