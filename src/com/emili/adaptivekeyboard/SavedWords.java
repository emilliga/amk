package com.emili.adaptivekeyboard;

import android.content.Context;
import org.json.*;
import java.util.*;

final class SavedWords {
    static JSONArray all(Context c){try{return new JSONArray(Preferences.get(c).getString("favorite-words","[]"));}catch(Exception e){return new JSONArray();}}
    static boolean contains(Context c,String language,String word){if(language==null)language="und";JSONArray a=all(c);for(int i=0;i<a.length();i++){JSONObject o=a.optJSONObject(i);if(o!=null&&language.equals(o.optString("language"))&&word.equals(o.optString("word")))return true;}return false;}
    static void toggle(Context c,String language,String word){
        if(language==null)language="und";JSONArray a=all(c),next=new JSONArray();boolean found=false;
        for(int i=0;i<a.length();i++){JSONObject o=a.optJSONObject(i);if(o==null)continue;if(language.equals(o.optString("language"))&&word.equals(o.optString("word")))found=true;else next.put(o);}
        if(!found)try{JSONObject o=new JSONObject();o.put("language",language);o.put("word",word);next.put(o);}catch(JSONException ignored){}
        Preferences.get(c).edit().putString("favorite-words",next.toString()).apply();
    }
}
