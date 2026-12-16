package com.emili.adaptivekeyboard;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.regex.*;

/** Telex.compose against docs/telex-vectors.json (scripts/telex.py, Telex.swift). Args: <path to docs/telex-vectors.json> */
public final class TelexTest {
    public static void main(String[] args) throws Exception {
        String json = new String(Files.readAllBytes(Paths.get(args[0])), StandardCharsets.UTF_8);
        Matcher vector = Pattern.compile("\"keys\"\\s*:\\s*\"([^\"]*)\"\\s*,\\s*\"word\"\\s*:\\s*\"([^\"]*)\"").matcher(json);
        int checks = 0;
        while (vector.find()) {
            String actual = Telex.compose(vector.group(1));
            if (!actual.equals(vector.group(2))) throw new AssertionError(vector.group(1) + ": " + actual + " != " + vector.group(2));
            checks++;
        }
        if (checks < 70) throw new AssertionError("too few Telex vectors: " + checks);
        System.out.println("TelexTest: " + checks + " Telex vectors passed");
    }
}
