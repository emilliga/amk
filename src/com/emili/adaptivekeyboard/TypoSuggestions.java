package com.emili.adaptivekeyboard;

import java.util.*;

/**
 * Typo corrections and missing-space splits for an unrecognised word (P6 item 2).
 * Pure Java over in-memory lists of each language's common words.
 *
 * Corrections use a keyboard-aware Damerau-Levenshtein distance: neighbouring keys,
 * swapped letters and doubled letters are cheaper mistakes. Accents are folded, so
 * they never count. Frequency breaks ties, and the detected language goes first.
 * AMK never applies these by itself; they are offered on the strip only.
 * Mirrored in ios/Shared/TypoSuggestions.swift.
 */
public final class TypoSuggestions {
    /** Words of one language with rank below {@link #COMMON_RANK}, most frequent first. */
    public static final class WordList {
        final String language; final String[] folded, words; final int[] ranks, lengths; final long[] letters; final char[] first, second;
        private final Map<String, Integer> index = new HashMap<>();
        public WordList(String language, List<String[]> rows) {
            // rows: {word, folded, rank}, in rank order; the first spelling per folded form wins.
            this.language = language;
            List<String[]> kept = new ArrayList<>();
            for (String[] row : rows) if (!index.containsKey(row[1])) { index.put(row[1], kept.size()); kept.add(row); }
            folded = new String[kept.size()]; words = new String[kept.size()]; ranks = new int[kept.size()]; letters = new long[kept.size()];
            lengths = new int[kept.size()]; first = new char[kept.size()]; second = new char[kept.size()];
            for (int i = 0; i < kept.size(); i++) { words[i] = kept.get(i)[0]; folded[i] = kept.get(i)[1]; ranks[i] = Integer.parseInt(kept.get(i)[2]); letters[i] = letters(folded[i]);
                lengths[i] = folded[i].length(); first[i] = lengths[i] > 0 ? folded[i].charAt(0) : 0; second[i] = lengths[i] > 1 ? folded[i].charAt(1) : 0; }
        }
        /** Rank of a folded form, or -1. */
        public int rank(String form) { Integer i = index.get(form); return i == null ? -1 : ranks[i]; }
        String word(String form) { Integer i = index.get(form); return i == null ? form : words[i]; }
        public int size() { return folded.length; }
    }

    public static final class Correction {
        public final String word, language; public final double cost, distance; public final boolean split; final int lengthChange;
        Correction(String word, String language, double cost, boolean split) { this(word, language, cost, split, 0, 0); }
        Correction(String word, String language, double cost, boolean split, double distance, int lengthChange) {
            this.word = word; this.language = language; this.cost = cost; this.split = split; this.distance = distance; this.lengthChange = lengthChange;
        }
        @Override public String toString() { return word + "/" + language + "/" + String.format(Locale.ROOT, "%.2f", cost); }
    }

    static final int COMMON_RANK = 20000;

    /** Which characters a word uses, one bit per character (folded into 64 bits). */
    static long letters(String word) {
        long mask = 0;
        for (int i = 0; i < word.length(); i++) mask |= 1L << (word.charAt(i) & 63);
        return mask;
    }
    static final int MIN_LENGTH = 3, MAX_LENGTH = 24;
    // Edit costs in tenths, so the inner loop stays in integers.
    static final int SUBSTITUTE = 10, NEIGHBOUR = 5, TRANSPOSE = 6, INSERT = 10, DELETE = 10, REPEAT = 5;
    static final double OTHER_LANGUAGE = 0.4;

    private TypoSuggestions() {}

    /** Largest accepted distance for a typed word of this length. */
    static double limit(int length) { return length <= 4 ? 1.0 : length <= 7 ? 1.5 : 2.0; }

    /**
     * Whether a typed token should get corrections at all: letters only, not a name or
     * acronym (capitalised mid-sentence, or all capitals), and long enough.
     */
    public static boolean eligible(String token, boolean sentenceStart) {
        int length = token.codePointCount(0, token.length());
        if (length < MIN_LENGTH || length > MAX_LENGTH) return false;
        for (int i = 0; i < token.length(); ) { int cp = token.codePointAt(i); i += Character.charCount(cp); if (!Character.isLetter(cp) && cp != '\'' && cp != 0x2019) return false; }
        boolean upper = Character.isUpperCase(token.codePointAt(0));
        if (upper && !sentenceStart) return false;
        return !(upper && token.equals(token.toUpperCase(Locale.ROOT)));
    }

    /**
     * The whole trigger: only an eligible token that is not a known word (best rank in any
     * enabled language at or above {@link LanguageDetector#KNOWN_RANK}), has no common
     * completion and is not one of the user's own words gets corrections. A partly typed
     * word such as "hel" has common completions, so it is left alone.
     */
    public static boolean needsHelp(String token, boolean sentenceStart, int bestRank, boolean commonCompletion, boolean personalWord) {
        if (personalWord || commonCompletion || !eligible(token, sentenceStart)) return false;
        return bestRank < 0 || bestRank >= LanguageDetector.KNOWN_RANK;
    }

    /**
     * A rare but listed word (rank from {@link #COMMON_RANK} to the known-word cutoff) is
     * often a frequent misspelling in the subtitle corpus ("goverment" ranks 45,501). It gets
     * a correction only when a word one edit away is at least {@link #RARE_RATIO} times more
     * frequent, so genuine rare words ("serendipity", "aardvark") are left alone.
     */
    public static boolean rareWord(String token, boolean sentenceStart, int bestRank, boolean commonCompletion, boolean personalWord) {
        if (personalWord || commonCompletion || !eligible(token, sentenceStart)) return false;
        if (token.codePointCount(0, token.length()) < RARE_MIN_LENGTH) return false;
        return bestRank >= COMMON_RANK && bestRank < LanguageDetector.KNOWN_RANK;
    }
    // Measured on the v2 packs' en/es/de words ranked 20,000-50,000: about 0.7% get an offer,
    // mostly real misspellings. Shorter words were far noisier (3-4%).
    static final int RARE_RATIO = 20, RARE_MIN_LENGTH = 6;

    /**
     * Corrections for a rare listed word, much more frequent and shaped like a misspelling:
     * a neighbouring key, swapped or doubled letters (0.6 or less), or one missing letter.
     * Dropped or replaced letters are how real words differ ("aback", "afresh"), so they don't count.
     */
    public static List<Correction> rareCorrections(String token, List<WordList> lists, String detected, String layout, int typedRank, int limit) {
        return rareCorrections(token, lists, detected, layout, typedRank, limit, NEVER);
    }
    /** A scan a newer keystroke stops (owner, 10 Dec 2026: the strip fell two or three words behind fast typing). */
    static final java.util.function.BooleanSupplier NEVER = () -> false;
    static List<Correction> rareCorrections(String token, List<WordList> lists, String detected, String layout, int typedRank, int limit, java.util.function.BooleanSupplier stop) {
        List<Correction> found = search(token, lists, detected, layout, Integer.MAX_VALUE, 1.0, typedRank / RARE_RATIO, stop);
        List<Correction> kept = new ArrayList<>();
        for (Correction c : found) if ((c.distance <= 0.6 || c.lengthChange == 1) && kept.size() < limit) kept.add(c);
        return kept;
    }

    /** Up to {@code limit} corrections, cheapest first, the detected language preferred. */
    public static List<Correction> corrections(String token, List<WordList> lists, String detected, String layout, int limit) {
        return corrections(token, lists, detected, layout, limit, NEVER);
    }
    static List<Correction> corrections(String token, List<WordList> lists, String detected, String layout, int limit, java.util.function.BooleanSupplier stop) {
        return search(token, lists, detected, layout, limit, limit(LanguageEngine.fold(token).length()), Integer.MAX_VALUE, stop);
    }

    private static List<Correction> search(String token, List<WordList> lists, String detected, String layout, int limit, double maximum, int maxRank, java.util.function.BooleanSupplier stop) {
        String typed = LanguageEngine.fold(token);
        if (typed.length() < 2) return new ArrayList<>();
        boolean[][] neighbours = adjacency(layout);
        int bound = (int) Math.round(maximum * 10);
        int[][] rows = new int[3][MAX_LENGTH + 4];
        long typedLetters = letters(typed);
        Map<String, Correction> best = new HashMap<>();
        for (WordList list : lists) {
            double penalty = detected != null && !detected.equals(list.language) ? OTHER_LANGUAGE : 0;
            char t0 = typed.charAt(0), t1 = typed.charAt(1); int length = typed.length();
            for (int i = 0; i < list.folded.length; i++) {
                if (list.ranks[i] > maxRank) break; // lists are in rank order
                if ((i & 1023) == 0 && stop.getAsBoolean()) return new ArrayList<>(); // a newer keystroke: stop within 1,024 words
                int size = list.lengths[i];
                if (size < 2 || size > MAX_LENGTH + 2 || Math.abs(size - length) > maximum) continue;
                char c0 = list.first[i], c1 = list.second[i];
                // Typos rarely hit both of the first two letters (see sameStart).
                if (!(c0 == t0 || c1 == t1 || c1 == t0 || c0 == t1)) continue;
                String candidate = list.folded[i];
                if (candidate.equals(typed)) continue;
                // Each letter only one side uses needs an edit of at least NEIGHBOUR.
                int missing = Math.max(Long.bitCount(typedLetters & ~list.letters[i]), Long.bitCount(list.letters[i] & ~typedLetters));
                if (missing * NEIGHBOUR > bound) continue;
                int tenths = distance(typed, candidate, neighbours, bound, rows);
                if (tenths > bound) continue;
                double distance = tenths / 10.0;
                double cost = distance + 0.15 * Math.log10(list.ranks[i] + 10) + penalty;
                Correction current = best.get(candidate);
                if (current == null || cost < current.cost) best.put(candidate, new Correction(list.words[i], list.language, cost, false, distance, size - length));
            }
        }
        List<Correction> result = new ArrayList<>(best.values());
        result.sort(Comparator.comparingDouble((Correction c) -> c.cost).thenComparing(c -> c.word));
        return result.size() > limit ? new ArrayList<>(result.subList(0, limit)) : result;
    }

    /**
     * Splits a run-together word into two or three common words of one language, for
     * example "theexample" into "the example". Returns null when no split is convincing.
     */
    public static Correction split(String token, List<WordList> lists, String detected) {
        String typed = LanguageEngine.fold(token);
        if (typed.length() < 4) return null;
        Correction best = null;
        for (WordList list : lists) {
            double penalty = detected != null && !detected.equals(list.language) ? OTHER_LANGUAGE : 0;
            int n = typed.length();
            for (int i = 1; i < n; i++) {
                String first = typed.substring(0, i);
                if (!usable(list, first)) continue;
                String rest = typed.substring(i);
                if (usable(list, rest)) best = cheaper(best, list, new String[]{first, rest}, penalty);
                if (n > 16) continue;
                for (int j = 1; j < rest.length(); j++) {
                    String second = rest.substring(0, j), third = rest.substring(j);
                    if (usable(list, second) && usable(list, third)) best = cheaper(best, list, new String[]{first, second, third}, penalty);
                }
            }
        }
        if (best == null) return null;
        // Keep the user's capital on the first word.
        String word = Character.isUpperCase(token.codePointAt(0)) ? best.word.substring(0, 1).toUpperCase(Locale.ROOT) + best.word.substring(1) : best.word;
        return new Correction(word, best.language, best.cost, true);
    }

    // Single letters are only words when very common ("a", "y", "e", "à").
    private static boolean usable(WordList list, String form) {
        int rank = list.rank(form);
        return rank >= 0 && (form.length() > 1 || rank < 50);
    }

    private static Correction cheaper(Correction best, WordList list, String[] parts, double penalty) {
        double cost = penalty + 1.0 * (parts.length - 2);
        StringBuilder words = new StringBuilder();
        for (String part : parts) { cost += 0.25 * Math.log10(list.rank(part) + 10); if (words.length() > 0) words.append(' '); words.append(list.word(part)); }
        return best == null || cost < best.cost ? new Correction(words.toString(), list.language, cost, true) : best;
    }

    /**
     * Typos rarely hit both of the first two letters, so a candidate must share the first
     * letter, the second (first letter mistyped), the swapped pair, or match with one
     * letter missing or added at the start.
     */
    static boolean sameStart(String typed, String candidate) {
        char t0 = typed.charAt(0), t1 = typed.charAt(1), c0 = candidate.charAt(0), c1 = candidate.charAt(1);
        // The swapped pair (c0 == t1 && c1 == t0) is covered by c0 == t1.
        return c0 == t0 || c1 == t1 || c1 == t0 || c0 == t1;
    }

    /** Keyboard-aware distance in whole edits, for tests and callers outside the hot loop. */
    static double distance(String a, String b, Map<Character, Set<Character>> unused, double limit) {
        int length = Math.max(a.length(), b.length()) + 2;
        return distance(a, b, adjacency("QWERTY"), (int) Math.round(limit * 10), new int[3][length]) / 10.0;
    }

    /**
     * Optimal-string-alignment distance in tenths, with three reusable rows. Stops as
     * soon as a whole row exceeds {@code bound}.
     */
    static int distance(String a, String b, boolean[][] neighbours, int bound, int[][] rows) {
        int n = a.length(), m = b.length();
        int[] older = rows[0], previous = rows[1], current = rows[2];
        for (int j = 0; j <= m; j++) previous[j] = j * INSERT;
        for (int i = 1; i <= n; i++) {
            char x = a.charAt(i - 1);
            current[0] = i * DELETE;
            int rowBest = current[0];
            // Typing a letter twice ("helllo") is cheaper than another extra letter.
            int delete = i > 1 && a.charAt(i - 2) == x ? REPEAT : DELETE;
            for (int j = 1; j <= m; j++) {
                char y = b.charAt(j - 1);
                int sx = slot(x), sy = slot(y);
                int substitute = x == y ? 0 : sx >= 0 && sy >= 0 && neighbours[sx][sy] ? NEIGHBOUR : SUBSTITUTE;
                int value = Math.min(Math.min(previous[j] + delete, current[j - 1] + INSERT), previous[j - 1] + substitute);
                if (i > 1 && j > 1 && x == b.charAt(j - 2) && a.charAt(i - 2) == y && x != y) value = Math.min(value, older[j - 2] + TRANSPOSE);
                current[j] = value;
                if (value < rowBest) rowBest = value;
            }
            if (rowBest > bound) return rowBest;
            int[] spare = older; older = previous; previous = current; current = spare;
        }
        return previous[m];
    }

    private static final Map<String, boolean[][]> ADJACENCY = new HashMap<>();

    /** Table slot of a letter: ASCII as is, Cyrillic U+0400-U+047F after it (P6 item 13), else -1. */
    static int slot(char c) { return c < 128 ? c : c >= 0x400 && c < 0x480 ? 128 + (c - 0x400) : c >= 0x370 && c < 0x400 ? 256 + (c - 0x370) : -1; }
    static final int SLOTS = 400;

    /** The neighbour table as a flat lookup for ASCII and Cyrillic letters. */
    static synchronized boolean[][] adjacency(String layout) {
        String name = layout == null ? "QWERTY" : layout;
        boolean[][] table = ADJACENCY.get(name);
        if (table != null) return table;
        table = new boolean[SLOTS][SLOTS];
        for (Map.Entry<Character, Set<Character>> entry : neighbours(name).entrySet())
            for (char near : entry.getValue()) { int a = slot(entry.getKey()), b = slot(near); if (a >= 0 && b >= 0) table[a][b] = true; }
        ADJACENCY.put(name, table);
        return table;
    }

    private static final Map<String, Map<Character, Set<Character>>> NEIGHBOURS = new HashMap<>();

    /** Letters whose key centres are at most about one key apart on the given layout. */
    static synchronized Map<Character, Set<Character>> neighbours(String layout) {
        String name = layout == null ? "QWERTY" : layout;
        Map<Character, Set<Character>> cached = NEIGHBOURS.get(name);
        if (cached != null) return cached;
        Map<Character, Set<Character>> result = new HashMap<>();
        // Latin and Cyrillic keys are never on screen together, so they are measured separately.
        near(KeyboardLayout.rows(name), result);
        near(KeyboardLayout.CYRILLIC, result);
        near(KeyboardLayout.GREEK, result);
        NEIGHBOURS.put(name, result);
        return result;
    }
    private static void near(String[] rows, Map<Character, Set<Character>> result) {
        // The top two rows are centred in ten key widths; the bottom row starts after shift.
        Map<Character, double[]> centres = new HashMap<>();
        for (int r = 0; r < rows.length; r++) {
            double offset = r < 2 ? (10 - rows[r].length()) / 2.0 : 1.0;
            for (int c = 0; c < rows[r].length(); c++) centres.put(rows[r].charAt(c), new double[]{offset + c, r});
        }
        for (Map.Entry<Character, double[]> a : centres.entrySet()) {
            Set<Character> near = new HashSet<>();
            for (Map.Entry<Character, double[]> b : centres.entrySet()) {
                if (a.getKey().equals(b.getKey())) continue;
                double dx = a.getValue()[0] - b.getValue()[0], dy = a.getValue()[1] - b.getValue()[1];
                if (dx * dx + dy * dy <= 1.3 * 1.3) near.add(b.getKey());
            }
            result.put(a.getKey(), near);
        }
    }
}
