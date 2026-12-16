package com.emili.adaptivekeyboard;

import java.util.*;

/**
 * Detects the language of the sentence being typed (P6 item 3), so suggestions in that
 * language can be ranked first. Pure Java; the dictionary supplies word ranks.
 *
 * Evidence comes from the last few completed words of the current sentence:
 * dictionary frequency, split evenly between the enabled languages that share a word
 * (so "fall", "die" or "con" move little), plus letters only some languages use.
 * The multi-word window gives stickiness: one ambiguous word cannot flip a sentence.
 * Mirrored in ios/Shared/LanguageDetector.swift.
 */
public final class LanguageDetector {
    /** Rank of a folded word in one language (1 = most frequent), or -1 when absent. */
    public interface Ranks { int rank(String language, String folded); }

    static final int WINDOW = 6;
    static final int KNOWN_RANK = 50000;
    static final double MINIMUM = 0.6, MARGIN = 0.3;
    private static final String[][] LETTERS = {
        {"ñ", "es"}, {"¿", "es"}, {"¡", "es"}, {"ß", "de"}, {"ä", "de"}, {"ö", "de hu tr"}, {"ü", "de hu tr"},
        {"ő", "hu"}, {"ű", "hu"}, {"ç", "fr pt tr"}, {"ã", "pt"}, {"õ", "pt"}, {"ğ", "tr"}, {"ş", "tr"}, {"ı", "tr"},
        {"â", "fr pt tr"}, {"ê", "fr pt"}, {"î", "fr"}, {"û", "fr"}, {"ë", "fr"}, {"ï", "fr"}, {"è", "fr it"}, {"ù", "fr it"},
        {"à", "fr it pt"}, {"ì", "it"}, {"ò", "it"}, {"ô", "fr pt"}, {"á", "es hu pt cs"}, {"í", "es hu pt cs"}, {"ó", "es hu pt it pl cs"},
        {"ú", "es hu pt cs"}, {"é", "es fr it hu pt cs"},
        // P6 item 13: Polish and Czech have no letter in common beyond ó, so these never confuse the two.
        {"ą", "pl"}, {"ę", "pl"}, {"ł", "pl"}, {"ń", "pl"}, {"ś", "pl"}, {"ź", "pl"}, {"ż", "pl"}, {"ć", "pl"},
        {"ě", "cs"}, {"ř", "cs"}, {"ů", "cs"}, {"č", "cs"}, {"ď", "cs"}, {"ň", "cs"}, {"š", "cs"}, {"ť", "cs"}, {"ž", "cs"}, {"ý", "cs"},
        // Latin macrons (owner, 28 Nov 2026); classical texts often omit them, so packs carry the rest.
        {"ā", "la"}, {"ē", "la"}, {"ī", "la"}, {"ō", "la"}, {"ū", "la"}, {"ȳ", "la"}
    };
    /** P6 item 13: letter pairs typical of one language when typed without diacritics. */
    private static final String[][] PAIRS = {
        {"ij", "nl"}, {"aa", "nl"}, {"uu", "nl"}, {"oe", "nl"},
        {"rz", "pl"}, {"cz", "pl"}, {"sz", "pl hu"}, {"dz", "pl hu"},
        {"ou", "cs fr en"}, {"ch", "cs pl de fr"}
    };
    /** Any Cyrillic letter: Russian is the only Cyrillic-script language AMK offers. */
    /** Any Greek letter: Greek is the only Greek-script language AMK offers. */
    static boolean arabic(String word) {
        for (int i = 0; i < word.length(); i++) if (Character.UnicodeScript.of(word.charAt(i)) == Character.UnicodeScript.ARABIC) return true;
        return false;
    }
    /** Any Thai letter: Thai is the only Thai-script language AMK offers. */
    static boolean thai(String word) {
        for (int i = 0; i < word.length(); i++) if (Character.UnicodeScript.of(word.charAt(i)) == Character.UnicodeScript.THAI) return true;
        return false;
    }
    static boolean greek(String word) {
        for (int i = 0; i < word.length(); i++) if (Character.UnicodeScript.of(word.charAt(i)) == Character.UnicodeScript.GREEK) return true;
        return false;
    }
    static boolean cyrillic(String word) {
        for (int i = 0; i < word.length(); i++) if (Character.UnicodeBlock.of(word.charAt(i)) == Character.UnicodeBlock.CYRILLIC) return true;
        return false;
    }

    private LanguageDetector() {}

    /** The detected language, or null when the evidence is too weak or too close to call. */
    public static String detect(String before, Collection<String> enabled, Ranks ranks) {
        Map<String, Double> scores = scores(before, enabled, ranks);
        String best = null; double top = 0, second = 0;
        for (Map.Entry<String, Double> entry : scores.entrySet()) {
            double value = entry.getValue();
            if (value > top) { second = top; top = value; best = entry.getKey(); }
            else if (value > second) second = value;
        }
        return best != null && top >= MINIMUM && top - second >= MARGIN ? best : null;
    }

    /**
     * A whole phrase as detector input: its closing sentence end ("。", "!") is dropped so the last sentence
     * isn't empty, and a space completes the last word.
     */
    public static String phrase(String text) {
        return (text == null ? "" : text.replaceAll("[\\s.!?。！？।॥…\"'”’)）]+$", "")) + " ";
    }

    /** Completed words of the current sentence, most recent last, at most {@link #WINDOW}. */
    static List<String> recentWords(String before) {
        String text = before;
        int end = text.length();
        // Ignore the word still being typed: it is a prefix, not evidence.
        String typing = LanguageEngine.prefix(text);
        text = text.substring(0, end - typing.length());
        int start = Math.max(Math.max(text.lastIndexOf('.'), text.lastIndexOf('!')), Math.max(text.lastIndexOf('?'), text.lastIndexOf('\n')));
        // Chinese and Japanese sentence ends.
        start = Math.max(start, Math.max(text.lastIndexOf('。'), Math.max(text.lastIndexOf('！'), text.lastIndexOf('？'))));
        // Devanagari: the danda and double danda end sentences.
        start = Math.max(start, Math.max(text.lastIndexOf('।'), text.lastIndexOf('॥')));
        String sentence = text.substring(start + 1);
        List<String> words = new ArrayList<>();
        for (String word : sentence.split("[^\\p{L}\\p{M}’'¿¡-]+")) if (!word.isEmpty()) words.add(word);
        return words.size() > WINDOW ? words.subList(words.size() - WINDOW, words.size()) : words;
    }

    /** Russian or Ukrainian by script (owner, 15 Dec 2026): the only one on, or the one whose own letters the word has
     *  (і ї є ґ Ukrainian; ы э ъ ё Russian); null when both are on and the letters are shared (the packs decide). */
    /** Arabic or Urdu by script (owner, 15 Dec 2026): the only one on, or the one whose own letters the word has
     *  (ٹ ڈ ڑ ں ھ ے ک ی گ پ چ ژ ۂ ۃ Urdu; ة ك ي ى أ إ Arabic); null when both are on and the letters are shared. */
    static String arabicLanguage(String word, Collection<String> enabled) {
        boolean ar = enabled.contains("ar"), ur = enabled.contains("ur");
        if (!ar && !ur) return null;
        if (ar != ur) return ar ? "ar" : "ur";
        for (char c : word.toCharArray()) { if ("ٹڈڑںھےکیگپچژۂۃ".indexOf(c) >= 0) return "ur"; if ("ةكيىأإ".indexOf(c) >= 0) return "ar"; }
        return null;
    }
    static String cyrillicLanguage(String word, Collection<String> enabled) {
        boolean ru = enabled.contains("ru"), uk = enabled.contains("uk");
        if (!ru && !uk) return null;
        if (ru != uk) return ru ? "ru" : "uk";
        for (char c : word.toLowerCase(Locale.ROOT).toCharArray()) { if ("іїєґ".indexOf(c) >= 0) return "uk"; if ("ыэъё".indexOf(c) >= 0) return "ru"; }
        return null;
    }
    static Map<String, Double> scores(String before, Collection<String> enabled, Ranks ranks) {
        Map<String, Double> scores = new LinkedHashMap<>();
        for (String code : enabled) scores.put(code, 0.0);
        if (enabled.size() < 2) return scores;
        List<String> words = recentWords(before);
        for (int i = 0; i < words.size(); i++) {
            double recency = Math.pow(0.85, words.size() - 1 - i);
            String word = words.get(i), folded = LanguageEngine.fold(word.replaceAll("[¿¡]", ""));
            Map<String, Double> evidence = new HashMap<>();
            for (String code : enabled) {
                int rank = folded.isEmpty() ? -1 : ranks.rank(code, folded);
                if (rank >= 0 && rank < KNOWN_RANK) evidence.put(code, rank < 1000 ? 1.0 : rank < 10000 ? 0.7 : 0.4);
            }
            // A Cyrillic word is Russian evidence whatever the packs say (script detection).
            if (cyrillic(word)) { String code = cyrillicLanguage(word, enabled); if (code != null) { evidence.clear(); evidence.put(code, 1.0); } else evidence.keySet().retainAll(Arrays.asList("ru", "uk")); }
            if (enabled.contains("el") && greek(word)) { evidence.clear(); evidence.put("el", 1.0); }
            if (arabic(word)) { String code = arabicLanguage(word, enabled); if (code != null) { evidence.clear(); evidence.put(code, 1.0); } else evidence.keySet().retainAll(Arrays.asList("ar", "ur")); }
            if (enabled.contains("th") && thai(word)) { evidence.clear(); evidence.put("th", 1.0); }
            if (enabled.contains("bn") && word.codePoints().anyMatch(Bengali::bengali)) { evidence.clear(); evidence.put("bn", 1.0); }
            if (enabled.contains("ko") && word.codePoints().anyMatch(HangulInput::hangul)) { evidence.clear(); evidence.put("ko", 1.0); }
            // A Devanagari word is Hindi or Sanskrit evidence (owner, 1 Dec 2026).
            if (Devanagari.hasDevanagari(word)) { String indic = Devanagari.language(word, enabled, ranks); if (indic != null) { evidence.clear(); evidence.put(indic, 1.0); } }
            // Hanzi have no spaces, so a whole Chinese sentence arrives as one "word" (owner, 1 Dec 2026).
            if (HanText.hasHan(word)) { String han = HanText.language(word, enabled, ranks); evidence.clear(); if (han != null) evidence.put(han, 1.0); }
            share(scores, evidence, recency);
            String lower = word.toLowerCase(Locale.ROOT);
            for (String[] pair : PAIRS) if (lower.contains(pair[0])) {
                Map<String, Double> marks = new HashMap<>();
                for (String code : pair[1].split(" ")) if (enabled.contains(code)) marks.put(code, 0.3);
                share(scores, marks, recency);
            }
            for (String[] letter : LETTERS) if (lower.contains(letter[0])) {
                Map<String, Double> marks = new HashMap<>();
                for (String code : letter[1].split(" ")) if (enabled.contains(code)) marks.put(code, 0.6);
                share(scores, marks, recency);
            }
        }
        return scores;
    }

    // Split a word's evidence between the languages that share it.
    private static void share(Map<String, Double> scores, Map<String, Double> evidence, double weight) {
        for (Map.Entry<String, Double> entry : evidence.entrySet())
            scores.merge(entry.getKey(), entry.getValue() * weight / evidence.size(), Double::sum);
    }
}
