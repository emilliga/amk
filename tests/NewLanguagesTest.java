package com.emili.adaptivekeyboard;

import java.util.*;

/** P6 item 13: Russian, Polish, Dutch and Czech: names, layouts, accents, detection and typo fixes. */
public final class NewLanguagesTest {
    static int checks;
    static void check(boolean value, String message) { checks++; if (!value) throw new AssertionError(message); }
    static Set<String> set(String... codes) { return new LinkedHashSet<>(Arrays.asList(codes)); }

    public static void main(String[] args) {
        // Language lists: appended, so existing positions are unchanged.
        List<String> available = Arrays.asList(LanguageEngine.AVAILABLE_CODES);
        check(available.containsAll(Arrays.asList("ru", "pl", "nl", "cs", "el", "la", "zh-Hans", "zh-Hant", "hi", "sa", "ja", "vi", "ar", "sv", "nb", "da", "is", "ca", "th", "nah", "yua", "quc", "id", "uk", "qu", "gn", "ur", "ko", "bn")) && available.size() == 37, "the new languages and Chinese (item 24): " + available);
        check(Arrays.asList(LanguageEngine.CODES).subList(0, 14).equals(Arrays.asList("es", "en", "de", "fr", "it", "hu", "pt", "tr", "zh-Hans", "zh-Hant", "ja", "ja-Hira", "ja-Kana", "hi")), "earlier codes keep their positions");
        check(LanguageEngine.CODES.length == LanguageEngine.NAMES.length, "a name for every code");
        check(LanguageEngine.name("ru").equals("Russian") && LanguageEngine.name("pl").equals("Polish") && LanguageEngine.name("nl").equals("Dutch") && LanguageEngine.name("cs").equals("Czech"), "English names by code");
        check(LanguageEngine.name("tr").equals("Turkish") && LanguageEngine.name("xx").equals("xx"), "existing names and unknown codes");
        check(!LanguageEngine.fixedName("ru") && LanguageEngine.fixedName("zh-Hans") && LanguageEngine.fixedName("ja-Kana") && LanguageEngine.fixedName("hi"), "new names are localized by the system locale");
        check(CloudPolicy.supportedPair("ru", "en") && CloudPolicy.supportedPair("pl", "cs") && CloudPolicy.supportedPair("nl", "es"), "Owl cloud translation covers the new languages");

        // Accents on long press.
        check(LanguageEngine.accents("a", set("pl")).equals("ą") && LanguageEngine.accents("z", set("pl")).equals("źż") && LanguageEngine.accents("l", set("pl")).equals("ł"), "Polish letters");
        check(LanguageEngine.accents("e", set("cs")).equals("éě") && LanguageEngine.accents("u", set("cs")).equals("úů") && LanguageEngine.accents("r", set("cs")).equals("ř") && LanguageEngine.accents("d", set("cs")).equals("ď"), "Czech letters");
        check(LanguageEngine.accents("е", set("ru")).equals("ё") && LanguageEngine.accents("ь", set("ru")).equals("ъ"), "Russian ё and ъ");
        check(LanguageEngine.accents("e", set("nl")).contains("ë") && LanguageEngine.accents("i", set("nl")).contains("ï"), "Dutch ë and ï");
        check(LanguageEngine.accents("a", set("pl", "cs")).equals("ąá"), "Polish and Czech together");

        // Layouts: Cyrillic ЙЦУКЕН and the script key.
        check(String.join("", KeyboardLayout.CYRILLIC).length() == 31 && String.join("", KeyboardLayout.CYRILLIC).contains("й") && !String.join("", KeyboardLayout.CYRILLIC).contains("ё"), "31 Cyrillic keys, ё on long press");
        String[][] cyr = KeyboardLayout.keyRows("QWERTY", true, true);
        check(cyr[0].length == 11 && cyr[1].length == 11 && cyr[2].length == 11 && cyr[2][0].equals("⇧") && cyr[2][10].equals("⌫"), "ЙЦУКЕН rows with shift and backspace");
        check(Arrays.asList(cyr[3]).equals(Arrays.asList("123", KeyboardLayout.SCRIPT, "☺", ",", "space", ".", "↵")), "script key after 123");
        check(Arrays.asList(KeyboardLayout.keyRows("QWERTY")[3]).equals(Arrays.asList(KeyboardLayout.bottomRow(false))), "no script key by default");
        check(KeyboardLayout.scriptKey(set("ru", "en")) && !KeyboardLayout.scriptKey(set("ru")) && !KeyboardLayout.scriptKey(set("en", "pl")), "script key only with Russian and a Latin language");
        check(KeyboardLayout.cyrillicOnly(set("ru")) && !KeyboardLayout.cyrillicOnly(set("ru", "en")), "Russian alone is always Cyrillic");
        check(KeyboardLayout.scriptLabel(false).equals("АБ") && KeyboardLayout.scriptLabel(true).equals("AB"), "the label names the alphabet it switches to");
        check(Math.abs(total(KeyboardLayout.bottomRow(false, true)) - total(KeyboardLayout.bottomRow(false))) < 1e-6, "the space bar gives up the script key's width");
        check(KeyboardLayout.weight("space", KeyboardLayout.bottomRow(false, true)) >= 3, "space stays the widest key");
        // Every Cyrillic key is reachable: its centre resolves to itself (KeyTouchGeometry, 411 dp portrait width).
        for (int r = 0; r < 3; r++) {
            float[][] bounds = bounds(cyr[r], 411, r * 48);
            for (int i = 0; i < bounds.length; i++) {
                float cx = (bounds[i][0] + bounds[i][2]) / 2, cy = (bounds[i][1] + bounds[i][3]) / 2;
                check(KeyTouchGeometry.nearest(cx, cy, bounds) == i, "Cyrillic key " + cyr[r][i] + " is hit at its centre");
            }
            check(bounds[1][2] - bounds[1][0] >= 30, "Cyrillic keys stay at least 30 dp wide in portrait: " + (bounds[1][2] - bounds[1][0]));
        }
        // Polish and Dutch on QWERTY, Czech on QWERTZ: the Latin layouts are unchanged.
        check(KeyboardLayout.rows("QWERTZ")[0].equals("qwertzuiop") && KeyboardLayout.rows("QWERTY")[2].equals("zxcvbnm"), "Latin layouts unchanged");

        // Dutch IJ.
        check(KeyboardLayout.dutchCapitalJ("I", set("nl")) && KeyboardLayout.dutchCapitalJ("naar I", set("nl", "en")), "j after a word-initial I becomes J (IJsland)");
        check(!KeyboardLayout.dutchCapitalJ("I", set("en")) && !KeyboardLayout.dutchCapitalJ("WI", set("nl")) && !KeyboardLayout.dutchCapitalJ("i", set("nl")), "only Dutch, only a word-initial capital I");

        // Detection.
        LanguageDetector.Ranks none = (code, folded) -> -1;
        check("ru".equals(LanguageDetector.detect("Привет как дела ", set("en", "ru"), none)), "Cyrillic script is Russian");
        check(LanguageDetector.detect("Привет ", set("en", "de"), none) == null, "Cyrillic without Russian enabled is not forced");
        check("pl".equals(LanguageDetector.detect("Dziękuję bardzo, to było miłe ", set("pl", "cs", "en"), none)), "Polish diacritics");
        check("cs".equals(LanguageDetector.detect("Děkuji moc, bylo to příjemné ", set("pl", "cs", "en"), none)), "Czech diacritics, not Polish");
        check("pl".equals(LanguageDetector.detect("przez rzeka czas ", set("pl", "cs"), none)), "Polish rz and cz without diacritics");
        check("nl".equals(LanguageDetector.detect("mijn vrijdag tijd ", set("nl", "en"), none)), "Dutch ij");
        check("nl".equals(LanguageDetector.detect("maar goed jaar ", set("nl", "en", "de"), none)), "Dutch aa and oe");
        // Mixed sentences: the latest sentence decides.
        check("ru".equals(LanguageDetector.detect("I like it. Это очень хорошо ", set("en", "ru"), none)), "mixed: Russian after English");
        check("cs".equals(LanguageDetector.detect("Dzięki. Ještě jednou děkuji ", set("pl", "cs"), none)), "mixed: Czech after Polish");
        check(LanguageDetector.cyrillic("ёж") && !LanguageDetector.cyrillic("hello"), "script test");

        // Typo fixes on the Cyrillic layout: в and а are neighbours on ЙЦУКЕН.
        boolean[][] table = TypoSuggestions.adjacency("QWERTY");
        int[][] rows = new int[3][32];
        check(TypoSuggestions.slot('в') >= 128 && TypoSuggestions.slot('ё') >= 128 && TypoSuggestions.slot('€') == -1, "Cyrillic table slots");
        check(table[TypoSuggestions.slot('в')][TypoSuggestions.slot('а')] && !table[TypoSuggestions.slot('в')][TypoSuggestions.slot('л')], "Cyrillic neighbours");
        check(!table[TypoSuggestions.slot('ф')][TypoSuggestions.slot('a')], "Latin and Cyrillic keys are never neighbours");
        check(TypoSuggestions.distance("приает", "привет", table, 100, rows) == TypoSuggestions.NEIGHBOUR, "a neighbouring Cyrillic key costs half: " + TypoSuggestions.distance("приает", "привет", table, 100, rows));
        TypoSuggestions.WordList russian = new TypoSuggestions.WordList("ru", Arrays.asList(
            new String[]{"привет", "привет", "300"}, new String[]{"спасибо", "спасибо", "120"}, new String[]{"хорошо", "хорошо", "90"}));
        List<TypoSuggestions.Correction> fixes = TypoSuggestions.corrections("приаеи", Collections.singletonList(russian), "ru", "QWERTY", 3);
        check(!fixes.isEmpty() && fixes.get(0).word.equals("привет"), "Russian typo fixed: " + (fixes.isEmpty() ? "none" : fixes.get(0).word));
        TypoSuggestions.WordList polish = new TypoSuggestions.WordList("pl", Arrays.asList(
            new String[]{"dziękuję", LanguageEngine.fold("dziękuję"), "200"}, new String[]{"bardzo", "bardzo", "50"}, new String[]{"proszę", LanguageEngine.fold("proszę"), "150"}));
        fixes = TypoSuggestions.corrections("bardzi", Collections.singletonList(polish), "pl", "QWERTY", 3);
        check(!fixes.isEmpty() && fixes.get(0).word.equals("bardzo"), "Polish typo fixed");
        TypoSuggestions.Correction split = TypoSuggestions.split("bardzoproszę", Collections.singletonList(polish), "pl");
        check(split != null && split.word.equals("bardzo proszę"), "Polish missing space: " + (split == null ? "none" : split.word));

        // Greek and Latin (owner, 28 Nov 2026).
        check(LanguageEngine.name("el").equals("Greek") && LanguageEngine.name("la").equals("Latin") && !LanguageEngine.fixedName("el") && !LanguageEngine.fixedName("la"), "Greek and Latin names, localized by the system locale");
        check(LanguageEngine.accents("α", set("el")).equals("ά") && LanguageEngine.accents("ι", set("el")).equals("ίϊΐ") && LanguageEngine.accents("υ", set("el")).equals("ύϋΰ"), "Greek tonos and dialytika");
        check(LanguageEngine.accents("a", set("la")).equals("ā") && LanguageEngine.accents("y", set("la")).equals("ȳ"), "Latin macrons");
        check(KeyboardLayout.alphabets(set("el", "en")).equals(Arrays.asList("latin", "greek")) && KeyboardLayout.alphabets(set("el")).equals(Collections.singletonList("greek")), "Greek alphabet with or without Latin");
        check(KeyboardLayout.alphabets(set("en", "ru", "el")).equals(Arrays.asList("latin", "cyrillic", "greek")) && KeyboardLayout.scriptKey(set("ru", "el")), "the script key cycles Latin, Cyrillic, Greek");
        check(KeyboardLayout.alphabets(set("la")).equals(Collections.singletonList("latin")) && !KeyboardLayout.scriptKey(set("la", "en")), "Latin uses the Latin layout");
        check(KeyboardLayout.alphabetLabel("greek").equals("ΑΒ") && KeyboardLayout.alphabetName("greek").equals("Greek letters"), "Greek script key label");
        // P6 item 24: pinyin for either Chinese, zhuyin for Traditional; Chinese alone has no Latin alphabet.
        check(KeyboardLayout.alphabets(set("en", "zh-Hans")).equals(Arrays.asList("latin", "pinyin")) && KeyboardLayout.alphabets(set("zh-Hant")).equals(Arrays.asList("pinyin", "zhuyin")), "Chinese alphabets: " + KeyboardLayout.alphabets(set("zh-Hant")));
        check(KeyboardLayout.alphabets(set("en", "zh-Hans", "zh-Hant")).equals(Arrays.asList("latin", "pinyin", "zhuyin")) && KeyboardLayout.chineseCode("pinyin", set("zh-Hans", "zh-Hant")).equals("zh-Hans") && KeyboardLayout.chineseCode("zhuyin", set("zh-Hans", "zh-Hant")).equals("zh-Hant"), "pinyin looks up Simplified first, zhuyin Traditional");
        check(KeyboardLayout.alphabetLabel("pinyin").equals("拼") && KeyboardLayout.alphabetLabel("zhuyin").equals("注") && KeyboardLayout.alphabetName("zhuyin").equals("Zhuyin") && KeyboardLayout.chinese("pinyin") && !KeyboardLayout.chinese("latin"), "Chinese script key labels");
        String[][] zhuyin = KeyboardLayout.keyRowsFor("QWERTY", "zhuyin", true);
        check(zhuyin.length == 5 && zhuyin[0].length == 11 && zhuyin[3][10].equals("⌫") && !Arrays.asList(zhuyin[3]).contains("⇧") && Arrays.asList(zhuyin[4]).contains(KeyboardLayout.SCRIPT), "zhuyin: four letter rows, no shift, the script key");
        check(KeyboardLayout.keyRowsFor("QWERTY", "pinyin", true)[0][0].equals("q"), "pinyin types on the Latin layout");
        for (int r = 0; r < 4; r++) { float[][] b = bounds(zhuyin[r], 411, r * 48); for (int i = 0; i < b.length; i++) check(KeyTouchGeometry.nearest((b[i][0] + b[i][2]) / 2, (b[i][1] + b[i][3]) / 2, b) == i, "zhuyin key " + zhuyin[r][i] + " is hit at its centre"); }
        String[][] greek = KeyboardLayout.keyRowsFor("QWERTY", "greek", true);
        check(String.join("", greek[0]).equals("ςερτυθιοπ") && greek[1].length == 9 && greek[2][0].equals("⇧") && Arrays.asList(greek[3]).contains(KeyboardLayout.SCRIPT), "Greek rows");
        for (int r = 0; r < 3; r++) { float[][] b = bounds(greek[r], 411, r * 48); for (int i = 0; i < b.length; i++) check(KeyTouchGeometry.nearest((b[i][0] + b[i][2]) / 2, (b[i][1] + b[i][3]) / 2, b) == i, "Greek key " + greek[r][i] + " is hit at its centre"); }
        check(KeyboardLayout.finalSigma("ο λόγοσ") && !KeyboardLayout.finalSigma("σ") && !KeyboardLayout.finalSigma("bσ") && !KeyboardLayout.finalSigma("λόγος"), "σ at a Greek word's end becomes ς");
        check(KeyboardLayout.greekCapsLock("ΆΝΘΡΩΠΟΣ").equals("ΑΝΘΡΩΠΟΣ") && KeyboardLayout.greekCapsLock("ΐ").equals("Ϊ") && KeyboardLayout.greekCapsLock("ABC").equals("ABC"), "caps lock writes Greek without tonos");
        check("el".equals(LanguageDetector.detect("Καλημέρα σε όλους ", set("en", "el"), none)) && LanguageDetector.detect("Καλημέρα ", set("en", "de"), none) == null, "Greek script is Greek");
        check("la".equals(LanguageDetector.detect("Rōmānī sunt fēlīcēs ", set("la", "it"), none)), "Latin macrons");
        boolean[][] t = TypoSuggestions.adjacency("QWERTY");
        check(TypoSuggestions.slot('ς') >= 256 && t[TypoSuggestions.slot('ε')][TypoSuggestions.slot('ρ')] && !t[TypoSuggestions.slot('ε')][TypoSuggestions.slot('e')], "Greek neighbours, never Latin ones");
        check(CloudPolicy.supportedPair("el", "en") && CloudPolicy.supportedPair("la", "es"), "Owl covers Greek and Latin");
        check(WordSources.wiktionaryUrl("la", "aqua").equals("https://la.wiktionary.org/wiki/aqua") && WordSources.wiktionaryUrl("el", "σπίτι").startsWith("https://el.wiktionary.org/wiki/"), "Search on Wiktionary in Greek and Latin editions");
        System.out.println("NewLanguagesTest: " + checks + " checks passed");
    }

    static float total(String[] row) { float sum = 0; for (String key : row) sum += KeyboardLayout.weight(key, row); return sum; }
    static float[][] bounds(String[] row, float width, float top) {
        float sum = total(row), x = 0; float[][] out = new float[row.length][];
        for (int i = 0; i < row.length; i++) { float w = width * KeyboardLayout.weight(row[i], row) / sum; out[i] = new float[]{x, top, x + w, top + 48}; x += w; }
        return out;
    }
}
