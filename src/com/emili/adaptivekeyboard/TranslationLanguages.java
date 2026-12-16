package com.emili.adaptivekeyboard;

import java.util.*;

/**
 * Pack language codes for the two translators (owner, 1 Dec 2026: "translate to chinese or latin … doesn't translate").
 * ML Kit knows Chinese only as "zh", which writes Simplified, and has no Latin; it returned no language for
 * zh-Hans, zh-Hant and la, so the Owl stopped with "Choose supported source and target languages." Google Cloud
 * Translation, through the AMK gateway, has Latin and both Chinese scripts (the gateway maps them to zh-CN/zh-TW).
 */
final class TranslationLanguages {
    /** The languages ML Kit's on-device translator offers (TranslateLanguage), by its own tags. */
    private static final Set<String> ML_KIT=new HashSet<>(Arrays.asList("af","ar","be","bg","bn","ca","cs","cy","da","de","el","en","eo","es","et","fa","fi","fr","ga","gl","gu","he","hi","hr","ht","hu","id","is","it","ja","ka","kn","ko","lt","lv","mk","mr","ms","mt","nl","no","pl","pt","ro","ru","sk","sl","sq","sv","sw","ta","te","th","tl","tr","uk","ur","vi","zh"));

    /** ML Kit tag to read text in this pack language, or null. Traditional Chinese input reads as Chinese. */
    static String onDeviceSource(String code){
        String tag=base(code);
        return tag!=null&&ML_KIT.contains(tag)?tag:null;
    }
    /** ML Kit tag to write this pack language, or null: ML Kit writes only Simplified Chinese, and no Latin. */
    static String onDeviceTarget(String code){
        if("zh-Hant".equals(code))return null;
        return onDeviceSource(code);
    }
    private static String base(String code){
        if(code==null||code.isEmpty())return null;
        if(code.startsWith("zh"))return "zh";
        if(code.startsWith("ja"))return "ja";
        if(code.equals("nb"))return "no"; // ML Kit names Norwegian "no"
        return code;
    }
    /** The pack languages the AMK gateway accepts (services/phrase-translation/server.mjs `languages`). */
    static final List<String> CLOUD=Collections.unmodifiableList(Arrays.asList("en","es","de","fr","it","hu","pt","tr","ru","pl","nl","cs","el","la","zh-Hans","zh-Hant","ja","hi","sa","vi","ar","sv","nb","da","is","ca","th","nah","yua","quc","id","uk","qu","gn","ur","ko","bn"));
    static String cloud(String code){
        if(code==null)return null;
        String c=code.startsWith("ja")?"ja":code;
        return CLOUD.contains(c)?c:null;
    }
    /**
     * A full sentence for when neither translator can produce this target, named in the phone's language by
     * the caller. Null when on-device translation can do it, or cloud translation is on and can.
     */
    static final String SANSKRIT="Sanskrit isn't available for on-device translation. Turn on Allow cloud translation in AMK to translate Sanskrit.";
    static String unavailable(String source,String target,boolean cloudOn){
        boolean local=onDeviceSource(source)!=null&&onDeviceTarget(target)!=null;
        boolean online=cloud(source)!=null&&cloud(target)!=null;
        if(local||(online&&cloudOn))return null;
        // ML Kit has no Sanskrit (owner, 1 Dec 2026): say so by name, and that the cloud translator has it.
        if("sa".equals(source)||"sa".equals(target))return SANSKRIT;
        if(online)return "This language needs cloud translation. Turn on Allow cloud translation in AMK to translate into it.";
        return "This language can't be translated on this phone yet.";
    }
}
