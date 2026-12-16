package com.emili.adaptivekeyboard;

import java.util.*;

/** LanguageMenu (owner, 16 Dec 2026: selected, the 9 most learned under "Languages", an arrow for the rest, capitals). Same cases as AMKCoreTests.testLanguageMenu. */
public final class LanguageMenuTest {
    private static int checks;
    private static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); checks++; }

    public static void main(String[] args) {
        List<String> offered = Arrays.asList("ar", "bn", "ko", "zh-Hans", "zh-Hant", "de", "en", "fr", "hi", "id", "it", "ja", "quc", "pt", "ru", "es", "sv", "th");
        List<String> order = LanguageMenu.order(offered, Arrays.asList("it", "es"));
        check(order.subList(0, 2).equals(Arrays.asList("it", "es")), "switched-on languages first: " + order);
        check(order.subList(2, 9).equals(Arrays.asList("en", "fr", "de", "ja", "ko", "hi", "zh-Hans")), "then the most learned, in learner order: " + order);
        check(order.subList(9, 18).equals(Arrays.asList("ar", "bn", "zh-Hant", "id", "quc", "pt", "ru", "sv", "th")), "then the rest, in display order: " + order);
        check(LanguageMenu.MOST_LEARNED.size() == 9 && LanguageEngine.AVAILABLE_CODES.length > 9, "nine most learned");
        for (String code : LanguageMenu.MOST_LEARNED) check(Arrays.asList(LanguageEngine.AVAILABLE_CODES).contains(code), code + " is an AMK language");
        List<String> on = Arrays.asList("it");
        check(LanguageMenu.listed("it", on) && LanguageMenu.listed("de", on) && LanguageMenu.listed("ko", on) && !LanguageMenu.listed("sv", on) && !LanguageMenu.listed("id", on), "listed: on or most learned");
        check(LanguageMenu.listed("sv", on, true) && LanguageMenu.listed("bn", on, true) && !LanguageMenu.listed("bn", on, false), "the arrow shows the rest");
        check(LanguageMenu.section("it", on).equals("Selected") && LanguageMenu.section("en", on).equals("Languages") && LanguageMenu.section("sv", on).equals("Languages"), "sections: Selected, Languages");
        Locale es = Locale.forLanguageTag("es"), tr = Locale.forLanguageTag("tr");
        check(LanguageMenu.capitalized("coreano", es).equals("Coreano") && LanguageMenu.capitalized("chino (han simplificado)", es).equals("Chino (han simplificado)"), "capital first letter");
        check(LanguageMenu.capitalized("Español", es).equals("Español") && LanguageMenu.capitalized("", es).isEmpty() && LanguageMenu.capitalized("ırmak", tr).equals("Irmak") && LanguageMenu.capitalized("ingilizce", tr).equals("İngilizce"), "already capital, empty, Turkish i");
        check(LanguageMenu.matches("core", "Coreano", "Korean", "ko") && LanguageMenu.matches("indon", "Indonesio", "Indonesian", "id") && LanguageMenu.matches("beng", "Bengalí", "Bengali", "bn"), "search finds Korean, Indonesian, Bengali");
        check(LanguageMenu.matches("espa", "Español", "Spanish", "es") && LanguageMenu.matches("SPAN", "Español", "Spanish", "es"), "shown or English name, any case");
        check(LanguageMenu.matches("kiche", "K'iche'", "K'iche'", "quc") && LanguageMenu.matches("nahu", "Náhuatl", "Nahuatl", "nah"), "apostrophes and accents ignored");
        check(LanguageMenu.matches("vi", "Vietnamita", "Vietnamese", "vi") && !LanguageMenu.matches("xyz", "Sueco", "Swedish", "sv"), "the code, and no false match");
        check(LanguageMenu.matches("", "Sueco", "Swedish", "sv") && LanguageMenu.matches("chinese simp", "Chinese (Simplified)", "Chinese (Simplified)", "zh-Hans"), "empty query and spaces");
        System.out.println("LanguageMenuTest: " + checks + " checks passed");
    }
}
