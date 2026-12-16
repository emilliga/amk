"""Every iOS target compiles the Shared files its own sources use.

Codemagic builds 81-83 (3 Dec 2026) failed one by one on missing files: KeyboardAppearance in the unit
tests, then ChineseInput, OwlButton, LanguageDetector, Disclosure and HanText in the app. This check
finds the whole set on Windows, before a Mac build: for each target in scripts/generate-ios-project.py,
any type declared in ios/Shared that a member file mentions must come from a member file.
"""
import pathlib, re, unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
IOS = ROOT / 'ios'
GENERATOR = (ROOT / 'scripts' / 'generate-ios-project.py').read_text(encoding='utf-8')
# Top-level types only: nested names such as Plan or Context are not visible on their own.
DECLARATION = re.compile(r'^(?:public |final |private |fileprivate |@MainActor )*(?:class|struct|enum|protocol)\s+(\w+)', re.M)


def listed(pattern):
    match = re.search(pattern, GENERATOR)
    return [item.strip().strip("'") for item in match.group(1).split(',') if item.strip()]


def code(path):
    text = (IOS / path).read_text(encoding='utf-8')
    return re.sub(r'//.*', '', re.sub(r'/\*.*?\*/', '', text, flags=re.S))


def targets():
    shared = listed(r"shared=\[(.*?)\]\n")
    return {
        'AMK': listed(r"app=\[reference\(p,'sourcecode.swift'\) for p in \[(.*?)\]\]"),
        'AMKKeyboard': ['Keyboard/KeyboardViewController.swift', 'Keyboard/EmojiPicker.swift', 'Shared/KeyboardSettingsController.swift'] + shared,
        'AMKCoreTests': listed(r"tests=\[reference\(p,'sourcecode.swift'\) for p in \[(.*?)\]\]"),
    }


def declarations():
    found = {}
    for path in (IOS / 'Shared').glob('*.swift'):
        for name in DECLARATION.findall(path.read_text(encoding='utf-8')):
            found.setdefault(name, set()).add('Shared/' + path.name)
    return found


class IosTargetSourcesTest(unittest.TestCase):
    def test_each_target_has_the_shared_files_it_uses(self):
        types = declarations()
        for target, files in targets().items():
            members = set(files)
            missing = {}
            for path in files:
                text = code(path)
                for name, sources in types.items():
                    if not sources & members and re.search(r'\b' + name + r'\b', text):
                        missing.setdefault(sorted(sources)[0], []).append(path)
            self.assertEqual(missing, {}, f'{target} uses Shared types from files it does not compile')

    def test_listed_files_exist(self):
        for target, files in targets().items():
            for path in files:
                self.assertTrue((IOS / path).exists(), f'{target}: {path} is listed but missing')


if __name__ == '__main__':
    unittest.main()
