package com.emili.adaptivekeyboard;

import java.util.*;

/**
 * P6 item 9: which definitions the meanings panel shows, and in which language.
 *
 * v2 packs label direct per-pair rows with `sense_label`, which is usually the source word
 * ("loco") or a translation ("fou", "pazzo") rather than a definition; some rows carry a real
 * gloss in the target language ("geistig verwirrt"). The sense path's labels are English
 * definitions ("mad, crazy"). The panel shows real definitions in the phone's language,
 * else in English, else in the word's own language, and says which language it shows.
 * Pure (no Android types) so tests/MeaningTextTest.java checks it with the real "loco" rows.
 */
final class MeaningText {
    /** One meaning's candidate definitions, by the language they are written in. */
    static final class Item {
        final Map<String,String> labels;
        Item(Map<String,String> labels){this.labels=labels;}
    }
    /** The chosen language, the shown texts and, for each, the index of its meaning. */
    static final class Shown {
        final String language;final List<String> texts=new ArrayList<>();final List<Integer> items=new ArrayList<>();
        Shown(String language){this.language=language;}
        boolean empty(){return texts.isEmpty();}
    }

    /** A definition says something the translation words don't: never just a word from this lookup. */
    static boolean definition(String label,Collection<String> words){
        String text=normalize(label);
        // Owner, 28 Nov 2026: Wiktextract section headings ("Translations") are never definitions.
        if(text.isEmpty()||WordSources.heading(label))return false;
        for(String word:words)if(text.equals(normalize(word)))return false;
        return true;
    }
    private static String normalize(String value){
        if(value==null)return "";
        String text=value.trim();
        while(!text.isEmpty()&&".;:,!?…".indexOf(text.charAt(text.length()-1))>=0)text=text.substring(0,text.length()-1).trim();
        return LanguageEngine.fold(text);
    }

    /** Detects the language of a text among candidates, or null (DictionaryStore.detectLanguage on the installed packs). */
    interface Detector { String language(String text,Collection<String> candidates); }

    /**
     * Owner, 13 Dec 2026 (Pixel screenshots: French "par" showed "SERT à INTRENDERE LE COMPLEMENT D'AGENTE", German "Paar"
     * "ZWEI DURT EINE EINE BEZIEHUNG"): a direct row's sense_label is written in the edition it came from, which can be the
     * source word's language ("Sert à introduire le complément d’agent" on the French word's English and German rows), not
     * the row's target. Shown as English, the phone's translator turned French into capitalised nonsense. Each label is
     * filed under the language it is written in: among the row's target, the word's own language and English, whichever
     * the installed packs recognise; a label too short to tell stays under its target. An existing label of that language
     * is kept first.
     */
    static Map<String,String> relabel(Map<String,String> labels,String source,Detector detector){
        Map<String,String> out=new LinkedHashMap<>();
        for(Map.Entry<String,String> entry:labels.entrySet()){
            String target=entry.getKey(),label=entry.getValue();
            if(label==null||label.trim().isEmpty())continue;
            LinkedHashSet<String> candidates=new LinkedHashSet<>(Arrays.asList(target,"en"));if(source!=null&&!source.isEmpty())candidates.add(source);
            String written=detector==null?null:detector.language(LanguageDetector.phrase(label),candidates);
            out.putIfAbsent(written==null?target:written,label);
        }
        return out;
    }

    /** Languages to try, in order: the phone's, English, then the word's own. */
    static List<String> order(String device,String source){
        List<String> out=new ArrayList<>();
        for(String code:new String[]{device,"en",source})if(code!=null&&!code.isEmpty()&&!out.contains(code))out.add(code);
        return out;
    }

    /**
     * Definitions for the panel. `words` are the source word and every translation in this
     * lookup; labels equal to one of them are translations, not definitions.
     */
    static Shown choose(List<Item> items,String device,String source,Collection<String> words){
        for(String language:order(device,source)){
            Shown shown=new Shown(language);Set<String> seen=new HashSet<>();
            for(int i=0;i<items.size();i++){
                // Owner, 1 Dec 2026: a definition paragraph naming a never_target slur is never shown.
                String label=items.get(i).labels.get(language);if(label!=null)label=SensitiveTerms.clean(label);
                if(!definition(label,words)||!seen.add(normalize(label)))continue;
                shown.texts.add(label.trim());shown.items.add(i);
            }
            if(!shown.empty())return shown;
        }
        return new Shown(device);
    }
}
