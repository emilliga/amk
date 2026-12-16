package com.emili.adaptivekeyboard;
import java.util.*;

/** Query and storage rules without Android dependencies. Emoji sequences are indivisible. */
final class EmojiPolicy {
    static boolean matches(String query,String keywords,String emoji){
        String folded=LanguageEngine.fold(query.trim());
        if(folded.isEmpty())return true;
        return matchesFolded(folded.split("\\s+"),LanguageEngine.fold(keywords),emoji);
    }
    static boolean matchesFolded(String[] tokens,String haystack,String emoji){
        for(String token:tokens)if(!haystack.contains(token)&&!emoji.contains(token))return false;
        return true;
    }
    static String remember(String stored,String emoji){
        LinkedHashSet<String> values=new LinkedHashSet<>();values.add(emoji);
        for(String old:stored.split("\n"))if(!old.isEmpty()&&values.size()<36)values.add(old);
        return String.join("\n",values);
    }
}
