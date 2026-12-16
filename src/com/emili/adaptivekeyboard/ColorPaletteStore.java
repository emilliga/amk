package com.emili.adaptivekeyboard;

import android.content.Context;
import org.json.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Migrate rc18's unnamed arrays once, retaining their colors and the legacy value. */
final class ColorPaletteStore {
    static final String KEY="named-color-palettes";
    static ColorPaletteLibrary load(Context c){
        boolean migrated=Preferences.get(c).contains(KEY);List<ColorPaletteLibrary.Entry> entries=new ArrayList<>();
        try{
            JSONArray array=new JSONArray(Preferences.get(c).getString(migrated?KEY:"saved-palettes","[]"));
            for(int i=0;i<array.length();i++)try{
                JSONObject item=migrated?array.getJSONObject(i):null;JSONArray colors=migrated?item.getJSONArray("colors"):array.getJSONArray(i);
                if(colors.length()!=3)continue;
                String id=migrated?item.getString("id"):UUID.nameUUIDFromBytes((i+":"+colors.toString()).getBytes(StandardCharsets.UTF_8)).toString();
                String name=migrated?item.getString("name"):UiText.text(c,"Saved Themes")+" "+(i+1);
                entries.add(new ColorPaletteLibrary.Entry(id,name,new int[]{colors.getInt(0),colors.getInt(1),colors.getInt(2)}));
            }catch(JSONException|IllegalArgumentException ignored){} // One damaged record must not hide the others.
        }catch(JSONException ignored){}
        boolean seeded=Preferences.get(c).getBoolean("starter-color-palettes-v1",false);
        if(!seeded){
            String[] names={"Black","White","Grey","Mint"}; // Legacy IDs are retained below.
            int[][] defaults={{0xff000000,0xffffffff,0xff303030},{0xffc4bfab,0xff182834,0xffffffff},{0xff3c4044,0xffffffff,0xff666c71},{0xff213d41,0xff97e2dd,0xff202133}};
            for(int i=0;i<names.length&&entries.size()<ColorPaletteLibrary.LIMIT;i++){
                boolean exists=false;for(ColorPaletteLibrary.Entry entry:entries)if(entry.name.equalsIgnoreCase(names[i]))exists=true;
                if(!exists)entries.add(new ColorPaletteLibrary.Entry("starter-"+names[i].toLowerCase(Locale.ROOT),names[i],defaults[i]));
            }
        }
        boolean upgraded=Preferences.get(c).getBoolean("porcelain-palette-v1",false);
        if(!upgraded){
            for(int i=0;i<entries.size();i++){
                ColorPaletteLibrary.Entry e=entries.get(i);
                if(e.id.equals("starter-white")&&e.name.equals("White")){
                    int[] colors=e.colors();
                    if(Arrays.equals(colors,new int[]{0xfff6f7f1,0xff182834,0xffffffff}))
                        colors=new int[]{KeyboardTheme.SAND_BACKGROUND,KeyboardTheme.SAND_LETTERS,KeyboardTheme.SAND_BUTTONS};
                    entries.set(i,new ColorPaletteLibrary.Entry(e.id,"Camel",colors));
                }
            }
            if(entries.stream().noneMatch(e->e.id.equals("starter-porcelain")))
                entries.add(new ColorPaletteLibrary.Entry("starter-porcelain","Porcelain",new int[]{KeyboardTheme.PORCELAIN_BACKGROUND,KeyboardTheme.PORCELAIN_LETTERS,KeyboardTheme.PORCELAIN_BUTTONS}));
        }
        boolean addedLaunchColors=Preferences.get(c).getBoolean("launch-color-palettes-v1",false);
        if(!addedLaunchColors){
            addPreset(entries,"starter-neonblu","Neonblu",new int[]{0xff000000,0xff00eae4,0xff2a2a46});
            addPreset(entries,"starter-pine","Pine",KeyboardTheme.PINE);
        }
        boolean addedReferenceColors=Preferences.get(c).getBoolean("reference-color-palettes-v1",false);
        if(!addedReferenceColors){
            for(int i=0;i<entries.size();i++){
                ColorPaletteLibrary.Entry entry=entries.get(i);
                if(entry.id.equals("starter-pine")&&entry.name.equals("Pine")&&Arrays.equals(entry.colors(),new int[]{0xff718a6d,0xff402508,0xffffffff}))
                    entries.set(i,new ColorPaletteLibrary.Entry(entry.id,entry.name,KeyboardTheme.PINE));
            }
            addPreset(entries,"starter-giza","Giza",KeyboardTheme.GIZA);
            addPreset(entries,"starter-vulkan","Vulkan",KeyboardTheme.VULKAN);
            addPreset(entries,"starter-dune","Dune",KeyboardTheme.DUNE);
        }
        // P6 item 11: Mars and Monaco, added once for existing installs too.
        boolean addedMarsMonaco=Preferences.get(c).getBoolean("mars-monaco-palettes-v1",false);
        if(!addedMarsMonaco){
            addPreset(entries,"starter-mars","Mars",KeyboardTheme.MARS);
            addPreset(entries,"starter-monaco","Monaco",KeyboardTheme.MONACO);
        }
        // Owner, 28 Nov 2026: Monaco becomes two dark blues with gold letters, Sand is renamed Camel, and Petra is added.
        boolean rc41=Preferences.get(c).getBoolean("rc41-palettes-v1",false);
        if(!rc41){
            for(int i=0;i<entries.size();i++){
                ColorPaletteLibrary.Entry e=entries.get(i);
                if(e.id.equals("starter-monaco")&&Arrays.equals(e.colors(),PaletteContrast.MONACO_V1))entries.set(i,new ColorPaletteLibrary.Entry(e.id,e.name,KeyboardTheme.MONACO));
                if(e.id.equals("starter-white")&&e.name.equals("Sand")&&entries.stream().noneMatch(o->o.name.equalsIgnoreCase("Camel")))entries.set(i,new ColorPaletteLibrary.Entry(e.id,"Camel",e.colors()));
            }
            addPreset(entries,"starter-petra","Petra",KeyboardTheme.PETRA);
        }
        boolean renamed=false;
        for(int i=0;i<entries.size();i++){
            ColorPaletteLibrary.Entry e=entries.get(i);List<String> others=new ArrayList<>();for(ColorPaletteLibrary.Entry o:entries)if(o!=e)others.add(o.name);
            String name=ColorPaletteLibrary.sandName(e.name,others);
            if(!name.equals(e.name)){entries.set(i,new ColorPaletteLibrary.Entry(e.id,name,e.colors()));renamed=true;}
        }
        ColorPaletteLibrary result=new ColorPaletteLibrary(entries);
        if(!migrated||!seeded||!upgraded||!addedLaunchColors||!addedReferenceColors||!addedMarsMonaco||!rc41||renamed)write(c,result,true);
        return result;
    }
    private static void addPreset(List<ColorPaletteLibrary.Entry> entries,String id,String name,int[] colors){
        if(entries.stream().noneMatch(entry->entry.id.equals(id)||entry.name.equalsIgnoreCase(name)))entries.add(new ColorPaletteLibrary.Entry(id,name,colors));
    }
    static void write(Context c,ColorPaletteLibrary library){write(c,library,false);}
    private static void write(Context c,ColorPaletteLibrary library,boolean migrate){
        JSONArray values=new JSONArray();try{for(ColorPaletteLibrary.Entry e:library.entries()){JSONArray colors=new JSONArray();for(int color:e.colors())colors.put(color);values.put(new JSONObject().put("id",e.id).put("name",e.name).put("colors",colors));}}
        catch(JSONException impossible){throw new IllegalStateException(impossible);}
        android.content.SharedPreferences.Editor edit=Preferences.get(c).edit().putString(KEY,values.toString());
        if(migrate)edit.putBoolean("porcelain-palette-v1",true).putBoolean("starter-color-palettes-v1",true).putBoolean("launch-color-palettes-v1",true).putBoolean("reference-color-palettes-v1",true).putBoolean("mars-monaco-palettes-v1",true).putBoolean("rc41-palettes-v1",true);
        if(!edit.commit())throw new IllegalStateException("Could not save colors. Try again.");
    }
}
