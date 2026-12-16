package com.emili.adaptivekeyboard;

/**
 * The setup ending's timing (hieroglyphs typed over the logo, the logo shrinks, a star flashes). Pure, so
 * tests check it; ios/App/CompletionView.swift uses the same numbers (owner, 1 Dec 2026: iOS had about a
 * second where nothing was typed).
 */
final class CompletionTiming {
    /** The first sign shows at once, then one more every GLYPH_MS. */
    static final long GLYPH_MS=210,HOLD_MS=1000,SHRINK_MS=900,STAR_MS=320,CURSOR_BLINK_MS=1000;
    static int visibleSigns(long elapsed,int signs){return (int)Math.min(signs,Math.max(0,elapsed/GLYPH_MS+1));}
    static long typingEnd(int signs){return (signs-1)*GLYPH_MS;}
    static long shrinkStart(int signs){return typingEnd(signs)+HOLD_MS;}
    static long end(int signs){return shrinkStart(signs)+SHRINK_MS+STAR_MS;}
}
