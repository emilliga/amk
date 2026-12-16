package com.emili.adaptivekeyboard;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.text.*;
import android.text.style.ForegroundColorSpan;
import android.view.View;

/** Setup-only ending: never stops or disables the keyboard service. */
final class CompletionScreen extends View {
    static final int GREEN=AppUpdate.DONE_BACKGROUND; // rgb(2,97,98): Done, and the Update AMK button
    // Decorative signs, ending with the Eye of Horus; not a translated sentence.
    private static final String[] SIGNS={"\uD80C\uDEF9","\uD80C\uDDF3","\uD80C\uDDA3","\uD80C\uDC80"};
    private final TextPaint paint=new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Drawable logo;
    private final Typeface glyphTypeface;
    private final Runnable completed;
    private final boolean reducedMotion;
    private long started=SystemClock.uptimeMillis(),paused;
    private boolean finished;
    CompletionScreen(Context context,Runnable completed){
        super(context);this.completed=completed;
        int id=getResources().getIdentifier("ic_launcher","drawable",context.getPackageName());
        logo=id==0?context.getApplicationInfo().loadIcon(context.getPackageManager()):context.getDrawable(id);
        glyphTypeface=Typeface.createFromAsset(context.getAssets(),"fonts/NotoSansEgyptianHieroglyphs-Regular.ttf");
        reducedMotion=!ValueAnimator.areAnimatorsEnabled();
        setBackgroundColor(GREEN);setFocusable(true);setClickable(true);
        setContentDescription(UiText.text(context,"Tap anywhere to finish"));
        setOnClickListener(v->finish());
    }
    private void finish(){if(!finished){finished=true;completed.run();}}
    @Override public boolean performClick(){super.performClick();return true;}
    @Override protected void onWindowVisibilityChanged(int visibility){
        super.onWindowVisibilityChanged(visibility);
        if(visibility!=VISIBLE){if(paused==0)paused=SystemClock.uptimeMillis();}
        else if(paused!=0){started+=SystemClock.uptimeMillis()-paused;paused=0;invalidate();}
    }
    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);if(finished)return;
        float density=getResources().getDisplayMetrics().density;
        float width=getWidth()-getPaddingLeft()-getPaddingRight();
        float height=getHeight()-getPaddingTop()-getPaddingBottom();
        if(width<=0||height<=0)return;
        canvas.save();canvas.translate(getPaddingLeft(),getPaddingTop());
        long elapsed=SystemClock.uptimeMillis()-started;
        float size=Math.min(width*0.48f,210*density);
        if(reducedMotion){drawLogo(canvas,width/2,height/2,size);canvas.restore();if(elapsed>=1000)post(this::finish);else postInvalidateDelayed(1000-elapsed);return;}
        long shrinkStart=CompletionTiming.shrinkStart(SIGNS.length);
        if(elapsed<shrinkStart){
            int count=CompletionTiming.visibleSigns(elapsed,SIGNS.length);
            StringBuilder glyphs=new StringBuilder();for(int i=0;i<count;i++){if(i>0)glyphs.append(' ');glyphs.append(SIGNS[i]);}
            drawText(canvas,glyphs.toString(),(int)(width-32*density),width/2,height*0.16f,38*density,glyphTypeface,glyphs.length(),elapsed%CompletionTiming.CURSOR_BLINK_MS<CompletionTiming.CURSOR_BLINK_MS/2);
            drawLogo(canvas,width/2,height/2,size);
        }else if(elapsed<shrinkStart+CompletionTiming.SHRINK_MS){
            float t=(elapsed-shrinkStart)/(float)CompletionTiming.SHRINK_MS;
            float scale=(1-t)*(1-t)*(1+2*t);
            drawLogo(canvas,width/2,height/2,size*scale);
        }else if(elapsed<CompletionTiming.end(SIGNS.length)){
            float t=(elapsed-shrinkStart-CompletionTiming.SHRINK_MS)/(float)CompletionTiming.STAR_MS;
            float radius=(float)Math.sin(t*Math.PI)*22*density;
            paint.setColor(Color.WHITE);paint.setAlpha((int)(255*Math.sin(t*Math.PI)));
            Path star=new Path();float cx=width/2,cy=height/2;
            star.moveTo(cx,cy-radius);star.lineTo(cx+radius*.18f,cy-radius*.18f);star.lineTo(cx+radius,cy);
            star.lineTo(cx+radius*.18f,cy+radius*.18f);star.lineTo(cx,cy+radius);star.lineTo(cx-radius*.18f,cy+radius*.18f);
            star.lineTo(cx-radius,cy);star.lineTo(cx-radius*.18f,cy-radius*.18f);star.close();canvas.drawPath(star,paint);paint.setAlpha(255);
        }else{canvas.restore();post(this::finish);return;}
        canvas.restore();if(paused==0)postInvalidateOnAnimation();
    }
    private void drawLogo(Canvas canvas,float x,float y,float size){
        if(logo==null||size<1)return;
        logo.setBounds(Math.round(x-size/2),Math.round(y-size/2),Math.round(x+size/2),Math.round(y+size/2));logo.draw(canvas);
    }
    private void drawText(Canvas canvas,String value,int width,float cx,float top,float size,Typeface face,int visible,boolean cursor){
        paint.setColor(Color.WHITE);paint.setAlpha(255);paint.setTextSize(size);paint.setTypeface(face);
        // Invisible suffix reserves final wrapping, so the typed line never jumps.
        SpannableString text=new SpannableString(value);
        if(visible<value.length())text.setSpan(new ForegroundColorSpan(Color.TRANSPARENT),visible,value.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        StaticLayout layout=StaticLayout.Builder.obtain(text,0,text.length(),paint,Math.max(1,width)).setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(false).build();
        canvas.save();canvas.translate(cx-width/2f,top);layout.draw(canvas);
        if(cursor){int line=layout.getLineForOffset(visible);float x=layout.getPrimaryHorizontal(visible);canvas.drawRect(x,layout.getLineTop(line),x+Math.max(1,size*.055f),layout.getLineBottom(line),paint);}
        canvas.restore();
    }
}
