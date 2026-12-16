package com.emili.adaptivekeyboard;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * The word panel's origins, grouped by the language they are written in (Pixel, 15 Dec 2026).
 * English-edition paragraphs are labelled as the English note and translated; native-edition paragraphs are shown
 * as written in their own language, or translated from it when the phone uses another language. Groups keep the
 * order of their first paragraph; a group joins its paragraphs with a blank line.
 */
final class OriginGroups {
    private OriginGroups() {}
    static final String ENGLISH = "en";
    /** Origins shown exactly as written (online native notes): never labelled, never translated. */
    static final String AS_WRITTEN = "";

    static <T> Map<String, String> byLanguage(List<T> entries, Function<T, String> edition, Function<T, String> text) {
        Map<String, StringBuilder> joined = new LinkedHashMap<>();
        for (T entry : entries) {
            String value = text.apply(entry);
            if (value == null || value.trim().isEmpty()) continue;
            String raw = edition.apply(entry);
            String language = AS_WRITTEN.equals(raw) ? AS_WRITTEN : OriginEditions.english(raw) ? ENGLISH : raw;
            StringBuilder group = joined.computeIfAbsent(language, key -> new StringBuilder());
            if (group.length() > 0) group.append("\n\n");
            group.append(value.trim());
        }
        Map<String, String> result = new LinkedHashMap<>();
        joined.forEach((language, group) -> result.put(language, group.toString()));
        return result;
    }

    /** A native group is translated only from a real language other than the phone's (English goes the English way). */
    static boolean translateFrom(String language, String ui) {
        return !AS_WRITTEN.equals(language) && !ENGLISH.equals(language) && !language.equals(ui);
    }
}
