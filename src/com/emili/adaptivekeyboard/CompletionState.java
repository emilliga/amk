package com.emili.adaptivekeyboard;
/** Typing must never trigger a dictionary meaning merely because a prefix is a word. */
public final class CompletionState {
    private String accepted="";
    public void accept(String word){accepted=word;}
    public void clear(){accepted="";}
    public boolean translate(String before,boolean selected){
        if(selected)return true;
        String prefix=LanguageEngine.prefix(before);
        if(prefix.isEmpty())return !WordContext.lastWord(before).isEmpty();
        if(!prefix.equals(accepted)&&acceptedHan(prefix)==null){accepted="";return false;}
        return !accepted.isEmpty();
    }
    /** Hanzi have no spaces: a picked Chinese word that ends a longer run of Hanzi, or null. */
    public String acceptedHan(String prefix){
        return !accepted.isEmpty()&&HanText.hasHan(accepted)&&prefix!=null&&prefix.endsWith(accepted)?accepted:null;
    }
}
