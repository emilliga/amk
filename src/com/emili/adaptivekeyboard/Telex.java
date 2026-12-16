package com.emili.adaptivekeyboard;

import java.text.Normalizer;
import java.util.*;

/**
 * Vietnamese Telex (owner, 13 Dec 2026: "Telex"): the word a sequence of keys types. aa â, aw ă, ee ê, oo ô, ow ơ, uw ư,
 * uow ươ, w ư, dd đ; s f r x j are the tones and z removes one; the same key again undoes it (ass → as, aaa → aa). Letters
 * and tone are kept apart and the tone is placed again after every key (hoaf → hoà, + n → hoàn), modern orthography.
 * Keys that cannot form a Vietnamese syllable stay as typed (alpha, adrenalin). Open ươ is written uơ (thuở).
 * Mirrors scripts/telex.py and Telex.swift; contract docs/telex-vectors.json (tests/TelexTest.java).
 */
final class Telex {
    private static final String TONE_KEYS = "sfrxj";
    private static final String[] TONE_MARKS = {"́", "̀", "̉", "̃", "̣"};
    private static final String VOWELS = "aăâeêioôơuưy", MARKED = "ăâêôơư";
    private static final List<String> FINALS = Arrays.asList("", "c", "ch", "m", "n", "ng", "nh", "p", "t");
    private static final List<String> INITIALS = Arrays.asList("", "b", "c", "ch", "d", "đ", "g", "gh", "gi", "h", "k", "kh", "l", "m", "n", "ng", "ngh", "nh", "p", "ph", "q", "qu", "r", "s", "t", "th", "tr", "v", "x");
    private static final Set<String> NUCLEI = new HashSet<>(Arrays.asList("a", "e", "i", "o", "u", "y", "ai", "ao", "au", "ay", "eo", "eu", "ia", "ie", "iu", "oa", "oe", "oi", "ua", "ue", "ui", "uo",
            "uy", "ye", "uu", "ieu", "oai", "oao", "oay", "oeo", "uay", "uoi", "uya", "uye", "uyu", "uou", "yeu"));

    private Telex() {}

    private static char lower(char c) { return Character.toLowerCase(c); }
    private static boolean vowel(char c) { return VOWELS.indexOf(lower(c)) >= 0; }
    private static char cased(char model, char letter) { return Character.isUpperCase(model) ? Character.toUpperCase(letter) : letter; }
    private static String low(List<Character> letters, int from, int to) { StringBuilder b = new StringBuilder(); for (int i = from; i < to; i++) b.append(lower(letters.get(i))); return b.toString(); }
    private static String bare(String text) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < text.length(); i++) b.append(Normalizer.normalize(String.valueOf(text.charAt(i)), Normalizer.Form.NFD).charAt(0));
        return b.toString().replace('đ', 'd');
    }

    /** {start, end} of the vowel group, after qu- and gi- consonants; null without a vowel. */
    static int[] vowelSpan(List<Character> letters) {
        int start = -1;
        for (int i = 0; i < letters.size(); i++) if (vowel(letters.get(i))) { start = i; break; }
        if (start < 0) return null;
        int end = start;
        while (end + 1 < letters.size() && vowel(letters.get(end + 1))) end++;
        if (start > 0 && lower(letters.get(start - 1)) == 'q' && lower(letters.get(start)) == 'u' && end > start) start++;
        else if (start > 0 && lower(letters.get(start - 1)) == 'g' && lower(letters.get(start)) == 'i' && end > start) start++;
        return new int[]{start, end};
    }

    private static boolean syllable(List<Character> letters, int[] span) {
        return span != null && FINALS.contains(low(letters, span[1] + 1, letters.size()));
    }

    static boolean vietnamese(List<Character> letters) {
        String text = low(letters, 0, letters.size());
        int start = -1;
        for (int i = 0; i < text.length(); i++) if (VOWELS.indexOf(text.charAt(i)) >= 0) { start = i; break; }
        if (start < 0) { for (String initial : INITIALS) if (initial.startsWith(text)) return true; return false; }
        int end = start;
        while (end + 1 < text.length() && VOWELS.indexOf(text.charAt(end + 1)) >= 0) end++;
        String head = text.substring(0, start), cluster = text.substring(start, end + 1), tail = text.substring(end + 1);
        for (int i = 0; i < tail.length(); i++) if (VOWELS.indexOf(tail.charAt(i)) >= 0) return false;
        if (head.equals("q") && cluster.startsWith("u") && cluster.length() > 1) { head = "qu"; cluster = cluster.substring(1); }
        else if (head.equals("g") && bare(cluster).startsWith("i") && cluster.length() > 1) { head = "gi"; cluster = cluster.substring(1); }
        if (!INITIALS.contains(head) || !NUCLEI.contains(bare(cluster))) return false;
        for (String f : FINALS) if (f.startsWith(tail)) return true;
        return false;
    }

    static int tonePosition(List<Character> letters) {
        int[] span = vowelSpan(letters);
        if (span == null) return -1;
        int start = span[0], end = span[1];
        List<Integer> marked = new ArrayList<>();
        for (int i = start; i <= end; i++) if (MARKED.indexOf(lower(letters.get(i))) >= 0) marked.add(i);
        if (!marked.isEmpty()) {
            for (int i : marked) if (lower(letters.get(i)) == 'ơ') return i;
            return marked.size() > 1 && lower(letters.get(marked.get(0))) == 'ư' ? marked.get(marked.size() - 1) : marked.get(0);
        }
        if (end == start) return start;
        if (end + 1 < letters.size()) return end;
        if (end - start == 2) return start + 1;
        String pair = low(letters, start, end + 1);
        return pair.equals("oa") || pair.equals("oe") || pair.equals("uy") ? start + 1 : start;
    }

    static String render(List<Character> source, char tone) {
        List<Character> letters = new ArrayList<>(source);
        int n = letters.size();
        if (n >= 2 && lower(letters.get(n - 2)) == 'ư' && lower(letters.get(n - 1)) == 'ơ') letters.set(n - 2, cased(letters.get(n - 2), 'u'));
        StringBuilder out = new StringBuilder();
        int at = tone == 0 ? -1 : tonePosition(letters);
        for (int i = 0; i < letters.size(); i++) {
            out.append(letters.get(i));
            if (i == at) out.append(TONE_MARKS[TONE_KEYS.indexOf(tone)]);
        }
        return Normalizer.normalize(out, Normalizer.Form.NFC);
    }

    static String compose(String keys) {
        List<Character> letters = new ArrayList<>(); char tone = 0; boolean undone = false;
        for (int k = 0; k < keys.length(); k++) {
            char key = keys.charAt(k), low = lower(key);
            boolean anyVowel = false; for (char c : letters) if (vowel(c)) { anyVowel = true; break; }
            if (TONE_KEYS.indexOf(low) >= 0 && anyVowel) {
                if (tone == low) { tone = 0; letters.add(key); undone = true; } else tone = low;
                continue;
            }
            if (low == 'z' && tone != 0) { tone = 0; continue; }
            if (low == 'a' || low == 'e' || low == 'o') {
                char hat = low == 'a' ? 'â' : low == 'e' ? 'ê' : 'ô';
                int[] span = vowelSpan(letters); if (!syllable(letters, span)) span = null;
                if (span != null && (lower(letters.get(span[1])) == low || lower(letters.get(span[1])) == hat)) {
                    int i = span[1];
                    if (lower(letters.get(i)) == low) { letters.set(i, cased(letters.get(i), hat)); continue; }
                    letters.set(i, cased(letters.get(i), low)); letters.add(key); undone = true; continue;
                }
            }
            if (low == 'w') {
                int[] span = vowelSpan(letters); if (!syllable(letters, span)) span = null;
                List<Integer> cluster = new ArrayList<>(); if (span != null) for (int i = span[0]; i <= span[1]; i++) cluster.add(i);
                int pair = -1;
                for (int j = 0; j + 1 < cluster.size(); j++) { char a = lower(letters.get(cluster.get(j))), b = lower(letters.get(cluster.get(j + 1))); if ((a == 'u' || a == 'ư') && b == 'o') pair = j; }
                if (pair >= 0) { int u = cluster.get(pair); letters.set(u, cased(letters.get(u), 'ư')); letters.set(u + 1, cased(letters.get(u + 1), 'ơ')); continue; }
                int target = -1; for (int i : cluster) { char c = lower(letters.get(i)); if (c == 'a' || c == 'o' || c == 'u') target = i; }
                if (target >= 0) { char c = lower(letters.get(target)); letters.set(target, cased(letters.get(target), c == 'a' ? 'ă' : c == 'o' ? 'ơ' : 'ư')); continue; }
                int done = -1; for (int i : cluster) { char c = lower(letters.get(i)); if (c == 'ă' || c == 'ơ' || c == 'ư') done = i; }
                if (done >= 0) { char c = lower(letters.get(done)); letters.set(done, cased(letters.get(done), c == 'ă' ? 'a' : c == 'ơ' ? 'o' : 'u')); letters.add(key); undone = true; continue; }
                letters.add(cased(key, 'ư')); continue;
            }
            if (low == 'd' && letters.size() == 1 && (lower(letters.get(0)) == 'd' || lower(letters.get(0)) == 'đ')) {
                if (lower(letters.get(0)) == 'd') { letters.set(0, cased(letters.get(0), 'đ')); continue; }
                letters.set(0, cased(letters.get(0), 'd')); letters.add(key); undone = true; continue;
            }
            letters.add(key);
        }
        return undone || vietnamese(letters) ? render(letters, tone) : keys;
    }
}
