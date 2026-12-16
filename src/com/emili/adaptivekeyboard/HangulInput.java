package com.emili.adaptivekeyboard;

import java.util.HashMap;
import java.util.Map;

/**
 * Korean 2-beolsik typing (owner, 15 Dec 2026: "let's add the suggested languages"). Mirrors scripts/hangul_input.py and
 * HangulInput.swift, checked against docs/hangul-vectors.json.
 * Stateless, like Devanagari.compose: a key looks only at the character before the cursor. A consonant after an open
 * syllable becomes its final (가 + ㄱ → 각) or joins a final into a double one (갑 + ㅅ → 값); a vowel after a closed
 * syllable takes the final as the next syllable's first consonant (각 + ㅏ → 가가, 값 + ㅏ → 갑사); vowels join (고 + ㅏ → 과).
 */
final class HangulInput {
    private HangulInput() {}
    static final String[] ROWS = {"ㅂㅈㄷㄱㅅㅛㅕㅑㅐㅔ", "ㅁㄴㅇㄹㅎㅗㅓㅏㅣ", "ㅋㅌㅊㅍㅠㅜㅡ"};
    private static final String SHIFT_FROM = "ㅂㅈㄷㄱㅅㅐㅔ", SHIFT_TO = "ㅃㅉㄸㄲㅆㅒㅖ";
    private static final String INITIALS = "ㄱㄲㄴㄷㄸㄹㅁㅂㅃㅅㅆㅇㅈㅉㅊㅋㅌㅍㅎ";
    private static final String VOWELS = "ㅏㅐㅑㅒㅓㅔㅕㅖㅗㅘㅙㅚㅛㅜㅝㅞㅟㅠㅡㅢㅣ";
    private static final String FINALS = " ㄱㄲㄳㄴㄵㄶㄷㄹㄺㄻㄼㄽㄾㄿㅀㅁㅂㅄㅅㅆㅇㅈㅊㅋㅌㅍㅎ";
    private static final int BASE = 0xAC00, SYLLABLES = 11172;
    private static final Map<String, Character> VOWEL_PAIRS = new HashMap<>(), FINAL_PAIRS = new HashMap<>();
    private static final Map<Character, String> SPLIT = new HashMap<>();
    static {
        String[] vowels = {"ㅗㅏㅘ", "ㅗㅐㅙ", "ㅗㅣㅚ", "ㅜㅓㅝ", "ㅜㅔㅞ", "ㅜㅣㅟ", "ㅡㅣㅢ"};
        for (String v : vowels) VOWEL_PAIRS.put(v.substring(0, 2), v.charAt(2));
        String[] finals = {"ㄱㅅㄳ", "ㄴㅈㄵ", "ㄴㅎㄶ", "ㄹㄱㄺ", "ㄹㅁㄻ", "ㄹㅂㄼ", "ㄹㅅㄽ", "ㄹㅌㄾ", "ㄹㅍㄿ", "ㄹㅎㅀ", "ㅂㅅㅄ"};
        for (String f : finals) { FINAL_PAIRS.put(f.substring(0, 2), f.charAt(2)); SPLIT.put(f.charAt(2), f.substring(0, 2)); }
    }

    static boolean key(String value) {
        if (value == null || value.length() != 1) return false;
        for (String row : ROWS) if (row.contains(value)) return true;
        return SHIFT_TO.contains(value);
    }
    static String shifted(String value) {
        int at = value == null || value.length() != 1 ? -1 : SHIFT_FROM.indexOf(value);
        return at < 0 ? value : SHIFT_TO.substring(at, at + 1);
    }
    /** A lone compatibility jamo (ㄱ, ㅏ): a syllable still being typed, never a word to save (owner, 16 Dec 2026). */
    static boolean hasLoneJamo(String text) { return text != null && text.codePoints().anyMatch(cp -> cp >= 0x3131 && cp <= 0x318E); }
    static boolean hangul(int cp) { return cp >= BASE && cp < BASE + SYLLABLES || cp >= 0x3131 && cp <= 0x318E || cp >= 0x1100 && cp <= 0x11FF; }

    private static String syllable(char initial, char vowel, char fin) {
        return String.valueOf((char) (BASE + (INITIALS.indexOf(initial) * 21 + VOWELS.indexOf(vowel)) * 28 + FINALS.indexOf(fin)));
    }

    static Devanagari.Edit compose(String before, String value) {
        if (value == null || value.length() != 1) return new Devanagari.Edit(0, value == null ? "" : value);
        char key = value.charAt(0);
        if (before == null || before.isEmpty()) return new Devanagari.Edit(0, value);
        char last = before.charAt(before.length() - 1);
        boolean vowel = VOWELS.indexOf(key) >= 0;
        int code = last - BASE;
        if (code >= 0 && code < SYLLABLES) {
            char initial = INITIALS.charAt(code / 588), middle = VOWELS.charAt(code % 588 / 28), fin = FINALS.charAt(code % 28);
            if (vowel) {
                if (fin == ' ') {
                    Character joined = VOWEL_PAIRS.get("" + middle + key);
                    return joined == null ? new Devanagari.Edit(0, value) : new Devanagari.Edit(1, syllable(initial, joined, ' '));
                }
                String split = SPLIT.get(fin);
                if (split != null) return new Devanagari.Edit(1, syllable(initial, middle, split.charAt(0)) + syllable(split.charAt(1), key, ' '));
                if (INITIALS.indexOf(fin) >= 0) return new Devanagari.Edit(1, syllable(initial, middle, ' ') + syllable(fin, key, ' '));
                return new Devanagari.Edit(0, value);
            }
            if (fin == ' ') return FINALS.indexOf(key) > 0 ? new Devanagari.Edit(1, syllable(initial, middle, key)) : new Devanagari.Edit(0, value);
            Character joined = FINAL_PAIRS.get("" + fin + key);
            return joined == null ? new Devanagari.Edit(0, value) : new Devanagari.Edit(1, syllable(initial, middle, joined));
        }
        if (vowel && INITIALS.indexOf(last) >= 0) return new Devanagari.Edit(1, syllable(last, key, ' '));
        if (vowel && VOWELS.indexOf(last) >= 0) {
            Character joined = VOWEL_PAIRS.get("" + last + key);
            if (joined != null) return new Devanagari.Edit(1, String.valueOf(joined));
        }
        return new Devanagari.Edit(0, value);
    }

    /**
     * Backspace while a syllable is being typed: its last jamo goes (값 → 갑, 각 → 가, 과 → 고, 가 → ㄱ, ㅘ → ㅗ,
     * ㄱ → nothing). Null when the character before the cursor is not Hangul.
     */
    static Devanagari.Edit backspace(String before) {
        if (before == null || before.isEmpty()) return null;
        char last = before.charAt(before.length() - 1);
        int code = last - BASE;
        if (code >= 0 && code < SYLLABLES) {
            char initial = INITIALS.charAt(code / 588), middle = VOWELS.charAt(code % 588 / 28), fin = FINALS.charAt(code % 28);
            String split = SPLIT.get(fin);
            if (split != null) return new Devanagari.Edit(1, syllable(initial, middle, split.charAt(0)));
            if (fin != ' ') return new Devanagari.Edit(1, syllable(initial, middle, ' '));
            Character first = vowelStart(middle);
            return new Devanagari.Edit(1, first != null ? syllable(initial, first, ' ') : String.valueOf(initial));
        }
        Character first = vowelStart(last);
        if (first != null) return new Devanagari.Edit(1, String.valueOf(first));
        return INITIALS.indexOf(last) >= 0 || VOWELS.indexOf(last) >= 0 ? new Devanagari.Edit(1, "") : null;
    }

    private static Character vowelStart(char joined) {
        for (Map.Entry<String, Character> pair : VOWEL_PAIRS.entrySet()) if (pair.getValue() == joined) return pair.getKey().charAt(0);
        return null;
    }
}
