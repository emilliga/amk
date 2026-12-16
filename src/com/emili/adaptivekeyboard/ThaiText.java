package com.emili.adaptivekeyboard;

import java.util.*;
import java.util.function.Predicate;

/**
 * Thai is written without spaces between words, so a Thai run is split into words here (owner, 12 Dec 2026: "Build a
 * thai ... dictionary and respective keyboard"). Cuts fall only between letter clusters: never before a combining
 * mark or ะ า ำ ๅ ๆ ฯ, never after a leading vowel เ แ โ ใ ไ. The split has the fewest letters outside known words,
 * then the fewest pieces; neighbouring unknown clusters join, so a word still being typed stays whole.
 * Mirrors scripts/thai_text.py and ThaiText.swift; contract docs/thai-word-vectors.json.
 */
final class ThaiText {
    static final int LONGEST = 20, RUN = 30;
    private static final String FOLLOWING = "ะาำๅๆฯ", LEADING = "เแโใไ";
    private ThaiText() {}

    /**
     * The Thai keys: Kedmanee, the standard Thai layout (TIS 820-2538) that Gboard and iOS use, in its four rows; Shift
     * gives each key's Kedmanee second character (ภ → ๓, ะ → ธ, ด → โ). ฃ and ฅ (obsolete)
     * are on long press of ข and ค.
     */
    static final String[] ROWS = {"ๅ/-ภถุึคตจขช", "ๆไำพะัีรนยบล", "ฟหกดเ้่าสวง", "ผปแอิืทมใฝ"};
    static final String[] SHIFT_ROWS = {"+๑๒๓๔ู฿๕๖๗๘๙", "๐\"ฎฑธํ๊ณฯญฐ,", "ฤฆฏโฌ็๋ษศซ.", "()ฉฮฺ์?ฒฬฦ"};
    /** A key of the Thai rows (either layer). */
    static boolean key(String value) {
        if (value == null || value.length() != 1) return false;
        for (int i = 0; i < ROWS.length; i++) if (ROWS[i].contains(value) || SHIFT_ROWS[i].contains(value)) return true;
        return false;
    }
    /** The Shift layer's character on the same key; anything else unchanged. */
    static String shifted(String value) {
        if (value == null || value.length() != 1) return value;
        for (int i = 0; i < ROWS.length; i++) { int at = ROWS[i].indexOf(value); if (at >= 0) return SHIFT_ROWS[i].substring(at, at + 1); }
        return value;
    }
    /** Long-press options for the character a key shows, without the character itself. */
    static List<String> variants(String shown) {
        if ("ข".equals(shown)) return Collections.singletonList("ฃ");
        if ("ค".equals(shown)) return Collections.singletonList("ฅ");
        return Collections.emptyList();
    }

    static boolean thai(char c) { return c >= 'ก' && c <= '๛'; }
    static boolean endsInThai(String text) { return text != null && !text.isEmpty() && thai(text.charAt(text.length() - 1)); }

    static boolean boundary(String run, int i) {
        char c = run.charAt(i), before = run.charAt(i - 1);
        int type = Character.getType(c);
        return !(type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK || FOLLOWING.indexOf(c) >= 0 || LEADING.indexOf(before) >= 0);
    }

    /** The run's words, in order. */
    static List<String> words(String run, Predicate<String> known) {
        int n = run.length();
        List<Integer> cuts = new ArrayList<>(); cuts.add(0);
        for (int i = 1; i < n; i++) if (boundary(run, i)) cuts.add(i);
        cuts.add(n);
        Map<Integer, int[]> best = new HashMap<>();   // cut -> {unknown letters, pieces, previous cut, known (1/0)}
        best.put(0, new int[]{0, 0, -1, 0});
        Map<String, Boolean> seen = new HashMap<>();
        for (int k = 1; k < cuts.size(); k++) {
            int end = cuts.get(k);
            for (int j = 0; j < k; j++) {
                int start = cuts.get(j);
                int[] from = best.get(start);
                if (from == null) continue;
                String piece = run.substring(start, end);
                boolean isKnown = end - start <= LONGEST && seen.computeIfAbsent(piece, known::test);
                if (!isKnown && j != k - 1) continue;
                int[] candidate = {from[0] + (isKnown ? 0 : end - start), from[1] + 1, start, isKnown ? 1 : 0};
                int[] current = best.get(end);
                if (current == null || candidate[0] < current[0] || candidate[0] == current[0] && candidate[1] < current[1]) best.put(end, candidate);
            }
        }
        LinkedList<String> pieces = new LinkedList<>(); LinkedList<Boolean> knowns = new LinkedList<>();
        for (int end = n; end > 0; ) { int[] b = best.get(end); pieces.addFirst(run.substring(b[2], end)); knowns.addFirst(b[3] == 1); end = b[2]; }
        List<String> out = new ArrayList<>(); List<Boolean> outKnown = new ArrayList<>();
        for (int i = 0; i < pieces.size(); i++) {
            int last = out.size() - 1;
            if (last >= 0 && !knowns.get(i) && !outKnown.get(last)) out.set(last, out.get(last) + pieces.get(i));
            else { out.add(pieces.get(i)); outKnown.add(knowns.get(i)); }
        }
        return out;
    }

    /** The Thai word at the end of text; text that doesn't end in Thai is returned as is. */
    static String lastWord(String text, Predicate<String> known) {
        if (!endsInThai(text)) return text;
        int start = text.length();
        while (start > 0 && text.length() - start < RUN && thai(text.charAt(start - 1))) start--;
        while (start > 0 && thai(text.charAt(start - 1)) && start < text.length() - 1 && !boundary(text, start)) start++;
        List<String> words = words(text.substring(start), known);
        return words.get(words.size() - 1);
    }
}
