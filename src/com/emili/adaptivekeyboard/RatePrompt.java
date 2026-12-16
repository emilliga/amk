package com.emili.adaptivekeyboard;

/**
 * Owner, 8 Dec 2026: "Add the Rate AMK to our future updates notes." The AMK app asks for a rating with Google Play's
 * own review card (never in the keyboard), only after real use: five days after first use, and 20 word picks or Owl
 * translations, or the app opened five times. At most three times, 120 days apart. Mirrors RatePrompt in
 * ios/Shared/AMKPreferences.swift.
 */
final class RatePrompt {
    static final long DAY = 86_400_000L;
    static final int DAYS = 5, SUCCESSES = 20, OPENS = 5, MAXIMUM = 3, SPACING = 120;
    long firstUse = -1, lastAsked = -1;
    int successes, opens, asked;

    RatePrompt used(long now, boolean success) {
        if (firstUse < 0) firstUse = now;
        if (success) successes++; else opens++;
        return this;
    }
    boolean due(long now) {
        if (firstUse < 0 || now - firstUse < DAYS * DAY || asked >= MAXIMUM) return false;
        if (lastAsked >= 0 && now - lastAsked < SPACING * DAY) return false;
        return successes >= SUCCESSES || opens >= OPENS;
    }
    RatePrompt asked(long now) { asked++; lastAsked = now; return this; }
}
