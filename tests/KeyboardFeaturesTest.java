package com.emili.adaptivekeyboard;
public final class KeyboardFeaturesTest {
    static int checks;
    static void check(boolean value,String message){checks++;if(!value)throw new AssertionError(message);}
    public static void main(String[] args){
        RGBBrightness light=new RGBBrightness();light.sync(0xff804020);
        check(light.adjust(64)==0xff402010,"linked brightness scales every RGB channel");
        check(light.adjust(255)==0xffff8040,"brightening preserves ratio without clipping");
        check(light.adjust(0)==0xff000000,"brightness reaches black");light.sync(0xff000000);
        check(light.adjust(128)==0xff804020,"black-to-color restores original hue");
        for(int i=0;i<20;i++){light.adjust(1);light.adjust(0);light.adjust(255);}
        check(light.adjust(128)==0xff804020,"repeated low brightness does not accumulate rounding drift");
        light.sync(0xff008040);check(light.adjust(64)==0xff004020,"manual RGB changes establish a new ratio");
        check(light.adjust(-10)==0xff000000&&light.adjust(300)==0xff00ff80,"brightness clamps its range");
        RGBBrightness black=new RGBBrightness();check(black.adjust(120)==0xff787878,"initial black brightens neutrally");
        check(RGBBrightness.level(0xff204080)==128,"brightness is peak RGB channel");
        RepeatDelete hold=new RepeatDelete();hold.start();for(int i=0;i<17;i++)hold.advance();check(!hold.words(),"short hold retains character deletion");hold.advance();check(hold.words()&&hold.interval()>RepeatDelete.INTERVAL_MS,"long hold moves to paced word deletion");for(int i=0;i<20;i++)hold.advance();check(hold.interval()==160,"word deletion accelerates with a safe floor");hold.stop();check(!hold.words()&&!hold.held(),"release resets word acceleration");hold.start();check(!hold.words(),"new press begins with characters");
        check(DeletionUnit.wordLength("hello world  ")==7,"word deletion includes trailing spaces");check(DeletionUnit.wordLength("hello café")==5,"word deletion preserves decomposed accents");check(DeletionUnit.wordLength("hello 👨‍👩‍👧‍👦")==11,"word deletion preserves joined emoji");check(DeletionUnit.wordLength("hello\n")==6,"word deletion crosses trailing newline only");check(DeletionUnit.wordLength("")==0,"empty word deletion is harmless");
        check(DetailText.meaning("to rely on","en").equals("- To rely on."),"meaning dash and capital");
        check(DetailText.meaning("  istanbul\nexample  ","tr").equals("- İstanbul\nexample."),"meaning locale-aware initial, example retained");
        check(DetailText.meaning("","en").isEmpty(),"empty meaning remains empty");

        check(DetailText.wordAt("Greek etymology, word",8).equals("etymology"),"long press resolves exact word");
        check(DetailText.wordAt("café",3).equals("café"),"decomposed accents stay attached");
        check(DetailText.wordAt("𓅓 word",0).isEmpty(),"symbols are not selectable words");
        check(DetailText.wordAt("world, etymology",5).isEmpty(),"punctuation does not replace editor text");
        check(DetailText.wordAt("l’origine",4).equals("l’origine"),"internal apostrophes retained");
        check(DetailText.etymology("Latin → English\n▲\nFrom Latin.").equals("From Latin.\n\nEtymology\nLatin → English"),"narrative precedes family tree");
        check(DetailText.etymology("From Old English.").equals("From Old English."),"unstructured origins retained");
        check(DetailText.etymology("Etymology tree\nOld English weorold\nEnglish world\nFrom Middle English world.\nCognates\nGerman Welt.","Etymology","en","world").equals("From Middle English world.\nCognates\nGerman Welt.\n\nEtymology\nOld English weorold\nEnglish world"),"actual pinned headword boundary moves full narrative before ancestry");
        java.util.List<LanguageEngine.Suggestion> completions=java.util.Arrays.asList(new LanguageEngine.Suggestion("etymologisch verwandt","de",99000),new LanguageEngine.Suggestion("etymologisch","de",90000),new LanguageEngine.Suggestion("etymology","en",85000));
        java.util.List<LanguageEngine.Suggestion> ranked=SuggestionRanking.matching(completions,"ety",3);
        check(ranked.get(0).word.equals("etymologisch")&&ranked.get(1).word.equals("etymology"),"single words precede more highly scored phrases");
        check(SuggestionRanking.matching(completions,"etymologisch v",3).get(0).word.equals("etymologisch verwandt"),"typed multiword prefix retains phrase completion");
        EdgeBackGesture back=new EdgeBackGesture();back.begin(4,100,24,100,8,true);
        check(!back.move(50,102)&&back.move(120,104),"rightward left-edge swipe returns from a panel");
        check(!back.move(180,104),"back swipe fires only once");
        back.begin(40,100,24,100,8,true);check(!back.move(180,100),"middle-of-panel swipe stays with its content");
        back.begin(4,100,24,100,8,true);check(!back.move(8,140)&&!back.move(180,140),"vertical scrolling cancels edge back");
        back.begin(4,100,24,100,8,false);check(!back.move(180,100),"normal keyboard never intercepts edge typing");
        back.begin(4,100,24,100,8,true);back.cancel();check(!back.move(180,100),"cancelled word-hold/multitouch gesture never navigates");
        back.begin(4,100,24,100,8,true);check(!back.move(80,102),"short edge motion is not back");
        PhraseContext phrase=PhraseContext.capture("  Hola. ¿Qué tal?\nMe gusta tu sonrisa ","",null);
        check(phrase!=null&&phrase.text.equals("Hola. ¿Qué tal?\nMe gusta tu sonrisa"),"capture every sentence and line in the draft");
        PhraseContext.Undo undo=phrase.undoFor("Hi. How are you?\nI like your smile",null);
        check(undo.matches("  Hi. How are you?\nI like your smile ","",null)&&undo.original.equals("  Hola. ¿Qué tal?\nMe gusta tu sonrisa "),"undo restores the complete draft and outer whitespace");
        PhraseContext.Undo second=PhraseContext.capture(undo.before,"",null).undoFor("Salut. Ça va ?\nJ’aime ton sourire",undo);
        check(second.matches("  Salut. Ça va ?\nJ’aime ton sourire ","",null)&&second.original.equals(undo.original),"switching targets preserves the user's original draft");
        phrase=PhraseContext.capture("Me gusta tu son","risa. Next sentence.",null);
        check(phrase!=null&&phrase.text.equals("Me gusta tu sonrisa. Next sentence."),"whole draft includes every sentence after the cursor");
        undo=phrase.undoFor("I like your smile. Next sentence.",null);
        check(undo.matches("I like your smile. Next sentence.","",null)&&undo.original.equals("Me gusta tu sonrisa. Next sentence."),"mid-draft undo restores the complete original");
        check(!undo.matches(undo.before,"","selected")&&!undo.matches("I like your"," smile. Next sentence.",null),"undo rejects a new selection or cursor position");
        check(phrase.matches("Me gusta tu son","risa. Next sentence.",null),"fresh phrase snapshot accepted");
        check(!phrase.matches("Me gusta otra son","risa. Next sentence.",null),"reject edited phrase snapshot");
        check(PhraseContext.capture("hello","",null)==null,"single word hides phrase control");
        check(PhraseContext.capture(null,"",null)==null,"missing context hides phrase control");
        check(PhraseContext.capture("hello there","",null)!=null,"two words show phrase control");
        phrase=PhraseContext.capture("Bonjour. "," bien","Ça va");
        check(phrase.text.equals("Bonjour. Ça va bien")&&phrase.matches("Bonjour. "," bien","Ça va"),"selection remains part of the verified whole draft");
        undo=phrase.undoFor("Hello. It goes well",null);
        check(undo.matches("Hello. It goes well","",null)&&undo.original.equals("Bonjour. Ça va bien"),"undo restores a draft with an initial selection");
        check(PhraseContext.capture(new String(new char[PhraseContext.CONTEXT_LIMIT]),"more text",null)==null,"bounded editor context cannot masquerade as a complete draft");
        check(PhraseContext.lastWord("I like your smile").equals("smile"),"collapsed phrase keeps final word");
        check(!TypingPolicy.capitalize("","suffix",4,1),"unavailable mid-sentence left context stays lowercase");
        check(TypingPolicy.capitalize("","",0,1|0x80000),"no-suggestions text still begins uppercase");
        check(TypingPolicy.capitalize("Hi.","",3,1),"period enables uppercase without a space");
        check(TypingPolicy.capitalize("Hi. ","",4,1|0x80000),"no-suggestions text capitalizes after a period");
        check(DetailText.meaning("Already complete.","en").equals("- Already complete."),"meaning does not duplicate its final period");
        check(TypingPolicy.capitalize("Hi. ","",4,1|0x4000),"explicit sentence caps work");
        check(!TypingPolicy.capitalize("Hi there ","",9,1),"normal mid-sentence lowercase");
        check(TypingPolicy.personalizedLearning(0)&&TypingPolicy.personalizedLearning(6),"ordinary fields keep emoji history and online notes");
        check(!TypingPolicy.personalizedLearning(0x1000000|6),"incognito fields disable emoji history and online notes");
        check(TypingPolicy.cloudAllowed(1,6)&&TypingPolicy.cloudAllowed(1|0x4000,0),"plain text fields may send an explicitly requested word or phrase");
        check(!TypingPolicy.cloudAllowed(1|128,0)&&!TypingPolicy.cloudAllowed(1|144,0)&&!TypingPolicy.cloudAllowed(1|224,0)&&!TypingPolicy.cloudAllowed(2|16,0),"password fields never send");
        check(!TypingPolicy.cloudAllowed(1,0x1000000),"incognito fields never send");
        check(!TypingPolicy.cloudAllowed(1|16,0)&&!TypingPolicy.cloudAllowed(1|32,0)&&!TypingPolicy.cloudAllowed(1|208,0),"URL and email fields never send");
        check(!TypingPolicy.cloudAllowed(2,0)&&!TypingPolicy.cloudAllowed(3,0),"number and phone fields never send");
        check(CloudPolicy.remainingHeader("29")==29&&CloudPolicy.remainingHeader(null)==-1&&CloudPolicy.remainingHeader("x")==-1,"remaining-phrase header parsing");
        // Owner decision (28 Nov 2026): AMK Plus appears once 30 cloud phrases are used this month, whatever the tier.
        for(int used=-1;used<30;used++)check(!CloudPolicy.showPlus(used,"2027-01-01","2026-12-10",false),"AMK Plus hidden after "+used+" phrases");
        check(CloudPolicy.showPlus(30,"2027-01-01","2026-12-10",false)&&CloudPolicy.showPlus(31,"2027-01-01","2026-12-10",false)&&CloudPolicy.showPlus(1500,"","2026-12-10",false),"AMK Plus shows from the 30th phrase on");
        check(!CloudPolicy.showPlus(45,"2027-01-01","2027-01-01",false),"last month's count is stale on the reset day");
        check(CloudPolicy.showPlus(0,"2027-01-01","2026-12-10",true),"a store purchase always shows AMK Plus");
        check(CloudPolicy.usedPhrases(31,"plus",1469)==31&&CloudPolicy.usedPhrases(-1,"plus",1470)==30&&CloudPolicy.usedPhrases(-1,"free",0)==30&&CloudPolicy.usedPhrases(-1,"free",-1)==-1,"used phrases from the gateway, or derived from remaining");
        check(CloudPolicy.supportedPair("es","en")&&!CloudPolicy.supportedPair("es","es")&&!CloudPolicy.supportedPair("es","xx"),"gateway language pairs");
        String mac="mmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmm";
        check(CloudPolicy.validToken("v2.eyJ2IjoyfQ."+mac)&&!CloudPolicy.validToken("v2.eyJ2IjoyfQ."+mac+"\n")&&!CloudPolicy.validToken("v1.eyJ2IjoyfQ."+mac),"session token format");
        check(CloudPolicy.validInstallId("CQkJCQkJCQkJCQkJCQkJCQkJCQkJCQkJCQkJCQkJCQk")&&!CloudPolicy.validInstallId("short"),"install id format");
        check(CloudPolicy.preferredOffer(new String[]{"winback-199","promo-199"},new String[]{"winback-199"}).equals("winback-199")&&CloudPolicy.preferredOffer(new String[]{"promo-199"},new String[0]).isEmpty(),"developer-determined offers follow the gateway");
        check(CloudPolicy.paidProduct(java.util.Arrays.asList("amk_plus"))&&CloudPolicy.paidProduct(java.util.Arrays.asList("amk_plus_family"))&&!CloudPolicy.paidProduct(java.util.Arrays.asList("other"))&&!CloudPolicy.paidProduct(null),"individual and family purchases both reach the gateway");
        check(CloudPolicy.preferredOffer(new String[]{null,"family-winback-399"},new String[]{"winback-199","family-winback-399"}).equals("family-winback-399"),"the family subscription uses its own EUR 3.99 win-back offer");
        String reset=CloudPolicy.resetLabel("2027-01-01",java.util.Locale.US);
        check(reset.equals("Jan 1")&&CloudPolicy.resetLabel("soon",java.util.Locale.US).equals("soon"),"limit reset date label");
        String freeLimit=CloudPolicy.limitMessage("free",reset);
        check(freeLimit.equals("Monthly limit reached, resets Jan 1. Offline translation still works. Open AMK for AMK Plus."),"free-cap strip message names the reset date, offline translation and AMK Plus: "+freeLimit);
        check(CloudPolicy.limitMessage("plus",reset).equals("This month's fair-use limit is reached. Cloud translation resumes Jan 1.")&&CloudPolicy.limitMessage("family",reset).equals(CloudPolicy.limitMessage("plus",reset)),"paid tiers see the fair-use message");
        check(!freeLimit.contains("€")&&!CloudPolicy.limitMessage("plus",reset).contains("€"),"the keyboard limit messages never show prices");
        check(CloudPolicy.isLimitTemplate(CloudPolicy.limitTemplate("free"))&&CloudPolicy.isLimitTemplate(CloudPolicy.limitTemplate("plus"))&&!CloudPolicy.isLimitTemplate("Select a shorter phrase."),"limit templates are recognised for the strip");
        // Owner, 28 Nov 2026: the restore arrow after a word picked from the strip puts the typed word back.
        EditMemory pick=new EditMemory();pick.remember("I said ","","hello ","helo",1000);
        check(pick.valid("I said hello ","",5000)&&pick.deleteCount()==6&&pick.restore().equals("helo"),"undo a picked suggestion within 15 s");
        check(!pick.valid("I said hello w","",5000)&&!pick.valid("I said hello ","x",5000)&&!pick.valid("I said hello ","",17000),"no undo after more typing, a cursor move, or 15 s");
        // Owner, 28 Nov 2026: section headings are never meanings, and every origin names its source.
        check(WordSources.heading("Translations.")&&WordSources.heading("See also")&&WordSources.heading("  ")&&WordSources.heading(null)&&WordSources.heading("translations"),"Wiktextract headings are not definitions");
        check(!WordSources.heading("Figure de style")&&!WordSources.heading("hypotyposis"),"real glosses pass");
        // hypotypose (fr), as the v2 French pack has it: one English sense labelled "Translations" and a direct label that is the word itself.
        java.util.List<MeaningText.Item> hypotypose=java.util.Arrays.asList(new MeaningText.Item(java.util.Collections.singletonMap("en","Translations")),new MeaningText.Item(java.util.Collections.singletonMap("en","hypotypose")));
        check(MeaningText.choose(hypotypose,"en","fr",java.util.Arrays.asList("hypotypose","hypotyposis","ipotiposi")).empty(),"hypotypose: no junk meaning line, so the online notes are asked");
        check(WordSources.NATIVE_EDITIONS.keySet().equals(new java.util.HashSet<>(java.util.Arrays.asList("cs","de","el","es","fr","it","nl","pl","pt","ru","tr"))),"Kaikki native editions for our languages (no Hungarian, English is the main one)");
        check(WordSources.NATIVE_EDITIONS.get("pl").equals("język polski")&&WordSources.NATIVE_EDITIONS.get("ru").equals("Русский"),"each edition's own name for its language");
        check(WordSources.wiktionaryUrl("fr","hypotypose").equals("https://fr.wiktionary.org/wiki/hypotypose#Fran%C3%A7ais"),"Search on Wiktionary opens the French edition at the French section: "+WordSources.wiktionaryUrl("fr","hypotypose"));
        check(WordSources.wiktionaryUrl("hu","szó").equals("https://hu.wiktionary.org/wiki/sz%C3%B3"),"Hungarian has its own Wiktionary even without a Kaikki extract");
        check(WordSources.wiktionaryUrl("en","word").equals("https://en.wiktionary.org/wiki/word#English")&&WordSources.wiktionaryUrl("xx","word").equals("https://en.wiktionary.org/wiki/word"),"English edition with a language anchor");
        check(WordSources.wiktionaryUrl("es","buenos días").equals("https://es.wiktionary.org/wiki/buenos_d%C3%ADas#Espa%C3%B1ol")&&WordSources.wiktionaryUrl("fr"," ")==null,"spaces become underscores; blank words open nothing");
        check(String.format(WordSources.NATIVE_SOURCE,WordSources.editionHost("fr")).equals("Origin from fr.wiktionary.org via Kaikki.org (CC BY-SA 4.0)"),"the source line names the edition");
        check(WordSources.sourceSentence(null,v->v).equals(WordSources.ENGLISH_SOURCE)&&WordSources.sourceSentence("fr.wiktionary.org",v->v).equals("Origin from fr.wiktionary.org via Kaikki.org (CC BY-SA 4.0)"),"the info mark carries the source sentence");
        // Owner, 28 Nov 2026: the user's own words come first for a matching prefix, ahead of an exact
        // dictionary word, a much more frequent completion and a typo correction.
        LanguageEngine.Suggestion own=new LanguageEngine.Suggestion("zorbixa","personal:learned",1000);own.personal=true;
        LanguageEngine.Suggestion exact=new LanguageEngine.Suggestion("zor","en",900000),common=new LanguageEngine.Suggestion("zorro","es",800000);
        LanguageEngine.Suggestion fix=new LanguageEngine.Suggestion("zoo","en",590000);fix.correction=true;
        java.util.List<LanguageEngine.Suggestion> ownFirst=SuggestionRanking.matching(java.util.Arrays.asList(exact,common,fix,own),"zor",3);
        check(ownFirst.get(0).word.equals("zorbixa")&&ownFirst.get(0).personal,"Your words lead the strip: "+ownFirst.get(0).word);
        check(SuggestionRanking.matching(java.util.Arrays.asList(exact,common,fix),"zor",3).get(0).word.equals("zoo"),"without an own word, corrections still lead");
        check(SuggestionRanking.matching(java.util.Arrays.asList(exact,own),"q",3).isEmpty(),"an own word needs a matching prefix");
        // Read aloud (owner, 28 Nov 2026).
        check(SpeechPolicy.localeTag("pt").equals("pt-BR")&&SpeechPolicy.localeTag("zh-Hant").equals("zh-TW")&&SpeechPolicy.localeTag("ru").equals("ru")&&SpeechPolicy.localeTag(null).equals("en"),"voice per word language");
        check(!SpeechPolicy.voiceAvailable(-1)&&!SpeechPolicy.voiceAvailable(-2)&&SpeechPolicy.voiceAvailable(0)&&SpeechPolicy.voiceAvailable(1),"missing or unsupported voices are reported, not spoken");
        check(SpeechPolicy.text("  hola \n  amigo ").equals("hola amigo")&&SpeechPolicy.text(null).isEmpty()&&SpeechPolicy.text(new String(new char[5000]).replace('\0','a')).length()==SpeechPolicy.MAX_LENGTH,"text to read is trimmed and bounded");
        // rc40 ANR fix: the update throttle is lock-free, lets one caller through per interval and never blocks.
        PackDownload.Throttle throttle=new PackDownload.Throttle(1000);
        check(throttle.claim(5000)&&!throttle.claim(5500)&&throttle.claim(6000),"throttle: once per interval");
        PackDownload.Throttle shared=new PackDownload.Throttle(60000);
        java.util.concurrent.atomic.AtomicInteger winners=new java.util.concurrent.atomic.AtomicInteger();
        Thread[] racers=new Thread[8];
        for(int i=0;i<racers.length;i++){racers[i]=new Thread(()->{if(shared.claim(100000))winners.incrementAndGet();});racers[i].start();}
        for(Thread t:racers)try{t.join(2000);}catch(InterruptedException e){throw new AssertionError(e);}
        check(winners.get()==1,"eight concurrent fields start one background update: "+winners.get());
        check(PackDownload.CHECK_INTERVAL>=1024*1024,"selection checks at most once per megabyte while decompressing");
        // P6 item 7: v1 packs are recognised as earlier versions and updated on unmetered networks only.
        check(PackDownload.olderVersion("es-0123456789abcdef.sqlite","es","es-fedcba9876543210.sqlite"),"a v1 pack file is an older version");
        check(!PackDownload.olderVersion("es-fedcba9876543210.sqlite","es","es-fedcba9876543210.sqlite"),"the current file is not older");
        check(!PackDownload.olderVersion("en-0123456789abcdef.sqlite","es","es-fedcba9876543210.sqlite")&&!PackDownload.olderVersion("combined-0123456789abcdef.sqlite","es","x")&&!PackDownload.olderVersion("es.download","es","x")&&!PackDownload.olderVersion("es-0123.sqlite","es","x"),"other languages, aggregates and temporary files are kept");
        long mb=1024L*1024;
        check(PackDownload.requiredSpace(100*mb,40*mb,300*mb,0)==(200+300+40+32)*mb,"a new pack keeps the original free-space rule");
        check(PackDownload.requiredSpace(100*mb,40*mb,300*mb,90*mb)==(200+300+40+32-90)*mb,"an update credits the older file it replaces");
        check(PackDownload.requiredSpace(100*mb,40*mb,0,500*mb)==(100+40+32)*mb,"never less than the download itself needs");
        check(PackDownload.autoUpdate(true,true,true)&&!PackDownload.autoUpdate(true,true,false)&&!PackDownload.autoUpdate(false,true,true)&&!PackDownload.autoUpdate(true,false,true),"background updates: selected, outdated and unmetered only");
        // P6 item 11: Mars and Monaco letters, strip text and Owl / hieroglyph icons meet WCAG AA.
        for(int[] palette:new int[][]{PaletteContrast.MARS,PaletteContrast.MONACO,PaletteContrast.PETRA}){
            check(PaletteContrast.ratio(palette[1],palette[2])>=PaletteContrast.TEXT,"theme letters on keys reach 4.5:1");
            check(PaletteContrast.ratio(palette[1],palette[0])>=PaletteContrast.TEXT,"theme strip text on the background reaches 4.5:1");
            check(PaletteContrast.ratio(PaletteContrast.iconColor(palette[0],palette[2],palette[1]),palette[0])>=PaletteContrast.ICON,"hieroglyph icons on the background reach 3:1");
            check(PaletteContrast.readable(palette),"theme is readable");
        }
        check(Math.abs(PaletteContrast.ratio(0xff000000,0xffffffff)-21)<0.01&&Math.abs(PaletteContrast.ratio(0xff777777,0xff777777)-1)<1e-9,"contrast formula matches WCAG");
        check(!PaletteContrast.readable(new int[]{0xff777777,0xff888888,0xff999999}),"a low-contrast palette fails");
        check(PaletteContrast.iconColor(PaletteContrast.MONACO[0],PaletteContrast.MONACO[2],PaletteContrast.MONACO[1])==PaletteContrast.MONACO[1],"Monaco's two dark blues: icons use the gold letters");
        check(PaletteContrast.iconColor(PaletteContrast.MARS[0],PaletteContrast.MARS[2],PaletteContrast.MARS[1])==PaletteContrast.MARS[2],"Mars keeps key-coloured icons");
        check(PaletteContrast.ratio(PaletteContrast.MONACO[0],PaletteContrast.MONACO[2])<1.8&&PaletteContrast.ratio(PaletteContrast.MONACO[1],PaletteContrast.MONACO[0])>=7,"Monaco: two dark blues and light gold letters");
        check(CloudPolicy.plusActive("plus")&&CloudPolicy.plusActive("family")&&!CloudPolicy.plusActive("free")&&!CloudPolicy.plusActive(null),"P6 item 10: Plus and Family hide the keyboard's AMK Plus row");
        check(CloudPolicy.menuLabel("plus").equals("AMK Plus active")&&CloudPolicy.menuLabel("family").equals("AMK Plus active")&&CloudPolicy.menuLabel("free").equals("AMK Plus"),"P6 item 10: the main menu says AMK Plus is active");
        check(CloudPolicy.planStatus("free",12,"Jan 1").equals("Your plan: Free · 12 of 30 cloud translations left this month · resets Jan 1"),"Plus screen shows the free allowance left");
        check(CloudPolicy.planStatus("plus",1488,"Jan 1").equals("Your plan: AMK Plus · 1488 of 1500 cloud translations left this month · resets Jan 1"),"Plus screen shows the AMK Plus allowance (D4: 1,500)");
        check(CloudPolicy.planStatus("family",1500,"Jan 1").equals("Your plan: AMK Plus Family · 1500 of 1500 cloud translations left this month · resets Jan 1"),"each Family member has 1,500 (D4)");
        check(CloudPolicy.planStatus("free",-1,"").equals("Your plan: Free · 30 cloud translations a month"),"Plus screen before the first session");
        check(WordContext.atCursor("say sim","plified now").equals("simplified"),"lookup joins the word across the cursor");
        check(WordContext.atCursor("say ","up now").equals("up"),"lookup before word");
        WordReplacement.Edit edit=WordReplacement.plan("say sim","","plified now","simplified","egyszerűsített");
        check(edit!=null&&edit.deleteBefore==3&&edit.deleteAfter==7,"replace whole inspected word");
        edit=WordReplacement.plan("say ","","up now","up","arriba");check(edit!=null&&edit.deleteBefore==0&&edit.deleteAfter==2,"replace word right of cursor");
        check(WordReplacement.plan("say sim","","plifies now","simplified","x")==null,"reject stale lookup");
        check(WordReplacement.plan("user_sim","","plified","simplified","x")==null,"reject identifier suffix");
        check(EmojiPolicy.matches("SONRÍSA","cara feliz sonrisa","😀"),"accent/case insensitive Spanish");
        check(EmojiPolicy.matches("  happy   face  ","happy grinning face","😀"),"multiword query whitespace");
        check(!EmojiPolicy.matches("happy cat","happy grinning face","😀"),"require every search word");
        check(EmojiPolicy.matches("🐈","cat animal","🐈"),"search by emoji");
        check(EmojiPolicy.matches("MOSOLY","mosoly vidám arc","😀"),"Hungarian keywords");
        String history="";for(int i=0;i<45;i++)history=EmojiPolicy.remember(history,"emoji"+i);
        check(history.split("\n").length==36,"bounded recent history");
        check(history.startsWith("emoji44\n"),"newest first");
        history=EmojiPolicy.remember(history,"emoji20");check(history.startsWith("emoji20\n"),"reuse moves to front");
        check(history.split("\n").length==36,"reuse keeps bound");
        String joined="👨‍👩‍👧‍👦",tone="👍🏽",flag="🇲🇽";
        history=EmojiPolicy.remember("",joined);history=EmojiPolicy.remember(history,tone);history=EmojiPolicy.remember(history,flag);history=EmojiPolicy.remember(history,joined);
        check(history.equals(joined+"\n"+flag+"\n"+tone),"ZWJ, modifier and regional sequences survive and deduplicate");
        check(KeyboardLayout.rows("QWERTZ")[0].equals("qwertzuiop"),"QWERTZ mapping");
        check(KeyboardLayout.rows("QWERTZ")[2].startsWith("y"),"QWERTZ lower row");
        check(KeyboardLayout.rows("AZERTY")[0].equals("azertyuiop"),"AZERTY mapping");
        check(KeyboardLayout.rows("AZERTY")[1].equals("qsdfghjklm"),"AZERTY M position");
        check(KeyboardLayout.rows("unknown")[0].equals("qwertyuiop"),"invalid saved layout has QWERTY fallback");
        ColorPaletteLibrary palettes=new ColorPaletteLibrary(new java.util.ArrayList<>());
        int[] originalColors={1,2,3};ColorPaletteLibrary.Entry ocean=palettes.save("  Ocean  ",originalColors);originalColors[0]=99;
        check(ocean.name.equals("Ocean")&&ocean.colors()[0]==1,"saved palette normalizes name and copies colors");
        ColorPaletteLibrary.Entry revised=palettes.save("ocean",new int[]{4,5,6});check(revised.id.equals(ocean.id)&&palettes.entries().size()==1,"saving existing name updates its stable entry");
        ColorPaletteLibrary.Entry sun=palettes.save("Sun",new int[]{7,8,9});
        palettes.rename(ocean.id,"Blue sky");check(palettes.find(ocean.id).name.equals("Blue sky")&&palettes.find(ocean.id).colors()[0]==4,"rename preserves identity and colors");
        boolean collision=false;try{palettes.rename(ocean.id,"Sun");}catch(IllegalArgumentException expected){collision=true;}check(collision&&palettes.entries().size()==2,"rename collision never deletes another palette");
        check(palettes.delete(sun.id)&&palettes.find(sun.id)==null&&palettes.find(ocean.id)!=null,"delete only the chosen identity");
        check(!palettes.delete(sun.id),"repeat delete is harmless");
        boolean empty=false;try{palettes.save("  ",new int[]{1,2,3});}catch(IllegalArgumentException expected){empty=true;}check(empty,"blank model names rejected");
        for(int n=0;n<ColorPaletteLibrary.LIMIT-1;n++)palettes.save("Palette "+n,new int[]{n,n,n});
        boolean full=false;try{palettes.save("Overflow",new int[]{0,0,0});}catch(IllegalStateException expected){full=true;}check(full&&palettes.entries().size()==ColorPaletteLibrary.LIMIT&&palettes.find(ocean.id)!=null,"full library preserves every existing palette");
        check(palettes.rename(ocean.id,"Evening").name.equals("Evening"),"rename works at the limit");
        check(palettes.save("Evening",new int[]{10,11,12}).id.equals(ocean.id),"update works at the limit");
        check(palettes.update(ocean.id,"Dusk",new int[]{13,14,15}).colors()[1]==14&&palettes.find(ocean.id).name.equals("Dusk"),"rename and recolor preserve entry identity at capacity");
        for(String name:KeyboardLayout.NAMES){String[][] rows=KeyboardLayout.keyRows(name);check(rows.length==4&&rows[3][3].equals("space"),"demo/live rows match: "+name);check(rows[2][0].equals("⇧")&&rows[2][rows[2].length-1].equals("⌫"),"third-row controls: "+name);}
        check(KeyboardLayout.weight("space")==5.2f&&KeyboardLayout.weight("↵")==1.35f,"production and tutorial key proportions");
        // P6 item 4: the number pad key sits after ABC on the numbers/symbols layer only, and the space bar makes room.
        String[] letterBottom=KeyboardLayout.bottomRow(false),symbolBottom=KeyboardLayout.bottomRow(true);
        check(!java.util.Arrays.asList(letterBottom).contains("▦")&&letterBottom[0].equals("123"),"letters layer has no number pad key");
        check(symbolBottom[0].equals("ABC")&&symbolBottom[1].equals("▦")&&symbolBottom[2].equals("☺"),"symbols layer bottom row starts ABC, ▦, emoji");
        for(String[] symbolRow:KeyboardLayout.SYMBOL_ROWS)check(!java.util.Arrays.asList(symbolRow).contains("▦"),"number pad key left the digit row");
        float letterTotal=0,symbolTotal=0;for(String key:letterBottom)letterTotal+=KeyboardLayout.weight(key,letterBottom);for(String key:symbolBottom)symbolTotal+=KeyboardLayout.weight(key,symbolBottom);
        check(Math.abs(letterTotal-symbolTotal)<0.001f,"both bottom rows keep the same total width");
        check(KeyboardLayout.weight("space",symbolBottom)<KeyboardLayout.weight("space",letterBottom),"space bar is shorter on the symbols layer");
        check(KeyboardLayout.weight("▦",symbolBottom)==KeyboardLayout.weight("☺",symbolBottom),"number pad key is as wide as the emoji key");
        for(String key:symbolBottom)if(!key.equals("space"))check(KeyboardLayout.weight("space",symbolBottom)>KeyboardLayout.weight(key,symbolBottom),"shortened space bar stays the widest key");
        check(KeyboardLayout.weight("space",symbolBottom)>=0.75f*KeyboardLayout.weight("space",letterBottom),"space bar keeps at least 75% of its width");
        check(TranslationSensePolicy.priority("es","mejor",TranslationSensePolicy.BETTER,"es mejor","")>TranslationSensePolicy.priority("es","mejor","1e09d42308bd5d6a124fcadf","es mejor",""),"mejor defaults to better, not instead");
        check(TranslationSensePolicy.priority("es","mejor",TranslationSensePolicy.BEST,"es el mejor","")>TranslationSensePolicy.priority("es","mejor",TranslationSensePolicy.BETTER,"es el mejor",""),"article selects superlative");
        check(TranslationSensePolicy.priority("es","mejor",TranslationSensePolicy.BEST,"es el mejor","que antes")<900,"explicit comparison retains better");
        check(TranslationSensePolicy.priority("es","mejor",TranslationSensePolicy.BEST,"a lo mejor","")<900,"idiom is not guessed to mean best");
        System.out.println(checks+" emoji history/search and keyboard layout checks passed");
    }
}
