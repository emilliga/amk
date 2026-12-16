package com.emili.adaptivekeyboard;
/** UTF-16 length of a final letter/emoji cluster, including ZWJ and flag sequences. */
public final class DeletionUnit {
    /** Include trailing separators, then one complete token, preserving Unicode clusters. */
    public static int wordLength(String before){
        int end=before.length();
        while(end>0&&(Character.isWhitespace(before.codePointBefore(end))||Character.isSpaceChar(before.codePointBefore(end))))end-=length(before.substring(0,end));
        while(end>0&&!Character.isWhitespace(before.codePointBefore(end))&&!Character.isSpaceChar(before.codePointBefore(end)))end-=length(before.substring(0,end));
        return before.length()-end;
    }
    private static boolean extend(int c){int t=Character.getType(c);return t==Character.NON_SPACING_MARK||t==Character.COMBINING_SPACING_MARK||t==Character.ENCLOSING_MARK||c>=0x1F3FB&&c<=0x1F3FF||c>=0xE0020&&c<=0xE007F;}
    private static boolean regional(int c){return c>=0x1F1E6&&c<=0x1F1FF;}
    public static int length(String before){
        if(before.isEmpty())return 0;int end=before.length(),start=end,c=before.codePointBefore(start);
        // Devanagari (owner, 1 Dec 2026): a vowel sign, virama or nukta goes alone, so कि becomes क.
        if(Devanagari.mark(c))return Character.charCount(c);
        if(regional(c)){
            int count=0,p=start;while(p>0&&regional(before.codePointBefore(p))){p-=Character.charCount(before.codePointBefore(p));count++;}
            return Math.min(count%2==0?4:2,end);
        }
        do{
            while(start>0&&extend(before.codePointBefore(start)))start-=Character.charCount(before.codePointBefore(start));
            if(start>0)start-=Character.charCount(before.codePointBefore(start));
            if(start>0&&before.codePointBefore(start)==0x200D){start--;continue;}break;
        }while(start>0);
        if(c=='\n'&&start>0&&before.charAt(start-1)=='\r')start--;
        return end-start;
    }
}
