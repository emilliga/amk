package com.emili.adaptivekeyboard;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.util.Arrays;

/**
 * How often one Chinese character follows another (assets/chinese-pairs.tsv, built by scripts/build-chinese-pairs.py from
 * Tatoeba's Mandarin sentences). Owner, 11 Dec 2026: "xiang" after 我 offered 向 before 想; 我想 is in 1,099 sentences,
 * 我向 in 45. Kept as two sorted arrays (about 56,000 pairs, under 1 MB) and binary-searched. Mirrors ChinesePairs (iOS).
 */
final class ChinesePairs {
    static final ChinesePairs NONE=new ChinesePairs(new long[0],new int[0]);
    private final long[] keys;private final int[] counts;
    private ChinesePairs(long[] keys,int[] counts){this.keys=keys;this.counts=counts;}

    static long key(int first,int second){return ((long)first<<21)|second;}

    /** Reads "<char><char>\t<count>" lines, sorted by code points as the build writes them; anything else is skipped. */
    static ChinesePairs read(Reader source) throws IOException {
        long[] k=new long[65536];int[] c=new int[65536];int n=0;long last=-1;
        BufferedReader in=new BufferedReader(source);
        for(String line;(line=in.readLine())!=null;){
            int tab=line.indexOf('\t');if(tab<0)continue;
            String pair=line.substring(0,tab);if(pair.codePointCount(0,pair.length())!=2)continue;
            int a=pair.codePointAt(0),b=pair.codePointAt(Character.charCount(a));long key=key(a,b);
            if(key<=last)continue;
            int count;try{count=Integer.parseInt(line.substring(tab+1).trim());}catch(NumberFormatException e){continue;}
            if(n==k.length){k=Arrays.copyOf(k,n*2);c=Arrays.copyOf(c,n*2);}
            k[n]=key;c[n]=count;n++;last=key;
        }
        return new ChinesePairs(Arrays.copyOf(k,n),Arrays.copyOf(c,n));
    }

    /** Sentences in which second follows first; 0 when either is not a character or the pair is rare. */
    int count(int first,String word){
        if(first<0||word==null||word.isEmpty())return 0;
        int i=Arrays.binarySearch(keys,key(first,word.codePointAt(0)));return i<0?0:counts[i];
    }

    int size(){return keys.length;}

    /** The last character before the composition when it is a Hanzi, else -1 (no context). */
    static int previous(String before){
        if(before==null||before.isEmpty())return -1;
        int c=before.codePointBefore(before.length());
        return Character.UnicodeScript.of(c)==Character.UnicodeScript.HAN?c:-1;
    }
}
