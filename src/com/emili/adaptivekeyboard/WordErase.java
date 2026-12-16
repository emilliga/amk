package com.emili.adaptivekeyboard;

/**
 * The undo arrow's word erase. Owner, 3 Dec 2026 (rc45): "The ctrl + z arrow shuld appear right after the user types
 * a word or if it is in the middle of a word, if the user clicks it after typing a word, it should remove the whole
 * word, if there is a sentence and the user clicks it erases word by word."
 *
 * The arrow first undoes the keyboard's own steps (UndoHistory: a translation, a pick, a conversion); with none
 * left, each tap erases one word, as computed here:
 *   - Cursor inside a word, or at its start: that whole word, plus one space so no double space is left.
 *   - Otherwise: the word before the cursor, the spaces typed after it, and the spaces before it, so the text
 *     ends at the previous word ("I don't see any" → "I don't see" → "I don't" → "I" → "").
 *   - A word is a run of non-space characters: attached punctuation goes with it ("see," "(hello)"), and
 *     contractions are one word ("don't"). Combining marks (Hungarian accents typed decomposed, Devanagari
 *     vowel signs and viramas) belong to their word.
 *   - Han, kana and CJK punctuation have no spaces: one character per tap. A conversion still composing goes
 *     as one segment (AdaptiveIme clears the composing text).
 *   - A line break is erased on its own, never joined with the word above it.
 * Counts are UTF-16 units, as InputConnection.deleteSurroundingText takes them. Pure; ios/Shared/WordErase.swift
 * mirrors it.
 */
final class WordErase {
    private WordErase() {}
    /** What one tap removes: UTF-16 units before and after the cursor. */
    static final class Range {
        final int before, after;
        Range(int before, int after) { this.before = before; this.after = after; }
        @Override public String toString() { return "-" + before + "/+" + after; }
    }

    static boolean space(int cp) { return cp != '\n' && (Character.isWhitespace(cp) || Character.isSpaceChar(cp)); }
    /** Han, kana and CJK punctuation: written without spaces, erased one character at a time. */
    static boolean cjk(int cp) {
        return (cp >= 0x2E80 && cp <= 0x2FDF) || (cp >= 0x3000 && cp <= 0x30FF) || (cp >= 0x31F0 && cp <= 0x31FF)
            || (cp >= 0x3400 && cp <= 0x4DBF) || (cp >= 0x4E00 && cp <= 0x9FFF) || (cp >= 0xF900 && cp <= 0xFAFF)
            || (cp >= 0xFE30 && cp <= 0xFE4F) || (cp >= 0xFF00 && cp <= 0xFFEF) || (cp >= 0x20000 && cp <= 0x3FFFF);
    }
    static boolean word(int cp) { return cp != '\n' && !space(cp); }

    /** The arrow can erase something: no selection, and a word at or before the cursor. */
    static boolean available(String before, String after, String selected) { return range(before, after, selected) != null; }

    /** What one tap erases, or null when there is nothing (empty field, only spaces before the cursor, a selection). */
    static Range range(String before, String after, String selected) {
        if (selected != null && !selected.isEmpty()) return null;
        if (before == null) before = "";
        if (after == null) after = "";
        int b = before.length();
        int last = b > 0 ? before.codePointBefore(b) : -1, next = after.isEmpty() ? -1 : after.codePointAt(0);
        // Inside a word, or at its start: that word.
        if (next != -1 && word(next) && (last == -1 || !word(last) || !cjk(last))) {
            if (cjk(next) && (last == -1 || !word(last))) return new Range(0, Character.charCount(next));
            int left = b;
            while (left > 0) { int cp = before.codePointBefore(left); if (!word(cp) || cjk(cp)) break; left -= Character.charCount(cp); }
            int right = 0;
            while (right < after.length()) { int cp = after.codePointAt(right); if (!word(cp) || cjk(cp)) break; right += Character.charCount(cp); }
            if (right == 0 && left == b) return null;
            int prior = left > 0 ? before.codePointBefore(left) : -1, following = right < after.length() ? after.codePointAt(right) : -1;
            // One space goes too, so "hello big world" becomes "hello world", and a first word leaves no leading space.
            if (following != -1 && space(following) && (prior == -1 || space(prior) || prior == '\n')) right += Character.charCount(following);
            return new Range(b - left, right);
        }
        // After a word: the spaces after it, the word, and the spaces before it.
        int end = b;
        while (end > 0 && space(before.codePointBefore(end))) end -= Character.charCount(before.codePointBefore(end));
        if (end == 0) return null;
        int cp = before.codePointBefore(end);
        if (cp == '\n') return new Range(b - end + 1, 0);
        int start = end - Character.charCount(cp);
        if (!cjk(cp)) while (start > 0) { int p = before.codePointBefore(start); if (!word(p) || cjk(p)) break; start -= Character.charCount(p); }
        else return new Range(b - start, 0);
        while (start > 0 && space(before.codePointBefore(start))) start -= Character.charCount(before.codePointBefore(start));
        return new Range(b - start, 0);
    }

    /** The text after one tap (tests and the arrow's visibility). */
    static String[] apply(String before, String after) {
        Range r = range(before, after, "");
        if (r == null) return new String[]{before, after};
        return new String[]{before.substring(0, before.length() - r.before), after.substring(r.after)};
    }
}
