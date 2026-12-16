package com.emili.adaptivekeyboard;

/**
 * The owner's open requests cleared in rc54 (8-10 Dec 2026): the Owl in long notes translates the sentence around
 * the cursor, Rate AMK waits for real use, and adding a language extends the offline library. ios/Tests/AMKCoreTests.swift mirrors both
 * (testLongNotesTranslateTheSentenceAroundTheCursor, testRatePromptWaitsForRealUse).
 */
public final class Rc54FeedbackTest {
    static int checks;
    static void check(boolean value, String message) { checks++; if (!value) throw new AssertionError(message); }
    static String repeat(String s, int n) { StringBuilder b = new StringBuilder(); for (int i = 0; i < n; i++) b.append(s); return b.toString(); }

    public static void main(String[] args) {
        // 1. Owner, 9 Dec 2026: "Sometimes is showing select the text to translate. instead of just translating".
        String filler = repeat("Una frase larga de relleno. ", 40);
        PhraseContext inside = PhraseContext.capture(filler + "Me gusta mucho ", "este libro. " + filler, "");
        check(inside != null && inside.partial && inside.text.equals("Me gusta mucho este libro."), "the sentence the cursor is in");
        check(inside.headLength == "Me gusta mucho ".length() && inside.tailLength == "este libro.".length(), "deletes only that sentence");
        PhraseContext ended = PhraseContext.capture(filler + "Hoy hace sol. ", "", "");
        check(ended != null && ended.text.equals("Hoy hace sol. ") && ended.tailLength == 0, "just after a full stop: the sentence just written");
        check(ended.sentenceReplacement("It is sunny.").equals("It is sunny. "), "keeps the space that followed it");
        PhraseContext line = PhraseContext.capture(filler + "Lista\nleche y pan", "\nhuevos" + filler, "");
        check(line != null && line.text.equals("leche y pan"), "a line break ends a sentence");
        check(PhraseContext.capture(filler + "Hola", ".", "") == null, "one word is not a phrase");
        String huge = repeat("Otra frase muy larga. ", 120);
        PhraseContext beyond = PhraseContext.capture(huge + "Dos palabras", "", "");
        check(beyond != null && beyond.text.equals("Dos palabras"), "past the 2048-character window too");
        PhraseContext.Undo undo = inside.sentenceUndo("I really like this book.", filler + "I really like this book.", " " + filler);
        check(undo != null && undo.partial && undo.original.equals("Me gusta mucho este libro.") && undo.translatedLength == "I really like this book.".length(), "a translated sentence can be undone");
        check(undo.matches(filler + "I really like this book.", " " + filler, ""), "undo only while the text is unchanged");
        check(inside.sentenceUndo("Other text", filler + "I really like this book.", "") == null, "no undo if the field doesn't show the translation");
        PhraseContext shortNote = PhraseContext.capture("Hola. ", "Qué tal", "");
        check(shortNote != null && !shortNote.partial, "a short note is still translated whole");

        // 2. Owner, 8 Dec 2026: "Add the Rate AMK". Five days and real use; at most three times, 120 days apart.
        long day = RatePrompt.DAY;
        RatePrompt state = new RatePrompt();
        check(!state.due(0), "never before any use");
        for (int i = 0; i < 19; i++) state.used(i, true);
        check(!state.due(6 * day), "19 picks are not enough");
        state.used(20, true);
        check(!state.due(4 * day), "not before five days");
        check(state.due(5 * day), "due after five days and 20 picks");
        state.asked(5 * day);
        check(!state.due(100 * day) && state.due(125 * day), "120 days apart");
        state.asked(125 * day).asked(250 * day);
        check(!state.due(1000 * day), "never more than three times");
        RatePrompt opened = new RatePrompt();
        for (int i = 0; i < 5; i++) opened.used(i * day, false);
        check(opened.due(5 * day), "five app openings count too");
        // 3. Android queue, "Faster offline-library update": add only the new packs when nothing else changed.
        java.util.List<String> added = LibraryBuild.additions("b1", "de-v9.sqlite;en-v9.sqlite;", "b1", "de-v9.sqlite;en-v9.sqlite;hu-v9.sqlite;");
        check(added != null && added.equals(java.util.Arrays.asList("hu-v9.sqlite")), "one new language is added on its own");
        check(LibraryBuild.additions("b1", "de-v9.sqlite;en-v9.sqlite;", "b1", "en-v9.sqlite;") == null, "a removal is not an addition");
        LibraryBuild.Changes removal = LibraryBuild.changes("b1", "de-aa11.sqlite;en-bb22.sqlite;", "b1", "en-bb22.sqlite;");
        check(removal != null && removal.added.isEmpty() && removal.removed.equals(java.util.Arrays.asList("de")), "a removal updates in place");
        LibraryBuild.Changes both = LibraryBuild.changes("b1", "de-aa11.sqlite;en-bb22.sqlite;", "b1", "en-bb22.sqlite;hu-cc33.sqlite;");
        check(both != null && both.added.equals(java.util.Arrays.asList("hu-cc33.sqlite")) && both.removed.equals(java.util.Arrays.asList("de")), "add and remove together");
        check(LibraryBuild.changes("b1", "de-aa11.sqlite;", "b1", "de-ff99.sqlite;") == null, "an updated pack rebuilds in full");
        check(LibraryBuild.code("zh-Hant-0123abcd.sqlite").equals("zh-Hant"), "codes may contain a dash");
        check(LibraryBuild.additions("b1", "de-v8.sqlite;", "b1", "de-v9.sqlite;hu-v9.sqlite;") == null, "an updated pack rebuilds");
        check(LibraryBuild.additions("b0", "de-v9.sqlite;", "b1", "de-v9.sqlite;hu-v9.sqlite;") == null, "new bundled assets rebuild");
        check(LibraryBuild.additions(null, null, "b1", "de-v9.sqlite;") == null, "a library from before rc54 rebuilds");
        check(LibraryBuild.additions("b1", "de-v9.sqlite;", "b1", "de-v9.sqlite;") == null, "nothing new: nothing to add");
        // 4. Owner, 11 Dec 2026: Chinese words show their pinyin; a word with no reading of its own is read character by character.
        java.util.Map<String, String> chars = new java.util.HashMap<>();
        chars.put("学", "xué"); chars.put("习", "xí"); chars.put("中", "zhōng");
        check(ChineseInput.composedReading("学习", chars::get).equals("xué xí"), "composed from its characters");
        check(ChineseInput.composedReading("中文", chars::get).isEmpty(), "no partial reading when a character is missing");
        check(ChineseInput.composedReading("学a", chars::get).isEmpty(), "only all-Hanzi words");
        System.out.println(checks + " rc54 feedback checks passed");
    }
}
