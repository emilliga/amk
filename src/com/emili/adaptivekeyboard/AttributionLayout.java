package com.emili.adaptivekeyboard;

/**
 * The "Powered by Google Translate" badge and the keyboard's top rows. Owner, 4 Dec 2026 (rc49, after the mockups):
 * the symbol bar (owl, speaker, arrow, eye) goes on top with the suggestions under it, and the badge "should only
 * appear when we use their services, not all the time and the area it occupies shouldn't make the keyboard area
 * larger, it should appear discrete as small as possible on the top center with the color of the letters".
 * So the badge is an overlay at the top centre of the bar, never a row of its own. Pure: AdaptiveIme stacks its rows
 * in {@link #ROWS} order; ios/Keyboard/KeyboardViewController.swift does the same.
 */
final class AttributionLayout {
    private AttributionLayout() {}
    /** The keyboard's rows, top to bottom, as AdaptiveIme adds them to its root. */
    static final String[] ROWS = {"toolbar", "strip", "keys"};
    /** The badge's height in dp: as small as it stays legible. */
    static int markHeight(boolean landscape) { return landscape ? 7 : 9; }
    /** The keyboard grows by nothing for the badge. */
    static final int ADDED_HEIGHT_DP = 0;
    /** The suggestions keep their whole height. */
    static int stripInset(boolean landscape) { return 0; }
    /** Shown only on the typing surface while a Google result is on screen: a translated word or a translated phrase. */
    static boolean shown(boolean typingSurface, boolean wordUsesGoogle, boolean phraseUsesGoogle) {
        return typingSurface && (wordUsesGoogle || phraseUsesGoogle);
    }
    /** Top y of each of {@link #ROWS}, stacked with the given heights; the last entry is the bottom of the keys. */
    static int[] tops(int top, int toolbar, int strip, int keys) {
        int[] heights = {toolbar, strip, keys}, out = new int[heights.length + 1];
        out[0] = top;
        for (int i = 0; i < heights.length; i++) out[i + 1] = out[i] + heights[i];
        return out;
    }
    /** The badge's bounds {left, top, right, bottom}: centred at the top of the bar. */
    static int[] badge(int barLeft, int barTop, int barWidth, int badgeWidth, int markHeight) {
        int left = barLeft + (barWidth - badgeWidth) / 2;
        return new int[]{left, barTop, left + badgeWidth, barTop + markHeight};
    }
}
