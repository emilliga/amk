package com.emili.adaptivekeyboard;
import android.content.Context;
import android.content.SharedPreferences;
import java.util.*;

final class Preferences {
    static String defaultLanguage(Context c){
        Locale locale=c.getResources().getConfiguration().getLocales().get(0);String code=locale.getLanguage();
        return Arrays.asList(LanguageEngine.AVAILABLE_CODES).contains(code)?code:"en";
    }
    static SharedPreferences get(Context c) { return c.getSharedPreferences("languages",Context.MODE_PRIVATE); }
    /** Rate AMK (RatePrompt): the counts behind the rating card. */
    static RatePrompt rating(SharedPreferences prefs) {
        RatePrompt state = new RatePrompt();
        state.firstUse = prefs.getLong("rate-first", -1); state.lastAsked = prefs.getLong("rate-last", -1);
        state.successes = prefs.getInt("rate-successes", 0); state.opens = prefs.getInt("rate-opens", 0); state.asked = prefs.getInt("rate-asked", 0);
        return state;
    }
    static void saveRating(SharedPreferences prefs, RatePrompt state) {
        prefs.edit().putLong("rate-first", state.firstUse).putLong("rate-last", state.lastAsked).putInt("rate-successes", state.successes)
            .putInt("rate-opens", state.opens).putInt("rate-asked", state.asked).apply();
    }
    /** The keyboard calls this after a word pick or an Owl translation. */
    static void recordSuccess(Context c) { SharedPreferences prefs = get(c); saveRating(prefs, rating(prefs).used(System.currentTimeMillis(), true)); }
    /** Egress decision D1: Kaikki.org word notes leave the device only after the user turns them on (off by default). */
    /** Retired "Online word notes" switch: notes are on for everyone (owner, 25 Nov 2026); an old "off" is dropped. */
    static final String RETIRED_ONLINE_WORD_NOTES="online-word-notes";
    static void dropRetired(Context c){SharedPreferences prefs=get(c);if(prefs.contains(RETIRED_ONLINE_WORD_NOTES))prefs.edit().remove(RETIRED_ONLINE_WORD_NOTES).apply();}
    static Set<String> enabled(Context c) {
        Set<String> result=new LinkedHashSet<>();
        SharedPreferences p=get(c);
        if(!p.getBoolean("confirmed",false)) { result.add(defaultLanguage(c));return result; }
        for(String code:LanguageEngine.AVAILABLE_CODES) if(p.getInt(code,0)>0) result.add(code);
        if(result.isEmpty())result.add(defaultLanguage(c));
        return result;
    }
}
