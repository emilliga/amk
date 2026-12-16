package com.emili.adaptivekeyboard;
/** One short-lived edit, held only in memory. Exact anchors reject stale cursor/text. */
public final class EditMemory {
    private String anchor="",after="",insert="",original="";private long expires;
    public void clear(){expires=0;anchor=after=insert=original="";}
    public void remember(String context,String following,String inserted,String replaced,long now){
        anchor=context.substring(Math.max(0,context.length()-64));after=following;insert=inserted;original=replaced;expires=now+15000;
    }
    public boolean valid(String before,String following,long now){return expires>now&&matches(before,following);}
    /** The text after the cursor that a step compares (the keyboard reads 64 characters there). */
    static final int AFTER_WINDOW=64;
    /** The text around the cursor is still exactly what the edit left (UndoHistory: steps don't expire). */
    public boolean matches(String before,String following){return !insert.isEmpty()&&before.endsWith(anchor+insert)&&following.equals(after);}
    /** A restore is still on offer (the 15-second window has not passed). */
    public boolean pending(long now){return expires>now;}
    public int deleteCount(){return insert.length();}
    public String restore(){return original;}
}
