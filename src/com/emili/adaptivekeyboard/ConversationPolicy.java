package com.emili.adaptivekeyboard;
import java.util.*;
/** Narrow, explainable hints. Ambiguous cases always retain selectable alternatives. */
public final class ConversationPolicy {
    public static String preferredConcept(String language,String word,String before,String after){
        if(!language.equals("es")||!LanguageEngine.fold(word).equals("bastante"))return "";
        String context=LanguageEngine.fold(before).trim(),next=LanguageEngine.fold(after).trim();
        if(context.matches("(?s).*(?:tengo|tienes|tenemos|hay|tienen|tenia|tendre)\\s+bastante\\s*"))return "enough";
        if(next.matches("(?:bueno|buena|bien|mal|lejos|cerca|cansado|cansada|grande)(?:\\b.*)?"))return "quite";
        return "";
    }
    public static boolean validSelection(String word){
        if(word.isEmpty()||word.startsWith(" ")||word.endsWith(" ")||word.contains("  "))return false;
        boolean letter=false;for(int i=0;i<word.length();){int cp=word.codePointAt(i);i+=Character.charCount(cp);if(Character.isLetter(cp))letter=true;else if(Character.getType(cp)!=Character.NON_SPACING_MARK&&cp!=32&&cp!=39&&cp!=0x2019&&cp!=45)return false;}return letter;
    }
    public static boolean commonShared(int rank,int best){return rank<=5000&&(long)rank<=Math.max(300L,3L*best);}
}
