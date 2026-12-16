package com.emili.adaptivekeyboard;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.function.Function;

/**
 * language-packs-v7 (owner, 1 Dec 2026: "Enrich extensively and accurattely our etymologies in all the languages,
 * include personal names and names of countries, cities, etc."). Two optional tables, which v6 packs lack:
 * origin_editions(language, folded, text_hash, edition, position) names the Wiktionary edition of each etymologies
 * row and its place on that edition's page, and name_origins(language, folded, name, kind, text, edition, position)
 * holds proper-name origins apart from common words. The schema is the one P4 published in language-packs-v7
 * (scripts/patch-etymology-packs.py on claude/etymology-enrichment, 53bdb18). Pure; ios/Shared/OriginEditions.swift mirrors it.
 */
final class OriginEditions {
    static final String EDITIONS="origin_editions",NAMES="name_origins";
    static final String EDITION_COLUMNS="language,folded,text_hash,edition,position",NAME_COLUMNS="language,folded,name,kind,text,edition,position";
    /** P4's own CREATE statements, so the copy into Android's merged dictionary keeps every column. */
    static final String CREATE_EDITIONS="CREATE TABLE IF NOT EXISTS origin_editions(language TEXT,folded TEXT,text_hash TEXT,edition TEXT,position INTEGER, PRIMARY KEY(language,folded,text_hash)) WITHOUT ROWID";
    static final String CREATE_NAMES="CREATE TABLE IF NOT EXISTS name_origins(language TEXT,folded TEXT,name TEXT,kind TEXT,text TEXT,edition TEXT,position INTEGER, PRIMARY KEY(language,folded,name,edition,text)) WITHOUT ROWID";
    static final String INDEX_NAMES="CREATE INDEX IF NOT EXISTS name_origin_lookup ON name_origins(language,folded)";
    /** The lookups both apps run; an unknown position (NULL) reads as -1. */
    static final String EDITION_QUERY="SELECT text_hash,edition,IFNULL(position,-1) FROM origin_editions WHERE language=? AND folded=? LIMIT 256";
    static final String NAME_QUERY="SELECT name,text,kind,edition,IFNULL(position,-1) FROM name_origins WHERE language=? AND folded=? LIMIT 32";
    /** text_hash: the first 16 hex digits of the SHA-256 of the etymologies row's UTF-8 text, lower case. */
    static final int TEXT_HASH_DIGITS=16;
    /** Name origins shown on one card. */
    static final int NAME_LIMIT=3;
    private OriginEditions(){}

    /** Lower-case SHA-256 hex of the row's text (UTF-8). */
    static String sha(String text){
        try{
            byte[] digest=MessageDigest.getInstance("SHA-256").digest((text==null?"":text).getBytes(StandardCharsets.UTF_8));
            StringBuilder out=new StringBuilder();for(byte b:digest)out.append(String.format("%02x",b&0xff));return out.toString();
        }catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
    /** P4's text_hash for a text: the first 16 hex digits of its SHA-256. */
    static String textHash(String text){return sha(text).substring(0,TEXT_HASH_DIGITS);}
    /** A stored text_hash names this text: P4's 16 digits, or any prefix of at least 8, in either case. */
    static boolean names(String stored,String textSha){
        if(stored==null||stored.length()<8||textSha==null)return false;
        return textSha.startsWith(stored.toLowerCase(Locale.ROOT));
    }
    /** The {text_hash, edition, position} row for a text, or null when unknown (v6 packs). */
    private static String[] row(List<String[]> rows,String text){
        if(rows==null||rows.isEmpty())return null;
        String hash=sha(text);
        for(String[] row:rows)if(names(row[0],hash))return row;
        return null;
    }
    /** The edition of a text among {text_hash, edition, position} rows, or null when unknown (v6 packs). */
    static String edition(List<String[]> rows,String text){
        String[] row=row(rows,text);
        return row==null||row.length<2||row[1]==null||row[1].isEmpty()?null:row[1];
    }
    /** The text's position on its edition's page, or null when unknown (NULL, -1, or no row). */
    static Integer position(List<String[]> rows,String text){
        String[] row=row(rows,text);
        return row==null||row.length<3?null:parsePosition(row[2]);
    }
    static Integer parsePosition(String value){
        try{int p=Integer.parseInt(value==null?"":value.trim());return p<0?null:p;}catch(NumberFormatException e){return null;}
    }
    /** 0 the UI language's edition, 1 English (also unknown), 2 any other. */
    static int rank(String edition,String ui){
        String e=edition==null||edition.isEmpty()?"en":edition;
        if(ui!=null&&e.equals(ui))return 0;
        return e.equals("en")?1:2;
    }
    /**
     * Origins by edition: the UI language's edition first, then English, then the others in the order they come.
     * Inside each edition rows follow their page position (P4's `position`); rows without one come after, in the
     * order given (OriginOrder's lineage): the sort is stable.
     */
    static <T> List<T> byEdition(List<T> items,Function<T,String> edition,Function<T,Integer> position,String ui){
        List<T> grouped=byEdition(items,edition,ui);
        List<T> out=new ArrayList<>(grouped);
        Map<T,Integer> group=new IdentityHashMap<>();int g=-1;String last=null;boolean first=true;
        for(T item:grouped){String e=edition.apply(item);e=e==null||e.isEmpty()?"en":e;if(first||!e.equals(last)){g++;last=e;first=false;}group.put(item,g);}
        out.sort((a,b)->{
            int x=group.get(a),y=group.get(b);if(x!=y)return Integer.compare(x,y);
            Integer pa=position.apply(a),pb=position.apply(b);
            return Integer.compare(pa==null?Integer.MAX_VALUE:pa,pb==null?Integer.MAX_VALUE:pb);
        });
        return out;
    }
    static <T> List<T> byEdition(List<T> items,Function<T,String> edition,String ui){
        List<T> out=new ArrayList<>(items);
        Map<String,Integer> firstSeen=new HashMap<>();
        for(T item:out){String e=edition.apply(item);firstSeen.putIfAbsent(e==null?"en":e,firstSeen.size());}
        out.sort((a,b)->{
            int x=rank(edition.apply(a),ui),y=rank(edition.apply(b),ui);if(x!=y)return Integer.compare(x,y);
            if(x!=2)return 0;
            String ea=edition.apply(a),eb=edition.apply(b);
            return Integer.compare(firstSeen.get(ea==null?"en":ea),firstSeen.get(eb==null?"en":eb));
        });
        return out;
    }
    /**
     * Hosts for the ⓘ source sentence, in display order ("fr.wiktionary.org, en.wiktionary.org"), or null when
     * every shown origin is English or of unknown edition: then the English source sentence stays as before.
     */
    static String sourceHosts(List<String> editions){
        LinkedHashSet<String> hosts=new LinkedHashSet<>();boolean nativeEdition=false;
        for(String e:editions){String code=e==null||e.isEmpty()?"en":e;nativeEdition|=!code.equals("en");hosts.add(WordSources.editionHost(code));}
        return nativeEdition?String.join(", ",hosts):null;
    }
    /** True when an origin of this edition is written in English, so it may be machine-translated for display. */
    static boolean english(String edition){return edition==null||edition.isEmpty()||edition.equals("en");}
    /**
     * Name origins show for a capitalized word ("Rosa", "Madrid") or a word with no common-word origin ("madrid").
     * The common word ("rosa") never shows them: names are never mixed into its origins.
     */
    static boolean showNames(String typed,boolean commonOrigins){
        if(typed==null||typed.isEmpty())return false;
        return Character.isUpperCase(typed.codePointAt(0))||!commonOrigins;
    }
    /** English key (ui-localizations.json) for a name kind's heading. */
    static String kindLabel(String kind){
        String k=kind==null?"":kind.toLowerCase(Locale.ROOT).replace('-','_').replace(' ','_');
        switch(k){
            case "given_name":case "given":case "forename":case "first_name":return "Given name";
            case "country":return "Country";
            case "city":case "town":return "City";
            case "place":case "place_name":case "toponym":case "region":return "Place name";
            default:return "Name";
        }
    }
}
