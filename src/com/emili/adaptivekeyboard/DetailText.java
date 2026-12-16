package com.emili.adaptivekeyboard;
import java.util.Locale;
final class DetailText {
    static String meaning(String value,String language){
        String text=value.trim();if(text.isEmpty())return text;
        int first=text.codePointAt(0),end=Character.charCount(first);
        return "- "+text.substring(0,end).toUpperCase(Locale.forLanguageTag(language))+text.substring(end)+(text.endsWith(".")?"":".");
    }
    static String identity(String value){return value.trim().replaceAll("\\s+"," ").toLowerCase(Locale.ROOT);}
    static String etymology(String value){return etymology(value,"Etymology");}
    static String etymology(String value,String heading){
        int marker=value.lastIndexOf('▲');if(marker<0)return value;
        String tree=value.substring(0,marker).trim(),description=value.substring(marker+1).trim();
        return description+(tree.isEmpty()?"":"\n\n"+heading+"\n"+tree);
    }
    static String etymology(String value,String heading,String code,String word){
        // Pinned notes mark the end of the ancestry with their own headword line.
        // Match that boundary, rather than guessing where prose starts by punctuation.
        String prefix="Etymology tree\n",last="\n"+Locale.forLanguageTag(code).getDisplayLanguage(Locale.ENGLISH)+" "+word+"\n";
        int boundary=value.indexOf(last);
        if(value.startsWith(prefix)&&boundary>=prefix.length()){
            int end=boundary+last.length()-1;String prose=value.substring(end+1).trim();
            if(!prose.isEmpty())return prose+"\n\n"+heading+"\n"+value.substring(prefix.length(),end).trim();
        }
        return etymology(value,heading);
    }
    static String wordAt(String text,int offset){
        if(offset<0||offset>=text.length())return "";
        if(Character.isLowSurrogate(text.charAt(offset))&&offset>0)offset--;
        if(!letter(text.codePointAt(offset)))return "";
        int start=offset,end=offset;
        while(start>0&&part(text.codePointBefore(start)))start-=Character.charCount(text.codePointBefore(start));
        while(end<text.length()&&part(text.codePointAt(end)))end+=Character.charCount(text.codePointAt(end));
        while(start<end&&!letter(text.codePointAt(start)))start+=Character.charCount(text.codePointAt(start));
        while(end>start&&!letter(text.codePointBefore(end))&&Character.getType(text.codePointBefore(end))!=Character.NON_SPACING_MARK)end-=Character.charCount(text.codePointBefore(end));
        return text.substring(start,end);
    }
    private static boolean letter(int c){return Character.isLetter(c)&&Character.UnicodeBlock.of(c)!=Character.UnicodeBlock.EGYPTIAN_HIEROGLYPHS;}
    private static boolean part(int c){return letter(c)||Character.getType(c)==Character.NON_SPACING_MARK||c=='’'||c=='\''||c=='-';}
}
