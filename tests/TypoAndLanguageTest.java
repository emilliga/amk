package com.emili.adaptivekeyboard;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.GZIPInputStream;

/**
 * P6 items 2 and 3: typo corrections, missing-space splits and language detection,
 * against real word ranks (tests/fixtures/common-words.tsv.gz, ranks below 5,000).
 * Args: <fixture> [optional larger fixture with ranks below 20,000, for the latency check]
 */
public final class TypoAndLanguageTest {
    static int checks;
    static void check(boolean value, String message) { checks++; if (!value) throw new AssertionError(message); }

    static Map<String, TypoSuggestions.WordList> load(String path) throws IOException {
        Map<String, List<String[]>> rows = new LinkedHashMap<>();
        try (BufferedReader in = new BufferedReader(new InputStreamReader(new GZIPInputStream(new FileInputStream(path)), StandardCharsets.UTF_8))) {
            for (String line; (line = in.readLine()) != null; ) {
                String[] f = line.split("\t");
                rows.computeIfAbsent(f[0], k -> new ArrayList<>()).add(new String[]{f[1], f[2], f[3]});
            }
        }
        Map<String, TypoSuggestions.WordList> lists = new LinkedHashMap<>();
        for (Map.Entry<String, List<String[]>> e : rows.entrySet()) lists.put(e.getKey(), new TypoSuggestions.WordList(e.getKey(), e.getValue()));
        return lists;
    }

    static Map<String, TypoSuggestions.WordList> loadPlain(String path) throws IOException {
        Map<String, List<String[]>> rows = new LinkedHashMap<>();
        for (String line : java.nio.file.Files.readAllLines(new File(path).toPath(), StandardCharsets.UTF_8)) {
            if (line.isEmpty()) continue;
            String[] f = line.split("\t");
            rows.computeIfAbsent(f[0], k -> new ArrayList<>()).add(new String[]{f[1], f[2], f[3]});
        }
        Map<String, TypoSuggestions.WordList> lists = new LinkedHashMap<>();
        for (Map.Entry<String, List<String[]>> e : rows.entrySet()) lists.put(e.getKey(), new TypoSuggestions.WordList(e.getKey(), e.getValue()));
        return lists;
    }

    static List<TypoSuggestions.WordList> pick(Map<String, TypoSuggestions.WordList> all, String... codes) {
        List<TypoSuggestions.WordList> out = new ArrayList<>(); for (String c : codes) out.add(all.get(c)); return out;
    }

    static String top(String token, Map<String, TypoSuggestions.WordList> all, String detected, String... codes) {
        List<TypoSuggestions.Correction> found = TypoSuggestions.corrections(token, pick(all, codes), detected, "QWERTY", 3);
        return found.isEmpty() ? "" : found.get(0).word;
    }

    static String detect(String text, Map<String, TypoSuggestions.WordList> all, String... codes) {
        return LanguageDetector.detect(text, Arrays.asList(codes), (language, folded) -> { TypoSuggestions.WordList l = all.get(language); return l == null ? -1 : l.rank(folded); });
    }

    static final String[] PACKED = {"es", "en", "de", "fr", "it", "hu", "pt", "tr"};
    public static void main(String[] args) throws IOException {
        Map<String, TypoSuggestions.WordList> all = load(args[0]);
        // The fixture holds the eight packed languages; ru, pl, nl and cs are covered by NewLanguagesTest until their packs exist.
        check(all.keySet().containsAll(Arrays.asList(PACKED)), "fixture covers all eight packed languages");

        // Item 2: typo corrections, closest real word first.
        check(top("ths", all, "en", "en", "es").equals("the"), "ths -> the: " + TypoSuggestions.corrections("ths", pick(all, "en", "es"), "en", "QWERTY", 3));
        check(top("hte", all, "en", "en").equals("the"), "swapped letters: hte -> the");
        check(top("teh", all, "en", "en").equals("the"), "swapped letters: teh -> the");
        check(top("recieve", all, "en", "en").equals("receive"), "recieve -> receive");
        check(top("helllo", all, "en", "en").equals("hello"), "doubled letter: helllo -> hello");
        check(top("graicas", all, "es", "es", "en").equals("gracias"), "Spanish: graicas -> gracias");
        check(top("dnake", all, "de", "de", "en").equals("danke"), "German: dnake -> danke");
        check(top("merco", all, "fr", "fr").equals("merci"), "French neighbour key: merco -> merci");
        check(top("koszonon", all, "hu", "hu").equals("köszönöm"), "Hungarian, accents folded: koszonon -> köszönöm");
        check(top("tesekkurlr", all, "tr", "tr").equals("teşekkürler"), "Turkish missing letter, accents restored");
        check(TypoSuggestions.corrections("qzxv", pick(all, "en"), "en", "QWERTY", 3).isEmpty(), "nonsense gets no correction");
        check(TypoSuggestions.corrections("ths", pick(all, "en"), "en", "QWERTY", 3).size() <= 3, "at most three corrections");
        // Detected language first: the same typo can mean different words.
        check(TypoSuggestions.corrections("cass", pick(all, "es", "en"), "es", "QWERTY", 3).get(0).language.equals("es"), "detected language ranks first");
        // Keyboard awareness: a neighbouring key costs less than a distant one.
        Map<Character, Set<Character>> qwerty = TypoSuggestions.neighbours("QWERTY");
        check(qwerty.get('s').contains('a') && qwerty.get('s').contains('d') && qwerty.get('s').contains('w') && !qwerty.get('s').contains('p'), "QWERTY neighbours");
        check(qwerty.get('z').contains('a') && qwerty.get('z').contains('x'), "bottom row neighbours");
        check(TypoSuggestions.neighbours("QWERTZ").get('t').contains('z'), "QWERTZ neighbours");
        check(TypoSuggestions.distance("thw", "the", qwerty, 5) < TypoSuggestions.distance("thp", "the", qwerty, 5), "neighbour substitution is cheaper");

        // Item 2: missing spaces.
        TypoSuggestions.Correction split = TypoSuggestions.split("theexample", pick(all, "en"), "en");
        check(split != null && split.word.equals("the example"), "theexample -> the example: " + split);
        split = TypoSuggestions.split("thankyou", pick(all, "en", "es"), "en");
        check(split != null && split.word.equals("thank you"), "thankyou -> thank you: " + split);
        split = TypoSuggestions.split("buenosdias", pick(all, "es", "en"), "es");
        check(split != null && split.word.equals("buenos días"), "Spanish split restores accents: " + split);
        split = TypoSuggestions.split("Iloveyou", pick(all, "en"), null);
        check(split != null && split.word.equals("I love you"), "three-word split keeps the capital: " + split);
        check(TypoSuggestions.split("qzxvqzxv", pick(all, "en"), "en") == null, "no split without real words");

        // Trigger: no corrections for real words, partial words, names, acronyms or personal words.
        check(!TypoSuggestions.needsHelp("hel", false, -1, true, false), "a partly typed word with completions is left alone");
        check(!TypoSuggestions.needsHelp("thus", false, 3345, false, false), "a known word is never corrected");
        check(!TypoSuggestions.needsHelp("Maria", false, -1, false, false), "a capitalised name mid-sentence is never corrected");
        check(!TypoSuggestions.needsHelp("NASA", true, -1, false, false), "an acronym is never corrected");
        check(!TypoSuggestions.needsHelp("Zsofi", false, -1, false, true), "a personal word is never corrected");
        check(!TypoSuggestions.needsHelp("ok", false, -1, false, false), "two-letter tokens are left alone");
        check(TypoSuggestions.needsHelp("ths", false, 66955, false, false), "a junk-rank token gets help");
        check(TypoSuggestions.needsHelp("Teh", true, 56769, false, false), "a capital at sentence start is still eligible");
        // Rare listed words (ranks 20,000-50,000 in the v2 packs): only clear misspellings get a fix.
        check(!TypoSuggestions.needsHelp("goverment", false, 45501, false, false) && TypoSuggestions.rareWord("goverment", false, 45501, false, false), "goverment is rare, not unknown");
        check(TypoSuggestions.rareCorrections("goverment", pick(all, "en"), "en", "QWERTY", 45501, 2).get(0).word.equals("government"), "goverment -> government (missing letter)");
        check(TypoSuggestions.rareCorrections("begining", pick(all, "en"), "en", "QWERTY", 43767, 2).get(0).word.equals("beginning"), "begining -> beginning");
        check(TypoSuggestions.rareCorrections("appartment", pick(all, "en"), "en", "QWERTY", 37252, 2).get(0).word.equals("apartment"), "appartment -> apartment");
        check(TypoSuggestions.rareCorrections("comming", pick(all, "en"), "en", "QWERTY", 37785, 2).get(0).word.equals("coming"), "comming -> coming");
        // Known limit: a non-neighbour letter swap in a rare word is not offered (seperate, occured).
        check(TypoSuggestions.rareCorrections("seperate", pick(all, "en"), "en", "QWERTY", 48841, 2).isEmpty(), "seperate: documented miss");
        check(TypoSuggestions.rareCorrections("untill", pick(all, "en"), "en", "QWERTY", 30918, 2).get(0).word.equals("until"), "untill -> until (doubled letter)");
        check(TypoSuggestions.rareCorrections("serendipity", pick(all, "en"), "en", "QWERTY", 39147, 2).isEmpty(), "a genuine rare word gets nothing");
        check(TypoSuggestions.rareCorrections("aardvark", pick(all, "en"), "en", "QWERTY", 40768, 2).isEmpty(), "aardvark gets nothing");
        check(!TypoSuggestions.rareWord("aback", false, 25000, false, false), "short rare words are left alone");
        check(!TypoSuggestions.rareWord("tortilla", false, 12000, false, false), "common words are never rare");

        // Item 3: language detection over all eight languages.
        String[] eight = PACKED;
        check("en".equals(detect("I would like to go home ", all, eight)), "English sentence");
        check("es".equals(detect("Hola, ¿cómo estás hoy? Quiero ir a la ", all, eight)), "Spanish sentence");
        check("de".equals(detect("Ich möchte heute nach Hause ", all, eight)), "German sentence");
        check("fr".equals(detect("Je voudrais aller à la maison ", all, eight)), "French sentence");
        check("it".equals(detect("Vorrei andare a casa oggi ", all, eight)), "Italian sentence");
        check("hu".equals(detect("Szeretnék ma haza menni ", all, eight)), "Hungarian sentence");
        check("pt".equals(detect("Eu gostaria de ir para casa ", all, eight)), "Portuguese sentence");
        check("tr".equals(detect("Bugün eve gitmek istiyorum ", all, eight)), "Turkish sentence");
        // Stickiness: one shared word does not flip the sentence.
        check("en".equals(detect("I think I will fall ", all, "en", "de")), "English 'fall' stays English");
        check("de".equals(detect("Ich glaube die Katze ", all, "en", "de")), "German 'die' stays German");
        check("de".equals(detect("Im Herbst ist der Fall ", all, "en", "de")), "17 Nov casing case: Fall in a German sentence");
        check("es".equals(detect("Voy a la playa con ", all, "es", "it")), "Spanish 'con' stays Spanish");
        check(detect("con ", all, "es", "it") == null, "one shared word alone is too close to call");
        // A new sentence starts fresh.
        check("es".equals(detect("I am done. Hola amigo, gracias por ", all, "en", "es")), "a new sentence starts fresh");
        check(detect("", all, eight) == null, "no evidence, no language");
        check(detect("hello ", all, "en") == null, "a single enabled language needs no detection");
        // The word being typed is not evidence.
        check(LanguageDetector.recentWords("I would like to sp").equals(Arrays.asList("I", "would", "like", "to")), "the word being typed is ignored");

        // Ranking: the detected language's completions come first.
        List<LanguageEngine.Suggestion> pool = new ArrayList<>();
        pool.add(new LanguageEngine.Suggestion("casa", "es", SuggestionRanking.score("casa", "cas", 91, 0, false)));
        pool.add(new LanguageEngine.Suggestion("case", "en", SuggestionRanking.score("case", "cas", 400, 0, true)));
        pool.add(new LanguageEngine.Suggestion("cash", "en", SuggestionRanking.score("cash", "cas", 1500, 0, true)));
        List<LanguageEngine.Suggestion> ranked = SuggestionRanking.matching(pool, "cas", 3);
        check(ranked.get(0).word.equals("case") && ranked.get(1).word.equals("cash") && ranked.get(2).word.equals("casa"), "detected-language (English) completions rank first, Spanish after");
        pool.clear();
        pool.add(new LanguageEngine.Suggestion("casa", "es", SuggestionRanking.score("casa", "cas", 91, 0, false)));
        pool.add(new LanguageEngine.Suggestion("case", "en", SuggestionRanking.score("case", "cas", 400, 0, false)));
        check(SuggestionRanking.matching(pool, "cas", 3).get(0).word.equals("casa"), "with no detected language, frequency decides as before");

        // Owner, 9 Dec 2026: typing Hungarian, "ra" in three languages and three cases came before "rá".
        // Real v9 ranks: hu rá 84, hu ra 3956, en ra 7077, es ra 7410, en Ra 265318, en RA 351537. Mirrors iOS testAccentedWordOfTypingLanguageLeads.
        pool.clear();
        pool.add(SuggestionRanking.ranked(3956, new LanguageEngine.Suggestion("ra", "hu", SuggestionRanking.score("ra", "ra", 3956, 0, true))));
        pool.add(SuggestionRanking.ranked(7077, new LanguageEngine.Suggestion("ra", "en", SuggestionRanking.score("ra", "ra", 7077, 0, false))));
        pool.add(SuggestionRanking.ranked(7410, new LanguageEngine.Suggestion("ra", "es", SuggestionRanking.score("ra", "ra", 7410, 0, false))));
        pool.add(SuggestionRanking.ranked(265318, new LanguageEngine.Suggestion("Ra", "en", SuggestionRanking.score("Ra", "ra", 265318, 0, false))));
        pool.add(SuggestionRanking.ranked(351537, new LanguageEngine.Suggestion("RA", "en", SuggestionRanking.score("RA", "ra", 351537, 0, false))));
        pool.add(SuggestionRanking.ranked(84, new LanguageEngine.Suggestion("rá", "hu", SuggestionRanking.score("rá", "ra", 84, 0, true))));
        ranked = SuggestionRanking.matching(pool, "ra", 3);
        check(ranked.get(0).word.equals("rá"), "the typing language's accented word leads: " + ranked.get(0).word);
        for (LanguageEngine.Suggestion item : ranked) check(!item.word.equals("Ra") && !item.word.equals("RA"), "rare case-only forms take no slot: " + item.word);
        // Owner, 11 Dec 2026, typing Hungarian "jaro": "Jaro" (en) came first, then "jarod", then French. Real v9 ranks:
        // hu járok 2083, járó 5822, járőr 8075; en jaro 83871, Jaro 917292; es jaro 209514. Mirrors iOS testTypingLanguageBeforeRareForeignWords.
        pool.clear();
        pool.add(SuggestionRanking.ranked(83871, new LanguageEngine.Suggestion("Jaro", "en", SuggestionRanking.score("jaro", "jaro", 83871, 0, false))));
        pool.add(SuggestionRanking.ranked(917292, new LanguageEngine.Suggestion("Jaro", "en", SuggestionRanking.score("Jaro", "jaro", 917292, 0, false))));
        pool.add(SuggestionRanking.ranked(209514, new LanguageEngine.Suggestion("jaro", "es", SuggestionRanking.score("jaro", "jaro", 209514, 0, false))));
        pool.add(SuggestionRanking.ranked(2083, new LanguageEngine.Suggestion("járok", "hu", SuggestionRanking.score("járok", "jaro", 2083, 0, true))));
        pool.add(SuggestionRanking.ranked(5822, new LanguageEngine.Suggestion("járó", "hu", SuggestionRanking.score("járó", "jaro", 5822, 0, true))));
        pool.add(SuggestionRanking.ranked(8075, new LanguageEngine.Suggestion("járőr", "hu", SuggestionRanking.score("járőr", "jaro", 8075, 0, true))));
        ranked = SuggestionRanking.matching(pool, "jaro", 3);
        check(ranked.get(0).word.equals("járó"), "the typing language's word leads: " + ranked.get(0).word);
        for (LanguageEngine.Suggestion item : ranked) check(item.language.equals("hu"), "rare foreign spellings take no slot before Hungarian words: " + item.word + " " + item.language);
        // Both forms are real words: the more frequent one leads (es v9 ranks: que 2, qué 13; el 6, él 52).
        pool.clear();
        pool.add(SuggestionRanking.ranked(2, new LanguageEngine.Suggestion("que", "es", SuggestionRanking.score("que", "que", 2, 0, true))));
        pool.add(SuggestionRanking.ranked(13, new LanguageEngine.Suggestion("qué", "es", SuggestionRanking.score("qué", "que", 13, 0, true))));
        check(SuggestionRanking.matching(pool, "que", 3).get(0).word.equals("que"), "que stays before qué");
        pool.clear();
        pool.add(SuggestionRanking.ranked(52, new LanguageEngine.Suggestion("él", "es", SuggestionRanking.score("él", "el", 52, 0, true))));
        pool.add(SuggestionRanking.ranked(6, new LanguageEngine.Suggestion("el", "es", SuggestionRanking.score("el", "el", 6, 0, true))));
        check(SuggestionRanking.matching(pool, "el", 3).get(0).word.equals("el"), "el stays before él");

        // Corrections lead the strip, a split included, ahead of weak completions.
        pool.clear();
        LanguageEngine.Suggestion fix = new LanguageEngine.Suggestion("the", "en", SuggestionRanking.correctionScore(0.65)); fix.correction = true;
        LanguageEngine.Suggestion apart = new LanguageEngine.Suggestion("the example", "en", SuggestionRanking.correctionScore(0.9)); apart.correction = true;
        pool.add(new LanguageEngine.Suggestion("thsomething", "en", SuggestionRanking.score("thsomething", "ths", 90000, 0, true)));
        pool.add(apart); pool.add(fix);
        ranked = SuggestionRanking.matching(pool, "ths", 3);
        check(ranked.get(0).word.equals("the") && ranked.get(1).word.equals("the example") && ranked.get(0).correction, "corrections lead, split before completions: " + ranked.get(0).word + ", " + ranked.get(1).word);

        // Parity with ios/Tests/AMKCoreTests.testTypoAndLanguageParity: same rows, same answers.
        Map<String, TypoSuggestions.WordList> mini = loadPlain(new File(new File(args[0]).getParentFile(), "mini-lexicon.tsv").getPath());
        check(top("ths", mini, "en", "en").equals("the"), "parity: ths -> the");
        check(top("hte", mini, "en", "en").equals("the"), "parity: hte -> the");
        check(top("helllo", mini, "en", "en").equals("hello"), "parity: helllo -> hello");
        check(top("graicas", mini, "es", "es", "en").equals("gracias"), "parity: graicas -> gracias");
        check(TypoSuggestions.corrections("cass", pick(mini, "es", "en"), "es", "QWERTY", 3).get(0).word.equals("casa"), "parity: cass -> casa in Spanish");
        check(TypoSuggestions.corrections("cass", pick(mini, "es", "en"), "en", "QWERTY", 3).get(0).word.equals("case"), "parity: cass -> case in English");
        check(TypoSuggestions.split("theexample", pick(mini, "en"), "en").word.equals("the example"), "parity: theexample");
        check(TypoSuggestions.split("buenosdias", pick(mini, "es"), "es").word.equals("buenos días"), "parity: buenosdias");
        check(TypoSuggestions.split("Iloveyou", pick(mini, "en"), null).word.equals("I love you"), "parity: Iloveyou");
        check("en".equals(detect("I think I will fall ", mini, "en", "de")), "parity: English fall");
        check("de".equals(detect("Ich glaube die Katze ", mini, "en", "de")), "parity: German die");
        check("es".equals(detect("Voy a la playa con ", mini, "es", "en")), "parity: Spanish con");
        check(detect("die ", mini, "en", "de") == null, "parity: one shared word is too close to call");
        check(TypoSuggestions.rareCorrections("goverment", pick(mini, "en"), "en", "QWERTY", 45501, 2).get(0).word.equals("government"), "parity: goverment");
        check(TypoSuggestions.rareCorrections("comming", pick(mini, "en"), "en", "QWERTY", 37785, 2).get(0).word.equals("coming"), "parity: comming");

        // Latency: corrections and splits for an unknown word, three 20k-word languages.
        if (args.length > 1) {
            Map<String, TypoSuggestions.WordList> large = load(args[1]);
            List<TypoSuggestions.WordList> three = pick(large, "en", "es", "de");
            String[] tokens = {"ths", "recieve", "theexample", "graicas", "dnake", "wierd", "becuase", "tommorow", "goverment", "thankyou"};
            for (String t : tokens) { TypoSuggestions.corrections(t, three, "en", "QWERTY", 3); TypoSuggestions.split(t, three, "en"); }
            long start = System.nanoTime(); int runs = 0;
            for (int r = 0; r < 20; r++) for (String t : tokens) { TypoSuggestions.corrections(t, three, "en", "QWERTY", 3); TypoSuggestions.split(t, three, "en"); runs++; }
            double ms = (System.nanoTime() - start) / 1e6 / runs;
            System.out.printf(Locale.ROOT, "Latency: %.2f ms per unknown word (3 languages x %d words, desktop JVM)%n", ms, three.get(0).size());
            check(ms < 10, "corrections stay under 10 ms on the desktop JVM: " + ms);
            check(top("goverment", large, "en", "en", "es", "de").equals("government"), "goverment -> government");
            check(top("becuase", large, "en", "en", "es", "de").equals("because"), "becuase -> because");
        }
        System.out.println(checks + " typo, split and language checks passed");
    }
}
