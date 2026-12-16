package com.emili.adaptivekeyboard;

import java.util.Locale;

/**
 * Read-aloud rules (owner, 28 Nov 2026; 1 Dec 2026): the speaker beside the owl reads all the text in the
 * field in its detected language, or the translated phrase once there is one.
 * Pure (no Android types) so tests/KeyboardFeaturesTest.java checks them.
 */
final class SpeechPolicy {
    /** TextToSpeech.setLanguage results below zero (LANG_MISSING_DATA -1, LANG_NOT_SUPPORTED -2) mean no voice. */
    static boolean voiceAvailable(int setLanguageResult){return setLanguageResult>=0;}
    /** BCP 47 tag for a language code; Portuguese reads as Brazilian, as in the rest of AMK. */
    static String localeTag(String code){
        if(code==null||code.isEmpty())return "en";
        if(code.equals("pt"))return "pt-BR";
        if(code.startsWith("zh-"))return code.equals("zh-Hant")?"zh-TW":"zh-CN";
        if(code.startsWith("ja"))return "ja";
        return code;
    }
    static Locale locale(String code){return Locale.forLanguageTag(localeTag(code));}
    /**
     * Owner, 1 Dec 2026: one speaker, beside the Owl, never in the meanings panel. It shows while the field has
     * text it can read ("The speaker icon should say all the text writen in the text box") or a translation
     * can be restored.
     */
    static boolean showSpeaker(boolean translation,String field){
        return translation||!text(field).isEmpty();
    }
    /** The whole field as the keyboard can read it: before the cursor, the selection, after it. */
    static String field(String before,String selected,String after){
        return (before==null?"":before)+(selected==null?"":selected)+(after==null?"":after);
    }
    /** At most this many characters are read: Android's TextToSpeech input limit (getMaxSpeechInputLength). */
    static final int MAX_LENGTH=4000;
    /** Text to read, or "" when there is nothing to say. */
    static String text(String value){
        if(value==null)return "";
        String text=value.replaceAll("\\s+"," ").trim();
        return text.length()>MAX_LENGTH?text.substring(0,MAX_LENGTH):text;
    }
}
