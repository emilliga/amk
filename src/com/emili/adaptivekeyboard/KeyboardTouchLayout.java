package com.emili.adaptivekeyboard;

import android.content.Context;
import android.graphics.Rect;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import java.util.ArrayList;
import java.util.Map;

/** Fills letter gaps without changing visuals or the buttons' native gestures. */
final class KeyboardTouchLayout extends LinearLayout {
    private final Map<Button,String> letters;
    private Button target;
    private float offsetX,offsetY;
    KeyboardTouchLayout(Context context,Map<Button,String> letters){
        super(context);this.letters=letters;
    }
    @Override public boolean dispatchTouchEvent(MotionEvent event){
        int action=event.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN){
            cancelTarget();
            float x=event.getX(),y=event.getY();
            if(x>=0&&x<getWidth()&&y>=0&&y<getHeight()){
                ArrayList<Button> buttons=new ArrayList<>();
                collect(this,buttons);
                float[][] bounds=new float[buttons.size()][4];
                for(int i=0;i<buttons.size();i++){
                    Button b=buttons.get(i);Rect r=new Rect(0,0,b.getWidth(),b.getHeight());
                    offsetDescendantRectToMyCoords(b,r);
                    bounds[i]=new float[]{r.left,r.top,r.right,r.bottom};
                }
                int index=KeyTouchGeometry.nearest(x,y,bounds);
                if(index>=0){
                    float[] b=bounds[index];Button candidate=buttons.get(index);
                    boolean direct=x>=b[0]&&x<b[2]&&y>=b[1]&&y<b[3];
                    // Search/results above the letter rows are their own controls.
                    // Expand only the small visual gutters around the selected row.
                    float gutter=Ui.dp(getContext(),5);
                    if(!direct&&letters.containsKey(candidate)&&y>=b[1]-gutter&&y<=b[3]+gutter){
                        target=candidate;
                        // Start just inside the key and keep the same translation
                        // throughout the gesture, so moving away still cancels it.
                        offsetX=Math.max(0,Math.min(x-b[0],candidate.getWidth()-1))-x;
                        offsetY=Math.max(0,Math.min(y-b[1],candidate.getHeight()-1))-y;
                    }
                }
            }
        }
        if(target==null)return super.dispatchTouchEvent(event);
        Button recipient=target;
        if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL)target=null;
        MotionEvent mapped=MotionEvent.obtain(event);
        mapped.offsetLocation(offsetX,offsetY);
        try{recipient.dispatchTouchEvent(mapped);}finally{mapped.recycle();}
        return true;
    }
    private static void collect(ViewGroup parent,ArrayList<Button> result){
        for(int i=0;i<parent.getChildCount();i++){
            View child=parent.getChildAt(i);
            if(child.getVisibility()!=View.VISIBLE||!child.isEnabled())continue;
            if(child instanceof Button)result.add((Button)child);
            else if(child instanceof LinearLayout)collect((ViewGroup)child,result);
        }
    }
    private void cancelTarget(){
        if(target==null)return;
        Button old=target;target=null;
        long now=android.os.SystemClock.uptimeMillis();
        MotionEvent cancel=MotionEvent.obtain(now,now,MotionEvent.ACTION_CANCEL,0,0,0);
        try{old.dispatchTouchEvent(cancel);}finally{cancel.recycle();}
    }
    @Override public void removeAllViews(){cancelTarget();super.removeAllViews();}
    @Override protected void onDetachedFromWindow(){cancelTarget();super.onDetachedFromWindow();}
}
