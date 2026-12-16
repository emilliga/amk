package com.emili.adaptivekeyboard;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.regex.*;

/** HangulInput against docs/hangul-vectors.json, shared with scripts/hangul_input.py and HangulInput.swift. Args: <vectors path> */
public final class HangulInputTest {
    public static void main(String[] args) throws Exception {
        String json = new String(Files.readAllBytes(Paths.get(args[0])), StandardCharsets.UTF_8);
        int checks = 0;
        Matcher typed = Pattern.compile("\\{\\s*\"keys\"\\s*:\\s*\"([^\"]*)\"\\s*,\\s*\"text\"\\s*:\\s*\"([^\"]*)\"").matcher(json);
        while (typed.find()) {
            String text = "";
            for (char key : typed.group(1).toCharArray()) {
                Devanagari.Edit edit = HangulInput.compose(text, String.valueOf(key));
                text = text.substring(0, text.length() - edit.delete) + edit.text;
            }
            if (!text.equals(typed.group(2))) throw new AssertionError(typed.group(1) + " → " + text + ", expected " + typed.group(2));
            checks++;
        }
        Matcher single = Pattern.compile("\\{\\s*\"before\"\\s*:\\s*\"([^\"]*)\"\\s*,\\s*\"key\"\\s*:\\s*\"([^\"]*)\"\\s*,\\s*\"delete\"\\s*:\\s*(\\d+)\\s*,\\s*\"insert\"\\s*:\\s*\"([^\"]*)\"").matcher(json);
        while (single.find()) {
            Devanagari.Edit edit = HangulInput.compose(single.group(1), single.group(2));
            if (edit.delete != Integer.parseInt(single.group(3)) || !edit.text.equals(single.group(4))) throw new AssertionError(single.group(1) + "+" + single.group(2) + " → " + edit);
            checks++;
        }
        Matcher deleted = Pattern.compile("\\{\\s*\"backspace\"\\s*:\\s*\"([^\"]*)\"\\s*,\\s*\"delete\"\\s*:\\s*(\\d+)\\s*,\\s*\"insert\"\\s*:\\s*\"([^\"]*)\"").matcher(json);
        int backspaces = 0;
        while (deleted.find()) {
            Devanagari.Edit edit = HangulInput.backspace(deleted.group(1));
            if (edit == null || edit.delete != Integer.parseInt(deleted.group(2)) || !edit.text.equals(deleted.group(3))) throw new AssertionError("backspace " + deleted.group(1) + " → " + edit);
            checks++; backspaces++;
        }
        if (backspaces < 10) throw new AssertionError("too few backspace vectors: " + backspaces);
        if (HangulInput.backspace("a") != null || HangulInput.backspace("") != null) throw new AssertionError("backspace outside Hangul");
        if (checks < 35) throw new AssertionError("too few Hangul vectors: " + checks);
        if (!HangulInput.shifted("ㄱ").equals("ㄲ") || !HangulInput.shifted("ㅔ").equals("ㅖ") || !HangulInput.shifted("ㅏ").equals("ㅏ")) throw new AssertionError("shift");
        if (!HangulInput.key("ㅃ") || !HangulInput.key("ㅏ") || HangulInput.key("a")) throw new AssertionError("keys");
        // Owner, 16 Dec 2026: a half-typed syllable is never offered as a personal word.
        if (!HangulInput.hasLoneJamo("감ㅅ") || !HangulInput.hasLoneJamo("ㄱ") || HangulInput.hasLoneJamo("감사") || HangulInput.hasLoneJamo("mba'e") || HangulInput.hasLoneJamo(null)) throw new AssertionError("lone jamo");
        System.out.println("HangulInputTest: " + (checks + 3) + " checks passed");
    }
}
