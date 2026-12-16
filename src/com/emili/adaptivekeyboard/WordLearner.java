package com.emili.adaptivekeyboard;
import java.util.*;

/**
 * Learns words the user types that no dictionary knows (P6 item 6). A word typed letter by
 * letter and committed with a space, punctuation or return is held as pending; it counts
 * once the user moves on (types the next word or leaves the field), and is dropped if they
 * delete back into it. The third counted use returns the word so it can be saved as a
 * personal word. Pure: no Android types, so the rules are unit-tested on the JVM.
 * Counts never leave the device; the map keeps at most {@link #CAPACITY} words.
 */
final class WordLearner {
    static final int THRESHOLD=3, CAPACITY=500, MAX_LENGTH=40;
    private static final class Count{String word;int uses;Count(String w,int u){word=w;uses=u;}}
    private final LinkedHashMap<String,Count> counts=new LinkedHashMap<>();
    /** Committed but not yet counted. */
    private String pending;
    /** Letters typed by key since the last separator; null when the text was not typed here. */
    private String typed;
    private boolean dirty;

    // ---- Pure rules ----

    /** Letters only (apostrophes and hyphens inside), 2-40 long: no digits, @, URLs or emails. */
    static boolean countable(String word){
        if(word==null)return false;
        int length=word.codePointCount(0,word.length());
        if(length<2||length>MAX_LENGTH)return false;
        int letters=0;
        for(int i=0;i<word.length();){
            int c=word.codePointAt(i);i+=Character.charCount(c);
            if(Character.isLetter(c)){letters++;continue;}
            // Devanagari vowel signs and the virama (owner, 1 Dec 2026): marks belong to the letter before them.
            if(WordContext.isLetter(c)&&i-Character.charCount(c)>0)continue;
            if(!joiner(c))return false;
            if(i-Character.charCount(c)==0||i>=word.length())return false; // must start and end with a letter
        }
        return letters>=2;
    }
    static boolean joiner(int c){return c=='\''||c=='’'||c=='-';}
    private static final String CLOSING=".,!?;:…)]}\"”»।॥";
    private static final String OPENING="([{\"'“‘«¿¡";
    /** A space, return or closing punctuation ends the word being typed; digits, @, / and the like do not. */
    static boolean isSeparator(String text){
        if(text==null||text.length()!=1)return false;
        char c=text.charAt(0);
        return Character.isWhitespace(c)||CLOSING.indexOf(c)>=0;
    }
    /** The whitespace-separated token at the end of `before`, without surrounding quotes or brackets. */
    static String token(String before){
        if(before==null)return "";
        int start=before.length();
        while(start>0&&!Character.isWhitespace(before.charAt(start-1)))start--;
        int a=start,b=before.length();
        while(a<b&&(OPENING.indexOf(before.charAt(a))>=0||joiner(before.charAt(a))))a++;
        while(b>a&&(CLOSING.indexOf(before.charAt(b-1))>=0||joiner(before.charAt(b-1))))b--;
        return before.substring(a,b);
    }
    /** The word touching the end of `before`, or "". */
    static String trailingWord(String before){
        if(before==null)return "";
        int start=before.length();
        while(start>0){
            int c=before.codePointBefore(start);
            if(!WordContext.isLetter(c)&&!joiner(c))break;
            start-=Character.charCount(c);
        }
        String word=before.substring(start);
        // Trim joiners at the edges: "rock-" is "rock".
        int a=0,b=word.length();
        while(a<b&&joiner(word.charAt(a)))a++;
        while(b>a&&joiner(word.charAt(b-1)))b--;
        return word.substring(a,b);
    }
    /** "Casa" at the start of a sentence is saved as "casa"; "Zsofi" mid-sentence keeps its capital. */
    static String form(String word,boolean sentenceStart){
        if(!sentenceStart||word.length()<2)return word;
        String rest=word.substring(word.offsetByCodePoints(0,1));
        return Character.isUpperCase(word.codePointAt(0))&&rest.equals(rest.toLowerCase(Locale.ROOT))?word.toLowerCase(Locale.ROOT):word;
    }
    static String key(String word){return word.toLowerCase(Locale.ROOT);}

    // ---- Typing events (all take the text before the cursor before the key's own effect) ----

    /** A letter key. Returns a pending word that now counts, or null. */
    String letter(String text,String before){
        String done=moveOn(before,false);
        String word=trailingWord(before);
        if(word.isEmpty())typed="";
        else if(typed==null||!typed.equals(word))typed=null; // a suggestion or cursor move put this text here
        if(typed!=null)typed+=text;
        return done;
    }
    /** A separator key. Holds the word it ends as pending; returns the previous pending word, if any. */
    String separator(String before){
        String done=moveOn(before,true);
        String word=trailingWord(before);
        // The whole token must be the word: "a@mail" or "v2beta" never counts.
        if(typed!=null&&!word.isEmpty()&&word.equals(typed)&&word.equals(token(before))&&countable(word)){
            String head=before.substring(0,before.length()-word.length());
            pending=form(word,TypingPolicy.sentenceStart(head));
        }
        typed="";
        return done;
    }
    /** A digit, @, / or other symbol: the token is not a plain word. */
    String other(String before){
        String done=moveOn(before,false);
        typed=null;
        return done;
    }
    /**
     * The pending word counts once the user moves on after whitespace. Another closing mark
     * keeps it waiting ("hola," then space); anything else glued to it drops it ("www." + "g").
     */
    private String moveOn(String before,boolean separatorKey){
        if(pending==null)return null;
        if(before!=null&&!before.isEmpty()&&Character.isWhitespace(before.charAt(before.length()-1)))return confirm();
        if(!separatorKey)pending=null;
        return null;
    }
    /** After a deletion: deleting back into the pending word means it was a mistake. */
    void deleted(String beforeNow){
        String word=trailingWord(beforeNow);
        if(!word.isEmpty())pending=null;
        if(typed!=null)typed=typed.startsWith(word)?word:null;
    }
    /** Leaving the field or the keyboard: the pending word counts. */
    String confirm(){String done=pending;pending=null;return done;}
    /** A new field or an unexpected cursor jump. */
    void reset(){typed=null;pending=null;}

    // ---- Counting ----

    /** Counts one use of an unknown word. Returns the word to save on its third use, else null. */
    String count(String word,boolean known){
        if(word==null)return null;
        String k=key(word);
        if(known||!countable(word)){if(counts.remove(k)!=null)dirty=true;return null;}
        Count c=counts.remove(k);
        if(c==null)c=new Count(word,0);
        else if(!word.equals(key(word))||c.word.equals(key(c.word)))c.word=word; // keep a capital once seen mid-sentence
        c.uses++;dirty=true;
        if(c.uses>=THRESHOLD)return c.word;
        counts.put(k,c); // most recent last
        while(counts.size()>CAPACITY){Iterator<String> it=counts.keySet().iterator();it.next();it.remove();}
        return null;
    }
    /** The user removed the word from their list: start its count again from zero. */
    void forget(String word){if(word!=null&&counts.remove(key(word))!=null)dirty=true;}
    void clear(){if(!counts.isEmpty())dirty=true;counts.clear();pending=null;}
    int uses(String word){Count c=counts.get(key(word));return c==null?0:c.uses;}
    int size(){return counts.size();}
    boolean dirty(){return dirty;}

    /** One "uses<TAB>word" line per word, oldest first. */
    String serialize(){
        StringBuilder out=new StringBuilder();
        for(Count c:counts.values())out.append(c.uses).append('\t').append(c.word).append('\n');
        dirty=false;
        return out.toString();
    }
    static WordLearner parse(String data){
        WordLearner learner=new WordLearner();
        if(data==null)return learner;
        for(String line:data.split("\n")){
            int tab=line.indexOf('\t');if(tab<=0)continue;
            try{
                int uses=Integer.parseInt(line.substring(0,tab));String word=line.substring(tab+1);
                if(uses>0&&uses<THRESHOLD&&countable(word))learner.counts.put(key(word),new Count(word,uses));
            }catch(NumberFormatException ignored){}
        }
        while(learner.counts.size()>CAPACITY){Iterator<String> it=learner.counts.keySet().iterator();it.next();it.remove();}
        return learner;
    }
}
