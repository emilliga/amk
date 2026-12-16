package com.emili.adaptivekeyboard;

import java.util.*;

/**
 * Hindi and Sanskrit on a Devanagari keyboard (owner, 1 Dec 2026: "hindi sanscrit ... with it's proper keyboard").
 * The letters follow InScript (BIS IS 13194), the layout Gboard's हिन्दी keyboard, Windows and macOS use: vowel signs
 * (matras) on the main keys, and Shift on the same key gives the independent vowel or the aspirated consonant
 * (ा → आ, क → ख, ल → ळ, स → श). On a phone the 13-column rows become 11 + 11 + 8: the rarely used ॊ ॆ ऩ ऴ ॅ go
 * to long-press, ञ, ष and visarga ः take the freed Shift places of the bottom row, and ृ / ऋ end it.
 * Long-press gives nukta forms, common conjuncts, Devanagari digits on the top row, ॐ, and for Sanskrit the
 * avagraha, vocalic ॠ ऌ ॡ and the Vedic udātta and anudātta. The bottom row's full stop is the danda (। then ॥).
 * ios/Shared/Devanagari.swift mirrors it.
 */
public final class Devanagari {
    private Devanagari() {}
    public static final String[] ROWS = {"ौैाीूबहगदजड", "ोे्िुपरकतचट", "ंमनवलसयृ"};
    public static final String[] SHIFT_ROWS = {"औऐआईऊभङघधझढ", "ओएअइउफऱखथछठ", "ँणञषळशःऋ"};
    public static final String DANDA = "।", DOUBLE_DANDA = "॥", AVAGRAHA = "ऽ", OM = "ॐ";
    static final String DIGITS = "१२३४५६७८९०";
    private static final String NUKTA = "़";
    /** Vowel signs and the independent vowel each stands for when no consonant precedes it. */
    private static final String MATRAS = "ािीुूृॄॢॣेैोौॉॅ", VOWELS = "आइईउऊऋॠऌॡएऐओऔऑऍ";
    private static final Map<String, String[]> HOLD = new HashMap<>(), SANSKRIT = new HashMap<>();
    static {
        hold(HOLD, "क", "क" + NUKTA, "क्ष", "क्र");
        hold(HOLD, "ख", "ख" + NUKTA);
        hold(HOLD, "ग", "ग" + NUKTA);
        hold(HOLD, "ज", "ज" + NUKTA, "ज्ञ");
        hold(HOLD, "ड", "ड" + NUKTA);
        hold(HOLD, "ढ", "ढ" + NUKTA);
        hold(HOLD, "फ", "फ" + NUKTA);
        hold(HOLD, "य", "य" + NUKTA);
        hold(HOLD, "त", "त्र", "त्त");
        hold(HOLD, "द", "द्ध", "द्व");
        hold(HOLD, "श", "श्र");
        hold(HOLD, "स", "स्त्र");
        hold(HOLD, "न", "ऩ");
        hold(HOLD, "ळ", "ऴ");
        hold(HOLD, "ं", "ँ", "ः", NUKTA);
        hold(HOLD, "ो", "ॉ", "ॊ", OM);
        hold(HOLD, "ओ", "ऑ", "ऒ", OM);
        hold(HOLD, "े", "ॅ", "ॆ");
        hold(HOLD, "ए", "ऍ", "ऎ");
        hold(HOLD, DANDA, DOUBLE_DANDA, OM, ".");
        hold(SANSKRIT, "ा", AVAGRAHA);
        hold(SANSKRIT, "ृ", "ॄ", "ॢ", "ॣ");
        hold(SANSKRIT, "ऋ", "ॠ", "ऌ", "ॡ");
        hold(SANSKRIT, "्", "॑", "॒");
        hold(SANSKRIT, "ं", "॑", "॒");
        hold(SANSKRIT, DANDA, AVAGRAHA);
    }
    private static void hold(Map<String, String[]> map, String key, String... values) { map.put(key, values); }

    /** A key of the Devanagari letter rows (either layer) or the danda. */
    public static boolean key(String value) {
        if (value == null || value.length() != 1) return false;
        if (value.equals(DANDA)) return true;
        for (int i = 0; i < ROWS.length; i++) if (ROWS[i].contains(value) || SHIFT_ROWS[i].contains(value)) return true;
        return false;
    }
    /** The Shift layer's character on the same key; keys outside the rows are unchanged. */
    public static String shifted(String value) {
        if (value == null || value.length() != 1) return value;
        for (int i = 0; i < ROWS.length; i++) { int at = ROWS[i].indexOf(value); if (at >= 0) return SHIFT_ROWS[i].substring(at, at + 1); }
        return value;
    }
    /** The long-press options for the character a key shows, without the character itself. */
    public static List<String> variants(String shown, boolean sanskrit) {
        List<String> out = new ArrayList<>();
        if (shown == null) return out;
        int top = ROWS[0].indexOf(shown); if (top < 0) top = SHIFT_ROWS[0].indexOf(shown);
        if (top >= 0 && top < DIGITS.length()) out.add(DIGITS.substring(top, top + 1));
        int digit = "1234567890".indexOf(shown);
        if (shown.length() == 1 && digit >= 0) out.add(DIGITS.substring(digit, digit + 1));
        for (Map<String, String[]> map : sanskrit ? Arrays.asList(HOLD, SANSKRIT) : Collections.singletonList(HOLD)) {
            String[] values = map.get(shown);
            if (values != null) for (String v : values) if (!out.contains(v)) out.add(v);
        }
        return out;
    }
    static boolean consonant(int cp) { return cp >= 0x0915 && cp <= 0x0939 || cp >= 0x0958 && cp <= 0x095F || cp >= 0x0978 && cp <= 0x097F; }
    public static boolean devanagari(int cp) { return cp >= 0x0900 && cp <= 0x097F || cp >= 0xA8E0 && cp <= 0xA8FF || cp >= 0x1CD0 && cp <= 0x1CFF; }
    public static boolean hasDevanagari(String text) {
        if (text == null) return false;
        for (int i = 0; i < text.length(); ) { int cp = text.codePointAt(i); if (devanagari(cp) && Character.isLetter(cp)) return true; i += Character.charCount(cp); }
        return false;
    }
    /** A Devanagari vowel sign or other mark: backspace removes it alone, so कि becomes क. */
    public static boolean mark(int cp) {
        int type = Character.getType(cp);
        return devanagari(cp) && (type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK);
    }

    /** What a key writes: delete this many UTF-16 units before the cursor, then insert the text. */
    public static final class Edit {
        public final int delete; public final String text;
        Edit(int delete, String text) { this.delete = delete; this.text = text; }
        @Override public String toString() { return delete + ":" + text; }
    }
    /**
     * A vowel sign needs a consonant: after one (or its nukta) it is written as typed; with nothing to attach to it
     * becomes the independent vowel (ा → आ), and right after अ it joins it (अ + ा → आ, अ + ो → ओ), as Gboard does.
     */
    public static Edit compose(String before, String value) {
        int sign = value == null || value.length() != 1 ? -1 : MATRAS.indexOf(value);
        if (sign < 0) return new Edit(0, value == null ? "" : value);
        int previous = before == null || before.isEmpty() ? -1 : before.codePointBefore(before.length());
        if (previous == 0x093C && before.length() > 1) previous = before.codePointBefore(before.length() - 1);
        if (consonant(previous)) return new Edit(0, value);
        if (previous == 'अ') {
            int joined = "ाोौॉॅ".indexOf(value);
            if (joined >= 0) return new Edit(1, "आओऔऑऍ".substring(joined, joined + 1));
        }
        return new Edit(0, VOWELS.substring(sign, sign + 1));
    }
    /** Sentence ends: the danda and double danda, as well as . ! ? */
    public static boolean sentenceEnd(int cp) { return cp == '।' || cp == '॥'; }

    /**
     * Which of Hindi and Sanskrit a Devanagari word is evidence for. The avagraha and Vedic accents are Sanskrit;
     * otherwise the language whose pack ranks the word higher; otherwise Hindi when it is on. Null if neither is on.
     */
    public static String language(String word, Collection<String> enabled, LanguageDetector.Ranks ranks) {
        boolean hi = enabled.contains("hi"), sa = enabled.contains("sa");
        if (!hi && !sa) return null;
        if (hi != sa) return hi ? "hi" : "sa";
        if (word.contains(AVAGRAHA) || word.contains("॑") || word.contains("॒")) return "sa";
        String folded = LanguageEngine.fold(word);
        int h = ranks == null ? -1 : ranks.rank("hi", folded), s = ranks == null ? -1 : ranks.rank("sa", folded);
        if (s >= 0 && (h < 0 || s < h)) return "sa";
        return "hi";
    }
    public static boolean indic(String code) { return "hi".equals(code) || "sa".equals(code); }
}
