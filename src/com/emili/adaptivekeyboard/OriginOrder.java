package com.emili.adaptivekeyboard;

import java.util.*;

/**
 * Which origin note leads (owner, 1 Dec 2026, before rc41). Pack etymology rows keep no Wiktionary page
 * order: the table is WITHOUT ROWID keyed on the text, and the old shortest-first order put "Coined in
 * reference to…" first for "good", "Clipping of motherfucker." for "mother" and a minced oath for "hang".
 * Without page order, the word's own lineage leads: Wiktionary's etymology tree (main entries), then
 * inherited lineage, borrowings, then coinages, clippings and surnames, and placeholders last; within a
 * tier the fuller note first. Pure; ios/Shared/OriginOrder.swift mirrors it.
 */
final class OriginOrder {
    private static final String[] DERIVED={"Coined","Clipping of","Alteration of","Ellipsis of","Abbreviation of","Shortening of","Short for","Back-formation","Blend of","Acronym","Initialism","Named after","Euphemism","Minced oath","* "};
    /** 0 tree, 1 inherited ("Inherited from", "From", "Morphologically"), 2 borrowed or other, 3 coinage/clipping/surname, 4 placeholder. */
    static int tier(String text){
        String t=text==null?"":text.trim();
        if(t.isEmpty()||t.startsWith("(This etymology is missing"))return 4;
        if(t.startsWith("Etymology tree"))return 0;
        if(t.startsWith("Inherited from")||t.startsWith("From ")||t.startsWith("Morphologically"))return 1;
        for(String prefix:DERIVED)if(t.startsWith(prefix))return 3;
        return 2;
    }
    /** Exact spelling first ("good" before "Good"), then tier, then the longer note, then text for a stable order. */
    static Comparator<String[]> byWordAndText(String typed){
        return (a,b)->{
            boolean x=a[0].equals(typed),y=b[0].equals(typed);
            if(x!=y)return x?-1:1;
            int t=Integer.compare(tier(a[1]),tier(b[1]));if(t!=0)return t;
            int l=Integer.compare(b[1].length(),a[1].length());return l!=0?l:a[1].compareTo(b[1]);
        };
    }
    /** Rows are {word, text, source_word}; returns the first {@code limit} in display order. */
    static List<String[]> order(List<String[]> rows,String typed,int limit){
        List<String[]> out=new ArrayList<>(rows);out.sort(byWordAndText(typed));
        return out.size()>limit?new ArrayList<>(out.subList(0,limit)):out;
    }
}
