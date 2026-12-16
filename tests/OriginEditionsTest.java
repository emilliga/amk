package com.emili.adaptivekeyboard;

import java.util.*;

/**
 * language-packs-v7 origins (owner, 1 Dec 2026): editions order the origins and name the ⓘ source; proper-name
 * origins stay apart from common words; v6 packs (no tables) keep today's order exactly.
 * ios/Tests/AMKCoreTests.swift (testV7OriginEditions) mirrors it; tests/language_packs_test.py checks the SQL copy.
 */
public final class OriginEditionsTest {
    static int checks;
    static void check(boolean value, String message) { checks++; if (!value) throw new AssertionError(message); }
    static final class Row { final String text, edition; Row(String text, String edition) { this.text = text; this.edition = edition; } public String toString() { return text; } }
    static List<String> texts(List<Row> rows) { List<String> out = new ArrayList<>(); for (Row r : rows) out.add(r.text); return out; }

    public static void main(String[] args) {
        // Hashes: SHA-256 hex of the UTF-8 text; a stored prefix of 8+ digits, in either case, names the text.
        check(OriginEditions.sha("").equals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"), "SHA-256 of the empty text");
        check(OriginEditions.sha("From Latin rosa.").length() == 64 && OriginEditions.sha("Del latín rosa.").equals(OriginEditions.sha("Del latín rosa.")), "64 hex digits, stable");
        String hash = OriginEditions.sha("Del latín rosa.");
        check(OriginEditions.names(hash, hash) && OriginEditions.names(hash.substring(0, 16).toUpperCase(Locale.ROOT), hash) && !OriginEditions.names(hash.substring(0, 7), hash) && !OriginEditions.names(null, hash), "full hash or a prefix of 8+ digits");
        // P4's published key (language-packs-v7): text_hash, the first 16 hex digits; NULL position reads as -1.
        check(OriginEditions.textHash("Del latín rosa.").equals(hash.substring(0, 16)) && OriginEditions.TEXT_HASH_DIGITS == 16, "text_hash is 16 hex digits");
        List<String[]> editions = Arrays.asList(new String[]{OriginEditions.textHash("Del latín rosa."), "es", "0"}, new String[]{OriginEditions.textHash("From Latin rosa."), "en", "-1"});
        check(Integer.valueOf(0).equals(OriginEditions.position(editions, "Del latín rosa.")) && OriginEditions.position(editions, "From Latin rosa.") == null && OriginEditions.position(editions, "Unlisted.") == null, "positions; -1 and missing are unknown");
        check("es".equals(OriginEditions.edition(editions, "Del latín rosa.")) && "en".equals(OriginEditions.edition(editions, "From Latin rosa.")), "editions by text");
        check(OriginEditions.edition(editions, "Unlisted text.") == null && OriginEditions.edition(Collections.emptyList(), "Del latín rosa.") == null && OriginEditions.edition(null, "x") == null, "unknown without a row or a table");

        // 1. The UI language's edition first, then English, then others in their order; lineage kept inside each.
        List<Row> lineage = Arrays.asList(new Row("en tree", "en"), new Row("fr note", "fr"), new Row("es first", "es"), new Row("en inherited", "en"), new Row("de note", "de"), new Row("es second", "es"));
        check(texts(OriginEditions.byEdition(lineage, r -> r.edition, "es")).equals(Arrays.asList("es first", "es second", "en tree", "en inherited", "fr note", "de note")), "Spanish UI: es, en, then fr, de");
        check(texts(OriginEditions.byEdition(lineage, r -> r.edition, "en")).equals(Arrays.asList("en tree", "en inherited", "fr note", "es first", "es second", "de note")), "English UI: en, then others in order");
        check(texts(OriginEditions.byEdition(lineage, r -> r.edition, "hu")).equals(Arrays.asList("en tree", "en inherited", "fr note", "es first", "es second", "de note")), "a UI without an edition: English first");
        // 4. v6: no editions at all, so the order is exactly OriginOrder's.
        // Inside an edition, page position leads; rows without one keep the lineage order after them.
        List<Object[]> placed = Arrays.asList(new Object[]{"en b", "en", 2}, new Object[]{"es x", "es", null}, new Object[]{"en a", "en", 0}, new Object[]{"en none", "en", null}, new Object[]{"es y", "es", 1});
        List<String> placedOrder = new ArrayList<>(); for (Object[] o : OriginEditions.byEdition(placed, o -> (String) o[1], o -> (Integer) o[2], "es")) placedOrder.add((String) o[0]);
        check(placedOrder.equals(Arrays.asList("es y", "es x", "en a", "en b", "en none")), "position within each edition: " + placedOrder);
        List<Row> v6 = Arrays.asList(new Row("Etymology tree", null), new Row("From Old English", null), new Row("Coined", null));
        for (String ui : new String[]{"en", "es", "fr", null}) check(texts(OriginEditions.byEdition(v6, r -> r.edition, ui)).equals(texts(v6)), "v6 order unchanged for UI " + ui);
        List<String[]> rows = Arrays.asList(new String[]{"good", "Coined in reference to x.", "good"}, new String[]{"good", "Etymology tree Proto-Germanic", "good"}, new String[]{"good", "From Middle English good.", "good"});
        List<String[]> ordered = OriginOrder.order(rows, "good", rows.size());
        List<Row> unknown = new ArrayList<>(); for (String[] r : ordered) unknown.add(new Row(r[1], OriginEditions.edition(Collections.emptyList(), r[1])));
        check(texts(OriginEditions.byEdition(unknown, r -> r.edition, "es")).subList(0, 3).equals(Arrays.asList(OriginOrder.order(rows, "good", 4).get(0)[1], OriginOrder.order(rows, "good", 4).get(1)[1], OriginOrder.order(rows, "good", 4).get(2)[1])), "v6 rows: the first four as OriginOrder gave them");

        // The ⓘ names the editions shown; English-only (or v6) keeps today's English source sentence.
        check("es.wiktionary.org, en.wiktionary.org".equals(OriginEditions.sourceHosts(Arrays.asList("es", "en", "es"))), "hosts in display order, once each");
        check(OriginEditions.sourceHosts(Arrays.asList("en", null, "")) == null && OriginEditions.sourceHosts(Collections.emptyList()) == null, "English or unknown only: no native source");
        check(WordSources.sourceSentence("fr.wiktionary.org", s -> s).equals("Origin from fr.wiktionary.org via Kaikki.org (CC BY-SA 4.0)"), "the ⓘ sentence names the edition");
        check(OriginEditions.english(null) && OriginEditions.english("en") && !OriginEditions.english("fr"), "only English text is machine-translated");

        // 2. Names: a capitalized word or one with no common origin; never the common word.
        check(OriginEditions.showNames("Rosa", true) && OriginEditions.showNames("Madrid", false) && OriginEditions.showNames("madrid", false), "Rosa, Madrid, madrid");
        check(!OriginEditions.showNames("rosa", true) && !OriginEditions.showNames("", false) && !OriginEditions.showNames(null, false), "rosa keeps its own origins only");
        check(OriginEditions.showNames("Ávila", true) && OriginEditions.showNames("Москва", true) && !OriginEditions.showNames("ámbar", true), "accented and Cyrillic capitals");
        check(OriginEditions.kindLabel("given_name").equals("Given name") && OriginEditions.kindLabel("Given-Name").equals("Given name") && OriginEditions.kindLabel("country").equals("Country")
            && OriginEditions.kindLabel("city").equals("City") && OriginEditions.kindLabel("place").equals("Place name") && OriginEditions.kindLabel("surname").equals("Name") && OriginEditions.kindLabel(null).equals("Name"), "kind headings");

        // 3. The never_target filter covers the new rows: name and edition texts go through SensitiveTerms.clean.
        String slur = SensitiveTerms.NEVER_TARGET.iterator().next();
        check(SensitiveTerms.clean("A city name.\n\nOnce called " + slur + " by some.").equals("A city name."), "slur paragraphs are dropped from new rows");

        // The SQL: explicit columns, optional tables, never SELECT *.
        check(OriginEditions.CREATE_EDITIONS.contains("origin_editions(language TEXT,folded TEXT,text_hash TEXT,edition TEXT,position INTEGER, PRIMARY KEY(language,folded,text_hash)) WITHOUT ROWID")
            && OriginEditions.CREATE_NAMES.contains("name_origins(language TEXT,folded TEXT,name TEXT,kind TEXT,text TEXT,edition TEXT,position INTEGER, PRIMARY KEY(language,folded,name,edition,text)) WITHOUT ROWID"), "P4's published schema");
        check(OriginEditions.EDITION_COLUMNS.equals("language,folded,text_hash,edition,position") && OriginEditions.NAME_COLUMNS.equals("language,folded,name,kind,text,edition,position"), "explicit columns");
        check(OriginEditions.kindLabel("given").equals("Given name"), "the published kinds: given, city, place, country");
        System.out.println("OriginEditionsTest: " + checks + " checks passed");
    }
}
