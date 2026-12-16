package com.emili.adaptivekeyboard;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Japanese input (owner, rc43: "add the japanese and it's keyboards"): romaji to kana, the 12-key flick pad,
 * 小゛゜, full-width punctuation, and kanji candidates from real ja pack readings (tests/fixtures/ja-readings-v6.tsv).
 * ios/Tests/AMKCoreTests.swift (testJapaneseInput) mirrors it.
 */
public final class JapaneseInputTest {
    static int checks;
    static void check(boolean value, String message) { checks++; if (!value) throw new AssertionError(message); }
    static String type(String... keys) { String buffer = ""; for (String k : keys) buffer = JapaneseInput.type(buffer, k); return buffer; }
    static String typeLetters(String letters) { String buffer = ""; for (char c : letters.toCharArray()) buffer = JapaneseInput.type(buffer, String.valueOf(c)); return buffer; }
    static List<String> texts(List<ChineseInput.Candidate> list) { List<String> out = new ArrayList<>(); for (ChineseInput.Candidate c : list) out.add(c.text); return out; }

    public static void main(String[] args) throws Exception {
        // Readings from the real v6 ja pack, ranked as DictionaryStore.japaneseLookup does, with the whole pack's
        // character productivity ("@" lines, DictionaryStore.PRODUCTIVITY_SQL).
        List<String[]> rows = new ArrayList<>(); Map<Integer, Integer> counts = new HashMap<>();
        for (String line : Files.readAllLines(Paths.get(args[0]), StandardCharsets.UTF_8)) {
            if (line.startsWith("#") || line.isEmpty()) continue;
            String[] f = line.split("\t");
            if (f[0].equals("@")) counts.put(f[1].codePointAt(0), Integer.parseInt(f[2])); else rows.add(f);
        }
        ChineseInput.Readings readings = (key, prefix, limit) -> {
            Map<String, ChineseInput.Entry> best = new LinkedHashMap<>();
            for (String[] r : rows) if (prefix ? r[2].startsWith(key) : r[2].equals(key)) {
                int[] cps = r[0].codePoints().toArray(); long sum = 0; for (int cp : cps) sum += counts.getOrDefault(cp, 0);
                int rank = JapaneseInput.rank(r[0], Integer.parseInt(r[3]), 100000 - (int) Math.min(99999, sum / Math.max(1, cps.length))); // DictionaryStore.proxyRank
                ChineseInput.Entry seen = best.get(r[0]); if (seen == null || rank < seen.rank) best.put(r[0], new ChineseInput.Entry(r[0], r[1], rank));
            }
            List<ChineseInput.Entry> out = new ArrayList<>(best.values()); out.sort(Comparator.comparingInt(e -> e.rank));
            return out.size() > limit ? out.subList(0, limit) : out;
        };

        // Romaji to kana, as Japanese IMEs type it.
        check(typeLetters("nihon").equals("にほn") && JapaneseInput.finish(typeLetters("nihon")).equals("にほん"), "a trailing n waits, then is ん");
        check(typeLetters("toukyou").equals("とうきょう") && typeLetters("gakkou").equals("がっこう") && typeLetters("matcha").equals("まっちゃ"), "yōon, doubled consonants, tch");
        check(typeLetters("konnichiha").equals("こんにちは") && JapaneseInput.finish(typeLetters("kannon")).equals("かんのん") && typeLetters("kanna").equals("かんな") && JapaneseInput.finish(typeLetters("konn")).equals("こん") && typeLetters("konnbanha").equals("こんばんは") && typeLetters("konnnichiha").equals("こんにちは"), "nn before a vowel, nnn");
        check(typeLetters("shinbun").equals("しんぶn") && typeLetters("sinbun").equals("しんぶn") && typeLetters("tsuzuku").equals("つずく") && typeLetters("tuduku").equals("つづく") && JapaneseInput.searchKey("つずく").equals(JapaneseInput.searchKey("つづく")), "Hepburn and kunrei spellings");
        check(typeLetters("ky").equals("ky") && typeLetters("kya").equals("きゃ") && typeLetters("fa").equals("ふぁ") && typeLetters("xtu").equals("っ") && typeLetters("la").equals("ぁ"), "pending letters, small kana");
        check(typeLetters("ko-hi-").equals("こーひー") && JapaneseInput.finish(typeLetters("gen'in")).equals("げんいん") && typeLetters("wo").equals("を"), "ー, n', wo");

        // Kana to the packs' search key (Hepburn, no apostrophes).
        check(JapaneseInput.searchKey("とうきょう").equals("toukyou") && JapaneseInput.searchKey("しんぶん").equals("shinbun") && JapaneseInput.searchKey("まっちゃ").equals("matcha"), "Hepburn keys");
        check(JapaneseInput.searchKey("がっこう").equals("gakkou") && JapaneseInput.searchKey("げんいん").equals("genin") && JapaneseInput.searchKey("でんしゃ").equals("densha") && JapaneseInput.searchKey("つづく").equals("tsuzuku"), "っ, ん, づ");
        check(JapaneseInput.searchKey("ニホン").equals("nihon") && JapaneseInput.searchKey("にh").equals("nih") && JapaneseInput.searchKey("こーひー").equals("koohii"), "katakana, pending letters, ー");
        // Every fixture row's kana round-trips to its own search key (hiragana words in the pack).
        int roundTrips = 0;
        for (String[] r : rows) if (r[0].chars().allMatch(c -> c >= 'ぁ' && c <= 'ゖ')) { check(JapaneseInput.searchKey(r[0]).equals(r[2]), "pack kana word " + r[0] + " → " + r[2]); roundTrips++; }

        // The 12-key flick pad: tap あ; left い, up う, right え, down お.
        check(JapaneseInput.flick("か", JapaneseInput.TAP).equals("か") && JapaneseInput.flick("か", JapaneseInput.LEFT).equals("き") && JapaneseInput.flick("か", JapaneseInput.UP).equals("く")
            && JapaneseInput.flick("か", JapaneseInput.RIGHT).equals("け") && JapaneseInput.flick("か", JapaneseInput.DOWN).equals("こ"), "flick directions");
        check(JapaneseInput.flick("わ", JapaneseInput.LEFT).equals("を") && JapaneseInput.flick("わ", JapaneseInput.UP).equals("ん") && JapaneseInput.flick("わ", JapaneseInput.RIGHT).equals("ー"), "わ row: を ん ー");
        check(JapaneseInput.flick("や", JapaneseInput.LEFT).equals("「") && JapaneseInput.flick("や", JapaneseInput.RIGHT).equals("」") && JapaneseInput.flick("や", JapaneseInput.DOWN).equals("よ"), "や row with brackets");
        check(JapaneseInput.flick(JapaneseInput.PUNCTUATION_KEY, JapaneseInput.TAP).equals("、") && JapaneseInput.flick(JapaneseInput.PUNCTUATION_KEY, JapaneseInput.LEFT).equals("。"), "、。?! key");
        check(JapaneseInput.direction(2, 3, 18) == JapaneseInput.TAP && JapaneseInput.direction(-30, 5, 18) == JapaneseInput.LEFT && JapaneseInput.direction(4, -40, 18) == JapaneseInput.UP
            && JapaneseInput.direction(30, 10, 18) == JapaneseInput.RIGHT && JapaneseInput.direction(-5, 40, 18) == JapaneseInput.DOWN, "flick direction from the finger's move");
        String[][] pad = KeyboardLayout.keyRowsFor("QWERTY", KeyboardLayout.KANA_ALPHABET, true);
        check(pad.length == 5 && String.join("", pad[0]).equals("あかさ⌫") && pad[3][0].equals(JapaneseInput.MODIFY) && pad[3][1].equals("わ"), "the 4 × 3 kana grid with ⌫");
        Set<String> all = new HashSet<>(); for (String[] r : JapaneseInput.FLICK_ROWS) for (String k : r) for (int d = 0; d < 5; d++) all.add(JapaneseInput.flick(k, d));
        for (char c : "あいうえおかきくけこさしすせそたちつてとなにぬねのはひふへほまみむめもやゆよらりるれろわをんー".toCharArray()) check(all.contains(String.valueOf(c)), "flick reaches " + c);
        check(JapaneseInput.variants("あ").equals(Arrays.asList("あ", "い", "う", "え", "お")), "long-press shows the row");

        // 小゛゜: dakuten, handakuten and small kana, cycling back.
        check(JapaneseInput.modify("か").equals("が") && JapaneseInput.modify("が").equals("か") && JapaneseInput.modify("は").equals("ば") && JapaneseInput.modify("ば").equals("ぱ") && JapaneseInput.modify("ぱ").equals("は"), "voicing");
        check(JapaneseInput.modify("つ").equals("っ") && JapaneseInput.modify("っ").equals("づ") && JapaneseInput.modify("や").equals("ゃ") && JapaneseInput.modify("う").equals("ぅ") && JapaneseInput.modify("ん").equals("ん"), "small kana");
        check(JapaneseInput.modify("きよ").equals("きょ") && type("き", "よ").equals("きよ"), "only the last kana");
        Set<String> flicked = new HashSet<>(all); for (String k : new ArrayList<>(all)) { String m = k; for (int i = 0; i < 3; i++) { m = JapaneseInput.modify(m); flicked.add(m); } }
        for (char c : "がぎぐげござじずぜぞだぢづでどばびぶべぼぱぴぷぺぽぁぃぅぇぉゃゅょっゎゔ".toCharArray()) check(flicked.contains(String.valueOf(c)), "小゛゜ reaches " + c);

        // Full-width punctuation: comma and full stop, and the long-press 、。「」ー.
        check(JapaneseInput.punctuation(",").equals("、") && JapaneseInput.punctuation(".").equals("。") && JapaneseInput.punctuation("?").equals("？") && JapaneseInput.punctuation("[").equals("「") && JapaneseInput.punctuation("a") == null, "full width");
        check(JapaneseInput.variants(".").containsAll(Arrays.asList("、", "。", "「", "」", "ー")) && JapaneseInput.variants(JapaneseInput.PUNCTUATION_KEY).containsAll(Arrays.asList("、", "。", "「", "」", "ー")), "long-press punctuation");

        // Candidates from the real readings: the best conversion first, then the kana.
        List<String> kyou = texts(JapaneseInput.candidates("きょう", readings, 20));
        check(kyou.get(0).equals("今日") && kyou.contains("きょう") && kyou.contains("キョウ") && kyou.contains("京"), "きょう → 今日 first: " + kyou);
        List<String> hashi = texts(JapaneseInput.candidates("はし", readings, 20));
        check(hashi.indexOf("橋") >= 0 && hashi.indexOf("橋") < hashi.indexOf("嘴") && hashi.indexOf("はし") > 0, "はし: 橋 before 嘴: " + hashi);
        check(texts(JapaneseInput.candidates("とうきょう", readings, 20)).get(0).equals("東京") && texts(JapaneseInput.candidates("がっこう", readings, 20)).get(0).equals("学校"), "東京, 学校");
        check(texts(JapaneseInput.candidates("しんぶん", readings, 20)).get(0).equals("新聞") && texts(JapaneseInput.candidates("でんしゃ", readings, 20)).get(0).equals("電車"), "新聞, 電車");
        List<ChineseInput.Candidate> nihonjin = JapaneseInput.candidates("にほんじん", readings, 30);
        check(texts(nihonjin).get(0).equals("日本人"), "日本人: " + texts(nihonjin));
        boolean partial = false; for (ChineseInput.Candidate c : nihonjin) if (c.text.equals("日本") && c.consumed == 3) partial = true;
        check(partial && ChineseInput.remainder("にほんじん", new ChineseInput.Candidate("日本", "", 3, false)).equals("じん"), "日本 for the first kana leaves じん composing");
        List<String> pending = texts(JapaneseInput.candidates(typeLetters("nihon"), readings, 30));
        check(pending.contains("日本") || pending.contains("日本語"), "completions while n is pending: " + pending);
        // A sentence: words joined, particles kept as kana.
        ChineseInput.Candidate sentence = JapaneseInput.sentence("きょうはとうきょう", readings);
        check(sentence != null && sentence.text.equals("今日は東京") && sentence.sentence, "今日は東京: " + sentence);
        // Without the pack, the kana themselves are still offered.
        ChineseInput.Readings none = (key, prefix, limit) -> Collections.emptyList();
        check(texts(JapaneseInput.candidates("ありがとう", none, 10)).equals(Arrays.asList("ありがとう", "アリガトウ")), "no pack: hiragana and katakana");

        // v8 (P4): kana-reading rows (search = hiragana) beside the romaji ones, and real frequency ranks.
        String[][] v8 = {{"今日", "きょう", "きょう", "40"}, {"京", "きょう", "きょう", "900"}, {"今日", "kyou", "kyou", "40"}, {"京", "kyou", "kyou", "900"},
            {"続く", "つづく", "つづく", "300"}, {"続く", "tsuzuku", "tsuzuku", "300"}, {"東京", "とうきょう", "とうきょう", "20"}, {"東京", "toukyou", "toukyou", "20"},
            {"日本", "にほん", "にほん", "10"}, {"日本", "nihon", "nihon", "10"}, {"日本語", "にほんご", "にほんご", "30"}, {"日本語", "nihongo", "nihongo", "30"}};
        List<String> v8Keys = new ArrayList<>();
        ChineseInput.Readings frequency = (key, prefix, limit) -> {
            v8Keys.add(key); List<ChineseInput.Entry> out = new ArrayList<>();
            for (String[] r : v8) if (prefix ? r[2].startsWith(key) : r[2].equals(key)) out.add(new ChineseInput.Entry(r[0], r[1], JapaneseInput.rank(r[0], Integer.parseInt(r[3]), 0, true)));
            out.sort(Comparator.comparingInt(e -> e.rank)); return out;
        };
        check(JapaneseInput.rank("京", 900, 5, true) == 900 && JapaneseInput.rank("今日", 40, 5, true) == 40, "frequency ranks are used as they are");
        check(JapaneseInput.lookupKey("きょう", true).equals("きょう") && JapaneseInput.lookupKey("キョウ", true).equals("きょう") && JapaneseInput.lookupKey("きょう", false).equals("kyou"), "kana keys in v8, romaji in v6");
        check(JapaneseInput.lookupKey("にほn", true).equals("nihon"), "letters still being typed use the romaji key");
        List<String> v8Kyou = texts(JapaneseInput.candidates("きょう", frequency, 20, true));
        check(v8Kyou.get(0).equals("今日") && v8Kyou.indexOf("京") > 0 && v8Keys.contains("きょう") && !v8Keys.contains("kyou"), "v8: kana looked up directly: " + v8Kyou);
        check(texts(JapaneseInput.candidates("つづく", frequency, 20, true)).get(0).equals("続く") && !texts(JapaneseInput.candidates("つずく", frequency, 20, true)).contains("続く"), "v8 tells ず from づ");
        check(texts(JapaneseInput.candidates("にほ", frequency, 20, true)).containsAll(Arrays.asList("日本", "日本語")) && JapaneseInput.sameKey("きょう", "きょう") && JapaneseInput.sameKey("nihon'ichi", "nihonichi"), "kana completions");
        check(JapaneseInput.sentence("きょうはとうきょう", frequency, true).text.equals("今日は東京"), "v8 sentence");
        check(texts(JapaneseInput.candidates("きょう", frequency, 20, false)).get(0).equals("今日"), "the romaji rows still convert v8 packs");
        // P4's v8 kana search key: the 12 kana_search vectors (docs/fold-rules.md "Kana reading search").
        int vectors = 0;
        for (String line : Files.readAllLines(Paths.get(args[0]).resolveSibling("kana-search-v8.tsv"), StandardCharsets.UTF_8)) {
            if (line.startsWith("#") || line.isEmpty()) continue;
            String[] v = line.split("\t");
            check(JapaneseInput.kanaSearch(v[0]).equals(v[1]) && JapaneseInput.lookupKey(v[0], true).equals(v[1]), "kana_search " + v[0] + " → " + v[1] + ", got " + JapaneseInput.kanaSearch(v[0]));
            vectors++;
        }
        check(vectors == 12, "all 12 kana_search vectors");
        // カンジ, ｶﾝｼﾞ and かんじ all find 漢字 and 感じ; a katakana reading row (コーヒー) is the key itself.
        ChineseInput.Readings kanji = (key, prefix, limit) -> key.equals("かんじ") ? Arrays.asList(new ChineseInput.Entry("漢字", "かんじ", 1), new ChineseInput.Entry("感じ", "かんじ", 2)) : Collections.emptyList();
        for (String typed : new String[]{"かんじ", "カンジ", "ｶﾝｼﾞ"}) check(texts(JapaneseInput.candidates(typed, kanji, 10, true)).subList(0, 2).equals(Arrays.asList("漢字", "感じ")), typed + " finds 漢字 and 感じ");
        check(JapaneseInput.sameKey("コーヒー", "こーひー") && JapaneseInput.sameKey("ｺｰﾋｰ", "こーひー"), "katakana and half-width readings match their key");

        // The alphabets and the language.
        check(KeyboardLayout.alphabets(Arrays.asList("ja")).equals(Arrays.asList("kana", "romaji")) && KeyboardLayout.alphabets(Arrays.asList("en", "ja")).equals(Arrays.asList("latin", "kana", "romaji")), "kana pad then romaji");
        check(KeyboardLayout.composing("kana") && KeyboardLayout.composing("romaji") && KeyboardLayout.composing("pinyin") && !KeyboardLayout.composing("latin"), "both compose");
        check(KeyboardLayout.chineseCode("romaji", Arrays.asList("en", "ja")).equals("ja") && JapaneseInput.packCode(Arrays.asList("ja-Hira")).equals("ja-Hira"), "the kanji pack converts");
        check(Arrays.asList(LanguageEngine.AVAILABLE_CODES).contains("ja") && !LanguageEngine.fixedName("ja") && LanguageEngine.fixedName("ja-Kana"), "Japanese offered, named by the locale");
        check(KeyboardLayout.alphabetLabel("kana").equals("あ") && KeyboardLayout.alphabetName("romaji").equals("Japanese romaji"), "script key");
        System.out.println("JapaneseInputTest: " + checks + " checks passed (" + roundTrips + " pack kana words round-trip)");
    }
}
