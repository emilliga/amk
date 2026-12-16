package com.emili.adaptivekeyboard;
import java.util.*;
public final class LanguagePackInputTest {
    private static int checks;
    private static void check(boolean value,String message){checks++;if(!value)throw new AssertionError(message);}
    public static void main(String[] args){
        Set<String> english=new LinkedHashSet<>(Arrays.asList("en"));
        for(String[] pair:new String[][]{{"dont","don't"},{"id","I'd"},{"ill","I'll"},{"im","I'm"},{"youre","you're"},{"havent","haven't"}}){
            List<LanguageEngine.Suggestion> candidates=LanguageEngine.contractions(pair[0],english);
            check(SuggestionRanking.matching(candidates,pair[0],40).stream().anyMatch(s->s.word.equals(pair[1])),pair[0]+" contraction survives filtering");
            SuggestionEdit edit=SuggestionEdit.plan("say "+pair[0],"","",pair[0],pair[1],true);
            check(edit!=null&&edit.text.equals(pair[1]+" "),"explicit contraction acceptance");
        }
        check(LanguageEngine.contractions("dont",Collections.singleton("hu")).isEmpty(),"contractions respect language selection");
        List<LanguageEngine.Suggestion> ambiguous=LanguageEngine.contractions("ill",english);
        ambiguous.add(new LanguageEngine.Suggestion("ill","en",100000));
        check(SuggestionRanking.matching(ambiguous,"ill",40).stream().anyMatch(s->s.word.equals("ill")),"literal ill remains available");
        for(String[] pair:new String[][]{{"koszonom","köszönöm"},{"mukodik","működik"}}){
            LanguageEngine.Suggestion accented=new LanguageEngine.Suggestion(pair[1],"hu",SuggestionRanking.score(pair[1],pair[0],500,0));
            check(SuggestionRanking.matching(Arrays.asList(accented),pair[0],3).get(0).word.equals(pair[1]),"Hungarian restoration");
        }
        for(String[] pair:new String[][]{{"nihao","你好","nǐ hǎo"},{"arigatou","ありがとう","arigatou"},{"namaste","नमस्ते","namaste"}}){
            LanguageEngine.Suggestion nativeWord=new LanguageEngine.Suggestion(pair[1],"ja",240000);nativeWord.reading=pair[2];
            check(SuggestionRanking.matching(Arrays.asList(nativeWord),pair[0],3).get(0).word.equals(pair[1]),"Latin search reaches native candidate");
            check(SuggestionRanking.matching(Arrays.asList(nativeWord),"xyz",3).isEmpty(),"unrelated phonetics excluded");
        }
        check(!LanguageEngine.fold("か").equals(LanguageEngine.fold("が")),"Japanese voicing preserved");
        check(!LanguageEngine.fold("नमस्ते").equals(LanguageEngine.fold("नमस्त")),"Hindi vowel marks preserved");
        check(WordContext.lastWord("नमस्ते ").equals("नमस्ते"),"Hindi completed word remains whole");
        check(LanguageEngine.prefix("यह हिन्दी").equals("हिन्दी"),"Hindi spacing vowel marks remain in prefix");
        check(Arrays.asList(LanguageEngine.CODES).containsAll(Arrays.asList("zh-Hans","zh-Hant","ja-Hira","ja-Kana","hi")),"script options exist");
        System.out.println(checks+" language-pack input checks passed");
    }
}
