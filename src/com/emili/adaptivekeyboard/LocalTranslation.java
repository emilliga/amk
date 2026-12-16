package com.emili.adaptivekeyboard;
import android.content.Context;
import java.util.function.Consumer;
/** Explicitly on-device translation. Never uses a web endpoint or persists editor text. */
final class LocalTranslation {
    private static final java.util.Map<String,java.util.List<Consumer<String>[]>> pending=new java.util.HashMap<>();
    @SuppressWarnings("unchecked")
    static void translate(Context c,String from,String to,String text,Consumer<String> done,Consumer<String> failed){
        // ML Kit's own tags: zh-Hans and zh-Hant read as zh; it writes Simplified only and has no Latin (TranslationLanguages).
        String source=TranslationLanguages.onDeviceSource(from),target=TranslationLanguages.onDeviceTarget(to);
        if(source==null||target==null){failed.accept(TranslationLanguages.unavailable(from,to,false));return;}
        if(source.equals(target)&&!from.equals(to)&&"zh".equals(source)){failed.accept(TranslationLanguages.unavailable(from,to,false));return;}
        from=source;to=target;
        String key=from+"\n"+to+"\n"+text;
        Consumer<String>[] callbacks=new Consumer[]{done,failed};
        if(pending.containsKey(key)){pending.get(key).add(callbacks);return;}
        java.util.List<Consumer<String>[]> waiting=new java.util.ArrayList<>();waiting.add(callbacks);pending.put(key,waiting);
        Consumer<String> success=result->finish(key,waiting,result,0),failure=error->finish(key,waiting,error,1);
        try{Class.forName("com.emili.adaptivekeyboard.LocalTranslationMlKit").getMethod("translate",Context.class,String.class,String.class,String.class,Consumer.class,Consumer.class).invoke(null,c.getApplicationContext(),from,to,text,success,failure);}
        catch(ReflectiveOperationException|LinkageError error){failure.accept("Translation is unavailable in this build.");}
    }
    private static void finish(String key,java.util.List<Consumer<String>[]> waiting,String value,int kind){
        if(pending.get(key)!=waiting)return;
        pending.remove(key);
        for(Consumer<String>[] callbacks:waiting)callbacks[kind].accept(value);
    }
    static void cancelPending(){for(java.util.List<Consumer<String>[]> waiting:pending.values())waiting.clear();pending.clear();}
    static void close(){cancelPending();try{Class.forName("com.emili.adaptivekeyboard.LocalTranslationMlKit").getMethod("close").invoke(null);}catch(ReflectiveOperationException|LinkageError ignored){}}
}
