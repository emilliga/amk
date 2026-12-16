package com.emili.adaptivekeyboard;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.*;

/**
 * Where word details come from, and the rules that keep them sourced (owner, 28 Nov 2026).
 * Pure (no Android types, no network) so tests/KeyboardFeaturesTest.java checks it. The network
 * lookups themselves stay in OnlineWordNotes, the reviewed network file (guardrails G2 and G2b).
 */
final class WordSources {
    /**
     * Wiktionary editions that Kaikki.org extracts, with the name each edition gives its own language
     * (checked against kaikki.org/{code}wiktionary/ on 28 Nov 2026). Hungarian has no Kaikki extract;
     * English is Kaikki's main edition.
     */
    static final Map<String,String> NATIVE_EDITIONS;
    static{
        Map<String,String> m=new LinkedHashMap<>();
        m.put("cs","čeština");m.put("de","Deutsch");m.put("es","Español");m.put("fr","Français");m.put("it","Italiano");
        m.put("nl","Nederlands");m.put("pl","język polski");m.put("pt","Português");m.put("ru","Русский");m.put("tr","Türkçe");
        m.put("el","Greek"); // the Greek edition names its languages in English (kaikki.org/elwiktionary/, 28 Nov 2026)
        NATIVE_EDITIONS=Collections.unmodifiableMap(m);
    }
    static boolean hasNativeEdition(String code){return code!=null&&NATIVE_EDITIONS.containsKey(code);}

    /**
     * Wiktextract section headings that some extracts carry as a "gloss" or sense label, such as the
     * 13,582 "Translations" senses in the v2 English pack. They are never definitions.
     */
    private static final Set<String> HEADINGS=new HashSet<>(Arrays.asList(
        "translations","translation","see also","synonyms","antonyms","derived terms","related terms","references",
        "usage notes","anagrams","descendants","further reading","alternative forms","pronunciation","etymology",
        "hyponyms","hypernyms","coordinate terms","compounds","conjugation","declension","inflection"));
    static boolean heading(String text){
        if(text==null)return true;
        String plain=text.trim().replaceAll("[.:;,!?…]+$","").trim().toLowerCase(Locale.ROOT);
        return plain.isEmpty()||HEADINGS.contains(plain);
    }

    /** Source line for an origin from a native edition, e.g. "fr.wiktionary.org" in "Origin from %s via Kaikki.org (CC BY-SA 4.0)". */
    static final String NATIVE_SOURCE="Origin from %s via Kaikki.org (CC BY-SA 4.0)";
    /** The info mark beside online notes (owner, 28 Nov 2026): a quiet ⓘ instead of a visible source sentence. */
    static final String INFO="ⓘ";
    /** Source of English-edition notes (key in ui-localizations.json). */
    static final String ENGLISH_SOURCE="Online notes from Kaikki.org (Wiktionary, CC BY-SA 4.0)";
    /** The source sentence the ⓘ shows on tap and screen readers read: the English edition, or the word's own. */
    static String sourceSentence(String originSource,java.util.function.UnaryOperator<String> localize){
        return originSource==null?localize.apply(ENGLISH_SOURCE):String.format(localize.apply(NATIVE_SOURCE),originSource);
    }
    static String editionHost(String code){return (code==null||code.isEmpty()?"en":code)+".wiktionary.org";}

    /** Every UI language has a Wiktionary edition; the page opens there, at the word's language section when known. */
    private static final Set<String> WIKTIONARY_EDITIONS=new HashSet<>(Arrays.asList("cs","de","el","en","es","fr","hu","it","la","nl","pl","pt","ru","tr"));
    /**
     * "Search on Wiktionary" (last resort when no source has an origin): the word's page in its own edition,
     * else English with the language anchor. Opened in the browser only when the user taps it.
     */
    static String wiktionaryUrl(String code,String word){
        if(word==null||word.trim().isEmpty())return null;
        String title=word.trim().replace(' ','_');
        if(code!=null&&WIKTIONARY_EDITIONS.contains(code)&&!code.equals("en")){
            String anchor=NATIVE_EDITIONS.get(code);
            return "https://"+editionHost(code)+"/wiki/"+encode(title)+(anchor==null?"":"#"+encode(anchor.replace(' ','_')));
        }
        String english=code==null?"":LanguageEngine.name(code);
        return "https://en.wiktionary.org/wiki/"+encode(title)+(english.isEmpty()||english.equals(code)?"":"#"+encode(english.replace(' ','_')));
    }
    private static String encode(String value){
        try{return URLEncoder.encode(value,"UTF-8").replace("+","%20").replace("%2F","/");}catch(UnsupportedEncodingException e){throw new IllegalStateException(e);}
    }
}
