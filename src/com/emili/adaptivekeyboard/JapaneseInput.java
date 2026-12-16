package com.emili.adaptivekeyboard;

import java.util.*;

/**
 * Japanese input (owner, rc43: "add the japanese and it's keyboards"). Two layouts compose kana in the same buffer
 * the Chinese composer uses: QWERTY romaji ("nihon" → にほん) and the 12-key flick pad most Japanese phones use
 * (tap あ, flick left/up/right/down for い/う/え/お; 小゛゜ adds dakuten, handakuten or makes a kana small).
 * Space converts: the pack's readings (romaji, Hepburn: "toukyou", "shinbun", "matcha") give kanji candidates,
 * then the kana themselves in hiragana and katakana, then longer words, then words covering the first kana
 * (picking one leaves the rest composing). Pure; ios/Shared/JapaneseInput.swift mirrors it.
 */
final class JapaneseInput {
    private JapaneseInput() {}

    // ---------------------------------------------------------------- romaji to kana (typing)

    private static final Map<String,String> ROMAJI = new HashMap<>();
    private static final Set<String> ROMAJI_PREFIXES = new HashSet<>();
    private static void put(String romaji, String kana) { ROMAJI.put(romaji, kana); for (int i = 1; i < romaji.length(); i++) ROMAJI_PREFIXES.add(romaji.substring(0, i)); }
    private static void rows(String consonant, String kana) { String[] v = {"a", "i", "u", "e", "o"}; for (int i = 0; i < 5; i++) if (kana.charAt(i) != '・') put(consonant + v[i], kana.substring(i, i + 1)); }
    private static void yoon(String consonant, String kana) { put(consonant + "ya", kana + "ゃ"); put(consonant + "yu", kana + "ゅ"); put(consonant + "yo", kana + "ょ"); }
    static {
        rows("", "あいうえお"); rows("k", "かきくけこ"); rows("s", "さしすせそ"); rows("t", "たちつてと"); rows("n", "なにぬねの");
        rows("h", "はひふへほ"); rows("m", "まみむめも"); rows("y", "や・ゆ・よ"); rows("r", "らりるれろ"); rows("w", "わ・う・を");
        rows("g", "がぎぐげご"); rows("z", "ざじずぜぞ"); rows("d", "だぢづでど"); rows("b", "ばびぶべぼ"); rows("p", "ぱぴぷぺぽ");
        rows("l", "ぁぃぅぇぉ"); rows("x", "ぁぃぅぇぉ");
        put("ye", "いぇ"); put("wi", "うぃ"); put("we", "うぇ"); put("wo", "を"); put("wu", "う");
        put("shi", "し"); put("chi", "ち"); put("tsu", "つ"); put("fu", "ふ"); put("ji", "じ");
        put("sha", "しゃ"); put("shu", "しゅ"); put("sho", "しょ"); put("she", "しぇ");
        put("cha", "ちゃ"); put("chu", "ちゅ"); put("cho", "ちょ"); put("che", "ちぇ");
        put("ja", "じゃ"); put("ju", "じゅ"); put("jo", "じょ"); put("je", "じぇ");
        put("fa", "ふぁ"); put("fi", "ふぃ"); put("fe", "ふぇ"); put("fo", "ふぉ"); put("fyu", "ふゅ");
        put("va", "ゔぁ"); put("vi", "ゔぃ"); put("vu", "ゔ"); put("ve", "ゔぇ"); put("vo", "ゔぉ");
        put("tsa", "つぁ"); put("thi", "てぃ"); put("dhi", "でぃ"); put("twu", "とぅ"); put("dwu", "どぅ");
        for (String[] y : new String[][]{{"k", "き"}, {"s", "し"}, {"t", "ち"}, {"c", "ち"}, {"n", "に"}, {"h", "ひ"}, {"m", "み"}, {"r", "り"}, {"g", "ぎ"}, {"z", "じ"}, {"j", "じ"}, {"d", "ぢ"}, {"b", "び"}, {"p", "ぴ"}}) yoon(y[0], y[1]);
        put("xtu", "っ"); put("ltu", "っ"); put("xtsu", "っ"); put("ltsu", "っ");
        put("xya", "ゃ"); put("xyu", "ゅ"); put("xyo", "ょ"); put("lya", "ゃ"); put("lyu", "ゅ"); put("lyo", "ょ"); put("xwa", "ゎ"); put("lwa", "ゎ");
        put("nn", "ん"); put("n'", "ん"); put("xn", "ん");
        ROMAJI_PREFIXES.add("n");
    }
    static boolean romajiLetter(char c) { return c >= 'a' && c <= 'z' || c == '\''; }
    private static boolean vowel(char c) { return "aeiou".indexOf(c) >= 0; }

    /**
     * Converts the Latin letters in a composing buffer to kana, leaving kana as they are. A trailing prefix of a
     * syllable ("k", "ky", "n") stays in Latin letters until the next letter decides it.
     */
    static String toKana(String buffer) {
        StringBuilder out = new StringBuilder(); String s = buffer.toLowerCase(Locale.ROOT); int i = 0;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (!romajiLetter(c)) { out.append(c == '-' ? 'ー' : c); i++; continue; }
            // A doubled consonant is a small tsu: "kka" → っか (not "nn", which is ん).
            if (i + 1 < s.length() && c == s.charAt(i + 1) && !vowel(c) && c != 'n' && c != '\'' && Character.isLetter(c)) { out.append('っ'); i++; continue; }
            // "tch" (Hepburn matcha) is also a small tsu.
            if (c == 't' && s.startsWith("tch", i)) { out.append('っ'); i++; continue; }
            // "nn" writes ん and keeps the second n for what follows: konnichiha → こんにちは, kanna → かんな.
            // An n right after that ん, before a consonant or another n, was the second n of "nn" and is dropped.
            boolean afterN = out.length() > 0 && out.charAt(out.length() - 1) == 'ん';
            if (c == 'n' && afterN && i + 1 < s.length() && (s.charAt(i + 1) == 'n' || romajiLetter(s.charAt(i + 1)) && !vowel(s.charAt(i + 1)) && s.charAt(i + 1) != 'y' && s.charAt(i + 1) != '\'')) { i++; continue; }
            if (c == 'n' && i + 1 < s.length() && s.charAt(i + 1) == 'n') { out.append('ん'); i++; continue; }
            // n before a consonant other than y is ん.
            if (c == 'n' && i + 1 < s.length() && romajiLetter(s.charAt(i + 1)) && !vowel(s.charAt(i + 1)) && s.charAt(i + 1) != 'y' && s.charAt(i + 1) != 'n' && s.charAt(i + 1) != '\'') { out.append('ん'); i++; continue; }
            String match = null;
            for (int len = Math.min(4, s.length() - i); len >= 1; len--) { String part = s.substring(i, i + len); if (ROMAJI.containsKey(part)) { match = part; break; } }
            if (match != null) { out.append(ROMAJI.get(match)); i += match.length(); continue; }
            String rest = s.substring(i);
            if (ROMAJI_PREFIXES.contains(rest)) { out.append(rest); break; } // still being typed
            out.append(c); i++;
        }
        return out.toString();
    }
    /** Ends a composition: a trailing n is ん, other unfinished letters stay as typed. */
    static String finish(String buffer) {
        String kana = toKana(buffer);
        if (!kana.endsWith("n")) return kana;
        String head = kana.substring(0, kana.length() - 1);
        return head.endsWith("ん") ? head : head + "ん"; // "konn": the second n of "nn"
    }
    /** Adds a typed letter or kana to the buffer. */
    static String type(String buffer, String key) { return toKana(buffer + key); }

    // ---------------------------------------------------------------- kana to the packs' romaji key (lookup)

    private static final Map<String,String> HEPBURN = new HashMap<>();
    private static void hepburn(String kana, String... romaji) { for (int i = 0; i < kana.length(); i++) HEPBURN.put(kana.substring(i, i + 1), romaji[i]); }
    static {
        hepburn("あいうえお", "a", "i", "u", "e", "o"); hepburn("かきくけこ", "ka", "ki", "ku", "ke", "ko"); hepburn("さしすせそ", "sa", "shi", "su", "se", "so");
        hepburn("たちつてと", "ta", "chi", "tsu", "te", "to"); hepburn("なにぬねの", "na", "ni", "nu", "ne", "no"); hepburn("はひふへほ", "ha", "hi", "fu", "he", "ho");
        hepburn("まみむめも", "ma", "mi", "mu", "me", "mo"); hepburn("やゆよ", "ya", "yu", "yo"); hepburn("らりるれろ", "ra", "ri", "ru", "re", "ro");
        hepburn("わをん", "wa", "wo", "n"); hepburn("がぎぐげご", "ga", "gi", "gu", "ge", "go"); hepburn("ざじずぜぞ", "za", "ji", "zu", "ze", "zo");
        hepburn("だぢづでど", "da", "ji", "zu", "de", "do"); hepburn("ばびぶべぼ", "ba", "bi", "bu", "be", "bo"); hepburn("ぱぴぷぺぽ", "pa", "pi", "pu", "pe", "po");
        hepburn("ぁぃぅぇぉゎゔ", "a", "i", "u", "e", "o", "wa", "vu");
        for (String[] y : new String[][]{{"き", "ky"}, {"に", "ny"}, {"ひ", "hy"}, {"み", "my"}, {"り", "ry"}, {"ぎ", "gy"}, {"び", "by"}, {"ぴ", "py"}}) { HEPBURN.put(y[0] + "ゃ", y[1] + "a"); HEPBURN.put(y[0] + "ゅ", y[1] + "u"); HEPBURN.put(y[0] + "ょ", y[1] + "o"); }
        for (String[] y : new String[][]{{"し", "sh"}, {"ち", "ch"}, {"じ", "j"}, {"ぢ", "j"}}) { HEPBURN.put(y[0] + "ゃ", y[1] + "a"); HEPBURN.put(y[0] + "ゅ", y[1] + "u"); HEPBURN.put(y[0] + "ょ", y[1] + "o"); HEPBURN.put(y[0] + "ぇ", y[1] + "e"); }
        for (String[] f : new String[][]{{"ふぁ", "fa"}, {"ふぃ", "fi"}, {"ふぇ", "fe"}, {"ふぉ", "fo"}, {"ゔぁ", "va"}, {"ゔぃ", "vi"}, {"ゔぇ", "ve"}, {"ゔぉ", "vo"}, {"うぃ", "wi"}, {"うぇ", "we"}, {"いぇ", "ye"}}) HEPBURN.put(f[0], f[1]);
    }
    /** Katakana to hiragana (ヴ to ゔ); everything else unchanged. */
    static String hiragana(String text) {
        StringBuilder out = new StringBuilder();
        for (char c : text.toCharArray()) out.append(c >= 'ァ' && c <= 'ヶ' ? (char) (c - 0x60) : c);
        return out.toString();
    }
    static String katakana(String text) {
        StringBuilder out = new StringBuilder();
        for (char c : text.toCharArray()) out.append(c >= 'ぁ' && c <= 'ゖ' ? (char) (c + 0x60) : c);
        return out.toString();
    }
    /**
     * The packs' search key for kana: Hepburn without apostrophes ("とうきょう" → "toukyou", "しんぶん" → "shinbun",
     * "まっちゃ" → "matcha"); ー repeats the vowel before it. Latin letters still being typed are kept.
     */
    static String searchKey(String kana) {
        String s = hiragana(kana); StringBuilder out = new StringBuilder(); boolean tsu = false;
        for (int i = 0; i < s.length(); ) {
            String two = i + 1 < s.length() ? s.substring(i, i + 2) : null, roman;
            if (two != null && HEPBURN.containsKey(two)) { roman = HEPBURN.get(two); i += 2; }
            else {
                char c = s.charAt(i); i++;
                if (c == 'っ') { tsu = true; continue; }
                if (c == 'ー') { roman = out.length() == 0 ? "" : String.valueOf(lastVowel(out)); }
                else if (romajiLetter(c)) roman = String.valueOf(c);
                else roman = HEPBURN.getOrDefault(String.valueOf(c), "");
            }
            if (tsu && !roman.isEmpty()) { out.append(roman.startsWith("ch") ? "t" : roman.substring(0, 1)); tsu = false; }
            out.append(roman);
        }
        if (tsu) out.append("t"); // a trailing っ: the next syllable is still to come
        return out.toString();
    }
    private static char lastVowel(StringBuilder s) { for (int i = s.length() - 1; i >= 0; i--) if (vowel(s.charAt(i))) return s.charAt(i); return 'u'; }

    // ---------------------------------------------------------------- the 12-key flick pad

    /** Flick directions: tap, left, up, right, down; each gives the key's a, i, u, e or o kana. */
    static final int TAP = 0, LEFT = 1, UP = 2, RIGHT = 3, DOWN = 4;
    static final String MODIFY = "小゛゜", PUNCTUATION_KEY = "、。?!";
    private static final Map<String,String> FLICK = new LinkedHashMap<>();
    static {
        String[][] keys = {{"あ", "あいうえお"}, {"か", "かきくけこ"}, {"さ", "さしすせそ"}, {"た", "たちつてと"}, {"な", "なにぬねの"}, {"は", "はひふへほ"},
            {"ま", "まみむめも"}, {"や", "や「ゆ」よ"}, {"ら", "らりるれろ"}, {"わ", "わをんー"}, {PUNCTUATION_KEY, "、。？！…"}};
        for (String[] k : keys) FLICK.put(k[0], k[1]);
    }
    /** The pad's rows (the 4 × 3 kana grid, with ⌫, ー and the brackets in a fourth column). */
    static final String[][] FLICK_ROWS = {{"あ", "か", "さ", "⌫"}, {"た", "な", "は", "ー"}, {"ま", "や", "ら", "「"}, {MODIFY, "わ", PUNCTUATION_KEY, "」"}};
    static boolean flickKey(String key) { return FLICK.containsKey(key); }
    /** The kana a flick on a key types (a tap is the key's own kana). */
    static String flick(String key, int direction) {
        String set = FLICK.get(key);
        if (set == null) return key;
        int at = Math.max(0, Math.min(direction, set.length() - 1));
        return set.substring(at, at + 1);
    }
    /** The direction of a finger's move from where it touched, or TAP when it moved less than the threshold. */
    static int direction(float dx, float dy, float threshold) {
        if (Math.abs(dx) < threshold && Math.abs(dy) < threshold) return TAP;
        return Math.abs(dx) >= Math.abs(dy) ? (dx < 0 ? LEFT : RIGHT) : (dy < 0 ? UP : DOWN);
    }
    /** Every kana a key can type, for its long-press strip. */
    static List<String> variants(String key) {
        List<String> out = new ArrayList<>(); String set = FLICK.get(key);
        if (set != null) for (int i = 0; i < set.length(); i++) out.add(set.substring(i, i + 1));
        if (PUNCTUATION_KEY.equals(key) || ".".equals(key) || ",".equals(key)) for (String p : FULL_WIDTH) if (!out.contains(p)) out.add(p);
        return out;
    }
    /** The full-width punctuation offered on long-press (owner: 、。「」ー). */
    static final String[] FULL_WIDTH = {"、", "。", "「", "」", "ー", "・", "！", "？"};
    private static final String[] MODIFIED = {"かが", "きぎ", "くぐ", "けげ", "こご", "さざ", "しじ", "すず", "せぜ", "そぞ", "ただ", "ちぢ", "つっづ", "てで", "とど",
        "はばぱ", "ひびぴ", "ふぶぷ", "へべぺ", "ほぼぽ", "あぁ", "いぃ", "うぅゔ", "えぇ", "おぉ", "やゃ", "ゆゅ", "よょ", "わゎ"};
    /** 小゛゜ on the last kana: plain → voiced → semi-voiced or small → plain (か→が→か, は→ば→ぱ→は, つ→っ→づ→つ). */
    static String modify(String buffer) {
        if (buffer == null || buffer.isEmpty()) return buffer;
        char last = buffer.charAt(buffer.length() - 1);
        for (String group : MODIFIED) {
            int at = group.indexOf(last);
            if (at >= 0) return buffer.substring(0, buffer.length() - 1) + group.charAt((at + 1) % group.length());
        }
        return buffer;
    }
    /** A kana the pad or romaji typed (for composing). */
    static boolean kana(String key) {
        if (key == null || key.length() != 1) return false;
        char c = key.charAt(0);
        return c >= 'ぁ' && c <= 'ゖ' || c >= 'ァ' && c <= 'ヺ' || c == 'ー';
    }

    // ---------------------------------------------------------------- punctuation

    /** Japanese punctuation for a key, or null: full width, 、 for a comma and 。 for a full stop. */
    static String punctuation(String key) {
        if (key == null) return null;
        if (PUNCTUATION_KEY.equals(key)) return "、";
        switch (key) {
            case ",": return "、"; case ".": return "。"; case "?": return "？"; case "!": return "！"; case "[": return "「"; case "]": return "」";
            case ":": return "："; case ";": return "；"; case "(": return "（"; case ")": return "）";
            case "、": case "。": case "？": case "！": case "「": case "」": case "・": case "…": return key;
            default: return null;
        }
    }

    // ---------------------------------------------------------------- candidates

    /** The Japanese pack whose readings convert: the kanji pack if on, else the hiragana or katakana one. */
    static String packCode(Collection<String> enabled) {
        for (String code : new String[]{"ja", "ja-Hira", "ja-Kana"}) if (enabled.contains(code)) return code;
        return "ja";
    }
    static boolean japanese(String code) { return code != null && code.startsWith("ja"); }
    /** Where a word may end: not before a small kana or ー, which belong to the kana before them. */
    static boolean boundary(String kana, int at) {
        if (at <= 0 || at >= kana.length()) return true;
        return "ぁぃぅぇぉゃゅょゎァィゥェォャュョヮー".indexOf(kana.charAt(at)) < 0;
    }
    static final int MAX_WORD = 10;
    private static final String PARTICLES = "はがをにでともへやかねよの";

    /**
     * Strip candidates for a composing buffer: a whole-buffer assembly from the best words, words reading the
     * whole buffer, the kana in hiragana and katakana, longer words that start with it, then words reading its
     * first kana (picking one leaves the rest composing).
     */
    static List<ChineseInput.Candidate> candidates(String buffer, ChineseInput.Readings readings, int limit) { return candidates(buffer, readings, limit, false); }
    /**
     * P4's v8 ja packs add kana-reading rows (search = hiragana) beside the romaji ones: with kanaKeys the kana are
     * looked up as they are, which romaji can't tell apart (ず/づ, おう/おお). Letters still being typed, and v6
     * packs, use the romaji key, which v8 keeps.
     */
    static String lookupKey(String buffer, boolean kanaKeys) {
        if (kanaKeys && !buffer.isEmpty() && !romajiLetter(buffer.charAt(buffer.length() - 1))) return kanaSearch(buffer);
        return searchKey(buffer);
    }
    /** A reading row is the key itself (not a longer completion): romaji without apostrophes, or kana. */
    static boolean sameKey(String reading, String key) { return reading.replace("'", "").equals(key) || kanaSearch(reading).equals(key); }
    /**
     * P4's v8 kana search key (docs/fold-rules.md "Kana reading search"): NFKC (ｶﾝｼﾞ → カンジ), then katakana
     * U+30A1–U+30F6 to hiragana and ヽ ヾ to ゝ ゞ; ー, ヷ–ヺ and small kana stay as typed. カンジ, ｶﾝｼﾞ and かんじ
     * all find 漢字 and 感じ. Vectors: tests/fixtures/kana-search-v8.tsv.
     */
    static String kanaSearch(String text) {
        String nfkc = java.text.Normalizer.normalize(text == null ? "" : text, java.text.Normalizer.Form.NFKC);
        StringBuilder out = new StringBuilder();
        for (char c : nfkc.toCharArray()) out.append(c >= 'ァ' && c <= 'ヶ' ? (char) (c - 0x60) : c == 'ヽ' ? 'ゝ' : c == 'ヾ' ? 'ゞ' : c);
        return out.toString();
    }
    static List<ChineseInput.Candidate> candidates(String buffer, ChineseInput.Readings readings, int limit, boolean kanaKeys) {
        List<ChineseInput.Candidate> out = new ArrayList<>(); Set<String> seen = new HashSet<>();
        if (buffer == null || buffer.isEmpty()) return out;
        int pending = 0; while (pending < buffer.length() && romajiLetter(buffer.charAt(buffer.length() - 1 - pending))) pending++;
        String kana = buffer.substring(0, buffer.length() - pending), key = lookupKey(buffer, kanaKeys);
        int n = buffer.length();
        if (pending == 0) { ChineseInput.Candidate sentence = sentence(kana, readings, kanaKeys); if (sentence != null) add(out, seen, sentence); }
        // Words reading the whole buffer; a pending n already reads as ん ("nihon" offers 日本 before the next letter).
        for (ChineseInput.Entry e : readings.lookup(key, false, limit)) add(out, seen, new ChineseInput.Candidate(e.word, e.reading, n, false));
        String hiragana = pending == 0 ? kana : finish(buffer);
        add(out, seen, new ChineseInput.Candidate(hiragana, "", n, false));
        add(out, seen, new ChineseInput.Candidate(katakana(hiragana), "", n, false));
        for (ChineseInput.Entry e : readings.lookup(key, true, 8)) if (!sameKey(e.reading, key)) add(out, seen, new ChineseInput.Candidate(e.word, e.reading, n, false));
        for (int end = kana.length() - 1; end >= 1; end--) {
            if (!boundary(kana, end)) continue;
            for (ChineseInput.Entry e : readings.lookup(lookupKey(kana.substring(0, end), kanaKeys), false, 3)) add(out, seen, new ChineseInput.Candidate(e.word, e.reading, end, false));
            if (out.size() >= limit) break;
        }
        return out.size() > limit ? new ArrayList<>(out.subList(0, limit)) : out;
    }
    private static void add(List<ChineseInput.Candidate> out, Set<String> seen, ChineseInput.Candidate c) { if (!c.text.isEmpty() && seen.add(c.text + "|" + c.consumed)) out.add(c); }

    /** The best kanji for the whole kana run: fewest words, then the best ranked (a short dynamic program). */
    static ChineseInput.Candidate sentence(String kana, ChineseInput.Readings readings) { return sentence(kana, readings, false); }
    static ChineseInput.Candidate sentence(String kana, ChineseInput.Readings readings, boolean kanaKeys) {
        int n = kana.length(); if (n < 3) return null;
        double[] cost = new double[n + 1]; String[] text = new String[n + 1]; int[] words = new int[n + 1];
        Arrays.fill(cost, Double.MAX_VALUE); cost[0] = 0; text[0] = "";
        for (int i = 0; i < n; i++) {
            if (cost[i] == Double.MAX_VALUE || !boundary(kana, i)) continue;
            for (int j = Math.min(n, i + MAX_WORD); j > i; j--) {
                if (!boundary(kana, j)) continue;
                String part = kana.substring(i, j);
                // A word from the readings costs 1 plus its rank; a lone kana stays kana: particles (は, を, に…)
                // cheaply, any other kana dearly, so words win and 今日は doesn't become 今日歯.
                double c; String w;
                if (j == i + 1) { c = cost[i] + (PARTICLES.indexOf(part.charAt(0)) >= 0 ? 0.9 : 2.5); w = part; }
                else {
                    List<ChineseInput.Entry> found = readings.lookup(lookupKey(part, kanaKeys), false, 1);
                    if (found.isEmpty()) continue;
                    c = cost[i] + 1 + Math.min(1, found.get(0).rank / 100000.0); w = found.get(0).word;
                }
                if (c < cost[j]) { cost[j] = c; text[j] = text[i] + w; words[j] = words[i] + 1; }
            }
        }
        if (cost[n] == Double.MAX_VALUE || words[n] < 2 || text[n].equals(kana)) return null;
        return new ChineseInput.Candidate(text[n], "", n, true);
    }
    /**
     * Strip order for a reading's words. The packs' ranks are coarse: 500 plus the word's length for common words,
     * 20000 and up for rare ones. So: common words first, whole words before single kanji (今日 before 京 for
     * "kyou"), shorter words (more kanji: 日本人 before ニッポン人), then the characters that build the most words
     * (proxy, lower is more common: 端 and 橋 before 嘴 for "hashi").
     */
    /** v8 packs rank readings by real frequency (catalog "reading_rank": "frequency", as for zh): that order is used as is. */
    static int rank(String word, int packRank, int proxy, boolean frequency) { return frequency ? Math.max(0, packRank) : rank(word, packRank, proxy); }
    static int rank(String word, int packRank, int proxy) {
        return (packRank >= 20000 ? 2_000_000 : 0) + (word.codePointCount(0, word.length()) == 1 ? 1_000_000 : 0)
            + Math.max(0, Math.min(999, packRank % 1000)) * 1000 + Math.max(0, Math.min(999, proxy / 100));
    }
    /** The strip label: the word, with its kana reading for kanji ("今日 / きょう" is shown as just the word). */
    static String label(ChineseInput.Candidate c) { return c.text; }
}
