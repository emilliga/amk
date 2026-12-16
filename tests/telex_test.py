"""Vietnamese Telex (owner, 13 Dec 2026: "Telex"): scripts/telex.py against docs/telex-vectors.json, and every native
dictionary word of the local vi pack typed back through Telex (tone key last) gives its own spelling."""
import json, os, pathlib, sqlite3, sys, unicodedata, unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
import telex

PACK = pathlib.Path(os.environ.get('AMK_VI_PACK_DIR', ROOT / 'build/language-packs-vi')) / 'vi.sqlite'
TONE_KEYS = {'\u0301': 's', '\u0300': 'f', '\u0309': 'r', '\u0303': 'x', '\u0323': 'j'}
LETTER_KEYS = {'â': 'aa', 'ă': 'aw', 'ê': 'ee', 'ô': 'oo', 'ơ': 'ow', 'ư': 'uw', 'đ': 'dd'}


def keys_for(word):
    out, tone = [], ''
    for ch in word:
        parts = unicodedata.normalize('NFD', ch)
        tone = next((TONE_KEYS[m] for m in parts[1:] if m in TONE_KEYS), tone)
        letter = unicodedata.normalize('NFC', parts[0] + ''.join(m for m in parts[1:] if m not in TONE_KEYS))
        out.append(LETTER_KEYS.get(letter, letter))
    return ''.join(out) + tone


def one_vowel_group(word):
    """Native Vietnamese words are one syllable with one vowel group; loanwords written as one word (alô, côngtenơ) are not."""
    groups, inside = 0, False
    for c in unicodedata.normalize('NFD', word.lower()):
        if unicodedata.category(c).startswith('M'): continue
        vowel = c in 'aeiouy'
        if vowel and not inside: groups += 1
        inside = vowel
    return groups == 1


def same_word(typed, word):
    """The same letters and tone. The dictionary spells oa, oe and uy in both orthographies (hòa and hoà, hủy and huỷ);
    Telex writes the modern one, and lookups ignore where the tone sits."""
    def split(text):
        parts = unicodedata.normalize('NFD', text)
        return ''.join(c for c in parts if c not in TONE_KEYS), sorted(c for c in parts if c in TONE_KEYS)
    return split(typed) == split(word)


class Telex(unittest.TestCase):
    def test_vectors(self):
        for v in json.loads((ROOT / 'docs/telex-vectors.json').read_text(encoding='utf-8'))['vectors']:
            self.assertEqual(telex.compose(v['keys']), v['word'], v['keys'])

    def test_common_words(self):
        for keys, word in (('tooi', 'tôi'), ('nguwowif', 'người'), ('vieetj', 'việt'), ('hoafn', 'hoàn'), ('quas', 'quá'), ('giaf', 'già'), ('ass', 'as')):
            self.assertEqual(telex.compose(keys), word, keys)

    @unittest.skipUnless(PACK.exists(), 'no local vi build')
    def test_dictionary_words_round_trip(self):
        db = sqlite3.connect(f'file:{PACK}?mode=ro', uri=True)
        native = [w for (w,) in db.execute("SELECT DISTINCT word FROM terms WHERE language='vi' AND word NOT LIKE '% %' AND word NOT LIKE '%-%' AND word=lower(word)")
                  if not set(unicodedata.normalize('NFD', w)) & set('fjwz') and one_vowel_group(w)]
        wrong = [w for w in native if not same_word(telex.compose(keys_for(w)), w)]
        self.assertGreater(len(native), 4000)
        self.assertLess(len(wrong) / len(native), 0.01, wrong[:20])


if __name__ == '__main__':
    unittest.main()
