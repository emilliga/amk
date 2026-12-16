package com.emili.adaptivekeyboard;

/**
 * Bengali (owner, 15 Dec 2026: "let's add the suggested languages"): InScript, the Devanagari layout in Bengali script
 * (each letter is its Devanagari key's character + 0x80), with য় ড় ঢ় where Devanagari has व ऱ ळ, and ৎ on long press of
 * ত. Shift is the second set of letters. Mirrors Bengali.swift; a vowel sign with no consonant before it becomes the
 * independent vowel (া → আ), and after অ joins it (অ + া → আ), as Devanagari.compose does.
 */
final class Bengali {
    private Bengali() {}
    static final String[] ROWS = {"ৌৈাীূবহগদজড", "োে্িুপরকতচট", "ংমনয়লসযৃ"};
    static final String[] SHIFT_ROWS = {"ঔঐআঈঊভঙঘধঝঢ", "ওএঅইউফড়খথছঠ", "ঁণঞষঢ়শঃঋ"};
    private static final String MATRAS = "ািীুূৃৄেৈোৌ", VOWELS = "আইঈউঊঋৠএঐওঔ";

    static boolean key(String value) {
        if (value == null || value.length() != 1) return false;
        for (int i = 0; i < ROWS.length; i++) if (ROWS[i].contains(value) || SHIFT_ROWS[i].contains(value)) return true;
        return "ৎ".equals(value) || Devanagari.DANDA.equals(value);
    }
    static String shifted(String value) {
        for (int i = 0; i < ROWS.length; i++) { int at = ROWS[i].indexOf(value); if (at >= 0) return SHIFT_ROWS[i].substring(at, at + 1); }
        return value;
    }
    /** ৎ on long press of ত; the danda (beside the space bar, as in Hindi) holds ॥ and the full stop. */
    static java.util.List<String> variants(String shown) {
        return "ত".equals(shown) ? java.util.Collections.singletonList("ৎ") : Devanagari.DANDA.equals(shown) ? java.util.Arrays.asList(Devanagari.DOUBLE_DANDA, ".") : java.util.Collections.<String>emptyList();
    }
    static boolean consonant(int cp) { return cp >= 0x0995 && cp <= 0x09B9 || cp >= 0x09DC && cp <= 0x09DF; }
    static boolean bengali(int cp) { return cp >= 0x0980 && cp <= 0x09FF; }

    /** য় ড় ঢ় are single keys but typed as letter + nukta, their normalized (NFC) spelling, which the packs use. */
    static String typed(String value) {
        return "\u09DF".equals(value) ? "\u09AF\u09BC" : "\u09DC".equals(value) ? "\u09A1\u09BC" : "\u09DD".equals(value) ? "\u09A2\u09BC" : value;
    }
    static Devanagari.Edit compose(String before, String value) {
        value = typed(value);
        int sign = value == null || value.length() != 1 ? -1 : MATRAS.indexOf(value);
        if (sign < 0) return new Devanagari.Edit(0, value == null ? "" : value);
        int previous = before == null || before.isEmpty() ? -1 : before.codePointBefore(before.length());
        if (previous == 0x09BC && before.length() > 1) previous = before.codePointBefore(before.length() - 1);
        if (consonant(previous)) return new Devanagari.Edit(0, value);
        if (previous == 'অ') {
            int joined = "াোৌ".indexOf(value);
            if (joined >= 0) return new Devanagari.Edit(1, "আওঔ".substring(joined, joined + 1));
        }
        return new Devanagari.Edit(0, VOWELS.substring(sign, sign + 1));
    }
}
