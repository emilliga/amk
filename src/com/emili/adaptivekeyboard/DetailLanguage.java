package com.emili.adaptivekeyboard;

import java.util.Collection;

/**
 * The language a word's meanings, origins and synonyms are shown in when the word exists in several languages.
 * Pixel, 16 Dec 2026 (rc59): "casa" (ES / IT / PT) opened Portuguese synonyms for a Spanish writer.
 * Order: the language detected in the text being typed, then the phone's language, then the suggestion's own language.
 * Pure. Android only: iOS opens word details from the translation chips, whose language is fixed.
 */
final class DetailLanguage {
    private DetailLanguage() {}

    static String choose(String suggested, Collection<String> wordLanguages, String typing, String phone) {
        if (wordLanguages == null || wordLanguages.size() < 2) return suggested;
        if (typing != null && wordLanguages.contains(typing)) return typing;
        if (phone != null && wordLanguages.contains(phone)) return phone;
        return suggested;
    }
}
