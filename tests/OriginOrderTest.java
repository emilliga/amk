package com.emili.adaptivekeyboard;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Which origin note leads (owner, 1 Dec 2026, before rc41), against the real language-packs-v6/en rows
 * for good, mother, hang and set (tests/fixtures/en-origins-v6.tsv). Shortest-first led with
 * "Coined in reference to…", "Clipping of motherfucker.", "Alteration of dang…" and, on iOS, a placeholder.
 * Args: <path to tests/fixtures/en-origins-v6.tsv>
 */
public final class OriginOrderTest {
    static int checks;
    static void check(boolean value, String message) { checks++; if (!value) throw new AssertionError(message); }

    public static void main(String[] args) throws Exception {
        Map<String, List<String[]>> rows = new LinkedHashMap<>();
        for (String line : Files.readAllLines(Paths.get(args[0]), StandardCharsets.UTF_8)) {
            if (line.startsWith("#") || line.trim().isEmpty()) continue;
            String[] p = line.split("\t", 3);
            String text = p[2].replace("\\n", "\n").replace("\\\\", "\\");
            rows.computeIfAbsent(p[0], k -> new ArrayList<>()).add(new String[]{p[1], text, p[1]});
        }
        check(rows.keySet().equals(new LinkedHashSet<>(Arrays.asList("good", "mother", "hang", "set"))), "fixture words: " + rows.keySet());
        Map<String, String> leads = new LinkedHashMap<>();
        leads.put("good", "Inherited from Middle English good, from Old English gōd");
        leads.put("mother", "From Middle English moder, from Old English mōdor");
        leads.put("hang", "From Middle English hangen");
        leads.put("set", "From Middle English setten, from Old English settan");
        for (Map.Entry<String, String> lead : leads.entrySet()) {
            String word = lead.getKey();
            // Shuffled input: the order must not depend on how SQLite returns the rows.
            List<String[]> shuffled = new ArrayList<>(rows.get(word)); Collections.reverse(shuffled);
            List<String[]> ordered = OriginOrder.order(shuffled, word, 4);
            check(ordered.size() == Math.min(4, rows.get(word).size()), word + ": at most four notes");
            // The panel shows the first note's prose first (DetailText moves an etymology tree below it).
            String shown = DetailText.etymology(ordered.get(0)[1], "Etymology", "en", word);
            check(shown.startsWith(lead.getValue()), word + " leads with its own lineage, got: " + shown.substring(0, Math.min(90, shown.length())));
            check(OriginOrder.order(rows.get(word), word, 4).get(0)[1].equals(ordered.get(0)[1]), word + ": same lead whatever the row order");
            for (String[] row : ordered.subList(0, Math.min(2, ordered.size())))
                check(OriginOrder.tier(row[1]) <= 1, word + ": the first notes are lineage, not coinages: " + row[1].substring(0, Math.min(40, row[1].length())));
        }
        // "good" with a capital is a surname or Plato's Form: after the exact spelling.
        check(OriginOrder.order(rows.get("good"), "good", 8).stream().filter(r -> r[0].equals("Good")).allMatch(r -> OriginOrder.order(rows.get("good"), "good", 8).indexOf(r) >= 6), "Good (surname, the Good) after good");
        // Tiers.
        check(OriginOrder.tier("Etymology tree\nProto-Germanic *gōdaz") == 0 && OriginOrder.tier("Inherited from Middle English good") == 1 && OriginOrder.tier("From Latin bonus") == 1 && OriginOrder.tier("Morphologically see + -n.") == 1, "tree and lineage");
        check(OriginOrder.tier("Borrowed from Coptic") == 2 && OriginOrder.tier("Via Polari, from Italian") == 2, "borrowings and others");
        check(OriginOrder.tier("Coined in reference to the phrase") == 3 && OriginOrder.tier("Clipping of motherfucker.") == 3 && OriginOrder.tier("Alteration of dang") == 3 && OriginOrder.tier("* As an English surname") == 3, "coinages, clippings, surnames");
        check(OriginOrder.tier("(This etymology is missing or incomplete.)") == 4 && OriginOrder.tier("") == 4 && OriginOrder.tier(null) == 4, "placeholders last");
        System.out.println("OriginOrderTest: " + checks + " checks passed");
    }
}
