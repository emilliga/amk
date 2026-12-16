package com.emili.adaptivekeyboard;

import java.util.*;

/** Named palettes have stable identities; deleting or renaming never changes another palette. */
final class ColorPaletteLibrary {
    static final int LIMIT=18;
    static final class Entry {
        final String id,name; private final int[] colors;
        Entry(String id,String name,int[] colors){if(colors.length!=3)throw new IllegalArgumentException("Three colors required");this.id=id;this.name=clean(name);this.colors=colors.clone();}
        int[] colors(){return colors.clone();}
    }
    private final List<Entry> entries=new ArrayList<>();
    /**
     * Owner, 1 Dec 2026: "Change the name of Sand1 to Sand." No AMK code makes that name: it is a saved palette
     * named "Sand1" or "Sand 1". It becomes "Sand" unless another palette already has that name.
     */
    static String sandName(String name,Collection<String> otherNames){
        if(name==null||!name.trim().matches("(?i)sand\\s*1"))return name;
        for(String other:otherNames)if(other!=null&&other.trim().equalsIgnoreCase("Sand"))return name;
        return "Sand";
    }
    ColorPaletteLibrary(List<Entry> existing){for(Entry e:existing)if(entries.size()<LIMIT&&find(e.id)==null)entries.add(e);}
    List<Entry> entries(){return Collections.unmodifiableList(new ArrayList<>(entries));}
    Entry find(String id){for(Entry e:entries)if(e.id.equals(id))return e;return null;}
    Entry save(String name,int[] colors){
        name=clean(name);Entry previous=named(name);if(previous==null&&entries.size()==LIMIT)throw new IllegalStateException("Delete a saved color combination first ("+LIMIT+" maximum).");
        Entry next=new Entry(previous==null?UUID.randomUUID().toString():previous.id,name,colors);
        if(previous!=null)entries.remove(previous);entries.add(0,next);return next;
    }
    Entry rename(String id,String name){
        Entry previous=find(id);if(previous==null)throw new IllegalArgumentException("This saved theme no longer exists.");
        name=clean(name);Entry collision=named(name);if(collision!=null&&!collision.id.equals(id))throw new IllegalArgumentException("That name is already used.");
        Entry next=new Entry(id,name,previous.colors());entries.set(entries.indexOf(previous),next);return next;
    }
    Entry update(String id,String name,int[] colors){
        Entry renamed=rename(id,name);Entry next=new Entry(id,renamed.name,colors);entries.set(entries.indexOf(renamed),next);return next;
    }
    boolean delete(String id){Entry e=find(id);return e!=null&&entries.remove(e);}
    private Entry named(String name){for(Entry e:entries)if(e.name.equalsIgnoreCase(name))return e;return null;}
    static String clean(String name){String value=name==null?"":name.trim().replaceAll("\\s+"," ");if(value.isEmpty()||value.codePointCount(0,value.length())>40)throw new IllegalArgumentException("Enter a name (1–40 characters).");return value;}
}
