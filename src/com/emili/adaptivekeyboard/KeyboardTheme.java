package com.emili.adaptivekeyboard;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Build;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

final class KeyboardTheme {
    static final int SAND_BACKGROUND=0xffc4bfab,SAND_LETTERS=0xff182834,SAND_BUTTONS=0xffffffff;
    static final int PORCELAIN_BACKGROUND=0xffffffff,PORCELAIN_LETTERS=0xff19283a,PORCELAIN_BUTTONS=0xffe8eff7;
    static final String DAILY="daily-theme", MANUAL_DAY="manual-theme-day";
    static final int[] PINE={0xff788264,0xff482800,0xfff4faec}, GIZA={0xfffbf2c0,0xffb7a34d,0xff2b423a},
        VULKAN={0xff3e3e3c,0xffff5700,0xff39211d}, DUNE={0xff89826f,0xffffffef,0xffc3af94},
        MARS=PaletteContrast.MARS, MONACO=PaletteContrast.MONACO, PETRA=PaletteContrast.PETRA;
    private static final String[] DAILY_PRESETS={"white","porcelain","black","grey","mint","neonblu","pine","giza","vulkan","dune","mars","monaco","petra"};
    final int background,key,symbol,strip;
    KeyboardTheme(int background,int key,int symbol,int strip){this.background=background;this.key=key;this.symbol=symbol;this.strip=strip;}
    /** Colour for hieroglyph icons: the key colour, or the letters when keys blend into the background. */
    int icon(){return PaletteContrast.iconColor(background,key,symbol);}
    static KeyboardTheme fromColors(int[] colors){return new KeyboardTheme(colors[0],colors[2],colors[1],colors[1]);}
    boolean sameColors(KeyboardTheme other){return other!=null&&background==other.background&&key==other.key&&symbol==other.symbol&&strip==other.strip;}
    static boolean isPreference(String key){return "theme".equals(key)||"layout".equals(key)||"custom-background".equals(key)||"custom-letters".equals(key)||"custom-buttons".equals(key)||DAILY.equals(key)||MANUAL_DAY.equals(key)||ColorPaletteStore.KEY.equals(key);}
    static KeyboardTheme get(Context c){return get(c,LocalDate.now());}
    static KeyboardTheme get(Context c,LocalDate date){
        SharedPreferences prefs=Preferences.get(c);
        String name=prefs.getString("theme",null);
        if(name==null){
            // Earlier installs used Sand implicitly until a user saved a different theme.
            boolean previousInstall=prefs.contains("confirmed")||prefs.contains("starter-color-palettes-v1")
                ||prefs.contains("setup-tutorial-version")||prefs.contains("layout")||prefs.contains("vibration");
            name=previousInstall?"white":"dune";
            prefs.edit().putString("theme",name).apply();
        }
        if(prefs.getBoolean(DAILY,false)&&!date.toString().equals(prefs.getString(MANUAL_DAY,""))){
            ColorPaletteLibrary library=ColorPaletteStore.load(c);
            List<ColorPaletteLibrary.Entry> choices=new ArrayList<>();
            for(String preset:DAILY_PRESETS){
                ColorPaletteLibrary.Entry entry=library.find("starter-"+preset);
                if(entry!=null)choices.add(entry);
            }
            if(!choices.isEmpty())return fromColors(choices.get((int)Math.floorMod(date.toEpochDay(),(long)choices.size())).colors());
        }
        if(name.equals("custom"))return new KeyboardTheme(
            prefs.getInt("custom-background",Color.BLACK),prefs.getInt("custom-buttons",Color.rgb(48,48,48)),
            prefs.getInt("custom-letters",Color.WHITE),prefs.getInt("custom-letters",Color.WHITE));
        if(name.equals("black"))return new KeyboardTheme(Color.BLACK,Color.rgb(48,48,48),Color.WHITE,Color.WHITE);
        if(name.equals("grey"))return new KeyboardTheme(Color.rgb(60,64,68),Color.rgb(102,108,113),Color.WHITE,Color.WHITE);
        if(name.equals("mint"))return new KeyboardTheme(0xff213d41,0xff202133,0xff97e2dd,0xff97e2dd);
        if(name.equals("white"))return new KeyboardTheme(SAND_BACKGROUND,SAND_BUTTONS,SAND_LETTERS,SAND_LETTERS);
        if(name.equals("dune"))return fromColors(DUNE);
        return new KeyboardTheme(Ui.INK,Ui.PAPER,Ui.INK,Ui.MINT);
    }
    static BroadcastReceiver watchCalendar(Context context,Runnable refresh){
        IntentFilter filter=new IntentFilter(Intent.ACTION_DATE_CHANGED);
        filter.addAction(Intent.ACTION_TIME_CHANGED);
        filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        BroadcastReceiver receiver=new BroadcastReceiver(){
            @Override public void onReceive(Context c,Intent intent){refresh.run();}
        };
        if(Build.VERSION.SDK_INT>=33)context.registerReceiver(receiver,filter,Context.RECEIVER_NOT_EXPORTED);
        else context.registerReceiver(receiver,filter);
        return receiver;
    }
}

