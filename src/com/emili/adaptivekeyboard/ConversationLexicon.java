package com.emili.adaptivekeyboard;
import android.content.Context;
import org.json.*;
import java.io.*;
import java.util.*;
final class ConversationLexicon {
    private JSONObject languagePreferences=new JSONObject(),defaults=new JSONObject();
    private volatile JSONObject contextRequired=new JSONObject();
    boolean requiresContext(String language,String word){if(language==null)return false;JSONArray words=contextRequired.optJSONArray(language);if(words!=null)for(int i=0;i<words.length();i++)if(LanguageEngine.fold(word).equals(LanguageEngine.fold(words.optString(i))))return true;return false;}
    private static volatile JSONArray reviewedPhrases=new JSONArray();
    private static boolean phrasesLoaded;
    private volatile JSONArray senses=new JSONArray();private volatile JSONObject labels=new JSONObject();
    void load(Context context){try(InputStream in=context.getAssets().open("conversation-core.json")){
        ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1)out.write(b,0,n);
        JSONObject data=new JSONObject(out.toString("UTF-8"));JSONArray loadedSenses=data.getJSONArray("senses");JSONObject loadedLabels=data.getJSONObject("labels");
        loadReviewedPhrases(context);
        contextRequired=data.optJSONObject("contextRequired");if(contextRequired==null)contextRequired=new JSONObject();labels=loadedLabels; // Publish complete, read-only objects to the UI thread.
        try(InputStream supplement=context.getAssets().open("bundled-dictionary.json")){
            JSONObject bundle=new JSONObject(LanguagePacks.read(supplement));
            languagePreferences=bundle.getJSONObject("languagePreferences");defaults=bundle.getJSONObject("defaults");
            JSONArray reviewed=bundle.getJSONArray("senses");
            for(int i=0;i<reviewed.length();i++){
                JSONObject sense=reviewed.getJSONObject(i);
                if(sense.optString("id").equals(defaults.optString("es:mono")))loadedSenses.put(sense);
            }
        }
        try(InputStream expressions=context.getAssets().open("common-dictionary.json")){JSONArray extra=new JSONObject(LanguagePacks.read(expressions)).getJSONArray("expressions");for(int i=0;i<extra.length();i++){JSONObject sense=extra.getJSONObject(i);sense.put("concept",sense.getString("id"));sense.put("title",sense.getString("definition"));loadedSenses.put(sense);}}
        senses=loadedSenses;
    }catch(IOException|JSONException e){throw new IllegalStateException("Conversational library unavailable",e);}}
    static synchronized void loadReviewedPhrases(Context context){
        if(phrasesLoaded)return;
        try{
            reviewedPhrases=new JSONObject(LanguagePacks.read(context.getAssets().open("android-reviewed-phrases.json"))).getJSONArray("phrases");
            phrasesLoaded=true;
        }catch(IOException|JSONException ignored){} // The machine translation path remains available.
    }
    JSONObject reviewedPhrase(String source,String text){
        JSONArray phrases=reviewedPhrases;
        for(int i=0;i<phrases.length();i++){
            JSONObject phrase=phrases.optJSONObject(i);
            if((source==null||source.equals(phrase.optString("source")))&&LanguageEngine.sameSpelling(text,phrase.optString("input"),phrase.optString("source")))return phrase;
        }
        return null;
    }
    String preferredLanguage(String word,Set<String> enabled){JSONArray codes=languagePreferences.optJSONArray(LanguageEngine.fold(word));if(codes!=null)for(int i=0;i<codes.length();i++)if(enabled.contains(codes.optString(i)))return codes.optString(i);return null;}
    JSONObject sense(String id){for(int i=0;i<senses.length();i++){JSONObject s=senses.optJSONObject(i);if(s.optString("id").equals(id))return s;}return null;}
    List<String> terms(JSONObject sense,String language){List<String> out=new ArrayList<>();JSONArray a=sense.optJSONObject("terms").optJSONArray(language);if(a!=null)for(int i=0;i<a.length();i++)out.add(a.optString(i));return out;}
    Set<String> labels(String word){JSONArray a=labels.optJSONArray(LanguageEngine.fold(word));if(a==null)return null;Set<String> out=new LinkedHashSet<>();for(int i=0;i<a.length();i++)out.add(a.optString(i));return out;}
    int priority(DictionaryStore.Meaning meaning,String word,String context,String following){
        if(meaning.id.equals(defaults.optString(meaning.source+":"+LanguageEngine.fold(word))))return 900;
        JSONObject s=sense(meaning.id);if(s==null)return 0;
        JSONArray sources=s.optJSONArray("preferenceSources");if(sources!=null){boolean preferred=false;for(int i=0;i<sources.length();i++)if(sources.optString(i).equals(meaning.source))preferred=true;if(!preferred)return -100;}
        String preferred=ConversationPolicy.preferredConcept(meaning.source,word,context,following);
        if(!preferred.isEmpty())return s.optString("concept").equals(preferred)?300:0;
        return s.optString("concept").equals("enough")?20:100;
    }
    String phrasePrefix(String before,String word){
        if(!word.contains(" "))return LanguageEngine.prefix(before);
        return WordContext.phrasePrefix(before,word);
    }
    String completedPhrase(String before,Set<String> enabled){String best="";
        JSONArray phrases=reviewedPhrases;
        for(int i=0;i<phrases.length();i++){
            JSONObject phrase=phrases.optJSONObject(i);
            String word=phrase.optString("input");
            if(!word.contains(" ")||!enabled.contains(phrase.optString("source"))||word.length()<=best.length())continue;
            int end=WordReplacement.matchingEnd(before,word);
            if(end>=0)best=before.substring(end-word.length(),end);
        }
        for(int i=0;i<senses.length();i++)for(String code:enabled)for(String word:terms(senses.optJSONObject(i),code))if(word.contains(" ")&&word.length()>best.length()){int end=WordReplacement.matchingEnd(before,word);if(end>=0)best=before.substring(end-word.length(),end);}return best;
    }
    List<LanguageEngine.Suggestion> suggest(String before,Set<String> enabled){List<LanguageEngine.Suggestion> result=new ArrayList<>();Set<String> seen=new HashSet<>();
        for(int i=0;i<senses.length();i++)for(String code:enabled){List<String> terms=terms(senses.optJSONObject(i),code);if(terms.isEmpty())continue;String word=terms.get(0);if(word.contains(" ")&&!phrasePrefix(before,word).isEmpty()&&seen.add(word))result.add(new LanguageEngine.Suggestion(word,code,0));}return result;
    }
}
