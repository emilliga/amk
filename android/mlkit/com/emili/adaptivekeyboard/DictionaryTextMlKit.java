package com.emili.adaptivekeyboard;

import android.content.Context;
import com.google.android.gms.tasks.Task;
import com.google.mlkit.common.model.DownloadConditions;
import com.google.mlkit.nl.translate.*;
import java.util.*;
import java.util.function.Consumer;

/** Loaded by the translation-enabled Gradle build. Only dictionary strings enter this API. */
public final class DictionaryTextMlKit {
    private static final Map<String,Translator> clients=new HashMap<>();
    private static final Map<String,Task<Void>> models=new HashMap<>();
    public static void translate(Context context,String language,String source,Consumer<String> result){translateFrom(context,"en",language,source,result);}
    /** Owner, 13 Dec 2026: a definition written in another language (French "Sert à introduire…") is translated from it. */
    public static void translateFrom(Context context,String from,String language,String source,Consumer<String> result){
        String target=TranslateLanguage.fromLanguageTag(language),origin=TranslateLanguage.fromLanguageTag(from);if(target==null||origin==null||origin.equals(target))return;
        // The first translation of the process starts ML Kit's native library alone (MlKitStart).
        MlKitStartup.GATE.run(()->start(origin,target,source,result));
    }
    private static void start(String origin,String target,String source,Consumer<String> result){
        MlKitStart gate=MlKitStartup.GATE;
        String key=origin+":"+target;
        Translator client=clients.get(key);
        if(client==null){client=Translation.getClient(new TranslatorOptions.Builder().setSourceLanguage(origin).setTargetLanguage(target).build());clients.put(key,client);}
        final Translator translator=client;
        Task<Void> model=models.get(key);
        if(model==null||model.isComplete()&&!model.isSuccessful()){
            model=translator.downloadModelIfNeeded(new DownloadConditions.Builder().requireWifi().build());models.put(key,model);
        }
        model.addOnSuccessListener(ignored->{
            if(clients.get(key)!=translator){gate.done();return;}
            try{translator.translate(source)
                    .addOnSuccessListener(value->{gate.done();if(clients.get(key)==translator)result.accept(value);})
                    .addOnFailureListener(error->gate.done());}
            catch(RuntimeException ignoredError){gate.done();}
        }).addOnFailureListener(error->gate.done());
    }
    public static void close(){for(Translator translator:clients.values())translator.close();clients.clear();models.clear();}
}
