package com.emili.adaptivekeyboard;
/** Conservative grammatical hints; alternatives remain selectable and a locked sense wins. */
final class TranslationSensePolicy {
    static final String BETTER="b811b22017424dcb4bf97775",BEST="d66d93f691ab20694d0937cd";
    static int priority(String language,String word,String id,String before,String after){
        if(!"es".equals(language)||!"mejor".equals(LanguageEngine.fold(word)))return 0;
        String context=LanguageEngine.fold(before).trim(),following=LanguageEngine.fold(after).trim();
        if(!context.endsWith("mejor"))context+=" mejor";
        boolean superlative=context.matches("(?s).*(?:^|\\b)(?:el|la|los|las|lo)\\s+mejor\\s*")&&!context.matches("(?s).*a\\s+lo\\s+mejor\\s*")&&!following.matches("que(?:\\b.*)?");
        if(id.equals(BEST))return superlative?950:200;
        if(id.equals(BETTER))return 900;
        if(id.equals("00ed4143d09f9c28bca74b04"))return 890;
        if(id.equals("b7e265c87008aa74d5f69970"))return superlative?940:190;
        return 0;
    }
}
