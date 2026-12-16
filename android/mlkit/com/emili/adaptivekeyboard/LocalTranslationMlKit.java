package com.emili.adaptivekeyboard;
import android.content.Context;
import com.google.mlkit.common.model.DownloadConditions;
import com.google.mlkit.nl.translate.*;
import java.util.*;
import java.util.function.Consumer;
/** Model clients only are retained; input/output strings are never cached or logged. Main thread. */
public final class LocalTranslationMlKit {
    private static final Map<String,Translator> clients=new LinkedHashMap<>();
    public static void translate(Context c,String from,String to,String text,Consumer<String> done,Consumer<String> failed){
        String source=from==null?null:TranslateLanguage.fromLanguageTag(from),target=to==null?null:TranslateLanguage.fromLanguageTag(to);
        if(source==null||target==null){failed.accept("Choose supported source and target languages.");return;}
        if(source.equals(target)){done.accept(text);return;}
        // The first translation of the process starts ML Kit's native library alone (MlKitStart).
        MlKitStartup.GATE.run(()->start(source,target,text,done,failed));
    }
    private static void start(String source,String target,String text,Consumer<String> done,Consumer<String> failed){
        MlKitStart gate=MlKitStartup.GATE;
        String key=source+":"+target;Translator translator=clients.get(key);
        if(translator==null){
            translator=Translation.getClient(new TranslatorOptions.Builder().setSourceLanguage(source).setTargetLanguage(target).build());clients.put(key,translator);
        }
        final Translator client=translator;
        client.downloadModelIfNeeded(new DownloadConditions.Builder().requireWifi().build())
            .addOnSuccessListener(ignored->{
                if(clients.get(key)!=client){gate.done();return;}
                try{
                    client.translate(text)
                        .addOnSuccessListener(result->{gate.done();if(clients.get(key)==client)done.accept(result);})
                        .addOnFailureListener(error->{gate.done();if(clients.get(key)==client)failed.accept("Translation failed. Try again.");});
                }catch(RuntimeException error){gate.done();failed.accept("Translation failed. Try again.");}
            })
            .addOnFailureListener(error->{gate.done();if(clients.get(key)==client)failed.accept("Connect to Wi-Fi to download the translation models, then retry.");});
    }
    public static void close(){for(Translator client:clients.values())client.close();clients.clear();}
}
