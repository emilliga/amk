package com.emili.adaptivekeyboard;

/**
 * The tutorial's script (owner, 1 Dec 2026: "keep our signature phrase as the example"). Pure, so tests check
 * it against tests/fixtures/tutorial-timeline.json; ios/Shared/TutorialTimeline.swift follows the same script.
 * Positions are milliseconds on the slider; {@link #t} maps them to the script's own clock, which shortens
 * deleting to 0.6 s and retyping to 0.9 s.
 */
final class TutorialTimeline {
    static final String PHRASE="Every word opens a new world",WORD="world";
    static final long END=34000;
    static long t(long position){
        position=Math.max(0,Math.min(END,position));
        return position<15000?position:position<15600?15000+(position-15000)*2000/600:position<16500?17000+(position-15600)*3500/900:position+4000;
    }
    static String caption(long t){
        return t<1600?"Switch to AMK":t<6800?"Type in your languages":t<15000?"Tap a word to explore":t<21500?"Type in your languages":t<30000?"Tap the owl to translate the whole phrase":t<34000?"Words translate automatically":t<38000?"Tap lion or feathers to switch":"Ready to type";
    }
    static boolean standard(long t){return t<1600;}
    /** The word's meaning and etymology panel; from 12 s it explores the word "etymology" itself. */
    static boolean details(long t){return t>=7500&&t<15000;}
    static boolean exploring(long t){return t>=12000&&t<15000;}
    /** The lion/feathers meanings panel; feathers (synonyms) from 36 s. */
    static boolean meanings(long t){return t>=34000&&t<38000;}
    static boolean synonyms(long t){return t>=36000;}
    /** The Owl's language bar is open (the user is choosing where the phrase goes). */
    static boolean owlBar(long t){return t>=22900&&t<26800;}
    /** The message shows the phrase's translation. */
    static boolean translated(long t){return t>=26800&&t<30000;}
    private static int wordAt(){return Math.max(0,PHRASE.indexOf(WORD));}
    private static int pauseAt(){return Math.min(PHRASE.length(),wordAt()+WORD.length());}
    /** Phrase characters typed so far (before the delete-and-retype beat). */
    static int typed(long t){
        int pause=pauseAt();
        return t<1800?0:t<5000?(int)((pause-1)*Math.min(1,(t-1800)/3000f)):t<5800?Math.max(0,pause-1):t<11500?pause:pause+(int)((PHRASE.length()-pause)*Math.min(1,(t-11500)/4400f));
    }
    /** What the message field shows: the typed phrase, the retyped word, or the translation. */
    static String shown(long t,String translation){
        String before=PHRASE.substring(0,wordAt());
        if(t>=15000&&t<17000)return before+WORD.substring(0,Math.max(0,WORD.length()-(int)((t-15000)*WORD.length()/1800f)));
        if(t>=17000&&t<20500)return before+WORD.substring(0,Math.min(WORD.length(),(int)((t-17000)*WORD.length()/3000f)));
        if(t>=20500&&t<26800)return PHRASE;
        if(translated(t))return translation;
        return PHRASE.substring(0,Math.min(PHRASE.length(),typed(t)));
    }
    /** The key being pressed while typing, "⌫" while deleting, or "" (lower case; " " is "space"). */
    static String pressed(long t){
        if(t>=15000&&t<17000)return "⌫";
        String c;
        if(t>=17000&&t<20500)c=String.valueOf(WORD.charAt(Math.min(WORD.length()-1,(int)((t-17000)*WORD.length()/3000f))));
        else if(t>=1800&&t<5000)c=String.valueOf(PHRASE.charAt(Math.min(PHRASE.length()-1,typed(t))));
        else return "";
        c=c.toLowerCase(java.util.Locale.ROOT);
        return c.equals(" ")?"space":c;
    }
}
