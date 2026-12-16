package com.emili.adaptivekeyboard;

import java.util.*;

/**
 * The owner's rc44 feedback (1 Dec 2026): "remove AMK and the dot from the top and keep the ctrl + z arrow so the
 * user can go back many steps. Put the powered by google under the suggestions above the eye".
 * ios/Tests/AMKCoreTests.swift (testRc44Feedback) mirrors it; tests/localization_test.py checks the wiring.
 */
public final class Rc44FeedbackTest {
    static int checks;
    static void check(boolean value, String message) { checks++; if (!value) throw new AssertionError(message); }

    /** The text around the cursor, changed only by the keyboard's steps (the app's InputConnection, in miniature). */
    static final class Field {
        String before = "", after = "";
        UndoHistory history = new UndoHistory();
        /** Owl translation of the whole draft, as AdaptiveIme.replacePhrase does it. */
        void translate(String translated) {
            PhraseContext captured = PhraseContext.capture(before, after, "");
            PhraseContext.Undo undo = captured.undoFor(translated, null);
            before = undo.before; after = undo.after;
            history.push(new UndoHistory.PhraseStep(undo));
        }
        /** A word picked or replaced from the strip, as AdaptiveIme.rememberWordUndo records it. */
        void pick(String typed, String picked) {
            String context = before.substring(0, before.length() - typed.length());
            EditMemory step = new EditMemory(); step.remember(context, after, picked, typed, 0);
            before = context + picked;
            history.push(new UndoHistory.WordStep(step, false));
        }
        /** The arrow: undo the newest step if the text is still what it left. */
        boolean undo() {
            if (!history.check(before, after, "")) return false;
            UndoHistory.Step step = history.pop();
            if (step instanceof UndoHistory.PhraseStep) { PhraseContext.Undo u = ((UndoHistory.PhraseStep) step).undo; before = u.original; after = ""; }
            else { EditMemory m = ((UndoHistory.WordStep) step).memory; before = before.substring(0, before.length() - m.deleteCount()) + m.restore(); }
            return true;
        }
        void type(String text) { before += text; history.check(before, after, ""); }
        boolean arrow() { return history.check(before, after, ""); }
    }

    public static void main(String[] args) {
        // 1 and 2. rc45 moved the badge under the owl (Rc45FeedbackTest); the strip keeps its whole height.
        check(AttributionLayout.stripInset(false) == 0, "no badge line in the strip any more");

        // 3. Many steps: translation → pick → translation, undone one tap at a time, newest first.
        Field f = new Field(); f.before = "hola mundo";
        f.translate("hello world");
        f.before = f.before + " "; f.history.check(f.before, f.after, "");
        check(!f.arrow(), "typing after a translation clears the history");
        f = new Field(); f.before = "hola mundo";
        f.translate("hello world"); check(f.before.equals("hello world") && f.arrow(), "translated");
        f.pick("world", "World "); check(f.before.equals("hello World ") && f.history.size() == 2, "picked");
        f.translate("Hallo Welt"); check(f.before.equals("Hallo Welt ") && f.history.size() == 3, "translated again");
        check(f.undo() && f.before.equals("hello World "), "undo 1: before the second translation");
        check(f.arrow() && f.undo() && f.before.equals("hello world"), "undo 2: before the pick");
        check(f.arrow() && f.undo() && f.before.equals("hola mundo"), "undo 3: before the first translation");
        check(!f.arrow() && !f.undo(), "nothing left: the arrow hides");

        // Several picks in a row, then a stale step: the text no longer matches, so the history clears.
        f = new Field(); f.before = "teh cat";
        f.pick("cat", "dog "); f.pick("dog ", "dog. ");
        check(f.history.size() == 2 && f.undo() && f.before.equals("teh dog ") && f.undo() && f.before.equals("teh cat"), "two picks undone in order");
        f = new Field(); f.before = "hola mundo"; f.translate("hello world"); f.pick("world", "World ");
        f.type("x"); check(!f.arrow() && f.history.isEmpty(), "typing clears every step");
        f = new Field(); f.before = "hola mundo"; f.translate("hello world"); f.after = " more";
        check(!f.arrow(), "moving the cursor (other text after it) clears the history");

        // Bounded: the last 20 changes.
        UndoHistory bounded = new UndoHistory();
        for (int i = 0; i < 25; i++) { EditMemory m = new EditMemory(); m.remember("", "", "w" + i, "v" + i, 0); bounded.push(new UndoHistory.WordStep(m, false)); }
        check(bounded.size() == UndoHistory.LIMIT && UndoHistory.LIMIT == 20, "at most 20 steps");
        check(((UndoHistory.WordStep) bounded.peek()).memory.restore().equals("v24"), "the newest on top; the oldest dropped");
        // Steps don't expire (rc43's 15 seconds are gone): validity is only about the text.
        EditMemory old = new EditMemory(); old.remember("a ", "", "hello", "helo", 0);
        check(old.matches("a hello", "") && !old.valid("a hello", "", 60_000), "no time limit for the history");
        System.out.println("Rc44FeedbackTest: " + checks + " checks passed");
    }
}
