package com.emili.adaptivekeyboard;
/** Locate a completed word without losing trailing spaces or punctuation. */
public final class WordContext {
    public static String atCursor(String before,String after){
        String left=LanguageEngine.prefix(before);int end=0;
        while(end<after.length()){int cp=after.codePointAt(end);if(!isLetter(cp)&&cp!='\''&&cp!=0x2019&&cp!='-')break;end+=Character.charCount(cp);}
        return left+after.substring(0,end);
    }
    public static String lastWord(String before){
        int end=before.length();
        while(end>0&&!isLetter(before.codePointBefore(end)))end-=Character.charCount(before.codePointBefore(end));
        int start=end;
        while(start>0){int cp=before.codePointBefore(start);if(!isLetter(cp)&&cp!='\''&&cp!=0x2019&&cp!='-')break;start-=Character.charCount(cp);}
        while(start<end&&before.charAt(start)=='-')start++;
        return before.substring(start,end);
    }
    public static boolean isLetter(int cp){return Character.isLetter(cp)||Character.getType(cp)==Character.NON_SPACING_MARK||Character.getType(cp)==Character.COMBINING_SPACING_MARK;}
    /**
     * The typed text a multi-word suggestion replaces: the longest ending of {@code before} (3+ characters, not
     * starting inside a word) that the suggestion begins with. Spaces are ignored, so a missing-space correction
     * ("Holacomo" → "Hola como", owner, 8 Dec 2026) replaces what was typed. Mirrors ConversationLexicon.swift.
     */
    public static String phrasePrefix(String before,String word){
        String target=LanguageEngine.fold(word).replace(" ","");
        for(int start=Math.max(0,before.length()-word.length());start<before.length();start++){
            if(start>0&&isLetter(before.codePointBefore(start)))continue;
            String suffix=before.substring(start),typed=LanguageEngine.fold(suffix).replace(" ","");
            if(suffix.length()>=3&&!typed.isEmpty()&&target.startsWith(typed))return suffix;
        }return "";
    }
}
