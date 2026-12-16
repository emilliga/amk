package com.emili.adaptivekeyboard;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What the main menu shows under a language. Owner, 4 Dec 2026: "no need to show 'Not downloaded' and the size under
 * each language on the main menu not even 'Ready offline' just when it's loading the percentage of where the download
 * is at and then nothing". A failed download still says so, or the language would look ready when it isn't.
 */
final class LanguageStatus {
    private LanguageStatus() {}
    private static final Pattern PERCENT = Pattern.compile("Downloading · (\\d{1,3})%");
    private static final String[] PROBLEMS = {"Cannot reach dictionary server", "Connection interrupted", "Free storage needed",
            "Dictionary unavailable", "Could not remove dictionary"};

    /** The line to show for a pack state: the percentage while downloading, a problem as written, otherwise nothing. */
    static String shown(String state) {
        if (state == null) return "";
        Matcher percent = PERCENT.matcher(state);
        if (percent.find()) return percent.group(1) + "%";
        for (String problem : PROBLEMS) if (state.startsWith(problem)) return state;
        return "";
    }
}
