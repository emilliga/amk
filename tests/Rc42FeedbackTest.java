package com.emili.adaptivekeyboard;

import java.util.*;

/**
 * The owner's rc42 feedback (1 Dec 2026): Chinese as the Owl's source, Chinese words' translations, the Owl's
 * abbreviations (简/繁) and the speaker reading the whole field. ios/Tests/AMKCoreTests.swift mirrors the pure parts.
 */
public final class Rc42FeedbackTest {
    static int checks;
    static void check(boolean value, String message) { checks++; if (!value) throw new AssertionError(message); }
    /** Ranks as the v6 zh packs hold them: 这/个/说/们 only in zh-Hans, 這/個/說/們 only in zh-Hant. */
    static final Map<String, Integer> RANKS = new HashMap<>();
    static {
        String[][] rows = {
            {"zh-Hans", "这", "13"}, {"zh-Hans", "个", "47"}, {"zh-Hans", "说", "18"}, {"zh-Hans", "们", "138"}, {"zh-Hans", "我", "8"}, {"zh-Hans", "是", "2"},
            {"zh-Hans", "你好", "8941"}, {"zh-Hans", "世界", "168"}, {"zh-Hans", "你", "20"}, {"zh-Hans", "好", "30"}, {"zh-Hans", "世", "900"}, {"zh-Hans", "界", "950"},
            {"zh-Hant", "這", "13"}, {"zh-Hant", "個", "47"}, {"zh-Hant", "說", "18"}, {"zh-Hant", "們", "138"}, {"zh-Hant", "我", "8"}, {"zh-Hant", "是", "2"},
            {"zh-Hant", "你好", "8939"}, {"zh-Hant", "世界", "168"}, {"zh-Hant", "你", "20"}, {"zh-Hant", "好", "30"}, {"zh-Hant", "世", "900"}, {"zh-Hant", "界", "950"},
            {"en", "hello", "300"}, {"en", "world", "200"}, {"es", "hola", "300"}, {"es", "mundo", "200"}
        };
        for (String[] row : rows) RANKS.put(row[0] + ":" + row[1], Integer.parseInt(row[2]));
    }
    static final LanguageDetector.Ranks PACKS = (code, folded) -> RANKS.getOrDefault(code + ":" + folded, -1);
    static String detect(String text, String... enabled) { return LanguageDetector.detect(text + " ", Arrays.asList(enabled), PACKS); }

    public static void main(String[] args) {
        // 1. "Phrase translation from chinese to other languages is not working": Hanzi were one unknown "word",
        // detection gave nothing, and with two languages on the Owl took the phrase for the keyboard's English.
        check("zh-Hans".equals(detect("你好世界", "en", "zh-Hans")), "Simplified phrase detected with en + zh-Hans");
        check("zh-Hant".equals(detect("你好世界", "en", "zh-Hant")), "the same Hanzi with en + zh-Hant on are Traditional");
        check("zh-Hans".equals(detect("这个世界", "en", "zh-Hans", "zh-Hant")), "这/个 are Simplified with both scripts on");
        check("zh-Hant".equals(detect("這個世界", "en", "zh-Hant", "zh-Hans")), "這/個 are Traditional with both scripts on");
        check("zh-Hans".equals(detect("你好世界", "es", "zh-Hans", "zh-Hant")), "shared Hanzi go to the first Chinese language on");
        check("zh-Hans".equals(detect("hello world。你好世界", "en", "zh-Hans")), "Chinese sentence ends split sentences");
        check(LanguageDetector.phrase("你好世界。").equals("你好世界 ") && LanguageDetector.phrase("Hola mundo!\" ").equals("Hola mundo ") && LanguageDetector.phrase(null).equals(" "), "a phrase's closing sentence end is dropped");
        check("zh-Hans".equals(LanguageDetector.detect(LanguageDetector.phrase("hello world. 你好世界！"), Arrays.asList("en", "zh-Hans"), PACKS)), "a Chinese phrase ending in ！ is still Chinese");
        check("ja".equals(detect("世界のこんにちは", "ja", "zh-Hans")), "kana make Hanzi Japanese");
        check(detect("你好世界", "en", "es") == null, "Hanzi aren't English or Spanish evidence");
        check("en".equals(detect("hello world", "en", "zh-Hans")), "Latin text is unchanged");
        String[] direct = OwlTargets.direct(Arrays.asList("en", "zh-Hans"), detect("你好世界", "en", "zh-Hans"), "en");
        check("zh-Hans".equals(direct[0]) && "en".equals(direct[1]), "the Owl translates the Chinese phrase into English, not English into Chinese");
        direct = OwlTargets.direct(Arrays.asList("zh-Hant", "es"), detect("這個世界", "zh-Hant", "es"), "es");
        check("zh-Hant".equals(direct[0]) && "es".equals(direct[1]), "zh-Hant as the source with a Spanish keyboard");
        check("zh".equals(TranslationLanguages.onDeviceSource("zh-Hans")) && "zh".equals(TranslationLanguages.onDeviceSource("zh-Hant")), "both scripts read on device as zh");
        for (String source : new String[]{"zh-Hans", "zh-Hant"}) for (String target : new String[]{"en", "es", "ru", "la", "ja"}) {
            check(CloudPolicy.supportedPair(source, target), source + ">" + target + " is a cloud pair");
            check(TranslationLanguages.unavailable(source, target, true) == null, source + ">" + target + " translatable with cloud on");
        }
        check(TranslationLanguages.unavailable("zh-Hans", "en", false) == null && TranslationLanguages.unavailable("zh-Hant", "es", false) == null, "Chinese to English or Spanish works on device");

        // 2. "Chinese words and phrases don't always have a translation": the word was the whole run of Hanzi.
        java.util.function.Predicate<String> known = w -> RANKS.containsKey("zh-Hans:" + w);
        check(HanText.lastWord("我说你好世界", known).equals("世界"), "the longest known word ends the run");
        check(HanText.lastWord("你好", known).equals("你好") && HanText.lastWord("我", known).equals("我"), "a whole known run, one character");
        check(HanText.lastWord("我说你好世界X", known).equals("我说你好世界X") && HanText.lastWord("hello", known).equals("hello"), "text not ending in Hanzi is unchanged");
        check(HanText.lastWord("我说龘", known).equals("龘"), "an unknown last character is the word");
        check(HanText.lastWord("一二三四五六七八", w -> w.equals("三四五六七八")).equals("三四五六七八") && HanText.lastWord("一二三四五六七八", w -> w.equals("二三四五六七八")).equals("八"), "words are at most " + HanText.LONGEST + " characters");
        CompletionState completion = new CompletionState();
        completion.accept("世界");
        check(completion.translate("我说你好世界", false) && "世界".equals(completion.acceptedHan("我说你好世界")), "a picked word inside a run shows its translations");
        completion.accept("hola");
        check(!completion.translate("dihola", false) && completion.acceptedHan("dihola") == null, "Latin words still need an exact match");
        check(HanText.englishGloss("world").equals("world") && HanText.englishGloss("to thank; thanks; thank you").equals("thank"), "English from the CEDICT gloss");
        check(HanText.englishGloss("of; ~'s (possessive particle); (used after an attribute)").equals("of"), "notes are skipped");
        check(HanText.englishGloss("variant of 是[shi4]").isEmpty() && HanText.englishGloss("(bound form) a taxi; a cab (abbr. for 的士[di1 shi4])").equals("a taxi"), "variant notes give nothing; parentheses go");
        check(HanText.englishGloss("to have a meal; to eat; to make a living").equals("have a meal") && HanText.englishGloss(null).isEmpty(), "short glosses only");

        // 5. "the language abreviations are enough … a nice simplistic abreviation for the chinese ones".
        check(OwlTargets.label("zh-Hans").equals("简") && OwlTargets.label("zh-Hant").equals("繁") && OwlTargets.label("es").equals("ES") && OwlTargets.label("ja-Kana").equals("JA-KANA"), "简/繁 and capital codes");

        // 4. "The speaker icon should say all the text writen in the text box."
        check(SpeechPolicy.field("Hola ", "querido", " amigo.").equals("Hola querido amigo.") && SpeechPolicy.field(null, null, "after").equals("after"), "the whole field");
        check(SpeechPolicy.showSpeaker(false, "Hola amigo") && SpeechPolicy.showSpeaker(true, "") && !SpeechPolicy.showSpeaker(false, " \n ") && !SpeechPolicy.showSpeaker(false, null), "shown while there is text or a translation");
        check(SpeechPolicy.MAX_LENGTH == 4000, "up to Android's TextToSpeech input limit");
        System.out.println("Rc42FeedbackTest: " + checks + " checks passed");
    }
}
