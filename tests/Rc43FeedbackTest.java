package com.emili.adaptivekeyboard;

import java.util.*;

/**
 * The owner's rc43 feedback (1 Dec 2026): the attribution across the top bar, the Owl after a translation into
 * Chinese and other scripts, and one back arrow with Ctrl+Z semantics. ios/Tests/AMKCoreTests.swift
 * (testRc43Feedback) mirrors it; tests/localization_test.py checks the wiring.
 */
public final class Rc43FeedbackTest {
    static int checks;
    static void check(boolean value, String message) { checks++; if (!value) throw new AssertionError(message); }

    public static void main(String[] args) {
        // 1. rc45 moved the attribution to its own line under the owl (Rc45FeedbackTest): nothing of it in the strip.
        check(AttributionLayout.stripInset(false) == 0 && AttributionLayout.stripInset(true) == 0, "suggestions keep clear of the badge");
        // Two 13sp lines (about 34dp) still fit under the inset in the 52dp portrait strip.
        check(52 - AttributionLayout.stripInset(false) >= 34, "suggestion text keeps its room");

        // 2. The Owl stays after a translation: Chinese and Japanese write a phrase without spaces.
        String[][] translated = {{"zh-Hans", "你好世界"}, {"zh-Hant", "這是一個測試"}, {"ja", "こんにちは世界"}, {"hi", "नमस्ते दुनिया"}, {"ru", "Привет мир"}, {"el", "Γεια σου κόσμε"}};
        for (String[] t : translated) {
            check(PhraseContext.valid(t[1]), "a translated phrase is still a phrase: " + t[0]);
            check(PhraseContext.capture(t[1], "", "") != null, "the Owl shows after translating into " + t[0]);
        }
        check(!PhraseContext.valid("hello") && !PhraseContext.valid("你") && !PhraseContext.valid("  "), "a single word or one Hanzi is not a phrase");
        check(PhraseContext.valid("hello world"), "two words, as before");

        // 3. One arrow, like Ctrl+Z. rc44 made it a history of many steps (UndoHistory, Rc44FeedbackTest).
        EditMemory word = new EditMemory(); word.remember("a ", "", "hello", "helo", 1000);
        check(word.matches("a hello", "") && !word.matches("a hello!", ""), "a word pick stays undoable while the text is what it left");
        PhraseContext phrase = PhraseContext.capture("hola mundo", "", "");
        PhraseContext.Undo undo = phrase.undoFor("hello world", null);
        check(undo != null && undo.original.equals("hola mundo"), "the translation restores the exact original text");
        System.out.println("Rc43FeedbackTest: " + checks + " checks passed");
    }
}
