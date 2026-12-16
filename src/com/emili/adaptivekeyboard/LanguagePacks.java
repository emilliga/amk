package com.emili.adaptivekeyboard;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import org.json.*;
import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.GZIPInputStream;

/** Only fixed, public dictionary URLs are requested. Never receives editor text. */
final class LanguagePacks {
    private static final String[] TABLES={"vocabulary","senses","terms","etymologies","capitalization","native_pos","inflections","sense_preferences","readings"};
    interface Progress { void update(String state); }
    static String read(InputStream in)throws IOException{
        try(InputStream input=in;ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] bytes=new byte[8192];int n;while((n=input.read(bytes))!=-1)out.write(bytes,0,n);return out.toString("UTF-8");
        }
    }
    static final List<String> DETAIL_KINDS=Collections.unmodifiableList(Arrays.asList("etymology","meanings","synonyms"));
    private static JSONObject cachedCatalog, cachedDetails;
    private static final Object CATALOG_LOCK=new Object();
    static JSONObject catalog(Context c)throws Exception{synchronized(CATALOG_LOCK){if(cachedCatalog==null)cachedCatalog=new JSONObject(read(c.getAssets().open("language-packs.json"))).getJSONObject("packs");return cachedCatalog;}}
    private static File directory(Context c){File dir=new File(c.getFilesDir(),"language-packs");dir.mkdirs();return dir;}
    private static JSONObject info(Context c,String code)throws Exception{
        JSONObject value;
        if(DETAIL_KINDS.contains(code)){
            synchronized(CATALOG_LOCK){
                if(cachedDetails==null)cachedDetails=new JSONObject(read(c.getAssets().open("android-detail-packs.json")));
                value=cachedDetails.getJSONObject(code);
            }
        }else{
            if(!Arrays.asList(LanguageEngine.CODES).contains(code))throw new IOException("Unsupported language");
            value=catalog(c).getJSONObject(code);
        }
        if(!supportedSchema(value.optInt("schema",0))||!value.getString("database_sha256").matches("[a-f0-9]{64}"))throw new IOException("Unsupported dictionary");return value;
    }
    /** Schema 2 adds direct_translations; v1 packs remain valid. */
    /** P6 item 13: a language is offered in setup only when this build's pack catalog lists it. */
    static boolean offered(Context c,String code){return LanguageEngine.keyboardOnly(code)||listed(c,code);}
    static boolean listed(Context c,String code){try{return catalog(c).has(code);}catch(Exception e){return false;}}
    /** Sanskrit before the catalog lists its pack: the keyboard works, there is nothing to download yet. */
    static boolean keyboardOnly(Context c,String code){return LanguageEngine.keyboardOnly(code)&&!listed(c,code);}
    static final String KEYBOARD_ONLY="Keyboard ready · dictionary coming soon";
    /** P6 item 24: P4 marks packs whose readings.rank is word frequency; older packs rank in dictionary order. */
    static boolean frequencyRanks(Context c,String code){try{return "frequency".equals(catalog(c).getJSONObject(code).optString("reading_rank"));}catch(Exception e){return false;}}
    static boolean supportedSchema(int schema){return schema==1||schema==2;}
    static File file(Context c,String code)throws Exception{return new File(directory(c),code+"-"+info(c,code).getString("database_sha256").substring(0,16)+".sqlite");}
    static boolean installed(Context c,String code){try{return file(c,code).length()==info(c,code).getLong("database_bytes");}catch(Exception e){return false;}}
    /** P6 item 7: older pack files for this language, from an earlier catalog. */
    static List<File> olderVersions(Context c,String code){
        List<File> out=new ArrayList<>();
        try{String current=file(c,code).getName();File[] files=directory(c).listFiles();if(files!=null)for(File f:files)if(PackDownload.olderVersion(f.getName(),code,current))out.add(f);}catch(Exception ignored){}
        return out;
    }
    /** An earlier version is installed but the current catalog's pack is not: it needs an update. */
    static boolean outdated(Context c,String code){return !installed(c,code)&&!olderVersions(c,code).isEmpty();}
    static boolean unmetered(Context c){
        android.net.ConnectivityManager manager=(android.net.ConnectivityManager)c.getSystemService(Context.CONNECTIVITY_SERVICE);
        if(manager==null)return false;
        android.net.NetworkCapabilities caps=manager.getNetworkCapabilities(manager.getActiveNetwork());
        return caps!=null&&caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)&&!manager.isActiveNetworkMetered();
    }
    /**
     * rc40 ANR fix (28 Nov 2026): downloads, removals and the combined dictionary serialise on this
     * private lock, held for minutes while a pack downloads and decompresses. Nothing on the main
     * thread may take it. It used to be the class lock, which updateOutdated also took on the
     * keyboard's main thread, so opening a text field during a download froze AMK.
     */
    /** Downloads and removals. The combined library has its own lock (LIBRARY_LOCK): a download never waits for it. */
    static final Object PACK_LOCK=new Object();
    /** Owner, rc46: downloads first, one rebuild after a batch, the previous library kept until then (LibraryBuild). */
    static final LibraryBuild LIBRARY=new LibraryBuild();
    private static final java.util.concurrent.locks.ReentrantLock LIBRARY_LOCK=new java.util.concurrent.locks.ReentrantLock();
    private static final java.util.concurrent.ScheduledExecutorService LIBRARY_WORKER=java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r->{Thread t=new Thread(r,"amk-offline-library");t.setDaemon(true);t.setPriority(Thread.MIN_PRIORITY);return t;});
    /** Rebuilds the combined library once, after a quiet DELAY_MS, unless something changes again first. */
    static void scheduleLibrary(Context context){
        final Context c=context.getApplicationContext();final int token=LIBRARY.generation();
        LIBRARY.schedule(true);
        LIBRARY_WORKER.schedule(()->{
            if(!LIBRARY.due(token))return; // a later change scheduled its own build
            try{buildLatest(c);}catch(Exception ignored){}finally{if(LIBRARY.due(token))LIBRARY.schedule(false);DictionaryStore.requestRetry();}
        },LibraryBuild.DELAY_MS,java.util.concurrent.TimeUnit.MILLISECONDS);
    }
    /** Marks a download as queued, before it waits for its turn on a download executor. */
    static void queue(String code){LIBRARY.queued(code);}
    /** A queued download that will not run after all. */
    static void unqueue(Context c,String code){if(LIBRARY.finished(code))scheduleLibrary(c);}
    /** Lock-free 6-hour throttle for background updates. */
    static final PackDownload.Throttle UPDATE_THROTTLE=new PackDownload.Throttle(6*60*60*1000L);
    /**
     * Updates selected languages whose installed pack is from an earlier catalog, in the background
     * and on unmetered networks only, at most once every 6 hours per process. The older file stays
     * on the phone until the new one verifies, then it is deleted.
     */
    static void updateOutdated(Context context,java.util.concurrent.Executor executor){
        Context c=context.getApplicationContext();long now=System.currentTimeMillis();
        if(!unmetered(c))return; // try again on the next field once Wi-Fi is back
        if(!UPDATE_THROTTLE.claim(now))return; // never blocks: a download may hold PACK_LOCK for minutes
        executor.execute(()->{
            for(String code:Preferences.enabled(c)){
                if(!PackDownload.autoUpdate(true,outdated(c,code),unmetered(c)))continue;
                try{download(c,code,state->{});}catch(Exception ignored){}
            }
            // Owner, 16 Dec 2026 ("Yes, synonyms first"): the open-wordnet synonyms pack arrives by itself on Wi-Fi.
            if(detailSelected(c,SYNONYMS)&&!installed(c,SYNONYMS)&&unmetered(c))try{download(c,SYNONYMS,state->{});}catch(Exception ignored){}
        });
    }
    static String size(Context c,String code){try{return String.format(Locale.ROOT,"%.1f MB",info(c,code).getLong("compressed_bytes")/1048576.0);}catch(Exception e){return "Unavailable";}}
    static void remove(Context c,String code)throws Exception{synchronized(PACK_LOCK){removeLocked(c,code);}if(!DETAIL_KINDS.contains(code)&&LIBRARY.pending()==0)scheduleLibrary(c);}
    private static void removeLocked(Context c,String code)throws Exception{
        File target=file(c,code);if(target.exists()&&!target.delete())throw new IOException("Cannot remove dictionary");
        // The previous combined library stays in use until the new one is built (LibraryBuild).
        if(!DETAIL_KINDS.contains(code)){LIBRARY.changed();DictionaryStore.requestRetry();}
    }
    static String digest(MessageDigest hash){StringBuilder out=new StringBuilder();for(byte b:hash.digest())out.append(String.format(Locale.ROOT,"%02x",b&255));return out.toString();}
    static void download(Context c,String code,Progress progress)throws Exception{
        boolean library=!DETAIL_KINDS.contains(code);if(library)LIBRARY.queued(code);
        try{synchronized(PACK_LOCK){downloadLocked(c,code,progress);}}
        finally{if(library&&LIBRARY.finished(code))scheduleLibrary(c);}
    }
    private static void downloadLocked(Context c,String code,Progress progress)throws Exception{
        if(installed(c,code)){progress.update("Ready offline");return;}
        JSONObject pack=info(c,code);File dir=directory(c),target=file(c,code),compressed=new File(dir,code+".download"),temp=new File(dir,code+".tmp");
        long bytes=pack.getLong("compressed_bytes"),expanded=pack.getLong("database_bytes");
        long existing=0;for(String language:LanguageEngine.CODES)if(installed(c,language))existing+=file(c,language).length();
        long replaced=0;for(File old:olderVersions(c,code))replaced+=old.length();
        if(dir.getUsableSpace()<PackDownload.requiredSpace(expanded,bytes,DETAIL_KINDS.contains(code)?0:existing,replaced))throw new IOException("Free storage needed");
        URL url=new URL(pack.getString("url")),fallback=new URL(pack.getString("fallback_url"));
        if(!url.getProtocol().equals("https")||!url.getHost().equals("github.com")||!url.getPath().startsWith("/emilliga/amk-language-packs/releases/download/"))throw new IOException("Invalid dictionary host");
        if(!fallback.getProtocol().equals("https")||!fallback.getHost().equals("api.github.com")||!fallback.getPath().matches("/repos/emilliga/amk-language-packs/releases/assets/[0-9]+"))throw new IOException("Invalid dictionary fallback");
        java.util.function.BooleanSupplier wanted=()->DETAIL_KINDS.contains(code)?detailSelected(c,code):Preferences.enabled(c).contains(code);
        MessageDigest hash;long count;
        try{
            PackDownload.fetch(new URL[]{url,fallback},compressed,bytes,pack.getString("compressed_sha256"),wanted,progress::update);
            PackDownload.check(wanted);
            progress.update("Preparing offline dictionary");hash=MessageDigest.getInstance("SHA-256");count=0;
            try(InputStream in=new GZIPInputStream(new FileInputStream(compressed));OutputStream out=new FileOutputStream(temp)){
                // Checking the selection reads preferences, so do it about once per megabyte, not per 32 KB buffer.
                byte[] buffer=new byte[32768];int n;long checked=0;while((n=in.read(buffer))!=-1){if(count-checked>=PackDownload.CHECK_INTERVAL){PackDownload.check(wanted);checked=count;}count+=n;if(count>expanded)throw new IOException("Dictionary size mismatch");out.write(buffer,0,n);hash.update(buffer,0,n);}
            }
            if(count!=expanded||!digest(hash).equals(pack.getString("database_sha256")))throw new IOException("Dictionary integrity check failed");
            try(SQLiteDatabase test=SQLiteDatabase.openDatabase(temp.getPath(),null,SQLiteDatabase.OPEN_READONLY);Cursor check=test.rawQuery("PRAGMA quick_check",null)){
                if(!check.moveToFirst()||!check.getString(0).equals("ok"))throw new IOException("Invalid dictionary");
            }
            PackDownload.check(wanted);
            if(!temp.renameTo(target))throw new IOException("Cannot install dictionary");
            // P6 item 7: the new pack verified, so the earlier version goes, with the combined dictionary built from it.
            for(File old:olderVersions(c,code))old.delete();
            if(!DETAIL_KINDS.contains(code))DictionaryStore.requestRetry();
            progress.update("Ready offline");
        }finally{compressed.delete();temp.delete();if(!wanted.getAsBoolean())remove(c,code);}
    }
    static final String SYNONYMS="synonyms";
    /** Synonyms are on unless turned off; etymology and meanings detail packs stay off (no setting since rc33). */
    static boolean detailSelected(Context c,String code){return Preferences.get(c).getBoolean("detail-pack-"+code,SYNONYMS.equals(code));}
    /** android-details-v2 synonyms carry a rank (0 = shares the most senses); older detail packs are ordered by length. */
    static boolean rankedDetail(Context c,String code){try{return info(c,code).optBoolean("ranked",false);}catch(Exception e){return false;}}
    static SQLiteDatabase openDetail(Context c,String code)throws Exception{
        if(!detailSelected(c,code)||!installed(c,code))return null;
        return SQLiteDatabase.openDatabase(file(c,code).getPath(),null,SQLiteDatabase.OPEN_READONLY);
    }
    static String failureMessage(Exception error){
        if(error instanceof UnknownHostException)return "Cannot reach dictionary server · reconnect or try another network. Reopen AMK to retry.";
        if(error instanceof java.net.SocketException||error instanceof java.net.SocketTimeoutException||error instanceof EOFException)return "Connection interrupted · reconnect, then reopen AMK or uncheck and reselect.";
        if(error.getMessage()!=null&&error.getMessage().contains("storage"))return "Free storage needed · make space, then reopen AMK.";
        return "Dictionary unavailable · reopen AMK or uncheck and reselect to retry.";
    }
    static String fingerprint(Context c){StringBuilder value=new StringBuilder();for(String code:LanguageEngine.CODES)if(installed(c,code))try{value.append(file(c,code).getName()).append(';');}catch(Exception ignored){}return value.toString();}
    private static void clearAggregates(Context c,File keep){File[] old=directory(c).listFiles();if(old!=null)for(File f:old)if(f.getName().startsWith("combined-")&&f.getName().endsWith(".sqlite")&&!f.equals(keep))f.delete();}
    private static volatile String bundledHash;
    /** The bundled assets' hash; they don't change while the app runs, so it is computed once. */
    private static String bundledHash(Context c)throws Exception {
        String known=bundledHash;if(known!=null)return known;
        return bundledHash=computeBundledHash(c);
    }
    private static String computeBundledHash(Context c)throws Exception {
        MessageDigest hash=MessageDigest.getInstance("SHA-256");
        for(String name:new String[]{"bundled-dictionary.json","starter-vocabulary.json","common-dictionary.json"})try(InputStream in=c.getAssets().open(name)){byte[] bytes=new byte[8192];int n;while((n=in.read(bytes))!=-1)hash.update(bytes,0,n);}
        return digest(hash);
    }
    private static void installBundle(Context c,SQLiteDatabase db)throws Exception {
        JSONObject bundle=new JSONObject(read(c.getAssets().open("bundled-dictionary.json")));
        JSONArray senses=bundle.getJSONArray("senses");
        db.beginTransaction();try{
            for(int i=0;i<senses.length();i++){
                JSONObject sense=senses.getJSONObject(i),terms=sense.getJSONObject("terms");String id=sense.getString("id");
                db.execSQL("INSERT OR IGNORE INTO senses VALUES(?,?,?,?,?,?)",new Object[]{id,sense.optString("definition",sense.getString("concept")),sense.optString("pos"),"en",sense.getString("concept"),sense.optInt("priority",200)});
                for(Iterator<String> keys=terms.keys();keys.hasNext();){String code=keys.next();JSONArray words=terms.getJSONArray(code);
                    for(int j=0;j<words.length();j++){String word=words.getString(j),folded=LanguageEngine.fold(word);
                        db.execSQL("INSERT OR IGNORE INTO terms VALUES(?,?,?,?,?,?)",new Object[]{id,code,word,folded,j,""});
                        db.execSQL("INSERT OR IGNORE INTO vocabulary VALUES(?,?,?,?)",new Object[]{code,word,folded,50000+j});
                    }
                }
            }
            installDirect(db,bundle.optJSONObject("direct"));
            JSONArray excluded=bundle.optJSONArray("excludedSenses");
            if(excluded!=null)for(int i=0;i<excluded.length();i++){db.execSQL("DELETE FROM terms WHERE sense_id=?",new Object[]{excluded.getString(i)});db.execSQL("DELETE FROM direct_translations WHERE sense_id=?",new Object[]{excluded.getString(i)});}
            JSONObject starters=new JSONObject(read(c.getAssets().open("starter-vocabulary.json"))).getJSONObject("packs");
            for(Iterator<String> codes=starters.keys();codes.hasNext();){String code=codes.next();JSONArray words=starters.getJSONObject(code).getJSONArray("words");for(int i=0;i<words.length();i++){JSONArray entry=words.getJSONArray(i);String word=entry.getString(0);db.execSQL("INSERT OR IGNORE INTO vocabulary VALUES(?,?,?,?)",new Object[]{code,word,LanguageEngine.fold(word),entry.getInt(1)});db.execSQL("UPDATE vocabulary SET rank=min(rank,?) WHERE language=? AND word=?",new Object[]{entry.getInt(1),code,word});}}
            JSONObject origins=bundle.getJSONObject("origins");
            for(Iterator<String> keys=origins.keys();keys.hasNext();){String key=keys.next();int colon=key.indexOf(':');String code=key.substring(0,colon),folded=key.substring(colon+1);db.execSQL("INSERT OR IGNORE INTO etymologies VALUES(?,?,?,?,?)",new Object[]{code,folded,folded,origins.getString(key),folded});}
            JSONObject plurals=bundle.getJSONObject("nounPlurals");
            for(Iterator<String> codes=plurals.keys();codes.hasNext();){String code=codes.next();JSONObject words=plurals.getJSONObject(code);for(Iterator<String> lemmas=words.keys();lemmas.hasNext();){String lemma=lemmas.next(),word=words.getString(lemma);db.execSQL("INSERT OR IGNORE INTO inflections VALUES(?,?,?,?,?,?,?)",new Object[]{code,LanguageEngine.fold(word),word,lemma,"","plural","noun"});}}
            JSONObject defaults=bundle.getJSONObject("defaults");
            for(Iterator<String> keys=defaults.keys();keys.hasNext();){String key=keys.next();int colon=key.indexOf(':');db.execSQL("INSERT OR IGNORE INTO sense_preferences VALUES(?,?,?)",new Object[]{key.substring(0,colon),key.substring(colon+1),defaults.getString(key)});}
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }
    /**
     * Optional bundled first-ranked edges, compact form {"es":{"mono":"de=Affe;en=monkey"}}; an array form
     * [{"t":"de","w":"Affe","r":0,"s":"sense","l":"label","p":"noun","o":"mono"}] is also read.
     * Redundant with the common DB on Android, so it only fills (src_lang,src_folded,tgt_lang) gaps.
     */
    private static void installDirect(SQLiteDatabase db,JSONObject direct)throws JSONException{
        if(direct==null)return;
        for(Iterator<String> sources=direct.keys();sources.hasNext();){String source=sources.next();JSONObject words=direct.optJSONObject(source);if(words==null)continue;
            for(Iterator<String> keys=words.keys();keys.hasNext();){String key=keys.next();String folded=LanguageEngine.fold(key);
                Object value=words.opt(key);
                if(value instanceof String){
                    int rank=0;
                    for(String pair:((String)value).split(";")){int equals=pair.indexOf('=');if(equals<=0||equals==pair.length()-1)continue;
                        insertDirectGap(db,source,folded,key,pair.substring(0,equals).trim(),pair.substring(equals+1).trim(),"","","",rank++);
                    }
                }else if(value instanceof JSONArray){JSONArray edges=(JSONArray)value;
                    for(int i=0;i<edges.length();i++){JSONObject edge=edges.optJSONObject(i);if(edge==null)continue;
                        insertDirectGap(db,source,folded,edge.optString("o",key),edge.optString("t"),edge.optString("w"),edge.optString("s"),edge.optString("l"),edge.optString("p"),edge.optInt("r",i));
                    }
                }
            }
        }
    }
    private static void insertDirectGap(SQLiteDatabase db,String source,String folded,String sourceWord,String target,String word,String sense,String label,String pos,int rank){
        if(target.isEmpty()||word.isEmpty())return;
        try(Cursor existing=db.rawQuery("SELECT 1 FROM direct_translations WHERE src_lang=? AND src_folded=? AND tgt_lang=? LIMIT 1",new String[]{source,folded,target})){if(existing.moveToFirst())return;}
        db.execSQL("INSERT OR IGNORE INTO direct_translations("+DirectTranslations.COLUMNS+") VALUES(?,?,?,?,?,?,?,?,?,?,?)",new Object[]{source,folded,sourceWord,target,word,sense,label,pos,rank,"bundle",null});
    }
    /**
     * v7's optional origin tables (origin_editions, name_origins), copied only when the attached pack has them,
     * by explicit columns. v6 packs lack them and copy exactly as before.
     */
    private static void copyOrigins(SQLiteDatabase db,String schema){
        for(String[] table:new String[][]{{OriginEditions.EDITIONS,OriginEditions.EDITION_COLUMNS},{OriginEditions.NAMES,OriginEditions.NAME_COLUMNS}}){
            boolean present;
            try(Cursor found=db.rawQuery("SELECT 1 FROM "+schema+".sqlite_master WHERE type='table' AND name=?",new String[]{table[0]})){present=found.moveToFirst();}
            if(present)db.execSQL("INSERT OR IGNORE INTO "+table[0]+"("+table[1]+") SELECT "+table[1]+" FROM "+schema+"."+table[0]);
        }
    }
    /** Copies direct edges only when the attached database (v2) has the table. Explicit columns, never positional. */
    private static void copyDirect(SQLiteDatabase db,String schema){
        boolean present;
        try(Cursor table=db.rawQuery("SELECT 1 FROM "+schema+".sqlite_master WHERE type='table' AND name=?",new String[]{DirectTranslations.TABLE})){present=table.moveToFirst();}
        if(present)db.execSQL("INSERT OR IGNORE INTO direct_translations("+DirectTranslations.COLUMNS+") SELECT "+DirectTranslations.COLUMNS+" FROM "+schema+".direct_translations");
    }
    private static void installCommon(Context c,SQLiteDatabase db)throws Exception{
        JSONObject info=new JSONObject(read(c.getAssets().open("common-dictionary.json")));
        File source=new File(directory(c),"common-"+info.getString("database_sha256").substring(0,16)+".sqlite");
        if(!source.exists()){
            File temp=new File(source.getPath()+".tmp");boolean complete=false;
            try{MessageDigest hash=MessageDigest.getInstance("SHA-256");long count=0;
                try(InputStream input=new GZIPInputStream(c.getAssets().open("common-dictionary.amkdict"));OutputStream output=new FileOutputStream(temp)){
                    byte[] bytes=new byte[65536];int n;while((n=input.read(bytes))!=-1){count+=n;if(count>info.getLong("database_bytes"))throw new IOException("Invalid common dictionary size");hash.update(bytes,0,n);output.write(bytes,0,n);}
                }
                if(count!=info.getLong("database_bytes")||!digest(hash).equals(info.getString("database_sha256")))throw new IOException("Invalid common dictionary hash");
                if(!temp.renameTo(source))throw new IOException("Cannot prepare common dictionary");complete=true;
            }finally{if(!complete)temp.delete();}
        }
        db.execSQL("ATTACH DATABASE ? AS common",new Object[]{source.getPath()});
        db.beginTransaction();try{
            for(String table:TABLES)db.execSQL("INSERT OR IGNORE INTO "+table+" SELECT * FROM common."+table);
            copyDirect(db,"common");copyOrigins(db,"common");
            // Reviewed preferences also repair previously downloaded pack rankings.
            db.execSQL("INSERT OR REPLACE INTO sense_preferences SELECT * FROM common.sense_preferences");
            db.setTransactionSuccessful();
        }finally{db.endTransaction();db.execSQL("DETACH DATABASE common");}
        // The aggregate owns its copy. Do not retain a duplicate expanded database.
        source.delete();
    }
    /** The library to read: its file, and whether it already has every installed pack (else a rebuild follows). */
    static final class Library{final File file;final boolean latest;Library(File file,boolean latest){this.file=file;this.latest=latest;}}
    /** What a library is built from besides the packs: the bundled assets and the library format. */
    private static String base(Context c)throws Exception{return "bundled-"+bundledHash(c)+";origins-v7-p4";}
    private static File target(Context c)throws Exception{
        // "origins-v7": aggregates built before rc43 lack origin_editions and name_origins, so they are rebuilt once.
        String signature=fingerprint(c)+";"+base(c);
        MessageDigest hash=MessageDigest.getInstance("SHA-256");hash.update(signature.getBytes("UTF-8"));
        return new File(directory(c),"combined-"+digest(hash).substring(0,16)+".sqlite");
    }
    /** The newest complete combined library other than the target, if any. */
    private static File previous(Context c,File target){
        File best=null;File[] all=directory(c).listFiles();
        if(all!=null)for(File f:all)if(f.getName().startsWith("combined-")&&f.getName().endsWith(".sqlite")&&!f.equals(target)&&(best==null||f.lastModified()>best.lastModified()))best=f;
        return best;
    }
    /**
     * Owner, rc46: the library for the keyboard now (LibraryBuild.decide). The up-to-date one if built; while downloads
     * are pending or a rebuild runs, the previous one (null if there is none); otherwise the previous one while a
     * background rebuild starts, or, with none at all, a build here.
     */
    static Library library(Context c)throws Exception{
        File target=target(c),previous=previous(c,target);
        LibraryBuild.Decision decision=LibraryBuild.decide(target.exists(),previous!=null,LIBRARY.pending(),LIBRARY.building()||LIBRARY_LOCK.isLocked());
        switch(decision){
            case TARGET:if(previous!=null&&!LIBRARY_LOCK.isLocked())clearAggregates(c,target);return new Library(target,true);
            case PREVIOUS:if(!LIBRARY.scheduled()&&!LIBRARY.building()&&LIBRARY.pending()==0)scheduleLibrary(c);return new Library(previous,false);
            case WAIT:return null;
            default:try{File built=buildLatest(c);return built==null?null:new Library(built,true);}catch(LibraryBuild.Cancelled later){return null;}
        }
    }
    /** Materialize the common offline bundle and installed packs, retaining shared sense IDs. */
    static File aggregate(Context c)throws Exception{Library library=library(c);return library==null?null:library.file;}
    /** Builds the up-to-date library unless it exists, under LIBRARY_LOCK only (never PACK_LOCK). */
    private static File buildLatest(Context c)throws Exception{
        LIBRARY_LOCK.lock();
        try{
            File target=target(c);if(target.exists()){clearAggregates(c,target);return target;}
            File extended=extendLocked(c,target,previous(c,target));
            return extended!=null?extended:aggregateLocked(c,target);
        }
        finally{LIBRARY_LOCK.unlock();}
    }
    /** Records what the library was built from, so the next added language can extend it (LibraryBuild.additions). */
    private static void describe(Context c,SQLiteDatabase db)throws Exception{
        db.execSQL("CREATE TABLE IF NOT EXISTS amk_library(key TEXT PRIMARY KEY,value TEXT) WITHOUT ROWID");
        db.execSQL("INSERT OR REPLACE INTO amk_library VALUES('base',?),('packs',?)",new Object[]{base(c),fingerprint(c)});
    }
    private static String described(SQLiteDatabase db,String key){
        try(Cursor row=db.rawQuery("SELECT value FROM amk_library WHERE key=?",new String[]{key})){return row.moveToFirst()?row.getString(0):null;}
        catch(RuntimeException missing){return null;} // built before rc54: no description, so a full rebuild
    }
    /** Language-keyed tables: a new language's own rows are copied in the full build's order (packs, then common). */
    private static final String[] OWN_ROWS={"vocabulary","etymologies","capitalization","native_pos","inflections","sense_preferences","readings"};
    /**
     * The previous library plus the newly installed packs (LibraryBuild.additions), or null for a full rebuild. The new
     * language's own rows are rebuilt as the full build orders them: every installed pack in order, then the common
     * dictionary and the bundle refill what's missing. Shared rows (senses, other languages' terms) are added if new.
     */
    private static File extendLocked(Context c,File target,File previous)throws Exception{
        if(previous==null||!previous.isFile())return null;
        final int started=LIBRARY.generation();if(LIBRARY.cancelled(started))throw new LibraryBuild.Cancelled();
        LibraryBuild.Changes changes;
        try(SQLiteDatabase old=SQLiteDatabase.openDatabase(previous.getPath(),null,SQLiteDatabase.OPEN_READONLY)){
            changes=LibraryBuild.changes(described(old,"base"),described(old,"packs"),base(c),fingerprint(c));
        }catch(RuntimeException unreadable){return null;}
        if(changes==null)return null;
        List<String> codes=new ArrayList<>(),newCodes=new ArrayList<>();
        for(String code:LanguageEngine.CODES)if(installed(c,code)){codes.add(code);if(changes.added.contains(file(c,code).getName()))newCodes.add(code);}
        if(newCodes.size()!=changes.added.size())return null;
        // A removed language's own rows are rebuilt from the remaining packs, the common dictionary and the bundle,
        // as a full build without it has them. Rows it shared with other languages stay (they are only shown for
        // enabled languages); the next full rebuild drops them.
        List<String> rebuilt=new ArrayList<>(changes.removed);rebuilt.addAll(newCodes);
        long required=32L*1024*1024+previous.length()+4*new JSONObject(read(c.getAssets().open("common-dictionary.json"))).getLong("database_bytes");
        for(String code:newCodes)required+=file(c,code).length()*12/10;
        if(directory(c).getUsableSpace()<required)return null;
        File temp=new File(target.getPath()+".tmp");temp.delete();boolean complete=false;long began=System.currentTimeMillis();
        LIBRARY.start(rebuilt.size());
        try{
            try(InputStream in=new FileInputStream(previous);OutputStream out=new FileOutputStream(temp)){byte[] b=new byte[1<<20];int n;while((n=in.read(b))!=-1)out.write(b,0,n);}
            try(SQLiteDatabase db=SQLiteDatabase.openDatabase(temp.getPath(),null,SQLiteDatabase.OPEN_READWRITE)){
                int copied=0;
                for(String code:rebuilt){
                    if(LIBRARY.cancelled(started))throw new LibraryBuild.Cancelled();
                    db.beginTransaction();try{
                        for(String table:OWN_ROWS)db.execSQL("DELETE FROM "+table+" WHERE language=?",new Object[]{code});
                        db.execSQL("DELETE FROM direct_translations WHERE src_lang=?",new Object[]{code});
                        db.setTransactionSuccessful();
                    }finally{db.endTransaction();}
                    for(String source:codes){
                        File pack=file(c,source);if(LIBRARY.cancelled(started)||!pack.isFile())throw new LibraryBuild.Cancelled();
                        db.execSQL("ATTACH DATABASE ? AS pack",new Object[]{pack.getPath()});
                        try{
                            db.beginTransaction();try{
                                for(String table:OWN_ROWS){
                                    boolean present;
                                    try(Cursor found=db.rawQuery("SELECT 1 FROM pack.sqlite_master WHERE type='table' AND name=?",new String[]{table})){present=found.moveToFirst();}
                                    if(present)db.execSQL("INSERT OR IGNORE INTO "+table+" SELECT * FROM pack."+table+" WHERE language=?",new Object[]{code});
                                }
                                if(source.equals(code)){
                                    for(String table:TABLES)db.execSQL("INSERT OR IGNORE INTO "+table+" SELECT * FROM pack."+table);
                                    copyDirect(db,"pack");copyOrigins(db,"pack");
                                }
                                db.setTransactionSuccessful();
                            }finally{db.endTransaction();}
                        }finally{db.execSQL("DETACH DATABASE pack");}
                    }
                    LIBRARY.progress(++copied);
                }
                if(LIBRARY.cancelled(started))throw new LibraryBuild.Cancelled();
                installCommon(c,db);
                installBundle(c,db);
                db.execSQL("DELETE FROM terms WHERE sense_id='9fe9776b72bfc2e236fa4efb' AND language='es' AND word='a lo mejor'");
                describe(c,db);
            }
            if(LIBRARY.cancelled(started))throw new LibraryBuild.Cancelled();
            if(!temp.renameTo(target))throw new IOException("Cannot prepare dictionaries");complete=true;
            android.util.Log.i("AMK-library","Offline library updated in place: +"+newCodes+" -"+changes.removed+" on "+(codes.size()-newCodes.size())+" languages, "+(System.currentTimeMillis()-began)+" ms");
            clearAggregates(c,target);
            return target;
        }catch(LibraryBuild.Cancelled cancelled){
            android.util.Log.i("AMK-library","Offline library extension postponed after "+(System.currentTimeMillis()-began)+" ms: downloads first");
            throw cancelled;
        }catch(Exception failed){
            // Any surprise: the full rebuild, which was the only path before.
            android.util.Log.w("AMK-library","Offline library extension failed, rebuilding: "+failed);
            return null;
        }finally{LIBRARY.stop();if(!complete){temp.delete();new File(temp.getPath()+"-journal").delete();}}
    }
    private static File aggregateLocked(Context c,File target)throws Exception{
        final int started=LIBRARY.generation();if(LIBRARY.cancelled(started))throw new LibraryBuild.Cancelled();
        List<String> codes=new ArrayList<>();for(String code:LanguageEngine.CODES)if(installed(c,code))codes.add(code);
        long required=32L*1024*1024+4*new JSONObject(read(c.getAssets().open("common-dictionary.json"))).getLong("database_bytes");for(String code:codes)required+=file(c,code).length()*12/10;
        // The previous library stays in use while this one is built, if there is room for both.
        if(directory(c).getUsableSpace()<required)clearAggregates(c,null);
        if(directory(c).getUsableSpace()<required)throw new IOException("Free storage needed to prepare dictionaries");
        File temp=new File(target.getPath()+".tmp");temp.delete();boolean complete=false;long began=System.currentTimeMillis(),bytes=0;
        LIBRARY.start(codes.size());
        try{
            try(SQLiteDatabase db=SQLiteDatabase.openOrCreateDatabase(temp,null)){
                for(String sql:read(c.getAssets().open("pack-schema.sql")).split(";"))if(!sql.trim().isEmpty())db.execSQL(sql);
                db.execSQL(DirectTranslations.CREATE);db.execSQL(DirectTranslations.INDEX);
                db.execSQL(OriginEditions.CREATE_EDITIONS);db.execSQL(OriginEditions.CREATE_NAMES);db.execSQL(OriginEditions.INDEX_NAMES);
                int copied=0;
                for(String code:codes){
                    // A download queued, or a pack added or removed: stop here; the build runs again after the downloads.
                    File pack=file(c,code);if(LIBRARY.cancelled(started)||!pack.isFile())throw new LibraryBuild.Cancelled();
                    bytes+=pack.length();
                    db.execSQL("ATTACH DATABASE ? AS pack",new Object[]{pack.getPath()});
                    try{
                        db.beginTransaction();try{
                            for(String table:TABLES){if(LIBRARY.cancelled(started))throw new LibraryBuild.Cancelled();db.execSQL("INSERT OR IGNORE INTO "+table+" SELECT * FROM pack."+table);}
                            copyDirect(db,"pack");copyOrigins(db,"pack");db.setTransactionSuccessful();
                        }finally{db.endTransaction();}
                    }finally{db.execSQL("DETACH DATABASE pack");}
                    LIBRARY.progress(++copied);
                }
                if(LIBRARY.cancelled(started))throw new LibraryBuild.Cancelled();
                installCommon(c,db);
                installBundle(c,db);
                db.execSQL("DELETE FROM terms WHERE sense_id='9fe9776b72bfc2e236fa4efb' AND language='es' AND word='a lo mejor'");
                describe(c,db);
            }
            if(LIBRARY.cancelled(started))throw new LibraryBuild.Cancelled();
            if(!temp.renameTo(target))throw new IOException("Cannot prepare dictionaries");complete=true;
            // rc46 item 3d: how long a full rebuild takes on the device (logcat tag AMK-library).
            android.util.Log.i("AMK-library","Offline library built: "+codes.size()+" languages, "+(bytes/1048576)+" MB of packs, "+(System.currentTimeMillis()-began)+" ms");
            // Open readers keep their snapshot. New readers use the new aggregate.
            clearAggregates(c,target);
            return target;
        }catch(LibraryBuild.Cancelled cancelled){
            android.util.Log.i("AMK-library","Offline library rebuild postponed after "+(System.currentTimeMillis()-began)+" ms: downloads first");
            throw cancelled;
        }finally{LIBRARY.stop();if(!complete){temp.delete();new File(temp.getPath()+"-journal").delete();}}
    }
}
