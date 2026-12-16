package com.emili.adaptivekeyboard;
import java.util.*;
public final class SuggestionRanking {
    public static int score(String word,String token,int rank,int context){
        int frequency=rank<100000?100000-rank:-100000-Math.min(rank,1000000);
        int exact=word.equalsIgnoreCase(token)?10000:0;
        // Restore accents for frequent words without promoting obscure variants.
        int accent=rank<5000&&LanguageEngine.fold(word).equals(LanguageEngine.fold(token))&&!word.equalsIgnoreCase(token)?15000:0;
        return frequency+exact+accent+Math.min(context,4)*15000;
    }
    /** P6 item 3: completions in the detected sentence language outrank every other language's. */
    static final int DETECTED_LANGUAGE=150000;
    /** Corrections only exist for unrecognised words, so they lead the strip, cheapest first. */
    public static int correctionScore(double cost){return 600000-(int)Math.round(cost*10000);}
    public static int score(String word,String token,int rank,int context,boolean detected){
        return score(word,token,rank,context)+(detected?DETECTED_LANGUAGE:0);
    }
    public static List<LanguageEngine.Suggestion> top(List<LanguageEngine.Suggestion> input,String prefix){
        return matching(input,prefix,3);
    }
    public static List<LanguageEngine.Suggestion> matching(List<LanguageEngine.Suggestion> input,String prefix,int limit){
        if(limit<=0)return Collections.emptyList();
        List<LanguageEngine.Suggestion> sorted=new ArrayList<>();String folded=LanguageEngine.fold(prefix);int literal=Integer.MIN_VALUE;
        Set<String> completeWords=new HashSet<>();
        boolean allowAccentRestoration=LanguageEngine.spelling(prefix).equals(folded);
        for(LanguageEngine.Suggestion item:input)if(item.word.equalsIgnoreCase(prefix))literal=Math.max(literal,item.score);
        for(LanguageEngine.Suggestion item:input){
            String candidate=LanguageEngine.fold(item.word);if(!item.correction&&!LanguageEngine.matches(item,prefix))continue;
            // A strong literal word should not be displaced or surrounded by much
            // rarer accent variants. Explicitly typed accents remain exact matches.
            if(candidate.equals(folded)&&!item.word.equalsIgnoreCase(prefix)&&literal!=Integer.MIN_VALUE&&(long)literal-item.score>=20000)continue;
            sorted.add(item);
            if(literal==Integer.MIN_VALUE&&allowAccentRestoration&&candidate.equals(folded)&&tier(item.rank)!=0)completeWords.add(item.word);
        }
        // Owner, 11 Dec 2026 (every language tested on the Pixel): ratios on the packs' ranks, see docs/language-test-2026-12-11.md.
        final Set<LanguageEngine.Suggestion> demoted=rareWholeWords(sorted,folded);
        final Map<LanguageEngine.Suggestion,Integer> accentLead=accentLead(sorted,prefix,folded);
        // Complete single words before multiword expressions for a single-word prefix.
        final boolean single=!multiword(prefix);
        boolean lowercasePrefix=!prefix.isEmpty()&&Character.isLowerCase(prefix.codePointAt(0));
        Map<String,Integer> casingScores=new HashMap<>();
        // Let the user's lowercase prefix decide between spellings like fall and Fall.
        if(lowercasePrefix)for(LanguageEngine.Suggestion item:sorted)
            casingScores.merge(LanguageEngine.spelling(item.word),item.score,Math::max);
        sorted.sort((a,b)->{
            // Owner, 28 Nov 2026: the user's own words come first, ahead of corrections and dictionary words.
            if(a.personal!=b.personal)return a.personal?-1:1;
            // P6 item 2: corrections lead; among them (splits are phrases) only the cost decides.
            if(a.correction!=b.correction)return a.correction?-1:1;
            if(a.correction)return Integer.compare(b.score,a.score);
            if(single){int group=Boolean.compare(multiword(a.word),multiword(b.word));if(group!=0)return group;}
            // Owner, 9 Dec 2026 ("ra" in HU/IT/EN before "rá"): typed without accents, the word and its accented forms come
            // first and compete on frequency and the detected language, without the fixed exact and accent bonuses
            // ("que" before "qué", "rá" before "ra"). Mirrors AMKCore.top; scripts/sweep-accent-ranking.py measures it.
            if(allowAccentRestoration){
                // Owner, 11 Dec 2026 (typing Hungarian "jaro"): a rare word of another language spelled the same ("jaro", en rank
                // 83,871, shown "Jaro") came before "járó". Only known or unranked words get the whole-word lead. Mirrors AMKCore.top.
                boolean wholeA=LanguageEngine.fold(a.word).equals(folded)&&tier(a.rank)!=0&&!demoted.contains(a),wholeB=LanguageEngine.fold(b.word).equals(folded)&&tier(b.rank)!=0&&!demoted.contains(b);
                if(wholeA!=wholeB)return wholeA?-1:1;
                if(wholeA){int order=Integer.compare(accentLead.getOrDefault(b,frequency(b,prefix,folded)),accentLead.getOrDefault(a,frequency(a,prefix,folded)));if(order!=0)return order;}
            }
            int completion=Boolean.compare(completeWords.contains(b.word),completeWords.contains(a.word));
            if(completion!=0)return completion;
            boolean lowerA=lowercasePrefix&&Character.isLowerCase(a.word.codePointAt(0));
            boolean lowerB=lowercasePrefix&&Character.isLowerCase(b.word.codePointAt(0));
            int scoreA=lowerA?casingScores.get(LanguageEngine.spelling(a.word)):a.score;
            int scoreB=lowerB?casingScores.get(LanguageEngine.spelling(b.word)):b.score;
            int order=Integer.compare(scoreB,scoreA);
            if(order!=0)return order;
            int lower=Boolean.compare(lowerB,lowerA);
            if(lower!=0)return lower;
            // Owner, 3 Dec 2026 ("lenni show as german"): one spelling in two languages shares its casing score, so its
            // own score decides which language's entry leads, not the order the packs were read in.
            return Integer.compare(b.score,a.score);
        });
        sorted=latinFirst(withoutRareVariants(sorted,prefix),prefix);
        List<LanguageEngine.Suggestion> out=new ArrayList<>();Set<String> words=new HashSet<>(),languages=new HashSet<>();
        if(sorted.isEmpty())return out;
        add(sorted.get(0),out,words,languages);
        for(LanguageEngine.Suggestion item:sorted){
            if(out.size()==limit||!completeWords.contains(item.word))break;
            add(item,out,words,languages);
        }
        // With no clear recent-language signal, expose selected languages instead
        // of filling the entire strip with variants from one subtitle corpus.
        // Typed in Latin letters, another script never joins through this language spread (闹 before Naomi for "nao").
        final boolean latinPrefix=latinLetters(prefix);
        if(sorted.get(0).score<500000&&out.size()<Math.min(3,limit)){
            for(String code:LanguageEngine.CODES){
                if(languages.contains(code))continue;
                for(LanguageEngine.Suggestion s:sorted)if((!single||!multiword(s.word))&&s.language.equals(code)&&s.score>=sorted.get(0).score-20000&&!words.contains(s.word)&&(!latinPrefix||latinLetters(s.word))){add(s,out,words,languages);break;}
                if(out.size()==Math.min(3,limit))break;
            }
        }
        for(LanguageEngine.Suggestion s:sorted){if(out.size()==limit)break;add(s,out,words,languages);}
        List<LanguageEngine.Suggestion> shared=new ArrayList<>();
        for(LanguageEngine.Suggestion chosen:out){Set<String> members=new LinkedHashSet<>();
            LanguageEngine.Suggestion lead=chosen.correction||chosen.personal?chosen:lead(chosen,input);
            for(String code:LanguageEngine.CODES)for(LanguageEngine.Suggestion candidate:input)if(candidate.word.equals(chosen.word)&&candidate.language.equals(code)&&(candidate.nativeSpelling||candidate==chosen||candidate==lead))members.add(code);
            members.add(lead.language);LanguageEngine.Suggestion grouped=new LanguageEngine.Suggestion(chosen.word,lead.language,chosen.score,members,chosen.nativeSpelling);grouped.reading=chosen.reading;grouped.correction=chosen.correction;grouped.personal=chosen.personal;grouped.rank=lead.rank;shared.add(grouped);
        }
        return shared;
    }
    /**
     * The language a shown word carries (and a tap then translates from) when several packs share its spelling:
     * a known word (rank under LanguageDetector.KNOWN_RANK) before an unranked one before a rare one, then the
     * score (which holds the detected sentence language and the rank). So Hungarian "lenni" (rank 198) is never
     * German (rank 86,390), even in a sentence detected as German.
     */
    static LanguageEngine.Suggestion lead(LanguageEngine.Suggestion chosen,List<LanguageEngine.Suggestion> input){
        LanguageEngine.Suggestion best=chosen;
        for(LanguageEngine.Suggestion s:input){
            if(s.correction||s.personal||!s.word.equals(chosen.word))continue;
            int tier=Integer.compare(tier(s.rank),tier(best.rank));
            if(tier>0||tier==0&&s.score>best.score)best=s;
        }
        return best;
    }
    /** Keeps the vocabulary rank, so a shared spelling takes its language from a known word (lead). */
    static LanguageEngine.Suggestion ranked(int rank,LanguageEngine.Suggestion s){s.rank=rank;return s;}
    /** 2: a known word; 1: no pack rank; 0: a rare word (rank at or above KNOWN_RANK). */
    static int tier(int rank){return rank<0?1:rank<LanguageDetector.KNOWN_RANK?2:0;}
    /** The score without the fixed exact (+10,000) and accent (+15,000) bonuses of score(). */
    static int frequency(LanguageEngine.Suggestion s,String prefix,String folded){
        if(s.word.equalsIgnoreCase(prefix))return s.score-10000;
        return s.score-(s.rank>=0&&s.rank<5000&&LanguageEngine.fold(s.word).equals(folded)?15000:0);
    }
    /** The typed letters are a word far rarer than a completion of the same language ("спасиб" 42,422 vs спасибо 64). */
    static final int RARE_WHOLE_RATIO=100;
    /** An accented spelling within this factor of the typed letters' rank leads it ("perché" 80 vs "perche" 64). */
    static final int ACCENT_LEAD_RATIO=2;
    /** A spelling this much rarer than the best spelling of the same letters is a misspelling ("kőszőnőm" 54,187 vs 64). */
    static final int RARE_VARIANT_RATIO=50;

    /** Whole words that lose the whole-word lead to a much more common completion in their own language. */
    static Set<LanguageEngine.Suggestion> rareWholeWords(List<LanguageEngine.Suggestion> items,String folded){
        Set<LanguageEngine.Suggestion> out=Collections.newSetFromMap(new IdentityHashMap<>());
        for(LanguageEngine.Suggestion whole:items){
            if(whole.personal||whole.correction||whole.rank<0||!LanguageEngine.fold(whole.word).equals(folded))continue;
            for(LanguageEngine.Suggestion c:items)
                if(!c.personal&&!c.correction&&c.rank>=0&&c.language.equals(whole.language)&&!LanguageEngine.fold(c.word).equals(folded)
                        &&(long)c.rank*RARE_WHOLE_RATIO<whole.rank){out.add(whole);break;}
        }
        return out;
    }
    /** Accented spellings of the typed letters (4+ letters) close to the unaccented word's rank: they take its frequency + 1. */
    static Map<LanguageEngine.Suggestion,Integer> accentLead(List<LanguageEngine.Suggestion> items,String prefix,String folded){
        Map<LanguageEngine.Suggestion,Integer> out=new IdentityHashMap<>();
        if(folded.codePointCount(0,folded.length())<4)return out;
        for(LanguageEngine.Suggestion plain:items){
            if(plain.personal||plain.correction||plain.rank<0||!plain.word.equalsIgnoreCase(prefix))continue;
            for(LanguageEngine.Suggestion marked:items)
                if(!marked.personal&&!marked.correction&&marked.rank>=0&&marked.language.equals(plain.language)&&!marked.word.equalsIgnoreCase(prefix)
                        &&LanguageEngine.fold(marked.word).equals(folded)&&marked.rank<=(long)plain.rank*ACCENT_LEAD_RATIO)
                    out.merge(marked,frequency(plain,prefix,folded)+1,Math::max);
        }
        return out;
    }
    /** Drops spellings far rarer than the best spelling of the same letters in the same language (never the user's own,
     *  nor the letters exactly as typed). */
    static List<LanguageEngine.Suggestion> withoutRareVariants(List<LanguageEngine.Suggestion> items,String prefix){
        Map<String,Integer> best=new HashMap<>();
        for(LanguageEngine.Suggestion s:items)if(!s.personal&&!s.correction&&s.rank>=0)best.merge(s.language+"\n"+LanguageEngine.fold(s.word),s.rank,Math::min);
        List<LanguageEngine.Suggestion> out=new ArrayList<>();
        for(LanguageEngine.Suggestion s:items){
            Integer top=best.get(s.language+"\n"+LanguageEngine.fold(s.word));
            if(!s.personal&&!s.correction&&!s.word.equalsIgnoreCase(prefix)&&top!=null&&s.rank>=2000&&s.rank>(long)top*RARE_VARIANT_RATIO)continue;
            out.add(s);
        }
        return out;
    }
    /** Typed in Latin letters, words in other scripts (方針, चित्त) come after the Latin ones, at most one of them. */
    static List<LanguageEngine.Suggestion> latinFirst(List<LanguageEngine.Suggestion> items,String prefix){
        if(!latinLetters(prefix))return items;
        List<LanguageEngine.Suggestion> latin=new ArrayList<>(),other=new ArrayList<>();
        for(LanguageEngine.Suggestion s:items)(s.personal||s.correction||latinLetters(s.word)?latin:other).add(s);
        if(!other.isEmpty())latin.add(other.get(0));
        return latin;
    }
    /** True when the text has letters and all of them are Latin (Basic Latin to Latin Extended Additional). */
    static boolean latinLetters(String text){
        boolean any=false;
        for(int i=0;i<text.length();){int c=text.codePointAt(i);i+=Character.charCount(c);
            if(!Character.isLetter(c))continue;any=true;
            if(!(c<0x250||c>=0x1E00&&c<0x1F00))return false;}
        return any;
    }
    private static boolean multiword(String word){for(int i=0;i<word.length();i++)if(Character.isWhitespace(word.charAt(i))||Character.isSpaceChar(word.charAt(i)))return true;return false;}
    private static void add(LanguageEngine.Suggestion s,List<LanguageEngine.Suggestion> out,Set<String> words,Set<String> languages){
        // Owner, 9 Dec 2026: a rare form that differs only by capitals ("Ra" 265,318, "RA" 351,537) never takes a slot next to
        // its common spelling ("ra"); two known words ("fall", "Fall") both stay.
        if(s.rank>=LanguageDetector.KNOWN_RANK)for(LanguageEngine.Suggestion shown:out)if(LanguageEngine.spelling(shown.word).equals(LanguageEngine.spelling(s.word)))return;
        if(words.add(s.word)){out.add(s);languages.add(s.language);}
    }
}
