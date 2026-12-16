package com.emili.adaptivekeyboard;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.regex.*;

/**
 * Fold version 2 (docs/fold-rules.md): LanguageEngine.fold must match every vector in
 * docs/fold-vectors.json, the contract shared with the data build and AMKCore.fold.
 * Args: <path to docs/fold-vectors.json>
 */
public final class FoldVectorsTest {
    public static void main(String[] args) throws Exception {
        String json = new String(Files.readAllBytes(Paths.get(args[0])), StandardCharsets.UTF_8);
        Matcher version = Pattern.compile("\"fold_version\"\\s*:\\s*(\\d+)").matcher(json);
        if (!version.find() || !version.group(1).equals("3")) throw new AssertionError("expected fold version 3");
        Matcher vector = Pattern.compile("\"input\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"\\s*,\\s*\"folded\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(json);
        int checks = 0;
        while (vector.find()) {
            String input = unescape(vector.group(1)), expected = unescape(vector.group(2)), actual = LanguageEngine.fold(input);
            if (!actual.equals(expected)) throw new AssertionError("fold(" + input + ") = " + actual + ", expected " + expected);
            checks++;
        }
        if (checks < 31) throw new AssertionError("only " + checks + " vectors read");
        System.out.println("FoldVectorsTest: " + checks + " fold-v2 vectors passed");
    }
    private static String unescape(String value) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c != '\\' || i + 1 >= value.length()) { out.append(c); continue; }
            char n = value.charAt(++i);
            if (n == 'u') { out.append((char) Integer.parseInt(value.substring(i + 1, i + 5), 16)); i += 4; }
            else out.append(n == 'n' ? '\n' : n == 't' ? '\t' : n);
        }
        return out.toString();
    }
}
