"""Handover entries are one well-named file each (docs/handover/README.md), so parallel branches never conflict."""
import pathlib, subprocess, sys, tempfile, unittest

ROOT = pathlib.Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / 'scripts'))
import handover  # noqa: E402


class HandoverEntries(unittest.TestCase):
    def test_existing_entries_are_well_formed(self):
        self.assertTrue(handover.entries(), 'docs/handover/entries/ has no entries')
        self.assertTrue(handover.check(), 'an entry has a bad name or title; see the output above')

    def test_new_entry_round_trip(self):
        original = handover.ENTRIES
        with tempfile.TemporaryDirectory() as folder:
            handover.ENTRIES = pathlib.Path(folder)
            try:
                handover.new('Ünïcode rc99: built & delivered!')
                files = handover.entries()
                self.assertEqual(len(files), 1)
                self.assertRegex(files[0].name, r'^\d{4}-\d{2}-\d{2}-\d{4}-unicode-rc99-built-delivered\.md$')
                self.assertTrue(handover.title_of(files[0]).startswith('Ünïcode rc99: built & delivered!'))
                # A new entry must name its feature map (agent eval 12 Dec 2026, R1); the template placeholder fails.
                if files[0].name[:10] >= handover.MAP_FROM:
                    self.assertFalse(handover.check())
                text = files[0].read_text(encoding='utf-8')
                files[0].write_text(handover.MAP_LINE.sub('- **Feature map:** languages.md', text), encoding='utf-8')
                self.assertTrue(handover.check())
                files[0].write_text(handover.MAP_LINE.sub('- **Feature map:** none: docs-only change', text), encoding='utf-8')
                self.assertTrue(handover.check())
                files[0].write_text(handover.MAP_LINE.sub('- **Feature map:** made-up-map.md', text), encoding='utf-8')
                self.assertEqual(handover.check(), files[0].name[:10] < handover.MAP_FROM)
                files[0].write_text(handover.MAP_LINE.sub('- **Feature map:** languages.md', text), encoding='utf-8')
                (handover.ENTRIES / 'bad name.md').write_text('no title', encoding='utf-8')
                self.assertFalse(handover.check())
            finally:
                handover.ENTRIES = original

    def test_cli_lists(self):
        out = subprocess.run([sys.executable, '-I', str(ROOT / 'scripts' / 'handover.py'), 'list', '3'],
                             capture_output=True, text=True, encoding='utf-8')
        self.assertEqual(out.returncode, 0, out.stderr)
        self.assertIn('docs/handover/entries/', out.stdout)


if __name__ == '__main__':
    unittest.main()
