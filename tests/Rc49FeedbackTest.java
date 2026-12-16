package com.emili.adaptivekeyboard;

import java.util.*;

/**
 * The owner's rc49 feedback (4 Dec 2026): "Build the layout with the hieroglyphs on top for both ios and android. The
 * powered by google should only appear when we use their services ... as small as possible on the top center", and
 * "The arrow for the disclaimer ... make it point to the side and down". ios/Tests/AMKCoreTests.swift (testRc49)
 * mirrors the arrow; tests/localization_test.py checks the wiring on both platforms.
 */
public final class Rc49FeedbackTest {
    static int checks;
    static void check(boolean value, String message) { checks++; if (!value) throw new AssertionError(message); }

    public static void main(String[] args) {
        // 1. The symbol bar on top, then the suggestions, then the keys; nothing added for the badge.
        check(Arrays.asList(AttributionLayout.ROWS).equals(Arrays.asList("toolbar", "strip", "keys")), "row order");
        check(AttributionLayout.ADDED_HEIGHT_DP == 0, "the keyboard never grows for the badge");
        for (boolean landscape : new boolean[]{false, true}) {
            int toolbar = landscape ? 24 : 32, strip = landscape ? 40 : 52, mark = AttributionLayout.markHeight(landscape);
            int[] tops = AttributionLayout.tops(3, toolbar, strip, 4 * (landscape ? 26 : 48));
            check(tops[1] == 3 + toolbar && tops[2] == tops[1] + strip, "bar, then strip (" + landscape + ")");
            int width = 400, badgeWidth = mark * 10;
            int[] badge = AttributionLayout.badge(4, tops[0], width, badgeWidth, mark);
            check(badge[1] == tops[0] && badge[3] <= tops[1], "inside the bar, at its top (" + landscape + ")");
            check(badge[0] - 4 == 4 + width - badge[2], "centred (" + landscape + ")");
            check(mark <= 9, "as small as possible (" + landscape + ")");
        }
        // 2. Only while Google's results are on screen.
        check(!AttributionLayout.shown(true, false, false), "hidden with offline results only");
        check(AttributionLayout.shown(true, true, false), "a machine-translated word");
        check(AttributionLayout.shown(true, false, true), "a phrase translated by the Owl");
        check(!AttributionLayout.shown(false, true, true), "never in setup, emoji or a word card");
        // 3. The warning's arrow points to the side while closed and down once open.
        Disclosure warning = new Disclosure();
        check(warning.arrow().equals("▸"), "closed: to the side");
        warning.toggle(); check(warning.arrow().equals("▾"), "open: down");
        warning.toggle(); check(warning.arrow().equals("▸"), "closed again");
        // 4. Owner, 4 Dec 2026 (next Android build): under each language only the download percentage, then nothing.
        check(LanguageStatus.shown("Downloading · 42%").equals("42%"), "the percentage while downloading");
        check(LanguageStatus.shown("Updating dictionary… · Downloading · 7%").equals("7%"), "an update's percentage");
        for (String quiet : new String[]{"Not downloaded · 12 MB", "Ready offline", "Ready offline · preparing offline library 3 of 14",
                "Preparing offline dictionary", "Waiting for another download · 12 MB", "Removing dictionary…", "Keyboard only", "Update waiting for Wi-Fi", "", null})
            check(LanguageStatus.shown(quiet).isEmpty(), "nothing for: " + quiet);
        String failure = "Connection interrupted · reconnect, then reopen AMK or uncheck and reselect.";
        check(LanguageStatus.shown(failure).equals(failure), "a failed download still says so");
        check(LanguageStatus.shown("Dictionary unavailable · reopen AMK or uncheck and reselect to retry.").startsWith("Dictionary unavailable"), "unavailable");
        // 5. Owner, 4 Dec 2026: the owl as close to the edge as the eye, and no bigger (measured: eye 68x56 px, owl 67x68 px at 25 dp).
        double px = 440 / 160.0, eyeWidth = 68 / px, owlWidth = 67 / px * OwlLayout.ICON_DP / 25.0, owlHeight = 68.0 * OwlLayout.ICON_DP / 25.0;
        check(Math.abs(owlHeight - 56) <= 1.5, "the owl as tall as the eye: " + owlHeight);
        double eyeGap = OwlLayout.edgeGap(OwlLayout.EYE_WIDTH_DP, OwlLayout.EYE_MARGIN_END_DP, eyeWidth), owlGap = OwlLayout.edgeGap(OwlLayout.WIDTH_DP, OwlLayout.MARGIN_START_DP, owlWidth);
        check(Math.abs(owlGap - eyeGap) < 0.5, "the same distance from the edge: owl " + owlGap + " dp, eye " + eyeGap + " dp");
        // 6. Owner, 8 Dec 2026: a missing-space correction can be picked ("Holacomo" → "Hola como").
        check(WordContext.phrasePrefix("Holacomo", "Hola como").equals("Holacomo"), "the run-together word is replaced");
        check(WordContext.phrasePrefix("ya Azutolso", "Az utolsó").equals("Azutolso"), "accents and the missing space");
        check(WordContext.phrasePrefix("say thank y", "thank you").equals("thank y"), "an ordinary phrase still works");
        check(WordContext.phrasePrefix("ho", "hola como").isEmpty(), "three characters at least");
        System.out.println("Rc49FeedbackTest: " + checks + " checks passed");
    }
}
