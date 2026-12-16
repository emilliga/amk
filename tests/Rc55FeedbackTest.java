package com.emili.adaptivekeyboard;

import java.util.*;

/** rc55 feedback (11 Dec 2026): the first ML Kit translation of a process runs alone (MlKitStart). */
public final class Rc55FeedbackTest {
    static int checks;
    static void check(boolean value, String message) { checks++; if (!value) throw new AssertionError(message); }

    public static void main(String[] args) {
        List<Runnable> timers = new ArrayList<>(); List<Long> delays = new ArrayList<>();
        MlKitStart gate = new MlKitStart((millis, action) -> { delays.add(millis); timers.add(action); });
        List<String> ran = new ArrayList<>();

        // Several translations asked for at once in a fresh process: only the first starts.
        gate.run(() -> ran.add("zh>en"));
        gate.run(() -> ran.add("zh>es"));
        gate.run(() -> ran.add("meaning"));
        check(ran.equals(Arrays.asList("zh>en")), "only the first translation starts: " + ran);
        check(gate.waiting() == 2 && !gate.started(), "the others wait");
        check(delays.equals(Collections.singletonList(MlKitStart.LIMIT_MS)), "one time limit is set, for the first");

        // When the first finishes, the others run in order, and later ones run at once.
        gate.done();
        check(ran.equals(Arrays.asList("zh>en", "zh>es", "meaning")), "the waiting ones run in order: " + ran);
        check(gate.started() && gate.waiting() == 0, "started, nothing waiting");
        gate.run(() -> ran.add("later"));
        check(ran.get(ran.size() - 1).equals("later") && timers.size() == 1, "later translations run at once, with no new time limit");
        gate.done(); gate.done();
        check(ran.size() == 4, "done() again changes nothing");

        // A first translation that never answers (a model waiting for Wi-Fi) cannot hold the rest forever.
        List<Runnable> limits = new ArrayList<>();
        MlKitStart stuck = new MlKitStart((millis, action) -> limits.add(action));
        List<String> order = new ArrayList<>();
        stuck.run(() -> order.add("download"));
        stuck.run(() -> order.add("next"));
        check(order.equals(Collections.singletonList("download")), "the second waits for the first");
        limits.get(0).run();
        check(order.equals(Arrays.asList("download", "next")) && stuck.started(), "the time limit releases the rest");

        // A waiting translation that asks for another while it runs does not deadlock or reorder.
        MlKitStart nested = new MlKitStart((millis, action) -> {});
        List<String> seen = new ArrayList<>();
        nested.run(() -> seen.add("first"));
        nested.run(() -> { seen.add("second"); nested.run(() -> seen.add("inner")); });
        nested.done();
        check(seen.equals(Arrays.asList("first", "second", "inner")), "nested requests run: " + seen);

        ranking();
        // Owner, 13 Dec 2026 ("Telex"): Vietnamese adds a Telex alphabet right after Latin; other languages are unchanged.
        check(KeyboardLayout.alphabets(Arrays.asList("en", "vi")).equals(Arrays.asList(KeyboardLayout.LATIN_ALPHABET, KeyboardLayout.TELEX_ALPHABET)), "vi adds Telex after Latin");
        check(!KeyboardLayout.alphabets(Arrays.asList("en", "es")).contains(KeyboardLayout.TELEX_ALPHABET), "no Telex without Vietnamese");
        check(KeyboardLayout.telex(KeyboardLayout.TELEX_ALPHABET) && !KeyboardLayout.composing(KeyboardLayout.TELEX_ALPHABET), "Telex composes words itself, not through the pinyin candidates");
        check(LanguageEngine.name("vi").equals("Vietnamese") && Arrays.asList(LanguageEngine.AVAILABLE_CODES).contains("vi"), "Vietnamese is offered");
        check(KeyboardLayout.alphabets(Arrays.asList("en", "ar")).equals(Arrays.asList(KeyboardLayout.LATIN_ALPHABET, KeyboardLayout.ARABIC_ALPHABET)), "ar adds the Arabic letters after Latin");
        check(KeyboardLayout.alphabets(Arrays.asList("ar")).equals(Arrays.asList(KeyboardLayout.ARABIC_ALPHABET, KeyboardLayout.LATIN_ALPHABET)), "Arabic alone keeps Latin letters reachable");
        check(KeyboardLayout.letters("qwerty", KeyboardLayout.ARABIC_ALPHABET)[1].contains("ل") && LanguageEngine.keyboardOnly("ar"), "Arabic keyboard works before its pack");
        check(KeyboardLayout.rows("Swedish")[1].endsWith("öä") && KeyboardLayout.rows("Icelandic")[2].endsWith("þ") && !Arrays.asList(KeyboardLayout.NAMES).contains("Danish"), "Nordic layouts keep their letters on the keys");
        // Owner, 16 Dec 2026: Customize keyboard offers QWERTY, QWERTZ and AZERTY; a Nordic language brings its own layout.
        check(Arrays.asList(KeyboardLayout.NAMES).equals(Arrays.asList("QWERTY", "QWERTZ", "AZERTY")), "three layouts offered");
        check(KeyboardLayout.effective("QWERTZ", Arrays.asList("es", "da")).equals("Danish") && KeyboardLayout.effective("AZERTY", Arrays.asList("is", "sv")).equals("Swedish") && KeyboardLayout.effective("AZERTY", Arrays.asList("fr")).equals("AZERTY"), "Nordic layout follows the language");
        check(KeyboardLayout.effective("Swedish", Arrays.asList("es")).equals("QWERTY") && KeyboardLayout.effective(null, null).equals("QWERTY"), "an old Nordic choice falls back to QWERTY");
        // Thai (owner, 12 Dec 2026): Kedmanee in four rows, Shift the second layer, the words split without spaces.
        check(KeyboardLayout.alphabets(Arrays.asList("th")).equals(Arrays.asList(KeyboardLayout.THAI_ALPHABET, KeyboardLayout.LATIN_ALPHABET)) && LanguageEngine.keyboardOnly("th") && LanguageEngine.name("th").equals("Thai"), "Thai alone keeps Latin letters reachable");
        String[][] thaiRows = KeyboardLayout.keyRowsFor("QWERTY", KeyboardLayout.THAI_ALPHABET, true);
        check(thaiRows.length == 5 && thaiRows[0].length == 12 && thaiRows[3][0].equals("⇧") && thaiRows[3][thaiRows[3].length - 1].equals("⌫") && thaiRows[2][2].equals("ก"), "Thai: four Kedmanee rows, Shift and delete on the last");
        check(ThaiText.shifted("ภ").equals("๓") && ThaiText.shifted("ะ").equals("ธ") && ThaiText.shifted("ด").equals("โ") && ThaiText.key("ั") && !ThaiText.key("a") && ThaiText.variants("ข").contains("ฃ"), "Thai Shift layer and ฃ on ข");
        check(LanguageDetector.thai("สวัสดี") && !LanguageDetector.thai("hello") && TranslationLanguages.CLOUD.contains("th"), "Thai script detection and cloud translation");
        // Nahuatl (owner, 13 Dec 2026): Latin letters with the Classical vowel macrons; cloud translation as Eastern Huasteca.
        check(LanguageEngine.keyboardOnly("nah") && LanguageEngine.name("nah").equals("Nahuatl") && LanguageEngine.accents("o", new HashSet<>(Arrays.asList("nah"))).contains("ō") && TranslationLanguages.CLOUD.contains("nah") && TranslationLanguages.onDeviceSource("nah") == null && KeyboardLayout.alphabets(Arrays.asList("nah")).equals(Arrays.asList(KeyboardLayout.LATIN_ALPHABET)), "Nahuatl: Latin letters, macrons, cloud only");
        // Yucatec Maya and K'iche' (owner, 13 Dec 2026): Latin letters with an apostrophe key before delete; cloud translation.
        String[][] maya = KeyboardLayout.withApostrophe(KeyboardLayout.keyRowsFor("QWERTY", KeyboardLayout.LATIN_ALPHABET, false));
        check(KeyboardLayout.apostropheKey(Arrays.asList("es", "yua")) && !KeyboardLayout.apostropheKey(Arrays.asList("es")) && maya[2][maya[2].length - 2].equals("'") && maya[2][maya[2].length - 1].equals("⌫"), "Maya: apostrophe key before delete");
        check(LanguageEngine.keyboardOnly("yua") && LanguageEngine.name("quc").equals("K'iche'") && LanguageEngine.fixedName("quc") && LanguageEngine.accents("a", new HashSet<>(Arrays.asList("yua"))).contains("á") && TranslationLanguages.CLOUD.contains("quc"), "Yucatec Maya and K'iche' offered");
        check(LanguageEngine.keyboardOnly("sv") && LanguageEngine.name("ca").equals("Valencian") && TranslationLanguages.onDeviceSource("nb").equals("no"), "Nordic and Valencian offered; Norwegian translates as no");
        check(Telex.compose("tooi").equals("tôi") && Telex.compose("nguwowif").equals("người"), "Telex composes");
        System.out.println(checks + " rc55 feedback checks passed");
    }

    /** A pack candidate as DictionaryStore builds it: the score from the rank, the rank kept. */
    static LanguageEngine.Suggestion w(String word, String lang, int rank, String typed) {
        return SuggestionRanking.ranked(rank, new LanguageEngine.Suggestion(word, lang, SuggestionRanking.score(word, typed, rank, 0, false), true));
    }
    static List<String> shown(String typed, LanguageEngine.Suggestion... items) {
        List<String> out = new ArrayList<>();
        for (LanguageEngine.Suggestion s : SuggestionRanking.matching(Arrays.asList(items), typed, 3)) out.add(s.word);
        return out;
    }

    /** Language test on the Pixel, 11 Dec 2026 (docs/language-test-2026-12-11.md). Ranks are the v9 packs'. */
    static void ranking() {
        // An accented spelling close in rank leads the letters as typed (Italian subtitles write "perche" as often as "perché").
        List<String> perche = shown("perche", w("perche", "it", 64, "perche"), w("perché", "it", 80, "perche"), w("perchè", "it", 397, "perche"));
        check(perche.get(0).equals("perché"), "perche → perché first: " + perche);
        // A much more common exact word keeps the lead: German "schon" (already) before "schön", Spanish "que" before "qué".
        check(shown("schon", w("schon", "de", 30, "schon"), w("schön", "de", 300, "schon")).get(0).equals("schon"), "schon stays first");
        check(shown("que", w("que", "es", 1, "que"), w("qué", "es", 100, "que")).get(0).equals("que"), "que stays first (3 letters)");
        // The typed letters lose the lead to a completion 100× more common in the same language.
        List<String> spasib = shown("спасиб", w("спасиб", "ru", 42422, "спасиб"), w("спасибо", "ru", 64, "спасиб"), w("спасибочки", "ru", 30000, "спасиб"));
        check(spasib.get(0).equals("спасибо"), "спасиб → спасибо first: " + spasib);
        List<String> horosh = shown("хорош", w("хорош", "ru", 1468, "хорош"), w("хорошо", "ru", 41, "хорош"), w("хороший", "ru", 300, "хорош"));
        check(horosh.get(0).equals("хорош"), "хорош (a word, 36× rarer) keeps the lead: " + horosh);
        // A misspelling 50× rarer than the best spelling of the same letters is hidden; the typed letters stay.
        List<String> koszonom = shown("koszonom", w("koszonom", "hu", 49575, "koszonom"), w("köszönöm", "hu", 64, "koszonom"), w("kőszőnőm", "hu", 54187, "koszonom"));
        check(koszonom.get(0).equals("köszönöm") && !koszonom.contains("kőszőnőm") && koszonom.contains("koszonom"), "kőszőnőm hidden: " + koszonom);
        List<String> prilis = shown("prilis", w("příliš", "cs", 410, "prilis"), w("přiliš", "cs", 44866, "prilis"), w("príliš", "cs", 52102, "prilis"));
        check(prilis.equals(Collections.singletonList("příliš")), "přiliš and príliš hidden: " + prilis);
        List<LanguageEngine.Suggestion> pair = Arrays.asList(w("agyamra", "hu", 16204, "agya"), w("ágyamra", "hu", 100810, "agya"));
        check(SuggestionRanking.withoutRareVariants(pair, "agya").size() == 2, "a real rare word 6× rarer stays (ágyamra)");
        // Typed in Latin letters, other scripts come after the Latin words, at most one.
        LanguageEngine.Suggestion housin = w("方針", "ja", 500, "hous"); housin.reading = "houshin";
        List<String> hous = shown("hous", housin, w("house", "en", 200, "hous"), w("houston", "es", 3000, "hous"));
        check(hous.get(0).equals("house") && hous.indexOf("方針") > hous.indexOf("houston"), "Latin words first: " + hous);
        LanguageEngine.Suggestion nao1 = w("闹", "zh-Hans", 900, "nao"), nao2 = w("鬧", "zh-Hant", 900, "nao"); nao1.reading = "nào"; nao2.reading = "nào";
        List<String> nao = shown("nao", w("não", "pt", 20, "nao"), nao1, nao2);
        check(nao.get(0).equals("não") && nao.size() == 2, "one other-script word at most: " + nao);
        List<String> naomi = shown("nao", w("não", "pt", 20, "nao"), nao1, nao2, w("naomi", "nl", 4000, "nao"));
        check(naomi.equals(Arrays.asList("não", "naomi", "闹")), "the language spread adds no other script before Latin words: " + naomi);
        check(SuggestionRanking.latinLetters("perche") && SuggestionRanking.latinLetters("Žółty") && !SuggestionRanking.latinLetters("方針") && !SuggestionRanking.latinLetters("спасибо") && !SuggestionRanking.latinLetters("123"), "Latin letters");
        // A Cyrillic prefix keeps Cyrillic order untouched.
        check(shown("при", w("привет", "ru", 99, "при")).get(0).equals("привет"), "Cyrillic unaffected");
    }
}
