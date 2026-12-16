package com.emili.adaptivekeyboard;

import java.util.*;

/**
 * Owner, 1 Dec 2026: paragraphs naming a never_target slur are dropped from origins and meanings.
 * The "good" and "genau" texts are the bundled English and German origins (assets/bundled-dictionary.json).
 */
public final class SensitiveTermsTest {
    static int checks;
    static void check(boolean value, String message) { checks++; if (!value) throw new AssertionError(message); }

    public static void main(String[] args) {
        String slur = SensitiveTerms.NEVER_TARGET.get(0);
        // The good case: the snowclone paragraph goes, the real etymology stays.
        String good = "Coined in reference to the phrase the only good " + slur + " is a dead " + slur + ", a popular saying among white supremacists.\n\n"
            + "From English dialectal, from Middle English *goden, of North Germanic origin.";
        check(SensitiveTerms.mentions(good), "the saying is found");
        check(SensitiveTerms.clean(good).equals("From English dialectal, from Middle English *goden, of North Germanic origin."), "only the real etymology remains: " + SensitiveTerms.clean(good));
        // Whole words only: genau's origin quotes "niggardly", which must still show; neues quotes Low German "Nigges".
        String genau = "From Middle High German genoue. Compare English niggardly (“stingy”) and niggle.";
        check(!SensitiveTerms.mentions(genau) && SensitiveTerms.clean(genau).equals(genau), "niggardly is not a match");
        check(!SensitiveTerms.mentions("compare Low German Nigges (Paderbornisch)"), "Nigges is not a match");
        // Case, punctuation, plurals and every listed term; hyphenated compounds count too.
        for (String term : SensitiveTerms.NEVER_TARGET) {
            check(SensitiveTerms.mentions("“" + term.toUpperCase(Locale.ROOT) + "”"), "upper case, quoted: " + term);
            check(SensitiveTerms.mentions("the " + term + "s said"), "plural: " + term);
            check(SensitiveTerms.mentions(term + "-lover"), "hyphenated: " + term);
        }
        check(SensitiveTerms.NEVER_TARGET.size() == 3, "the reviewed list (G10 compares it with docs/sensitive-terms.json)");
        // Nothing left: "" so the panel shows its fallback (Search on Wiktionary).
        check(SensitiveTerms.clean("the only good " + slur + " is a dead " + slur).isEmpty(), "empty after the filter");
        check(SensitiveTerms.clean("A\n" + slur + "\n\nB").equals("A\n\nB") && SensitiveTerms.clean("A\n\n" + slur + "\n\nB").equals("A\n\nB"), "no runs of blank lines are left");
        check(SensitiveTerms.clean(null).isEmpty() && SensitiveTerms.clean("plain").equals("plain"), "null and clean text");
        // Meanings: a definition naming a term is never chosen; the others are.
        List<MeaningText.Item> items = new ArrayList<>();
        Map<String, String> bad = new HashMap<>(); bad.put("en", "(offensive) A " + slur + "."); items.add(new MeaningText.Item(bad));
        Map<String, String> fine = new HashMap<>(); fine.put("en", "Acting in the way society approves of."); items.add(new MeaningText.Item(fine));
        MeaningText.Shown shown = MeaningText.choose(items, "en", "en", Collections.singleton("good"));
        check(shown.texts.equals(Collections.singletonList("Acting in the way society approves of.")) && shown.items.equals(Collections.singletonList(1)), "meaning lines are filtered: " + shown.texts);
        check(MeaningText.choose(items.subList(0, 1), "en", "en", Collections.singleton("good")).empty(), "only a slur definition: nothing to show");
        System.out.println("SensitiveTermsTest: " + checks + " checks passed");
    }
}
