package com.emili.adaptivekeyboard;

import java.util.*;

/** Owner, 15 Dec 2026: "let's add the suggested languages" (Indonesian, Ukrainian, Quechua, Guaraní here; Korean, Bengali and Urdu follow). */
public final class SecondBatchLanguagesTest {
    static int checks = 0;
    static void check(boolean ok, String what) { checks++; if (!ok) throw new AssertionError(what); }
    static Set<String> on(String... codes) { return new LinkedHashSet<>(Arrays.asList(codes)); }

    public static void main(String[] args) {
        for (String code : new String[]{"id", "uk", "qu", "gn"}) {
            check(Arrays.asList(LanguageEngine.AVAILABLE_CODES).contains(code) && Arrays.asList(LanguageEngine.CODES).contains(code), code + " is offered");
            check(LanguageEngine.keyboardOnly(code), code + " types before its pack is published");
            check(TranslationLanguages.CLOUD.contains(code), code + " has cloud phrase translation");
        }
        check(LanguageEngine.name("gn").equals("Guaraní") && LanguageEngine.fixedName("gn") && LanguageEngine.name("qu").equals("Quechua"), "Quechua and Guaraní keep their names");
        // Ukrainian: its own ЙЦУКЕН rows with і ї є and the apostrophe key; a Latin language beside it adds the script key.
        check(KeyboardLayout.alphabets(on("uk")).equals(Collections.singletonList(KeyboardLayout.UKRAINIAN_ALPHABET)), "Ukrainian alone is Ukrainian letters only");
        check(KeyboardLayout.alphabets(on("en", "uk")).equals(Arrays.asList(KeyboardLayout.LATIN_ALPHABET, KeyboardLayout.UKRAINIAN_ALPHABET)), "English and Ukrainian switch with the script key");
        check(KeyboardLayout.alphabets(on("ru", "uk")).equals(Arrays.asList(KeyboardLayout.CYRILLIC_ALPHABET, KeyboardLayout.UKRAINIAN_ALPHABET)), "Russian and Ukrainian each keep their rows");
        String[] rows = KeyboardLayout.letters("QWERTY", KeyboardLayout.UKRAINIAN_ALPHABET);
        String all = String.join("", rows);
        check(all.contains("і") && all.contains("ї") && all.contains("є") && all.contains("'") && !all.contains("ы") && !all.contains("э"), "Ukrainian rows: і ї є and the apostrophe, no ы э");
        check(rows[0].length() == 12 && rows[1].length() == 11 && rows[2].length() == 10, "Ukrainian rows are 12, 11 and 10 keys");
        check(LanguageEngine.accents("г", on("uk")).contains("ґ"), "ґ on long press of г");
        check(KeyboardLayout.alphabetLabel(KeyboardLayout.UKRAINIAN_ALPHABET).equals("ЇЄ"), "the script key names Ukrainian");
        String[][] keys = KeyboardLayout.keyRowsFor("QWERTY", KeyboardLayout.UKRAINIAN_ALPHABET, false);
        check(keys[2][0].equals("⇧") && keys[2][keys[2].length - 1].equals("⌫"), "shift and delete frame the last Ukrainian row");
        // Detection: one Cyrillic language on decides; with both, their own letters decide, shared letters go to the packs.
        check("uk".equals(LanguageDetector.cyrillicLanguage("привіт", on("en", "uk"))), "Ukrainian alone takes Cyrillic words");
        check("uk".equals(LanguageDetector.cyrillicLanguage("Привіт", on("ru", "uk"))) && "uk".equals(LanguageDetector.cyrillicLanguage("ґанок", on("ru", "uk"))), "і and ґ are Ukrainian");
        check("ru".equals(LanguageDetector.cyrillicLanguage("бы", on("ru", "uk"))) && "ru".equals(LanguageDetector.cyrillicLanguage("это", on("ru", "uk"))), "ы and э are Russian");
        check(LanguageDetector.cyrillicLanguage("мама", on("ru", "uk")) == null, "shared letters: the packs decide");
        check(LanguageDetector.cyrillicLanguage("мама", on("en")) == null, "no Cyrillic language on: no script evidence");
        // Quechua and Guaraní: the apostrophe key (p'acha, ka'u), ñ and Guaraní's nasal vowels.
        check(KeyboardLayout.apostropheKey(on("es", "qu")) && KeyboardLayout.apostropheKey(on("gn")) && !KeyboardLayout.apostropheKey(on("id")), "apostrophe key for Quechua and Guaraní only");
        check(LanguageEngine.accents("n", on("qu")).contains("ñ") && LanguageEngine.accents("y", on("gn")).contains("ỹ") && LanguageEngine.accents("e", on("gn")).contains("ẽ"), "ñ and the nasal vowels on long press");
        check(LanguageEngine.accents("g", on("gn")).equals("g̃") && LanguageEngine.letters("gg̃ñ").equals(Arrays.asList("g", "g̃", "ñ")) && LanguageEngine.accents("g", on("es")).isEmpty(), "Guaraní g̃ is one long-press choice");
        // Urdu: phonetic Arabic-script rows with ں ھ ے and Urdu ک ی (not Arabic ك ي); script detection beside Arabic.
        check(KeyboardLayout.alphabets(on("ur")).equals(Arrays.asList(KeyboardLayout.URDU_ALPHABET, KeyboardLayout.LATIN_ALPHABET)), "Urdu alone: Urdu letters, then Latin for romanized typing");
        check(KeyboardLayout.alphabets(on("en", "ur")).equals(Arrays.asList(KeyboardLayout.LATIN_ALPHABET, KeyboardLayout.URDU_ALPHABET)), "English and Urdu switch with the script key");
        String urdu = String.join("", KeyboardLayout.letters("QWERTY", KeyboardLayout.URDU_ALPHABET));
        check(urdu.contains("ں") && urdu.contains("ھ") && urdu.contains("ے") && urdu.contains("ک") && urdu.contains("ی") && !urdu.contains("ك") && !urdu.contains("ي"), "Urdu letters, not Arabic ك ي");
        check(LanguageEngine.accents("ت", on("ur")).contains("ٹ") && LanguageEngine.accents("ر", on("ur")).contains("ڑ") && LanguageEngine.accents("ا", on("ur")).contains("آ"), "ٹ ڑ آ on long press");
        check("ur".equals(LanguageDetector.arabicLanguage("میں", on("ar", "ur"))) && "ar".equals(LanguageDetector.arabicLanguage("مدرسة", on("ar", "ur"))), "Urdu and Arabic by their own letters");
        check(LanguageDetector.arabicLanguage("باب", on("ar", "ur")) == null && "ur".equals(LanguageDetector.arabicLanguage("باب", on("en", "ur"))), "shared letters: the packs decide; Urdu alone decides");
        check(LanguageEngine.keyboardOnly("ur") && TranslationLanguages.CLOUD.contains("ur"), "Urdu types before its pack, with cloud translation");
        // Korean: 2-beolsik jamo rows; jamo compose (HangulInput, checked by HangulInputTest); Hangul words are Korean evidence.
        check(KeyboardLayout.alphabets(on("en", "ko")).equals(Arrays.asList(KeyboardLayout.LATIN_ALPHABET, KeyboardLayout.HANGUL_ALPHABET)), "English and Korean switch with the script key");
        check(KeyboardLayout.alphabets(on("ko")).equals(Collections.singletonList(KeyboardLayout.HANGUL_ALPHABET)), "Korean alone is the Hangul keys");
        String[][] hangul = KeyboardLayout.keyRowsFor("QWERTY", KeyboardLayout.HANGUL_ALPHABET, false);
        check(hangul[0].length == 10 && hangul[1].length == 9 && hangul[2][0].equals("⇧") && hangul[2].length == 9, "Hangul rows 10, 9 and ⇧ + 7 + ⌫");
        check(LanguageEngine.keyboardOnly("ko") && TranslationLanguages.CLOUD.contains("ko") && KeyboardLayout.alphabetLabel(KeyboardLayout.HANGUL_ALPHABET).equals("한글"), "Korean is offered, with cloud translation");
        // Bengali: InScript in Bengali script; a vowel sign alone becomes the vowel; য় types letter + nukta; ৎ on long press of ত.
        check(KeyboardLayout.alphabets(on("en", "bn")).equals(Arrays.asList(KeyboardLayout.LATIN_ALPHABET, KeyboardLayout.BENGALI_ALPHABET)), "English and Bengali switch with the script key");
        check(KeyboardLayout.alphabets(on("bn")).equals(Arrays.asList(KeyboardLayout.BENGALI_ALPHABET, KeyboardLayout.LATIN_ALPHABET)), "Bengali alone: Bengali letters, then Latin");
        String[] bengali = KeyboardLayout.letters("QWERTY", KeyboardLayout.BENGALI_ALPHABET);
        check(bengali[0].length() == 11 && bengali[1].length() == 11 && bengali[2].length() == 8, "Bengali rows are single keys: 11, 11, 8");
        check(Bengali.shifted("ক").equals("খ") && Bengali.shifted("া").equals("আ") && Bengali.key("ৎ"), "Shift gives the second letters");
        check(Bengali.compose("", "া").text.equals("আ") && Bengali.compose("ক", "া").text.equals("া") && Bengali.compose("অ", "া").toString().equals("1:আ"), "vowel signs attach or become vowels");
        check(Bengali.compose("হ", "\u09DF").text.equals("\u09AF\u09BC") && Bengali.variants("ত").contains("ৎ"), "য় types its NFC spelling; ৎ on ত");
        check(Arrays.asList(KeyboardLayout.bottomRowFor(KeyboardLayout.BENGALI_ALPHABET, false, true)).contains(Devanagari.DANDA) && !Arrays.asList(KeyboardLayout.bottomRowFor(KeyboardLayout.BENGALI_ALPHABET, true, true)).contains(Devanagari.DANDA), "the danda takes the full stop's place on the Bengali letters");
        check(Bengali.key(Devanagari.DANDA) && Bengali.variants(Devanagari.DANDA).equals(Arrays.asList("॥", ".")) && Bengali.compose("কথা", Devanagari.DANDA).text.equals("।"), "the danda types itself; hold for ॥ and the full stop");
        // Pixel, 16 Dec 2026: Korean and Bengali opened on their Shift layer (tense consonants, independent vowels) at a sentence start.
        check(KeyboardLayout.secondLayerShift(KeyboardLayout.HANGUL_ALPHABET) && KeyboardLayout.secondLayerShift(KeyboardLayout.BENGALI_ALPHABET) && KeyboardLayout.secondLayerShift(KeyboardLayout.DEVANAGARI_ALPHABET) && KeyboardLayout.secondLayerShift(KeyboardLayout.THAI_ALPHABET), "Shift is a second layer in Korean, Bengali, Devanagari and Thai");
        check(!KeyboardLayout.secondLayerShift(KeyboardLayout.LATIN_ALPHABET) && !KeyboardLayout.secondLayerShift(KeyboardLayout.UKRAINIAN_ALPHABET) && !KeyboardLayout.secondLayerShift("cyrillic") && !KeyboardLayout.secondLayerShift(KeyboardLayout.URDU_ALPHABET), "Latin, Cyrillic and Ukrainian keep sentence capitals");
        check(LanguageEngine.keyboardOnly("bn") && TranslationLanguages.CLOUD.contains("bn"), "Bengali is offered, with cloud translation");
        // Indonesian is plain Latin.
        check(KeyboardLayout.alphabets(on("id")).equals(Collections.singletonList(KeyboardLayout.LATIN_ALPHABET)), "Indonesian uses the Latin letters");
        System.out.println("SecondBatchLanguagesTest: " + checks + " checks passed");
    }
}
