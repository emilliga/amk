package com.emili.adaptivekeyboard;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Scripted, offline demonstration using the production keys, layout and theme. */
final class TutorialScreen extends FrameLayout {
    // The signature phrase and the script live in TutorialTimeline, shared with the iOS tutorial's tests.
    static final String PHRASE=TutorialTimeline.PHRASE;
    static final long END=TutorialTimeline.END;
    private static final String[] LEGEND_GLYPHS={"𓅓","𓃭","𓇌","△","𓂀","☺"};
    private static final String[] LEGEND_ACTIONS={"Translate phrase","Meanings","Synonyms","Etymology","Setup","Emoji"};
    private final TextPaint paint=new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final KeyboardTheme theme;
    private final Runnable completed;
    private final String phrase,word,translation,target,layout;
    private final boolean reducedMotion;
    private final Map<String,Button> buttons=new HashMap<>();
    final Button replay,next;
    final SeekBar timeline;
    private long started=SystemClock.uptimeMillis(),paused;
    private boolean finished,atEnd;
    private float touchX,touchY,touchProgress;
    private String pressed="";
    TutorialScreen(Context c,Runnable completed){
        super(c);this.completed=completed;theme=KeyboardTheme.get(c);
        phrase=PHRASE;word=TutorialTimeline.WORD;
        String selected="es";
        for(String code:Preferences.enabled(c))if(!code.equals("en")){selected=code;break;}
        target=selected;translation=UiText.textInLanguage(c,target,PHRASE);
        layout=Preferences.get(c).getString("layout","QWERTY");
        reducedMotion=!ValueAnimator.areAnimatorsEnabled();
        setWillNotDraw(false);setBackgroundColor(CompletionScreen.GREEN);setClickable(true);setFocusable(true);
        StringJoiner legend=new StringJoiner(". ");
        for(String action:LEGEND_ACTIONS)legend.add(UiText.text(c,action));
        setContentDescription(legend+". "+phrase+". "+UiText.text(c,"Tap a word to explore")+". "+UiText.text(c,"Tap the owl to translate the whole phrase"));
        setOnClickListener(v->finish());
        LinearLayout actions=new LinearLayout(c);actions.setPadding(Ui.dp(c,16),Ui.dp(c,6),Ui.dp(c,16),Ui.dp(c,6));
        replay=Ui.button(c,"Replay");replay.setVisibility(GONE);replay.setOnClickListener(v->restart());
        next=Ui.button(c,"Skip");next.setOnClickListener(v->finish());
        for(Button b:new Button[]{replay,next}){b.setTextColor(Color.WHITE);b.setBackground(Ui.background(0xff164f50,16,c));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-1,1);lp.setMargins(Ui.dp(c,4),0,Ui.dp(c,4),0);actions.addView(b,lp);}
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(-1,Ui.dp(c,60),Gravity.BOTTOM);addView(actions,lp);
        timeline=Ui.slider(c);timeline.setMax((int)END);timeline.setContentDescription(UiText.text(c,"Tutorial position"));
        timeline.setBackground(Ui.background(Ui.PAPER,12,c));
        FrameLayout.LayoutParams track=new FrameLayout.LayoutParams(-1,Ui.dp(c,44),Gravity.BOTTOM);track.bottomMargin=Ui.dp(c,60);track.leftMargin=track.rightMargin=Ui.dp(c,16);addView(timeline,track);
        timeline.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onStartTrackingTouch(SeekBar bar){paused=SystemClock.uptimeMillis();}
            public void onProgressChanged(SeekBar bar,int value,boolean fromUser){if(fromUser)seekTo(value);}
            public void onStopTrackingTouch(SeekBar bar){started=SystemClock.uptimeMillis()-bar.getProgress();paused=0;invalidate();}
        });
    }
    void seekTo(long position){long value=Math.max(0,Math.min(END,position));started=(paused==0?SystemClock.uptimeMillis():paused)-value;timeline.setProgress((int)value);invalidate();}
    void restart(){started=SystemClock.uptimeMillis();paused=0;atEnd=false;timeline.setProgress(0);replay.setVisibility(GONE);next.setText(UiText.text(getContext(),"Skip"));invalidate();}
    private void finish(){if(!finished){finished=true;completed.run();}}
    @Override protected void onWindowVisibilityChanged(int visibility){
        super.onWindowVisibilityChanged(visibility);
        if(visibility!=VISIBLE){if(paused==0)paused=SystemClock.uptimeMillis();}
        else if(paused!=0){started+=SystemClock.uptimeMillis()-paused;paused=0;invalidate();}
    }
    @Override protected void onDraw(Canvas canvas){super.onDraw(canvas);if(!finished)drawFrame(canvas,(paused==0?SystemClock.uptimeMillis():paused)-started);}
    void drawPreviewFrame(Canvas canvas,long elapsed){drawFrame(canvas,elapsed);measure(MeasureSpec.makeMeasureSpec(getWidth(),MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(getHeight(),MeasureSpec.EXACTLY));layout(getLeft(),getTop(),getRight(),getBottom());dispatchDraw(canvas);}
    void drawFrame(Canvas canvas,long elapsed){
        long position=Math.max(0,Math.min(END,elapsed));timeline.setProgress((int)position);
        // Keep the demonstration's later beats while shortening deletion to 0.6 s and typing to 0.9 s.
        long t=TutorialTimeline.t(position);
        canvas.drawColor(CompletionScreen.GREEN);
        if(elapsed<END&&atEnd){atEnd=false;replay.setVisibility(GONE);next.setText(UiText.text(getContext(),"Skip"));}
        if(elapsed>=END&&!atEnd){atEnd=true;replay.setVisibility(VISIBLE);next.setText(UiText.text(getContext(),"Continue"));}
        float w=getWidth()-getPaddingLeft()-getPaddingRight(),h=getHeight()-getPaddingTop()-getPaddingBottom()-Ui.dp(getContext(),108);
        float scale=Math.min(w/360f,h/752f);if(scale<=0)return;
        canvas.save();canvas.translate(getPaddingLeft()+(w-360*scale)/2,getPaddingTop()+(h-752*scale)/2);canvas.scale(scale,scale);
        boolean standard=TutorialTimeline.standard(t),details=TutorialTimeline.details(t);
        String etymology="etymology";
        boolean exploring=TutorialTimeline.exploring(t);
        String caption=TutorialTimeline.caption(t);
        for(int i=0;i<LEGEND_GLYPHS.length;i++){
            int x=14+(i%2)*174,y=4+(i/2)*30;
            key(canvas,LEGEND_GLYPHS[i],x,y,28,28,Color.WHITE,Color.TRANSPARENT,false);
            text(canvas,"= "+UiText.text(getContext(),LEGEND_ACTIONS[i]),x+34,y+3,133,13,Color.WHITE,false);
        }
        canvas.translate(0,82);
        text(canvas,UiText.text(getContext(),caption),18,20,324,18,Color.WHITE,true);
        round(canvas,8,102,352,660,0xfff5f5f2,20);
        int count=TutorialTimeline.typed(t);
        String shown=TutorialTimeline.shown(t,translation);
        paint.setTextSize(23);paint.setTypeface(Typeface.DEFAULT);paint.setColor(0xff182834);
        StaticLayout message=StaticLayout.Builder.obtain(shown,0,shown.length(),paint,296).setIncludePad(false).build();
        canvas.save();canvas.translate(30,134);message.draw(canvas);
        if(t<26800&&t%1000<550){int line=message.getLineForOffset(shown.length());float x=message.getPrimaryHorizontal(shown.length());canvas.drawRect(x,message.getLineTop(line),x+1.5f,message.getLineBottom(line),paint);}canvas.restore();
        int bg=standard?0xffd4d8dc:theme.background,fg=standard?Color.BLACK:theme.symbol,key=standard?Color.WHITE:theme.key;
        round(canvas,12,details?210:350,348,654,bg,10);
        if(details){round(canvas,12,210,348,350,bg,10);text(canvas,exploring?etymology:word,28,224,294,20,fg,false);text(canvas,UiText.text(getContext(),exploring?"The origin and history of a word.":"The earth and all its people."),28,258,294,15,fg,false);}
        if(TutorialTimeline.meanings(t)){
            boolean synonyms=TutorialTimeline.synonyms(t);
            round(canvas,12,210,348,350,bg,10);
            key(canvas,synonyms?"𓇌":"𓃭",24,220,36,36,key,bg,false);text(canvas,word,72,228,208,20,fg,false);key(canvas,synonyms?"𓃭":"𓇌",300,220,36,36,key,bg,false);
            text(canvas,UiText.text(getContext(),synonyms?"earth · globe":"- The earth and all its people."),28,272,294,15,fg,false);
        }
        pressed="";touchProgress=-1;
        if(t>=1000&&t<1600)setTouch(36,620,(t-1000)/600f);
        if(t>=5200&&t<5800)setTouch(78,375,(t-5200)/600f);
        if(t>=6800&&t<7500)setTouch(78,375,(t-6800)/700f);
        if(t>=10500&&t<12000)setTouch(65,560,(t-10500)/1500f);
        if(t>=21800&&t<22900)setTouch(36,418,(t-21800)/1100f);
        if(t>=26100&&t<26800)setTouch(218,375,(t-26100)/700f);
        boolean typing=t>=1800&&t<5000||t>=17000&&t<20500;
        if(t>=15000&&t<17000){pressed="⌫";touchProgress=(t%220)/220f;}
        if(typing){
            pressed=TutorialTimeline.pressed(t);
            touchProgress=(t%220)/220f;
        }
        // Same order, widths, two-line labels and clipping as the live candidate strip.
        canvas.save();canvas.clipRect(16,350,344,402);
        if(TutorialTimeline.owlBar(t)){candidate(canvas,PhraseContext.lastWord(phrase)+"…","EN",16,138,fg);candidate(canvas,PhraseContext.lastWord(translation)+"…",target.toUpperCase(Locale.ROOT),154,150,fg);}
        else if(t>=30000){candidate(canvas,word,"EN",16,138,fg);candidate(canvas,UiText.textInLanguage(getContext(),target,"world"),target.toUpperCase(Locale.ROOT),154,150,fg);}
        else if(t>=26800){candidate(canvas,PhraseContext.lastWord(translation),Locale.forLanguageTag(target).getDisplayLanguage(getResources().getConfiguration().getLocales().get(0)),16,138,fg);}
        else if(t>=5800&&t<15000){candidate(canvas,exploring?etymology:word,Locale.forLanguageTag("en").getDisplayLanguage(getResources().getConfiguration().getLocales().get(0)),16,138,fg);candidate(canvas,UiText.textInLanguage(getContext(),target,exploring?"etymology":"world"),target.toUpperCase(Locale.ROOT),154,150,fg);}
        else if(count>0){String prefix=LanguageEngine.prefix(shown);String nextWord=word;for(String part:phrase.split(" "))if(!prefix.isEmpty()&&part.toLowerCase(Locale.ROOT).startsWith(prefix.toLowerCase(Locale.ROOT)))nextWord=part;candidate(canvas,nextWord,Locale.forLanguageTag("en").getDisplayLanguage(getResources().getConfiguration().getLocales().get(0)),16,110,fg);candidate(canvas,UiText.text(getContext(),"world"),"EN",126,110,fg);candidate(canvas,word,"EN",236,110,fg);}
        canvas.restore();
        if(!standard){key(canvas,"𓅓",16,402,44,32,key,bg,false);key(canvas,"𓂀",308,402,36,32,key,bg,false);}
        if(details){
            round(canvas,12,434,348,654,bg,10);
            key(canvas,"△",24,440,38,38,key,bg,false);text(canvas,exploring?etymology:word,72,449,240,22,fg,false);
            float y=text(canvas,exploring?UiText.text(getContext(),"From Greek etymon (true sense) and logos (word or study), through Latin etymologia."):UiText.text(getContext(),"From Old English weorold: human life and the age of people."),28,486,294,15,fg,false);
            text(canvas,exploring?"Greek → Latin → English":"etymology: Proto-Germanic → Old English → world",28,Math.max(554,y+12),294,16,fg,false);
        }else{
            String[][] rows=KeyboardLayout.keyRows(standard?"QWERTY":layout);
            for(int r=0;r<rows.length;r++){
                float total=0;for(String value:rows[r])total+=KeyboardLayout.weight(value);
                float x=16;for(String value:rows[r]){float width=328*KeyboardLayout.weight(value)/total,y=434+r*54;
                    boolean down=(typing||t>=15000&&t<17000)&&value.equals(pressed);String label=value.equals("space")?"":standard&&value.equals("123")?"◎":value;
                    key(canvas,label,x+2,y+3,width-4,48,fg,down?blend(key,fg,0.16f):key,true);
                    if(down){touchX=x+width/2;touchY=y+27;if(!reducedMotion&&!value.equals("space")){round(canvas,x-3,y-42,x+width+3,y+2,key,8);text(canvas,label,x-2,y-38,width+4,27,fg,true);}}
                    x+=width;
                }
            }
        }
        if(t>=35000&&t<36000)setTouch(42,238,(t-35000)/1000f);
        if(!reducedMotion&&touchProgress>=0)tap(canvas,touchX,touchY,touchProgress);
        canvas.restore();if(paused==0&&elapsed<END)postInvalidateDelayed(reducedMotion?350:32);
    }
    private void candidate(Canvas c,String value,String language,float x,float width,int color){text(c,value,x+6,357,width-12,13,color,true);text(c,language,x+6,379,width-12,11,color,true);}
    private void key(Canvas c,String value,float x,float y,float width,float height,int fg,int bg,boolean filled){
        String id=value+":"+filled;Button b=buttons.get(id);if(b==null){b=KeyButton.supports(value)?new KeyButton(getContext(),value):Ui.rawButton(getContext(),value);buttons.put(id,b);b.setPadding(0,0,0,0);b.setMinWidth(0);b.setMinimumWidth(0);b.setMinHeight(0);b.setMinimumHeight(0);b.setIncludeFontPadding(false);b.setGravity(Gravity.CENTER);b.setStateListAnimator(null);b.setTextSize(value.length()>1?13:21);}
        b.setTextColor(fg);if(!Integer.valueOf(bg).equals(b.getTag())){b.setBackground(Ui.background(bg,filled?8:0,getContext()));b.setTag(bg);}
        int ww=Ui.dp(getContext(),Math.round(width)),hh=Ui.dp(getContext(),Math.round(height));b.measure(MeasureSpec.makeMeasureSpec(ww,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(hh,MeasureSpec.EXACTLY));b.layout(0,0,ww,hh);
        c.save();c.translate(x,y);c.scale(width/ww,height/hh);b.draw(c);c.restore();
    }
    private static int blend(int a,int b,float t){return Color.rgb((int)(Color.red(a)*(1-t)+Color.red(b)*t),(int)(Color.green(a)*(1-t)+Color.green(b)*t),(int)(Color.blue(a)*(1-t)+Color.blue(b)*t));}
    private void setTouch(float x,float y,float p){touchX=x;touchY=y;touchProgress=p;}
    private void round(Canvas c,float l,float t,float r,float b,int color,float radius){paint.setShader(null);paint.setColor(color);paint.setStyle(Paint.Style.FILL);c.drawRoundRect(l,t,r,b,radius,radius,paint);}
    private float text(Canvas c,String value,float x,float y,float width,float size,int color,boolean centered){
        paint.setShader(null);paint.setColor(color);paint.setTextSize(size);paint.setTypeface(Typeface.DEFAULT);paint.setStyle(Paint.Style.FILL);
        StaticLayout lines=StaticLayout.Builder.obtain(value,0,value.length(),paint,Math.max(1,(int)width)).setAlignment(centered?Layout.Alignment.ALIGN_CENTER:Layout.Alignment.ALIGN_NORMAL).setIncludePad(false).build();c.save();c.translate(x,y);lines.draw(c);c.restore();return y+lines.getHeight();
    }
    private void tap(Canvas c,float x,float y,float progress){
        float pressure=(float)Math.sin(Math.PI*progress),radius=15+7*pressure;
        paint.setShader(new RadialGradient(x,y,radius,new int[]{0x88071320,0x55071320,0x00071320},new float[]{0,.45f,1},Shader.TileMode.CLAMP));paint.setStyle(Paint.Style.FILL);c.drawCircle(x,y,radius,paint);paint.setShader(null);
        paint.setColor(0x99ffffff);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(1.3f);c.drawCircle(x,y,8-2*pressure,paint);paint.setStyle(Paint.Style.FILL);
    }
}
