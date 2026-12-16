package com.emili.adaptivekeyboard;
import android.content.Context;
import org.json.*;
import java.util.*;
/** Pinned native headword senses, including attested conjugations and abbreviations. Worker only. */
final class WordNotes {
    private JSONObject languages;
    void load(Context c){if(languages!=null)return;try{languages=new JSONObject(LanguagePacks.read(c.getAssets().open("android-word-notes.json"))).getJSONObject("words");}catch(Exception error){languages=new JSONObject();}}
    Set<String> lemmas(String code,String word){
        Set<String> result=new LinkedHashSet<>();JSONObject words=languages==null?null:languages.optJSONObject(code);JSONArray entries=words==null?null:words.optJSONArray(LanguageEngine.fold(word));
        if(entries!=null)for(int i=0;i<entries.length();i++){JSONArray lemmas=entries.optJSONObject(i).optJSONArray("lemmas");if(lemmas!=null)for(int j=0;j<lemmas.length();j++)result.add(lemmas.optString(j));}return result;
    }
    List<DictionaryStore.Meaning> meanings(String code,String word){
        List<DictionaryStore.Meaning> result=new ArrayList<>();if(languages==null||code==null)return result;
        JSONObject words=languages.optJSONObject(code);JSONArray entries=words==null?null:words.optJSONArray(LanguageEngine.fold(word));if(entries==null)return result;
        // Preserve exact case distinctions such as OP/op whenever the source provides them.
        boolean exact=false;for(int i=0;i<entries.length();i++)if(entries.optJSONObject(i).optString("word").equals(word))exact=true;
        for(int i=0;i<entries.length();i++){JSONObject item=entries.optJSONObject(i);if(exact&&!item.optString("word").equals(word))continue;
            String definition=item.optString("definition");if(definition.isEmpty())continue;
            DictionaryStore.Meaning m=new DictionaryStore.Meaning(code,definition,"native:"+code+":"+LanguageEngine.fold(word)+":"+i,word);m.pos=item.optString("pos");m.languages.add(code);
            if(definition.startsWith("short for "))m.translationInput=definition.substring(10);
            if(definition.startsWith("initialism of "))m.translationInput=definition.substring(14);
            // The reported Spanish forms are grammatical, not synonyms of their infinitives.
            // Keep both ir/ser readings of fuimos; translate the selected reading.
            if(code.equals("es")&&word.equalsIgnoreCase("fuimos")){
                m.translationInput=definition.endsWith(" of ir")?"we went":definition.endsWith(" of ser")?"we were":"";
                if(!m.translationInput.isEmpty())m.translationLanguage="en";
            }
            if(code.equals("es")&&word.equalsIgnoreCase("estamos")&&definition.endsWith(" of estar")){m.translationInput="we are";m.translationLanguage="en";}
            result.add(m);
        }return result;
    }
}
