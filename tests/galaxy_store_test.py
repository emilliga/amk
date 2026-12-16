"""Galaxy Store build (owner, 15 Dec 2026: "let's publish in galaxy store"): the "galaxy" flavor ships no Google Play
libraries (Billing, Integrity, In-App Updates, In-App Review); its StoreServices keeps AMK Plus and cloud translation off;
the signing script never takes a password on the command line."""
import pathlib, re, unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
GRADLE = (ROOT / 'build.gradle').read_text(encoding='utf-8')
STUB = (ROOT / 'android/galaxy/java/com/emili/adaptivekeyboard/StoreServices.java').read_text(encoding='utf-8')
SCRIPT = (ROOT / 'scripts/galaxy-apk-from-credential.ps1').read_text(encoding='utf-8')


class GalaxyStore(unittest.TestCase):
    def test_flavor_has_no_play_libraries(self):
        self.assertIn("galaxy { dimension 'distribution' }", GRADLE)
        self.assertIn("galaxy { java.srcDirs += ['android/galaxy/java'] }", GRADLE)
        play = re.findall(r"^\s*(\w*)[Ii]mplementation '(com\.android\.billingclient|com\.google\.android\.play)[^']*'", GRADLE, re.M)
        self.assertTrue(play and all(config == 'store' for config, _lib in play), play)

    def test_store_services_are_off(self):
        self.assertIn('static boolean supported(){return false;}', STUB)
        self.assertIn('static boolean updateAvailable(Context c){return false;}', STUB)
        self.assertNotIn('billingclient', STUB)

    def test_signing_reads_the_password_from_credential_manager(self):
        self.assertIn("'AMK/upload.pwd'", SCRIPT); self.assertIn("'amk-upload'", SCRIPT)
        self.assertIn('--ks-pass env:AMK_GALAXY_PASSWORD', SCRIPT)
        self.assertIn('Remove-Item Env:AMK_GALAXY_PASSWORD', SCRIPT)
        self.assertNotRegex(SCRIPT, r'--ks-pass pass:')


if __name__ == '__main__':
    unittest.main()
