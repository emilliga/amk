package com.emili.adaptivekeyboard;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.widget.*;

final class Ui {
    private static final int CONTROL_TURQUOISE=0xff008577;
    private static final int[][] SLIDER_STATES={{-android.R.attr.state_enabled},{}};
    private static final int[][] SWITCH_STATES={{-android.R.attr.state_enabled},{android.R.attr.state_checked},{}};
    private static final ColorStateList SLIDER_ACTIVE=new ColorStateList(SLIDER_STATES,new int[]{0x42000000,CONTROL_TURQUOISE});
    private static final ColorStateList SWITCH_THUMB=new ColorStateList(SWITCH_STATES,new int[]{0xffbdbdbd,CONTROL_TURQUOISE,0xfffafafa});
    private static final ColorStateList SWITCH_TRACK=new ColorStateList(SWITCH_STATES,new int[]{0x1a000000,(CONTROL_TURQUOISE&0x00ffffff)|0x4d000000,0x4d000000});

    // Activity and input-method themes supply different defaults for native widgets.
    static SeekBar slider(Context c){
        SeekBar bar=new SeekBar(c);
        bar.setThumbTintList(SLIDER_ACTIVE);
        bar.setProgressTintList(SLIDER_ACTIVE);
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(0x33000000));
        return bar;
    }
    static Switch toggle(Context c){
        Switch toggle=new Switch(c);
        toggle.setThumbTintList(SWITCH_THUMB);
        toggle.setTrackTintList(SWITCH_TRACK);
        return toggle;
    }

    /** Keep secondary screens clear of system bars and the software keyboard at target 36. */
    static void insetScreen(android.view.View view) {
        view.setOnApplyWindowInsetsListener((v,insets)->{
            if(android.os.Build.VERSION.SDK_INT>=30){
                android.graphics.Insets safe=insets.getInsets(android.view.WindowInsets.Type.systemBars()|android.view.WindowInsets.Type.displayCutout()|android.view.WindowInsets.Type.ime());
                v.setPadding(safe.left,safe.top,safe.right,safe.bottom);
            }else{
                v.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());
            }
            return insets;
        });
        view.requestApplyInsets();
    }
    static <T extends android.view.View> T scrollbars(T view){
        if(android.os.Build.VERSION.SDK_INT>=29){
            Context context=view.getContext();
            view.setVerticalScrollbarThumbDrawable(background(0xff97e2dd,2,context));
            view.setHorizontalScrollbarThumbDrawable(background(0xff97e2dd,2,context));
        }
        return view;
    }
    static int contrast(int surface,int preferred){
        double background=Color.luminance(surface),foreground=Color.luminance(preferred);
        if((Math.max(background,foreground)+.05)/(Math.min(background,foreground)+.05)>=4.5)return preferred;
        return background>.179?Color.BLACK:Color.WHITE;
    }
    static final int INK=Color.rgb(24,40,52), MINT=Color.rgb(193,239,217), PAPER=Color.rgb(246,247,241);
    static int dp(Context c,int n){ return Math.round(n*c.getResources().getDisplayMetrics().density); }
    static GradientDrawable background(int color,int radius,Context c) {
        GradientDrawable d=new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(c,radius)); return d;
    }
    static TextView text(Context c,String value,int size,int color) {
        TextView t=new TextView(c); t.setText(UiText.text(c,value)); t.setTextSize(size); t.setTextColor(color); return t;
    }
    static Button button(Context c,String title) {return rawButton(c,UiText.text(c,title));}
    static Button rawButton(Context c,String title) {
        Button b=new Button(c); b.setText(title); b.setAllCaps(false); b.setTextSize(15);
        b.setTextColor(INK); b.setBackground(background(MINT,12,c)); b.setMinHeight(0); b.setMinimumHeight(0);
        b.setPadding(dp(c,8),0,dp(c,8),0); return b;
    }
    static void bold(TextView t){t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);}
}
