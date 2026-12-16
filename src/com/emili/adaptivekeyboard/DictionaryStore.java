package com.emili.adaptivekeyboard;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import org.json.*;
import java.io.*;
import java.util.*;
import java.util.zip.GZIPInputStream;
/** Indexed, read-only lexicon. Call only on a dictionary worker. */
final class DictionaryStore {
    private SQLiteDatabase db;private boolean attempted;private Context appContext;
    final ConversationLexicon conversation=new ConversationLexicon();
    private final WordNotes wordNotes=new WordNotes();
    volatile String loadState="loading";
    private static final java.util.concurrent.atomic.AtomicInteger retryEpoch=new java.util.concurrent.atomic.AtomicInteger();private int epoch=retryEpoch.get();
    static void requestRetry(){retryEpoch.incrementAndGet();}
    /**
     * Owner, 10 Dec 2026 (iPhone, mirrored here): typing fast left the strip two or three words behind, because a
     * stale lookup ran to the end before the next one. The keyboard sets this per lookup; the long stages poll it.
     */
    volatile java.util.function.BooleanSupplier stop=TypoSuggestions.NEVER;
    private final Map<String,Integer> rankCache=new LinkedHashMap<String,Integer>(512,0.75f,true){protected boolean removeEldestEntry(Map.Entry<String,Integer> entry){return size()>4096;}};
    private final Map<String,String> casingCache=new LinkedHashMap<String,String>(512,0.75f,true){protected boolean removeEldestEntry(Map.Entry<String,String> entry){return size()>512;}};
    private String signature="",openPath="";
    /** Owner, rc46: the previous combined library is in use while the up-to-date one is built (LibraryBuild). */
    private boolean stale;
    boolean open(Context context){
        appContext=context.getApplicationContext();
        String current=LanguagePacks.fingerprint(context);
        if(epoch==retryEpoch.get()&&current.equals(signature)&&attempted&&!stale)return db!=null;
        attempted=true;epoch=retryEpoch.get();signature=current;
        try{
            LanguagePacks.Library library=LanguagePacks.library(context);
            stale=library==null||!library.latest;
            // The library in use is still the one to read: keep it open (no reload on every keystroke while waiting).
            if(library!=null&&db!=null&&library.file.getPath().equals(openPath))return true;
            if(library==null&&db!=null&&stale)return true;
            close();loadState="loading";casingCache.clear();synchronized(rankCache){rankCache.clear();}directLanguages.clear();synchronized(commonWords){commonWords.clear();}
            conversation.load(context);wordNotes.load(context);
            if(library==null){loadState=LanguagePacks.LIBRARY.pending()>0||LanguagePacks.LIBRARY.building()||LanguagePacks.LIBRARY.scheduled()?"loading":"download";return false;}
            File file=library.file;
            db=SQLiteDatabase.openDatabase(file.getPath(),null,SQLiteDatabase.OPEN_READONLY);db.setMaxSqlCacheSize(40);openPath=file.getPath();
            loadState="ready";
            // After a successful pack migration, discard only obsolete bundled-library caches.
            File[] old=context.getFilesDir().listFiles();if(old!=null)for(File f:old)if(f.getName().matches("dictionaries-.*\\.sqlite"))f.delete();
            return true;
        }catch(Exception e){close();loadState="failed";return false;}
    }
    void close(){if(db!=null)db.close();db=null;openPath="";productivity.clear();}
    boolean containsAny(String word){
        if(db==null)return true;
        String folded=LanguageEngine.fold(word);
        try(Cursor c=db.rawQuery("SELECT 1 FROM vocabulary WHERE folded=? LIMIT 1",new String[]{folded})){if(c.moveToFirst())return true;}
        try(Cursor c=db.rawQuery("SELECT 1 FROM terms WHERE folded=? LIMIT 1",new String[]{folded})){if(c.moveToFirst())return true;}
        try(Cursor c=db.rawQuery("SELECT 1 FROM inflections WHERE folded=? LIMIT 1",new String[]{folded})){return c.moveToFirst();}
    }
    String nativeCase(String code,String word){
        if("en".equals(code))word=LanguageEngine.englishCase(word);
        if(db==null||code==null||word.isEmpty()||Character.isUpperCase(word.codePointAt(0)))return word;
        if(code.equals("en")&&word.equals("i"))return "I";
        String cacheKey=code+":"+word;String cached=casingCache.get(cacheKey);if(cached!=null)return cached;
        try(Cursor c=db.rawQuery("SELECT 1 FROM inflections WHERE language=? AND folded=? AND word=? LIMIT 1",new String[]{code,LanguageEngine.fold(word),word})){if(c.moveToFirst()){casingCache.put(cacheKey,word);return word;}}
        String result=word;boolean common=false;
        try(Cursor c=db.rawQuery("SELECT word,common FROM capitalization WHERE language=? AND folded=?",new String[]{code,LanguageEngine.fold(word)})){
            while(c.moveToNext()){
                if(c.getInt(1)==1&&c.getString(0).equals(word))common=true;
                if(c.getInt(1)==0&&c.getString(0).equalsIgnoreCase(word))result=c.getString(0);
            }
        }
        result=common?word:result;casingCache.put(cacheKey,result);return result;
    }
    boolean hasCommonSpelling(String word,Set<String> languages){
        String folded=LanguageEngine.fold(word);
        for(String code:languages){
            try(Cursor c=db.rawQuery("SELECT 1 FROM capitalization WHERE language=? AND folded=? AND word=? AND common=1 LIMIT 1",
                    new String[]{code,folded,word})){
                if(c.moveToFirst())return true;
            }
        }
        return false;
    }
    // P6 item 2: each language's common words, loaded on the first unrecognised word.
    private final Map<String,TypoSuggestions.WordList> commonWords=new HashMap<>();
    private TypoSuggestions.WordList commonWords(String code){
        synchronized(commonWords){
            TypoSuggestions.WordList list=commonWords.get(code);if(list!=null||db==null)return list;
            List<String[]> rows=new ArrayList<>();
            try(Cursor c=db.rawQuery("SELECT word,folded,rank FROM vocabulary WHERE language=? AND rank<? ORDER BY rank",new String[]{code,String.valueOf(TypoSuggestions.COMMON_RANK)})){
                while(c.moveToNext())rows.add(new String[]{c.getString(0),c.getString(1),String.valueOf(c.getInt(2))});
            }
            list=new TypoSuggestions.WordList(code,rows);commonWords.put(code,list);return list;
        }
    }
    private int rank(String code,String folded){
        if(db==null||folded.isEmpty())return -1;
        String key=code+":"+folded;synchronized(rankCache){Integer known=rankCache.get(key);if(known!=null)return known;}
        int value;
        try(Cursor c=db.rawQuery("SELECT rank FROM vocabulary WHERE language=? AND folded=? ORDER BY rank LIMIT 1",new String[]{code,folded})){value=c.moveToFirst()?c.getInt(0):-1;}
        synchronized(rankCache){rankCache.put(key,value);}
        return value;
    }
    /** P6 item 3: the language of the sentence being typed, or null when unsure. */
    String detectLanguage(String before,Set<String> enabled){
        if(db==null)return null;Map<String,Integer> cache=new HashMap<>();
        return LanguageDetector.detect(before,enabled,(code,folded)->cache.computeIfAbsent(code+':'+folded,k->rank(code,folded)));
    }
    /** P6 item 2: corrections and a missing-space split for an unrecognised word, never applied automatically. */
    List<LanguageEngine.Suggestion> corrections(String before,Set<String> enabled,boolean personalWord,String layout,String detected){
        List<LanguageEngine.Suggestion> out=new ArrayList<>();if(db==null||enabled.isEmpty())return out;
        String token=LanguageEngine.prefix(before),folded=LanguageEngine.fold(token);
        boolean start=TypingPolicy.sentenceStart(before.substring(0,before.length()-token.length()));
        if(!TypoSuggestions.eligible(token,start))return out;
        int best=-1;boolean completion=false;
        for(String code:enabled){
            if(stop.getAsBoolean())return out;
            int r=rank(code,folded);if(r>=0&&(best<0||r<best))best=r;
            try(Cursor c=db.rawQuery("SELECT 1 FROM vocabulary WHERE language=? AND folded>? AND folded<? AND rank<? LIMIT 1",new String[]{code,folded,folded+'\uffff',String.valueOf(TypoSuggestions.COMMON_RANK)})){if(c.moveToFirst())completion=true;}
        }
        boolean unknown=TypoSuggestions.needsHelp(token,start,best,completion,personalWord);
        // Owner, 10 Dec 2026: "Hyrax" (en rank 215,918, with a meaning) got "Horas" (pt) and "Harás" (es) ahead of it. A word
        // with a dictionary meaning in an enabled pack is never treated as a misspelling: it gets only a clear
        // misspelling-shaped fix (rareCorrections), as a rare listed word does.
        boolean headword=false;
        if(unknown&&best>=0)for(String code:enabled)try(Cursor c=db.rawQuery("SELECT 1 FROM terms WHERE language=? AND folded=? LIMIT 1",new String[]{code,folded})){if(c.moveToFirst()){headword=true;break;}}
        if(headword)unknown=false;
        if(!unknown&&!headword&&!TypoSuggestions.rareWord(token,start,best,completion,personalWord))return out;
        List<TypoSuggestions.WordList> lists=new ArrayList<>();
        if(detected!=null&&enabled.contains(detected))lists.add(commonWords(detected));
        for(String code:enabled)if(!code.equals(detected))lists.add(commonWords(code));
        lists.removeAll(Collections.singleton(null));
        // A rare listed word gets only a clear misspelling fix, never a split.
        if(stop.getAsBoolean())return out;
        TypoSuggestions.Correction split=unknown?TypoSuggestions.split(token,lists,detected):null;
        List<TypoSuggestions.Correction> found=new ArrayList<>(unknown?TypoSuggestions.corrections(token,lists,detected,layout,3,stop):TypoSuggestions.rareCorrections(token,lists,detected,layout,best,2,stop));
        if(stop.getAsBoolean())return new ArrayList<>();
        if(split!=null)found.add(split);
        found.sort((a,b)->Double.compare(a.cost,b.cost));
        for(TypoSuggestions.Correction item:found){
            String word=item.split?item.word:caseLike(nativeCase(item.language,item.word),token,item.language);
            LanguageEngine.Suggestion suggestion=new LanguageEngine.Suggestion(word,item.language,SuggestionRanking.correctionScore(item.cost));
            suggestion.correction=true;out.add(suggestion);if(out.size()==3)break;
        }
        return out;
    }
    List<LanguageEngine.Suggestion> suggest(String before,Set<String> enabled){return suggest(before,enabled,detectLanguage(before,enabled));}
    List<LanguageEngine.Suggestion> suggest(String before,Set<String> enabled,String detected){
        List<LanguageEngine.Suggestion> list=new ArrayList<>();if(db==null)return list;
        String token=LanguageEngine.prefix(before),folded=LanguageEngine.fold(token);if(folded.isEmpty()||token.length()>48)return list;
        String[] tokens=before.substring(0,before.length()-token.length()).trim().split("[^\\p{L}’'-]+");Map<String,Integer> scores=new HashMap<>();
        for(int i=Math.max(0,tokens.length-4);i<tokens.length;i++)for(String code:enabled){
            int r=rank(code,LanguageEngine.fold(tokens[i]));
            if(r>=0&&r<4000)scores.put(code,scores.getOrDefault(code,0)+1);
        }
        for(String code:enabled){
            if(stop.getAsBoolean())return new ArrayList<>();
            String[] args={code,folded,folded+'\uffff'};
            try(Cursor c=db.rawQuery("SELECT word,rank,EXISTS(SELECT 1 FROM capitalization c WHERE c.language=v.language AND c.folded=v.folded AND c.word=v.word COLLATE NOCASE) FROM vocabulary v WHERE language=? AND folded>=? AND folded<? ORDER BY rank LIMIT 60",args)){
                while(c.moveToNext()){String word=c.getString(0);Set<String> explicit=conversation.labels(word);if(explicit!=null&&!explicit.contains(code))continue;list.add(SuggestionRanking.ranked(c.getInt(1),new LanguageEngine.Suggestion(caseLike(nativeCase(code,word),token,code),code,SuggestionRanking.score(word,token,c.getInt(1),scores.getOrDefault(code,0),code.equals(detected))+(word.equalsIgnoreCase(token)&&code.equals(conversation.preferredLanguage(word,enabled))?200000:0),c.getInt(2)!=0&&c.getInt(1)<=5000&&(conversation.labels(word)==null||conversation.labels(word).contains(code)))));}
            }
            try(Cursor c=db.rawQuery("SELECT word,rank,EXISTS(SELECT 1 FROM capitalization c WHERE c.language=v.language AND c.folded=v.folded AND c.word=v.word COLLATE NOCASE) FROM vocabulary v WHERE language=? AND folded=? ORDER BY rank LIMIT 12",new String[]{code,folded})){
                while(c.moveToNext()){String word=c.getString(0);Set<String> explicit=conversation.labels(word);if(explicit!=null&&!explicit.contains(code))continue;list.add(SuggestionRanking.ranked(c.getInt(1),new LanguageEngine.Suggestion(caseLike(nativeCase(code,word),token,code),code,SuggestionRanking.score(word,token,c.getInt(1),scores.getOrDefault(code,0),code.equals(detected))+(word.equalsIgnoreCase(token)&&code.equals(conversation.preferredLanguage(word,enabled))?200000:0),c.getInt(2)!=0&&c.getInt(1)<=5000&&(conversation.labels(word)==null||conversation.labels(word).contains(code)))));}
            }
        }
        if(!LanguageEngine.searchKey(token).isEmpty())for(String code:enabled){
            String search=LanguageEngine.searchKey(token);
            try(Cursor c=db.rawQuery("SELECT word,reading,rank FROM readings WHERE language=? AND search>=? AND search<? ORDER BY (search=?) DESC,rank,length(word) LIMIT 60",new String[]{code,search,search+'\uffff',search})){
                while(c.moveToNext()){String word=c.getString(0),reading=c.getString(1);LanguageEngine.Suggestion item=new LanguageEngine.Suggestion(caseLike(word,token,code),code,LanguageEngine.searchKey(reading).equals(search)?240000:85000-Math.min(c.getInt(2),50000));item.reading=reading;list.add(item);}
            }
        }
        return list;
    }
    /**
     * P6 item 24: the pack's pinyin readings for the Chinese composer, local only. Ranked by frequency when the
     * catalog says readings.rank is frequency; otherwise by how many of the pack's words use each character.
     */
    ChineseInput.Readings chineseReadings(String code){return (key,prefix,limit)->chineseLookup(code,key,prefix,limit);}
    /** Owner, rc43: Japanese conversion from the ja pack's romaji readings (JapaneseInput.rank orders them). Local only. */
    ChineseInput.Readings japaneseReadings(String code){return (key,prefix,limit)->japaneseLookup(code,key,prefix,limit);}
    private List<ChineseInput.Entry> japaneseLookup(String code,String key,boolean prefix,int limit){
        List<ChineseInput.Entry> out=new ArrayList<>();if(db==null||key.isEmpty())return out;
        String rows=String.valueOf(Math.max(limit*4,60));
        String sql=prefix?"SELECT word,reading,rank FROM readings WHERE language=? AND search>=? AND search<? ORDER BY rank,length(search) LIMIT ?":"SELECT word,reading,rank FROM readings WHERE language=? AND search=? ORDER BY rank LIMIT ?";
        String[] args=prefix?new String[]{code,key,key+'￿',rows}:new String[]{code,key,rows};
        // v8 (P4): real frequency ranks; the character counts (a one-off query) are only needed for v6 packs.
        boolean frequency=appContext!=null&&LanguagePacks.frequencyRanks(appContext,code);
        Map<Integer,Integer> counts=frequency?Collections.emptyMap():productivity(code);Map<String,ChineseInput.Entry> best=new LinkedHashMap<>();
        try(Cursor c=db.rawQuery(sql,args)){
            while(c.moveToNext()){
                String word=c.getString(0);if(word.isEmpty()||word.codePointAt(0)<0x3000)continue;
                int rank=JapaneseInput.rank(word,c.getInt(2),frequency?0:proxyRank(word,counts),frequency);ChineseInput.Entry seen=best.get(word);
                if(seen==null||rank<seen.rank)best.put(word,new ChineseInput.Entry(word,c.getString(1),rank));
            }
        }
        out.addAll(best.values());out.sort(Comparator.comparingInt(e->e.rank));
        return out.size()>limit?new ArrayList<>(out.subList(0,limit)):out;
    }
    /** v8 (P4): the ja packs also hold kana-reading rows (search = hiragana); v6 packs have romaji rows only. */
    private final Map<String,Boolean> kanaKeys=new HashMap<>();
    boolean japaneseKanaKeys(String code){
        if(db==null)return false;
        Boolean known=kanaKeys.get(code);if(known!=null)return known;
        boolean found;
        try(Cursor c=db.rawQuery(JAPANESE_KANA_SQL,new String[]{code})){found=c.moveToFirst();}catch(RuntimeException e){found=false;}
        kanaKeys.put(code,found);return found;
    }
    static final String JAPANESE_KANA_SQL="SELECT 1 FROM readings WHERE language=? AND search>='ぁ' AND search<'゗' LIMIT 1";
    private final Map<String,Map<Integer,Integer>> productivity=new HashMap<>();
    private List<ChineseInput.Entry> chineseLookup(String code,String key,boolean prefix,int limit){
        List<ChineseInput.Entry> out=new ArrayList<>();if(db==null||key.isEmpty())return out;
        boolean frequency=appContext!=null&&LanguagePacks.frequencyRanks(appContext,code);
        String rows=String.valueOf(frequency?Math.max(limit*3,30):400);
        String sql=prefix?"SELECT word,reading,rank FROM readings WHERE language=? AND search>=? AND search<? ORDER BY length(search),rank LIMIT ?":"SELECT word,reading,rank FROM readings WHERE language=? AND search=? ORDER BY rank LIMIT ?";
        String[] args=prefix?new String[]{code,key,key+'￿',rows}:new String[]{code,key,rows};
        Map<Integer,Integer> counts=frequency?null:productivity(code);Map<String,ChineseInput.Entry> best=new LinkedHashMap<>();
        try(Cursor c=db.rawQuery(sql,args)){
            while(c.moveToNext()){
                String word=c.getString(0);if(word.isEmpty()||word.codePointAt(0)<0x2E80)continue;
                int rank=frequency?c.getInt(2):proxyRank(word,counts);ChineseInput.Entry seen=best.get(word);
                if(seen==null||rank<seen.rank)best.put(word,new ChineseInput.Entry(word,c.getString(1),rank));
            }
        }
        out.addAll(best.values());out.sort(Comparator.comparingInt(e->e.rank));
        return out.size()>limit?new ArrayList<>(out.subList(0,limit)):out;
    }
    /** Characters that build many words are the common ones: a stand-in until P4's frequency ranks arrive. */
    static final String PRODUCTIVITY_SQL="WITH w AS (SELECT DISTINCT word AS w FROM readings WHERE language=?1 AND length(word)>1)"
        +" SELECT c,COUNT(*) FROM (SELECT substr(w,1,1) AS c FROM w UNION ALL SELECT substr(w,2,1) FROM w"
        +" UNION ALL SELECT substr(w,3,1) FROM w WHERE length(w)>2 UNION ALL SELECT substr(w,4,1) FROM w WHERE length(w)>3) GROUP BY c";
    private Map<Integer,Integer> productivity(String code){
        Map<Integer,Integer> counts=productivity.get(code);if(counts!=null)return counts;counts=new HashMap<>();
        // Counted in SQLite (characters 1-4 of each multi-character word), so the keyboard never holds the word list.
        try(Cursor c=db.rawQuery(PRODUCTIVITY_SQL,new String[]{code})){
            while(c.moveToNext()){String ch=c.getString(0);if(ch!=null&&!ch.isEmpty())counts.merge(ch.codePointAt(0),c.getInt(1),Integer::sum);}
        }
        productivity.put(code,counts);return counts;
    }
    static int proxyRank(String word,Map<Integer,Integer> counts){
        int[] cps=word.codePoints().toArray();long sum=0;for(int cp:cps)sum+=counts.getOrDefault(cp,0);
        return 100000-(int)Math.min(99999,sum/Math.max(1,cps.length));
    }
    String reading(String code,String word){
        if(db==null)return "";try(Cursor c=db.rawQuery("SELECT reading FROM readings WHERE language=? AND word=? ORDER BY rank LIMIT 1",new String[]{code,word})){if(c.moveToFirst())return c.getString(0);}
        return code!=null&&code.startsWith("zh")?ChineseInput.composedReading(word,ch->{
            try(Cursor c=db.rawQuery("SELECT reading FROM readings WHERE language=? AND word=? ORDER BY rank LIMIT 1",new String[]{code,ch})){return c.moveToFirst()?c.getString(0):"";}
        }):"";
    }
    static String caseLike(String word,String token){return caseLike(word,token,null);}
    static String caseLike(String word,String token,String code){
        Locale locale="tr".equals(code)?Locale.forLanguageTag("tr"):Locale.ROOT;
        if(token.isEmpty()||!Character.isUpperCase(token.codePointAt(0)))return word;
        if(token.length()>1&&token.equals(token.toUpperCase(Locale.ROOT)))return word.toUpperCase(locale);
        int first=Character.charCount(word.codePointAt(0));return word.substring(0,first).toUpperCase(locale)+word.substring(first);
    }
    String languageOf(String word,Set<String> enabled){
        JSONObject reviewedWord=conversation.reviewedPhrase(null,word);
        if(reviewedWord!=null&&enabled.contains(reviewedWord.optString("source")))return reviewedWord.optString("source");
        if(db==null)return null;String reviewedLanguage=conversation.preferredLanguage(word,enabled);if(reviewedLanguage!=null)return reviewedLanguage;String best=null;int rank=Integer.MAX_VALUE;boolean bestExact=false;
        Set<String> reviewed=conversation.labels(word);
        String folded=LanguageEngine.fold(word);
        boolean allowFallback=LanguageEngine.spelling(word).equals(folded);
        for(String code:enabled)if(reviewed==null||reviewed.contains(code))try(Cursor c=db.rawQuery("SELECT rank,word FROM vocabulary WHERE language=? AND folded=? ORDER BY rank",new String[]{code,folded})){
            while(c.moveToNext()){
                boolean exact=LanguageEngine.sameSpelling(word,c.getString(1),code);
                if((exact||allowFallback)&&((exact&&!bestExact)||(exact==bestExact&&c.getInt(0)<rank))){
                    rank=c.getInt(0);best=code;bestExact=exact;
                }
                if(exact)break;
            }
        }
        return best;
    }
    static final class Meaning {
        String gender="",number="",pos="",translationInput="",translationLanguage="";final Set<String> languages=new LinkedHashSet<>();
        /** True when built from direct_translations edges for this source language. */
        boolean direct;
        /** Target languages whose words came from the English-sense pivot while direct data exists. */
        final Set<String> viaEnglish=new LinkedHashSet<>();
        /** P6 item 9: a direct meaning's sense labels by the language they are written in. */
        final Map<String,String> labels=new LinkedHashMap<>();
        final String source,english,id,sourceWord;final Map<String,List<String>> words=new LinkedHashMap<>(),variants=new LinkedHashMap<>();
        Meaning(String source,String label,String id,String sourceWord){this.source=source;this.english=label;this.id=id;this.sourceWord=sourceWord;}
    }
    List<Meaning> translate(String word,String preferred,Set<String> enabled,String personalEnglish){
        return translate(word,preferred,enabled,personalEnglish,"","",null);
    }
    List<Meaning> translate(String word,String preferred,Set<String> enabled,String personalEnglish,String context,String following,String locked){
        List<Meaning> meanings=new ArrayList<>();
        JSONObject reviewedPhrase=conversation.reviewedPhrase(preferred,word);
        if(reviewedPhrase!=null&&(personalEnglish==null||personalEnglish.trim().isEmpty())){
            String source=reviewedPhrase.optString("source");
            if(enabled.contains(source)){
                Meaning meaning=new Meaning(source,reviewedPhrase.optString("definition"),"android-phrase:"+LanguageEngine.fold(word),word);
                meaning.languages.add(source);
                for(String target:enabled){
                    List<String> terms=conversation.terms(reviewedPhrase,target);
                    meaning.words.put(target,terms);
                    meaning.variants.put(target,terms);
                }
                meanings.add(meaning);
                return meanings;
            }
        }
        if(db==null||word.isEmpty())return meanings;
        List<String> ordered=new ArrayList<>(enabled);String detected=preferred==null?languageOf(word,enabled):preferred;
        // An explicit candidate selection must never silently become another language.
        if(preferred!=null)ordered=new ArrayList<>(Collections.singletonList(preferred));
        if((personalEnglish==null||personalEnglish.trim().isEmpty())&&conversation.requiresContext(detected,word))return meanings;
        if(detected!=null&&ordered.remove(detected))ordered.add(0,detected);
        String lookup=word;
        if(personalEnglish!=null&&!personalEnglish.trim().isEmpty()){lookup=personalEnglish.trim();ordered=Collections.singletonList("en");}
        Set<String> ids=new HashSet<>();
        Set<String> explicit=conversation.labels(word);
        boolean personal=personalEnglish!=null&&!personalEnglish.trim().isEmpty();
        String folded=LanguageEngine.fold(lookup);
        // Search keys find candidates, but distinct spellings must not share senses.
        // Only try omitted accents when the input itself has no distinguishing marks.
        boolean allowFallback=LanguageEngine.spelling(lookup).equals(folded);
        // Owner, 9 Dec 2026 ("casa" showed an English town): a suggestion's language locks the lookup, but a locked language
        // with no meaning in its pack falls back to the other enabled languages, the word's own first.
        List<List<String>> phases=new ArrayList<>();phases.add(ordered);
        if(preferred!=null&&!personal&&enabled.size()>1){String own=languageOf(word,enabled);List<String> rest=new ArrayList<>();if(own!=null)rest.add(own);for(String code:enabled)if(!rest.contains(code))rest.add(code);rest.remove(preferred);phases.add(rest);}
        phase: for(List<String> languages:phases){
        search: for(boolean exact:new boolean[]{true,false}){
            if(!exact&&!allowFallback)break;
            for(String code:languages){
                if(!personal&&explicit!=null&&!explicit.contains(code))continue;
                String source=TypingPolicy.sourceLanguage(personalEnglish,preferred,code);
                boolean found=collectSenses(lookup,folded,code,source,null,exact,locked,meanings,ids);
                if(!found)try(Cursor form=db.rawQuery("SELECT word,lemma,gender,number,pos FROM inflections WHERE language=? AND folded=? ORDER BY (word=? COLLATE NOCASE) DESC",new String[]{code,folded,lookup})){
                    for(int accepted=0;accepted<12&&form.moveToNext();){
                        if(exact&&!LanguageEngine.sameSpelling(lookup,form.getString(0),code))continue;
                        found=true;accepted++;
                        String lemma=form.getString(1);
                        collectSenses(lemma,LanguageEngine.fold(lemma),code,source,form,exact,locked,meanings,ids);
                    }
                }
                // Owner, 13 Dec 2026 ("Prefixes first"): an Arabic word with attached prefixes or pronouns (وبالكتاب) takes the
                // meanings of its cheapest stem that the pack knows, directly or as a form (ArabicClitics).
                if(!found&&"ar".equals(code))for(String stem:ArabicClitics.stems(folded)){
                    if(collectSenses(stem,stem,code,source,null,false,locked,meanings,ids)){found=true;break;}
                    try(Cursor form=db.rawQuery("SELECT word,lemma,gender,number,pos FROM inflections WHERE language=? AND folded=? LIMIT 12",new String[]{code,stem})){
                        while(form.moveToNext()){String lemma=form.getString(1);if(collectSenses(lemma,LanguageEngine.fold(lemma),code,source,form,false,locked,meanings,ids))found=true;}
                    }
                    if(found)break;
                }
                if(found)break search;
            }
        }
        if(!meanings.isEmpty())break phase;
        }
        meanings.sort((a,b)->Integer.compare((b.id.equals(locked)?1000:Math.max(conversation.priority(b,word,context,following),TranslationSensePolicy.priority(b.source,word,b.id,context,following))),(a.id.equals(locked)?1000:Math.max(conversation.priority(a,word,context,following),TranslationSensePolicy.priority(a.source,word,a.id,context,following)))));
        Set<String> nativeLanguages=new LinkedHashSet<>();
        if(personalEnglish==null||personalEnglish.trim().isEmpty())for(String code:enabled)try(Cursor c=db.rawQuery("SELECT 1 FROM capitalization WHERE language=? AND folded=? AND word=? COLLATE NOCASE LIMIT 1",new String[]{code,LanguageEngine.fold(word),word})){if(c.moveToFirst())nativeLanguages.add(code);}
        Set<String> reviewed=conversation.labels(word);
        if(reviewed!=null)nativeLanguages.retainAll(reviewed);else {int best=Integer.MAX_VALUE;Map<String,Integer> ranks=new HashMap<>();for(String code:nativeLanguages)try(Cursor c=db.rawQuery("SELECT min(rank) FROM vocabulary WHERE language=? AND folded=?",new String[]{code,LanguageEngine.fold(word)})){if(c.moveToFirst()&&!c.isNull(0)){ranks.put(code,c.getInt(0));best=Math.min(best,c.getInt(0));}}final int lowest=best;nativeLanguages.removeIf(code->!ConversationPolicy.commonShared(ranks.getOrDefault(code,Integer.MAX_VALUE),lowest));}
        for(Meaning meaning:meanings){if(preferred!=null)meaning.languages.add(preferred);else meaning.languages.addAll(nativeLanguages);if(meaning.languages.isEmpty()&&meaning.source!=null)meaning.languages.add(meaning.source);}
        for(Meaning meaning:meanings)for(String code:enabled){
            List<String> values=new ArrayList<>(),variants=new ArrayList<>();
            try(Cursor c=db.rawQuery("SELECT t.word,t.notes FROM terms t WHERE t.sense_id=? AND t.language=? ORDER BY t.priority,COALESCE((SELECT min(v.rank) FROM vocabulary v WHERE v.language=t.language AND v.folded=t.folded),2000000000),length(t.word),t.word LIMIT 12",new String[]{meaning.id,code})){while(c.moveToNext()){String value=c.getString(0),notes=c.getString(1);value=inflectedTarget(code,value,meaning);if(!values.contains(value)){values.add(value);variants.add(value+(notes.isEmpty()?"":" ("+notes+")"));}}}
            JSONObject curated=conversation.sense(meaning.id);if(curated!=null){List<String> preferredValues=conversation.terms(curated,code);if(!preferredValues.isEmpty()&&values.contains(preferredValues.get(0))){int index=values.indexOf(preferredValues.get(0));String variant=variants.remove(index);values.remove(index);values.add(0,preferredValues.get(0));variants.add(0,variant);}}
            meaning.words.put(code,values);meaning.variants.put(code,variants);
        }
        // Chinese packs (CEDICT) give each sense an English gloss but no words in other languages: English shows the
        // gloss's word; the other languages are machine-translated on the strip (owner, 1 Dec 2026).
        if(enabled.contains("en"))for(Meaning meaning:meanings)if(meaning.source!=null&&meaning.source.startsWith("zh")&&meaning.words.getOrDefault("en",Collections.emptyList()).isEmpty()){
            String gloss=HanText.englishGloss(meaning.english);
            if(!gloss.isEmpty()){meaning.words.put("en",new ArrayList<>(Collections.singletonList(gloss)));meaning.variants.put("en",new ArrayList<>(Collections.singletonList(gloss)));}
        }
        if(!personal&&detected!=null&&(explicit==null||explicit.contains(detected)))mergeDirect(word,detected,enabled,locked,meanings);
        if(detected!=null){List<Meaning> nativeMeanings=wordNotes.meanings(detected,word);
            if(("es".equals(detected)&&(word.equalsIgnoreCase("fuimos")||word.equalsIgnoreCase("estamos"))||"de".equals(detected)&&word.equals("OP"))&&nativeMeanings.stream().anyMatch(m->!m.translationInput.isEmpty())){meanings.clear();meanings.addAll(nativeMeanings);}
            else if(meanings.isEmpty())meanings.addAll(nativeMeanings);
        }
        for(Meaning meaning:meanings)if(Arrays.asList(TranslationSensePolicy.BETTER,TranslationSensePolicy.BEST,"00ed4143d09f9c28bca74b04","b7e265c87008aa74d5f69970").contains(meaning.id)){meaning.translationInput=meaning.sourceWord;meaning.translationLanguage="en";}
        Set<String> displayed=new HashSet<>();meanings.removeIf(m->!displayed.add(DetailText.identity(m.english)+"|"+m.words.toString()));
        return meanings;
    }
    /**
     * Direct per-pair edges come first. Targets without a direct edge keep the English-sense words, marked viaEnglish.
     * Without direct data for the source language (v1 packs), meanings are left exactly as the sense path built them.
     */
    private void mergeDirect(String word,String source,Set<String> enabled,String locked,List<Meaning> meanings){
        if(!directRows.hasDirect(source))return;
        for(Meaning meaning:meanings)if(source.equals(meaning.source))DirectTranslations.markFallback(meaning.words,source,meaning.viaEnglish);
        List<DirectTranslations.Group> groups=DirectTranslations.lookup(directRows,word,source,enabled);
        if(groups.isEmpty())return;
        Meaning primary=null;for(Meaning meaning:meanings)if(source.equals(meaning.source)){primary=meaning;break;}
        // A sense the user locked on the English path still wins over direct choices.
        boolean lockedFallback=locked!=null&&primary!=null&&primary.id.equals(locked)&&!DirectTranslations.locks(groups,locked);
        DirectTranslations.order(groups,locked);
        List<Meaning> direct=new ArrayList<>();
        for(DirectTranslations.Group group:groups){
            Meaning meaning=new Meaning(source,DirectTranslations.label(group,primary==null?null:primary.english,groups.size()),group.id,group.sourceWord);
            meaning.direct=true;meaning.labels.putAll(group.labels);
            if(group.form!=null){meaning.gender=group.form.gender;meaning.number=group.form.number;meaning.pos=group.form.pos.isEmpty()?group.pos:group.form.pos;}else meaning.pos=group.pos;
            if(primary!=null)meaning.languages.addAll(primary.languages);if(meaning.languages.isEmpty())meaning.languages.add(source);
            Map<String,List<String>> words=DirectTranslations.fill(group,primary==null?null:primary.words,enabled,source,meaning.viaEnglish);
            for(Map.Entry<String,List<String>> entry:words.entrySet()){
                String code=entry.getKey();List<String> values=new ArrayList<>();
                // Words borrowed from another direct sense of this lookup are direct too.
                boolean own=!code.equals(source)&&!meaning.viaEnglish.contains(code)&&(group.words.containsKey(code)||group.ranked.containsKey(code));
                for(String value:entry.getValue()){String shown=own?inflectedTarget(code,value,meaning):value;if(!values.contains(shown))values.add(shown);}
                meaning.words.put(code,values);
                List<String> variants=!own&&primary!=null&&primary.variants.containsKey(code)?primary.variants.get(code):values;
                meaning.variants.put(code,new ArrayList<>(variants));
            }
            direct.add(meaning);
        }
        if(lockedFallback){meanings.addAll(1,direct);}else meanings.addAll(0,direct);
    }
    private final Map<String,Boolean> directLanguages=new HashMap<>();
    /** Contract (1) of docs/form-lemma-order-vectors.json, as written there. Args: typed word, language, folded. */
    static final String FORM_LEMMAS_SQL="SELECT lemma, max(word=? COLLATE NOCASE) FROM inflections WHERE language=? AND folded=? GROUP BY lemma ORDER BY 2 DESC, lemma LIMIT 12";
    private final DirectTranslations.Rows directRows=new DirectTranslations.Rows(){
        public boolean hasDirect(String language){
            if(db==null)return false;
            Boolean known=directLanguages.get(language);if(known!=null)return known;
            boolean present;
            // Aggregates built before schema v2 support have no table.
            try(Cursor c=db.rawQuery("SELECT 1 FROM direct_translations WHERE src_lang=? LIMIT 1",new String[]{language})){present=c.moveToFirst();}catch(RuntimeException missing){present=false;}
            directLanguages.put(language,present);return present;
        }
        public List<DirectTranslations.Edge> edges(String language,String folded,String word,Collection<String> targets){
            List<DirectTranslations.Edge> edges=new ArrayList<>();if(db==null||targets.isEmpty())return edges;
            StringBuilder query=new StringBuilder("SELECT src_word,tgt_lang,tgt_word,sense_id,sense_label,pos,rank FROM direct_translations WHERE src_lang=? AND src_folded=? AND tgt_lang IN (");
            List<String> args=new ArrayList<>(Arrays.asList(language,folded));
            for(String target:targets){query.append(args.size()>2?",?":"?");args.add(target);}
            // Prefer the typed spelling (German Weg vs weg); rank is per (src_lang,src_word,tgt_lang).
            query.append(") ORDER BY (src_word=?) DESC,rank,tgt_lang LIMIT 240");args.add(word);
            try(Cursor c=db.rawQuery(query.toString(),args.toArray(new String[0]))){
                while(c.moveToNext())edges.add(new DirectTranslations.Edge(c.getString(0),c.getString(1),c.getString(2),c.getString(3),c.getString(4),c.getString(5),c.isNull(6)?Integer.MAX_VALUE:c.getInt(6)));
            }catch(RuntimeException missing){edges.clear();}
            return edges;
        }
        public boolean source(String language,String folded,String word){
            if(db==null)return false;
            try(Cursor c=db.rawQuery("SELECT 1 FROM direct_translations WHERE src_lang=? AND src_folded=? AND src_word=? COLLATE NOCASE LIMIT 1",new String[]{language,folded,word})){return c.moveToFirst();}catch(RuntimeException missing){return false;}
        }
        public Map<String,Integer> labelTargets(String language,String folded){
            Map<String,Integer> counts=new HashMap<>();if(db==null)return counts;
            try(Cursor c=db.rawQuery("SELECT sense_label,count(DISTINCT tgt_lang) FROM direct_translations WHERE src_lang=? AND src_folded=? AND sense_label!='' GROUP BY sense_label",new String[]{language,folded})){
                while(c.moveToNext())counts.put(c.getString(0),c.getInt(1));
            }catch(RuntimeException missing){counts.clear();}
            return counts;
        }
        public List<DirectTranslations.Form> forms(String language,String folded,String typed){
            List<DirectTranslations.Form> forms=new ArrayList<>();if(db==null)return forms;
            // The typed spelling first (DirectTranslations.formLemmas keeps only its lemmas: utálunk → utál, never utal).
            try(Cursor c=db.rawQuery("SELECT word,lemma,gender,number,pos FROM inflections WHERE language=? AND folded=? ORDER BY (word=? COLLATE NOCASE) DESC,word,lemma LIMIT 48",new String[]{language,folded,typed==null?"":typed})){
                while(c.moveToNext())forms.add(new DirectTranslations.Form(c.getString(0),c.getString(1),c.getString(2),c.getString(3),c.getString(4)));
            }
            return forms;
        }
    };
    private boolean collectSenses(String word,String folded,String code,String source,Cursor form,boolean exact,String locked,List<Meaning> meanings,Set<String> ids){
        String query="SELECT s.id,s.label,s.source_word,t.word FROM terms t JOIN senses s ON s.id=t.sense_id WHERE t.language=? AND t.folded=?";
        String lock=locked==null?"":locked;
        String[] args=form==null?new String[]{code,folded,lock}:new String[]{code,folded,form.getString(4),lock};
        if(form!=null)query+=" AND s.pos=?";
        query+=" ORDER BY (s.id=?) DESC";
        if(form==null)query+=",EXISTS(SELECT 1 FROM sense_preferences p WHERE p.language=t.language AND p.folded=t.folded AND p.sense_id=s.id) DESC,(EXISTS(SELECT 1 FROM native_pos n WHERE n.language=t.language AND n.folded=t.folded) AND NOT EXISTS(SELECT 1 FROM native_pos n WHERE n.language=t.language AND n.folded=t.folded AND n.pos=s.pos))";
        query+=",s.priority,t.priority";
        boolean found=false;
        try(Cursor c=db.rawQuery(query,args)){
            for(int accepted=0;accepted<24&&c.moveToNext();){
                if(exact&&!LanguageEngine.sameSpelling(word,c.getString(3),code))continue;
                found=true;accepted++;
                if(ids.add(c.getString(0))){
                    Meaning meaning=new Meaning(source,c.getString(1),c.getString(0),c.getString(2));
                    if(form!=null){meaning.gender=form.getString(2);meaning.number=form.getString(3);meaning.pos=form.getString(4);}
                    meanings.add(meaning);
                }
            }
        }
        return found;
    }
    private String inflectedTarget(String code,String value,Meaning meaning){
        boolean adjective=meaning.pos.equals("adj")&&Arrays.asList("es","fr","it","pt").contains(code)&&!meaning.gender.isEmpty();
        boolean plural=meaning.pos.equals("noun")&&meaning.number.equals("plural");
        if(!adjective&&!plural)return value;
        String query="SELECT word FROM inflections WHERE language=? AND lemma=? AND pos=? AND number=?"+(adjective?" AND gender=?":"")+" ORDER BY length(word),word LIMIT 1";
        String[] args=adjective?new String[]{code,value,meaning.pos,meaning.number,meaning.gender}:new String[]{code,value,meaning.pos,meaning.number};
        try(Cursor c=db.rawQuery(query,args)){return c.moveToFirst()?c.getString(0):value;}
    }
    static final class Etymology {
        final String word,language,text,sourceWord;
        /** v7: the Wiktionary edition the text comes from ("fr"), or null when unknown (v6 packs, bundled notes). */
        final String edition;
        /** v7 name origins only: the name's kind ("given_name", "city"…); null for a word's own origins. */
        final String kind;
        /** v7: the text's position on its edition's page (P4's `position`), or null when unknown. */
        final Integer position;
        Etymology(String word,String language,String text,String sourceWord){this(word,language,text,sourceWord,null,null,null);}
        Etymology(String word,String language,String text,String sourceWord,String edition,String kind){this(word,language,text,sourceWord,edition,kind,null);}
        Etymology(String word,String language,String text,String sourceWord,String edition,String kind,Integer position){this.word=word;this.language=language;this.text=text;this.sourceWord=sourceWord;this.edition=edition;this.kind=kind;this.position=position;}
    }
    List<Etymology> etymologies(String code,String word){
        if(code==null)return new ArrayList<>();
        // Only attested lemma relationships; never guess by stripping suffixes.
        Set<String> visited=new HashSet<>();List<String> pending=new ArrayList<>();pending.add(word);
        for(int i=0;i<pending.size()&&i<16;i++){
            String form=pending.get(i);if(form.isEmpty()||!visited.add(LanguageEngine.fold(form)))continue;
            List<Etymology> values=directEtymologies(code,form);if(!values.isEmpty())return values;
            pending.addAll(wordNotes.lemmas(code,form));
            // Spelling before fold (form-lemma-order-vectors.json): the typed spelling's own lemmas, else the fold's.
            if(db!=null)try(Cursor c=db.rawQuery(FORM_LEMMAS_SQL,new String[]{form,code,LanguageEngine.fold(form)})){boolean exact=false;while(c.moveToNext()){if(c.getInt(1)==1)exact=true;else if(exact)break;pending.add(c.getString(0));}}
        }return new ArrayList<>();
    }
    private List<Etymology> directEtymologies(String code,String word){
        List<Etymology> values=new ArrayList<>();
        JSONObject curated=appContext==null?null:UiText.originNote(appContext,code,word);
        if(curated!=null){values.add(new Etymology(word,code,curated.optString("en"),word));return values;}
        String ui=uiLanguage();
        if(db!=null)readEtymologies(db,code,word,values,ui);
        if(appContext!=null)try(SQLiteDatabase pack=LanguagePacks.openDetail(appContext,"etymology")){
            if(pack!=null)readEtymologies(pack,code,word,values,ui);
        }catch(Exception ignored){} // Removing a pack can race with a lookup.
        return OriginEditions.byEdition(values,e->e.edition,e->e.position,ui);
    }
    private static void readEtymologies(SQLiteDatabase database,String code,String word,List<Etymology> values,String ui){
        // The word's own lineage leads (OriginOrder): rows keep no page order, and shortest-first led with coinages.
        List<String[]> rows=new ArrayList<>();
        try(Cursor cursor=database.rawQuery("SELECT word,text,source_word FROM etymologies WHERE language=? AND folded=? LIMIT 64",new String[]{code,LanguageEngine.fold(word)})){
            while(cursor.moveToNext())rows.add(new String[]{cursor.getString(0),cursor.getString(1),cursor.getString(2)});
        }
        // v7: each row's Wiktionary edition; the UI language's edition leads, then English (OriginEditions).
        // v6 packs have no origin_editions table: every edition is unknown and the order is exactly as before.
        List<String[]> editions=editionRows(database,code,word);
        List<Etymology> found=new ArrayList<>();
        for(String[] row:OriginOrder.order(rows,word,rows.size()))found.add(new Etymology(row[0],code,row[1],row[2],OriginEditions.edition(editions,row[1]),null,OriginEditions.position(editions,row[1])));
        List<Etymology> ordered=OriginEditions.byEdition(found,e->e.edition,e->e.position,ui);
        for(Etymology entry:ordered.subList(0,Math.min(4,ordered.size())))
            if(values.stream().noneMatch(value->value.text.equals(entry.text)))values.add(entry);
    }
    private static List<String[]> editionRows(SQLiteDatabase database,String code,String word){
        List<String[]> rows=new ArrayList<>();
        try(Cursor cursor=database.rawQuery(OriginEditions.EDITION_QUERY,new String[]{code,LanguageEngine.fold(word)})){
            while(cursor.moveToNext())rows.add(new String[]{cursor.getString(0),cursor.getString(1),cursor.getString(2)});
        }catch(RuntimeException missing){rows.clear();} // v6 packs: no table.
        return rows;
    }
    /**
     * v7 proper-name origins ("Rosa", "Madrid"), kept apart from the word's own origins: never in etymologies(),
     * suggestions or translations. Slur paragraphs are dropped; UI edition first, then English.
     */
    List<Etymology> nameOrigins(String code,String word){
        List<Etymology> found=new ArrayList<>();if(code==null||word==null||word.isEmpty())return found;
        if(db!=null)readNames(db,code,word,found);
        if(appContext!=null)try(SQLiteDatabase pack=LanguagePacks.openDetail(appContext,"etymology")){
            if(pack!=null)readNames(pack,code,word,found);
        }catch(Exception ignored){} // Removing a pack can race with a lookup.
        List<Etymology> ordered=OriginEditions.byEdition(found,e->e.edition,e->e.position,uiLanguage());
        return ordered.size()>OriginEditions.NAME_LIMIT?new ArrayList<>(ordered.subList(0,OriginEditions.NAME_LIMIT)):ordered;
    }
    private static void readNames(SQLiteDatabase database,String code,String word,List<Etymology> values){
        List<String[]> rows=new ArrayList<>();Map<String,String[]> extra=new HashMap<>();
        try(Cursor cursor=database.rawQuery(OriginEditions.NAME_QUERY,new String[]{code,LanguageEngine.fold(word)})){
            while(cursor.moveToNext()){
                String text=SensitiveTerms.clean(cursor.getString(1));if(text.isEmpty())continue;
                rows.add(new String[]{cursor.getString(0),text,cursor.getString(0)});extra.put(text,new String[]{cursor.getString(2),cursor.getString(3),cursor.getString(4)});
            }
        }catch(RuntimeException missing){return;} // v6 packs: no table.
        for(String[] row:OriginOrder.order(rows,word,rows.size())){
            if(values.stream().noneMatch(value->value.text.equals(row[1]))){String[] more=extra.get(row[1]);values.add(new Etymology(row[0],code,row[1],row[0],more[1],more[0]==null?"":more[0],OriginEditions.parsePosition(more[2])));}
        }
    }
    private String uiLanguage(){return appContext==null?null:UiText.language(appContext);}
    static List<String> optionalDetails(Context context,String kind,String code,String word){
        List<String> values=new ArrayList<>();
        if(code==null)return values;
        try(SQLiteDatabase pack=LanguagePacks.openDetail(context,kind)){
            if(pack!=null)try(Cursor cursor=pack.rawQuery("SELECT value FROM details WHERE language=? AND folded=? ORDER BY "+(LanguagePacks.rankedDetail(context,kind)?"rank,":"")+"length(value),value LIMIT 16",new String[]{code,LanguageEngine.fold(word)})){
                while(cursor.moveToNext())values.add(cursor.getString(0));
            }
        }catch(Exception ignored){} // Bundled details remain available on a failed read.
        return values;
    }
}
