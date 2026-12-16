package com.emili.adaptivekeyboard;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.text.InputFilter;
import android.view.*;
import android.widget.*;
import java.time.LocalDate;
import java.util.*;
import java.util.function.Consumer;

/** The app and IME display the same draft palette until it is saved or canceled. */
final class KeyboardAppearance extends LinearLayout {
    final Context c; final Runnable saved; final Consumer<KeyboardTheme> previewTheme; final int[] colors=new int[3];
    final LinearLayout preview,parts,channels,layoutOptions,actionOptions;
    final Button palettesButton; final EditText paletteName;
    final SeekBar[] sliders=new SeekBar[3]; final TextView[] values=new TextView[3];
    final SeekBar brightness; final TextView brightnessValue;
    private final RGBBrightness[] brightnessStates={new RGBBrightness(),new RGBBrightness(),new RGBBrightness()};
    private final List<TextView> samples=new ArrayList<>();
    private enum Mode { DRAFT, NEW, RENAME, EDIT }
    private Mode mode=Mode.DRAFT;
    private String paletteId;
    private int[] appliedColors;
    private String appliedLayout;
    private boolean previewShift,previewNumbers;
    String layout;int target;boolean updating;

    KeyboardAppearance(Context context,Runnable saved){this(context,saved,theme->{});}
    KeyboardAppearance(Context context,Runnable saved,Consumer<KeyboardTheme> previewTheme){
        super(context);c=context;this.saved=saved;this.previewTheme=previewTheme;
        setOrientation(VERTICAL);setPadding(dp(8),dp(12),dp(8),dp(12));setFocusableInTouchMode(true);
        load();
        FrameLayout layoutSlot=new FrameLayout(c);
        LayoutParams slotSize=new LayoutParams(-1,dp(48));slotSize.bottomMargin=dp(6);addView(layoutSlot,slotSize);
        layoutOptions=segments(KeyboardLayout.NAMES,name->{layout=name;renderPreview();refresh();});
        layoutSlot.addView(layoutOptions,new FrameLayout.LayoutParams(-1,-1));
        paletteName=new EditText(c);paletteName.setSingleLine(true);paletteName.setTextSize(15);
        paletteName.setContentDescription("Color name");paletteName.setFilters(new InputFilter[]{new InputFilter.LengthFilter(40)});
        // Embedded IME settings route renaming to the activity, where a real IME can open.
        paletteName.setVisibility(View.GONE);paletteName.setShowSoftInputOnFocus(true);layoutSlot.addView(paletteName,new FrameLayout.LayoutParams(-1,-1));
        paletteName.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        paletteName.setOnEditorActionListener((view,action,event)->{
            if(action!=android.view.inputmethod.EditorInfo.IME_ACTION_DONE)return false;
            saveNamedPalette();return true;
        });
        preview=new LinearLayout(c);preview.setOrientation(VERTICAL);preview.setPadding(dp(3),dp(5),dp(3),dp(5));preview.setContentDescription("Keyboard color preview");addView(preview,new LayoutParams(-1,-2));
        parts=segments(new String[]{"Background","Letters","Buttons"},name->{requestFocus();target=name.equals("Background")?0:name.equals("Letters")?1:2;refresh();});addView(parts);
        channels=new LinearLayout(c);channels.setOrientation(VERTICAL);addView(channels);
        String[] names={"Red","Green","Blue"};
        for(int i=0;i<3;i++){final int channel=i;LinearLayout row=new LinearLayout(c);row.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(text(names[i],13),new LayoutParams(dp(58),dp(32)));
            SeekBar bar=Ui.slider(c);bar.setMax(255);bar.setContentDescription(UiText.text(c,names[i]));sliders[i]=bar;row.addView(bar,new LayoutParams(0,dp(32),1));
            values[i]=text("",13);row.addView(values[i],new LayoutParams(dp(32),dp(32)));channels.addView(row);
            bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar b,int value,boolean user){if(user&&!updating){int shift=(2-channel)*8;colors[target]=(colors[target]&~(255<<shift))|(value<<shift);refresh();}}public void onStartTrackingTouch(SeekBar b){requestFocus();}public void onStopTrackingTouch(SeekBar b){}});
        }
        LinearLayout brightnessRow=new LinearLayout(c);brightnessRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView brightnessLabel=text("Brightness",13);brightnessLabel.setAutoSizeTextTypeUniformWithConfiguration(9,13,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        brightnessRow.addView(brightnessLabel,new LayoutParams(dp(58),dp(32)));
        brightness=Ui.slider(c);brightness.setMax(255);brightness.setContentDescription(UiText.text(c,"Brightness"));
        brightnessRow.addView(brightness,new LayoutParams(0,dp(32),1));brightnessValue=text("",13);brightnessRow.addView(brightnessValue,new LayoutParams(dp(32),dp(32)));channels.addView(brightnessRow);
        brightness.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar bar,int value,boolean user){if(user&&!updating)changeBrightness(value);}
            public void onStartTrackingTouch(SeekBar bar){requestFocus();}
            public void onStopTrackingTouch(SeekBar bar){}
        });
        actionOptions=segmentRow();showSaveActions(false);
        palettesButton=Ui.button(c,"Saved Themes");palettesButton.setTextSize(12);palettesButton.setMinHeight(0);palettesButton.setMinimumHeight(0);palettesButton.setStateListAnimator(null);
        LayoutParams paletteSize=new LayoutParams(-1,dp(40));paletteSize.bottomMargin=dp(8);addView(palettesButton,paletteSize);palettesButton.setOnClickListener(v->choosePalette());addView(actionOptions);
        Switch vibration=Ui.toggle(c);vibration.setText(UiText.text(c,"Vibrate on keypress"));vibration.setChecked(Preferences.get(c).getBoolean("vibration",false));
        vibration.setOnCheckedChangeListener((b,on)->{
            if(on&&!KeyboardHaptics.available(c)){vibration.setChecked(false);notice("This device has no vibrator.");return;}
            Preferences.get(c).edit().putBoolean("vibration",on).apply();if(on)KeyboardHaptics.press(c);
        });addView(vibration);
        Switch daily=Ui.toggle(c);
        daily.setText(UiText.text(c,"Change theme daily"));
        daily.setChecked(Preferences.get(c).getBoolean(KeyboardTheme.DAILY,false));
        daily.setOnCheckedChangeListener((button,on)->{
            Preferences.get(c).edit().putBoolean(KeyboardTheme.DAILY,on).remove(KeyboardTheme.MANUAL_DAY).apply();
            syncAppliedColors();
        });
        addView(daily);
        renderPreview();refresh();requestFocus();
    }
    void changeBrightness(int value){brightnessStates[target].sync(colors[target]);colors[target]=brightnessStates[target].adjust(value);refresh();}
    private void showSaveActions(boolean expanded){
        actionOptions.removeAllViews();
        String[] labels=expanded?new String[]{"Cancel","Apply colors","Save as"}:new String[]{"Cancel","Save"};
        addSegmentButtons(actionOptions,labels,name->{
            switch(name){
                case "Cancel":cancelDraft();break;
                case "Apply colors":applyDraft();break;
                case "Save as":nameNewPalette();break;
                case "Save":
                    if(mode==Mode.DRAFT){showSaveActions(true);refresh();}
                    else if(mode==Mode.EDIT)saveEditedPalette();
                    else saveNamedPalette();
                    break;
            }
        });
    }
    private void saveNamedPalette(){
        if(mode!=Mode.NEW&&mode!=Mode.RENAME)return;
        try{
            ColorPaletteLibrary current=ColorPaletteStore.load(c);
            String name=ColorPaletteLibrary.clean(paletteName.getText().toString());
            if(mode==Mode.NEW){
                if(current.entries().stream().anyMatch(entry->entry.name.equalsIgnoreCase(name)))throw new IllegalArgumentException("That name is already used.");
                current.save(name,colors);
                ColorPaletteStore.write(c,current);
                applyDraft();
            }else{
                current.rename(paletteId,name);
                ColorPaletteStore.write(c,current);
                cancelDraft();
                saved.run();
            }
        }catch(IllegalArgumentException|IllegalStateException error){notice(error.getMessage());}
    }
    private void saveEditedPalette(){
        try{
            ColorPaletteLibrary current=ColorPaletteStore.load(c);
            ColorPaletteLibrary.Entry entry=current.find(paletteId);
            if(entry==null)throw new IllegalArgumentException("This saved theme no longer exists.");
            current.update(entry.id,entry.name,colors);
            ColorPaletteStore.write(c,current);
            applyDraft();
        }catch(IllegalArgumentException|IllegalStateException error){notice(error.getMessage());}
    }
    private void applyDraft(){
        appliedColors=colors.clone();appliedLayout=layout;
        endEditing();
        SharedPreferences.Editor edit=Preferences.get(c).edit().putString("layout",layout)
            .putInt("custom-background",colors[0]).putInt("custom-letters",colors[1]).putInt("custom-buttons",colors[2]).putString("theme","custom");
        edit.putString(KeyboardTheme.MANUAL_DAY,LocalDate.now().toString()).apply();
        showSaveActions(false);refresh();saved.run();
    }
    private void cancelDraft(){endEditing();showSaveActions(false);load();renderPreview();refresh();}
    private void endEditing(){mode=Mode.DRAFT;paletteId=null;hideName();paletteName.setText("");requestFocus();}
    void syncAppliedColors(){
        if(mode!=Mode.DRAFT||!Arrays.equals(colors,appliedColors)||!layout.equals(appliedLayout))return;
        KeyboardTheme current=KeyboardTheme.get(c);
        if(colors[0]==current.background&&colors[1]==current.symbol&&colors[2]==current.key&&layout.equals(Preferences.get(c).getString("layout","QWERTY")))return;
        load();renderPreview();refresh();
    }
    private PopupWindow palettePopup;
    private void choosePalette(){
        requestFocus();ColorPaletteLibrary library=ColorPaletteStore.load(c);
        LinearLayout list=new LinearLayout(c);list.setOrientation(VERTICAL);list.setPadding(dp(8),dp(8),dp(8),dp(8));list.setBackground(Ui.background(colors[0],16,c));
        ScrollView scroll=Ui.scrollbars(new ScrollView(c));scroll.addView(list);
        palettePopup=new PopupWindow(scroll,Math.min(dp(320),getResources().getDisplayMetrics().widthPixels-dp(24)),dp(300),true);
        palettePopup.setBackgroundDrawable(Ui.background(colors[0],16,c));palettePopup.setOutsideTouchable(true);palettePopup.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
        Button plus=paletteAction(list,"+",colors);plus.setContentDescription(UiText.text(c,"Add named colors"));plus.setOnClickListener(v->{palettePopup.dismiss();nameNewPalette();});
        for(ColorPaletteLibrary.Entry entry:library.entries()){
            LinearLayout row=new LinearLayout(c);row.setPadding(dp(3),dp(3),dp(3),dp(3));row.setBackground(Ui.background(entry.colors()[0],12,c));list.addView(row);
            String automatic="(?i)(?:Saved (?:colors|themes)|"+java.util.regex.Pattern.quote(UiText.text(c,"Saved Themes"))+") \\d+"; // Includes rc18's English automatic names.
            Button use=paletteAction(row,entry.name.matches(automatic)?"●":entry.name,entry.colors());use.setContentDescription(UiText.text(c,"Saved Themes")+": "+entry.name);use.setLayoutParams(new LayoutParams(0,dp(48),1));
            use.setOnClickListener(v->{palettePopup.dismiss();applyPalette(entry);});
            Button edit=paletteAction(row,"≡",entry.colors());edit.setContentDescription(UiText.text(c,"Edit")+" "+entry.name);edit.setOnClickListener(v->{palettePopup.dismiss();editPalette(entry);});
            Button rename=paletteAction(row,"✎",entry.colors());rename.setContentDescription(UiText.text(c,"Rename")+" "+entry.name);rename.setOnClickListener(v->{palettePopup.dismiss();renamePalette(entry.id);});
            Button remove=paletteAction(row,"×",entry.colors());remove.setContentDescription(UiText.text(c,"Delete")+" "+entry.name);remove.setOnClickListener(v->{palettePopup.dismiss();confirmDelete(entry);});
        }
        palettePopup.showAtLocation(this,Gravity.CENTER,0,0);
    }
    void applyPalette(ColorPaletteLibrary.Entry entry){
        layout=KeyboardLayout.effective(Preferences.get(c).getString("layout","QWERTY"),null);
        System.arraycopy(entry.colors(),0,colors,0,3);
        renderPreview();
        applyDraft();
    }
    void editPalette(ColorPaletteLibrary.Entry entry){
        endEditing();
        mode=Mode.EDIT;paletteId=entry.id;
        System.arraycopy(entry.colors(),0,colors,0,3);
        showSaveActions(false);
        refresh();
    }
    private Button paletteAction(LinearLayout parent,String name,int[] palette){
        Button b=Ui.button(c,name);b.setTextColor(Ui.contrast(palette[2],palette[1]));b.setBackground(Ui.background(palette[2],14,c));b.setMinWidth(0);b.setMinimumWidth(0);LayoutParams size=new LayoutParams(-1,dp(48));size.setMargins(dp(2),dp(2),dp(2),dp(2));if(parent.getOrientation()==HORIZONTAL)size.width=dp(44);parent.addView(b,size);return b;
    }
    void nameNewPalette(){
        ColorPaletteLibrary library=ColorPaletteStore.load(c);
        if(library.entries().size()>=ColorPaletteLibrary.LIMIT){notice("Delete a saved color combination first ("+ColorPaletteLibrary.LIMIT+" maximum).");return;}
        if(c instanceof android.inputmethodservice.InputMethodService){
            android.content.Intent intent=new android.content.Intent(c,SetupActivity.class);
            intent.putExtra("new-palette",true);intent.putExtra("palette-draft-layout",layout);intent.putExtra("palette-draft-colors",colors.clone());
            intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);c.startActivity(intent);return;
        }
        // Create the stable identity only on Save, after a user supplies the name.
        mode=Mode.NEW;paletteId=null;paletteName.setText("");paletteName.setHint(UiText.text(c,"Name your colors"));showNameInput();
    }
    void loadNewPaletteDraft(android.content.Intent intent){
        String draftLayout=intent.getStringExtra("palette-draft-layout");if(draftLayout!=null)layout=draftLayout;
        int[] draftColors=intent.getIntArrayExtra("palette-draft-colors");if(draftColors!=null&&draftColors.length==3)System.arraycopy(draftColors,0,colors,0,3);
        renderPreview();refresh();nameNewPalette();
    }
    private void hideName(){
        if(paletteName.getVisibility()!=View.VISIBLE)return;
        ((android.view.inputmethod.InputMethodManager)c.getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(paletteName.getWindowToken(),0);
        paletteName.setVisibility(View.GONE);layoutOptions.setVisibility(View.VISIBLE);
    }
    void renamePalette(String id){
        if(c instanceof android.inputmethodservice.InputMethodService){
            android.content.Intent intent=new android.content.Intent(c,SetupActivity.class);intent.putExtra("rename-palette",id);intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);c.startActivity(intent);return;
        }
        ColorPaletteLibrary.Entry entry=ColorPaletteStore.load(c).find(id);if(entry==null)return;
        mode=Mode.RENAME;paletteId=id;paletteName.setText(entry.name);paletteName.setHint(UiText.text(c,"Name your colors"));showNameInput();
    }
    private void showNameInput(){
        layoutOptions.setVisibility(View.GONE);paletteName.setVisibility(View.VISIBLE);paletteName.requestFocus();paletteName.selectAll();showSaveActions(false);refresh();
        Runnable show=()->{
            paletteName.requestFocus();
            ((android.view.inputmethod.InputMethodManager)c.getSystemService(Context.INPUT_METHOD_SERVICE)).showSoftInput(paletteName,android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
            if(android.os.Build.VERSION.SDK_INT>=30&&paletteName.getWindowInsetsController()!=null)paletteName.getWindowInsetsController().show(WindowInsets.Type.ime());
        };
        if(c instanceof android.app.Activity)((android.app.Activity)c).getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        if(paletteName.hasWindowFocus())paletteName.post(show);
        else paletteName.getViewTreeObserver().addOnWindowFocusChangeListener(new android.view.ViewTreeObserver.OnWindowFocusChangeListener(){
            public void onWindowFocusChanged(boolean focused){if(focused){paletteName.getViewTreeObserver().removeOnWindowFocusChangeListener(this);paletteName.post(show);}}
        });
    }
    private void confirmDelete(ColorPaletteLibrary.Entry entry){
        LinearLayout list=new LinearLayout(c);list.setOrientation(VERTICAL);list.setPadding(dp(12),dp(12),dp(12),dp(12));list.setBackground(Ui.background(colors[0],16,c));
        TextView title=text("Delete “"+entry.name+"”?",16);title.setTextColor(colors[1]);list.addView(title);
        PopupWindow confirmation=new PopupWindow(list,dp(280),-2,true);confirmation.setBackgroundDrawable(Ui.background(colors[0],16,c));confirmation.setOutsideTouchable(true);
        paletteAction(list,"Delete",colors).setOnClickListener(v->{ColorPaletteLibrary current=ColorPaletteStore.load(c);current.delete(entry.id);ColorPaletteStore.write(c,current);if(entry.id.equals(paletteId))cancelDraft();confirmation.dismiss();});
        paletteAction(list,"Cancel",colors).setOnClickListener(v->confirmation.dismiss());confirmation.showAtLocation(this,Gravity.CENTER,0,0);
    }
    private void renderPreview(){
        preview.removeAllViews();samples.clear();String[] letters=KeyboardLayout.rows(layout);
        String[] rows=previewNumbers?new String[]{"1|2|3|4|5|6|7|8|9|0","@|#|$|%|&|-|+|(|)|/","⇧|*|\"|'|:|;|!|?|⌫","ABC|▦|,|space|.|↵"}:new String[]{String.join("|",letters[0].split("")),String.join("|",letters[1].split("")),"⇧|"+String.join("|",letters[2].split(""))+"|⌫",KeyboardLayout.scriptKey(Preferences.enabled(c))?"123|"+KeyboardLayout.SCRIPT+"|,|space|.|↵":"123|,|space|.|↵"};
        for(String row:rows){LinearLayout line=new LinearLayout(c);preview.addView(line);String[] values=row.split("\\|");for(String raw:values){
            String shown=raw.equals("space")?"":raw.equals(KeyboardLayout.SCRIPT)?KeyboardLayout.alphabetLabel(KeyboardLayout.alphabets(Preferences.enabled(c)).get(Math.min(1,KeyboardLayout.alphabets(Preferences.enabled(c)).size()-1))):previewShift&&!previewNumbers?raw.toUpperCase(Locale.ROOT):raw;
            Button key=KeyButton.supports(raw)?new KeyButton(c,raw):Ui.rawButton(c,shown);key.setTextSize(14);key.setPadding(0,0,0,0);key.setMinHeight(0);key.setMinimumHeight(0);key.setMinWidth(0);key.setMinimumWidth(0);key.setIncludeFontPadding(false);key.setFocusable(false);key.setStateListAnimator(null);key.setGravity(Gravity.CENTER);if(key instanceof KeyButton){((KeyButton)key).setIconSize(17);if(raw.equals("⇧"))((KeyButton)key).setShiftState(previewShift,false);}
            key.setContentDescription(raw.equals("space")?"Space":raw.equals("⌫")?"Backspace":raw);key.setOnClickListener(v->previewKey(raw));samples.add(key);
            LayoutParams size=new LayoutParams(0,dp(28),KeyboardLayout.weight(raw,values));size.setMargins(dp(1),dp(1),dp(1),dp(1));line.addView(key,size);
        }}
        paintPreview();
    }
    private void previewKey(String raw){
        KeyboardHaptics.press(c);
        if(raw.equals("⇧")){previewShift=!previewShift;renderPreview();return;}
        if(raw.equals("123")||raw.equals("ABC")){previewNumbers=!previewNumbers;renderPreview();return;}
        if(raw.equals("▦")||raw.equals(KeyboardLayout.SCRIPT))return; // The preview only shows where these keys sit.
        if((mode!=Mode.NEW&&mode!=Mode.RENAME)||!paletteName.hasFocus())return;
        if(raw.equals("↵")){requestFocus();return;}
        int start=Math.max(0,Math.min(paletteName.getSelectionStart(),paletteName.getSelectionEnd())),end=Math.max(start,Math.max(paletteName.getSelectionStart(),paletteName.getSelectionEnd()));
        if(raw.equals("⌫")){if(start==end&&start>0)start=Character.offsetByCodePoints(paletteName.getText(),start,-1);paletteName.getText().delete(start,end);return;}
        String value=raw.equals("space")?" ":previewShift?raw.toUpperCase(Locale.ROOT):raw;paletteName.getText().replace(start,end,value);
    }
    private void load(){
        KeyboardTheme theme=KeyboardTheme.get(c);colors[0]=theme.background;colors[1]=theme.symbol;colors[2]=theme.key;
        layout=KeyboardLayout.effective(Preferences.get(c).getString("layout","QWERTY"),null);appliedLayout=layout;appliedColors=colors.clone();
    }
    private interface Choice{void select(String value);}
    private LinearLayout segments(String[] names,Choice choice){
        LinearLayout row=segmentRow();addSegmentButtons(row,names,choice);return row;
    }
    private LinearLayout segmentRow(){
        LinearLayout row=new LinearLayout(c);row.setBackground(Ui.background(0x224F6666,20,c));
        LayoutParams group=new LayoutParams(-1,-2);group.bottomMargin=dp(6);row.setLayoutParams(group);
        row.setPadding(dp(3),dp(3),dp(3),dp(3));return row;
    }
    private void addSegmentButtons(LinearLayout row,String[] names,Choice choice){
        for(String name:names){
            Button b=Ui.button(c,name);b.setTextSize(12);b.setMinWidth(0);b.setMinimumWidth(0);
            b.setPadding(dp(4),dp(10),dp(4),dp(10));b.setMaxLines(2);
            b.setBreakStrategy(android.graphics.text.LineBreaker.BREAK_STRATEGY_SIMPLE);
            b.setAutoSizeTextTypeUniformWithConfiguration(9,12,1,android.util.TypedValue.COMPLEX_UNIT_SP);
            b.setBackground(Ui.background(Color.TRANSPARENT,18,c));row.addView(b,new LayoutParams(0,-2,1));
            b.setOnClickListener(v->choice.select(name));
        }
    }
    private TextView text(String value,int size){TextView t=Ui.text(c,value,size,Color.WHITE);t.setGravity(Gravity.CENTER_VERTICAL);return t;}
    private void notice(String message){Toast.makeText(c,UiText.text(c,message),Toast.LENGTH_SHORT).show();}
    private int dp(int value){return Ui.dp(c,value);}
    private void recolor(View view,int color){if(view instanceof TextView)((TextView)view).setTextColor(color);if(view instanceof ViewGroup)for(int i=0;i<((ViewGroup)view).getChildCount();i++)recolor(((ViewGroup)view).getChildAt(i),color);}
    private void paintPreview(){preview.setBackground(Ui.background(colors[0],12,c));for(TextView key:samples){key.setTextColor(colors[1]);key.setBackground(Ui.background(colors[2],5,c));}}
    private void refresh(){
        updating=true;setBackground(Ui.background(colors[0],16,c));int foreground=Ui.contrast(colors[0],colors[1]);recolor(this,foreground);paletteName.setHintTextColor(foreground);
        if(sliders[0]!=null)for(int i=0;i<3;i++){int value=(colors[target]>>((2-i)*8))&255;sliders[i].setProgress(value);tintSlider(sliders[i]);values[i].setText(String.valueOf(value));}
        for(int i=0;i<3;i++)brightnessStates[i].sync(colors[i]);
        int level=RGBBrightness.level(colors[target]);brightness.setProgress(level);tintSlider(brightness);brightnessValue.setText(String.valueOf(level));
        int buttonText=Ui.contrast(colors[2],colors[1]);
        for(int i=0;i<parts.getChildCount();i++){Button part=(Button)parts.getChildAt(i);part.setSelected(i==target);part.setBackground(Ui.background(colors[2],20,c));part.setTextColor(buttonText);part.setAlpha(i==target?1f:0.65f);}
        for(int i=0;i<actionOptions.getChildCount();i++){Button action=(Button)actionOptions.getChildAt(i);action.setBackground(Ui.background(colors[2],20,c));action.setTextColor(buttonText);}
        palettesButton.setBackground(Ui.background(colors[2],20,c));palettesButton.setTextColor(buttonText);
        layoutOptions.setBackground(Ui.background((colors[2]&0x00ffffff)|0x33000000,20,c));
        actionOptions.setBackground(null);
        for(int i=0;i<layoutOptions.getChildCount();i++){
            Button option=(Button)layoutOptions.getChildAt(i);
            boolean selected=KeyboardLayout.NAMES[i].equals(layout);
            option.setBackground(Ui.background(selected?colors[2]:Color.TRANSPARENT,22,c));
            option.setTextColor(selected?buttonText:foreground);
        }
        paintPreview();updating=false;previewTheme.accept(KeyboardTheme.fromColors(colors));
    }
    private void tintSlider(SeekBar slider){
        slider.setThumbTintList(ColorStateList.valueOf(Color.WHITE));
        slider.setProgressTintList(ColorStateList.valueOf(colors[1]));
        slider.setProgressBackgroundTintList(ColorStateList.valueOf((colors[1]&0x00ffffff)|0x33000000));
    }
}
