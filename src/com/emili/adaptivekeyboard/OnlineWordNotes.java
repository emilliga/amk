package com.emili.adaptivekeyboard;

import android.content.Context;
import android.net.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Explicit word-detail lookups only. Never called by the suggestion worker. */
final class OnlineWordNotes {
    static final class Notes {
        final List<DictionaryStore.Meaning> meanings=new ArrayList<>();
        final List<DictionaryStore.Etymology> origins=new ArrayList<>();
        final Set<String> synonyms=new LinkedHashSet<>();
        /** Set when the origins came from the word's own Wiktionary edition rather than the English one. */
        String originSource;
        boolean empty(){return meanings.isEmpty()&&origins.isEmpty()&&synonyms.isEmpty();}
    }
    /** Settings disclosure and the source label shown on every panel that uses online notes (keys in ui-localizations.json). */
    static final String SOURCE=WordSources.ENGLISH_SOURCE;

    private final Map<String,Notes> memory=new LinkedHashMap<String,Notes>(64,.75f,true){protected boolean removeEldestEntry(Map.Entry<String,Notes> e){return size()>64;}};
    static String url(String code,String word){
        // Kaikki's dictionary names are the English language names.
        if(!Arrays.asList(LanguageEngine.AVAILABLE_CODES).contains(code)||word==null||!word.matches("[\\p{L}\\p{M}][\\p{L}\\p{M} ’'\\-]{0,79}"))return null;
        int first=word.offsetByCodePoints(0,1),second=word.offsetByCodePoints(0,Math.min(2,word.codePointCount(0,word.length())));
        return "https://kaikki.org/dictionary/"+LanguageEngine.name(code)+"/meaning/"+encode(word.substring(0,first))+"/"+encode(word.substring(0,second))+"/"+encode(word)+".jsonl";
    }
    /**
     * The word's own Wiktionary edition on Kaikki.org (owner, 28 Nov 2026), asked only for an etymology the
     * English edition lacks. Same host and privacy rules: only the opened word is sent.
     */
    static String nativeUrl(String code,String word){
        String name=WordSources.NATIVE_EDITIONS.get(code);
        if(name==null||url(code,word)==null)return null;
        int first=word.offsetByCodePoints(0,1),second=word.offsetByCodePoints(0,Math.min(2,word.codePointCount(0,word.length())));
        return "https://kaikki.org/"+code+"wiktionary/"+encode(name)+"/meaning/"+encode(word.substring(0,first))+"/"+encode(word.substring(0,second))+"/"+encode(word)+".jsonl";
    }
    private static String encode(String value){try{return URLEncoder.encode(value,"UTF-8").replace("+","%20");}catch(Exception e){throw new IllegalArgumentException(e);}}
    Notes lookup(Context c,String code,String word){
        // On for everyone (owner, 25 Nov 2026). Callers check the field (D1); only the opened word is sent.
        String address=url(code,word);if(address==null)return new Notes();
        Notes existing=memory.get(address);if(existing!=null)return existing;
        try{
            ConnectivityManager manager=c.getSystemService(ConnectivityManager.class);NetworkCapabilities caps=manager==null?null:manager.getNetworkCapabilities(manager.getActiveNetwork());
            if(caps==null||!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET))return new Notes();
            String english=get(address);
            if(english==null&&!word.equals(word.toUpperCase(Locale.ROOT))){
                String lower=word.toLowerCase(Locale.forLanguageTag(code));
                if(!lower.equals(word))return lookup(c,code,lower);
            }
            Notes result=english==null?new Notes():parse(english,code,word);
            // No origin in the English edition: ask the word's own edition, and name it in the source line.
            String nativeAddress=result.origins.isEmpty()?nativeUrl(code,word):null;
            String nativeBody=nativeAddress==null?null:get(nativeAddress);
            if(nativeBody!=null){
                Notes own=parse(nativeBody,code,word);
                if(!own.origins.isEmpty()){result.origins.addAll(own.origins);result.originSource=WordSources.editionHost(code);}
            }
            if(!result.empty())memory.put(address,result);return result;
        }catch(Exception unavailable){return new Notes();}
    }
    /** The body of a 200 response (at most 2 MB, no redirects), or null. */
    private static String get(String address)throws IOException{
        HttpURLConnection connection=(HttpURLConnection)new URL(address).openConnection();
        try{
            connection.setConnectTimeout(4000);connection.setReadTimeout(5000);connection.setInstanceFollowRedirects(false);
            connection.setRequestProperty("User-Agent","AMK/1.0 (word dictionary lookup; https://github.com/emilliga/adaptive-multilingual-keyboard)");
            if(connection.getResponseCode()!=200)return null;
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();
            try(InputStream input=connection.getInputStream()){byte[] block=new byte[8192];int count;while((count=input.read(block))!=-1){if(bytes.size()+count>2*1024*1024)throw new IOException("Dictionary note too large");bytes.write(block,0,count);}}
            return new String(bytes.toByteArray(),StandardCharsets.UTF_8);
        }finally{connection.disconnect();}
    }
    static Notes parse(String jsonl,String code,String word)throws JSONException{
        Notes result=new Notes();Set<String> definitions=new HashSet<>(),origins=new HashSet<>();
        for(String line:jsonl.split("\n")){if(line.trim().isEmpty())continue;JSONObject item=new JSONObject(line);
            if(!code.equals(item.optString("lang_code"))||!word.equals(item.optString("word")))continue;
            // The English edition has etymology_text; native editions have an etymology_texts array.
            List<String> found=new ArrayList<>();String single=item.optString("etymology_text");if(!single.isEmpty())found.add(single);
            JSONArray many=item.optJSONArray("etymology_texts");if(many!=null)for(int k=0;k<many.length();k++)found.add(many.optString(k));
            for(String origin:found)if(!origin.trim().isEmpty()&&origins.add(origin)&&result.origins.size()<4)result.origins.add(new DictionaryStore.Etymology(word,code,origin,word));
            addSynonyms(item.optJSONArray("synonyms"),word,result.synonyms);
            JSONArray senses=item.optJSONArray("senses");if(senses==null)continue;
            for(int i=0;i<senses.length();i++){JSONObject sense=senses.optJSONObject(i);if(sense==null)continue;addSynonyms(sense.optJSONArray("synonyms"),word,result.synonyms);
                JSONArray glosses=sense.optJSONArray("glosses");if(glosses==null)continue;
                for(int j=0;j<glosses.length();j++){String gloss=glosses.optString(j);if(WordSources.heading(gloss)||SensitiveTerms.mentions(gloss)||!definitions.add(gloss)||result.meanings.size()>=24)continue;
                    DictionaryStore.Meaning meaning=new DictionaryStore.Meaning(code,gloss,"online:"+code+":"+word+":"+result.meanings.size(),word);meaning.languages.add(code);meaning.pos=item.optString("pos");result.meanings.add(meaning);
                }
            }
        }return result;
    }
    private static void addSynonyms(JSONArray items,String word,Set<String> values){if(items!=null)for(int i=0;i<items.length()&&values.size()<80;i++){JSONObject item=items.optJSONObject(i);String value=item==null?"":item.optString("word");if(!value.isEmpty()&&!value.equalsIgnoreCase(word))values.add(value);}}
}
