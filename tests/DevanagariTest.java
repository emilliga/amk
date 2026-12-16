package com.emili.adaptivekeyboard;

import java.util.*;

/**
 * Hindi and Sanskrit with a Devanagari keyboard (owner, 1 Dec 2026). The InScript layout and its Shift layer,
 * long-press options, vowel-sign composition, the danda, Sanskrit as a language, and its translation message.
 * ios/Tests/AMKCoreTests.swift (testDevanagariKeyboard) mirrors it.
 */
public final class DevanagariTest {
    static int checks;
    static void check(boolean value, String message) { checks++; if (!value) throw new AssertionError(message); }
    static String apply(String before, String key) { Devanagari.Edit e = Devanagari.compose(before, key); return before.substring(0, before.length() - e.delete) + e.text; }
    static String type(String... keys) { String text = ""; for (String key : keys) text = apply(text, key); return text; }

    public static void main(String[] args) {
        // 1. The layout: InScript's letter rows, 11 + 11 + 8, a Shift layer on the same keys, the danda by the space.
        check(Devanagari.ROWS[0].length() == 11 && Devanagari.ROWS[1].length() == 11 && Devanagari.ROWS[2].length() == 8, "11 + 11 + 8 keys");
        for (int i = 0; i < 3; i++) check(Devanagari.ROWS[i].length() == Devanagari.SHIFT_ROWS[i].length(), "every key has a Shift character, row " + i);
        Set<Character> all = new HashSet<>();
        for (String row : Devanagari.ROWS) for (char c : row.toCharArray()) check(all.add(c), "no key twice: " + c);
        for (String row : Devanagari.SHIFT_ROWS) for (char c : row.toCharArray()) check(all.add(c), "no key twice: " + c);
        check(Devanagari.ROWS[1].startsWith("ोे्िु") && Devanagari.ROWS[1].endsWith("परकतचट"), "InScript home row: vowel signs left, consonants right");
        check(Devanagari.shifted("ा").equals("आ") && Devanagari.shifted("ि").equals("इ") && Devanagari.shifted("क").equals("ख") && Devanagari.shifted("ब").equals("भ")
            && Devanagari.shifted("ल").equals("ळ") && Devanagari.shifted("स").equals("श") && Devanagari.shifted("ृ").equals("ऋ") && Devanagari.shifted("य").equals("ः"), "Shift: independent vowels and aspirates on the same key");
        check(Devanagari.shifted("1").equals("1") && Devanagari.shifted(null) == null, "other keys unchanged");
        check(Devanagari.key("्") && Devanagari.key("ि") && Devanagari.key("आ") && Devanagari.key("।") && !Devanagari.key("a") && !Devanagari.key("क्ष"), "Devanagari keys");
        // Every letter of Hindi's alphabet is on a key or a long-press.
        Set<String> reachable = new HashSet<>();
        for (String row : Devanagari.ROWS) for (char c : row.toCharArray()) { String k = String.valueOf(c); reachable.add(k); reachable.addAll(Devanagari.variants(k, true)); reachable.add(Devanagari.shifted(k)); reachable.addAll(Devanagari.variants(Devanagari.shifted(k), true)); }
        for (char c : "अआइईउऊऋएऐओऔकखगघङचछजझञटठडढणतथदधनपफबभमयरलवशषसहळािीुूृेैोौंःँ्ॉ".toCharArray()) check(reachable.contains(String.valueOf(c)), "reachable: " + c);
        String[][] rows = KeyboardLayout.keyRowsFor("QWERTY", KeyboardLayout.DEVANAGARI_ALPHABET, true);
        check(String.join("", rows[0]).equals(Devanagari.ROWS[0]) && rows[2][0].equals("⇧") && rows[2][rows[2].length - 1].equals("⌫") && rows[2].length == 10, "the rows on screen");
        check(Arrays.asList(KeyboardLayout.bottomRowFor(KeyboardLayout.DEVANAGARI_ALPHABET, false, true)).contains("।") && !Arrays.asList(KeyboardLayout.bottomRowFor(KeyboardLayout.DEVANAGARI_ALPHABET, false, true)).contains("."), "the danda takes the full stop's place");
        check(Arrays.asList(KeyboardLayout.bottomRowFor(KeyboardLayout.LATIN_ALPHABET, false, true)).contains(".") && Arrays.asList(KeyboardLayout.bottomRowFor(KeyboardLayout.DEVANAGARI_ALPHABET, true, true)).contains("."), "Latin letters and symbols keep the full stop");
        check(KeyboardLayout.alphabetLabel(KeyboardLayout.DEVANAGARI_ALPHABET).equals("अआ") && KeyboardLayout.alphabetName(KeyboardLayout.DEVANAGARI_ALPHABET).equals("Devanagari letters"), "script key label and name");

        // Long-press: nukta forms, conjuncts, digits, danda, ॐ; Sanskrit adds the avagraha, vocalic r/l and Vedic accents.
        check(Devanagari.variants("क", false).equals(Arrays.asList("क़", "क्ष", "क्र")), "क: क़, क्ष, क्र");
        check(Devanagari.variants("ग", false).equals(Arrays.asList("८", "ग़")), "ग: its top-row digit, then ग़");
        check(Devanagari.variants("ज", false).contains("ज़") && Devanagari.variants("ज", false).contains("ज्ञ") && Devanagari.variants("ड", false).contains("ड़") && Devanagari.variants("ढ", false).contains("ढ़") && Devanagari.variants("फ", false).contains("फ़"), "nukta forms");
        check(Devanagari.variants("ौ", false).get(0).equals("१") && Devanagari.variants("औ", false).get(0).equals("१") && Devanagari.variants("ड", false).get(0).equals("ड़") && Devanagari.variants("3", false).equals(Collections.singletonList("३")), "Devanagari digits on the top row (both layers) and on digit keys");
        check(Devanagari.variants("।", false).equals(Arrays.asList("॥", "ॐ", ".")) && Devanagari.variants("ो", false).contains("ॐ"), "danda, double danda, ॐ");
        check(Devanagari.variants("।", true).contains("ऽ") && !Devanagari.variants("।", false).contains("ऽ") && Devanagari.variants("ा", true).contains("ऽ"), "avagraha for Sanskrit");
        check(Devanagari.variants("ऋ", true).containsAll(Arrays.asList("ॠ", "ऌ", "ॡ")) && Devanagari.variants("ृ", true).contains("ॄ") && Devanagari.variants("ृ", false).isEmpty(), "vocalic letters for Sanskrit only");
        check(Devanagari.variants("्", true).equals(Arrays.asList("॑", "॒")) && Devanagari.variants("्", false).isEmpty(), "udātta and anudātta on the virama for Sanskrit");
        check(Devanagari.variants("ं", true).containsAll(Arrays.asList("ँ", "ः", "़", "॑")), "candrabindu, visarga, nukta");

        // Composition: vowel signs join consonants; alone they are the independent vowel; अ + ा is आ.
        check(type("न", "म", "स", "्", "त", "े").equals("नमस्ते"), "नमस्ते from InScript keys");
        check(type("ि", "क").equals("इक") && type("ा").equals("आ") && type("क", "ा").equals("का") && type("ज", "़", "ि").equals("ज़ि"), "vowel signs");
        check(apply("घर ", "ो").equals("घर ओ") && apply("अ", "ा").equals("आ") && apply("अ", "ो").equals("ओ") && apply("अ", "ि").equals("अइ"), "after a space or अ");
        check(apply("क", "ृ").equals("कृ") && apply("", "ृ").equals("ऋ") && apply("", "ॉ").equals("ऑ"), "ृ and ॉ");
        check(apply("क", "्").equals("क्") && apply("क", "।").equals("क।") && apply("", "क").equals("क"), "other keys as typed");

        // Backspace removes a vowel sign alone; whole words still go together.
        check(DeletionUnit.length("कि") == 1 && DeletionUnit.length("क्") == 1 && DeletionUnit.length("क") == 1 && DeletionUnit.length("é") == 1 && DeletionUnit.length("é") == 2, "vowel sign, virama, consonant; Latin marks unchanged");
        check(DeletionUnit.wordLength("नमस्ते ") == 7, "a whole word");
        check(SuggestionEdit.closingPunctuation("।") && SuggestionEdit.closingPunctuation("॥"), "the danda closes like a full stop");
        check(WordLearner.isSeparator("।") && WordLearner.isSeparator("॥") && WordContext.isLetter("ि".codePointAt(0)) && WordContext.isLetter("्".codePointAt(0)), "the learner: vowel signs are part of a word, the danda ends it");
        WordLearner learner = new WordLearner(); String text = "";
        for (String key : new String[]{"न", "म", "स", "्", "त", "े"}) { learner.letter(key, text); text = apply(text, key); }
        learner.separator(text);
        check(text.equals("नमस्ते") && "नमस्ते".equals(learner.confirm()), "a Devanagari word typed key by key reaches the learner whole");

        // 2. Alphabets: Devanagari for Hindi and Sanskrit; romanized input stays on the Latin letters.
        check(KeyboardLayout.alphabets(Arrays.asList("hi")).equals(Arrays.asList("devanagari", "latin")), "Hindi alone: Devanagari first, romanized second");
        check(KeyboardLayout.alphabets(Arrays.asList("sa")).equals(Arrays.asList("devanagari", "latin")), "Sanskrit: IAST/ITRANS on the Latin letters");
        check(KeyboardLayout.alphabets(Arrays.asList("en", "hi", "sa")).equals(Arrays.asList("latin", "devanagari")), "English and Hindi: Latin, then Devanagari");
        check(KeyboardLayout.alphabets(Arrays.asList("ru")).equals(Arrays.asList("cyrillic")) && KeyboardLayout.alphabets(Arrays.asList("en")).equals(Arrays.asList("latin")) && KeyboardLayout.alphabets(Arrays.asList("hi", "ru")).equals(Arrays.asList("devanagari", "cyrillic", "latin")), "other languages unchanged");
        check(KeyboardLayout.scriptKey(Arrays.asList("hi")) && !KeyboardLayout.cyrillicOnly(Arrays.asList("hi")), "a script key with Hindi alone");
        check(LanguageEngine.searchKey("saṃskṛtam").equals("samskrtam") && LanguageEngine.searchKey("namaste").equals("namaste"), "IAST readings fold to plain letters");

        // Detection: Devanagari is Hindi or Sanskrit evidence; avagraha and Vedic accents are Sanskrit.
        LanguageDetector.Ranks none = (code, word) -> -1, sanskritWord = (code, word) -> "sa".equals(code) && word.equals("अहम्") ? 50 : -1;
        Set<String> both = new LinkedHashSet<>(Arrays.asList("en", "hi", "sa"));
        check("hi".equals(Devanagari.language("नमस्ते", both, none)) && "sa".equals(Devanagari.language("सोऽहम्", both, none)) && "sa".equals(Devanagari.language("अहम्", both, sanskritWord)), "Hindi by default, Sanskrit by marks or pack");
        check("sa".equals(Devanagari.language("नमस्ते", Arrays.asList("en", "sa"), none)) && Devanagari.language("नमस्ते", Arrays.asList("en"), none) == null, "only the Devanagari language on");
        check(Devanagari.hasDevanagari("नमस्ते") && !Devanagari.hasDevanagari("ि") && !Devanagari.hasDevanagari("hello"), "Devanagari letters");
        check(LanguageDetector.phrase("नमस्ते।").equals("नमस्ते ") && LanguageDetector.phrase("ॐ॥").equals("ॐ "), "the danda ends a phrase");
        check(LanguageDetector.recentWords("यह अच्छा है। नमस्ते दोस्त ").equals(Arrays.asList("नमस्ते", "दोस्त")), "the danda ends a sentence");

        // 3. Sanskrit as a language: codes, names, offered without its pack, cloud only.
        List<String> codes = Arrays.asList(LanguageEngine.CODES);
        check(codes.contains("sa") && LanguageEngine.name("sa").equals("Sanskrit") && LanguageEngine.fixedName("sa"), "Sanskrit code and name");
        check(Arrays.asList(LanguageEngine.AVAILABLE_CODES).containsAll(Arrays.asList("hi", "sa")), "Hindi and Sanskrit offered");
        check(LanguageEngine.keyboardOnly("sa") && !LanguageEngine.keyboardOnly("hi"), "Sanskrit works before its pack");
        check(TranslationLanguages.onDeviceSource("sa") == null && TranslationLanguages.onDeviceTarget("sa") == null && "sa".equals(TranslationLanguages.cloud("sa")) && TranslationLanguages.CLOUD.contains("sa"), "Sanskrit: cloud, not ML Kit");
        check(TranslationLanguages.onDeviceSource("hi").equals("hi") && TranslationLanguages.unavailable("hi", "en", false) == null, "Hindi still on-device");
        check(TranslationLanguages.SANSKRIT.equals(TranslationLanguages.unavailable("sa", "en", false)) && TranslationLanguages.SANSKRIT.equals(TranslationLanguages.unavailable("es", "sa", false)), "the Sanskrit message, either direction");
        check(TranslationLanguages.unavailable("sa", "en", true) == null && CloudPolicy.supportedPair("sa", "hi"), "with cloud translation on, Sanskrit translates");
        check(TranslationLanguages.SANSKRIT.contains("Sanskrit") && TranslationLanguages.SANSKRIT.contains("on-device") && TranslationLanguages.SANSKRIT.contains("Allow cloud translation"), "a clear message");
        System.out.println("DevanagariTest: " + checks + " checks passed");
    }
}
