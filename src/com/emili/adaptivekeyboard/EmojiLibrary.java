package com.emili.adaptivekeyboard;

import android.content.Context;
import org.json.*;
import java.io.*;
import java.util.*;

/** Offline keyword lookup; only explicitly inserted emoji enter the bounded recent list. */
final class EmojiLibrary {
    static final class Entry {final String value,label,keywords;final int category;Entry(String v,String l,String k,int c){value=v;label=l;keywords=k;category=c;}}
    private static List<Entry> entries;
    static synchronized List<Entry> entries(Context c){
        if(entries!=null)return entries;List<Entry> result=new ArrayList<>();
        try(InputStream in=c.getAssets().open("emoji-catalog.json")){
            ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1)out.write(b,0,n);
            JSONArray groups=new JSONArray(out.toString("UTF-8"));
            for(int g=0;g<groups.length();g++){JSONArray group=groups.getJSONArray(g);for(int i=0;i<group.length();i++){JSONObject o=group.getJSONObject(i),kw=o.optJSONObject("keywords");StringBuilder k=new StringBuilder(o.optString("label"));if(kw!=null){Iterator<String> keys=kw.keys();while(keys.hasNext())k.append(' ').append(kw.optString(keys.next()));}result.add(new Entry(o.getString("value"),o.optString("label"),LanguageEngine.fold(k.toString()),g));}}
        }catch(Exception ignored){for(int g=0;g<EmojiCatalog.NAMES.length;g++)for(String value:EmojiCatalog.words(g))result.add(new Entry(value,value,value,g));}
        entries=Collections.unmodifiableList(result);return entries;
    }
    static List<Entry> search(Context c,String query,int category){
        List<Entry> result=new ArrayList<>();String folded=LanguageEngine.fold(query.trim());String[] tokens=folded.split("\\s+");
        for(Entry e:entries(c)){if(folded.isEmpty()){if(e.category==category)result.add(e);}else if(EmojiPolicy.matchesFolded(tokens,e.keywords,e.value))result.add(e);}
        return result;
    }
    static List<Entry> recent(Context c){
        List<Entry> result=new ArrayList<>();String saved=Preferences.get(c).getString("recent-emojis","");
        for(String v:saved.split("\n"))for(Entry e:entries(c))if(e.value.equals(v)){result.add(e);break;}return result;
    }
    static void remember(Context c,String value){Preferences.get(c).edit().putString("recent-emojis",EmojiPolicy.remember(Preferences.get(c).getString("recent-emojis",""),value)).apply();}
}
