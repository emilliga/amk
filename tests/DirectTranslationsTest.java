package com.emili.adaptivekeyboard;
import java.util.*;
/** Direct per-pair dictionary (pack schema v2) lookup, grouping and English-fallback merge. */
public final class DirectTranslationsTest {
    private static int checks;
    private static void check(boolean value,String message){checks++;if(!value)throw new AssertionError(message);}

    /** In-memory stand-in for direct_translations + inflections with the client's query semantics. */
    static final class Fixture implements DirectTranslations.Rows {
        final boolean v2;final List<String[]> direct=new ArrayList<>(),inflections=new ArrayList<>();
        Fixture(boolean v2){this.v2=v2;}
        // src_lang,src_folded,src_word,tgt_lang,tgt_word,sense_id,sense_label,pos,rank
        Fixture edge(String src,String word,String tgt,String target,String sense,String label,String pos,int rank){
            if(!v2)throw new IllegalStateException("v1 packs lack direct_translations");
            direct.add(new String[]{src,LanguageEngine.fold(word),word,tgt,target,sense,label,pos,String.valueOf(rank)});return this;
        }
        Fixture form(String lang,String word,String lemma,String gender,String number,String pos){inflections.add(new String[]{lang,LanguageEngine.fold(word),word,lemma,gender,number,pos});return this;}
        public boolean hasDirect(String language){if(!v2)return false;for(String[] row:direct)if(row[0].equals(language))return true;return false;}
        public List<DirectTranslations.Edge> edges(String language,String folded,String word,Collection<String> targets){
            List<String[]> rows=new ArrayList<>();
            if(v2)for(String[] row:direct)if(row[0].equals(language)&&row[1].equals(folded)&&targets.contains(row[3]))rows.add(row);
            // ORDER BY (src_word=?) DESC, rank, tgt_lang
            rows.sort(Comparator.<String[]>comparingInt(r->r[2].equals(word)?0:1).thenComparingInt(r->Integer.parseInt(r[8])).thenComparing(r->r[3]));
            List<DirectTranslations.Edge> out=new ArrayList<>();
            for(String[] r:rows)out.add(new DirectTranslations.Edge(r[2],r[3],r[4],r[5],r[6],r[7],Integer.parseInt(r[8])));
            return out;
        }
        public boolean source(String language,String folded,String word){if(!v2)return false;for(String[] row:direct)if(row[0].equals(language)&&row[1].equals(folded)&&row[2].equalsIgnoreCase(word))return true;return false;}
        public List<DirectTranslations.Form> forms(String language,String folded,String typed){
            List<DirectTranslations.Form> out=new ArrayList<>();
            for(String[] r:inflections)if(r[0].equals(language)&&r[1].equals(folded))out.add(new DirectTranslations.Form(r[2],r[3],r[4],r[5],r[6]));
            return out;
        }
    }
    private static Map<String,List<String>> english(String... pairs){
        Map<String,List<String>> words=new LinkedHashMap<>();
        for(int i=0;i<pairs.length;i+=2)words.put(pairs[i],pairs[i+1].isEmpty()?new ArrayList<>():new ArrayList<>(Arrays.asList(pairs[i+1].split("\\|"))));
        return words;
    }
    public static void main(String[] args){
        Set<String> enabled=new LinkedHashSet<>(Arrays.asList("es","de","hu","en"));

        // v1: no table, nothing direct, English-sense meanings untouched (no viaEnglish marks are added by the store).
        Fixture v1=new Fixture(false).form("es","monos","mono","m","plural","noun");
        check(DirectTranslations.lookup(v1,"mono","es",enabled).isEmpty(),"v1 has no direct edges");
        check(DirectTranslations.lookup(v1,"monos","es",enabled).isEmpty(),"v1 inflections do not invent direct edges");

        // v2: es mono -> de Affe (rank 0), two senses.
        Fixture v2=new Fixture(true)
            .edge("es","mono","de","Affe","s-monkey","monkey","noun",0)
            .edge("es","mono","de","Primat","s-monkey","monkey","noun",1)
            .edge("es","mono","en","monkey","s-monkey","monkey","noun",0)
            .edge("es","mono","de","niedlich","s-cute","cute","adj",2)
            .edge("es","mono","hu","majom","s-monkey","monkey","noun",0)
            .form("es","monos","mono","m","plural","noun");
        List<DirectTranslations.Group> mono=DirectTranslations.lookup(v2,"mono","es",enabled);
        check(mono.size()==2,"grouped by sense_id: "+mono.size());
        check(mono.get(0).id.equals("s-monkey")&&mono.get(0).words.get("de").equals(Arrays.asList("Affe","Primat")),"rank order within sense");
        check(mono.get(0).label.equals("monkey")&&mono.get(1).id.equals("s-cute"),"sense label and rank order across senses");
        check(!mono.get(0).words.containsKey("es"),"source language is never a direct target");
        List<DirectTranslations.Group> plural=DirectTranslations.lookup(v2,"monos","es",enabled);
        check(!plural.isEmpty()&&plural.get(0).words.get("de").get(0).equals("Affe")&&plural.get(0).form.number.equals("plural"),"inflection falls back to lemma edges");
        check(DirectTranslations.lookup(v2,"mono","es",Collections.singleton("es")).isEmpty(),"no targets besides source");
        check(DirectTranslations.lookup(v2,"gato","es",enabled).isEmpty(),"unknown word has no direct edge");

        // Locked direct sense wins.
        List<DirectTranslations.Group> locked=DirectTranslations.lookup(v2,"mono","es",enabled);DirectTranslations.order(locked,"s-cute");
        check(locked.get(0).id.equals("s-cute")&&DirectTranslations.locks(locked,"s-cute")&&!DirectTranslations.locks(locked,"en-sense"),"locked direct sense first");

        // Mixed: direct for de, English-sense fallback for hu.
        Fixture mixed=new Fixture(true).edge("es","mono","de","Affe","s-monkey","","noun",0);
        List<DirectTranslations.Group> mixedGroups=DirectTranslations.lookup(mixed,"mono","es",enabled);
        Set<String> via=new LinkedHashSet<>();
        Map<String,List<String>> filled=DirectTranslations.fill(mixedGroups.get(0),english("es","mono","de","Mono|Äffchen","hu","majom","en","monkey"),enabled,"es",via);
        check(filled.get("de").equals(Collections.singletonList("Affe")),"direct de wins over English pivot");
        check(filled.get("hu").equals(Collections.singletonList("majom"))&&via.contains("hu"),"hu falls back via English");
        // X->EN is native data, never a pivot (device check, 25 Nov 2026).
        check(!via.contains("en")&&filled.get("en").equals(Collections.singletonList("monkey"))&&!via.contains("de")&&!via.contains("es"),"only non-English fallback targets marked: "+via);
        check(filled.get("es").equals(Collections.singletonList("mono")),"source column keeps sense-path word");
        check(DirectTranslations.label(mixedGroups.get(0),"monkey (animal)",1).equals("monkey (animal)"),"empty sense label borrows English label");
        Set<String> noFallback=new LinkedHashSet<>();
        Map<String,List<String>> bare=DirectTranslations.fill(mixedGroups.get(0),null,enabled,"es",noFallback);
        check(bare.get("hu").isEmpty()&&noFallback.isEmpty()&&bare.get("es").equals(Collections.singletonList("mono")),"no English sense leaves empty chip unmarked");
        Set<String> fallbackVia=new LinkedHashSet<>();
        DirectTranslations.markFallback(english("es","mono","de","Mono","hu",""),"es",fallbackVia);
        check(fallbackVia.equals(Collections.singleton("de")),"English-sense meanings marked except source and empty");

        // Exact spelling preferred: German Weg (noun) vs weg (adverb) share src_folded.
        Fixture german=new Fixture(true)
            .edge("de","weg","es","fuera","s-away","away","adv",0)
            .edge("de","Weg","es","camino","s-way","way","noun",0);
        List<DirectTranslations.Group> noun=DirectTranslations.lookup(german,"Weg","de",Arrays.asList("de","es"));
        // A preference, not a filter: sentence-initial "Weg" can still mean the adverb.
        check(noun.size()==2&&noun.get(0).words.get("es").get(0).equals("camino"),"Weg prefers the noun");
        List<DirectTranslations.Group> adverb=DirectTranslations.lookup(german,"weg","de",Arrays.asList("de","es"));
        check(adverb.size()==2&&adverb.get(0).words.get("es").get(0).equals("fuera"),"weg prefers the adverb");

        // Accent-insensitive fallback only for unaccented input; accented input stays exact.
        Fixture accents=new Fixture(true).edge("es","año","de","Jahr","s-year","year","noun",0);
        check(DirectTranslations.lookup(accents,"ano","es",enabled).get(0).words.get("de").get(0).equals("Jahr"),"unaccented input reaches accented entry");
        check(DirectTranslations.lookup(accents,"anó","es",enabled).isEmpty(),"distinct accented spelling does not match");

        check(DirectTranslations.CREATE.contains("PRIMARY KEY(src_lang,src_folded,tgt_lang,src_word,tgt_word)"),"schema key matches pack v2");
        // Owner, 10 Dec 2026: Hyrax's English description was filed as Spanish, so a Spanish phone never translated it.
        // Real en v9 rows; with only es enabled, the whole-pack count still marks the description as shared.
        List<DirectTranslations.Edge> hyrax=new ArrayList<>();
        hyrax.add(new DirectTranslations.Edge("hyrax","es","damán","d14de06f1d27","mammal of the order Hyracoidea","noun",0));
        Map<String,Integer> pack=new HashMap<>();pack.put("mammal of the order Hyracoidea",9);pack.put("hyrax",1);
        DirectTranslations.Group only=DirectTranslations.shareLabels(DirectTranslations.group(hyrax,null),pack).get(0);
        check("mammal of the order Hyracoidea".equals(only.labels.get("en"))&&!only.labels.containsKey("es"),"a description shared across the pack is English: "+only.labels);
        hyrax.add(new DirectTranslations.Edge("hyrax","fr","daman","d14de06f1d27","mammal of the order Hyracoidea","noun",0));
        only=DirectTranslations.shareLabels(DirectTranslations.group(hyrax,null),Collections.emptyMap()).get(0);
        check(only.labels.keySet().equals(Collections.singleton("en")),"two targets with one description are enough without the pack count: "+only.labels);
        List<DirectTranslations.Edge> cause=new ArrayList<>();
        cause.add(new DirectTranslations.Edge("'cause","de","weil","c1","Kurzform für because; weil","conj",0));
        cause.add(new DirectTranslations.Edge("'cause","fr","parce que","c1","Parce que, car.","conj",0));
        only=DirectTranslations.shareLabels(DirectTranslations.group(cause,null),Collections.emptyMap()).get(0);
        check("Kurzform für because; weil".equals(only.labels.get("de"))&&"Parce que, car.".equals(only.labels.get("fr")),"a description only one target carries stays in that language: "+only.labels);
        System.out.println(checks+" direct-translation checks passed");
    }
}
