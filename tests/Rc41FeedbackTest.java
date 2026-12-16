package com.emili.adaptivekeyboard;

import java.util.*;

/** The owner's rc41 feedback (1 Dec 2026): Owl targets, the language bar, the speaker, the word arrow, Sand. */
public final class Rc41FeedbackTest {
    static int checks;
    static void check(boolean value, String message) { checks++; if (!value) throw new AssertionError(message); }

    public static void main(String[] args) {
        // Item 4: every pack language as an Owl target, from English and from Spanish.
        Set<String> onDevice = new HashSet<>(Arrays.asList("es", "en", "de", "fr", "it", "hu", "pt", "tr", "zh-Hans", "ja", "ja-Hira", "ja-Kana", "hi", "ru", "pl", "nl", "cs", "el", "vi", "ar", "sv", "nb", "da", "is", "ca", "th", "id", "uk", "ur", "ko", "bn"));
        for (String target : LanguageEngine.CODES) {
            for (String source : new String[]{"en", "es"}) {
                if (source.equals(target)) continue;
                boolean local = TranslationLanguages.onDeviceTarget(target) != null && TranslationLanguages.onDeviceSource(source) != null;
                check(local == onDevice.contains(target), target + ": on-device " + local);
                check(TranslationLanguages.cloud(target) != null, target + " goes to the gateway when cloud translation is on");
                check(CloudPolicy.supportedPair(source, TranslationLanguages.cloud(target)), source + ">" + target + " is a cloud pair");
                String off = TranslationLanguages.unavailable(source, target, false), on = TranslationLanguages.unavailable(source, target, true);
                check(on == null, target + ": translatable with cloud on");
                check(local ? off == null : off != null && off.endsWith(".") && off.length() > 40, target + ": a full message when it can't be done: " + off);
            }
        }
        check("zh".equals(TranslationLanguages.onDeviceTarget("zh-Hans")) && TranslationLanguages.onDeviceTarget("zh-Hant") == null && "zh".equals(TranslationLanguages.onDeviceSource("zh-Hant")), "ML Kit writes Simplified Chinese only; Traditional reads as zh");
        check(TranslationLanguages.onDeviceTarget("la") == null && "la".equals(TranslationLanguages.cloud("la")) && "ja".equals(TranslationLanguages.cloud("ja-Kana")), "Latin is cloud-only; Japanese scripts are ja");
        check(!"Choose supported source and target languages.".equals(TranslationLanguages.unavailable("en", "la", false)), "the truncated rc41 message is gone");
        check(TranslationLanguages.unavailable("en", "la", false).contains("cloud translation"), "Latin says how to turn cloud translation on");
        check(TranslationLanguages.CLOUD.containsAll(Arrays.asList(LanguageEngine.AVAILABLE_CODES)), "every offered language is a cloud language");

        // Item 2: two languages translate straight into the other one.
        check(Arrays.equals(OwlTargets.direct(Arrays.asList("es", "en"), "es", "en"), new String[]{"es", "en"}), "detected Spanish goes to English");
        check(Arrays.equals(OwlTargets.direct(Arrays.asList("es", "en"), null, "en"), new String[]{"en", "es"}), "unsure: the keyboard language is the source, the other the target");
        check(Arrays.equals(OwlTargets.direct(Arrays.asList("es", "de"), null, "en"), new String[]{"es", "de"}), "unsure with a keyboard language not enabled: the first language");
        check(OwlTargets.direct(Arrays.asList("es", "en", "de"), "es", "en") == null && OwlTargets.direct(Collections.singletonList("es"), "es", "es") == null, "only with exactly two");

        // Item 3: most used first, every target listed, scrolling past four.
        List<String> all = Arrays.asList(LanguageEngine.CODES);
        Map<String, Integer> uses = OwlTargets.parse(OwlTargets.used(OwlTargets.used(OwlTargets.used("", "la"), "la"), "de"));
        List<String> order = OwlTargets.order(all, "en", uses);
        check(order.size() == all.size() - 1 && !order.contains("en") && order.get(0).equals("la") && order.get(1).equals("de") && order.get(2).equals("es"), "most used first, then enabled order: " + order);
        check(OwlTargets.scrolls(19) && !OwlTargets.scrolls(4) && OwlTargets.parse("de=x,la=2").equals(Collections.singletonMap("la", 2)), "scrolls at 20 languages; bad counts ignored");

        // Item 6: one speaker beside the Owl, shown once a word is typed.
        // rc42 (owner, 1 Dec 2026): the speaker reads the whole field; Rc42FeedbackTest covers it.
        check(SpeechPolicy.showSpeaker(false, "casa") && SpeechPolicy.showSpeaker(true, "") && !SpeechPolicy.showSpeaker(false, "  "), "text in the field or a translation");

        // Item 7: after a pick the arrow restores the word. rc43 made it the one undo arrow (Rc43FeedbackTest).
        UndoHistory picks = new UndoHistory(); EditMemory pick = new EditMemory(); pick.remember("I ", "", "hello", "helo", 0); picks.push(new UndoHistory.WordStep(pick, false));
        check(picks.check("I hello", "", "") && !picks.check("I hellox", "", ""), "restores after a pick (rc44: UndoHistory)");
        EditMemory memory = new EditMemory(); memory.remember("a ", "", "hello", "helo", 1000);
        check(memory.pending(2000) && !memory.pending(17000), "the restore offer lasts 15 seconds");

        // Item 8: Sand1 becomes Sand.
        check(ColorPaletteLibrary.sandName("Sand1", Arrays.asList("Camel", "Mars")).equals("Sand") && ColorPaletteLibrary.sandName("sand 1", Collections.emptyList()).equals("Sand"), "Sand1 and sand 1 become Sand");
        check(ColorPaletteLibrary.sandName("Sand1", Arrays.asList("Sand")).equals("Sand1") && ColorPaletteLibrary.sandName("Camel", Collections.emptyList()).equals("Camel") && ColorPaletteLibrary.sandName("Sand12", Collections.emptyList()).equals("Sand12"), "no clash, Camel unchanged, other names unchanged");
        // Item 10: the setup ending types its first sign at once, then one every 210 ms; no dead gap.
        check(CompletionTiming.visibleSigns(0, 4) == 1 && CompletionTiming.visibleSigns(209, 4) == 1 && CompletionTiming.visibleSigns(210, 4) == 2 && CompletionTiming.visibleSigns(630, 4) == 4 && CompletionTiming.visibleSigns(5000, 4) == 4, "sign schedule");
        long previous = -1; int shown = 0;
        for (long t = 0; t <= CompletionTiming.typingEnd(4); t++) { int n = CompletionTiming.visibleSigns(t, 4); if (n > shown) { check(t - Math.max(0, previous) <= CompletionTiming.GLYPH_MS, "no gap over 210 ms before sign " + n + " at " + t); previous = t; shown = n; } }
        check(shown == 4 && CompletionTiming.typingEnd(4) == 630 && CompletionTiming.shrinkStart(4) == 1630 && CompletionTiming.end(4) == 2850, "630 ms typing, 1 s hold, 2.85 s in all");
        System.out.println("Rc41FeedbackTest: " + checks + " checks passed");
    }
}
