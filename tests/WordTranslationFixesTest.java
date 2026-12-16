package com.emili.adaptivekeyboard;

import java.util.*;

/**
 * The owner's word-translation report (3 Dec 2026, rc44 on a Pixel, Hungarian sentences): "semmenyit like it's a word
 * that exists in the other languages and lenni show as german". ios/Tests/AMKCoreTests.swift
 * (testWordTranslationFixes) mirrors it.
 */
public final class WordTranslationFixesTest {
    static int checks;
    static void check(boolean value, String message) { checks++; if (!value) throw new AssertionError(message); }

    /** The suggestions DictionaryStore.suggest builds (SuggestionRanking.ranked keeps the rank) for a typed prefix, with each pack's real rank and the detected language. */
    static List<LanguageEngine.Suggestion> candidates(String prefix, String detected, Object[][] rows) {
        List<LanguageEngine.Suggestion> list = new ArrayList<>();
        for (Object[] r : rows) {
            String word = (String) r[0], code = (String) r[1]; int rank = (Integer) r[2], context = (Integer) r[3];
            list.add(SuggestionRanking.ranked(rank, new LanguageEngine.Suggestion(word, code, SuggestionRanking.score(word, prefix, rank, context, code.equals(detected)), false)));
        }
        return list;
    }
    static LanguageEngine.Suggestion shown(List<LanguageEngine.Suggestion> list, String prefix, String word) {
        for (LanguageEngine.Suggestion s : SuggestionRanking.matching(list, prefix, 3)) if (s.word.equals(word)) return s;
        return null;
    }

    public static void main(String[] args) {
        // 1. An echoed machine translation is no translation: the chip shows "—" (AdaptiveIme.translateMissingWord).
        check(MachineTranslation.usable("semennyit", "semennyit", "semennyit") == null, "the word itself");
        check(MachineTranslation.usable("semennyit", "semennyit", "Semennyit.") == null && MachineTranslation.usable("semennyit", "semennyit", " semennyit ") == null, "case, punctuation and spaces");
        check(MachineTranslation.usable("Lenni", "lenni", "lénni") == null, "accents, and the lemma that was sent");
        check(MachineTranslation.usable("你好", "你好", "你好") == null && MachineTranslation.usable("x", "x", "") == null && MachineTranslation.usable("x", "x", null) == null, "Hanzi, empty, none");
        check("ser".equals(MachineTranslation.usable("lenni", "lenni", "ser")) && "sein".equals(MachineTranslation.usable("lenni", "lenni", " sein ")), "a real translation is shown");
        check("Budapest".equals(MachineTranslation.usable("budapesti", "budapesti", "Budapest")), "a different word that starts the same is still a translation");

        // 2. "Szeretnek szép lenn": Hungarian lenni (rank 198) and German lenni (rank 86,390), read de before hu.
        Object[][] lenni = {{"lenni", "de", 86390, 0}, {"lenne", "de", 120000, 0}, {"lenni", "hu", 198, 2}, {"lenne", "hu", 900, 2}};
        check("hu".equals(shown(candidates("lenn", "hu", lenni), "lenn", "lenni").language), "Hungarian detected: lenni is hu (it was de before the fix)");
        check("hu".equals(shown(candidates("lenn", null, lenni), "lenn", "lenni").language), "nothing detected: lenni is hu");
        check("hu".equals(shown(candidates("lenn", "de", lenni), "lenn", "lenni").language), "even German detected: a rank of 86,390 never beats a known word");
        check(shown(candidates("lenn", "hu", lenni), "lenn", "lenni").rank == 198, "the shown word keeps the known rank");
        // Both known: the detected sentence language, then the rank, decide (no change from before).
        Object[][] kind = {{"kind", "de", 300, 0}, {"kind", "en", 500, 0}};
        check("en".equals(shown(candidates("kin", "en", kind), "kin", "kind").language) && "de".equals(shown(candidates("kin", "de", kind), "kin", "kind").language), "two known words: the sentence language");
        check("de".equals(shown(candidates("kin", null, kind), "kin", "kind").language), "two known words, nothing detected: the more frequent");
        check(SuggestionRanking.tier(198) == 2 && SuggestionRanking.tier(-1) == 1 && SuggestionRanking.tier(LanguageDetector.KNOWN_RANK) == 0, "known, unranked, rare");
        // 3. v9 verb-form lemmas sharing a fold (utálunk → utál, utalunk → utal): the spelling-before-fold contract,
        // tested against the shared docs/form-lemma-order-vectors.json in FormLemmaOrderTest.
        System.out.println("WordTranslationFixesTest: " + checks + " checks passed");
    }
}
