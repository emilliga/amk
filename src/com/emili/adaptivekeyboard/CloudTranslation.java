package com.emili.adaptivekeyboard;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Opt-in cloud phrase translation through the AMK gateway (Google Cloud Translation), the Android side of AMK Plus.
 * On-device ML Kit stays the default. Sends only the phrase the user chose to translate, never from password,
 * incognito, URL or email fields (TypingPolicy.cloudAllowed), and never logs text. The access token, install id
 * and purchase token live in app-private preferences (backups are disabled for the app).
 */
final class CloudTranslation {
    /** The last monthly-limit message, so the keyboard can show it on the strip instead of the narrow toolbar. */
    static volatile String lastLimitMessage="";
    static boolean isLimitMessage(String message){return message!=null&&!message.isEmpty()&&message.equals(lastLimitMessage);}
    private static final ExecutorService network=Executors.newSingleThreadExecutor();
    private static final Handler main=new Handler(Looper.getMainLooper());

    static final class Status {
        final String tier; final int remaining; final String resetOn;
        Status(String tier,int remaining,String resetOn){this.tier=tier;this.remaining=remaining;this.resetOn=resetOn;}
    }

    static SharedPreferences prefs(Context c){return c.getApplicationContext().getSharedPreferences("cloud_translation",Context.MODE_PRIVATE);}
    static boolean configured(){return !BuildConfig.AMK_PHRASE_HOST.isEmpty()&&StoreServices.supported();}
    static boolean allowed(Context c){return configured()&&prefs(c).getBoolean("allowed",false);}
    static void setAllowed(Context c,boolean value){prefs(c).edit().putBoolean("allowed",value).apply();}
    /** Whether the AMK Plus menu entry and keyboard row show (see CloudPolicy.showPlus). The gateway's month is Pacific. */
    static boolean plusVisible(Context c){
        Status s=status(c);
        String today=java.time.LocalDate.now(java.time.ZoneId.of("America/Los_Angeles")).toString();
        int used=CloudPolicy.usedPhrases(prefs(c).getInt("used",-1),s.tier,s.remaining);
        return CloudPolicy.showPlus(used,s.resetOn,today,!prefs(c).getString("purchase-token","").isEmpty());
    }
    static Status status(Context c){
        SharedPreferences p=prefs(c);
        return new Status(p.getString("tier","free"),p.getInt("remaining",-1),p.getString("reset-on",""));
    }
    static String accountToken(Context c){return prefs(c).getString("account-token","");}
    static String[] offers(Context c){
        try{JSONArray list=new JSONArray(prefs(c).getString("offers","[]"));String[] result=new String[list.length()];for(int i=0;i<result.length;i++)result[i]=list.optString(i);return result;}
        catch(org.json.JSONException e){return new String[0];}
    }
    /** After a purchase: remember the token and force a new session so the gateway verifies and acknowledges it. */
    static void purchased(Context c,String purchaseToken){
        prefs(c).edit().putString("purchase-token",purchaseToken).remove("token").remove("refresh").apply();
        network.execute(()->{try{session(c.getApplicationContext());}catch(Exception ignored){}});
    }

    /** Translates on the network thread and reports on the main thread. */
    static void translate(Context context,String source,String target,String text,Consumer<String> done,Consumer<String> failed){
        Context c=context.getApplicationContext();
        if(!allowed(c)){failed.accept("Allow cloud translation in AMK.");return;}
        if(!CloudPolicy.supportedPair(source,target)){failed.accept("Cloud translation does not support this language pair.");return;}
        if(text.codePointCount(0,text.length())>1000){failed.accept("Select a shorter phrase.");return;}
        network.execute(()->{
            String message;
            try{
                for(int attempt=0;attempt<2;attempt++){
                    JSONObject body=new JSONObject().put("text",text).put("source",source).put("target",target);
                    Response response=post("/translate",body,session(c));
                    int remaining=CloudPolicy.remainingHeader(response.remaining);
                    if(remaining>=0)prefs(c).edit().putInt("remaining",remaining).apply();
                    int used=CloudPolicy.remainingHeader(response.used);
                    if(used>=0)prefs(c).edit().putInt("used",used).apply();
                    if(response.status==200){
                        String translation=new JSONObject(response.body).optString("translation","");
                        if(translation.trim().isEmpty())break;
                        main.post(()->done.accept(translation));return;
                    }
                    if(response.status==401){prefs(c).edit().remove("token").apply();continue;}
                    if(response.status==429){
                        String reset=response.body.isEmpty()?"":new JSONObject(response.body).optString("resetOn","");
                        if(reset.isEmpty())message="Translation limit reached. Try again later.";
                        else{
                            String label=CloudPolicy.resetLabel(reset,c.getResources().getConfiguration().getLocales().get(0));
                            message=String.format(UiText.text(c,CloudPolicy.limitTemplate(status(c).tier)),label);
                            lastLimitMessage=message;
                        }
                        final String limit=message;main.post(()->failed.accept(limit));return;
                    }
                    if(response.status==413){main.post(()->failed.accept("Select a shorter phrase."));return;}
                    break;
                }
                message="Cloud translation unavailable. Tap to retry.";
            }catch(Exception e){
                // Never log the phrase, tokens or upstream payloads.
                message="Cloud translation unavailable. Tap to retry.";
            }
            final String error=message;main.post(()->failed.accept(error));
        });
    }

    /** A valid access token: reuses the stored one or opens a new session (challenge, Play Integrity, purchase). Network thread only. */
    static synchronized String session(Context c) throws Exception {
        SharedPreferences p=prefs(c);
        String token=p.getString("token","");
        if(CloudPolicy.validToken(token)&&p.getLong("expires",0)-60000>System.currentTimeMillis())return token;
        // Renew with the rotating refresh credential; Play Integrity runs only for a first session, after a
        // purchase, when the credential was revoked, or once a week when the gateway asks to re-attest.
        String refresh=p.getString("refresh","");
        if(!refresh.isEmpty()){
            Response renewed=post("/session/refresh",new JSONObject().put("refresh",refresh),null);
            if(renewed.status==200)return store(p,new JSONObject(renewed.body));
            if(renewed.status==401||renewed.status==400)p.edit().remove("refresh").commit();
            else throw new java.io.IOException("Refresh unavailable");
        }
        String installId=p.getString("install-id","");
        if(!CloudPolicy.validInstallId(installId)){
            byte[] random=new byte[32];new SecureRandom().nextBytes(random);
            installId=Base64.encodeToString(random,Base64.URL_SAFE|Base64.NO_PADDING|Base64.NO_WRAP);
            p.edit().putString("install-id",installId).commit();
        }
        Response challenge=post("/session/challenge",new JSONObject(),null);
        if(challenge.status!=200)throw new java.io.IOException("Challenge unavailable");
        String value=new JSONObject(challenge.body).getString("challenge");
        String integrity=StoreServices.integrityToken(c,sha256(value+":"+installId));
        JSONObject request=new JSONObject().put("platform","android").put("installId",installId).put("challenge",value).put("integrityToken",integrity);
        String purchase=StoreServices.activePurchaseToken(c);
        if(purchase==null)purchase=p.getString("purchase-token","");
        if(!purchase.isEmpty())request.put("purchaseToken",purchase);
        Response response=post("/session",request,null);
        if(response.status==401&&!purchase.isEmpty()){
            // A stale purchase token must not lock the user out of the free tier.
            p.edit().remove("purchase-token").apply();request.remove("purchaseToken");
            response=post("/session",request,null);
        }
        if(response.status!=200)throw new java.io.IOException("Session unavailable");
        return store(p,new JSONObject(response.body));
    }

    private static String store(SharedPreferences p,JSONObject status) throws Exception {
        String token=status.getString("token");
        if(!CloudPolicy.validToken(token))throw new java.io.IOException("Invalid session");
        long expires=java.time.Instant.parse(status.getString("expiresAt")).toEpochMilli();
        SharedPreferences.Editor edit=p.edit().putString("token",token).putLong("expires",expires).putString("refresh",status.optString("refresh",""))
            .putString("tier",status.optString("tier","free")).putString("reset-on",status.optString("resetOn",""))
            .putString("account-token",status.optString("accountToken","")).putString("offers",status.optJSONArray("offers")==null?"[]":status.getJSONArray("offers").toString());
        if(!status.isNull("remaining"))edit.putInt("remaining",status.getInt("remaining"));
        if(status.has("used")&&!status.isNull("used"))edit.putInt("used",status.getInt("used"));else edit.remove("used");
        edit.apply();
        return token;
    }

    /** Refreshes tier and counter for the settings screen; reports on the main thread. */
    static void refresh(Context context,Runnable done){
        Context c=context.getApplicationContext();
        if(!configured()){done.run();return;}
        network.execute(()->{try{prefs(c).edit().remove("token").apply();session(c);}catch(Exception ignored){}main.post(done);});
    }

    private static final class Response {
        final int status; final String body; final String remaining;
        final String used;
        Response(int status,String body,String remaining,String used){this.status=status;this.body=body;this.remaining=remaining;this.used=used;}
    }

    private static Response post(String path,JSONObject json,String token) throws Exception {
        HttpURLConnection connection=(HttpURLConnection)new URL("https://"+BuildConfig.AMK_PHRASE_HOST+path).openConnection();
        try{
            connection.setRequestMethod("POST");connection.setConnectTimeout(8000);connection.setReadTimeout(12000);
            connection.setInstanceFollowRedirects(false);connection.setUseCaches(false);connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type","application/json");
            if(token!=null)connection.setRequestProperty("Authorization","Bearer "+token);
            byte[] payload=json.toString().getBytes(StandardCharsets.UTF_8);
            try(OutputStream out=connection.getOutputStream()){out.write(payload);}
            int status=connection.getResponseCode();
            InputStream in=status>=400?connection.getErrorStream():connection.getInputStream();
            ByteArrayOutputStream body=new ByteArrayOutputStream();
            if(in!=null)try(InputStream stream=in){byte[] buffer=new byte[4096];int read;while((read=stream.read(buffer))>0){body.write(buffer,0,read);if(body.size()>16384)throw new java.io.IOException("Response too large");}}
            return new Response(status,body.toString("UTF-8"),connection.getHeaderField("X-AMK-Remaining"),connection.getHeaderField("X-AMK-Used"));
        }finally{connection.disconnect();}
    }

    private static String sha256(String value) throws Exception {
        byte[] digest=MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        StringBuilder hex=new StringBuilder();for(byte b:digest)hex.append(String.format("%02x",b&0xff));
        return hex.toString();
    }
}
