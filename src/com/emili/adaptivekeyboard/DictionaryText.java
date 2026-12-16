package com.emili.adaptivekeyboard;

import android.content.Context;
import android.os.Build;
import android.widget.*;
import java.util.*;

/** Translates dictionary data only. The source text never includes editor contents. */
final class DictionaryText {
    private static final Map<String,String> cache=new LinkedHashMap<String,String>(128,0.75f,true){protected boolean removeEldestEntry(Map.Entry<String,String> e){return size()>128;}};
    private static final int MEANING_TAG=0x7e000001;
    private static void render(TextView view,String text){if(Boolean.TRUE.equals(view.getTag(MEANING_TAG)))text=DetailText.meaning(text,UiText.language(view.getContext()));boolean select=view.getContentDescription()!=null&&view.getContentDescription().toString().startsWith("Select meaning:");view.setText(text);view.setContentDescription(select?"Select meaning: "+text:text);}
    static void translateMeaning(Context c,String source,TextView view,java.util.function.BooleanSupplier active){view.setTag(MEANING_TAG,true);render(view,source);translate(c,source,view,active);}
    /**
     * Owner, 13 Dec 2026: a definition written in another language than English (MeaningText.relabel) is translated from
     * that language into the phone's, on the device (ML Kit), never as if it were English. Unsupported pairs keep the text.
     */
    static void translateMeaningFrom(Context c,String from,String source,TextView view,java.util.function.BooleanSupplier active){
        if("en".equals(from)){translateMeaning(c,source,view,active);return;}
        view.setTag(MEANING_TAG,true);render(view,source);
        String target=UiText.language(c);if(source==null||source.trim().isEmpty()||target.equals(from))return;
        String key=from+">"+target+":"+source;final java.lang.ref.WeakReference<TextView> viewRef=new java.lang.ref.WeakReference<>(view);
        String translated=cache.get(key);if(translated!=null){render(view,translated);return;}
        try{Class.forName("com.emili.adaptivekeyboard.DictionaryTextMlKit").getMethod("translateFrom",Context.class,String.class,String.class,String.class,java.util.function.Consumer.class)
            .invoke(null,c.getApplicationContext(),from,target,source,(java.util.function.Consumer<String>)result->{if(result!=null&&!result.trim().isEmpty()){cache.put(key,result);TextView targetView=viewRef.get();if(targetView!=null&&active.getAsBoolean())render(targetView,result);}});
        }catch(ReflectiveOperationException|LinkageError unavailable){}
    }
    static void translate(Context c,String source,TextView view,PopupWindow popup){
        final java.lang.ref.WeakReference<PopupWindow> popupRef=new java.lang.ref.WeakReference<>(popup);
        translate(c,source,view,()->{PopupWindow active=popupRef.get();return active!=null&&active.isShowing();});
    }
    static void translate(Context c,String source,TextView view,java.util.function.BooleanSupplier activeView){
        String target=UiText.language(c);if(source==null||source.trim().isEmpty()||target.equals("en"))return;
        String key=target+":"+source;final java.lang.ref.WeakReference<TextView> viewRef=new java.lang.ref.WeakReference<>(view);String translated=cache.get(key);if(translated!=null){render(view,translated);return;}
        if(!Boolean.TRUE.equals(view.getTag(MEANING_TAG)))view.setText(UiText.text(c,"Original dictionary note (English)")+"\n\n"+source);
        try{Class<?> client=Class.forName("com.emili.adaptivekeyboard.DictionaryTextMlKit");
            client.getMethod("translate",Context.class,String.class,String.class,java.util.function.Consumer.class).invoke(null,c.getApplicationContext(),target,source,(java.util.function.Consumer<String>)result->{if(result!=null&&!result.trim().isEmpty()){cache.put(key,result);TextView targetView=viewRef.get();if(targetView!=null&&activeView.getAsBoolean())render(targetView,result);}});return;
        }catch(ReflectiveOperationException|LinkageError unavailable){}
        if(Build.VERSION.SDK_INT>=31)Api.translate(c.getApplicationContext(),target,source,result->{if(result!=null&&!result.trim().isEmpty()){cache.put(key,result);TextView targetView=viewRef.get();if(targetView!=null&&activeView.getAsBoolean())render(targetView,result);}});
    }
    static void close(){
        try{Class.forName("com.emili.adaptivekeyboard.DictionaryTextMlKit").getMethod("close").invoke(null);}catch(ReflectiveOperationException|LinkageError ignored){}
        if(Build.VERSION.SDK_INT>=31)Api.close();
    }
    @android.annotation.TargetApi(31)
    private static final class Api {
        static final Map<String,android.view.translation.Translator> sessions=new HashMap<>();
        static final Map<String,List<Runnable>> waiting=new HashMap<>();
    static void translate(Context c,String language,String text,java.util.function.Consumer<String> done){
            Runnable request=()->{android.view.translation.Translator translator=sessions.get(language);if(translator==null||translator.isDestroyed())return;
                try{android.view.translation.TranslationRequest req=new android.view.translation.TranslationRequest.Builder().setTranslationRequestValues(Collections.singletonList(android.view.translation.TranslationRequestValue.forText(text))).build();
                    translator.translate(req,null,c.getMainExecutor(),response->{if(sessions.get(language)!=translator)return;android.view.translation.TranslationResponseValue value=response.getTranslationResponseValues().get(0);if(value!=null&&value.getStatusCode()==android.view.translation.TranslationResponseValue.STATUS_SUCCESS&&value.getText()!=null)done.accept(value.getText().toString());});
                }catch(RuntimeException ignored){}
            };
            if(sessions.containsKey(language)){request.run();return;}
            if(waiting.containsKey(language)){waiting.get(language).add(request);return;}
            List<Runnable> pending=new ArrayList<>();pending.add(request);waiting.put(language,pending);
            try{android.view.translation.TranslationManager manager=c.getSystemService(android.view.translation.TranslationManager.class);if(manager==null){waiting.remove(language);return;}
                android.view.translation.TranslationContext spec=new android.view.translation.TranslationContext.Builder(new android.view.translation.TranslationSpec(android.icu.util.ULocale.ENGLISH,android.view.translation.TranslationSpec.DATA_FORMAT_TEXT),new android.view.translation.TranslationSpec(android.icu.util.ULocale.forLanguageTag(language),android.view.translation.TranslationSpec.DATA_FORMAT_TEXT)).setTranslationFlags(android.view.translation.TranslationContext.FLAG_LOW_LATENCY).build();
                manager.createOnDeviceTranslator(spec,c.getMainExecutor(),translator->{
                    if(waiting.get(language)!=pending){if(translator!=null)translator.destroy();return;}
                    waiting.remove(language);
                    if(translator!=null){sessions.put(language,translator);for(Runnable r:pending)r.run();}
                });
            }catch(RuntimeException ignored){waiting.remove(language);}
        }
        static void close(){
            for(android.view.translation.Translator translator:sessions.values())translator.destroy();
            sessions.clear();waiting.clear();
        }
    }
}
