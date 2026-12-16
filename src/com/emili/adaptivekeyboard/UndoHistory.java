package com.emili.adaptivekeyboard;

import java.util.ArrayDeque;

/**
 * The one back arrow's history (owner, rc44: "keep the ctrl + z arrow so the user can go back many steps").
 * Each change the keyboard makes (a phrase translation, a word picked from the strip, a word replaced, a Chinese or
 * Japanese conversion) pushes a step; each tap undoes the newest step and the one before it becomes the next.
 * At most {@link #LIMIT} steps are kept; the oldest go first.
 *
 * The rule, as in a text editor whose undo covers only the keyboard's own changes: the history lasts while the text
 * around the cursor is exactly what the newest step left (undoing a step leaves exactly what the step before it
 * left). Typing, deleting, moving the cursor, or another field or app clears it all. The arrow hides when it is
 * empty. Steps don't expire. Pure; ios/Shared/EditingState.swift (UndoHistory) mirrors it.
 */
final class UndoHistory {
    static final int LIMIT = 20;
    /** One change: whether the text around the cursor is still exactly what it left. */
    interface Step { boolean valid(String before, String after, String selected); }
    /** A phrase translation; undoing it puts the phrase back (PhraseContext.Undo). */
    static final class PhraseStep implements Step {
        final PhraseContext.Undo undo;
        PhraseStep(PhraseContext.Undo undo) { this.undo = undo; }
        @Override public boolean valid(String before, String after, String selected) { return undo.matches(before, after, selected); }
    }
    /** A word picked or replaced from the strip, or a Chinese or Japanese conversion (EditMemory). */
    static final class WordStep implements Step {
        final EditMemory memory; final boolean composing;
        WordStep(EditMemory memory, boolean composing) { this.memory = memory; this.composing = composing; }
        @Override public boolean valid(String before, String after, String selected) {
            return (selected == null || selected.isEmpty()) && memory.matches(before, after == null ? "" : after.substring(0, Math.min(after.length(), EditMemory.AFTER_WINDOW)));
        }
    }
    private final ArrayDeque<Step> steps = new ArrayDeque<>();
    void push(Step step) { if (step == null) return; steps.push(step); while (steps.size() > LIMIT) steps.removeLast(); }
    Step peek() { return steps.peek(); }
    Step pop() { return steps.poll(); }
    void clear() { steps.clear(); }
    boolean isEmpty() { return steps.isEmpty(); }
    int size() { return steps.size(); }
    /** Keeps the history only while the newest step still matches the text; returns whether anything is undoable. */
    boolean check(String before, String after, String selected) {
        Step top = steps.peek();
        if (top != null && !top.valid(before, after, selected)) steps.clear();
        return !steps.isEmpty();
    }
}
