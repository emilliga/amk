package com.emili.adaptivekeyboard;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;

/**
 * The owner's rc45 feedback (3 Dec 2026): "Under the owl. The ctrl + z arrow shuld appear right after the user types
 * a word or if it is in the middle of a word, if the user clicks it after typing a word, it should remove the whole
 * word, if there is a sentence and the user clicks it erases word by word."
 * 1. The attribution's own line under the owl row, above the keys (AttributionLayout).
 * 2. The arrow: undo steps first (UndoHistory), then word by word (WordErase), against docs/word-erase-vectors.json,
 *    read in place (ios/Tests/AMKCoreTests.swift testWordEraseVectors reads the same file).
 * Args: <path to docs/word-erase-vectors.json>
 */
public final class Rc45FeedbackTest {
    static int checks;
    static void check(boolean value, String message) { checks++; if (!value) throw new AssertionError(message); }

    static String unescape(String s) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c != '\\') { out.append(c); continue; }
            char e = s.charAt(++i);
            if (e == 'n') out.append('\n'); else if (e == 't') out.append('\t');
            else if (e == 'u') { out.append((char) Integer.parseInt(s.substring(i + 1, i + 5), 16)); i += 4; }
            else out.append(e);
        }
        return out.toString();
    }
    static final String STRING = "\"((?:[^\"\\\\]|\\\\.)*)\"";
    static String field(String object, String name) {
        Matcher m = Pattern.compile("\"" + name + "\"\\s*:\\s*" + STRING).matcher(object);
        return m.find() ? unescape(m.group(1)) : null;
    }
    static List<String> steps(String object) {
        Matcher m = Pattern.compile("\"steps\"\\s*:\\s*\\[([^\\]]*)\\]").matcher(object);
        if (!m.find()) throw new AssertionError("no steps: " + object);
        List<String> out = new ArrayList<>(); Matcher s = Pattern.compile(STRING).matcher(m.group(1));
        while (s.find()) out.add(unescape(s.group(1)));
        return out;
    }

    /** The field and the arrow as AdaptiveIme drives them: undo steps first, then WordErase. */
    static final class Field {
        String before = "", after = "";
        final UndoHistory history = new UndoHistory();
        void translate(String translated) {
            PhraseContext.Undo undo = PhraseContext.capture(before, after, "").undoFor(translated, null);
            before = undo.before; after = undo.after; history.push(new UndoHistory.PhraseStep(undo));
        }
        void pick(String typed, String picked) {
            String context = before.substring(0, before.length() - typed.length());
            EditMemory step = new EditMemory(); step.remember(context, after, picked, typed, 0);
            before = context + picked; history.push(new UndoHistory.WordStep(step, false));
        }
        /** updateWordArrow: a step to undo, or a word to erase. */
        boolean arrow() { return history.check(before, after, "") || WordErase.available(before, after, ""); }
        /** undoLatest. */
        void tap() {
            history.check(before, after, "");
            UndoHistory.Step step = history.pop();
            if (step instanceof UndoHistory.PhraseStep) { before = ((UndoHistory.PhraseStep) step).undo.original; after = ""; }
            else if (step instanceof UndoHistory.WordStep) { EditMemory m = ((UndoHistory.WordStep) step).memory; before = before.substring(0, before.length() - m.deleteCount()) + m.restore(); }
            else { String[] next = WordErase.apply(before, after); before = next[0]; after = next[1]; }
        }
        String text() { return before + "‸" + after; }
    }

    public static void main(String[] args) throws Exception {
        // 1. rc49 moved the bar on top and the badge into it (Rc49FeedbackTest).
        check(AttributionLayout.stripInset(false) == 0, "the suggestions keep their whole height");

        // 2a–d, f. The shared vectors: each tap, then the arrow hides.
        String json = new String(Files.readAllBytes(Paths.get(args[0])), StandardCharsets.UTF_8);
        String cursor = field(json, "cursor");
        Matcher objects = Pattern.compile("\\{\"name\"[^\\n]*\\}").matcher(json);
        int cases = 0;
        while (objects.find()) {
            String object = objects.group(), name = field(object, "name"), text = field(object, "text"), selected = field(object, "selected");
            int at = text.indexOf(cursor);
            String before = text.substring(0, at), after = text.substring(at + cursor.length());
            List<String> expected = steps(object);
            if (selected != null) { check(!WordErase.available(before, after, selected) && expected.isEmpty(), name); cases++; continue; }
            for (String step : expected) {
                check(WordErase.available(before, after, ""), name + ": the arrow shows at " + before + cursor + after);
                String[] next = WordErase.apply(before, after); before = next[0]; after = next[1];
                check((before + cursor + after).equals(step), name + ": got " + before + cursor + after + ", expected " + step);
            }
            check(!WordErase.available(before, after, ""), name + ": the arrow hides at the end");
            cases++;
        }
        check(cases >= 20, "read " + cases + " cases");
        // Counts are UTF-16 units (InputConnection): a supplementary Han character is two.
        WordErase.Range wide = WordErase.range("𠀀", "", "");
        check(wide != null && wide.before == 2, "a supplementary character is erased whole");

        // 2e. A translation or a pick is reverted first, as in rc45; further taps go word by word.
        Field f = new Field(); f.before = "hola mundo";
        f.translate("hello world");
        check(f.arrow(), "shown after a translation");
        f.tap(); check(f.text().equals("hola mundo‸"), "first tap reverts the translation: " + f.text());
        f.tap(); check(f.text().equals("hola‸"), "then word by word: " + f.text());
        f.tap(); check(f.text().equals("‸") && !f.arrow(), "until the field is empty, then hidden");
        f = new Field(); f.before = "teh cat";
        f.pick("cat", "dog ");
        f.tap(); check(f.text().equals("teh cat‸"), "first tap reverts the pick: " + f.text());
        f.tap(); check(f.text().equals("teh‸"), "then the word: " + f.text());
        f = new Field(); f.before = "hola mundo"; f.translate("hello world"); f.pick("world", "World ");
        f.tap(); f.tap(); check(f.text().equals("hola mundo‸") && f.history.isEmpty(), "every step first, newest first: " + f.text());
        f.tap(); check(f.text().equals("hola‸"), "then words: " + f.text());
        // Typing after a pick ends the history (rc44), so the arrow erases the word being typed.
        f = new Field(); f.before = "teh cat"; f.pick("cat", "dog "); f.before += "ru";
        f.tap(); check(f.text().equals("teh dog‸") && f.history.isEmpty(), "typed on: the word is erased, not the pick undone: " + f.text());

        System.out.println("Rc45FeedbackTest: " + checks + " checks passed (" + cases + " word-erase cases from the shared vectors)");
    }
}
