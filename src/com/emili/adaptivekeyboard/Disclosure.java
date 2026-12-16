package com.emili.adaptivekeyboard;

/**
 * Owner, 3 Dec 2026: "Your phone shows a warning but don't worry" gets an arrow; the paragraph under it starts hidden,
 * a tap shows it and another hides it. ios/Shared/Disclosure.swift mirrors this.
 */
final class Disclosure {
    private boolean expanded;

    boolean expanded() { return expanded; }
    void toggle() { expanded = !expanded; }
    /** Owner, 4 Dec 2026: points to the side while the text is hidden, down once it is open. */
    String arrow() { return expanded ? "▾" : "▸"; }
    /** Announced state (localized in ui-localizations.json). */
    String state() { return expanded ? "Expanded" : "Collapsed"; }
    /** What a tap does (the arrow's accessibility label). */
    String action() { return expanded ? "Hide details" : "Show details"; }
}
