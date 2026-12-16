package com.emili.adaptivekeyboard;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;

/**
 * ArabicClitics.stems against docs/arabic-clitic-vectors.json, the contract shared with scripts/arabic_clitics.py and
 * ArabicClitics.swift (owner, 13 Dec 2026: "Prefixes first"). Args: <path to docs/arabic-clitic-vectors.json>
 */
public final class ArabicCliticsTest {
    public static void main(String[] args) throws Exception {
        String json = new String(Files.readAllBytes(Paths.get(args[0])), StandardCharsets.UTF_8);
        Matcher vector = Pattern.compile("\"folded\"\\s*:\\s*\"([^\"]*)\"\\s*,\\s*\"stems\"\\s*:\\s*\\[([^\\]]*)\\]").matcher(json);
        int checks = 0;
        while (vector.find()) {
            List<String> expected = new ArrayList<>();
            Matcher item = Pattern.compile("\"([^\"]*)\"").matcher(vector.group(2));
            while (item.find()) expected.add(item.group(1));
            List<String> actual = ArabicClitics.stems(vector.group(1));
            if (!actual.equals(expected)) throw new AssertionError(vector.group(1) + ": " + actual + " != " + expected);
            checks++;
        }
        if (checks < 15) throw new AssertionError("too few clitic vectors: " + checks);
        if (!LanguageEngine.fold("وبالكتاب").equals("وبالكتاب") || !ArabicClitics.stems("وبالكتاب").contains("كتاب")) throw new AssertionError("وبالكتاب → كتاب");
        System.out.println("ArabicCliticsTest: " + checks + " clitic vectors passed");
    }
}
