package com.emili.adaptivekeyboard;

import java.util.*;

/** DetailLanguage: a shared word's details follow the typed language, then the phone's. Android only (see DetailLanguage). */
public final class DetailLanguageTest {
    private static int checks;
    private static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); checks++; }

    public static void main(String[] args) {
        List<String> casa = Arrays.asList("es", "it", "pt");
        check(DetailLanguage.choose("pt", casa, null, "es").equals("es"), "phone language when nothing is detected");
        check(DetailLanguage.choose("pt", casa, "it", "es").equals("it"), "the typed language first");
        check(DetailLanguage.choose("pt", casa, "de", "fr").equals("pt"), "otherwise the suggestion's own language");
        check(DetailLanguage.choose("de", Collections.singletonList("de"), "es", "es").equals("de"), "a single-language word keeps its language");
        check(DetailLanguage.choose("en", null, "es", "es").equals("en"), "no languages known");
        System.out.println("DetailLanguageTest: " + checks + " checks passed");
    }
}
