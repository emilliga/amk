package com.emili.adaptivekeyboard;

import java.util.*;

/**
 * Arabic clitic stems (owner, 13 Dec 2026: "Prefixes first"; docs/arabic-plan.md phase 3). Arabic writes و ف, ب ك ل, the
 * article ال (ل + ال is لل) and the future س onto a word, and pronouns after it: وبالكتاب must reach كتاب. A lookup tries
 * these stems only after the exact word and its forms fail, and only for Arabic. Input: the folded word (fold v3).
 * Cheapest strip first: costs in tenths, the article cheap, single letters dear (they are often the word's own letter).
 * Mirrors scripts/arabic_clitics.py and ArabicClitics.swift; contract docs/arabic-clitic-vectors.json.
 */
final class ArabicClitics {
    private static final String[][] CONJUNCTIONS = {{"", "0"}, {"و", "12"}, {"ف", "12"}};
    private static final String[][] PREPOSITIONS = {{"", "0"}, {"ب", "15"}, {"ك", "15"}, {"ل", "15"}};
    private static final String[][] ARTICLE = {{"", "0"}, {"ال", "5"}};
    private static final String FUTURE = "س";
    private static final int FUTURE_COST = 15, SUFFIX_LETTER = 10, MIN_STEM = 2;
    static final String[] SUFFIXES = {"كما", "هما", "ني", "نا", "ها", "هم", "هن", "كم", "كن", "ه", "ك", "ي"};
    /** (prefix, cost), cheapest first, then the longer prefix, then by text. */
    static final List<Map.Entry<String, Integer>> PREFIXES;
    static {
        Map<String, Integer> all = new LinkedHashMap<>();
        for (String[] c : CONJUNCTIONS) {
            for (String[] p : PREPOSITIONS) for (String[] a : ARTICLE) {
                boolean lil = p[0].equals("ل") && a[0].equals("ال");
                String joined = lil ? "لل" : p[0] + a[0];
                all.putIfAbsent(c[0] + joined, Integer.parseInt(c[1]) + Integer.parseInt(p[1]) + Integer.parseInt(a[1]) - (lil ? 10 : 0)); // لل is nearly always li + al
            }
            all.putIfAbsent(c[0] + FUTURE, Integer.parseInt(c[1]) + FUTURE_COST);
        }
        List<Map.Entry<String, Integer>> list = new ArrayList<>(all.entrySet());
        list.sort((x, y) -> x.getValue() != (int) y.getValue() ? Integer.compare(x.getValue(), y.getValue())
                : x.getKey().length() != y.getKey().length() ? Integer.compare(y.getKey().length(), x.getKey().length()) : x.getKey().compareTo(y.getKey()));
        PREFIXES = Collections.unmodifiableList(list);
    }

    /** Candidate stems of a folded Arabic word, cheapest strip first; never the word itself, each at least 2 letters. */
    static List<String> stems(String folded) {
        List<int[]> keys = new ArrayList<>(); List<String> words = new ArrayList<>();
        for (Map.Entry<String, Integer> prefix : PREFIXES) {
            if (!folded.startsWith(prefix.getKey())) continue;
            String base = folded.substring(prefix.getKey().length());
            for (int s = -1; s < SUFFIXES.length; s++) {
                String suffix = s < 0 ? "" : SUFFIXES[s];
                if (!suffix.isEmpty() && !base.endsWith(suffix)) continue;
                String stem = base.substring(0, base.length() - suffix.length());
                if (stem.codePointCount(0, stem.length()) < MIN_STEM || stem.equals(folded)) continue;
                int total = prefix.getValue() + SUFFIX_LETTER * suffix.codePointCount(0, suffix.length());
                keys.add(new int[]{total, -stem.codePointCount(0, stem.length()), words.size()}); words.add(stem);
                if (!suffix.isEmpty() && stem.endsWith("ت")) {
                    String marbuta = stem.substring(0, stem.length() - 1) + "ه";
                    keys.add(new int[]{total, -marbuta.codePointCount(0, marbuta.length()), words.size()}); words.add(marbuta);
                }
            }
        }
        keys.sort((x, y) -> x[0] != y[0] ? Integer.compare(x[0], y[0]) : x[1] != y[1] ? Integer.compare(x[1], y[1]) : Integer.compare(x[2], y[2]));
        LinkedHashSet<String> out = new LinkedHashSet<>();
        for (int[] key : keys) out.add(words.get(key[2]));
        return new ArrayList<>(out);
    }
}
