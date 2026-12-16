"""Mechanical guardrails for AMK product requirements.

Run: python tests/guardrails_test.py

Each check enforces a requirement recorded in docs/agent-workflow/guardrails.md.
A failure means a reviewed requirement changed. Update the allow-list and the
guardrail record together only when the owner approves the change.
"""
import json
import os
import pathlib
import re
import subprocess
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]

# G1. Android permissions. Adding one is a privacy and store-disclosure change.
EXPECTED_PERMISSIONS = {
    'android.permission.VIBRATE',
    'android.permission.INTERNET',  # pack downloads, ML Kit models, opt-in online features
    'android.permission.ACCESS_NETWORK_STATE',
}
# G1 also covers the merged manifests Gradle writes, where libraries can add permissions (owner, 25 Nov 2026).
MERGED_MANIFESTS = 'build/intermediates/merged_manifests/*/process*Manifest/AndroidManifest.xml'
MERGED_MAIN_MANIFESTS = 'build/intermediates/merged_manifest/*/process*MainManifest/AndroidManifest.xml'
USES_PERMISSION = re.compile(r'<uses-permission(?:-sdk-23)?\b[^>]*?android:name="([^"]+)"', re.S)
DECLARED_PERMISSION = re.compile(r'<permission\b(?=[^>]*?android:name="([^"]+)")(?=[^>]*?android:protectionLevel="([^"]+)")', re.S)
APP_PERMISSION = re.compile(r'^com\.emili\.adaptivekeyboard(?:\.preview)?\.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION$')
# Store flavor only (owner, 25 Nov 2026): Play Billing declares this normal-level permission for in-app purchases.
# The preview flavor can never gain it. Declared in Play Data Safety and the store privacy notice.
STORE_MERGED_PERMISSIONS = {'com.android.vending.BILLING'}

# G2. Code that opens network connections. Every file here was reviewed for what it
# sends. Typed text may leave the device only through an approved opt-in path
# (decision D1 in AMK-coordination-phase1.md).
NETWORK_CALL_SITES = {
    'src/com/emili/adaptivekeyboard/LanguagePacks.java': 'language pack download (no typed text)',
    'src/com/emili/adaptivekeyboard/PackDownload.java': 'language pack download (no typed text)',
    'src/com/emili/adaptivekeyboard/OnlineWordNotes.java': 'Kaikki word notes for an opened word; Online word notes opt-in, field-checked (D1)',
    'ios/Shared/LanguagePacks.swift': 'language pack download (no typed text)',
    'ios/Shared/OnlineWordNotes.swift': 'Kaikki word notes for an opened word; Online word notes opt-in, field-checked (D1)',
    'ios/Shared/KeyboardTranslation.swift': 'opt-in phrase translation gateway (Full Access + consent, field-checked)',
    # Owner approved 25 Nov 2026 (D1: only explicitly requested text leaves the device).
    'src/com/emili/adaptivekeyboard/CloudTranslation.java': 'opt-in Android phrase translation gateway: only the phrase the user asked to translate, with cloud translation switched on; never from password, incognito, URL or email fields (TypingPolicy.cloudAllowed)',
    # Owner approved 12 Dec 2026 ("Yes, approve it"): the Update AMK check sends no typed text.
    'ios/Shared/AppStoreUpdate.swift': 'App Store version lookup for Update AMK: bundle ID and storefront country only, from the app (never the keyboard), never in TestFlight installs; no typed text',
}
ANDROID_NETWORK = re.compile(r'HttpURLConnection|openConnection\(|new URL\(|URLConnection|OkHttp|new Socket\(')
IOS_NETWORK = re.compile(r'URLSession|URLRequest|NWConnection|dataTask')

# G2b. Every endpoint a client contacts, per file, and every gateway route. G2 is file-level, so a new
# purpose inside an allowed file (for example a new gateway path) would otherwise go unnoticed.
# Owner approved the per-endpoint check on 25 Nov 2026 (egress decision memo, section 4).
NETWORK_ENDPOINTS = {
    ('src/com/emili/adaptivekeyboard/LanguagePacks.java', 'github.com'): 'language pack release download',
    ('src/com/emili/adaptivekeyboard/LanguagePacks.java', 'api.github.com'): 'language pack release asset fallback',
    ('src/com/emili/adaptivekeyboard/OnlineWordNotes.java', 'kaikki.org'): 'E3 Kaikki word notes (opt-in)',
    ('ios/Shared/LanguagePacks.swift', 'github.com'): 'language pack release download',
    ('ios/Shared/OnlineWordNotes.swift', 'kaikki.org'): 'E3 Kaikki word notes (opt-in)',
    ('ios/Shared/KeyboardTranslation.swift', 'translate'): 'E1/E2 opt-in phrase and dictionary-note translation',
    ('ios/Shared/KeyboardTranslation.swift', 'trial'): 'Apple-download trial code (store-signed id, no text)',
    # Owner approved 12 Dec 2026: Apple's public lookup for the App Store version (bundle ID and country, no text).
    ('ios/Shared/AppStoreUpdate.swift', 'itunes.apple.com'): 'App Store version lookup for Update AMK (no typed text)',
    # AMK Plus sessions and Android cloud translation, owner approved 25 Nov 2026 (D1). Sessions carry store
    # proofs (Apple-signed JWS, Play Integrity verdict, purchase token) or a refresh credential, never typed text.
    # The owner confirmed the two iOS session entries separately on 25 Nov 2026.
    ('ios/Shared/KeyboardTranslation.swift', 'session'): 'AMK Plus session: Apple-signed download and transaction (no text)',
    ('ios/Shared/KeyboardTranslation.swift', 'session/refresh'): 'AMK Plus session refresh credential (no text)',
    ('src/com/emili/adaptivekeyboard/CloudTranslation.java', 'translate'): 'E1 opt-in phrase translation the user asked for (D1)',
    ('src/com/emili/adaptivekeyboard/CloudTranslation.java', 'session'): 'AMK Plus session: install id, Play Integrity verdict, purchase token (no text)',
    ('src/com/emili/adaptivekeyboard/CloudTranslation.java', 'session/challenge'): 'Play Integrity challenge (no text)',
    ('src/com/emili/adaptivekeyboard/CloudTranslation.java', 'session/refresh'): 'AMK Plus session refresh credential (no text)',
}
# Gateway routes (server.mjs). The store webhooks run as separate services (webhooks.mjs) that receive only
# Apple/Google purchase notifications. Owner approved the AMK Plus routes on 25 Nov 2026.
GATEWAY_ROUTES = {
    '/translate', '/trial',
    '/session', '/session/challenge', '/session/refresh',   # store proofs in, short-lived token out; no text
    '/offers/apple',                                         # signs a promotional offer for a lapsed subscriber; no text
    '/family/status', '/family/invite', '/family/join',     # AMK Plus Family seats and invite codes; no text
    '/family/leave', '/family/remove', '/family/invites/cancel',
}
ENDPOINT_PATTERNS = (
    re.compile(r'"https://([a-z0-9][a-z0-9.-]*)'),                               # literal hosts
    re.compile(r'(?:getHost\(\)\.equals\(|\.host == )"([a-z0-9][a-z0-9.-]*)"'),  # host checks on catalog URLs
    re.compile(r'post\("/?([a-z/]+)"'),                                          # gateway helpers: Java post("/x"), Swift post("x")
    re.compile(r'appendingPathComponent\("([a-z/]+)"\)'),                        # iOS gateway paths
    re.compile(r'"https://" \+ host \+ "/([a-z/]+)"'),                           # iOS gateway base path
)
GATEWAY_ROUTE = re.compile(r"(?:req\.url [!=]== |routes\.add\(|new Set\(\[)'(/[a-z/]+)'")

# G3. Signing material and credentials never enter Git.
SECRET_SUFFIXES = ('.p8', '.jks', '.keystore', '.p12', '.mobileprovision', '.pem', '.pwd')
REQUIRED_IGNORES = ('*.p8', '*.jks', '*.keystore', '*.p12', '*.mobileprovision', '*.pem', '*.pwd')

PACK_URL = re.compile(r'^https://github\.com/emilliga/amk-language-packs/releases/download/')
PACK_FALLBACK = re.compile(r'^https://api\.github\.com/repos/emilliga/amk-language-packs/releases/assets/\d+$')


# G8. The iOS keyboard extension never presents a view controller (alerts, share sheets).
KEYBOARD_PRESENTERS = re.compile(
    r'UIAlertController|UIActivityViewController|UIDocumentPickerViewController|'
    r'\bpresent\(|showDetailViewController|UIApplication\.shared')


def keyboard_target_sources():
    """Swift files compiled into AMKKeyboard, read from the generated Xcode project."""
    project = (ROOT / 'ios/AMK.xcodeproj/project.pbxproj').read_text(encoding='utf-8')
    objects = dict(re.findall(r'^(\w{24}) = \{(.*)\};?$', project, re.M))
    target = next(body for body in objects.values()
                  if 'isa = PBXNativeTarget' in body and 'name = AMKKeyboard;' in body)
    phases = re.search(r'buildPhases = \(([^)]*)\)', target)[1].split(',')
    sources = next(objects[p] for p in phases if 'isa = PBXSourcesBuildPhase' in objects[p])
    paths = set()
    for build in re.search(r'files = \(([^)]*)\)', sources)[1].split(','):
        ref = re.search(r'fileRef = (\w+)', objects[build])[1]
        paths.add(re.search(r'path = "([^"]+)"', objects[ref])[1])
    return paths


def extension_lines(text):
    """Lines the keyboard compiles: drops `#if !AMK_KEYBOARD_EXTENSION` bodies and the
    `#else` branch of `#if AMK_KEYBOARD_EXTENSION`. Other #if blocks count in full."""
    # One entry per open #if: True while the keyboard skips the current branch,
    # False while it compiles it, None for conditions unrelated to the keyboard.
    stack = []
    for number, line in enumerate(text.splitlines(), 1):
        directive = line.strip().replace(' ', '')
        if directive.startswith('#if'):
            stack.append(directive.startswith('#if!AMK_KEYBOARD_EXTENSION')
                         if 'AMK_KEYBOARD_EXTENSION' in directive else None)
        elif directive.startswith('#else') and stack and stack[-1] is not None:
            stack[-1] = not stack[-1]
        elif directive.startswith('#endif') and stack:
            stack.pop()
        elif not directive.startswith('#') and True not in stack:
            yield number, line


def tracked_files():
    out = subprocess.run(['git', 'ls-files'], cwd=ROOT, capture_output=True, text=True, check=True)
    return out.stdout.splitlines()


class Guardrails(unittest.TestCase):
    def test_g1_android_permissions_are_reviewed(self):
        found = set()
        for manifest in [ROOT / 'AndroidManifest.xml', *sorted((ROOT / 'android').glob('*/AndroidManifest.xml'))]:
            found |= set(re.findall(r'uses-permission[^>]*android:name="([^"]+)"', manifest.read_text(encoding='utf-8')))
        self.assertEqual(found, EXPECTED_PERMISSIONS,
                         'Android permissions changed. Record the decision in docs/agent-workflow/guardrails.md, '
                         'update the privacy notice and Play Data Safety, then update EXPECTED_PERMISSIONS.')

    def test_g1_merged_manifests_add_no_permissions(self):
        """Libraries can add permissions during the manifest merge, which the source manifests never show.

        Checks every merged manifest Gradle has produced. Run a manifest task first, for example
        `gradlew --offline processPreviewReleaseManifest processStoreReleaseManifest`. Set
        AMK_REQUIRE_MERGED_MANIFEST=1 to fail when none exist (release checks).
        """
        manifests = sorted({*ROOT.glob(MERGED_MANIFESTS), *ROOT.glob(MERGED_MAIN_MANIFESTS)})
        if not manifests:
            if os.environ.get('AMK_REQUIRE_MERGED_MANIFEST') == '1':
                self.fail('No merged manifest found. Run a process*Manifest Gradle task first.')
            self.skipTest('No merged manifest yet; run a process*Manifest Gradle task to check library permissions')
        for manifest in manifests:
            text = manifest.read_text(encoding='utf-8')
            with self.subTest(manifest=manifest.relative_to(ROOT).as_posix()):
                used = set(USES_PERMISSION.findall(text))
                # App-private signature permissions AndroidX declares under AMK's own package are not grants.
                own = {name for name, level in DECLARED_PERMISSION.findall(text)
                       if level == 'signature' and APP_PERMISSION.match(name)}
                # The variant is the folder after merged_manifest(s), for example storeRelease or previewDebug.
                variant = manifest.relative_to(ROOT).parts[3]
                store = STORE_MERGED_PERMISSIONS if variant.startswith('store') else set()
                unreviewed = sorted(used - EXPECTED_PERMISSIONS - own - store)
                self.assertFalse(unreviewed,
                                 f'A library added permissions in the merge: {unreviewed}. Remove them with '
                                 'tools:node="remove" or get owner review (G1), then update EXPECTED_PERMISSIONS.')

    def test_g2_network_call_sites_are_reviewed(self):
        found = set()
        for path in (ROOT / 'src').rglob('*.java'):
            if ANDROID_NETWORK.search(path.read_text(encoding='utf-8', errors='ignore')):
                found.add(path.relative_to(ROOT).as_posix())
        for path in (ROOT / 'android').rglob('*.java'):
            if ANDROID_NETWORK.search(path.read_text(encoding='utf-8', errors='ignore')):
                found.add(path.relative_to(ROOT).as_posix())
        for path in (ROOT / 'ios').rglob('*.swift'):
            if 'Tests' in path.parts or 'UITests' in path.parts:
                continue
            if IOS_NETWORK.search(path.read_text(encoding='utf-8', errors='ignore')):
                found.add(path.relative_to(ROOT).as_posix())
        unreviewed = sorted(found - NETWORK_CALL_SITES.keys())
        self.assertFalse(unreviewed,
                         f'New network call sites: {unreviewed}. Document what each sends, confirm it follows the '
                         'approved egress decision (D1), never sends from password/incognito/email/URL fields, '
                         'then add it to NETWORK_CALL_SITES with a reason.')
        stale = sorted(NETWORK_CALL_SITES.keys() - found)
        self.assertFalse(stale, f'Allow-listed call sites no longer use the network; remove them: {stale}')

    def test_g2b_network_endpoints_are_reviewed(self):
        found = set()
        for path in NETWORK_CALL_SITES:
            text = (ROOT / path).read_text(encoding='utf-8', errors='ignore')
            found |= {(path, match.group(1)) for pattern in ENDPOINT_PATTERNS for match in pattern.finditer(text)}
        unreviewed = sorted(found - NETWORK_ENDPOINTS.keys())
        self.assertFalse(unreviewed,
                         f'New network endpoints: {unreviewed}. Document what each sends, confirm it follows decision '
                         'D1 (explicit request, opt-in, field-checked) and D2 (reviewed providers), then add it to '
                         'NETWORK_ENDPOINTS with a reason.')
        stale = sorted(NETWORK_ENDPOINTS.keys() - found)
        self.assertFalse(stale, f'Allow-listed endpoints are no longer contacted; remove them: {stale}')
        server = (ROOT / 'services' / 'phrase-translation' / 'server.mjs').read_text(encoding='utf-8')
        self.assertEqual(set(GATEWAY_ROUTE.findall(server)), GATEWAY_ROUTES,
                         'Gateway routes changed. Review what the new route receives, then update GATEWAY_ROUTES.')

    def test_g3_no_signing_material_tracked(self):
        tracked = [f for f in tracked_files() if f.lower().endswith(SECRET_SUFFIXES)]
        self.assertFalse(tracked, f'Signing material or credentials are tracked by Git: {tracked}')
        ignore = (ROOT / '.gitignore').read_text(encoding='utf-8').splitlines()
        missing = [p for p in REQUIRED_IGNORES if p not in ignore]
        self.assertFalse(missing, f'.gitignore no longer excludes: {missing}')

    def test_g4_language_packs_are_pinned(self):
        packs = json.loads((ROOT / 'assets' / 'language-packs.json').read_text(encoding='utf-8'))['packs']
        self.assertTrue(packs)
        for code, pack in packs.items():
            with self.subTest(pack=code):
                for key in ('database_sha256', 'compressed_sha256'):
                    self.assertRegex(pack[key], r'^[a-f0-9]{64}$')
                self.assertRegex(pack['url'], PACK_URL)
                self.assertRegex(pack['fallback_url'], PACK_FALLBACK)

    def test_g9_pack_downloads_never_lock_the_main_thread(self):
        """rc40 ANR (27 Nov 2026): the keyboard's main thread waited on the LanguagePacks class lock that a
        download held for minutes. Downloads use a private lock; nothing the main thread calls may take it."""
        source = (ROOT / 'src/com/emili/adaptivekeyboard/LanguagePacks.java').read_text(encoding='utf-8')
        self.assertNotRegex(source, r'static\s+synchronized', 'class-level locks are shared with main-thread callers')
        self.assertNotIn('synchronized(LanguagePacks.class)', source.replace(' ', ''))
        body = source.split('static void updateOutdated(')[1].split('executor.execute(')[0]
        self.assertNotIn('synchronized', body, 'updateOutdated runs on the keyboard main thread before its executor')
        ime = (ROOT / 'src/com/emili/adaptivekeyboard/AdaptiveIme.java').read_text(encoding='utf-8')
        start = ime.split('private void startSession(')[1].split('\n    }')[0] if 'private void startSession(' in ime else ''
        for blocking in ['LanguagePacks.download(', 'LanguagePacks.remove(', 'LanguagePacks.aggregate(']:
            self.assertNotIn(blocking, start, blocking + ' must not run in startSession on the main thread')

    def test_g10_slur_filter_matches_the_reviewed_list(self):
        """Owner, 1 Dec 2026: origins and meanings drop paragraphs naming a never_target word of
        docs/sensitive-terms.json. Both apps carry the list as a constant; it must equal the JSON's,
        and every origin and meaning path must run the filter."""
        reviewed = sorted(item['word'].lower() for item in json.loads((ROOT / 'docs/sensitive-terms.json').read_text(encoding='utf-8'))['never_target'])
        java = (ROOT / 'src/com/emili/adaptivekeyboard/SensitiveTerms.java').read_text(encoding='utf-8')
        swift = (ROOT / 'ios/Shared/SensitiveTerms.swift').read_text(encoding='utf-8')
        java_list = re.search(r'NEVER_TARGET=Collections\.unmodifiableList\(Arrays\.asList\(([^)]*)\)\)', java).group(1)
        swift_list = re.search(r'static let neverTarget = \[([^\]]*)\]', swift).group(1)
        self.assertEqual(sorted(re.findall(r'"([^"]+)"', java_list)), reviewed, 'Android list differs from docs/sensitive-terms.json')
        self.assertEqual(sorted(re.findall(r'"([^"]+)"', swift_list)), reviewed, 'iOS list differs from docs/sensitive-terms.json')
        uses = {
            'src/com/emili/adaptivekeyboard/AdaptiveIme.java': ['SensitiveTerms.clean(DetailText.etymology(e.text', 'SensitiveTerms.clean(UiText.origin('],
            'src/com/emili/adaptivekeyboard/MeaningText.java': ['SensitiveTerms.clean(label)'],
            'src/com/emili/adaptivekeyboard/OnlineWordNotes.java': ['SensitiveTerms.mentions(gloss)'],
            'ios/Keyboard/KeyboardViewController.swift': ['SensitiveTerms.clean(item.text)', 'notes.origins.map(SensitiveTerms.clean)'],
            'ios/Shared/MeaningText.swift': ['entry[language].map(SensitiveTerms.clean)'],
            'ios/Shared/DictionaryLocalization.swift': ['map(SensitiveTerms.clean)'],
            'ios/Shared/OnlineWordNotes.swift': ['SensitiveTerms.mentions(gloss)'],
            'ios/App/FavoritesController.swift': ['map(SensitiveTerms.clean)'],
        }
        for path, needles in uses.items():
            text = (ROOT / path).read_text(encoding='utf-8')
            for needle in needles:
                self.assertIn(needle, text, path + ' must filter before display')

    def test_g8_ios_keyboard_presents_no_view_controllers(self):
        # iOS 1.0.1 (46) crashed on every tap that reached a UIAlertController: UIKit aborts
        # an app extension that presents one (P6 item 5). Code the app needs goes inside
        # `#if !AMK_KEYBOARD_EXTENSION` or the `#else` of `#if AMK_KEYBOARD_EXTENSION`.
        sources = keyboard_target_sources()
        self.assertIn('Keyboard/KeyboardViewController.swift', sources)
        found = []
        for source in sorted(sources):
            for number, line in extension_lines((ROOT / 'ios' / source).read_text(encoding='utf-8')):
                if KEYBOARD_PRESENTERS.search(line.split('//')[0]):
                    found.append(f'ios/{source}:{number}: {line.strip()}')
        self.assertFalse(found, 'The keyboard extension must not present view controllers. Show the message '
                                'inline in the strip instead:\n' + '\n'.join(found))

    def test_g11_declared_ui_languages_match_the_translations(self):
        # The App Store's "Languages" line comes from CFBundleLocalizations. 1.0.3 declared 8 of
        # the 12 translated interface languages, so the store under-listed AMK (owner, 9 Dec 2026).
        # Every language list must name exactly the languages in ui-localizations.json.
        translated = set(json.loads((ROOT / 'assets/ui-localizations.json').read_text(encoding='utf-8')))
        lists = {
            'ios/Shared/DeviceText.swift': r'\[("en",[^\]]*)\]\.contains\(code\)',
            'src/com/emili/adaptivekeyboard/UiText.java': r'asList\(("en",[^)]*)\)\.contains\(code\)',
            'scripts/generate-ios-project.py': r"'CFBundleLocalizations':\[([^\]]*)\]",
        }
        for path, pattern in lists.items():
            match = re.search(pattern, (ROOT / path).read_text(encoding='utf-8'))
            self.assertTrue(match, path + ': language list not found')
            self.assertEqual(set(re.findall(r'["\']([a-z]{2})["\']', match.group(1))), translated, path)
        for path in ('ios/App/Info.plist', 'ios/Keyboard/Info.plist'):
            text = (ROOT / path).read_text(encoding='utf-8')
            block = re.search(r'<key>CFBundleLocalizations</key>\s*<array>(.*?)</array>', text, re.S)
            self.assertTrue(block, path + ': CFBundleLocalizations missing')
            self.assertEqual(set(re.findall(r'<string>([^<]+)</string>', block.group(1))), translated, path)


if __name__ == '__main__':
    unittest.main(verbosity=2)
