package com.emili.adaptivekeyboard;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;

/**
 * Spelling before fold (language-packs-v9): Android's direct lookup against docs/form-lemma-order-vectors.json, the
 * contract shared with the data build (lookup_model.form_lemmas / spelling_rows) and iOS (AMKCoreTests). It reads
 * that file itself, builds the inflections and direct_translations tables it lists, and runs every case through
 * DirectTranslations as DictionaryStore does. Args: <path to docs/form-lemma-order-vectors.json>
 */
public final class FormLemmaOrderTest {
    static int checks;
    static void check(boolean value, String message) { checks++; if (!value) throw new AssertionError(message); }

    /** The objects of one top-level array, as field maps (the vectors file keeps one flat object per line). */
    static List<Map<String, String>> section(String json, String name) {
        int start = json.indexOf("\"" + name + "\"");
        if (start < 0) throw new AssertionError("no " + name + " in the vectors file");
        int open = json.indexOf('[', start), depth = 0, end = open;
        for (int i = open; i < json.length(); i++) { char c = json.charAt(i); if (c == '[') depth++; else if (c == ']' && --depth == 0) { end = i; break; } }
        List<Map<String, String>> out = new ArrayList<>();
        Matcher object = Pattern.compile("\\{([^{}]*)\\}").matcher(json.substring(open, end));
        Pattern field = Pattern.compile("\"(\\w+)\"\\s*:\\s*(\"(?:[^\"\\\\]|\\\\.)*\"|\\[[^\\]]*\\]|-?\\d+)");
        while (object.find()) {
            Map<String, String> fields = new LinkedHashMap<>(); Matcher f = field.matcher(object.group(1));
            while (f.find()) fields.put(f.group(1), f.group(2));
            out.add(fields);
        }
        return out;
    }
    static String text(String value) { return value.startsWith("\"") ? value.substring(1, value.length() - 1) : value; }
    static List<String> list(String value) {
        List<String> out = new ArrayList<>(); Matcher m = Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(value);
        while (m.find()) out.add(m.group(1));
        return out;
    }

    public static void main(String[] args) throws Exception {
        String json = new String(Files.readAllBytes(Paths.get(args[0])), StandardCharsets.UTF_8);
        check(json.contains("Spelling before fold"), "the shared contract file");
        List<Map<String, String>> inflections = section(json, "inflections"), direct = section(json, "direct_translations");
        DirectTranslations.Rows rows = new DirectTranslations.Rows() {
            public boolean hasDirect(String language) { for (Map<String, String> r : direct) if (text(r.get("src_lang")).equals(language)) return true; return false; }
            public List<DirectTranslations.Edge> edges(String language, String folded, String word, Collection<String> targets) {
                List<DirectTranslations.Edge> out = new ArrayList<>();
                for (Map<String, String> r : direct)
                    if (text(r.get("src_lang")).equals(language) && text(r.get("src_folded")).equals(folded) && targets.contains(text(r.get("tgt_lang"))))
                        out.add(new DirectTranslations.Edge(text(r.get("src_word")), text(r.get("tgt_lang")), text(r.get("tgt_word")), "", "", "", Integer.parseInt(r.get("rank"))));
                // ORDER BY (src_word=?) DESC, rank, tgt_lang, as DictionaryStore's query.
                out.sort(Comparator.comparingInt((DirectTranslations.Edge e) -> e.sourceWord.equals(word) ? 0 : 1).thenComparingInt(e -> e.rank));
                return out;
            }
            public boolean source(String language, String folded, String word) {
                for (Map<String, String> r : direct) if (text(r.get("src_lang")).equals(language) && text(r.get("src_folded")).equals(folded) && text(r.get("src_word")).equalsIgnoreCase(word)) return true;
                return false;
            }
            public List<DirectTranslations.Form> forms(String language, String folded, String typed) {
                List<DirectTranslations.Form> out = new ArrayList<>();
                for (Map<String, String> r : inflections) if (text(r.get("language")).equals(language) && text(r.get("folded")).equals(folded))
                    out.add(new DirectTranslations.Form(text(r.get("word")), text(r.get("lemma")), "", "", text(r.get("pos"))));
                return out;
            }
        };
        // Contract (1): a form's lemmas.
        int cases = 0;
        for (Map<String, String> c : section(json, "cases")) {
            String language = text(c.get("language")), typed = text(c.get("typed"));
            List<String> lemmas = DirectTranslations.formLemmas(rows.forms(language, LanguageEngine.fold(typed), typed), typed);
            check(lemmas.equals(list(c.get("lemmas"))), language + " " + typed + ": lemmas " + lemmas + ", expected " + list(c.get("lemmas")));
            cases++;
        }
        // Contract (2) and the lookup: the direct words for one target, as the translation chip gets them.
        int directCases = 0;
        for (Map<String, String> c : section(json, "direct_cases")) {
            String language = text(c.get("language")), typed = text(c.get("typed")), target = text(c.get("target"));
            List<DirectTranslations.Group> groups = DirectTranslations.lookup(rows, typed, language, Arrays.asList(language, target));
            List<String> words = groups.isEmpty() ? Collections.emptyList() : groups.get(0).ranked.getOrDefault(target, Collections.emptyList());
            check(words.equals(list(c.get("targets"))), language + " " + typed + " → " + target + ": " + words + ", expected " + list(c.get("targets")));
            directCases++;
        }
        // With every target asked at once (as the strip does), utalunk still never borrows utál's Spanish odiar.
        List<DirectTranslations.Group> all = DirectTranslations.lookup(rows, "utalunk", "hu", Arrays.asList("hu", "en", "es", "de"));
        check(!all.isEmpty() && all.get(0).ranked.get("en").equals(Collections.singletonList("refer")) && !all.get(0).ranked.containsKey("es"), "utalunk with every target: en refer, no es");
        check(cases >= 7 && directCases >= 7, "read " + cases + " lemma cases and " + directCases + " direct cases");
        System.out.println("FormLemmaOrderTest: " + checks + " checks passed (" + cases + " lemma cases, " + directCases + " direct cases from the shared vectors)");
    }
}
