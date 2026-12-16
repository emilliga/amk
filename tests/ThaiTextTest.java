package com.emili.adaptivekeyboard;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;

/** ThaiText against docs/thai-word-vectors.json, shared with scripts/thai_text.py and ThaiText.swift. Args: <vectors path> */
public final class ThaiTextTest {
    private static List<String> strings(String array) {
        List<String> out = new ArrayList<>();
        Matcher item = Pattern.compile("\"([^\"]*)\"").matcher(array);
        while (item.find()) out.add(item.group(1));
        return out;
    }

    public static void main(String[] args) throws Exception {
        String json = new String(Files.readAllBytes(Paths.get(args[0])), StandardCharsets.UTF_8);
        Matcher list = Pattern.compile("\"known\"\\s*:\\s*\\[([^\\]]*)\\]").matcher(json);
        if (!list.find()) throw new AssertionError("no known list");
        Set<String> known = new HashSet<>(strings(list.group(1)));
        Matcher vector = Pattern.compile("\\{\\s*\"text\"\\s*:\\s*\"([^\"]*)\"\\s*,(?:\\s*\"words\"\\s*:\\s*\\[([^\\]]*)\\]\\s*,)?\\s*\"last\"\\s*:\\s*\"([^\"]*)\"").matcher(json);
        int checks = 0;
        while (vector.find()) {
            String text = vector.group(1);
            if (vector.group(2) != null) {
                List<String> words = ThaiText.words(text, known::contains);
                if (!words.equals(strings(vector.group(2)))) throw new AssertionError(text + ": " + words);
                checks++;
            }
            String last = ThaiText.lastWord(text, known::contains);
            if (!last.equals(vector.group(3))) throw new AssertionError(text + " last: " + last);
            checks++;
            if (!HanText.lastWord(text, known::contains).equals(vector.group(3))) throw new AssertionError(text + " via HanText");
        }
        if (checks < 40) throw new AssertionError("too few Thai vectors: " + checks);
        System.out.println("ThaiTextTest: " + checks + " Thai word checks passed");
    }
}
