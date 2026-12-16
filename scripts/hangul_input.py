"""Korean 2-beolsik typing (owner, 15 Dec 2026: "let's add the suggested languages"): the reference for HangulInput.java
and HangulInput.swift, checked against docs/hangul-vectors.json by all three.

Stateless, like Devanagari.compose: each key looks only at the character before the cursor and returns how many
characters to delete and what to insert. A consonant after an open syllable becomes its final (가 + ㄱ → 각), or joins a
final into a double one (갑 + ㅅ → 값); a vowel after a closed syllable takes its final as the next syllable's first
consonant (각 + ㅏ → 가가, 값 + ㅏ → 갑사); vowels join (고 + ㅏ → 과). Backspace while a syllable is being typed removes its
last jamo (값 → 갑 → 가 → ㄱ); the keyboard deletes earlier syllables whole. Shift gives the tense consonants and ㅒ ㅖ.
"""
import json, pathlib, sys

ROWS = ['ㅂㅈㄷㄱㅅㅛㅕㅑㅐㅔ', 'ㅁㄴㅇㄹㅎㅗㅓㅏㅣ', 'ㅋㅌㅊㅍㅠㅜㅡ']
SHIFT = {'ㅂ': 'ㅃ', 'ㅈ': 'ㅉ', 'ㄷ': 'ㄸ', 'ㄱ': 'ㄲ', 'ㅅ': 'ㅆ', 'ㅐ': 'ㅒ', 'ㅔ': 'ㅖ'}
INITIALS = 'ㄱㄲㄴㄷㄸㄹㅁㅂㅃㅅㅆㅇㅈㅉㅊㅋㅌㅍㅎ'
VOWELS = 'ㅏㅐㅑㅒㅓㅔㅕㅖㅗㅘㅙㅚㅛㅜㅝㅞㅟㅠㅡㅢㅣ'
FINALS = ' ㄱㄲㄳㄴㄵㄶㄷㄹㄺㄻㄼㄽㄾㄿㅀㅁㅂㅄㅅㅆㅇㅈㅊㅋㅌㅍㅎ'  # index 0: no final
VOWEL_PAIRS = {'ㅗㅏ': 'ㅘ', 'ㅗㅐ': 'ㅙ', 'ㅗㅣ': 'ㅚ', 'ㅜㅓ': 'ㅝ', 'ㅜㅔ': 'ㅞ', 'ㅜㅣ': 'ㅟ', 'ㅡㅣ': 'ㅢ'}
FINAL_PAIRS = {'ㄱㅅ': 'ㄳ', 'ㄴㅈ': 'ㄵ', 'ㄴㅎ': 'ㄶ', 'ㄹㄱ': 'ㄺ', 'ㄹㅁ': 'ㄻ', 'ㄹㅂ': 'ㄼ', 'ㄹㅅ': 'ㄽ', 'ㄹㅌ': 'ㄾ',
               'ㄹㅍ': 'ㄿ', 'ㄹㅎ': 'ㅀ', 'ㅂㅅ': 'ㅄ'}
SPLIT = {v: k for k, v in FINAL_PAIRS.items()}
BASE, SYLLABLES = 0xAC00, 11172


def key(value): return any(value in row for row in ROWS) or value in SHIFT.values()
def shifted(value): return SHIFT.get(value, value)


def syllable(initial, vowel, final=' '):
    return chr(BASE + (INITIALS.index(initial) * 21 + VOWELS.index(vowel)) * 28 + FINALS.index(final))


def parts(char):
    """(initial, vowel, final) of a precomposed syllable (final ' ' when open), or None."""
    code = ord(char) - BASE if char else -1
    if not 0 <= code < SYLLABLES: return None
    return INITIALS[code // 588], VOWELS[code % 588 // 28], FINALS[code % 28]


def compose(before, value):
    """(delete, text) for typing the jamo `value` after `before`."""
    last = before[-1:] if before else ''
    vowel = value in VOWELS
    found = parts(last)
    if found:
        initial, middle, final = found
        if vowel:
            if final == ' ':
                joined = VOWEL_PAIRS.get(middle + value)
                return (1, syllable(initial, joined)) if joined else (0, value)
            if final in SPLIT:  # 값 + ㅏ → 갑사
                keep, move = SPLIT[final]
                return 1, syllable(initial, middle, keep) + syllable(move, value)
            if final in INITIALS:  # 각 + ㅏ → 가가
                return 1, syllable(initial, middle) + syllable(final, value)
            return 0, value
        if final == ' ':
            return (1, syllable(initial, middle, value)) if value in FINALS.strip() else (0, value)
        joined = FINAL_PAIRS.get(final + value)
        return (1, syllable(initial, middle, joined)) if joined else (0, value)
    if not last: return 0, value
    if vowel and last in INITIALS: return 1, syllable(last, value)  # ㄱ + ㅏ → 가
    if vowel and last in VOWELS and last + value in VOWEL_PAIRS: return 1, VOWEL_PAIRS[last + value]
    return 0, value


VOWEL_SPLIT = {v: k[0] for k, v in VOWEL_PAIRS.items()}


def backspace(before):
    """(delete, text) for backspace while a syllable is being typed: its last jamo goes (값 → 갑, 각 → 가, 과 → 고,
    가 → ㄱ, ㅘ → ㅗ, ㄱ → nothing). None when the character before the cursor is not Hangul."""
    last = before[-1:] if before else ''
    found = parts(last)
    if found:
        initial, middle, final = found
        if final in SPLIT: return 1, syllable(initial, middle, SPLIT[final][0])
        if final != ' ': return 1, syllable(initial, middle)
        if middle in VOWEL_SPLIT: return 1, syllable(initial, VOWEL_SPLIT[middle])
        return 1, initial
    if last in VOWEL_SPLIT: return 1, VOWEL_SPLIT[last]
    if last and (last in INITIALS or last in VOWELS): return 1, ''
    return None


def type_keys(keys, text=''):
    for value in keys:
        delete, insert = compose(text, value)
        text = text[:len(text) - delete] + insert
    return text


VECTORS = [
    ('ㅎㅏㄴㄱㅡㄹ', '한글'), ('ㄱㅏ', '가'), ('ㄱㅏㄱ', '각'), ('ㄱㅏㄱㅏ', '가가'), ('ㄱㅏㅂㅅ', '값'), ('ㄱㅏㅂㅅㅏ', '갑사'),
    ('ㄱㅗㅏ', '과'), ('ㅇㅜㅓㄴ', '원'), ('ㅇㅡㅣ', '의'), ('ㅅㅏㄹㅏㅇ', '사랑'), ('ㅎㅏㄱㄱㅛ', '학교'),
    ('ㄱㅏㅁㅅㅏㅎㅏㅂㄴㅣㄷㅏ', '감사합니다'), ('ㅇㅏㄴㄴㅕㅇ', '안녕'), ('ㄷㅏㄹㄱ', '닭'), ('ㄷㅏㄹㄱㅇㅣ', '닭이'),
    ('ㅇㅣㅆㅇㅓ', '있어'), ('ㅃㅏㅇ', '빵'), ('ㄱㄱ', 'ㄱㄱ'), ('ㅏ', 'ㅏ'), ('ㅗㅏ', 'ㅘ'), ('ㄱㅏㄸ', '가ㄸ'),
    ('ㅁㅜㄹ', '물'), ('ㅈㅣㅂ', '집'), ('ㄴㅐㄱㅏ', '내가'), ('ㅇㅓㅂㅅㅇㅓ', '없어'), ('ㅇㅏㄴㅈ', '앉'), ('ㅇㅏㄴㅈㅇㅏ', '앉아'),
    ('ㅇㅏㄶ', '않'), ('ㄱㅗㅐ', '괘'), ('ㅇㅜㅔ', '웨'), ('ㅇㅜㅣ', '위'), ('ㅊㅏㅈㄱ', '찾ㄱ'),
]


def vector_rows():
    out = [{'keys': keys, 'text': type_keys(keys)} for keys, _expected in VECTORS]
    for (keys, expected), row in zip(VECTORS, out):
        assert row['text'] == expected, (keys, row['text'], expected)
    out += [{'before': b, 'key': k, 'delete': d, 'insert': i} for b, k in (('한', 'ㄱ'), ('한', 'ㅏ'), ('hello', 'ㅏ'), ('', 'ㄱ'), ('각', 'ㅅ'), ('값', 'ㅅ'))
            for d, i in [compose(b, k)]]
    deletes = [('값', '갑'), ('닭', '달'), ('각', '가'), ('과', '고'), ('의', '으'), ('가', 'ㄱ'), ('ㅘ', 'ㅗ'), ('ㄱ', ''), ('ㅏ', ''),
               ('한글', '그'), ('빵', '빠')]
    for before, expected in deletes:
        assert backspace(before) == (1, expected), (before, backspace(before), expected)
        out.append({'backspace': before, 'delete': 1, 'insert': expected})
    assert backspace('a') is None and backspace('') is None
    return out


if __name__ == '__main__':
    target = pathlib.Path(__file__).resolve().parents[1] / 'docs/hangul-vectors.json'
    content = json.dumps({'description': 'Korean 2-beolsik typing (scripts/hangul_input.py), shared by HangulInput.java and HangulInput.swift.',
                          'rows': ROWS, 'shift': SHIFT, 'vectors': vector_rows()}, ensure_ascii=False, indent=1) + '\n'
    if '--check' in sys.argv:
        assert target.read_text(encoding='utf-8') == content, 'docs/hangul-vectors.json is stale: run scripts/hangul_input.py'
    else:
        target.write_text(content, encoding='utf-8', newline='\n')
    print(len(json.loads(content)['vectors']), 'vectors')
