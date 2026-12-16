package com.emili.adaptivekeyboard;

import java.lang.reflect.*;
import java.util.*;
import java.util.function.Function;

/** Pixel, 15 Dec 2026: a native origin was labelled English and the English one beside it never translated. */
public final class OriginGroupsTest {
    static int checks = 0;
    static void check(boolean ok, String what) { checks++; if (!ok) throw new AssertionError(what); }

    @SuppressWarnings("unchecked")
    public static void main(String[] args) throws Exception {
        Class<?> c = Class.forName("com.emili.adaptivekeyboard.OriginGroups");
        Method by = c.getDeclaredMethod("byLanguage", List.class, Function.class, Function.class); by.setAccessible(true);
        Method from = c.getDeclaredMethod("translateFrom", String.class, String.class); from.setAccessible(true);
        List<String[]> casa = Arrays.asList(new String[]{"es", "Del latín casa ('choza'), de origen incierto."},
                new String[]{"en", "Inherited from Old Spanish casa, from Latin casa (“cottage”)."});
        Function<String[], String> edition = e -> e[0], text = e -> e[1];
        Map<String, String> groups = (Map<String, String>) by.invoke(null, casa, edition, text);
        check(groups.keySet().equals(new LinkedHashSet<>(Arrays.asList("es", "en"))), "casa: a Spanish group and an English group, in order " + groups);
        check(groups.get("es").startsWith("Del latín") && !groups.get("es").contains("Inherited"), "the Spanish origin stays apart from the English one");
        check(groups.get("en").startsWith("Inherited"), "the English origin is its own group, so it gets translated");
        // Unknown editions (v6 packs, bundled notes) are English, as before.
        Map<String, String> legacy = (Map<String, String>) by.invoke(null, Arrays.asList(new String[]{null, "From Latin."}, new String[]{"", "x"}), (Function<String[], String>) e -> e[0] == null ? null : "en", text);
        check(legacy.keySet().equals(Collections.singleton("en")) && legacy.get("en").equals("From Latin.\n\nx"), "unknown editions join the English group " + legacy);
        Map<String, String> written = (Map<String, String>) by.invoke(null, casa, (Function<String[], String>) e -> "", text);
        check(written.size() == 1 && written.containsKey(""), "online native notes stay as written");
        Map<String, String> blank = (Map<String, String>) by.invoke(null, Arrays.asList(new String[]{"pt", "  "}, new String[]{"pt", "Do latim casa."}, new String[]{"pt", "Segunda."}), edition, text);
        check(blank.get("pt").equals("Do latim casa.\n\nSegunda."), "blank paragraphs are skipped, others joined");
        check(!(boolean) from.invoke(null, "es", "es"), "a Spanish origin on a Spanish phone is shown as written");
        check((boolean) from.invoke(null, "pt", "es"), "a Portuguese origin on a Spanish phone is translated from Portuguese");
        check(!(boolean) from.invoke(null, "en", "es"), "English groups go through the English translation path");
        check(!(boolean) from.invoke(null, "", "es"), "as-written groups are never translated");
        System.out.println("OriginGroupsTest: " + checks + " checks passed");
    }
}
