package com.emili.adaptivekeyboard;
import android.content.Context;
import org.json.*;
import java.util.*;

/** Personal words the user saved, plus words learned after three uses (WordLearner); all on this device. */
final class PersonalVocabulary {
    static final class Entry {String word,english;boolean learned;Entry(String w,String e){word=w;english=e;}}
    static final class Language {
        String id,name;boolean enabled=true;List<Entry> words=new ArrayList<>();
        Language(String id,String name){this.id=id;this.name=name;}
    }
    static List<Language> load(Context context){
        List<Language> languages=new ArrayList<>();
        try{
            JSONArray a=new JSONArray(context.getSharedPreferences("personal_vocabulary",0).getString("data","[]"));
            for(int i=0;i<a.length();i++){
                JSONObject o=a.getJSONObject(i);Language l=new Language(o.getString("id"),o.getString("name"));l.enabled=o.optBoolean("enabled",true);
                JSONArray words=o.optJSONArray("words");if(words!=null)for(int j=0;j<words.length();j++){
                    JSONObject w=words.getJSONObject(j);Entry e=new Entry(w.getString("word"),w.optString("english",""));e.learned=w.optBoolean("learned",false);l.words.add(e);
                }
                // Lists AMK created under the old name take the new one; a name the user chose is kept.
                if(l.id.equals(LEARNED_ID)&&l.name.equals("Learned words"))l.name=YOUR_WORDS;
                languages.add(l);
            }
        }catch(JSONException ignored){}
        return languages;
    }
    static void save(Context context,List<Language> languages){
        JSONArray a=new JSONArray();
        try{
            for(Language l:languages){
                JSONObject o=new JSONObject();o.put("id",l.id);o.put("name",l.name);o.put("enabled",l.enabled);
                JSONArray words=new JSONArray();for(Entry w:l.words){JSONObject e=new JSONObject();e.put("word",w.word);e.put("english",w.english);if(w.learned)e.put("learned",true);words.put(e);}
                o.put("words",words);a.put(o);
            }
        }catch(JSONException e){throw new IllegalStateException(e);}
        context.getSharedPreferences("personal_vocabulary",0).edit().putString("data",a.toString()).apply();
    }
    static final String LEARNED_ID="personal:learned";
    /** Owner, 28 Nov 2026: the automatic list is called "Your words" (localized in ui-localizations.json). */
    static final String YOUR_WORDS="Your words";
    private static final String LEARN_KEY="learn_words",COUNTS_KEY="word_counts";
    /** Owner, 15 Dec 2026: "disable the automatic word save after the user types a word 3 times". Off unless the user turns it on in Your words. */
    static boolean learningEnabled(Context context){return context.getSharedPreferences("personal_vocabulary",0).getBoolean(LEARN_KEY,false);}
    /** Turning learning off also forgets the pending counts. */
    static void setLearningEnabled(Context context,boolean on){
        android.content.SharedPreferences.Editor edit=context.getSharedPreferences("personal_vocabulary",0).edit().putBoolean(LEARN_KEY,on);
        if(!on)edit.remove(COUNTS_KEY);
        edit.apply();
    }
    static WordLearner learner(Context context){return WordLearner.parse(context.getSharedPreferences("personal_vocabulary",0).getString(COUNTS_KEY,""));}
    static void saveCounts(Context context,WordLearner learner){context.getSharedPreferences("personal_vocabulary",0).edit().putString(COUNTS_KEY,learner.serialize()).apply();}
    /** Removing a word restarts its count, so it is only learned again after three new uses. */
    static void forgetCount(Context context,String word){WordLearner learner=learner(context);learner.forget(word);if(learner.dirty())saveCounts(context,learner);}
    /** The language learned words go into: the first enabled one, else a "Your words" list (named "Learned words" until 28 Nov 2026). */
    static Language learnedTarget(List<Language> languages){
        for(Language l:languages)if(l.enabled)return l;
        for(Language l:languages)if(l.id.equals(LEARNED_ID))return l;
        if(languages.size()>=32)return null;
        Language created=new Language(LEARNED_ID,YOUR_WORDS);languages.add(created);return created;
    }
    /** Adds a learned word, reading the saved list first so edits from the app are kept. Returns the new list. */
    static List<Language> addLearned(Context context,String word){
        List<Language> languages=load(context);
        if(contains(languages,word))return languages;
        Language target=learnedTarget(languages);
        if(target==null||target.words.size()>=10000)return languages;
        Entry entry=new Entry(word,"");entry.learned=true;target.words.add(entry);
        save(context,languages);
        return languages;
    }
    static String name(List<Language> languages,String id){
        for(Language l:languages)if(l.id.equals(id))return l.name;return id.toUpperCase(Locale.ROOT);
    }
    static String english(List<Language> languages,String id,String word){
        for(Language l:languages)if(l.enabled&&(id==null||l.id.equals(id)))for(Entry e:l.words)if(e.word.equalsIgnoreCase(word))return e.english;
        return "";
    }
    static boolean contains(List<Language> languages,String word){
        for(Language l:languages)for(Entry e:l.words)if(LanguageEngine.fold(e.word).equals(LanguageEngine.fold(word)))return true;
        return false;
    }
    static List<LanguageEngine.Suggestion> suggest(List<Language> languages,String token){
        List<LanguageEngine.Suggestion> out=new ArrayList<>();if(token.isEmpty())return out;
        String prefix=LanguageEngine.fold(token);
        for(Language l:languages)if(l.enabled)for(Entry e:l.words)if(LanguageEngine.fold(e.word).startsWith(prefix)){
            LanguageEngine.Suggestion own=new LanguageEngine.Suggestion(DictionaryStore.caseLike(e.word,token),l.id,2000000000-(LanguageEngine.fold(e.word).equals(prefix)?0:1000)-e.word.length());
            own.personal=true;out.add(own);
        }
        return out;
    }
}
