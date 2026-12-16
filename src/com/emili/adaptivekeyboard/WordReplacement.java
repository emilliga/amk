package com.emili.adaptivekeyboard;
/** Validate the visible word again at tap time; preserve trailing spaces/punctuation. */
public final class WordReplacement {
    public static final class Edit {
        public final int deleteBefore,deleteAfter;public final String insert,word;public final boolean selection;
        Edit(int count,String insert,String word,boolean selection){this(count,0,insert,word,selection);}
        Edit(int count,int after,String insert,String word,boolean selection){this.deleteBefore=count;this.deleteAfter=after;this.insert=insert;this.word=word;this.selection=selection;}
    }
    public static Edit plan(String before,String selected,String after,String expected,String replacement){
        return plan(before,selected,after,expected,replacement,false);
    }
    public static Edit plan(String before,String selected,String after,String expected,String replacement,boolean sentenceCase){
        return plan(before,selected,after,expected,replacement,sentenceCase,true);
    }
    public static Edit plan(String before,String selected,String after,String expected,String replacement,boolean sentenceCase,boolean preserveCase){return plan(before,selected,after,expected,replacement,sentenceCase,preserveCase,null);}
    public static Edit plan(String before,String selected,String after,String expected,String replacement,boolean sentenceCase,boolean preserveCase,String language){
        if(expected.isEmpty()||replacement.isEmpty())return null;
        if(selected.isEmpty()&&!after.isEmpty()&&WordContext.isLetter(after.codePointAt(0))){
            String left=LanguageEngine.prefix(before),whole=WordContext.atCursor(before,after);
            if(!whole.equals(expected))return null;
            String context=before.substring(0,before.length()-left.length());int right=whole.length()-left.length();
            if(!context.isEmpty()&&(Character.isLetterOrDigit(context.codePointBefore(context.length()))||context.endsWith("_")))return null;
            if(after.length()>right&&(Character.isDigit(after.codePointAt(right))||after.charAt(right)=='_'))return null;
            replacement=cased(replacement,expected,context,sentenceCase,preserveCase,language);
            return new Edit(left.length(),right,replacement,replacement,false);
        }
        if(!after.isEmpty()&&(WordContext.isLetter(after.codePointAt(0))||Character.isDigit(after.codePointAt(0))))return null;
        if(!selected.isEmpty()){
            if(!selected.trim().equals(expected))return null;
            if(!before.isEmpty()&&WordContext.isLetter(before.codePointBefore(before.length())))return null;
            int start=selected.indexOf(expected),end=start+expected.length();
            replacement=cased(replacement,expected,before+selected.substring(0,start),sentenceCase,preserveCase,language);
            return new Edit(0,selected.substring(0,start)+replacement+selected.substring(end),replacement,true);
        }
        String current=expected;
        int end=matchingEnd(before,expected);
        if(end<0||!before.substring(end-expected.length(),end).equals(expected))return null;
        String suffix=before.substring(end);
        for(int i=0;i<suffix.length();i++)if(Character.isLetterOrDigit(suffix.charAt(i)))return null;
        replacement=cased(replacement,expected,before.substring(0,end-current.length()),sentenceCase,preserveCase,language);
        int delete=current.length()+suffix.length();
        if(!suffix.isEmpty()&&!replacement.isEmpty()&&SuggestionEdit.closingPunctuation(replacement.substring(replacement.length()-1))&&suffix.charAt(0)==replacement.charAt(replacement.length()-1))suffix=suffix.substring(1);
        return new Edit(delete,replacement+suffix,replacement,false);
    }
    public static int matchingEnd(String before,String expected){
        if(expected.isEmpty())return -1;
        for(int end=before.length();end>=expected.length();){
            int start=end-expected.length();
            if(before.substring(start,end).equalsIgnoreCase(expected)&&(start==0||!WordContext.isLetter(before.codePointBefore(start))))return end;
            int cp=before.codePointBefore(end);if(Character.isLetterOrDigit(cp))break;end-=Character.charCount(cp);
        }return -1;
    }
    private static String cased(String value,String original,String context,boolean sentenceCase,boolean preserveCase,String language){
        java.util.Locale locale="tr".equals(language)?java.util.Locale.forLanguageTag("tr"):java.util.Locale.ROOT;
        if(preserveCase&&original.length()>1&&original.equals(original.toUpperCase(java.util.Locale.ROOT)))return value.toUpperCase(locale);
        if(preserveCase&&Character.isUpperCase(original.codePointAt(0))||sentenceCase&&TypingPolicy.sentenceStart(context)){
            int first=Character.charCount(value.codePointAt(0));return value.substring(0,first).toUpperCase(locale)+value.substring(first);
        }
        return value;
    }
}
