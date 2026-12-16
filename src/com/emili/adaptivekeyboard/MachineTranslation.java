package com.emili.adaptivekeyboard;

/**
 * Machine translations of a single word (owner, 3 Dec 2026: "semmenyit like it's a word that exists in the other
 * languages"). On-device (ML Kit) and cloud translation return a word they don't know unchanged; that echo is not
 * a translation. A result counts only when it differs from what was asked, ignoring case, accents, spaces and
 * punctuation (LanguageEngine.searchKey). Otherwise the chip shows "—" with the usual long-press report.
 * Pure; ios/Shared/KeyboardTranslation.swift (MachineTranslation) mirrors it.
 */
final class MachineTranslation {
    private MachineTranslation() {}
    /** The comparison key: letters only, folded (case and Latin and Greek accents dropped); else the trimmed text. */
    static String key(String text) {
        if (text == null) return "";
        String letters = LanguageEngine.searchKey(text);
        return letters.isEmpty() ? text.trim().toLowerCase(java.util.Locale.ROOT) : letters;
    }
    /** True when the result just repeats the word or the input it was asked to translate. */
    static boolean echo(String original, String input, String result) {
        String r = key(result);
        return r.isEmpty() || r.equals(key(original)) || r.equals(key(input));
    }
    /** The translation to show, or null when there is none (empty or an echo). */
    static String usable(String original, String input, String result) {
        return result == null || echo(original, input, result) ? null : result.trim();
    }
}
