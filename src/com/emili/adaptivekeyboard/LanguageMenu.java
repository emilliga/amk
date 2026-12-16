package com.emili.adaptivekeyboard;

import java.text.Normalizer;
import java.util.*;

/**
 * The language list in the AMK app. Owner, 16 Dec 2026: "The menu should show the selected languages, only the top 9 most
 * learned languages no need to label as mas hablados just "languages" and an arrow to expand the rest, they should all
 * start with a capital letter." The languages switched on come first under "Selected", then the 9 most learned under
 * "Languages"; an arrow shows the rest, and search still finds any. Order is fixed when the screen opens, so a row never
 * jumps away while it is being switched. Pure; mirrored in ios/Shared/LanguageMenu.swift.
 */
final class LanguageMenu {
    /** The most learned AMK languages (Duolingo Language Report): English, Spanish, French, German, Italian, Japanese, Korean, Hindi, Chinese. */
    static final List<String> MOST_LEARNED = Collections.unmodifiableList(Arrays.asList("en", "es", "fr", "de", "it", "ja", "ko", "hi", "zh-Hans"));
    static final String SELECTED = "Selected", LANGUAGES = "Languages";
    private LanguageMenu() {}

    /** The offered codes (already in display-name order) in menu order: on, then most learned, then the rest. */
    static List<String> order(List<String> offered, Collection<String> on) {
        List<String> out = new ArrayList<>();
        for (String code : offered) if (on.contains(code)) out.add(code);
        for (String code : MOST_LEARNED) if (offered.contains(code) && !out.contains(code)) out.add(code);
        for (String code : offered) if (!out.contains(code)) out.add(code);
        return out;
    }

    /** Shown before the arrow is opened: switched on when the screen opened, or one of the most learned. */
    static boolean listed(String code, Collection<String> onAtOpen) { return onAtOpen.contains(code) || MOST_LEARNED.contains(code); }

    /** Shown without a search: every language once the arrow is open. */
    static boolean listed(String code, Collection<String> onAtOpen, boolean expanded) { return expanded || listed(code, onAtOpen); }

    /** The section a language is under: "Selected", or "Languages" for the most learned and, below the arrow, the rest. */
    static String section(String code, Collection<String> onAtOpen) { return onAtOpen.contains(code) ? SELECTED : LANGUAGES; }

    /** A language name as listed: first letter capital in the phone's language ("coreano" becomes "Coreano"). */
    static String capitalized(String name, Locale locale) {
        if (name == null || name.isEmpty()) return name == null ? "" : name;
        int first = name.offsetByCodePoints(0, 1);
        return name.substring(0, first).toUpperCase(locale) + name.substring(first);
    }

    /** Search: the query, ignoring case and accents, in the shown name, the English name or the code ("espa", "kiche", "vi"). */
    static boolean matches(String query, String shownName, String englishName, String code) {
        String q = plain(query);
        if (q.isEmpty()) return true;
        return plain(shownName).contains(q) || plain(englishName).contains(q) || plain(code).equals(q);
    }

    static String plain(String text) {
        if (text == null) return "";
        String decomposed = Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return decomposed.replaceAll("['’ʼ\\s()-]", "").toLowerCase(Locale.ROOT);
    }
}
