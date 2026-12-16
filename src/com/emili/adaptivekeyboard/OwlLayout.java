package com.emili.adaptivekeyboard;

/**
 * The owl's place in the symbol bar. Owner, 4 Dec 2026: "the owl is further from the edge of the screen it should be as
 * close as the eye to the edge of the screen", and "it also looks a bit bigger". KeyButton fits each hieroglyph to a
 * 25 dp square by its longer side: the eye is wide, so it is about 21 dp tall; the owl is tall, so it was the full 25.
 * Measured on the Pixel 9 Pro (rc49): owl 68 px tall from 37 px, eye 56 px tall to 21 px from the edge.
 */
final class OwlLayout {
    private OwlLayout() {}
    /** The eye's icon box and its glyph's height as a share of it (56 of 68 px). */
    static final int EYE_ICON_DP = 25;
    static final double EYE_HEIGHT_SHARE = 56.0 / 68.0;
    /** The owl's icon box: its height then matches the eye's. */
    static final int ICON_DP = (int) Math.round(EYE_ICON_DP * EYE_HEIGHT_SHARE);
    /** The eye's button: 40 dp wide with -4 dp at the end. */
    static final int EYE_WIDTH_DP = 40, EYE_MARGIN_END_DP = -4;
    /** The owl's button and margin, so its glyph's outer edge sits as far from the screen edge as the eye's. */
    static final int WIDTH_DP = 36, MARGIN_START_DP = -4;

    /** Distance in dp from the panel's inner edge to a centred glyph's outer edge. */
    static double edgeGap(int buttonDp, int marginDp, double glyphWidthDp) { return marginDp + (buttonDp - glyphWidthDp) / 2; }
}
