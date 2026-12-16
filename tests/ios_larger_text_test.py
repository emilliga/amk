"""Larger Text: the iOS app and the keyboard's word panels follow the phone's text size.

9 Dec 2026 accessibility audit: Apple's check found fixed font sizes on the app's main screen, and the keyboard's
word panels used fixed sizes too. UIFont.amk (ios/Shared/KeyboardAppearance.swift) scales a design size with
Dynamic Type. The keys, the suggestion strip and the drawn practice keys keep fixed sizes, as the system keyboard does.
"""
import pathlib, re, unittest

IOS = pathlib.Path(__file__).resolve().parents[1] / 'ios'
FIXED = re.compile(r'(?:bold|italic)?[sS]ystemFont\(ofSize:')


class LargerTextTest(unittest.TestCase):
    def test_app_screens_scale_with_the_phone(self):
        for name in ['AppDelegate.swift', 'KeyboardTutorialController.swift']:
            for number, line in enumerate((IOS / 'App' / name).read_text(encoding='utf-8').splitlines(), 1):
                if FIXED.search(line) and 'value == "123"' not in line:
                    self.fail(f'{name}:{number} uses a fixed font size; use UIFont.amk')

    def test_word_panels_scale_with_the_phone(self):
        keyboard = (IOS / 'Keyboard' / 'KeyboardViewController.swift').read_text(encoding='utf-8')
        for needle in ['note.font = .amk(11', 'paragraph.font = .amk(15', 'UIFont.amk(15, weight: .semibold',
                       "label.font = index == 0 ? .amk(16, weight: .bold"]:
            self.assertIn(needle, keyboard)
        self.assertIn('UIFontMetrics.default.scaledFont', (IOS / 'Shared' / 'KeyboardAppearance.swift').read_text(encoding='utf-8'))


if __name__ == '__main__':
    unittest.main()
