package com.emili.adaptivekeyboard;
import java.util.*;
/**
 * Direct per-pair dictionary edges (pack schema v2, table direct_translations).
 * Pure Java so the lookup, grouping and English-fallback merge are JVM-testable.
 * Edges for source language X live in X's pack. Lower rank is better.
 */
final class DirectTranslations {
    private DirectTranslations(){}
    static final String TABLE="direct_translations";
    static final String CREATE="CREATE TABLE IF NOT EXISTS direct_translations(src_lang TEXT,src_folded TEXT,src_word TEXT,tgt_lang TEXT,tgt_word TEXT,sense_id TEXT,sense_label TEXT,pos TEXT,rank INTEGER,source TEXT,confidence REAL,PRIMARY KEY(src_lang,src_folded,tgt_lang,src_word,tgt_word)) WITHOUT ROWID";
    static final String INDEX="CREATE INDEX IF NOT EXISTS direct_lookup ON direct_translations(src_lang,src_folded,tgt_lang,rank)";
    static final String COLUMNS="src_lang,src_folded,src_word,tgt_lang,tgt_word,sense_id,sense_label,pos,rank,source,confidence";
    static final int WORDS_PER_TARGET=12;

    static final class Edge {
        final String sourceWord,target,word,senseId,label,pos;final int rank;
        Edge(String sourceWord,String target,String word,String senseId,String label,String pos,int rank){
            this.sourceWord=sourceWord==null?"":sourceWord;this.target=target;this.word=word;this.senseId=senseId==null?"":senseId;this.label=label==null?"":label;this.pos=pos==null?"":pos;this.rank=rank;
        }
    }
    /** One inflected surface form: word, lemma, gender, number, pos (as in the inflections table). */
    static final class Form {
        final String word,lemma,gender,number,pos;
        Form(String word,String lemma,String gender,String number,String pos){this.word=word;this.lemma=lemma;this.gender=gender==null?"":gender;this.number=number==null?"":number;this.pos=pos==null?"":pos;}
    }
    /** Read access to the aggregate. DictionaryStore implements it with SQLite; tests with fixtures. */
    interface Rows {
        /** True when the aggregate carries any direct edge for this source language (false for v1-only data). */
        boolean hasDirect(String sourceLanguage);
        /** Rows WHERE src_lang=? AND src_folded=? AND tgt_lang IN (targets) ORDER BY (src_word=word) DESC, rank. */
        List<Edge> edges(String sourceLanguage,String folded,String word,Collection<String> targets);
        /** Rows WHERE language=? AND folded=? ORDER BY (word=typed COLLATE NOCASE) DESC, word, lemma. */
        List<Form> forms(String language,String folded,String typed);
        /** True when the word is a direct_translations source spelling (src_word, case-insensitive) in any target. */
        boolean source(String language,String folded,String word);
        /** For each sense_label of the word's rows in the whole pack, how many target languages carry it. */
        default Map<String,Integer> labelTargets(String language,String folded){return Collections.emptyMap();}
    }
    /** A meaning choice built from direct edges sharing one sense_id. */
    static final class Group {
        final String id,label,pos,sourceWord;final int rank;final Map<String,List<String>> words=new LinkedHashMap<>();Form form;
        /** P6 item 9: the first non-blank sense_label per target language, the language it is written in. */
        final Map<String,String> labels=new LinkedHashMap<>();
        /** Every direct word of this lookup per target language, best rank first; shared by its groups. */
        Map<String,List<String>> ranked=Collections.emptyMap();
        Group(String id,String label,String pos,String sourceWord,int rank){this.id=id;this.label=label;this.pos=pos;this.sourceWord=sourceWord;this.rank=rank;}
    }

    /**
     * Spelling before fold (contract: docs/form-lemma-order-vectors.json, language-packs-v9). Several spellings can
     * share a fold (hu utálunk "we hate" / utalunk "we refer"; utál / utal). The typed word's own direct rows first:
     * if it is itself a direct source spelling (in any target language), only its rows; otherwise every row of the
     * fold. With none, its lemmas in turn (formLemmas), each the same way; the first lemma with rows is used.
     * The fold is a fallback only for input without accents or other marks ("ano" finds "año"; "anó" stays exact).
     */
    static List<Group> lookup(Rows rows,String word,String source,Collection<String> targets){
        List<Group> none=new ArrayList<>();
        if(rows==null||source==null||word==null||word.isEmpty())return none;
        List<String> wanted=new ArrayList<>();for(String code:targets)if(!code.equals(source)&&!wanted.contains(code))wanted.add(code);
        if(wanted.isEmpty()||!rows.hasDirect(source))return none;
        String folded=LanguageEngine.fold(word);boolean fold=LanguageEngine.spelling(word).equals(folded);
        List<Edge> surface=directRows(rows,source,word,wanted,fold);
        if(!surface.isEmpty())return shareLabels(group(surface,null),rows.labelTargets(source,folded));
        List<Form> forms=rows.forms(source,folded,word);
        for(String lemma:formLemmas(forms,word,fold)){
            List<Edge> found=directRows(rows,source,lemma,wanted,true);
            if(!found.isEmpty())return shareLabels(group(found,formFor(forms,lemma,word)),rows.labelTargets(source,LanguageEngine.fold(lemma)));
        }
        return none;
    }
    /**
     * Owner, 10 Dec 2026 (Hyrax's meaning stayed English on a Spanish phone): rows carry their sense's description,
     * and it was filed under each row's target language. A description that several target languages share is never
     * in those languages: it is the English gloss ("mammal of the order Hyracoidea" on the cs, es, fr... rows) or the
     * source word itself. It is filed as English, so the panel translates it into the phone's language. A description
     * only one target carries stays that target's ("Kurzform für because", de). `packTargets` counts the whole pack,
     * so a user with two languages gets the same answer as one with twenty.
     */
    static List<Group> shareLabels(List<Group> groups,Map<String,Integer> packTargets){
        for(Group group:groups){
            Map<String,Integer> local=new HashMap<>();for(String label:group.labels.values())local.merge(label,1,Integer::sum);
            String shared=null;
            for(Iterator<Map.Entry<String,String>> it=group.labels.entrySet().iterator();it.hasNext();){
                Map.Entry<String,String> entry=it.next();String label=entry.getValue();
                if(Math.max(local.getOrDefault(label,0),packTargets.getOrDefault(label,0))>=2&&!entry.getKey().equals("en")){if(shared==null)shared=label;it.remove();}
            }
            if(shared!=null&&!group.labels.containsKey("en"))group.labels.put("en",shared);
        }
        return groups;
    }
    /** Contract (2): a word's direct rows, its own spelling's only when it is a source spelling in any target. */
    static List<Edge> directRows(Rows rows,String source,String word,Collection<String> wanted,boolean fold){
        String folded=LanguageEngine.fold(word);
        return spellingRows(rows.edges(source,folded,word,wanted),word,!fold||rows.source(source,folded,word));
    }
    /** Contract (2), pure: only the rows spelled as the word (case-insensitive) when it is a source; else all, typed first. */
    static List<Edge> spellingRows(List<Edge> edges,String word,boolean isSource){
        List<Edge> out=new ArrayList<>();
        if(isSource){for(Edge edge:edges)if(edge.sourceWord.equalsIgnoreCase(word))out.add(edge);return out;}
        out.addAll(edges);out.sort(Comparator.comparingInt((Edge e)->e.sourceWord.equals(word)?0:1));
        return out;
    }
    /**
     * Contract (1): the lemmas of a form. If any row's word is the typed word (case-insensitive), only those rows'
     * lemmas; otherwise every lemma of the fold. Distinct, ordered by lemma (as SQL: GROUP BY lemma ORDER BY 2 DESC, lemma).
     */
    static List<String> formLemmas(List<Form> forms,String typed){return formLemmas(forms,typed,LanguageEngine.spelling(typed).equals(LanguageEngine.fold(typed)));}
    /** With fold false (the typed word has accents or marks), only its own spelling's lemmas, never the fold's. */
    static List<String> formLemmas(List<Form> forms,String typed,boolean fold){
        TreeSet<String> exact=new TreeSet<>(),all=new TreeSet<>();
        if(forms!=null)for(Form form:forms){all.add(form.lemma);if(form.word.equalsIgnoreCase(typed))exact.add(form.lemma);}
        return new ArrayList<>(!exact.isEmpty()?exact:fold?all:Collections.emptySet());
    }
    /** The form row a lemma came from, the typed spelling's when there is one. */
    static Form formFor(List<Form> forms,String lemma,String typed){
        Form any=null;
        for(Form form:forms)if(form.lemma.equals(lemma)){if(form.word.equalsIgnoreCase(typed))return form;if(any==null)any=form;}
        return any;
    }
    /**
     * Groups edges by sense_id, keeping the query order (exact source spelling first, then rank,
     * since rank is per src_word). Rows without a sense id share one group per source spelling.
     */
    static List<Group> group(List<Edge> edges,Form form){
        Map<String,Group> groups=new LinkedHashMap<>();
        for(Edge edge:edges){
            String key=edge.senseId.isEmpty()?"direct:"+edge.sourceWord:edge.senseId;
            Group group=groups.get(key);
            if(group==null){group=new Group(key,edge.label,edge.pos,edge.sourceWord,edge.rank);group.form=form;groups.put(key,group);}
            if(!edge.label.trim().isEmpty()&&!group.labels.containsKey(edge.target))group.labels.put(edge.target,edge.label);
            List<String> values=group.words.computeIfAbsent(edge.target,k->new ArrayList<>());
            if(values.size()<WORDS_PER_TARGET&&!values.contains(edge.word))values.add(edge.word);
        }
        return prefer(new ArrayList<>(groups.values()),ranked(edges));
    }
    /** Direct words per target language in query order: exact spelling first, then rank. */
    static Map<String,List<String>> ranked(List<Edge> edges){
        Map<String,List<String>> out=new LinkedHashMap<>();
        for(Edge edge:edges){List<String> values=out.computeIfAbsent(edge.target,k->new ArrayList<>());if(values.size()<WORDS_PER_TARGET&&!values.contains(edge.word))values.add(edge.word);}
        return out;
    }
    /**
     * Device check (25 Nov 2026): v2 rows split a word into many single-language sense groups,
     * so the first group could be German-only and borrow every other language from the English pivot.
     * The group covering the most languages goes first (ties keep rank order), and each language's
     * best-ranked direct word leads it: "loco" opens with crazy / fou / pazzo / verrückt.
     */
    static List<Group> prefer(List<Group> groups,Map<String,List<String>> ranked){
        for(Group group:groups)group.ranked=ranked;
        if(groups.size()<2)return groups;
        int best=0;
        for(int i=1;i<groups.size();i++)if(groups.get(i).words.size()>groups.get(best).words.size())best=i;
        Group first=groups.remove(best);groups.add(0,first);
        for(Map.Entry<String,List<String>> entry:first.words.entrySet()){
            List<String> top=ranked.get(entry.getKey());if(top==null||top.isEmpty())continue;
            List<String> values=entry.getValue();values.remove(top.get(0));values.add(0,top.get(0));
            while(values.size()>WORDS_PER_TARGET)values.remove(values.size()-1);
        }
        return groups;
    }
    /** A user-locked direct sense goes first; otherwise rank order is kept. */
    static void order(List<Group> groups,String locked){
        if(locked==null)return;
        for(int i=0;i<groups.size();i++)if(groups.get(i).id.equals(locked)){groups.add(0,groups.remove(i));return;}
    }
    static boolean locks(List<Group> groups,String locked){
        if(locked==null)return false;for(Group group:groups)if(group.id.equals(locked))return true;return false;
    }
    /**
     * Words per enabled language for a direct meaning. A target without a direct edge in this group
     * takes the lookup's best direct words for that language; only a language with no direct row in
     * any sense takes the English-sense words, recorded in viaEnglish (never for English itself: X->EN
     * is native data, not a pivot). The source column keeps its own word.
     */
    static Map<String,List<String>> fill(Group group,Map<String,List<String>> fallback,Collection<String> enabled,String source,Set<String> viaEnglish){
        Map<String,List<String>> out=new LinkedHashMap<>();
        for(String code:enabled){
            List<String> direct=group.words.get(code);
            if(code.equals(source)){
                List<String> own=fallback==null?null:fallback.get(code);
                out.put(code,own!=null&&!own.isEmpty()?new ArrayList<>(own):new ArrayList<>(Collections.singletonList(group.sourceWord)));
            }else if(direct!=null&&!direct.isEmpty())out.put(code,new ArrayList<>(direct));
            else if(group.ranked.containsKey(code)&&!group.ranked.get(code).isEmpty())out.put(code,new ArrayList<>(group.ranked.get(code)));
            else{
                List<String> english=fallback==null?null:fallback.get(code);
                out.put(code,english==null?new ArrayList<>():new ArrayList<>(english));
                if(english!=null&&!english.isEmpty()&&!code.equals("en"))viaEnglish.add(code);
            }
        }
        return out;
    }
    /** Marks the non-source, non-English columns of an English-sense meaning as pivoted through English. */
    static void markFallback(Map<String,List<String>> words,String source,Set<String> viaEnglish){
        for(Map.Entry<String,List<String>> entry:words.entrySet())if(!entry.getKey().equals(source)&&!entry.getKey().equals("en")&&!entry.getValue().isEmpty())viaEnglish.add(entry.getKey());
    }
    /** Pivot or direct per target language for a meaning (hidden from users; for tests and the debug log). */
    static Map<String,String> channels(Map<String,List<String>> words,String source,Set<String> viaEnglish){
        Map<String,String> out=new LinkedHashMap<>();
        for(Map.Entry<String,List<String>> entry:words.entrySet())if(!entry.getKey().equals(source)&&!entry.getValue().isEmpty())out.put(entry.getKey(),viaEnglish.contains(entry.getKey())?"via-en":"direct");
        return out;
    }
    static String label(Group group,String fallbackLabel,int groups){
        if(!group.label.trim().isEmpty())return group.label;
        if(groups==1&&fallbackLabel!=null&&!fallbackLabel.trim().isEmpty())return fallbackLabel;
        for(List<String> values:group.words.values())if(!values.isEmpty())return values.get(0);
        return group.sourceWord;
    }
}
