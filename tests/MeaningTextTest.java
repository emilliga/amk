package com.emili.adaptivekeyboard;

import java.util.*;

/**
 * P6 item 9: the meanings panel shows definitions in the phone's language, not translations.
 * The "loco" rows are copied from the v2 Spanish pack's direct_translations (25 Nov 2026), and the
 * English sense labels from its senses table.
 */
public final class MeaningTextTest {
    static int checks;
    static void check(boolean value, String message) { checks++; if (!value) throw new AssertionError(message); }

    // src_word, tgt_lang, tgt_word, sense_id, sense_label, pos, rank
    static final String[][] LOCO = {
        {"loco","de","verrückt","db75a9b80eb0","geistig verwirrt","adj","0"},
        {"loco","de","wahnsinnig","da6dcc69810b","verrückt, irre, wahnsinnig","adj","1"},
        {"loco","de","toll","da792e8ed175","teilweise veraltet, teilweise regional: einfälti","adj","2"},
        {"loco","en","crazy","d115b37b9893","loco","adj","0"},
        {"loco","en","mad","d115b37b9893","loco","adj","1"},
        {"loco","en","insane","d115b37b9893","loco","adj","2"},
        {"loco","fr","fou","d115b37b9893","loco","adj","0"},
        {"loco","fr","cinglé","d1118912028a","fou","adj","1"},
        {"loco","fr","dingue","dfec3aeb386c","dingue","adj","2"},
        {"loco","it","pazzo","d29339096138","pazzo","adj","0"},
        {"loco","it","folle","d06d71156bb7","folle","adj","1"},
        {"loco","it","matto","d115b37b9893","loco","adj","2"},
        {"loco","pt","doido","d115b37b9893","loco","adj","0"},
        {"loco","pt","louco","d115b37b9893","loco","adj","1"},
        {"loco","pt","maluco","d78056cb7c93","maluco","adj","2"},
        {"loco","tr","çılgın","d8775dd530d0","çılgın.","adj","0"},
    };
    /** English sense labels for "loco" (senses.label), as the sense path builds them. */
    static final String[] SENSES = {"mad, crazy", "crazy", "an insane man", "slang: insane person", "mad, crazy, silly", "edible univalve mollusc"};

    public static void main(String[] args) {
        List<DirectTranslations.Edge> edges = new ArrayList<>();
        for (String[] r : LOCO) edges.add(new DirectTranslations.Edge(r[0], r[1], r[2], r[3], r[4], r[5], Integer.parseInt(r[6])));
        List<DirectTranslations.Group> groups = DirectTranslations.group(edges, null);
        check(groups.size() == 10, "ten direct groups: " + groups.size());
        // The bug: the first label of each direct group is a word, not a definition.
        List<String> oldTitles = new ArrayList<>();
        for (DirectTranslations.Group g : groups) oldTitles.add(DirectTranslations.label(g, null, groups.size()));
        check(oldTitles.contains("loco") && oldTitles.contains("pazzo") && oldTitles.contains("dingue"), "before: titles repeat translations " + oldTitles);

        // Items as the panel builds them: direct groups by label language, then English senses.
        List<MeaningText.Item> items = new ArrayList<>();
        Set<String> words = new LinkedHashSet<>(Collections.singletonList("loco"));
        for (DirectTranslations.Group g : groups) { items.add(new MeaningText.Item(g.labels)); for (List<String> v : g.words.values()) words.addAll(v); }
        for (String sense : SENSES) items.add(new MeaningText.Item(Collections.singletonMap("en", sense)));

        // en-US phone (the owner's Pixel): English definitions only.
        MeaningText.Shown en = MeaningText.choose(items, "en", "es", words);
        check(en.language.equals("en"), "English shown");
        check(en.texts.equals(Arrays.asList("mad, crazy", "an insane man", "slang: insane person", "mad, crazy, silly", "edible univalve mollusc")), "English definitions of loco: " + en.texts);
        check(!en.texts.contains("loco") && !en.texts.contains("crazy") && !en.texts.contains("pazzo") && !en.texts.contains("fou"), "no translations among the meanings");
        check(en.items.get(0) == groups.size(), "each definition points at its meaning");

        // de phone: the German glosses from the per-pair rows.
        MeaningText.Shown de = MeaningText.choose(items, "de", "es", words);
        check(de.language.equals("de") && de.texts.size() == 3 && de.texts.get(0).equals("geistig verwirrt"), "German definitions: " + de.texts);

        // fr, it, pt, tr phones: their labels are only words, so English, and the panel says so.
        for (String device : new String[]{"fr", "it", "pt", "tr", "hu"}) {
            MeaningText.Shown shown = MeaningText.choose(items, device, "es", words);
            check(shown.language.equals("en") && shown.texts.equals(en.texts), device + " falls back to English: " + shown.texts);
        }
        // es phone, Spanish word: no Spanish definitions exist, so English.
        check(MeaningText.choose(items, "es", "es", words).language.equals("en"), "the word's language comes after English");

        // Without English either, the word's own language; with nothing, an empty panel in the phone language.
        List<MeaningText.Item> spanishOnly = Collections.singletonList(new MeaningText.Item(Collections.singletonMap("es", "que ha perdido la razón")));
        MeaningText.Shown own = MeaningText.choose(spanishOnly, "fr", "es", words);
        check(own.language.equals("es") && own.texts.equals(Collections.singletonList("que ha perdido la razón")), "own-language fallback");
        check(MeaningText.choose(Collections.emptyList(), "de", "es", words).empty() && MeaningText.choose(Collections.emptyList(), "de", "es", words).language.equals("de"), "nothing to show");

        // Rule details.
        check(!MeaningText.definition("çılgın.", Collections.singletonList("çılgın")), "trailing punctuation does not make a word a definition");
        check(!MeaningText.definition("  ", words) && !MeaningText.definition(null, words), "blank labels");
        check(MeaningText.definition("geistig verwirrt", words), "a real gloss");
        check(MeaningText.order("en", "es").equals(Arrays.asList("en", "es")) && MeaningText.order("de", "es").equals(Arrays.asList("de", "en", "es")), "language order");
        check(byId(groups, "db75a9b80eb0").labels.get("de").equals("geistig verwirrt") && byId(groups, "d115b37b9893").labels.get("en").equals("loco"), "groups keep each label's language");

        // Device check (25 Nov 2026): the first meaning of "loco" must be the direct adjective in every language,
        // led by each language's rank-0 word, with no language taken from the English pivot ("madman").
        Map<String, List<String>> madman = new LinkedHashMap<>();
        madman.put("es", Collections.singletonList("loco")); madman.put("en", Collections.singletonList("madman"));
        madman.put("fr", Collections.singletonList("fou")); madman.put("it", Collections.singletonList("pazzo")); madman.put("hu", Collections.singletonList("őrült"));
        List<String> enabled = Arrays.asList("es", "en", "de", "fr", "it", "pt", "hu");
        DirectTranslations.Group first = groups.get(0);
        check(first.id.equals("d115b37b9893"), "the best-covered direct sense comes first, not the German-only one: " + first.id);
        Set<String> via = new LinkedHashSet<>();
        Map<String, List<String>> top = DirectTranslations.fill(first, madman, enabled, "es", via);
        check(top.get("en").get(0).equals("crazy"), "en crazy, not madman: " + top.get("en"));
        check(top.get("fr").get(0).equals("fou") && top.get("it").get(0).equals("pazzo") && top.get("de").get(0).equals("verrückt") && top.get("pt").get(0).equals("doido"), "rank-0 word per language: " + top);
        check(via.equals(Collections.singleton("hu")), "only a language with no direct row anywhere is pivoted: " + via);
        Map<String, String> channels = DirectTranslations.channels(top, "es", via);
        check("direct".equals(channels.get("en")) && "direct".equals(channels.get("de")) && "via-en".equals(channels.get("hu")), "hidden channel flag per language: " + channels);
        // A German-only sense borrows the other languages' direct words, not the pivot.
        Set<String> viaDe = new LinkedHashSet<>();
        Map<String, List<String>> german = DirectTranslations.fill(byId(groups, "db75a9b80eb0"), madman, enabled, "es", viaDe);
        check(german.get("en").get(0).equals("crazy") && german.get("fr").get(0).equals("fou") && viaDe.equals(Collections.singleton("hu")), "single-language senses borrow direct words: " + german);
        // English is never marked as a pivot, even from the sense path.
        Set<String> marks = new LinkedHashSet<>();
        DirectTranslations.markFallback(madman, "es", marks);
        check(!marks.contains("en") && marks.contains("fr"), "X->EN is not a pivot: " + marks);

        // Owner, 13 Dec 2026 (Pixel, phone in Spanish): French "par" showed "SERT à INTRENDERE LE COMPLEMENT D'AGENTE" and German
        // "Paar" "ZWEI DURT EINE EINE BEZIEHUNG": labels written in the word's own language sat on English and German rows and
        // were translated as English. The real fr pack rows for "par" (direct_translations, language-packs-v9).
        MeaningText.Detector detector = (text, candidates) -> text.startsWith("Sert") || text.startsWith("Particule") ? (candidates.contains("fr") ? "fr" : null)
                : text.startsWith("Zwei") ? (candidates.contains("de") ? "de" : null) : text.startsWith("used") ? "en" : null;
        Map<String, String> par = new LinkedHashMap<>();
        par.put("de", "Sert à introduire le complément d’agent"); par.put("en", "Sert à introduire le complément d’agent"); par.put("es", "par");
        Map<String, String> filed = MeaningText.relabel(par, "fr", detector);
        check(filed.get("fr") != null && filed.get("fr").startsWith("Sert") && !filed.containsKey("en") && !filed.containsKey("de"), "the French label is filed as French: " + filed);
        check("par".equals(filed.get("es")), "a label too short to tell stays under its target");
        MeaningText.Shown parShown = MeaningText.choose(Collections.singletonList(new MeaningText.Item(filed)), "es", "fr", Arrays.asList("par", "por"));
        check(parShown.language.equals("fr") && parShown.texts.get(0).startsWith("Sert"), "shown as French (then translated from French), never as English: " + parShown.language);
        Map<String, String> paar = new LinkedHashMap<>(); paar.put("es", "Zwei durch eine Beziehung miteinander Verbundene"); paar.put("en", "used of two things");
        Map<String, String> paarFiled = MeaningText.relabel(paar, "de", detector);
        check(paarFiled.containsKey("de") && !paarFiled.containsKey("es") && paarFiled.get("en").startsWith("used"), "German label filed as German, English stays: " + paarFiled);
        Map<String, String> both = new LinkedHashMap<>(); both.put("fr", "Particule interjective"); both.put("el", "Particule interjective");
        check(MeaningText.relabel(both, "fr", detector).size() == 1, "one label per language: the first kept");
        check(MeaningText.relabel(par, "fr", null).equals(par), "no detector: labels unchanged");
        System.out.println("MeaningTextTest: " + checks + " checks passed");
    }
    static DirectTranslations.Group byId(List<DirectTranslations.Group> groups, String id) {
        for (DirectTranslations.Group g : groups) if (g.id.equals(id)) return g;
        throw new AssertionError("no group " + id);
    }
}
