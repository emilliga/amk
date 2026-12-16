package com.emili.adaptivekeyboard;

/** One layout definition shared by the live keys and the appearance preview. */
final class KeyboardLayout {
    /** The layouts offered in Customize keyboard. Owner, 16 Dec 2026: "just have qwerty, qwertz and azerty no need to keep
     *  the nordic keyboards here, they should be automatically selected when the user selects those languages". */
    static final String[] NAMES={"QWERTY","QWERTZ","AZERTY"};
    /** Swedish, Norwegian, Danish and Icelandic, in the order one is chosen when several are on. */
    static final String[][] NORDIC={{"sv","Swedish"},{"nb","Norwegian"},{"da","Danish"},{"is","Icelandic"}};
    /** The layout the keyboard draws: a Nordic language that is on brings its own; otherwise the chosen one (QWERTY if unknown). */
    static String effective(String chosen,java.util.Collection<String> languages){
        if(languages!=null)for(String[] nordic:NORDIC)if(languages.contains(nordic[0]))return nordic[1];
        return java.util.Arrays.asList(NAMES).contains(chosen)?chosen:"QWERTY";
    }
    /** P6 item 13: Russian ЙЦУКЕН. ё is on long-press е, ъ on long-press ь. */
    static final String[] CYRILLIC={"йцукенгшщзх","фывапролджэ","ячсмитьбю"};
    /** The key that switches between the Latin layout and Cyrillic, shown when Russian and a Latin-script language are both on. */
    static final String SCRIPT="script";
    /** Greek: the standard layout, final ς on the top row and added automatically at a word's end. */
    static final String[] GREEK={"ςερτυθιοπ","ασδφγηξκλ","ζχψωβνμ"};
    /** Arabic (owner, 13 Dec 2026): the standard Arabic phone layout; hamza forms on long press of ا, ى and و. */
    static final String ARABIC_ALPHABET="arabic";
    static final String[] ARABIC={"ضصثقفغعهخحج","شسيبلاتنمكط","ذءؤرىةوزظد"};
    /** Urdu (owner, 15 Dec 2026): phonetic rows (q ق, w و, e ع …) with ں and ھ on their own keys; ٹ ڈ ڑ خ غ ص ض ظ ذ ث ژ آ on long press. */
    static final String URDU_ALPHABET="urdu";
    /** Korean (owner, 15 Dec 2026): 2-beolsik jamo composed into syllables as they are typed (HangulInput); Shift gives ㄲ ㄸ ㅃ ㅆ ㅉ ㅒ ㅖ. */
    static final String HANGUL_ALPHABET="hangul";
    /** Bengali (owner, 15 Dec 2026): InScript in Bengali script, Shift the second set of letters (Bengali). */
    static final String BENGALI_ALPHABET="bengali";
    static boolean bengali(String alphabet){return BENGALI_ALPHABET.equals(alphabet);}
    static boolean hangul(String alphabet){return HANGUL_ALPHABET.equals(alphabet);}
    static final String[] URDU={"قوعرتےءیہپ","اسدفگحجکل","زشچطبنمںھ"};
    static final String LATIN_ALPHABET="latin",CYRILLIC_ALPHABET="cyrillic",GREEK_ALPHABET="greek";
    /** Ukrainian (owner, 15 Dec 2026): the standard ЙЦУКЕН rows with і ї є, ґ on long press of г, and the apostrophe key (м'ясо). */
    static final String UKRAINIAN_ALPHABET="ukrainian";
    static final String[] UKRAINIAN={"йцукенгшщзхї","фівапролджє","ячсмитьбю'"};
    /** P6 item 24: pinyin composes Chinese on the Latin letters; zhuyin (Traditional) on the Taiwanese layout. */
    static final String PINYIN_ALPHABET="pinyin",ZHUYIN_ALPHABET="zhuyin";
    static boolean chinese(String alphabet){return PINYIN_ALPHABET.equals(alphabet)||ZHUYIN_ALPHABET.equals(alphabet);}
    /** Hindi and Sanskrit (owner, 1 Dec 2026): InScript Devanagari letters (Devanagari); romanized input stays on the Latin letters. */
    static final String DEVANAGARI_ALPHABET="devanagari";
    static boolean devanagari(String alphabet){return DEVANAGARI_ALPHABET.equals(alphabet);}
    /** Alphabets whose Shift is a second set of letters, not capitals: never turned on at a sentence start (Pixel, 16 Dec 2026: Korean and Bengali opened on their Shift layer). Mirrors KeyboardAppearance.secondLayerShift. */
    static boolean secondLayerShift(String alphabet){return devanagari(alphabet)||THAI_ALPHABET.equals(alphabet)||HANGUL_ALPHABET.equals(alphabet)||BENGALI_ALPHABET.equals(alphabet);}
    /** Japanese (owner, rc43): the 12-key flick kana pad and QWERTY romaji, both composing kana (JapaneseInput). */
    static final String KANA_ALPHABET="kana",ROMAJI_ALPHABET="romaji";
    static boolean japanese(String alphabet){return KANA_ALPHABET.equals(alphabet)||ROMAJI_ALPHABET.equals(alphabet);}
    /** Alphabets that compose in a buffer and convert from the strip: pinyin, zhuyin, kana and romaji. */
    static boolean composing(String alphabet){return chinese(alphabet)||japanese(alphabet);}
    /** Owner, 13 Dec 2026 ("Telex"): Vietnamese typed on the Latin keys, composed by Telex (tooi + s → tối). */
    static final String TELEX_ALPHABET="telex";
    /** Thai (owner, 12 Dec 2026): Kedmanee in four rows, Shift the second layer (ThaiText). */
    static final String THAI_ALPHABET="thai";
    static boolean thai(String alphabet){return THAI_ALPHABET.equals(alphabet);}
    static boolean telex(String alphabet){return TELEX_ALPHABET.equals(alphabet);}
    /** The alphabets the enabled languages need, in switch order; the script key cycles through them. */
    static java.util.List<String> alphabets(java.util.Collection<String> enabled){
        java.util.List<String> out=new java.util.ArrayList<>();boolean latin=false,indic=false;
        boolean japanese=false;
        for(String code:enabled)if(Devanagari.indic(code))indic=true;else if(JapaneseInput.japanese(code))japanese=true;else if(!code.equals("ru")&&!code.equals("uk")&&!code.equals("el")&&!code.equals("ar")&&!code.equals("ur")&&!code.equals("ko")&&!code.equals("bn")&&!code.equals("th")&&!code.startsWith("zh-"))latin=true;
        if(latin)out.add(LATIN_ALPHABET);
        if(enabled.contains("vi"))out.add(TELEX_ALPHABET);
        if(indic)out.add(DEVANAGARI_ALPHABET);
        if(enabled.contains("ru"))out.add(CYRILLIC_ALPHABET);
        if(enabled.contains("uk"))out.add(UKRAINIAN_ALPHABET);
        if(enabled.contains("el"))out.add(GREEK_ALPHABET);
        if(enabled.contains("ar"))out.add(ARABIC_ALPHABET);
        if(enabled.contains("ur"))out.add(URDU_ALPHABET);
        if(enabled.contains("ko"))out.add(HANGUL_ALPHABET);
        if(enabled.contains("bn"))out.add(BENGALI_ALPHABET);
        if(enabled.contains("th"))out.add(THAI_ALPHABET);
        if(enabled.contains("zh-Hans")||enabled.contains("zh-Hant"))out.add(PINYIN_ALPHABET);
        if(enabled.contains("zh-Hant"))out.add(ZHUYIN_ALPHABET);
        if(japanese){out.add(KANA_ALPHABET);out.add(ROMAJI_ALPHABET);}
        // Romanized Hindi (and IAST/ITRANS Sanskrit) through the packs' readings, after the Devanagari letters.
        if((indic||enabled.contains("bn")||enabled.contains("ar")||enabled.contains("ur")||enabled.contains("th"))&&!latin)out.add(LATIN_ALPHABET);
        if(out.isEmpty())out.add(LATIN_ALPHABET);
        return out;
    }
    static String[] letters(String layout,String alphabet){
        return CYRILLIC_ALPHABET.equals(alphabet)?CYRILLIC:UKRAINIAN_ALPHABET.equals(alphabet)?UKRAINIAN:GREEK_ALPHABET.equals(alphabet)?GREEK:ARABIC_ALPHABET.equals(alphabet)?ARABIC:URDU_ALPHABET.equals(alphabet)?URDU:HANGUL_ALPHABET.equals(alphabet)?HangulInput.ROWS:BENGALI_ALPHABET.equals(alphabet)?Bengali.ROWS:THAI_ALPHABET.equals(alphabet)?ThaiText.ROWS:DEVANAGARI_ALPHABET.equals(alphabet)?Devanagari.ROWS:rows(layout);
    }
    /** Script key label: the alphabet the key switches to next. */
    static String alphabetLabel(String alphabet){return BENGALI_ALPHABET.equals(alphabet)?"অআ":HANGUL_ALPHABET.equals(alphabet)?"한글":URDU_ALPHABET.equals(alphabet)?"اردو":CYRILLIC_ALPHABET.equals(alphabet)?"АБ":UKRAINIAN_ALPHABET.equals(alphabet)?"ЇЄ":GREEK_ALPHABET.equals(alphabet)?"ΑΒ":PINYIN_ALPHABET.equals(alphabet)?"拼":ZHUYIN_ALPHABET.equals(alphabet)?"注":DEVANAGARI_ALPHABET.equals(alphabet)?"अआ":KANA_ALPHABET.equals(alphabet)?"あ":ROMAJI_ALPHABET.equals(alphabet)?"aあ":TELEX_ALPHABET.equals(alphabet)?"Việt":ARABIC_ALPHABET.equals(alphabet)?"أب":THAI_ALPHABET.equals(alphabet)?"กข":"AB";}
    static String alphabetName(String alphabet){return BENGALI_ALPHABET.equals(alphabet)?"Bengali letters":HANGUL_ALPHABET.equals(alphabet)?"Korean letters":URDU_ALPHABET.equals(alphabet)?"Urdu letters":CYRILLIC_ALPHABET.equals(alphabet)?"Cyrillic letters":UKRAINIAN_ALPHABET.equals(alphabet)?"Ukrainian letters":GREEK_ALPHABET.equals(alphabet)?"Greek letters":PINYIN_ALPHABET.equals(alphabet)?"Pinyin":ZHUYIN_ALPHABET.equals(alphabet)?"Zhuyin":DEVANAGARI_ALPHABET.equals(alphabet)?"Devanagari letters":KANA_ALPHABET.equals(alphabet)?"Japanese kana":ROMAJI_ALPHABET.equals(alphabet)?"Japanese romaji":TELEX_ALPHABET.equals(alphabet)?"Vietnamese Telex":ARABIC_ALPHABET.equals(alphabet)?"Arabic letters":THAI_ALPHABET.equals(alphabet)?"Thai letters":"Latin letters";}
    /** The pack whose readings a Chinese alphabet looks up: zhuyin is Traditional; pinyin prefers Simplified. */
    static String chineseCode(String alphabet,java.util.Collection<String> enabled){
        if(japanese(alphabet))return JapaneseInput.packCode(enabled);
        if(ZHUYIN_ALPHABET.equals(alphabet))return enabled.contains("zh-Hant")?"zh-Hant":"zh-Hans";
        return enabled.contains("zh-Hans")?"zh-Hans":"zh-Hant";
    }
    /** Letter rows then the bottom row; zhuyin has four letter rows and no shift. */
    static String[][] keyRowsFor(String layout,String alphabet,boolean scriptKey){
        if(KANA_ALPHABET.equals(alphabet)){
            // The 12-key flick pad: four rows of kana keys and no shift.
            String[][] k=JapaneseInput.FLICK_ROWS;
            return new String[][]{k[0].clone(),k[1].clone(),k[2].clone(),k[3].clone(),bottomRow(false,scriptKey)};
        }
        if(ZHUYIN_ALPHABET.equals(alphabet)){
            String[] z=ChineseInput.ZHUYIN_ROWS;java.util.List<String> last=new java.util.ArrayList<>(java.util.Arrays.asList(z[3].split("")));last.add("⌫");
            return new String[][]{z[0].split(""),z[1].split(""),z[2].split(""),last.toArray(new String[0]),bottomRow(false,scriptKey)};
        }
        String[] letters=letters(layout,alphabet);java.util.List<String> last=new java.util.ArrayList<>();last.add("⇧");last.addAll(java.util.Arrays.asList(letters[letters.length-1].split("")));last.add("⌫");
        // Thai has four letter rows; Shift and delete frame the last one.
        if(letters.length==4)return new String[][]{letters[0].split(""),letters[1].split(""),letters[2].split(""),last.toArray(new String[0]),bottomRow(false,scriptKey)};
        return new String[][]{letters[0].split(""),letters[1].split(""),last.toArray(new String[0]),bottomRow(false,scriptKey)};
    }
    /** σ ending a Greek word becomes ς when a space or punctuation follows. */
    static boolean finalSigma(String before){
        if(before==null||before.length()<2||!before.endsWith("σ"))return false;
        int previous=before.codePointBefore(before.length()-1);
        return Character.isLetter(previous)&&Character.UnicodeScript.of(previous)==Character.UnicodeScript.GREEK;
    }
    /** Greek in caps lock is written without tonos (ΆΝΘΡΩΠΟΣ → ΑΝΘΡΩΠΟΣ); dialytika stays (ΐ → Ϊ). */
    static String greekCapsLock(String text){
        if(text==null)return null;
        String from="ΆΈΉΊΌΎΏάέήίόύώΐΰ",to="ΑΕΗΙΟΥΩΑΕΗΙΟΥΩΪΫ";StringBuilder out=new StringBuilder();
        for(char c:text.toCharArray()){int i=from.indexOf(c);out.append(i<0?c:to.charAt(i));}
        return out.toString();
    }
    static String[][] keyRows(String layout){return keyRows(layout,false,false);}
    static String[][] keyRows(String layout,boolean cyrillic,boolean scriptKey){
        if(!cyrillic)return keyRowsFor(layout,LATIN_ALPHABET,scriptKey);
        String[] letters=CYRILLIC;java.util.List<String> last=new java.util.ArrayList<>();last.add("⇧");last.addAll(java.util.Arrays.asList(letters[2].split("")));last.add("⌫");
        return new String[][]{letters[0].split(""),letters[1].split(""),last.toArray(new String[0]),bottomRow(false,scriptKey)};
    }
    /** Script key label: the alphabet it switches to. */
    static String scriptLabel(boolean cyrillic){return cyrillic?"AB":"АБ";}
    /** Cyrillic needs a script switch only when a Latin-script language is also on; Russian alone is always Cyrillic. */
    static boolean scriptKey(java.util.Collection<String> enabled){return alphabets(enabled).size()>1;}
    /** Dutch: "IJ" is one letter, so j typed right after a word-initial capital I is capital too ("IJsland"). */
    static boolean dutchCapitalJ(String before,java.util.Collection<String> enabled){
        if(before==null||!enabled.contains("nl")||!before.endsWith("I"))return false;
        int i=before.length()-1;
        return i==0||!Character.isLetter(before.codePointBefore(i));
    }
    static boolean cyrillicOnly(java.util.Collection<String> enabled){java.util.List<String> a=alphabets(enabled);return a.size()==1&&a.get(0).equals(CYRILLIC_ALPHABET);}
    static final String[][] SYMBOL_ROWS={{"1","2","3","4","5","6","7","8","9","0"},{"@","#","€","%","&","*","(",")","'","\""},{"+","-","_","=","/",":",";","!","?","⌫"}};
    /** P6 item 4: the number pad key ▦ appears only on the numbers/symbols layer, right after ABC. */
    static String[] bottomRow(boolean symbols){return bottomRow(symbols,false);}
    /** The Devanagari and Bengali letters end sentences with the danda: it takes the full stop's place (hold for ॥ and .). */
    static String[] bottomRowFor(String alphabet,boolean symbols,boolean scriptKey){
        String[] row=bottomRow(symbols,scriptKey);
        if(!symbols&&(devanagari(alphabet)||bengali(alphabet)))for(int i=0;i<row.length;i++)if(row[i].equals("."))row[i]=Devanagari.DANDA;
        return row;
    }
    static String[] bottomRow(boolean symbols,boolean scriptKey){
        if(symbols)return new String[]{"ABC","▦","☺",",","space",".","↵"};
        return scriptKey?new String[]{"123",SCRIPT,"☺",",","space",".","↵"}:new String[]{"123","☺",",","space",".","↵"};
    }
    /** Yucatec Maya, K'iche' (owner, 13 Dec 2026), Quechua (p'acha) and Guaraní (the puso: ka'u) write the glottal stop with an apostrophe (k'aat, tz'i'): with either on,
     *  the Latin letters get an apostrophe key before delete. */
    static boolean apostropheKey(java.util.Collection<String> enabled){return enabled.contains("yua")||enabled.contains("quc")||enabled.contains("qu")||enabled.contains("gn");}
    static String[][] withApostrophe(String[][] rows){
        String[][] out=rows.clone();int last=rows.length-2;java.util.List<String> row=new java.util.ArrayList<>(java.util.Arrays.asList(rows[last]));
        int delete=row.indexOf("⌫");row.add(delete<0?row.size():delete,"'");out[last]=row.toArray(new String[0]);return out;
    }
    /**
     * Owner, 16 Dec 2026 (a user's screenshot: shift and delete squeezed on the Russian letters): on the row framed by
     * ⇧ and ⌫, a letter is one column of the widest letter row (the pitch, at least 10) and ⇧ and ⌫ share the rest,
     * never less than 1.35 letters each. Mirrors KeyboardAppearance.sideKeyWeight on iOS.
     */
    static final float MIN_SIDE_KEY=1.35f;
    static float sideKeyWeight(int letters,int pitch){return Math.max(MIN_SIDE_KEY,(pitch-letters)/2f);}
    /** Columns of the widest letter row without ⇧ (the bottom row excluded), at least 10. */
    static int pitch(String[][] letterRows){int out=10;for(String[] row:letterRows){boolean framed=false;for(String key:row)if(key.equals("⇧"))framed=true;if(!framed)out=Math.max(out,row.length);}return out;}
    /** A key's weight in its row: ⇧ and ⌫ of the shift row follow sideKeyWeight. */
    static float weight(String value,String[] row,int pitch){
        if((value.equals("⇧")||value.equals("⌫"))&&row.length>2&&row[0].equals("⇧"))return sideKeyWeight(row.length-2,pitch);
        return weight(value,row);
    }
    static float weight(String value){return value.equals("space")?5.2f:value.equals("123")||value.equals("ABC")?1.5f:value.equals("⌫")||value.equals("↵")?1.35f:1;}
    /** The space bar gives up the number pad or script key's width, so every bottom row keeps the same total. */
    static float weight(String value,String[] row){
        if(!value.equals("space"))return weight(value);
        for(String key:row)if(key.equals("▦")||key.equals(SCRIPT))return weight("space")-weight(key);
        return weight("space");
    }
    static String[] rows(String name){
        if("QWERTZ".equals(name))return new String[]{"qwertzuiop","asdfghjkl","yxcvbnm"};
        if("AZERTY".equals(name))return new String[]{"azertyuiop","qsdfghjklm","wxcvbn"};
        // Owner, 13 Dec 2026: the Nordic phone layouts keep their letters on the keys.
        if("Swedish".equals(name))return new String[]{"qwertyuiopå","asdfghjklöä","zxcvbnm"};
        if("Norwegian".equals(name))return new String[]{"qwertyuiopå","asdfghjkløæ","zxcvbnm"};
        if("Danish".equals(name))return new String[]{"qwertyuiopå","asdfghjklæø","zxcvbnm"};
        if("Icelandic".equals(name))return new String[]{"qwertyuiopð","asdfghjklæö","zxcvbnmþ"};
        return new String[]{"qwertyuiop","asdfghjkl","zxcvbnm"};
    }
}
