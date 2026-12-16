package com.emili.adaptivekeyboard;
import java.util.*;

public final class LanguageEngineTest {
    private static int checks;
    private static Set<String> languages(String... codes){return new LinkedHashSet<>(Arrays.asList(codes));}
    private static void check(boolean value,String message){checks++;if(!value)throw new AssertionError(message);}
    private static boolean contains(List<LanguageEngine.Suggestion> list,String word){return list.stream().anyMatch(s->s.word.equals(word));}
    public static void main(String[] args) throws Exception{
        check("en".equals(TypingPolicy.sourceLanguage("",null,"en")),"empty personal value retains detected EN for only");
        check("fr".equals(TypingPolicy.sourceLanguage("  ",null,"fr")),"blank personal value retains detected FR");
        check("custom".equals(TypingPolicy.sourceLanguage("hello","custom","en")),"explicit personal English meaning keeps named source");
        check("en".equals(TypingPolicy.sourceLanguage("hello",null,"en")),"absent personal source does not erase detected language");
        check(LanguageEngine.fold("I’ll").equals("i'll"),"curly contractions share lookup key");
        check(LanguageEngine.englishCase("i’d").equals("I’d"),"English I contractions retain capital");
        check(TypingPolicy.suggestions(1|0x80000),"search fields allow offline suggestions despite no-suggestions flag");
        check(TypingPolicy.suggestions(1|16),"Chrome URI field supports offline suggestions");
        check(TypingPolicy.suggestions(1|32)&&TypingPolicy.suggestions(1|208),"Gmail email fields support suggestions");
        check(TypingPolicy.suggestions(1|160),"web edit text supports suggestions");
        check(!TypingPolicy.suggestions(1|128)&&!TypingPolicy.suggestions(1|144)&&!TypingPolicy.suggestions(1|224),"all text password types excluded");
        check(!TypingPolicy.suggestions(2|16)&&!TypingPolicy.suggestions(2)&&!TypingPolicy.suggestions(3)&&!TypingPolicy.suggestions(0),"numeric passwords and non-text fields excluded");
        check(!TypingPolicy.autoCapitalization(1|16)&&!TypingPolicy.autoCapitalization(1|32)&&!TypingPolicy.autoCapitalization(1|208),"URL/email case preserved");
        check(TypingPolicy.autoCapitalization(1|0x80000),"search sentence capitalization enabled");
        check(TypingPolicy.sentenceStart("")&&TypingPolicy.sentenceStart("  "),"capitalize first typed letter");
        check(TypingPolicy.sentenceStart("Hello.")&&TypingPolicy.sentenceStart("Hello.  "),"capitalize after period immediately or spaces");
        check(TypingPolicy.sentenceStart("Hello! ")&&TypingPolicy.sentenceStart("Really? "),"sentence punctuation");
        check(TypingPolicy.sentenceStart("Hello.\" ")&&TypingPolicy.sentenceStart("Hello.）\n"),"closing quote and newline");
        check(!TypingPolicy.sentenceStart("Hello ")&&!TypingPolicy.sentenceStart("3.14 ")&&!TypingPolicy.sentenceStart(null),"mid-sentence and unavailable context stay lowercase");
        check(WordReplacement.plan("hello ","","","hello","hola",true).insert.equals("Hola "),"replacement capital at sentence start");
        check(WordReplacement.plan("Hi. hello ","","","hello","bonjour",true).insert.equals("Bonjour "),"replacement capital after period");
        check(WordReplacement.plan("say hello ","","","hello","bonjour",true).insert.equals("bonjour "),"replacement mid sentence stays lowercase");
        check(WordReplacement.plan("say Hello ","","","Hello","bonjour",true).insert.equals("Bonjour "),"replacement preserves typed uppercase");
        check(WordReplacement.plan("say HELLO ","","","HELLO","bonjour",true).insert.equals("BONJOUR "),"replacement preserves caps");
        check(WordReplacement.plan("say hello ","","","hello","Kreisverkehr",true).insert.equals("Kreisverkehr "),"native German noun capitalization retained");
        check(WordReplacement.plan("Hi. ","hello",".","hello","hola",true).insert.equals("Hola"),"selected-word sentence casing");
        check(WordReplacement.plan("hello ","","","hello","hola",false).insert.equals("hola "),"URI/email capitalization exemption");
        List<LanguageEngine.Suggestion> scrollCandidates=new ArrayList<>();
        for(int i=0;i<12;i++)scrollCandidates.add(new LanguageEngine.Suggestion("message"+i,"en",100-i));
        scrollCandidates.add(new LanguageEngine.Suggestion("wrong","en",999));
        check(SuggestionRanking.matching(scrollCandidates,"mes",40).size()==12,"scrollable candidates include more than three literal matches");
        check(SuggestionRanking.matching(scrollCandidates,"mes",1).size()==1,"single candidate bound");
        check(SuggestionRanking.matching(scrollCandidates,"mes",5).size()==5,"candidate bound respected");
        check(SuggestionRanking.matching(scrollCandidates,"mes",0).isEmpty(),"empty candidate bound");
        check(SuggestionRanking.matching(Arrays.asList(new LanguageEngine.Suggestion("may","en",5),new LanguageEngine.Suggestion("May","en",4)),"may",40).size()==2,"proper/common forms remain distinct");
        List<LanguageEngine.Suggestion> fallVariants=Arrays.asList(
                new LanguageEngine.Suggestion("Fall","de",100),new LanguageEngine.Suggestion("fall","en",90));
        check(SuggestionRanking.top(fallVariants,"fal").get(0).word.equals("fall"),"lowercase retry prefers English fall over German Fall");
        check(contains(SuggestionRanking.top(fallVariants,"fall"),"Fall"),"German Fall remains available");
        check(SuggestionRanking.top(fallVariants,"Fal").get(0).word.equals("Fall"),"capitalized prefix retains native case");
        check(SuggestionRanking.top(fallVariants.subList(0,1),"fal").get(0).word.equals("Fall"),"German-only noun retains native case");
        check(DeletionUnit.length("a😀")==2,"emoji deletion");
        check(DeletionUnit.length("👍🏽")==4,"skin-tone cluster deletion");
        check(DeletionUnit.length("👩‍💻")==5,"ZWJ cluster deletion");
        check(DeletionUnit.length("👨‍👩‍👧")==8,"family cluster deletion");
        check(DeletionUnit.length("🇫🇷")==4,"flag pair deletion");
        check(DeletionUnit.length("🇫🇷🇮")==2,"odd regional indicator deletion");
        check(DeletionUnit.length("e\u0301")==2,"combining accent deletion");
        check(DeletionUnit.length("1️⃣")==3,"keycap deletion");
        check(DeletionUnit.length("")==0&&DeletionUnit.length("ab")==1,"plain deletion");
        List<String> allEmoji=new ArrayList<>();boolean clusters=true;
        for(int i=0;i<EmojiCatalog.NAMES.length;i++){
            String[] values=EmojiCatalog.words(i);check(values.length>=24,"expanded emoji category coverage "+i);
            for(String emoji:values){allEmoji.add(emoji);clusters&=DeletionUnit.length("a"+emoji)==emoji.length();}
        }
        check(allEmoji.size()==3773&&new HashSet<>(allEmoji).size()==3773,"complete Unicode 15.1 fully-qualified catalog without duplicates");
        check(clusters,"every catalog emoji deletes as one cluster without consuming the preceding letter");
        check(allEmoji.contains("🇹🇷")&&allEmoji.contains("👍🏽")&&allEmoji.contains("🧑‍💻")&&allEmoji.contains("🪻"),"flags, skin tones, professions and newer nature emoji");
        List<String> rowEmoji=new ArrayList<>();int headers=0;boolean rowShape=true;
        for(EmojiCatalog.Row row:EmojiCatalog.rows(6)){
            if(row.heading){rowShape&=row.category==headers++;continue;}
            rowShape&=row.words.length>0&&row.words.length<=6&&row.words.length==row.labels.length;
            for(String label:row.labels)rowShape&=!label.isEmpty();rowEmoji.addAll(Arrays.asList(row.words));
        }
        check(headers==9&&rowShape&&rowEmoji.equals(allEmoji),"virtual rows preserve every emoji, named labels and category order");
        boolean badColumns=false;try{EmojiCatalog.rows(0);}catch(IllegalArgumentException expected){badColumns=true;}
        check(badColumns,"invalid emoji column count rejected");
        check(WordReplacement.plan("I drink Kaffee ","","","Kaffee","coffee",true,false).insert.equals("coffee "),"German noun case does not leak into English");
        check(WordReplacement.plan("then I ","","","I","yo",true,false).insert.equals("yo "),"English I does not force a foreign pronoun capital");
        check(WordReplacement.plan("Kaffee ","","","Kaffee","coffee",true,false).insert.equals("Coffee "),"sentence capital survives native case policy");
        check(WordReplacement.plan("a city ","","","city","Paris",true,false).insert.equals("Paris "),"native proper-name capital survives");
        check(LanguageEngine.prefix("rond-point").equals("rond-point"),"hyphenated French word prefix");
        check(LanguageEngine.prefix("hello -").isEmpty(),"separator hyphen is not a word");
        check(WordContext.lastWord("-hello ").equals("hello"),"leading dash remains punctuation");
        check(TypingPolicy.sentenceStart("¿")&&TypingPolicy.sentenceStart("Hi. ¿"),"Spanish sentence opener");
        LanguageEngine engine=new LanguageEngine();
        Set<String> all=languages(LanguageEngine.CODES);
        check(LanguageEngine.prefix("hola, köszön").equals("köszön"),"Hungarian prefix");
        check(LanguageEngine.prefix("hello ").isEmpty(),"space boundary");
        check(LanguageEngine.prefix("🙂 manana").equals("manana"),"emoji boundary");
        check(LanguageEngine.prefix("e\u0301").equals("e\u0301"),"combining accent");
        check(LanguageEngine.fold("ŐŰ Straße").equals("ou strasse"),"accent folding");
        String[] prefixes={"manana","hello","strasse","francais","caffe","koszon","obrig"};
        String[] wanted={"mañana","hello","Straße","français","caffè","köszönöm","obrigado"};
        for(int i=0;i<7;i++)check(contains(engine.suggest(prefixes[i],languages(LanguageEngine.CODES[i])),wanted[i]),"suggestion "+LanguageEngine.CODES[i]);
        check(engine.suggest("hola",languages("en")).isEmpty(),"disabled language excluded");
        check(engine.suggest("h",Collections.emptySet()).isEmpty(),"unconfirmed languages excluded");
        check(engine.suggest("",all).isEmpty(),"no invented next word");
        check(engine.suggest("zzzz",all).isEmpty(),"unknown words untouched");
        check(contains(engine.suggest("KOSZON",languages("hu")),"KÖSZÖNÖM"),"uppercase preserved");
        check(engine.suggest("szia köszönöm holnap jo",all).get(0).language.equals("hu"),"context favors Hungarian");
        String vowels=LanguageEngine.accents("u",all);
        check(vowels.contains("ű")&&vowels.contains("ü")&&vowels.contains("ú"),"vowel variants");
        check(LanguageEngine.accents("n",languages("es")).equals("ñ"),"Spanish enye");
        check(LanguageEngine.accents("n",languages("en")).isEmpty(),"excluded accents");
        check(LanguageEngine.accents("s",languages("de")).equals("ß"),"German sharp S");
        check(WordContext.lastWord("mañana ").equals("mañana"),"completed word after space");
        check(WordContext.lastWord("hello!  ").equals("hello"),"completed word after punctuation");
        check(WordContext.lastWord("one two").equals("two"),"current complete word");
        check(WordContext.lastWord(" ").isEmpty(),"empty translation target");
        check(WordContext.lastWord("hello 🙂 ").equals("hello"),"Unicode boundary");
        check(WordContext.lastWord("e\u0301 ").equals("e\u0301"),"combined accent translation");
        check(NavigationSpace.bottom(4,24,48)==52,"gesture navigation reserves controls band");
        check(NavigationSpace.bottom(4,64,48)==68,"large reported navigation inset preserved");
        check(NavigationSpace.bottom(4,0,48)==52,"edge-to-edge fallback");
        check(NavigationSpace.bottom(4,0,0)==4,"legacy inset not duplicated");
        check(NavigationSpace.bottom(4,36,36)==40,"landscape navigation band");
        CompletionState completion=new CompletionState();
        check(!completion.translate("mes",false),"mes remains suggestions, not dictionary meanings");
        check(!completion.translate("mo",false),"short dictionary headword stays in typing mode");
        check(!completion.translate("message",false),"typing an exact word does not prematurely translate");
        check(completion.translate("message ",false),"space completes a word");
        check(completion.translate("message.",false),"punctuation completes a word");
        completion.accept("message");
        check(completion.translate("message",false),"suggestion selection completes a word");
        check(!completion.translate("message x",false),"new prefix returns to suggestions");
        completion.clear();
        check(!completion.translate("message",false),"editing completed word returns to suggestions");
        check(completion.translate("",true),"explicit selected word permits translation");
        check(!completion.translate("",false),"empty field not a translation");
        RepeatDelete repeat=new RepeatDelete();
        check(!repeat.held(),"delete idle");repeat.start();check(repeat.held(),"held delete repeats");repeat.stop();check(!repeat.held(),"released delete stops");
        check(RepeatDelete.START_DELAY_MS>RepeatDelete.INTERVAL_MS,"delay distinguishes tap from hold");
        List<LanguageEngine.Suggestion> bad=Arrays.asList(new LanguageEngine.Suggestion("menstruation","en",999999),new LanguageEngine.Suggestion("message","en",10));
        check(SuggestionRanking.top(bad,"mes").get(0).word.equals("message"),"non-prefix word cannot outrank matching word");
        WordReplacement.Edit replace=WordReplacement.plan("say hello  ","","","hello","hola");
        check(replace!=null&&replace.deleteBefore==7&&replace.insert.equals("hola  "),"translation preserves trailing spaces");
        replace=WordReplacement.plan("say hello! ","","","hello","bonjour");
        check(replace!=null&&replace.deleteBefore==7&&replace.insert.equals("bonjour! "),"translation preserves punctuation");
        replace=WordReplacement.plan("say "," hello ",".","hello","ciao");
        check(replace!=null&&replace.selection&&replace.insert.equals(" ciao "),"selected translation preserves whitespace");
        check(WordReplacement.plan("changed ","","","hello","hola")==null,"stale translation rejected");
        check(WordReplacement.plan("hel","","lo","hel","hola")==null,"partial word rejected");
        check(WordReplacement.plan("hello123","","","hello","hola")==null,"numeric suffix not rewritten");
        replace=WordReplacement.plan("e\u0301 ","","","e\u0301","a");
        check(replace!=null&&replace.deleteBefore==3&&replace.insert.equals("a "),"Android replacement uses UTF16 counts");
        replace=WordReplacement.plan("hello🙂 ","","","hello","hola");
        check(replace!=null&&replace.deleteBefore==8&&replace.insert.equals("hola🙂 "),"emoji suffix preserved");
        check(WordReplacement.plan("hi","","","hi","")==null,"empty translation rejected");
        check(SuggestionRanking.score("café","cafe",1000,0)>SuggestionRanking.score("cafeteria","cafe",10,0),"accent-restored exact word ranks first");
        check(SuggestionRanking.score("köszönöm","koszonom",2000,0)>SuggestionRanking.score("koszonom","koszonom",100,0),"Hungarian accents restored");
        check(SuggestionRanking.top(Arrays.asList(new LanguageEngine.Suggestion("mañana","es",100)),"manana").get(0).word.equals("mañana"),"accentless Spanish prefix matches");
        List<LanguageEngine.Suggestion> endOf=new ArrayList<>(Arrays.asList(
            new LanguageEngine.Suggestion("végig","hu",140000),
            new LanguageEngine.Suggestion("végignéz","hu",120000),
            new LanguageEngine.Suggestion("végi","hu",85000)));
        check(SuggestionRanking.top(endOf,"vegi").get(0).word.equals("végi"),"an exact accent restoration precedes longer Hungarian completions");
        if(args.length>0){
            List<LanguageEngine.Suggestion> corpus=new ArrayList<>();
            for(String line:java.nio.file.Files.readAllLines(java.nio.file.Paths.get(args[0]),java.nio.charset.StandardCharsets.UTF_8)){
                String[] parts=line.split("\t");corpus.add(new LanguageEngine.Suggestion(parts[1],parts[0],SuggestionRanking.score(parts[1],"mes",Integer.parseInt(parts[2]),0)));
            }
            List<LanguageEngine.Suggestion> top=SuggestionRanking.top(corpus,"mes");
            check(contains(top,"message"),"actual eight-language mes candidates include message in top three");
            for(LanguageEngine.Suggestion s:top)check(LanguageEngine.fold(s.word).startsWith("mes"),"actual corpus literal prefix");
            System.out.println("mes top three: "+top.stream().map(s->s.word+" ("+s.language+")").collect(java.util.stream.Collectors.joining(", ")));
        }
        check(LanguageEngine.CODES.length==39&&Arrays.asList(LanguageEngine.NAMES).contains("Turkish"),"Turkish language option");
        check(contains(engine.suggest("merh",languages("tr")),"merhaba"),"Turkish fallback vocabulary");
        check(LanguageEngine.fold("Iİıi").equals("iiii"),"Turkish dotted/dotless matching");
        check(LanguageEngine.fold("ışık").equals("isik"),"ASCII Turkish prefix matching");
        check(LanguageEngine.accents("g",languages("tr")).contains("ğ")&&LanguageEngine.accents("s",languages("tr")).contains("ş")&&LanguageEngine.accents("i",languages("tr")).contains("ı"),"Turkish accent choices");
        check(SuggestionRanking.score("hola","Hola",100,0)>SuggestionRanking.score("holà","Hola",38000,0),"ordinary hola beats uncommon accented variant");
        check(SuggestionRanking.score("message","mes",1400,0)>SuggestionRanking.score("mesophile","mes",300000,4),"frequent word beats rare entry despite context");
        List<LanguageEngine.Suggestion> hello=Arrays.asList(new LanguageEngine.Suggestion("Hola","es",SuggestionRanking.score("hola","Hola",100,0)),new LanguageEngine.Suggestion("Holà","fr",SuggestionRanking.score("holà","Hola",38000,0)),new LanguageEngine.Suggestion("Holanda","es",SuggestionRanking.score("holanda","Hola",3000,0)),new LanguageEngine.Suggestion("Holandés","es",SuggestionRanking.score("holandés","Hola",4000,0)));
        check(SuggestionRanking.top(hello,"Hola").get(0).word.equals("Hola"),"Hola ranking preserves typed spelling first");
        check(!SuggestionRanking.top(hello,"Hola").get(1).word.equals("Holà"),"language diversity cannot force obscure accent variant second");
        replace=WordReplacement.plan("hello ","","","hello","iyi",true,false,"tr");check(replace!=null&&replace.word.equals("İyi"),"Turkish translated sentence capital uses dotted I");
        replace=WordReplacement.plan("say hello ","","","hello","ışık",false,false,"tr");check(replace!=null&&replace.word.equals("ışık"),"Turkish dotless spelling retained mid sentence");
        if(args.length>1){List<LanguageEngine.Suggestion> actual=new ArrayList<>();for(String line:java.nio.file.Files.readAllLines(java.nio.file.Paths.get(args[1]),java.nio.charset.StandardCharsets.UTF_8)){String[] parts=line.split("\t");actual.add(new LanguageEngine.Suggestion(parts[1],parts[0],SuggestionRanking.score(parts[1],"Hola",Integer.parseInt(parts[2]),0)));}List<LanguageEngine.Suggestion> ranked=SuggestionRanking.top(actual,"Hola");check(ranked.get(0).word.equalsIgnoreCase("hola")&&ranked.get(0).language.equals("es"),"actual Hola fixture prefers common Spanish greeting");check(!contains(ranked,"holá")&&!contains(ranked,"holà"),"actual Hola fixture suppresses much rarer accent variants");System.out.println("Hola top three: "+ranked.stream().map(v->v.word+" ("+v.language+")").collect(java.util.stream.Collectors.joining(", ")));}
        check(LanguageEngine.upper("i","tr").equals("İ"),"Turkish-only shifted i uses dotted İ");
        check(LanguageEngine.upper("ı","tr").equals("I"),"Turkish shifted dotless ı uses I");
        check(LanguageEngine.upper("i","en").equals("I"),"English shift keeps I");
        List<LanguageEngine.Suggestion> shared=SuggestionRanking.matching(Arrays.asList(new LanguageEngine.Suggestion("Holanda","pt",100,true),new LanguageEngine.Suggestion("Holanda","es",90,true),new LanguageEngine.Suggestion("Holanda","en",80,false)),"Hola",40);
        check(shared.size()==1&&shared.get(0).languages.equals(new LinkedHashSet<>(Arrays.asList("es","pt"))),"same spelling lists ES and PT once, excluding subtitle-only EN");
        check(shared.get(0).word.equals("Holanda"),"shared spelling retains proper name casing");
        System.out.println(checks+" regression checks passed");
    }
}
