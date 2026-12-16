package com.emili.adaptivekeyboard;

/**
 * The Owl (whole-phrase translation). Owner, 3 Dec 2026 (rc46): "keeping the owl always there and when the user
 * clicks it when there are no phrases it does nothing at all." On the typing surface it is always shown; a tap
 * with no phrase changes nothing (no popup, no message, no state). Pure; ios/Shared/OwlButton.swift mirrors it.
 */
final class OwlButton {
    private OwlButton() {}
    enum Tap { OPEN, CLOSE, NOTHING }
    /** Shown on the typing surface (not in emoji, setup or a word card), phrase or not. */
    static boolean shown(boolean typingSurface) { return typingSurface; }
    /** What a tap does: close an open phrase bar, open one for a phrase, otherwise nothing at all. */
    static Tap tap(boolean phraseMode, boolean hasPhrase, boolean allowed) {
        if (phraseMode) return Tap.CLOSE;
        return hasPhrase && allowed ? Tap.OPEN : Tap.NOTHING;
    }
}
