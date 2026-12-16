package com.emili.adaptivekeyboard;

/** Keeps an unrounded RGB vector while the brightness control moves, including through black. */
final class RGBBrightness {
    private int reference=0xffffffff, current=0xff000000;
    static int level(int color){return Math.max((color>>16)&255,Math.max((color>>8)&255,color&255));}
    void sync(int color){
        if(color!=current&&level(color)>0)reference=color;
        current=color;
    }
    int adjust(int requested){
        int peak=level(reference), value=Math.max(0,Math.min(255,requested));
        int result=current&0xff000000;
        for(int shift:new int[]{16,8,0})result|=(int)Math.round(((reference>>shift)&255)*(double)value/peak)<<shift;
        current=result;return result;
    }
}
