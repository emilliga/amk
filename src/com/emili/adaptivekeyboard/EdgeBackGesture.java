package com.emili.adaptivekeyboard;
/** Left-edge, rightward intent; independent of view, scroll and keyboard state. */
final class EdgeBackGesture {
    private boolean tracking;private float startX,startY,distance,slop;
    void begin(float x,float y,float edge,float distance,float slop,boolean enabled){tracking=enabled&&x>=0&&x<=edge;startX=x;startY=y;this.distance=distance;this.slop=slop;}
    void cancel(){tracking=false;}
    boolean move(float x,float y){
        if(!tracking)return false;float dx=x-startX,dy=Math.abs(y-startY);
        if(dx<-slop||dy>slop&&dy>=Math.abs(dx)){cancel();return false;}
        if(dx>=distance&&dx>dy*1.5f){cancel();return true;}return false;
    }
}
