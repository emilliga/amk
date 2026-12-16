package com.emili.adaptivekeyboard;
/** Pure gesture state; scheduling belongs to the keyboard view. */
public final class RepeatDelete {
    public static final int START_DELAY_MS=350,INTERVAL_MS=65;
    private boolean held;private int repeats;
    public void start(){held=true;repeats=0;}
    public void stop(){held=false;repeats=0;}
    public boolean held(){return held;}
    public void advance(){if(held)repeats++;}
    public boolean words(){return held&&repeats>=18;}
    public int interval(){return words()?Math.max(160,280-(repeats-18)*15):INTERVAL_MS;}
}
