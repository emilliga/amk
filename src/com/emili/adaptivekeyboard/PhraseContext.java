package com.emili.adaptivekeyboard;
/** Bounded draft capture with an exact snapshot to guard replacement. */
public final class PhraseContext {
    static final int CONTEXT_LIMIT=2048;
    static final class Undo {
        final String before,after,original;
        final int translatedLength;
        /** A sentence inside a long note: undo deletes the translation before the cursor and puts the sentence back. */
        final boolean partial;
        Undo(String before,String after,String original,int translatedLength){this(before,after,original,translatedLength,false);}
        Undo(String before,String after,String original,int translatedLength,boolean partial){
            this.before=before;this.after=after;this.original=original;this.translatedLength=translatedLength;this.partial=partial;
        }
        boolean matches(String before,String after,String selected){return this.before.equals(before)&&this.after.equals(after)&&(selected==null||selected.isEmpty());}
    }
    public final String text,before,after,selection;
    private final String original,leading,trailing;
    /** The sentence around the cursor in a note too long to translate whole: head before the cursor, tail after. */
    final boolean partial;final int headLength,tailLength;
    private PhraseContext(String before,String after,String selection,String original,int start,int end){
        this.before=before;this.after=after;this.selection=selection;this.original=original;
        text=original.substring(start,end);leading=original.substring(0,start);trailing=original.substring(end);
        partial=false;headLength=0;tailLength=0;
    }
    private PhraseContext(String before,String after,String head,String tail){
        this.before=before;this.after=after;selection="";original=head+tail;text=original;leading="";trailing="";
        partial=true;headLength=head.length();tailLength=tail.length();
    }
    public static PhraseContext capture(String before,String after,String selected){
        if(before==null||after==null)return null;
        String selection=selected==null?"":selected;
        if(before.length()>=CONTEXT_LIMIT||after.length()>=CONTEXT_LIMIT)return selection.isEmpty()?sentence(before,after):null;
        if(selection.length()>=CONTEXT_LIMIT)return null;
        String raw=before+selection+after;int start=0,end=raw.length();
        while(start<end&&Character.isWhitespace(raw.charAt(start)))start++;
        while(end>start&&Character.isWhitespace(raw.charAt(end-1)))end--;
        if(!valid(raw.substring(start,end)))return selection.isEmpty()&&end-start>1000?sentence(before,after):null;
        return new PhraseContext(before,after,selection,raw,start,end);
    }
    private static boolean sentenceEnd(char c){return c=='.'||c=='!'||c=='?'||c=='。'||c=='！'||c=='？'||c=='\n';}
    /**
     * Owner, 9 Dec 2026: a long note showed "Select the text you want to translate" instead of translating. Past
     * 1000 characters the Owl translates the sentence around the cursor; just after a full stop, the sentence just
     * written. A line break also ends a sentence. Mirrors PhraseEditing.sentenceSpan (iOS).
     */
    static PhraseContext sentence(String before,String after){
        int stop=before.length();
        while(stop>0&&Character.isWhitespace(before.charAt(stop-1))&&before.charAt(stop-1)!='\n')stop--;
        int spaced=stop;
        while(stop>0&&before.charAt(stop-1)!='\n'&&sentenceEnd(before.charAt(stop-1)))stop--;
        boolean ended=stop<spaced;
        if(!ended)stop=before.length();
        int start=stop;
        while(start>0&&!sentenceEnd(before.charAt(start-1)))start--;
        while(start<before.length()&&Character.isWhitespace(before.charAt(start)))start++;
        String head=before.substring(start);
        StringBuilder tail=new StringBuilder();
        if(!ended)for(int i=0;i<after.length();i++){char c=after.charAt(i);if(c=='\n')break;tail.append(c);if(sentenceEnd(c))break;}
        String text=head+tail;
        return valid(text)?new PhraseContext(before,after,head,tail.toString()):null;
    }
    /** The undo step for a translated sentence: the text around the cursor right after it, read back from the field. */
    Undo sentenceUndo(String inserted,String beforeNow,String afterNow){
        if(beforeNow==null||afterNow==null||!beforeNow.endsWith(inserted))return null;
        return new Undo(beforeNow,afterNow,original,inserted.length(),true);
    }
    /** What replaces the sentence: the translation, keeping the spaces that followed the sentence. */
    String sentenceReplacement(String translated){
        int end=original.length();while(end>0&&Character.isWhitespace(original.charAt(end-1)))end--;
        String spaces=original.substring(end);
        return spaces.isEmpty()||(!translated.isEmpty()&&Character.isWhitespace(translated.charAt(translated.length()-1)))?translated:translated+spaces;
    }
    /**
     * A phrase: at least two letters and two words. Chinese and Japanese write a phrase without spaces (owner, rc43:
     * "the owl disapears after the phrase is in chinese"), so Hanzi or kana count as a phrase on their own.
     */
    static boolean valid(String value){
        if(value.length()>1000||value.codePoints().filter(Character::isLetter).count()<2)return false;
        return value.trim().split("\\s+").length>=2||HanText.hasHan(value)||HanText.hasKana(value);
    }
    public boolean matches(String b,String a,String s){return before.equals(b)&&after.equals(a)&&selection.equals(s==null?"":s);}
    int length(){return original.length();}
    String replacement(String translated){return leading+translated+trailing;}
    Undo undoFor(String translated,Undo previous){
        String inserted=replacement(translated);
        if(inserted.length()>=CONTEXT_LIMIT)return null;
        String restore=previous!=null&&previous.matches(before,after,selection)?previous.original:original;
        return new Undo(inserted,"",restore,inserted.length());
    }
    public static String lastWord(String text){String[] words=text.trim().split("\\s+");return words.length==0?text:words[words.length-1];}
}
