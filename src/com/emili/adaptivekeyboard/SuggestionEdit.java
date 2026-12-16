package com.emili.adaptivekeyboard;
/** Explicit suggestion spacing, including existing separators and identifier fields. */
public final class SuggestionEdit {
    public final int before,after;public final String text;public final boolean automaticSpace;
    private SuggestionEdit(int b,int a,String t,boolean s){before=b;after=a;text=t;automaticSpace=s;}
    public static SuggestionEdit plan(String before,String selected,String after,String expected,String word,boolean prose){
        if(expected.isEmpty()||word.isEmpty()||!selected.isEmpty()||!before.endsWith(expected))return null;
        int start=before.length()-expected.length();
        if(start>0&&WordContext.isLetter(before.codePointBefore(start)))return null;
        if(!after.isEmpty()&&(Character.isDigit(after.codePointAt(0))||WordContext.isLetter(after.codePointAt(0))))return null;
        // Consume one existing ASCII space so typing continues after it. Other separators stay put.
        boolean space=prose&&(after.isEmpty()||after.startsWith(" "));
        return new SuggestionEdit(expected.length(),space&&after.startsWith(" ")?1:0,word+(space?" ":""),space);
    }
    public static boolean closingPunctuation(String value){return value.length()==1&&",.!?:;)]}»”।॥".contains(value);}
}
