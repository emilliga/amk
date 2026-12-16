package com.emili.adaptivekeyboard;

import java.util.*;
import java.util.function.Predicate;

/**
 * Chinese text has no spaces, so the word-by-word rules elsewhere saw a whole Hanzi sentence as one unknown
 * word (owner, 1 Dec 2026: "Phrase translation from chinese to other languages is not working", "Chinese words
 * and phrases don't always have a translation"). Pure; mirrored in ios/Shared/HanText.swift.
 */
public final class HanText {
    /** The longest Chinese word looked up from the end of a Hanzi run. */
    static final int LONGEST = 6;
    private HanText() {}

    static boolean han(int cp) { return Character.UnicodeScript.of(cp) == Character.UnicodeScript.HAN; }
    static boolean hasHan(String text) { return text != null && text.codePoints().anyMatch(HanText::han); }
    static boolean hasKana(String text) {
        return text != null && text.codePoints().anyMatch(cp -> { Character.UnicodeScript s = Character.UnicodeScript.of(cp); return s == Character.UnicodeScript.HIRAGANA || s == Character.UnicodeScript.KATAKANA; });
    }

    /**
     * The language of text with Hanzi: Japanese when it has kana and Japanese is on; otherwise the Chinese
     * script whose pack knows the characters the other doesn't (这/這), else the first Chinese language on.
     * Null when no Hanzi, or no Chinese or Japanese language is on.
     */
    static String language(String text, Collection<String> enabled, LanguageDetector.Ranks ranks) {
        if (!hasHan(text) || enabled == null) return null;
        String japanese = null; List<String> chinese = new ArrayList<>();
        for (String code : enabled) { if (code.startsWith("zh")) chinese.add(code); else if (code.startsWith("ja") && japanese == null) japanese = code; }
        if (japanese != null && (hasKana(text) || chinese.isEmpty())) return japanese;
        if (chinese.isEmpty()) return null;
        if (chinese.size() == 1 || !chinese.contains("zh-Hans") || !chinese.contains("zh-Hant")) return chinese.get(0);
        int simplified = 0, traditional = 0;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i); i += Character.charCount(cp);
            if (!han(cp)) continue;
            String c = new String(Character.toChars(cp));
            boolean s = ranks.rank("zh-Hans", c) >= 0, t = ranks.rank("zh-Hant", c) >= 0;
            if (s && !t) simplified++; else if (t && !s) traditional++;
        }
        return traditional > simplified ? "zh-Hant" : simplified > traditional ? "zh-Hans" : chinese.get(0);
    }

    /**
     * The word at the end of {@code text} when it ends in Hanzi (or Thai, through {@link ThaiText}): the longest known run of up to
     * {@link #LONGEST} characters, else the last character. Text that doesn't end in Hanzi is returned as is.
     */
    static String lastWord(String text, Predicate<String> known) {
        // Thai has no spaces either (ThaiText).
        if (ThaiText.endsInThai(text)) return ThaiText.lastWord(text, known);
        if (text == null || text.isEmpty() || !han(text.codePointBefore(text.length()))) return text;
        int start = text.length(), count = 0;
        while (start > 0 && count < LONGEST && han(text.codePointBefore(start))) { start -= Character.charCount(text.codePointBefore(start)); count++; }
        for (int from = start; from < text.length(); from += Character.charCount(text.codePointAt(from))) {
            String candidate = text.substring(from);
            if (candidate.codePointCount(0, candidate.length()) == 1 || known.test(candidate)) return candidate;
        }
        return text.substring(text.offsetByCodePoints(text.length(), -1));
    }

    /**
     * The English word for a CEDICT gloss ("to thank; thanks; thank you" → "thank"), or "" when the gloss is
     * only notes ("variant of …", "(bound form) …") or longer than three words.
     */
    static String englishGloss(String gloss) {
        if (gloss == null) return "";
        for (String part : gloss.split(";")) {
            String value = part.replaceAll("\\([^)]*\\)", " ").replaceAll("\\[[^\\]]*\\]", " ").replaceAll("\\s+", " ").trim();
            if (value.startsWith("to ")) value = value.substring(3);
            if (value.isEmpty() || value.matches(".*[\\p{IsHan}~|].*") || value.startsWith("variant of") || value.startsWith("see ") || value.startsWith("abbr")
                || value.startsWith("surname") || value.startsWith("old variant") || value.split(" ").length > 3) continue;
            return value;
        }
        return "";
    }
}
