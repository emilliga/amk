package com.emili.adaptivekeyboard;

import java.text.Normalizer;
import java.util.*;

/**
 * Pinyin and zhuyin (Bopomofo) composition for Chinese (owner, 30 Nov 2026). Pure: no Android types
 * and no database, so tests/ChineseInputTest.java checks it; the keyboard passes readings in through
 * {@link Readings} (the zh packs' CC-CEDICT readings). Everything runs on the device.
 *
 * Typed letters (or zhuyin symbols) stay in a composing buffer. The buffer is split into syllables;
 * candidates are whole-sentence assemblies, words covering every syllable, then words covering the
 * first syllables, so picking one consumes only those letters and leaves the rest composing.
 */
final class ChineseInput {
    /**
     * Owner, 11 Dec 2026: Chinese words show their pinyin next to them ("中文 / zhōng wén"). A word the pack has no reading for
     * (a machine translation, a compound) gets one built from its characters' own readings; if any character has none, or
     * the word is not all Hanzi, nothing is shown rather than a partial reading. Mirrors ChineseInput.composedReading (iOS).
     */
    static String composedReading(String word,java.util.function.Function<String,String> single){
        if(word==null||word.isEmpty()||word.codePointCount(0,word.length())>8)return "";
        StringBuilder out=new StringBuilder();
        for(int i=0;i<word.length();){
            int cp=word.codePointAt(i);String ch=new String(Character.toChars(cp));i+=Character.charCount(cp);
            if(!HanText.hasHan(ch))return "";
            String reading=single.apply(ch);if(reading==null||reading.trim().isEmpty())return "";
            if(out.length()>0)out.append(' ');out.append(reading.trim());
        }
        return out.toString();
    }
    /** A reading row: the word, its tone-marked pinyin ("nǐ hǎo") and a rank (lower is more common). */
    static final class Entry {
        final String word,reading;final int rank;
        Entry(String word,String reading,int rank){this.word=word;this.reading=reading;this.rank=rank;}
    }
    /** Looks up words by toneless pinyin key ("nihao"): exactly, or as a key prefix for the syllable being typed. */
    interface Readings{List<Entry> lookup(String key,boolean prefix,int limit);}

    /** A strip candidate: the characters, their reading, and how many buffer characters picking it consumes. */
    static final class Candidate {
        final String text,reading;final int consumed;final boolean sentence;
        Candidate(String text,String reading,int consumed,boolean sentence){this.text=text;this.reading=reading;this.consumed=consumed;this.sentence=sentence;}
        @Override public String toString(){return text+"/"+consumed;}
    }

    // ---------------------------------------------------------------- syllables

    /** Every toneless Mandarin syllable, ü typed as v (lv, nve). */
    static final Set<String> SYLLABLES=new HashSet<>(Arrays.asList((
        "a o e ai ei ao ou an en ang eng er yi ya yo ye yao you yan yin yang ying yong wu wa wo wai wei wan wen wang weng yu yue yuan yun "+
        "ba bo bai bei bao ban ben bang beng bi bie biao bian bin bing bu pa po pai pei pao pou pan pen pang peng pi pie piao pian pin ping pu "+
        "ma mo me mai mei mao mou man men mang meng mi mie miao miu mian min ming mu fa fo fei fou fan fen fang feng fu "+
        "da de dai dei dao dou dan den dang deng dong di dia die diao diu dian ding du duo dui duan dun "+
        "ta te tai tao tou tan tang teng tong ti tie tiao tian ting tu tuo tui tuan tun "+
        "na ne nai nei nao nou nan nen nang neng nong ni nie niao niu nian nin niang ning nu nuo nuan nv nve "+
        "la lo le lai lei lao lou lan lang leng long li lia lie liao liu lian lin liang ling lu luo luan lun lv lve "+
        "ga ge gai gei gao gou gan gen gang geng gong gu gua guo guai gui guan gun guang "+
        "ka ke kai kei kao kou kan ken kang keng kong ku kua kuo kuai kui kuan kun kuang "+
        "ha he hai hei hao hou han hen hang heng hong hu hua huo huai hui huan hun huang "+
        "ji jia jie jiao jiu jian jin jiang jing jiong ju jue juan jun qi qia qie qiao qiu qian qin qiang qing qiong qu que quan qun "+
        "xi xia xie xiao xiu xian xin xiang xing xiong xu xue xuan xun "+
        "zha zhe zhi zhai zhei zhao zhou zhan zhen zhang zheng zhong zhu zhua zhuo zhuai zhui zhuan zhun zhuang "+
        "cha che chi chai chao chou chan chen chang cheng chong chu chua chuo chuai chui chuan chun chuang "+
        "sha she shi shai shei shao shou shan shen shang sheng shu shua shuo shuai shui shuan shun shuang "+
        "re ri rao rou ran ren rang reng rong ru rua ruo rui ruan run "+
        "za ze zi zai zei zao zou zan zen zang zeng zong zu zuo zui zuan zun "+
        "ca ce ci cai cao cou can cen cang ceng cong cu cuo cui cuan cun "+
        "sa se si sai sao sou san sen sang seng song su suo sui suan sun").split(" ")));
    private static final Set<String> PREFIXES=new HashSet<>();
    static{for(String s:SYLLABLES)for(int i=1;i<=s.length();i++)PREFIXES.add(s.substring(0,i));}
    static boolean syllable(String s){return SYLLABLES.contains(s);}
    static boolean syllablePrefix(String s){return PREFIXES.contains(s);}

    /** One way to read the buffer: syllables, and whether the last one is still being typed. */
    static final class Parse {
        final List<String> syllables;final List<Integer> ends;final boolean partial;
        Parse(List<String> syllables,List<Integer> ends,boolean partial){this.syllables=syllables;this.ends=ends;this.partial=partial;}
        @Override public String toString(){return String.join("'",syllables)+(partial?"…":"");}
    }

    /**
     * Readings of pinyin letters, longest syllables first ("xian" before "xi'an"); an apostrophe forces
     * a boundary. The last syllable may be incomplete ("nih" = ni + h…). At most {@code limit} parses.
     */
    static List<Parse> segment(String input,int limit){
        List<Parse> out=new ArrayList<>();String text=input==null?"":input.toLowerCase(Locale.ROOT);
        if(text.isEmpty()||!text.matches("[a-z']+"))return out;
        walk(text,0,new ArrayList<>(),new ArrayList<>(),out,limit);
        // Complete readings first, then fewer syllables.
        out.sort((a,b)->a.partial!=b.partial?(a.partial?1:-1):Integer.compare(a.syllables.size(),b.syllables.size()));
        return out;
    }
    private static void walk(String text,int at,List<String> syllables,List<Integer> ends,List<Parse> out,int limit){
        if(out.size()>=limit)return;
        while(at<text.length()&&text.charAt(at)=='\'')at++;
        if(at>=text.length()){if(!syllables.isEmpty())out.add(new Parse(new ArrayList<>(syllables),new ArrayList<>(ends),false));return;}
        int stop=text.indexOf('\'',at);if(stop<0)stop=text.length();
        for(int end=Math.min(stop,at+6);end>at;end--){
            String piece=text.substring(at,end);
            if(syllable(piece)){syllables.add(piece);ends.add(end);walk(text,end,syllables,ends,out,limit);syllables.remove(syllables.size()-1);ends.remove(ends.size()-1);}
            else if(end==stop&&stop==text.length()&&syllablePrefix(piece)){
                List<String> s=new ArrayList<>(syllables);s.add(piece);List<Integer> e=new ArrayList<>(ends);e.add(end);
                out.add(new Parse(s,e,true));
            }
            if(out.size()>=limit)return;
        }
    }

    /**
     * The reading has exactly these syllables (the packs key on joined pinyin, so "xian" alone would also
     * match 西安 xī ān). The last syllable may be a prefix while it is still being typed.
     */
    static boolean fits(String reading,List<String> syllables,int from,int to,boolean lastPartial){
        String[] parts=reading==null?new String[0]:reading.trim().split("\\s+");
        if(parts.length!=to-from)return lastPartial&&parts.length>to-from&&prefixFits(parts,syllables,from,to);
        for(int i=0;i<parts.length;i++){
            String typed=syllables.get(from+i).replace('v','u'),read=toneless(parts[i]).replace('v','u');
            boolean last=i==parts.length-1&&lastPartial;
            if(last?!read.startsWith(typed):!read.equals(typed))return false;
        }
        return true;
    }
    // An unfinished last syllable may stand for several ("nih" → ni + hao…): the typed ones match, the rest follow.
    private static boolean prefixFits(String[] parts,List<String> syllables,int from,int to){
        for(int i=0;i<to-from;i++){
            String typed=syllables.get(from+i).replace('v','u'),read=toneless(parts[i]).replace('v','u');
            if(i==to-from-1?!read.startsWith(typed):!read.equals(typed))return false;
        }
        return true;
    }
    /** The search key the packs store: toneless pinyin without separators, ü folded to u. */
    static String key(List<String> syllables,int from,int to){
        StringBuilder out=new StringBuilder();for(int i=from;i<to;i++)out.append(syllables.get(i));
        return out.toString().replace('v','u');
    }

    // ---------------------------------------------------------------- candidates

    static final int MAX_WORD_SYLLABLES=8;

    /**
     * Strip candidates for a pinyin buffer: a whole-sentence assembly, words covering every syllable,
     * then words covering the first syllables (picking one leaves the rest composing). Most common first.
     */
    static List<Candidate> candidates(String buffer,Readings readings,int limit){return candidates(buffer,readings,limit,-1,ChinesePairs.NONE);}
    /**
     * The same, ranked for the character before the composition (previous, a code point, or -1): a word's pack rank is divided
     * by 1 + the sentences in which its first character follows previous, so after 我, "xiang" gives 想 (1,099) before 向 (45).
     */
    static List<Candidate> candidates(String buffer,Readings readings,int limit,int previous,ChinesePairs pairs){
        List<Candidate> out=new ArrayList<>();Set<String> seen=new HashSet<>();
        List<Parse> parses=segment(buffer,8);if(parses.isEmpty())return out;
        Parse main=parses.get(0);
        // 1. One candidate for the whole buffer, assembled from the most common words.
        Candidate sentence=sentence(main,buffer,readings,previous,pairs);
        if(sentence!=null&&seen.add(sentence.text+"|"+sentence.consumed))out.add(sentence);
        // 2. and 3. Words covering the longest runs of first syllables, across the readings of the buffer.
        int longest=0;for(Parse p:parses)longest=Math.max(longest,p.syllables.size());
        List<Ranked> words=new ArrayList<>();
        for(Parse parse:parses){
            int n=parse.syllables.size();
            for(int k=Math.min(n,MAX_WORD_SYLLABLES);k>=1;k--){
                boolean last=k==n&&parse.partial;
                for(Entry e:readings.lookup(key(parse.syllables,0,k),last,limit))if(fits(e.reading,parse.syllables,0,k,last))
                    words.add(new Ranked(new Candidate(e.word,e.reading,parse.ends.get(k-1),false),weight(e.rank,pairs.count(previous,e.word)),last));
            }
        }
        // Longer coverage first; exact syllables before completions of an unfinished one; then the more common word.
        words.sort((a,b)->a.candidate.consumed!=b.candidate.consumed?Integer.compare(b.candidate.consumed,a.candidate.consumed):a.completion!=b.completion?(a.completion?1:-1):Double.compare(a.rank,b.rank));
        // The strip shows the best full matches, then the best few partial picks (西 for xi'an), then the rest.
        List<Candidate> ordered=new ArrayList<>(),rest=new ArrayList<>();Map<Integer,Integer> taken=new HashMap<>();
        int top=words.isEmpty()?0:words.get(0).candidate.consumed;
        for(Ranked r:words){
            int count=taken.getOrDefault(r.candidate.consumed,0),quota=r.candidate.consumed==top?8:3;
            if(count<quota){ordered.add(r.candidate);taken.put(r.candidate.consumed,count+1);}else rest.add(r.candidate);
        }
        ordered.addAll(rest);
        for(Candidate c:ordered){if(out.size()>=limit)break;if(seen.add(c.text+"|"+c.consumed))out.add(c);}
        return out;
    }
    private static final class Ranked{final Candidate candidate;final double rank;final boolean completion;Ranked(Candidate c,double r,boolean completion){candidate=c;rank=r;this.completion=completion;}}
    /** What is left in the buffer after a pick, without the boundary apostrophe. */
    static String remainder(String buffer,Candidate picked){
        String rest=buffer.substring(Math.min(buffer.length(),picked.consumed));
        while(rest.startsWith("'"))rest=rest.substring(1);
        return rest;
    }

    /**
     * The most likely characters for the whole buffer: fewest words, then the most common ones
     * (a short dynamic program over the syllables). Null when one word already covers it all.
     */
    /** A pack rank weighed by context: count is how many sentences have the word's first character after the previous one. */
    static double weight(int rank,int count){return rank/(1.0+count);}
    /** How many spellings of one syllable span the sentence weighs against each other by context. */
    static final int SENTENCE_CHOICES=8;
    static Candidate sentence(Parse parse,String buffer,Readings readings){return sentence(parse,buffer,readings,-1,ChinesePairs.NONE);}
    static Candidate sentence(Parse parse,String buffer,Readings readings,int previous,ChinesePairs pairs){
        int n=parse.syllables.size();if(n<2)return null;
        double[] cost=new double[n+1];String[] text=new String[n+1],reading=new String[n+1];int[] tail=new int[n+1];
        Arrays.fill(cost,Double.MAX_VALUE);cost[0]=0;text[0]="";reading[0]="";tail[0]=previous;
        Map<String,List<Entry>> best=new HashMap<>();
        for(int i=0;i<n;i++){
            if(cost[i]==Double.MAX_VALUE)continue;
            for(int j=Math.min(n,i+MAX_WORD_SYLLABLES);j>i;j--){
                boolean last=j==n&&parse.partial;String k=key(parse.syllables,i,j)+(last?"…":"");
                List<Entry> found=best.get(k);
                if(found==null){
                    found=new ArrayList<>();
                    for(Entry f:readings.lookup(key(parse.syllables,i,j),last,64))if(fits(f.reading,parse.syllables,i,j,last)&&found.size()<SENTENCE_CHOICES)found.add(f);
                    best.put(k,found);
                }
                // Each word costs 1, plus up to 1 for rarity: fewer, more common words win. The few most common
                // spellings of the span compete, weighed by the character before them (the previous word's last,
                // or the text before the buffer): after 我, xiang is 想 rather than 向.
                for(Entry e:found){
                    double c=cost[i]+1+Math.min(1,weight(e.rank,pairs.count(tail[i],e.word))/200000.0);
                    if(c<cost[j]){cost[j]=c;tail[j]=e.word.codePointBefore(e.word.length());text[j]=text[i]+e.word;reading[j]=reading[i].isEmpty()?e.reading:reading[i]+" "+e.reading;}
                    if(pairs.size()==0)break;
                }
            }
        }
        if(cost[n]==Double.MAX_VALUE)return null;
        // The best single word for the whole buffer already says it: no separate sentence candidate.
        for(Entry e:readings.lookup(key(parse.syllables,0,n),parse.partial,64))if(fits(e.reading,parse.syllables,0,n,parse.partial))return e.word.equals(text[n])?null:new Candidate(text[n],reading[n],buffer.length(),true);
        return new Candidate(text[n],reading[n],buffer.length(),true);
    }

    // ---------------------------------------------------------------- tones and labels

    private static final String[] TONED={"āáǎà","ēéěè","īíǐì","ōóǒò","ūúǔù","ǖǘǚǜ"};
    private static final String PLAIN="aeiouü";
    /** Tone 1-4 of a tone-marked syllable, 5 for the neutral tone. */
    static int tone(String syllable){
        for(char c:syllable.toCharArray())for(int v=0;v<TONED.length;v++){int t=TONED[v].indexOf(c);if(t>=0)return t+1;}
        return 5;
    }
    /** "nǚ" → "nv", "Zhōng" → "zhong". */
    static String toneless(String syllable){
        StringBuilder out=new StringBuilder();
        for(char c:syllable.toLowerCase(Locale.ROOT).toCharArray()){
            char plain=c;for(int v=0;v<TONED.length;v++)if(TONED[v].indexOf(c)>=0)plain=PLAIN.charAt(v);
            out.append(plain=='ü'?'v':plain);
        }
        return out.toString();
    }

    // ---------------------------------------------------------------- zhuyin

    private static final String[][] INITIALS={{"zh","ㄓ"},{"ch","ㄔ"},{"sh","ㄕ"},{"b","ㄅ"},{"p","ㄆ"},{"m","ㄇ"},{"f","ㄈ"},{"d","ㄉ"},{"t","ㄊ"},{"n","ㄋ"},{"l","ㄌ"},
        {"g","ㄍ"},{"k","ㄎ"},{"h","ㄏ"},{"j","ㄐ"},{"q","ㄑ"},{"x","ㄒ"},{"r","ㄖ"},{"z","ㄗ"},{"c","ㄘ"},{"s","ㄙ"}};
    private static final Map<String,String> FINALS=new HashMap<>();
    static{
        String[] f=("a ㄚ,o ㄛ,e ㄜ,ê ㄝ,ai ㄞ,ei ㄟ,ao ㄠ,ou ㄡ,an ㄢ,en ㄣ,ang ㄤ,eng ㄥ,er ㄦ,ong ㄨㄥ,i ㄧ,ia ㄧㄚ,io ㄧㄛ,ie ㄧㄝ,iao ㄧㄠ,iou ㄧㄡ,ian ㄧㄢ,in ㄧㄣ,iang ㄧㄤ,ing ㄧㄥ,iong ㄩㄥ,"+
            "u ㄨ,ua ㄨㄚ,uo ㄨㄛ,uai ㄨㄞ,uei ㄨㄟ,uan ㄨㄢ,uen ㄨㄣ,uang ㄨㄤ,ueng ㄨㄥ,v ㄩ,ve ㄩㄝ,van ㄩㄢ,vn ㄩㄣ").split(",");
        for(String pair:f){String[] p=pair.split(" ");FINALS.put(p[0],p[1]);}
    }
    /** Toneless pinyin syllable → zhuyin, deterministically (standard Taiwanese spelling). Null if not a syllable. */
    static String zhuyin(String pinyin){
        String s=pinyin==null?"":pinyin.toLowerCase(Locale.ROOT).replace('ü','v');
        if(!syllable(s))return null;
        switch(s){case "zhi":return "ㄓ";case "chi":return "ㄔ";case "shi":return "ㄕ";case "ri":return "ㄖ";case "zi":return "ㄗ";case "ci":return "ㄘ";case "si":return "ㄙ";default:}
        String initial="",rest=s;
        for(String[] i:INITIALS)if(s.startsWith(i[0])){initial=i[1];rest=s.substring(i[0].length());break;}
        if(initial.isEmpty()){
            // y and w spellings stand for i, u and ü.
            if(rest.startsWith("yu"))rest="v"+rest.substring(2);
            else if(rest.equals("yi")||rest.equals("yin")||rest.equals("ying"))rest=rest.substring(1);
            else if(rest.startsWith("y"))rest="i"+rest.substring(1);
            else if(rest.equals("wu"))rest="u";
            else if(rest.startsWith("w"))rest="u"+rest.substring(1);
            if(rest.equals("iu"))rest="iou";
        }else{
            if((initial.equals("ㄐ")||initial.equals("ㄑ")||initial.equals("ㄒ"))&&rest.startsWith("u"))rest="v"+rest.substring(1);
            if(rest.equals("iu"))rest="iou";else if(rest.equals("ui"))rest="uei";else if(rest.equals("un"))rest="uen";
        }
        String fin=FINALS.get(rest);
        return fin==null?null:initial+fin;
    }
    private static final Map<String,String> PINYIN_OF=new HashMap<>();
    static{for(String s:SYLLABLES){String z=zhuyin(s);if(z!=null&&!PINYIN_OF.containsKey(z))PINYIN_OF.put(z,s);}}
    /** Zhuyin syllable (no tone mark) → toneless pinyin, or null. */
    static String pinyin(String zhuyin){return PINYIN_OF.get(zhuyin);}
    static final String TONE_MARKS="ˊˇˋ˙";
    /** Tone number of a zhuyin tone key: ˊ 2, ˇ 3, ˋ 4, ˙ 5 (neutral); tone 1 has no mark. */
    static int zhuyinTone(char mark){int i=TONE_MARKS.indexOf(mark);return i<0?1:i+2;}
    /** Tone-marked pinyin reading ("nǐ hǎo") → zhuyin with tone marks ("ㄋㄧˇ ㄏㄠˇ"). */
    static String zhuyinReading(String reading){
        if(reading==null)return "";
        StringBuilder out=new StringBuilder();
        for(String part:reading.trim().split("\\s+")){
            String z=zhuyin(toneless(part));int t=tone(part);
            if(out.length()>0)out.append(' ');
            out.append(z==null?part:t==5?"˙"+z:t==1?z:z+TONE_MARKS.charAt(t-2));
        }
        return out.toString();
    }

    /** Standard Taiwanese (Dachen) zhuyin keyboard: four rows; tone keys ˊˇˋ˙ sit on the top row. */
    static final String[] ZHUYIN_ROWS={"ㄅㄉˇˋㄓˊ˙ㄚㄞㄢㄦ","ㄆㄊㄍㄐㄔㄗㄧㄛㄟㄣ","ㄇㄋㄎㄑㄕㄘㄨㄜㄠㄤ","ㄈㄌㄏㄒㄖㄙㄩㄝㄡㄥ"};
    private static final String INITIAL_KEYS="ㄅㄆㄇㄈㄉㄊㄋㄌㄍㄎㄏㄐㄑㄒㄓㄔㄕㄖㄗㄘㄙ",MEDIAL_KEYS="ㄧㄨㄩ";
    static boolean zhuyinKey(String key){return key!=null&&key.length()==1&&(String.join("",ZHUYIN_ROWS).contains(key));}

    /** Zhuyin buffer → pinyin letters and per-syllable tones (0 = not typed), with each syllable's end in the buffer. */
    static final class ZhuyinParse {
        final String pinyin;final List<Integer> tones,ends,pinyinEnds;
        ZhuyinParse(String pinyin,List<Integer> tones,List<Integer> ends,List<Integer> pinyinEnds){this.pinyin=pinyin;this.tones=tones;this.ends=ends;this.pinyinEnds=pinyinEnds;}
    }
    /**
     * Splits typed zhuyin into syllables: a tone key or a new initial ends a syllable. Each syllable is
     * spelled in pinyin with apostrophes between syllables, so the pinyin engine reads the same boundaries.
     */
    static ZhuyinParse zhuyinToPinyin(String buffer){
        StringBuilder pinyin=new StringBuilder(),current=new StringBuilder();
        List<Integer> tones=new ArrayList<>(),ends=new ArrayList<>(),pinyinEnds=new ArrayList<>();
        for(int i=0;i<buffer.length();i++){
            char c=buffer.charAt(i);
            if(TONE_MARKS.indexOf(c)>=0){finish(current,pinyin,tones,ends,pinyinEnds,zhuyinTone(c),i+1);continue;}
            // Initials never follow anything, so a symbol that cannot continue the syllable starts the next one.
            if(current.length()>0&&!mayFollow(current.toString(),c))finish(current,pinyin,tones,ends,pinyinEnds,0,i);
            current.append(c);
        }
        finish(current,pinyin,tones,ends,pinyinEnds,0,buffer.length());
        return new ZhuyinParse(pinyin.toString(),tones,ends,pinyinEnds);
    }
    private static void finish(StringBuilder current,StringBuilder pinyin,List<Integer> tones,List<Integer> ends,List<Integer> pinyinEnds,int tone,int end){
        if(current.length()==0)return;
        String p=pinyin(current.toString());if(p==null)p=prefixPinyin(current.toString());
        if(pinyin.length()>0)pinyin.append('\'');
        pinyin.append(p);pinyinEnds.add(pinyin.length());tones.add(tone);ends.add(end);current.setLength(0);
    }
    /**
     * Candidates for a zhuyin buffer: the pinyin engine's, with readings whose tones match the typed tone
     * keys first, and each candidate's consumed length mapped back to zhuyin symbols.
     */
    static List<Candidate> zhuyinCandidates(String buffer,Readings readings,int limit){return zhuyinCandidates(buffer,readings,limit,-1,ChinesePairs.NONE);}
    static List<Candidate> zhuyinCandidates(String buffer,Readings readings,int limit,int previous,ChinesePairs pairs){
        ZhuyinParse parse=zhuyinToPinyin(buffer);List<Candidate> out=new ArrayList<>();
        if(parse.pinyin.replace("'","").isEmpty())return out;
        List<Candidate> found=candidates(parse.pinyin,readings,limit*2,previous,pairs);
        List<Object[]> ranked=new ArrayList<>();
        for(int i=0;i<found.size();i++){
            Candidate c=found.get(i);int syllables=parse.pinyinEnds.indexOf(c.consumed);
            if(c.consumed>=parse.pinyin.length())syllables=parse.ends.size()-1;
            if(syllables<0)continue;
            int end=parse.ends.get(syllables),mismatches=0;String[] parts=c.reading.trim().split("\\s+");
            for(int k=0;k<=syllables&&k<parts.length;k++){int typed=parse.tones.get(k);if(typed!=0&&tone(parts[k])!=typed)mismatches++;}
            ranked.add(new Object[]{new Candidate(c.text,c.reading,end,c.sentence),mismatches,i});
        }
        ranked.sort((x,y)->(int)x[1]!=(int)y[1]?Integer.compare((int)x[1],(int)y[1]):Integer.compare((int)x[2],(int)y[2]));
        for(Object[] r:ranked){if(out.size()>=limit)break;out.add((Candidate)r[0]);}
        return out;
    }
    private static boolean mayFollow(String current,char next){
        String candidate=current+next;
        for(String z:PINYIN_OF.keySet())if(z.startsWith(candidate))return true;
        return false;
    }
    /** An incomplete zhuyin syllable ("ㄋ") as the pinyin letters it starts with ("n"). */
    private static String prefixPinyin(String zhuyin){
        String best=null;
        for(Map.Entry<String,String> e:PINYIN_OF.entrySet())if(e.getKey().startsWith(zhuyin)&&(best==null||e.getValue().length()<best.length()))best=e.getValue();
        if(best==null)return "";
        // The letters the syllable starts with: its initial, or the whole syllable when it has none.
        for(String[] i:INITIALS)if(best.startsWith(i[0])&&zhuyin.equals(i[1]))return i[0];
        return best;
    }

    // ---------------------------------------------------------------- punctuation

    /** Full-width Chinese punctuation in Chinese mode; quotes alternate open and close. Null for other keys. */
    static String punctuation(String key,boolean quoteOpen){
        if(key==null||key.length()!=1)return null;
        switch(key.charAt(0)){
            case ',':return "，";case '.':return "。";case '?':return "？";case '!':return "！";case ':':return "：";case ';':return "；";
            case '"':return quoteOpen?"“":"”";case '\'':return quoteOpen?"‘":"’";case '(':return "（";case ')':return "）";
            default:return null;
        }
    }
    /** Whether the next quote opens: an odd count of open quotes before the cursor means it closes. */
    static boolean quoteOpens(String before,char open,char close){
        int depth=0;if(before==null)return true;
        for(int i=0;i<before.length();i++){char c=before.charAt(i);if(c==open)depth++;else if(c==close&&depth>0)depth--;}
        return depth==0;
    }

    /** "你好 / nǐ hǎo" (pinyin) or "你好 / ㄋㄧˇ ㄏㄠˇ" (zhuyin): the label the owner likes. */
    static String label(Candidate c,boolean zhuyin){
        String reading=c.reading==null?"":c.reading.trim();
        if(reading.isEmpty())return c.text;
        return c.text+" / "+(zhuyin?zhuyinReading(reading):reading);
    }
    static String nfc(String s){return Normalizer.normalize(s,Normalizer.Form.NFC);}
}
