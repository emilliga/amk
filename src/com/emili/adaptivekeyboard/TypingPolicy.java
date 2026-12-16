package com.emili.adaptivekeyboard;
/** Android input-type values from InputType; pure so field decisions can be regression-tested. */
public final class TypingPolicy {
    private static final int TEXT=1, NUMBER=2, CLASS_MASK=15, VARIATION_MASK=4080;
    public static String sourceLanguage(String personalEnglish,String preferred,String detected){
        return personalEnglish!=null&&!personalEnglish.trim().isEmpty()&&preferred!=null?preferred:detected;
    }
    public static boolean password(int type){
        int cls=type&CLASS_MASK,v=type&VARIATION_MASK;
        return cls==TEXT&&(v==128||v==144||v==224)||cls==NUMBER&&v==16;
    }
    public static boolean suggestions(int type){return (type&CLASS_MASK)==TEXT&&!password(type);}
    /** EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING: incognito tabs and private fields ask not to be remembered or shared. */
    private static final int NO_PERSONALIZED_LEARNING=0x1000000;
    public static boolean personalizedLearning(int imeOptions){return (imeOptions&NO_PERSONALIZED_LEARNING)==0;}
    /** Cloud phrase translation sends text off the device: plain text fields only, never password, incognito, URL or email fields. */
    public static boolean cloudAllowed(int type,int imeOptions){
        int v=type&VARIATION_MASK;
        return suggestions(type)&&personalizedLearning(imeOptions)&&v!=16&&v!=32&&v!=208;
    }
    /** Learning new words (P6 item 6): plain text fields only, never password, incognito, URL or email fields. */
    public static boolean wordLearning(int type,int imeOptions){return cloudAllowed(type,imeOptions);}
    public static boolean autoCapitalization(int type){
        int v=type&VARIATION_MASK;
        return suggestions(type)&&v!=16&&v!=32&&v!=208;
    }
    public static boolean sentenceStart(String before){
        if(before==null)return false;
        int end=before.length();
        while(end>0){
            int c=before.codePointBefore(end);
            if(c=='\n'||c=='\r')return true;
            if(Character.isWhitespace(c)||"\"'”’)]}([{¿¡".indexOf(c)>=0){end-=Character.charCount(c);continue;}
            return c=='.'||c=='!'||c=='?';
        }
        return true;
    }
    public static boolean capitalize(String before,String after,int cursor,int type){
        if(before==null)return false;
        // Some editors expose an empty left context for a nonzero cursor.
        // A right-hand word also means we are editing within existing text.
        if(before.isEmpty()&&(cursor!=0||after!=null&&!after.isEmpty()&&Character.isLetter(after.codePointAt(0))))return false;
        return sentenceStart(before);
    }
}
