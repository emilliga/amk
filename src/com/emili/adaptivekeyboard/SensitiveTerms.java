package com.emili.adaptivekeyboard;

import java.util.*;

/**
 * Owner, 1 Dec 2026: origins and meanings never show a racial slur. Wiktionary's etymology for English
 * "good" quoted a racist saying; packs, bundled data and online notes may all carry such text.
 * Pure, so tests/SensitiveTermsTest.java checks it; ios/Shared/SensitiveTerms.swift mirrors it.
 */
final class SensitiveTerms {
    /** The never_target words of docs/sensitive-terms.json. Guardrail G10 fails when the two lists differ. */
    static final List<String> NEVER_TARGET=Collections.unmodifiableList(Arrays.asList("nigger","nigga","niggerboy"));

    /** A paragraph names a term as a whole word (plural s allowed); "niggardly" and other words do not count. */
    static boolean mentions(String text){
        if(text==null)return false;
        int i=0,n=text.length();
        while(i<n){
            int cp=text.codePointAt(i);
            if(!Character.isLetter(cp)){i+=Character.charCount(cp);continue;}
            int start=i;
            while(i<n&&Character.isLetter(text.codePointAt(i)))i+=Character.charCount(text.codePointAt(i));
            String word=text.substring(start,i).toLowerCase(Locale.ROOT);
            for(String term:NEVER_TARGET)if(word.equals(term)||word.equals(term+"s"))return true;
        }
        return false;
    }
    /**
     * Drops every paragraph (line) that mentions a term, keeping the others as written. Returns "" when
     * nothing remains, so the caller shows its usual fallback ("Search on Wiktionary").
     */
    static String clean(String text){
        if(text==null||!mentions(text))return text==null?"":text;
        List<String> kept=new ArrayList<>();
        for(String paragraph:text.split("\n",-1))if(!mentions(paragraph))kept.add(paragraph);
        // A dropped paragraph leaves no run of blank lines behind.
        return String.join("\n",kept).replaceAll("\n[ \t]*(\n[ \t]*)+\n","\n\n").trim();
    }
}
