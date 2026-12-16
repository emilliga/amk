package com.emili.adaptivekeyboard;

import java.text.Normalizer;
import java.util.*;

/** Small deterministic offline baseline. No trained detector or automatic corrections. */
public final class LanguageEngine {
    // Retain experimental scripts and their packs for future development.
    // P6 item 13: Russian, Polish, Dutch and Czech. They are offered only once the pack catalog lists them (LanguagePacks.offered).
    // Owner, 1 Dec 2026: Hindi and Sanskrit, with the Devanagari keyboard (Devanagari). Sanskrit works without its pack.
    public static final String[] AVAILABLE_CODES = {"es", "en", "de", "fr", "it", "hu", "pt", "tr", "ru", "pl", "nl", "cs", "el", "la", "zh-Hans", "zh-Hant", "hi", "sa", "ja", "vi", "ar", "sv", "nb", "da", "is", "ca", "th", "nah", "yua", "quc", "id", "uk", "qu", "gn", "ur", "ko", "bn"};
    /** The new languages are appended so existing positions (WORDS, NAMES) are unchanged. */
    public static final String[] CODES = {"es", "en", "de", "fr", "it", "hu", "pt", "tr", "zh-Hans", "zh-Hant", "ja", "ja-Hira", "ja-Kana", "hi", "ru", "pl", "nl", "cs", "el", "la", "sa", "vi", "ar", "sv", "nb", "da", "is", "ca", "th", "nah", "yua", "quc", "id", "uk", "qu", "gn", "ur", "ko", "bn"};
    public static final String[] NAMES = {"Spanish", "English", "German", "French", "Italian", "Hungarian", "Portuguese", "Turkish", "Chinese (Simplified)", "Chinese (Traditional)", "Japanese (Kanji)", "Japanese (Hiragana)", "Japanese (Katakana)", "Hindi", "Russian", "Polish", "Dutch", "Czech", "Greek", "Latin", "Sanskrit", "Vietnamese", "Arabic", "Swedish", "Norwegian", "Danish", "Icelandic", "Valencian", "Thai", "Nahuatl", "Yucatec Maya", "K'iche'", "Indonesian", "Ukrainian", "Quechua", "Guaraní", "Urdu", "Korean", "Bengali"};
    /** English name for a language code: NAMES follows CODES, not AVAILABLE_CODES. */
    public static String name(String code){int i=Arrays.asList(CODES).indexOf(code);return i<0?code:NAMES[i];}
    /** Scripts and pseudo-languages whose names are not translated by the system locale. */
    // Owner, rc43: Japanese ("ja", the kanji pack) is offered and named by the system locale; its script packs keep fixed names.
    public static boolean fixedName(String code){return code.startsWith("zh-")||code.startsWith("ja-")||code.equals("hi")||code.equals("sa")||code.equals("ca")||code.equals("nah")||code.equals("yua")||code.equals("quc")||code.equals("qu")||code.equals("gn");} // Valencian, not the system's "Catalan"
    /** Offered before its pack is published: the Devanagari keyboard works on its own (Sanskrit's pack comes with v8). */
    // Vietnamese (owner, 13 Dec 2026): the Telex keyboard works before the vi pack is published.
    /** Second batch (owner, 15 Dec 2026: "let's add the suggested languages"): their keys work before their packs are published. */
    static final java.util.Set<String> NEW_BATCH=java.util.Collections.unmodifiableSet(new java.util.HashSet<>(java.util.Arrays.asList("id","uk","qu","gn","ur","ko","bn")));
    public static boolean keyboardOnly(String code){return "sa".equals(code)||"vi".equals(code)||"ar".equals(code)||NORDIC_AND_VALENCIAN.contains(code)||"th".equals(code)||"nah".equals(code)||"yua".equals(code)||"quc".equals(code)||NEW_BATCH.contains(code);} // Thai and Nahuatl (owner, 12-13 Dec 2026): their keys work before their packs are published
    /** Owner, 13 Dec 2026: Swedish, Norwegian (Bokmål), Danish, Icelandic and Valencian, keyboard-only until their packs are published. */
    static final java.util.List<String> NORDIC_AND_VALENCIAN=Arrays.asList("sv","nb","da","is","ca");
    private static final String[] WORDS = {
        "hola gracias mañana también cómo estás buenos días buenas noches por favor hasta luego sí no quiero puedo tengo vamos hablar aprender español amigo amiga café año niño niña mundo casa trabajo tiempo hoy bien tú qué para con una",
        "hello thanks thank you tomorrow also how are good morning evening please goodbye yes no want can have going speak learn English friend coffee year child world home work time today well what with the and this that",
        "hallo danke morgen auch wie geht guten Tag Abend bitte tschüss ja nein möchte kann habe gehen sprechen lernen Deutsch Freund Freundin Kaffee Jahr Kind Welt Haus Arbeit Zeit heute gut für und ich du über schön Grüße Straße",
        "bonjour merci demain aussi comment allez salut bonne journée soir nuit plaît revoir oui non veux peux parler apprendre français ami amie café année enfant monde maison travail temps aujourd’hui bien avec pour une et je tu ça très être où",
        "ciao grazie domani anche come stai buongiorno buonasera buonanotte favore arrivederci sì no voglio posso parlare imparare italiano amico amica caffè anno bambino mondo casa lavoro tempo oggi bene perché più è già con una e",
        "szia köszönöm holnap is hogy vagy jó reggelt estét éjszakát kérlek viszlát igen nem szeretnék tudok beszélni tanulni magyar barát kávé év gyerek világ ház munka idő ma jól és én te ő mi ti ők szép örülök üdvözlet együtt",
        "olá obrigado obrigada amanhã também como está bom dia boa noite favor adeus sim não quero posso falar aprender português amigo amiga café ano criança mundo casa trabalho tempo hoje bem você para com uma e ação coração pão saúde",
        "merhaba teşekkür teşekkürler günaydın iyi günler akşamlar geceler lütfen evet hayır ben sen biz siz yarın bugün şimdi arkadaş kahve dünya ev iş zaman güzel öğrenmek konuşmak Türkçe İstanbul Türkiye sıcak ışık"
    };
    public static final class Suggestion {
        public final String word, language;
        /** The pack's vocabulary rank, or -1 when the candidate didn't come from a pack's vocabulary. */
        public int rank=-1;
        public String reading="";
        /** P6 item 2: a typo correction or missing-space split, not a completion of the typed letters. */
        public boolean correction;
        /** One of the user's own words ("Your words"), shown before everything else for a matching prefix. */
        public boolean personal;
        final int score;
        public final Set<String> languages;final boolean nativeSpelling;
        Suggestion(String w,String l,int s){this(w,l,s,true);}
        Suggestion(String w,String l,int s,boolean nativeSpelling){this(w,l,s,Collections.singleton(l),nativeSpelling);}
        Suggestion(String w,String l,int s,Set<String> all,boolean nativeSpelling){word=w;language=l;score=s;languages=Collections.unmodifiableSet(new LinkedHashSet<>(all));this.nativeSpelling=nativeSpelling;}
    }
    private final Map<String, List<String>> dictionaries = new LinkedHashMap<>();
    public LanguageEngine() {
        for (int i=0;i<CODES.length;i++) dictionaries.put(CODES[i], i<WORDS.length?Arrays.asList(WORDS[i].split(" ")):Collections.emptyList());
    }
    public static String englishCase(String value){String plain=value.replace('’','\'').toLowerCase(Locale.ROOT);return Arrays.asList("i'll","i'd","i'm","i've").contains(plain)?"I"+value.substring(1):value;}
    public static String upper(String value,String code){return value.toUpperCase("tr".equals(code)?Locale.forLanguageTag("tr"):Locale.ROOT);}
    public static String fold(String s) {
        StringBuilder out=new StringBuilder();boolean latin=false;
        String decomposed=Normalizer.normalize(s.toLowerCase(Locale.ROOT),Normalizer.Form.NFD);
        for(int i=0;i<decomposed.length();){int cp=decomposed.codePointAt(i);i+=Character.charCount(cp);int type=Character.getType(cp);
            boolean mark=type==Character.NON_SPACING_MARK||type==Character.COMBINING_SPACING_MARK||type==Character.ENCLOSING_MARK;
            // Fold version 3 (docs/fold-rules.md): marks are dropped after Latin, Greek and Arabic letters; Cyrillic й and ё stay.
            if(mark&&latin)continue;if(!mark){Character.UnicodeScript script=Character.UnicodeScript.of(cp);latin=script==Character.UnicodeScript.LATIN||script==Character.UnicodeScript.GREEK||script==Character.UnicodeScript.ARABIC;}out.appendCodePoint(cp);
        }
        // Arabic: tatweel goes, alef maqsura reads as ya, ta marbuta as ha, alef wasla as alef (hamza seats and vowel marks went with the marks).
        return Normalizer.normalize(out,Normalizer.Form.NFC).replace("ß","ss").replace("ı","i").replace("’","'").replace("ς","σ").replace("\u0640","").replace('\u0649','\u064a').replace('\u0629','\u0647').replace('\u0671','\u0627');
    }
    static String spelling(String text){return spelling(text,Locale.ROOT);}
    private static String spelling(String text,Locale locale){
        return Normalizer.normalize(text.toLowerCase(locale).replace('’','\''),Normalizer.Form.NFC);
    }
    static boolean sameSpelling(String a,String b,String language){
        Locale locale="tr".equals(language)?Locale.forLanguageTag("tr"):Locale.ROOT;
        return spelling(a,locale).equals(spelling(b,locale));
    }
    public static String searchKey(String text){return fold(text).replaceAll("[^\\p{L}]","");}
    public static boolean matches(Suggestion item,String token){return fold(item.word).startsWith(fold(token))||!item.reading.isEmpty()&&!searchKey(token).isEmpty()&&searchKey(item.reading).startsWith(searchKey(token));}
    public static List<Suggestion> contractions(String token,Set<String> enabled){
        List<Suggestion> result=new ArrayList<>();if(!enabled.contains("en")||token.length()<2)return result;
        String[] words={"don't","doesn't","didn't","can't","couldn't","won't","wouldn't","shouldn't","mustn't","isn't","aren't","wasn't","weren't","I'm","I'd","I'll","I've","you're","you've","you'll","you'd","we're","we've","we'll","we'd","they're","they've","they'll","they'd","let's","that's","what's","who's","where's","here's","there's","it's","he's","she's","haven't","hasn't","hadn't"};
        for(String word:words)if(searchKey(word).equals(searchKey(token))&&!fold(word).equals(fold(token))){Suggestion item=new Suggestion(englishCase(word),"en",250000);item.reading=word;result.add(item);}return result;
    }
    public static String prefix(String before) {
        int end=before.length(), start=end;
        while(start>0) {
            int cp=before.codePointBefore(start);
            if (!Character.isLetter(cp) && Character.getType(cp)!=Character.NON_SPACING_MARK
                    && Character.getType(cp)!=Character.COMBINING_SPACING_MARK && cp!='\'' && cp!=0x2019 && cp!='-') break;
            start-=Character.charCount(cp);
        }
        while(start<end&&before.charAt(start)=='-')start++;
        return before.substring(start,end);
    }
    public List<Suggestion> suggest(String before, Set<String> enabled) {
        String token=prefix(before), search=fold(token);
        if(search.isEmpty() || enabled.isEmpty()) return Collections.emptyList();
        String context=before.substring(0,before.length()-token.length());
        String[] recent=context.trim().split("[^\\p{L}’']+");
        Map<String,Integer> relevance=new HashMap<>();
        for(String code:enabled) {
            int count=0;
            List<String> dict=dictionaries.get(code);
            if(dict==null) continue;
            for(int j=Math.max(0,recent.length-4);j<recent.length;j++) {
                for(String word:dict) if(fold(word).equals(fold(recent[j]))) { count++; break; }
            }
            relevance.put(code,count);
        }
        List<Suggestion> candidates=new ArrayList<>();
        for(String code:CODES) {
            if(!enabled.contains(code)) continue;
            List<String> dict=dictionaries.get(code);
            for(int j=0;j<dict.size();j++) {
                String word=dict.get(j);
                if(!fold(word).startsWith(search)) continue;
                int score=relevance.getOrDefault(code,0)*100 + (fold(word).equals(search)?50:0)-j;
                if(!token.isEmpty() && Character.isUpperCase(token.codePointAt(0))) {
                    word=token.equals(token.toUpperCase(Locale.ROOT)) && token.length()>1
                        ?upper(word,code):upper(word.substring(0,1),code)+word.substring(1);
                }
                candidates.add(new Suggestion(word,code,score));
            }
        }
        candidates.sort((a,b)->Integer.compare(b.score,a.score));
        List<Suggestion> result=new ArrayList<>();
        Set<String> seen=new HashSet<>();
        for(Suggestion s:candidates) if(seen.add(s.word.toLowerCase(Locale.ROOT))) {
            result.add(s); if(result.size()==3) break;
        }
        return result;
    }
    public static String accents(String letter, Set<String> enabled) {
        StringBuilder out=new StringBuilder();
        String[][] table={
            {"es","aá eé ií oó uúü nñ"}, {"de","aä oö uü sß"},
            {"fr","aàâ eéèêë iîï oô uùûü yÿ cç"}, {"it","aà eèé iì oò uù"},
            {"hu","aá eé ií oóöő uúüű"}, {"pt","aáàâã eéê ií oóôõ uú cç"}, {"tr","cç gğ iıİ oö sş uü"},
            // P6 item 13: Russian ё and ъ on е and ь; Polish and Czech letters; Dutch ë ï é.
            {"ru","её ьъ"}, {"pl","aą cć eę lł nń oó sś zźż"}, {"cs","aá cč dď eéě ií nň oó rř sš tť uúů yý zž"}, {"nl","eéëè iïí oöó uü aá"},
            // Greek tonos and dialytika; Latin macrons (owner, 28 Nov 2026).
            {"el","αά εέ ηή ιίϊΐ οό υύϋΰ ωώ"}, {"la","aā eē iī oō uū yȳ"}, {"ar","اأإآٱ ىئ وؤ هة"}, {"sv","aåä oö eé"}, {"nb","aæå oøó eéèê"}, {"da","aæå oøó eé"}, {"is","aáæ dð eé ií oóö uú yý tþ"}, {"ca","aàá eèé iíï oòó uúü cç l·"}, {"nah","aā eē iī oō"}, {"yua","aáà eéè iíì oóò uúù"}, {"quc","aä eë iï oö uü"}, {"uk","гґ"}, {"qu","nñ"}, {"gn","aã eẽ iĩ oõ uũ yỹ nñ gg̃"}, {"ur","اآ تٹث دڈذ رڑ زذژظض حخ عغ سصث طظ ہۂۃ یئ وؤ"}
        };
        for(String[] entry:table) if(enabled.contains(entry[0])) {
            for(String group:entry[1].split(" ")) if(group.startsWith(letter)) {
                List<String> letters=letters(group);for(int i=1;i<letters.size();i++) if(out.indexOf(letters.get(i))<0) out.append(letters.get(i));
            }
        }
        return out.toString();
    }
    /** A letter with the marks that follow it, one per entry: Guaraní g̃ is g + U+0303 and is offered as one choice. */
    static List<String> letters(String text){
        List<String> out=new java.util.ArrayList<>();
        for(int i=0;i<text.length();){int end=i+Character.charCount(text.codePointAt(i));while(end<text.length()&&Character.getType(text.codePointAt(end))==Character.NON_SPACING_MARK)end+=Character.charCount(text.codePointAt(end));out.add(text.substring(i,end));i=end;}
        return out;
    }
}
