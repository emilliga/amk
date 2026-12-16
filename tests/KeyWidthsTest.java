package com.emili.adaptivekeyboard;

import java.util.*;

/**
 * Owner, 16 Dec 2026: a user's screenshot showed shift and delete squeezed on the Russian letters; "check in all of our
 * keyboards that every button has the proper space". Every alphabet and Latin layout, with and without the apostrophe
 * key, is measured with the weights the keyboard draws (KeyboardLayout.weight(value, row, pitch)). Mirrors
 * testKeyWidthsInEveryAlphabet on iOS.
 */
public final class KeyWidthsTest {
    static int checks;
    static void check(boolean ok, String what) { checks++; if (!ok) throw new AssertionError(what); }

    static final String[] ALPHABETS = {"latin", "telex", "cyrillic", "ukrainian", "greek", "arabic", "urdu", "hangul", "bengali",
            "thai", "devanagari", "pinyin", "zhuyin", "kana", "romaji"};
    static final String[] LAYOUTS = {"QWERTY", "QWERTZ", "AZERTY"};

    /** Each key's share of the row's width. */
    static float[] shares(String[] row, int pitch) {
        float total = 0; for (String key : row) total += KeyboardLayout.weight(key, row, pitch);
        float[] out = new float[row.length];
        for (int i = 0; i < row.length; i++) out[i] = KeyboardLayout.weight(row[i], row, pitch) / total;
        return out;
    }

    static void measure(String name, String[][] rows) {
        String[][] letters = Arrays.copyOf(rows, rows.length - 1);
        int pitch = KeyboardLayout.pitch(letters);
        float column = 1f / pitch;
        for (String[] row : letters) {
            float[] share = shares(row, pitch);
            float letter = 1;
            for (int i = 0; i < row.length; i++) {
                String key = row[i];
                boolean side = key.equals("⇧") || key.equals("⌫");
                if (!side) letter = Math.min(letter, share[i]);
                // No key may be narrower than one in thirteen of the keyboard (Ukrainian's 12-key row is the widest).
                check(share[i] >= 1f / 13, name + ": " + key + " is " + share[i] + " of the row in " + String.join("", row));
            }
            if (row.length > 2 && row[0].equals("⇧")) {
                check(row[row.length - 1].equals("⌫"), name + ": the shift row ends with delete");
                // The screenshot's fault: shift and delete at least 1.35 letters wide, and both the same.
                check(share[0] >= KeyboardLayout.MIN_SIDE_KEY * letter - 1e-5f && Math.abs(share[0] - share[row.length - 1]) < 1e-5f,
                        name + ": shift " + share[0] + " and delete " + share[row.length - 1] + " against letters " + letter);
                // Letters on the shift row stay close to the other rows' columns.
                check(letter >= 0.85f * column - 1e-5f && letter <= column + 1e-5f, name + ": shift-row letters " + letter + " against columns " + column);
            }
        }
    }

    public static void main(String[] args) {
        for (String alphabet : ALPHABETS)
            for (String layout : LAYOUTS)
                for (boolean script : new boolean[]{false, true}) {
                    String[][] rows = KeyboardLayout.keyRowsFor(layout, alphabet, script);
                    measure(alphabet + "/" + layout + (script ? "/script" : ""), rows);
                    if (alphabet.equals("latin")) measure("latin+apostrophe/" + layout, KeyboardLayout.withApostrophe(rows));
                }
        // The reported case, in numbers: Russian ⇧ and ⌫ were each a letter wide or less; now 1.35 letters.
        String[][] russian = KeyboardLayout.keyRowsFor("QWERTY", "cyrillic", true);
        int pitch = KeyboardLayout.pitch(Arrays.copyOf(russian, russian.length - 1));
        check(pitch == 11 && KeyboardLayout.weight("⇧", russian[2], pitch) == 1.35f, "Russian: pitch 11, shift 1.35 letters");
        // QWERTY keeps letters on the ten columns, and shift and delete take a column and a half each.
        String[][] qwerty = KeyboardLayout.keyRowsFor("QWERTY", "latin", false);
        check(KeyboardLayout.weight("⇧", qwerty[2], 10) == 1.5f && KeyboardLayout.weight("⌫", qwerty[2], 10) == 1.5f, "QWERTY: shift and delete 1.5 columns");
        // Rows without shift keep their old weights (the symbols layer's delete, the bottom row).
        check(KeyboardLayout.weight("⌫", new String[]{"+", "-", "⌫"}, 10) == KeyboardLayout.weight("⌫"), "delete elsewhere is unchanged");
        System.out.println("KeyWidthsTest: " + checks + " checks passed");
    }
}
