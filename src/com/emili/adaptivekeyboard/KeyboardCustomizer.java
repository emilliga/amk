package com.emili.adaptivekeyboard;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.Locale;

/** Draft colours stay local to the dialog until Save is selected. */
final class KeyboardCustomizer {
    static void show(Context context,Runnable saved){new Editor(context,saved).show();}
    private static final class Editor {
        final Context c; final Runnable saved; final int[] colors;
        int target; boolean updating;
        final LinearLayout content,preview; final TextView value; final EditText hex;
        final SeekBar brightness; final Palette palette;
        Editor(Context c,Runnable saved){
            this.c=c;this.saved=saved;KeyboardTheme theme=KeyboardTheme.get(c);
            colors=new int[]{theme.background,theme.symbol,theme.key};
            content=new LinearLayout(c);content.setOrientation(LinearLayout.VERTICAL);content.setPadding(dp(18),dp(8),dp(18),dp(16));
            preview=new LinearLayout(c);preview.setOrientation(LinearLayout.VERTICAL);preview.setPadding(dp(6),dp(8),dp(6),dp(8));
            preview.setContentDescription("Keyboard colour preview");content.addView(preview);
            for(String row:new String[]{"Q W E R T Y U I O P","A S D F G H J K L","⇧ Z X C V B N M ⌫","123 , Space . ↵"}){
                LinearLayout keys=new LinearLayout(c);preview.addView(keys);
                for(String letter:row.split(" ")){TextView key=new TextView(c);key.setText(letter);key.setTextSize(12);key.setGravity(Gravity.CENTER);
                    LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(34),letter.equals("Space")?4:1);p.setMargins(dp(1),dp(2),dp(1),dp(2));keys.addView(key,p);}
            }
            RadioGroup parts=new RadioGroup(c);parts.setOrientation(LinearLayout.HORIZONTAL);
            String[] labels={"Background","Letters","Buttons"};
            for(int i=0;i<3;i++){final int index=i;RadioButton part=new RadioButton(c);part.setId(View.generateViewId());part.setText(labels[i]);part.setTextSize(12);parts.addView(part,new RadioGroup.LayoutParams(0,-2,1));part.setChecked(i==0);part.setOnCheckedChangeListener((b,on)->{if(on){target=index;refresh();}});}
            content.addView(parts);
            value=new TextView(c);content.addView(value);
            palette=new Palette(c,color->{colors[target]=color;refresh();});content.addView(palette,new LinearLayout.LayoutParams(-1,dp(160)));
            TextView help=new TextView(c);help.setText("Choose a colour above, then adjust brightness.");content.addView(help);
            brightness=Ui.slider(c);brightness.setMax(100);brightness.setContentDescription("Colour brightness");content.addView(brightness);
            brightness.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
                public void onProgressChanged(SeekBar bar,int progress,boolean user){if(user){float[] hsv=new float[3];Color.colorToHSV(colors[target],hsv);hsv[2]=progress/100f;colors[target]=Color.HSVToColor(hsv);refresh();}}
                public void onStartTrackingTouch(SeekBar bar){} public void onStopTrackingTouch(SeekBar bar){}
            });
            hex=new EditText(c);hex.setSingleLine(true);hex.setHint("Hex colour, e.g. #336699");hex.setContentDescription("Hex colour, six hexadecimal digits");content.addView(hex);
            hex.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void onTextChanged(CharSequence s,int start,int before,int count){if(!updating&&s.toString().matches("#?[0-9a-fA-F]{6}")){colors[target]=Color.parseColor("#"+s.toString().replace("#",""));refresh();}}public void afterTextChanged(Editable s){}});
            refresh();
        }
        void show(){ScrollView scroll=Ui.scrollbars(new ScrollView(c));scroll.addView(content);
            AlertDialog dialog=new AlertDialog.Builder(c).setTitle("Customize keyboard").setView(scroll).setNegativeButton("Cancel",null).setPositiveButton("Save",(d,w)->{
                Preferences.get(c).edit().putInt("custom-background",colors[0]).putInt("custom-letters",colors[1]).putInt("custom-buttons",colors[2]).putString("theme","custom").apply();saved.run();
            }).create();dialog.show();}
        int dp(int n){return Ui.dp(c,n);}
        void refresh(){
            if(palette==null)return;updating=true;
            String code=String.format(Locale.ROOT,"#%06X",colors[target]&0xFFFFFF);value.setText(new String[]{"Background","Letters","Buttons"}[target]+" · "+code);
            float[] hsv=new float[3];Color.colorToHSV(colors[target],hsv);palette.setColor(hsv);brightness.setProgress(Math.round(hsv[2]*100));
            if(!hex.getText().toString().equalsIgnoreCase(code)){hex.setText(code);hex.setSelection(hex.length());}
            preview.setBackground(Ui.background(colors[0],8,c));
            for(int i=0;i<preview.getChildCount();i++){LinearLayout row=(LinearLayout)preview.getChildAt(i);for(int j=0;j<row.getChildCount();j++){TextView key=(TextView)row.getChildAt(j);key.setTextColor(colors[1]);key.setBackground(Ui.background(colors[2],4,c));}}
            updating=false;
        }
    }
    private interface Selected {void color(int color);}
    private static final class Palette extends View {
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);final float[] hsv={0,0,1};final Selected selected;
        Palette(Context c,Selected selected){super(c);this.selected=selected;setContentDescription("Full colour palette. Drag to choose hue and saturation, or enter a hex colour below.");}
        void setColor(float[] color){System.arraycopy(color,0,hsv,0,3);invalidate();}
        @Override protected void onDraw(Canvas canvas){
            float w=getWidth(),h=getHeight();
            paint.setShader(new LinearGradient(0,0,w,0,new int[]{Color.RED,Color.YELLOW,Color.GREEN,Color.CYAN,Color.BLUE,Color.MAGENTA,Color.RED},null,Shader.TileMode.CLAMP));canvas.drawRect(0,0,w,h,paint);
            paint.setShader(new LinearGradient(0,0,0,h,Color.WHITE,Color.TRANSPARENT,Shader.TileMode.CLAMP));canvas.drawRect(0,0,w,h,paint);paint.setShader(null);
            float x=hsv[0]/360*w,y=hsv[1]*h;paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(5);paint.setColor(Color.BLACK);canvas.drawCircle(x,y,10,paint);paint.setStrokeWidth(2);paint.setColor(Color.WHITE);canvas.drawCircle(x,y,10,paint);paint.setStyle(Paint.Style.FILL);
        }
        @Override public boolean onTouchEvent(MotionEvent e){
            if(e.getAction()==MotionEvent.ACTION_DOWN||e.getAction()==MotionEvent.ACTION_MOVE||e.getAction()==MotionEvent.ACTION_UP){
                getParent().requestDisallowInterceptTouchEvent(true);hsv[0]=Math.max(0,Math.min(359.99f,e.getX()/Math.max(1,getWidth())*360));hsv[1]=Math.max(0,Math.min(1,e.getY()/Math.max(1,getHeight())));hsv[2]=1;selected.color(Color.HSVToColor(hsv));
                if(e.getAction()==MotionEvent.ACTION_UP)performClick();return true;
            }return true;
        }
        @Override public boolean performClick(){super.performClick();return true;}
    }
}
