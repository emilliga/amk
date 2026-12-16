package com.emili.adaptivekeyboard;

import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Runs against a disposable emulator/preview install; restores every preference it touches. */
public final class AndroidFeaturesTest extends Instrumentation {
    int checks;boolean imeOnly,landscapeOnly,fallbackOnly,previewOnly,rc32Only,rc33Only;
    void check(boolean value,String message){checks++;if(!value)throw new AssertionError(message);}
    public void onCreate(Bundle args){super.onCreate(args);previewOnly=args!=null&&"true".equals(args.getString("preview-only"));imeOnly=args!=null&&"true".equals(args.getString("ime-only"));landscapeOnly=args!=null&&"true".equals(args.getString("landscape-only"));fallbackOnly=args!=null&&"true".equals(args.getString("fallback-only"));rc32Only=args!=null&&"true".equals(args.getString("rc32-only"));rc33Only=args!=null&&"true".equals(args.getString("rc33-only"));start();}
    public void onStart(){
        Context c=getTargetContext();SharedPreferences prefs=Preferences.get(c);Map<String,?> before=prefs.getAll();Bundle result=new Bundle();
        try{
            if(rc33Only){verifyRc33(c,prefs);result.putString("stream","AMK Android rc33: "+checks+" checks passed\n");finish(Activity.RESULT_OK,result);return;}
            if(rc32Only){verifyRc32(c,prefs);result.putString("stream","AMK Android rc32: "+checks+" checks passed\n");finish(Activity.RESULT_OK,result);return;}
            if(previewOnly){previewMenu(c,prefs);result.putString("stream","AMK menu proposal captured; production menu unchanged.\n");finish(Activity.RESULT_OK,result);return;}
            if(fallbackOnly){verifyFallback(c,prefs);result.putString("stream","AMK live origin: "+checks+" checks passed\n");finish(Activity.RESULT_OK,result);return;}
            if(landscapeOnly){verifyLandscape(c,prefs);result.putString("stream","AMK landscape: "+checks+" checks passed\n");finish(Activity.RESULT_OK,result);return;}
            if(imeOnly){verifyIme(c,prefs);result.putString("stream","AMK Android IME: "+checks+" checks passed\n");finish(Activity.RESULT_OK,result);return;}
            verifyOnlineParser();
            // Rebuild only regeneratable aggregate caches to exercise the installed asset path.
            java.io.File directory=new java.io.File(c.getFilesDir(),"language-packs");java.io.File[] caches=directory.listFiles();
            if(caches!=null)for(java.io.File file:caches)if(file.getName().matches("combined-[a-f0-9]+\\.sqlite")&&!file.delete())throw new AssertionError("Could not clear generated aggregate fixture");
            DictionaryStore.requestRetry();
            List<EmojiLibrary.Entry> all=EmojiLibrary.entries(c);check(all.size()>3000,"complete emoji catalog");
            String[] queries={"smile","sonrisa","sourire","lächeln","sorriso","mosoly","gülümseme"};
            for(String query:queries)check(!EmojiLibrary.search(c,query,-1).isEmpty(),"localized emoji search: "+query);
            check(EmojiLibrary.search(c,"no-such-emoji-892714",-1).isEmpty(),"empty search results");
            check(EmojiLibrary.search(c,"face happy",-1).stream().allMatch(e->e.keywords.contains("face")&&e.keywords.contains("happy")),"all search tokens required");
            prefs.edit().remove("recent-emojis").remove("favorite-words").apply();
            check(EmojiLibrary.recent(c).isEmpty(),"fresh recents empty");
            for(int i=0;i<45;i++)EmojiLibrary.remember(c,all.get(i).value);
            check(EmojiLibrary.recent(c).size()==36,"recents bounded at 36");
            String joined="👨‍👩‍👧‍👦";EmojiLibrary.remember(c,joined);EmojiLibrary.remember(c,joined);
            check(EmojiLibrary.recent(c).get(0).value.equals(joined),"joined emoji preserved and moved to first");
            check(EmojiLibrary.recent(c).stream().filter(e->e.value.equals(joined)).count()==1,"recents deduplicated");
            SavedWords.toggle(c,"es","niño");check(SavedWords.contains(c,"es","niño"),"favorite persists with language and accents");
            check(!SavedWords.contains(c,"en","niño"),"favorite language identity");SavedWords.toggle(c,"es","niño");check(!SavedWords.contains(c,"es","niño"),"favorite removal");
            check(KeyboardLayout.rows("QWERTZ")[0].equals("qwertzuiop"),"QWERTZ letters");check(KeyboardLayout.rows("AZERTY")[1].equals("qsdfghjklm"),"AZERTY second row");
            runOnMainSync(()->{
                prefs.edit().remove("theme").remove("confirmed").remove("starter-color-palettes-v1").remove("setup-tutorial-version").remove("layout").remove("vibration").putBoolean(KeyboardTheme.DAILY,false).apply();
                check(KeyboardTheme.get(c).sameColors(KeyboardTheme.fromColors(KeyboardTheme.DUNE)),"fresh install defaults to Dune");
                prefs.edit().remove("theme").putBoolean("confirmed",true).apply();
                check(KeyboardTheme.get(c).background==KeyboardTheme.SAND_BACKGROUND,"existing implicit Sand is preserved on upgrade");
                prefs.edit().putString("theme","black").putString("layout","QWERTY").putBoolean("vibration",false).apply();
                check(!KeyboardHaptics.press(c)&&!KeyboardHaptics.wordDetails(c),"off switch suppresses typing and detail pulses");
                KeyboardAppearance editor=new KeyboardAppearance(c,()->{});
                int width=Ui.dp(c,320);editor.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));editor.layout(0,0,width,editor.getMeasuredHeight());
                for(String code:new String[]{"en","es","de","fr","it","hu","pt","tr"}){
                    Context locale=localized(c,code);android.content.res.Configuration cfg=new android.content.res.Configuration(locale.getResources().getConfiguration());cfg.fontScale=1.5f;
                    KeyboardAppearance translated=new KeyboardAppearance(locale.createConfigurationContext(cfg),()->{});
                    translated.measure(View.MeasureSpec.makeMeasureSpec(Ui.dp(c,280),View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));translated.layout(0,0,Ui.dp(c,280),translated.getMeasuredHeight());
                    for(int i=0;i<3;i++){TextView part=(TextView)translated.parts.getChildAt(i);check(part.getLayout()!=null&&part.getLayout().getLineCount()<=2,"translated appearance label fits: "+code);check(part.getHeight()>=part.getLayout().getHeight()+part.getCompoundPaddingTop()+part.getCompoundPaddingBottom(),"translated appearance label height: "+code);}
                    View brightnessRow=translated.channels.getChildAt(3);check(brightnessRow.getWidth()>0&&translated.brightness.getWidth()>Ui.dp(c,80),"linked brightness remains usable with large localized text: "+code);
                    int[] finished={0};TutorialScreen tutorial=new TutorialScreen(locale,()->finished[0]++);tutorial.performClick();tutorial.performClick();check(finished[0]==1,"tutorial skip completes once: "+code);
                }
                prefs.edit().putString("theme","custom").putInt("custom-background",0xff234d63).putInt("custom-letters",0xffb5dfc5).putInt("custom-buttons",0xff30172e).putInt("en",1).putInt("es",1).putBoolean("confirmed",true).apply();
                for(String language:new String[]{"en","es","hu"})for(long time:new long[]{1400,4000,5500,6400,8400,10300,11300,13000,14300,16000,18000,19400,22000,27000,30000,32000,35000,37000,40000,42000}){
                    TutorialScreen demo=new TutorialScreen(localized(c,language),()->{});demo.measure(View.MeasureSpec.makeMeasureSpec(720,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1240,View.MeasureSpec.EXACTLY));demo.layout(0,0,720,1240);
                    android.graphics.Bitmap frame=android.graphics.Bitmap.createBitmap(720,1240,android.graphics.Bitmap.Config.ARGB_8888);demo.drawPreviewFrame(new android.graphics.Canvas(frame),time);
                    try(java.io.FileOutputStream out=new java.io.FileOutputStream(new java.io.File(c.getExternalFilesDir(null),"tutorial-"+language+"-"+time+".png"))){frame.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out);}catch(java.io.IOException error){throw new AssertionError(error);}finally{frame.recycle();}
                }
                prefs.edit().putString("theme","black").apply();
                TutorialScreen replayDemo=new TutorialScreen(c,()->{});replayDemo.layout(0,0,720,1440);
                android.graphics.Bitmap endFrame=android.graphics.Bitmap.createBitmap(720,1440,android.graphics.Bitmap.Config.ARGB_8888);
                replayDemo.drawFrame(new android.graphics.Canvas(endFrame),TutorialScreen.END);check(replayDemo.replay.getVisibility()==View.VISIBLE,"end retains Replay choice");check(TutorialScreen.END==34000,"tutorial omits the four-second Favorites/swipe section");
                replayDemo.seekTo(13000);replayDemo.drawFrame(new android.graphics.Canvas(endFrame),13000);check(replayDemo.timeline.getProgress()==13000&&replayDemo.replay.getVisibility()==View.GONE,"scrubbing back from end resumes earlier section");
                replayDemo.seekTo(-1);check(replayDemo.timeline.getProgress()==0,"scrubber clamps before start");replayDemo.seekTo(TutorialScreen.END+1);check(replayDemo.timeline.getProgress()==TutorialScreen.END,"scrubber clamps after end");
                replayDemo.replay.performClick();check(replayDemo.replay.getVisibility()==View.GONE,"Replay restarts without completing setup");endFrame.recycle();
                check(editor.paletteName.getShowSoftInputOnFocus(),"palette field permits actual keyboard");
                check(editor.parts.getChildCount()==3,"RGB editor has background, letters and buttons");
                check(editor.channels.getChildCount()==4,"fourth brightness row follows RGB");
                check(editor.sliders[0].getProgressTintList().getDefaultColor()==editor.colors[1]&&editor.sliders[0].getThumbTintList().getDefaultColor()==Color.WHITE,"RGB sliders use the letter color and white thumbs");
                check(((TextView)editor.getChildAt(editor.getChildCount()-2)).getText().toString().equals(UiText.text(c,"Vibrate on keypress"))&&((TextView)editor.getChildAt(editor.getChildCount()-1)).getText().toString().equals(UiText.text(c,"Change theme daily")),"daily theme follows vibration");
                editor.colors[0]=0xff804020;click(editor,"Background");editor.changeBrightness(64);
                check(editor.colors[0]==0xff402010&&editor.sliders[0].getProgress()==64&&editor.sliders[1].getProgress()==32&&editor.sliders[2].getProgress()==16,"linked slider synchronizes RGB and preview draft");
                android.graphics.Bitmap brightnessFrame=android.graphics.Bitmap.createBitmap(editor.getWidth(),editor.getHeight(),android.graphics.Bitmap.Config.ARGB_8888);editor.draw(new android.graphics.Canvas(brightnessFrame));
                try(java.io.FileOutputStream out=new java.io.FileOutputStream(new java.io.File(c.getExternalFilesDir(null),"brightness-rc29.png"))){brightnessFrame.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out);}catch(java.io.IOException error){throw new AssertionError(error);}finally{brightnessFrame.recycle();}
                editor.brightness.onKeyDown(KeyEvent.KEYCODE_DPAD_RIGHT,new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_RIGHT));check(RGBBrightness.level(editor.colors[0])>64&&editor.brightness.getProgress()==RGBBrightness.level(editor.colors[0]),"user brightness event updates draft and all controls");
                editor.changeBrightness(0);editor.changeBrightness(128);check(editor.colors[0]==0xff804020,"editor restores hue after black");
                editor.sliders[1].onKeyDown(KeyEvent.KEYCODE_DPAD_RIGHT,new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_RIGHT));int manual=editor.colors[0];editor.changeBrightness(255);
                RGBBrightness expected=new RGBBrightness();expected.sync(manual);check(editor.colors[0]==expected.adjust(255),"manual RGB input resets the linked ratio");
                click(editor,"Letters");int background=editor.colors[0];editor.changeBrightness(80);check(editor.colors[0]==background&&RGBBrightness.level(editor.colors[1])==80,"brightness only edits selected component");
                click(editor,"Cancel");check(editor.colors[0]==Color.BLACK&&editor.brightness.getProgress()==RGBBrightness.level(editor.colors[1]),"Cancel restores saved colors and brightness");
                click(editor,"Buttons");editor.changeBrightness(96);click(editor,"Save");
                check(find(editor,UiText.text(c,"Save as"))!=null&&KeyboardTheme.get(c).key!=editor.colors[2],"Save offers distinct actions before applying the draft");
                click(editor,"Apply colors");KeyboardAppearance restored=new KeyboardAppearance(c,()->{});check(restored.colors[2]==editor.colors[2],"linked color survives applying and reopening");
                prefs.edit().putString("theme","black").apply();click(editor,"Cancel");click(editor,"Background");
                for(String code:new String[]{"en","es","de","fr","it","hu","pt","tr"})check(!UiText.text(localized(c,code),"Brightness").isEmpty(),"brightness label localized: "+code);
                check(editor.preview.getChildCount()==4,"four-row keyboard color sample restored");
                check(editor.paletteName.getVisibility()==View.GONE,"palette name field hidden until Rename");
                check(KeyButton.supports("𓅓")&&KeyButton.supports("𓆑"),"real hieroglyph variants use the bundled font renderer");
                check(editor.palettesButton.getCurrentTextColor()==editor.colors[1],"Saved Themes uses selected letter color");
                check(((android.graphics.drawable.GradientDrawable)editor.palettesButton.getBackground()).getColor().getDefaultColor()==((android.graphics.drawable.GradientDrawable)editor.actionOptions.getChildAt(0).getBackground()).getColor().getDefaultColor(),"Saved Themes matches Save/Cancel buttons");
                check(c.checkCallingOrSelfPermission("android.permission.VIBRATE")==android.content.pm.PackageManager.PERMISSION_GRANTED,"VIBRATE normal permission packaged");
                check(KeyButton.supports("𓂀"),"Eye of Horus uses a drawn monochrome icon");
                {// rc40 ANR regression (27 Nov 2026): while a download holds the pack lock, what the keyboard and setup call on the main thread must not wait for it.
                    java.util.concurrent.CountDownLatch held=new java.util.concurrent.CountDownLatch(1);Thread download=new Thread(()->{synchronized(LanguagePacks.PACK_LOCK){held.countDown();try{Thread.sleep(3000);}catch(InterruptedException ignored){}}});download.start();
                    try{held.await();}catch(InterruptedException e){throw new AssertionError(e);}long began=System.nanoTime();
                    LanguagePacks.updateOutdated(c,r->{});LanguagePacks.offered(c,"es");LanguagePacks.installed(c,"es");LanguagePacks.outdated(c,"es");LanguagePacks.size(c,"es");
                    check((System.nanoTime()-began)/1_000_000<500,"main-thread pack calls do not wait for a running download");download.interrupt();
                }
                check(UiText.text(localized(c,"es"),"Favorites").equals("Favoritos"),"Favorites localized");check(UiText.text(localized(c,"es"),"Tap the owl to translate the whole phrase").equals("Toca el búho para traducir toda la frase"),"whole-phrase owl caption localized");
                check(UiText.text(localized(c,"ru"),"Cancel").equals("Отмена")&&UiText.text(localized(c,"pl"),"Cancel").equals("Anuluj")&&UiText.text(localized(c,"nl"),"Cancel").equals("Annuleren")&&UiText.text(localized(c,"cs"),"Cancel").equals("Zrušit"),"P6 item 13: Russian, Polish, Dutch and Czech menus");check(UiText.text(localized(c,"sv"),"Cancel").equals("Cancel"),"unsupported UI languages fall back to English");
                click(editor,"QWERTZ");check(prefs.getString("layout","").equals("QWERTY"),"layout draft before save");click(editor,"Save");click(editor,"Apply colors");check(prefs.getString("layout","").equals("QWERTZ"),"Apply colors persists layout");
                click(editor,"AZERTY");editor.sliders[0].setProgress(90);click(editor,"Cancel");check(prefs.getString("layout","").equals("QWERTZ"),"Cancel restores saved layout");check(KeyboardTheme.get(c).background==Color.BLACK,"Cancel preserves saved colors");
                int paletteCount=ColorPaletteStore.load(c).entries().size();click(editor,"Save");click(editor,"Apply colors");check(ColorPaletteStore.load(c).entries().size()==paletteCount,"Apply colors never adds an unnamed palette");
                click(editor,"Save");click(editor,"Save as");check(editor.paletteName.getVisibility()==View.VISIBLE&&editor.layoutOptions.getVisibility()==View.GONE,"Save as uses the existing height slot for naming");
                editor.paletteName.setText("Ocean test");click(editor,"Save");check(ColorPaletteStore.load(c).entries().size()==paletteCount+1,"Save as adds a user-named palette");
                editor.nameNewPalette();editor.paletteName.setText("Ocean   test");click(editor,"Save");check(ColorPaletteStore.load(c).entries().size()==paletteCount+1,"normalized duplicate name cannot overwrite another palette");click(editor,"Cancel");
                ColorPaletteLibrary.Entry ocean=ColorPaletteStore.load(c).entries().stream().filter(entry->entry.name.equals("Ocean test")).findFirst().get();
                editor.editPalette(ocean);editor.colors[0]=0xff264578;click(editor,"Save");
                check(ColorPaletteStore.load(c).find(ocean.id).colors()[0]==0xff264578&&ColorPaletteStore.load(c).entries().size()==paletteCount+1,"editing changes the saved palette in place");
                prefs.edit().putString("theme","black").apply();editor.applyPalette(ColorPaletteStore.load(c).find(ocean.id));
                check(KeyboardTheme.get(c).background==0xff264578&&find(editor,UiText.text(c,"Save as"))==null,"choosing saved colors applies immediately");
                check(((Button)editor.actionOptions.getChildAt(1)).getText().toString().equals(UiText.text(c,"Save")),"Save is on the right");
                check(editor.indexOfChild(editor.palettesButton)<editor.indexOfChild(editor.actionOptions),"Saved Themes above Cancel and Save");
                ColorPaletteLibrary full=ColorPaletteStore.load(c);while(full.entries().size()<ColorPaletteLibrary.LIMIT)full.save("Fixture "+full.entries().size(),new int[]{1,2,3});ColorPaletteStore.write(c,full);
                editor.colors[0]=0xff123456;click(editor,"Save");click(editor,"Apply colors");check(KeyboardTheme.get(c).background==0xff123456,"Apply colors works when library is full");
                prefs.edit().putString("theme","white").apply();check(KeyboardTheme.get(c).background==0xffc4bfab,"legacy White selection keeps the Sand background");
                check(KeyButton.supports("←")&&KeyButton.supports("△"),"back arrow and pyramid use drawn symbol renderer");
                // Localized editorial etymology is independent of enabled learning languages.
                Context spanish=localized(c,"es");prefs.edit().putInt("de",1).putInt("en",0).putBoolean("confirmed",true).apply();
                String note=UiText.origin(spanish,"en","hello","fallback");check(!note.isEmpty(),"phone-language note available");check(UiText.language(spanish).equals("es"),"display language follows phone");check(UiText.text(spanish,"Favorite words").equals("Palabras favoritas"),"new UI localized");
            });
            prefs.edit().remove("named-color-palettes").putBoolean("starter-color-palettes-v1",true).putBoolean("porcelain-palette-v1",true).putBoolean("launch-color-palettes-v1",true).putBoolean("reference-color-palettes-v1",true).putBoolean("mars-monaco-palettes-v1",true).putBoolean("rc41-palettes-v1",true).putString("saved-palettes","[[1,2,3],[4,5,6]]").commit();
            ColorPaletteLibrary migrated=ColorPaletteStore.load(c);check(migrated.entries().size()==2,"legacy arrays migrate without loss");String firstId=migrated.entries().get(0).id;
            migrated.rename(firstId,"Ocean");ColorPaletteStore.write(c,migrated);check(ColorPaletteStore.load(c).find(firstId).name.equals("Ocean"),"renamed palette survives reload");
            migrated.delete(firstId);ColorPaletteStore.write(c,migrated);check(ColorPaletteStore.load(c).entries().size()==1&&ColorPaletteStore.load(c).find(firstId)==null,"deleted legacy palette stays deleted after reload");
            prefs.edit().remove("named-color-palettes").remove("saved-palettes").remove("starter-color-palettes-v1").remove("porcelain-palette-v1").remove("launch-color-palettes-v1").remove("reference-color-palettes-v1").remove("mars-monaco-palettes-v1").remove("rc41-palettes-v1").commit();
            ColorPaletteLibrary starters=ColorPaletteStore.load(c);check(starters.entries().size()==13,"thirteen starter themes");
            ColorPaletteLibrary.Entry sand=starters.find("starter-white"),porcelain=starters.find("starter-porcelain");
            check(sand.name.equals("Camel")&&Arrays.equals(sand.colors(),new int[]{0xffc4bfab,0xff182834,0xffffffff}),"legacy White ID is now named Camel (owner, 28 Nov 2026) with the Sand colors");
            check(porcelain.name.equals("Porcelain")&&Arrays.equals(porcelain.colors(),new int[]{0xffffffff,0xff19283a,0xffe8eff7}),"Porcelain matches iOS");
            check(Arrays.equals(starters.find("starter-neonblu").colors(),new int[]{0xff000000,0xff00eae4,0xff2a2a46}),"Neonblu matches the reference colors");
            check(Arrays.equals(starters.find("starter-pine").colors(),new int[]{0xff788264,0xff482800,0xfff4faec}),"Pine matches the updated reference colors");
            check(Arrays.equals(starters.find("starter-giza").colors(),new int[]{0xfffbf2c0,0xffb7a34d,0xff2b423a}),"Giza matches the reference colors");
            check(Arrays.equals(starters.find("starter-vulkan").colors(),new int[]{0xff3e3e3c,0xffff5700,0xff39211d}),"Vulkan matches the reference colors");
            check(Arrays.equals(starters.find("starter-mars").colors(),PaletteContrast.MARS)&&starters.find("starter-mars").name.equals("Mars"),"Mars is a starter theme (P6 item 11)");
            check(Arrays.equals(starters.find("starter-monaco").colors(),PaletteContrast.MONACO)&&starters.find("starter-monaco").name.equals("Monaco"),"Monaco is a starter theme (P6 item 11)");
            check(Arrays.equals(starters.find("starter-petra").colors(),PaletteContrast.PETRA)&&starters.find("starter-petra").name.equals("Petra"),"Petra is a starter theme (owner, 28 Nov 2026)");
            check(Arrays.equals(starters.find("starter-dune").colors(),new int[]{0xff89826f,0xffffffef,0xffc3af94}),"Dune matches the reference colors");
            java.time.LocalDate first=java.time.LocalDate.ofEpochDay(0);
            prefs.edit().putBoolean(KeyboardTheme.DAILY,true).remove(KeyboardTheme.MANUAL_DAY).commit();
            check(KeyboardTheme.get(c,first).background==KeyboardTheme.SAND_BACKGROUND&&KeyboardTheme.get(c,first.plusDays(1)).background==KeyboardTheme.PORCELAIN_BACKGROUND,"preset rotation is deterministic and follows the local date");
            prefs.edit().putString("theme","black").putString(KeyboardTheme.MANUAL_DAY,first.toString()).commit();
            check(KeyboardTheme.get(c,first).background==Color.BLACK&&KeyboardTheme.get(c,first.plusDays(1)).background==KeyboardTheme.PORCELAIN_BACKGROUND,"manual selection takes effect today and rotation resumes tomorrow");
            prefs.edit().putBoolean(KeyboardTheme.DAILY,false).commit();
            check(KeyboardTheme.get(c,first.plusDays(1)).background==Color.BLACK,"disabling rotation restores the manual theme");
            ColorPaletteLibrary.Entry mint=starters.find("starter-mint");check(mint.colors()[0]==0xff213d41&&mint.colors()[1]==0xff97e2dd&&mint.colors()[2]==0xff202133,"screenshot Mint colors");
            starters.update(mint.id,"Sea glass",new int[]{1,2,3});ColorPaletteStore.write(c,starters);check(ColorPaletteStore.load(c).find(mint.id).name.equals("Sea glass"),"starter can be renamed and recolored");
            starters.delete(mint.id);ColorPaletteStore.write(c,starters);check(ColorPaletteStore.load(c).find(mint.id)==null,"deleted starter is never reinserted");
            DictionaryStore dictionary=new DictionaryStore();check(dictionary.open(c),"shared fallback opens without optional packs");
            Set<String> enabled=new LinkedHashSet<>(Arrays.asList("en","es","de","fr","it","hu","pt","tr"));
            Set<String> englishGerman=new LinkedHashSet<>(Arrays.asList("en","de"));
            check(dictionary.hasCommonSpelling("fall",englishGerman),"the bundled pack accepts lowercase English fall");
            check(!dictionary.hasCommonSpelling("fall",Collections.singleton("de")),"the German noun still requires a capital");
            check(SuggestionRanking.top(dictionary.suggest("we may fall",englishGerman),"fall").get(0).word.equals("fall"),"bundled English and German suggestions prefer typed lowercase fall");
            for(String form:new String[]{"encanta","encantan","gusta","gustan","interesa","interesan","fascina","fascinan","me encanta","me encantan","me gusta","me gustan"}){
                List<DictionaryStore.Meaning> forms=dictionary.translate(form,"es",enabled,null);check(!forms.isEmpty(),"preference form: "+form);
                for(String code:enabled)check(forms.get(0).words.get(code)!=null&&!forms.get(0).words.get(code).isEmpty(),"preference equivalent "+form+" / "+code);
            }
            check(dictionary.conversation.priority(new DictionaryStore.Meaning("en","please","amk:es-gustan","please"),"please","","")==-100,"Spanish finite-form default cannot displace unrelated English please");
            List<DictionaryStore.Meaning> up=dictionary.translate("up","en",enabled,null);check(!up.isEmpty()&&up.get(0).words.get("es").contains("arriba"),"everyday up default");
            List<DictionaryStore.Meaning> simple=dictionary.translate("simplified","en",enabled,null);check(simple.stream().anyMatch(m->m.words.get("hu").contains("egyszerűsített")&&m.words.get("tr").contains("basitleştirilmiş")),"shared simplified repairs");
            List<DictionaryStore.Meaning> immerse=dictionary.translate("immerse","en",enabled,null);check(immerse.stream().anyMatch(m->m.words.get("hu").contains("merít")&&m.words.get("tr").contains("batırmak")),"missing Hungarian/Turkish literal immerse");
            check("es".equals(dictionary.languageOf("enchilada",enabled)),"enchilada prefers Spanish");
            List<DictionaryStore.Meaning> went=dictionary.translate("fuimos","es",enabled,null);
            check(went.stream().anyMatch(m->m.english.endsWith(" of ir")&&m.translationInput.equals("we went")),"fuimos retains first-person plural went sense");
            check(went.stream().anyMatch(m->m.english.endsWith(" of ser")&&m.translationInput.equals("we were")),"fuimos retains distinct were sense");
            check(dictionary.translate("estamos","es",enabled,null).stream().anyMatch(m->m.translationInput.equals("we are")),"estamos translates conjugated meaning, not infinitive");
            List<DictionaryStore.Meaning> op=dictionary.translate("OP","de",enabled,null);
            check(op.stream().anyMatch(m->m.english.contains("Operationssaal")),"German OP has an operating-room definition");
            check(op.stream().anyMatch(m->m.translationInput.equals("Operation")),"German OP expansion enters translation instead of opaque acronym");
            List<DictionaryStore.Etymology> singular=dictionary.etymologies("es","palabra"),plural=dictionary.etymologies("es","palabras");
            check(!singular.isEmpty(),"palabra has source etymology");check(!plural.isEmpty()&&plural.get(0).text.equals(singular.get(0).text),"palabras inherits attested palabra etymology");
            check(dictionary.etymologies("es","zzzz-unattested-plurals").isEmpty(),"unknown forms never invent etymology");
            Set<String> sharedLanguages=new LinkedHashSet<>(Arrays.asList("es","pt","en","fr"));
            for(String word:new String[]{"retas","chat","world","casa"})for(String chosen:new String[]{"es","pt","en","fr"}){
                List<DictionaryStore.Meaning> values=dictionary.translate(word,chosen,sharedLanguages,null);
                check(values.stream().allMatch(m->chosen.equals(m.source)),"selected source preserved: "+word+" / "+chosen);
                check(values.stream().allMatch(m->m.languages.size()==1&&m.languages.contains(chosen)),"selected source label consistent: "+word+" / "+chosen);
            }
            List<DictionaryStore.Meaning> englishWorld=dictionary.translate("world","en",sharedLanguages,null);check(!englishWorld.isEmpty(),"locked-sense fixture exists");
            check(dictionary.translate("world","es",sharedLanguages,null,"","",englishWorld.get(0).id).stream().allMatch(m->"es".equals(m.source)),"locked sense cannot change selected source language");
            dictionary.close();
            verifyWordDictionary(c);
            verifySetup(c,prefs);
            verifyIme(c,prefs);
            result.putString("stream","AMK Android features: "+checks+" checks passed\n");finish(Activity.RESULT_OK,result);
        }catch(Throwable error){result.putString("stream",android.util.Log.getStackTraceString(error));finish(Activity.RESULT_CANCELED,result);}
        finally{SharedPreferences.Editor restore=prefs.edit().clear();for(Map.Entry<String,?> e:before.entrySet()){Object v=e.getValue();if(v instanceof String)restore.putString(e.getKey(),(String)v);else if(v instanceof Integer)restore.putInt(e.getKey(),(Integer)v);else if(v instanceof Boolean)restore.putBoolean(e.getKey(),(Boolean)v);else if(v instanceof Long)restore.putLong(e.getKey(),(Long)v);else if(v instanceof Float)restore.putFloat(e.getKey(),(Float)v);}restore.commit();}
    }
    private void verifyWordDictionary(Context c)throws Exception{
        DictionaryStore dictionary=new DictionaryStore();check(dictionary.open(c),"expanded common dictionary opens");Set<String> enabled=new LinkedHashSet<>(Arrays.asList("es","en","de"));
        try{
            long started=android.os.SystemClock.elapsedRealtimeNanos();for(int i=0;i<20;i++)dictionary.translate("mejor","es",enabled,null,"es mejor","",null);
            android.util.Log.i("AMKTests","Warm three-language mejor lookup mean ms: "+((android.os.SystemClock.elapsedRealtimeNanos()-started)/20_000_000.0));
            List<DictionaryStore.Meaning> contigo=dictionary.translate("contigo","es",enabled,null);check(!contigo.isEmpty()&&contigo.get(0).words.get("en").contains("with you")&&contigo.get(0).words.get("de").contains("mit dir"),"contigo immediate offline equivalents");
            List<DictionaryStore.Meaning> mejor=dictionary.translate("mejor","es",enabled,null,"es mejor","",null);check(mejor.get(0).words.get("en").contains("better")&&mejor.get(0).words.get("de").contains("besser"),"mejor defaults to better");check(mejor.get(0).translationInput.equals("better")&&mejor.get(0).translationLanguage.equals("en"),"missing-target request uses selected comparative sense");
            List<DictionaryStore.Meaning> best=dictionary.translate("mejor","es",enabled,null,"es el mejor","",null);check(best.get(0).words.get("en").contains("best"),"mejor superlative context");check(best.get(0).translationInput.equals("best"),"missing-target request preserves superlative");check(dictionary.conversation.completedPhrase("a lo mejor ",enabled).equals("a lo mejor"),"idiom lookup uses whole phrase");check(dictionary.translate("a lo mejor","es",enabled,null).get(0).words.get("en").contains("maybe"),"a lo mejor means maybe, not at best");check(mejor.stream().anyMatch(m->m.words.get("en").contains("instead")),"instead remains an alternative");
        }finally{dictionary.close();}
    }
    /** Capture the actual menu with its saved palette and unchanged logo. */
    private void previewMenu(Context c,SharedPreferences prefs)throws Exception{
        prefs.edit().putString("theme","white").apply();
        Activity host=startActivitySync(new Intent(c,SetupActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));waitForIdleSync();
        final ScrollView[] menu={null};
        runOnMainSync(()->{
            menu[0]=(ScrollView)((ViewGroup)host.findViewById(android.R.id.content)).getChildAt(0);menu[0].scrollTo(0,0);
        });waitForIdleSync();saveFrame(c,"rc27-menu-proposal-top.png");
        runOnMainSync(()->menu[0].fullScroll(View.FOCUS_DOWN));waitForIdleSync();Thread.sleep(400);saveFrame(c,"rc27-menu-proposal-bottom.png");
        runOnMainSync(host::finish);
    }
    private void verifySetup(Context c,SharedPreferences prefs)throws Exception{
        prefs.edit().putString("theme","white").putInt("done-tutorial-count",0).remove("setup-tutorial-seen").remove("setup-tutorial-version").apply();
        for(int visit=0;visit<3;visit++){
            Activity activity=startActivitySync(new Intent(c,SetupActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));waitForIdleSync();final int index=visit;
            runOnMainSync(()->{
                android.view.ViewGroup content=activity.findViewById(android.R.id.content);View menu=content.getChildAt(0);
                check(((ScrollView)menu).getScrollY()==0,"menu opens at the top");check(!(activity.getCurrentFocus() instanceof EditText),"menu does not focus palette editor on launch");
                Button done=find(menu,UiText.text(c,"Done")),favorites=find(menu,UiText.text(c,"Favorites"));
                check(done!=null&&favorites!=null,"Done and Favorites present");check(find(menu,UiText.text(c,"Saved translations"))==null,"saved translations removed from setup");check(find(menu,"Missing word reports")==null&&find(menu,"Capitalize sentences")==null,"removed menu controls absent");
                Button tutorial=find(menu,UiText.text(c,"Replay tutorial"));check(tutorial!=null,"Replay tutorial always accessible");
                Button privacy=find(menu,UiText.text(c,"Privacy information"));check(tutorial.getTop()<privacy.getTop(),"Replay before privacy");check(privacy.getTop()>done.getTop(),"privacy link below Done");check(((android.graphics.drawable.ColorDrawable)privacy.getBackground()).getColor()==Color.TRANSPARENT,"footer stays text-only after theme recoloring");check(privacy.getCurrentTextColor()==Ui.INK,"footer uses Sand text");
                check(done.getCurrentTextColor()==Color.WHITE&&((android.graphics.drawable.GradientDrawable)done.getBackground()).getColor().getDefaultColor()==CompletionScreen.GREEN,"Done uses AMK signature green");
                if(index==0){
                    LinearLayout body=(LinearLayout)((ScrollView)menu).getChildAt(0);ImageView logo=(ImageView)body.getChildAt(1);android.graphics.drawable.Drawable artwork=logo.getDrawable(),logoBackground=logo.getBackground();KeyboardAppearance appearance=null;
                    for(int child=0;child<body.getChildCount();child++)if(body.getChildAt(child) instanceof KeyboardAppearance)appearance=(KeyboardAppearance)body.getChildAt(child);
                    check(appearance!=null,"menu exposes appearance editor");appearance.colors[0]=0xff263849;appearance.colors[1]=0xffe8dcc4;appearance.colors[2]=0xff46576a;click(appearance,"Background");
                    check(((android.graphics.drawable.ColorDrawable)menu.getBackground()).getColor()==0xff263849&&KeyboardTheme.get(c).background==KeyboardTheme.SAND_BACKGROUND,"draft updates the entire menu without changing the saved theme");
                    check(favorites.getCurrentTextColor()==0xffe8dcc4&&((android.graphics.drawable.GradientDrawable)favorites.getBackground()).getColor().getDefaultColor()==0xff46576a,"draft letter and key colors update menu buttons");
                    check(((android.graphics.drawable.GradientDrawable)done.getBackground()).getColor().getDefaultColor()==CompletionScreen.GREEN,"Done stays signature green during a draft");check(logo.getDrawable()==artwork&&logo.getBackground()==logoBackground,"menu palette changes preserve original logo");
                    click(appearance,"Cancel");check(((android.graphics.drawable.ColorDrawable)menu.getBackground()).getColor()==KeyboardTheme.SAND_BACKGROUND,"Cancel restores the full menu theme");
                    body.requestFocus();((ScrollView)menu).scrollTo(0,0);
                }
                done.performClick();check((content.getChildAt(0) instanceof TutorialScreen)==(index==0),"tutorial only on first Done visit");
                content.getChildAt(0).performClick();if(index==0){check(content.getChildAt(0) instanceof CompletionScreen,"skip proceeds to hieroglyph animation");content.getChildAt(0).performClick();}
            });waitForIdleSync();
        }
        check(prefs.getBoolean("setup-tutorial-seen",false),"tutorial seen flag persists");
        Activity replayHost=startActivitySync(new Intent(c,SetupActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));waitForIdleSync();
        runOnMainSync(()->{ViewGroup content=replayHost.findViewById(android.R.id.content);click(content,"Replay tutorial");check(content.getChildAt(0) instanceof TutorialScreen,"Replay opens tutorial after setup was already completed");replayHost.finish();});

        ColorPaletteLibrary library=ColorPaletteStore.load(c);ColorPaletteLibrary.Entry entry=library.save("Keyboard test",new int[]{0xff234d63,0xffb5dfc5,0xff30172e});ColorPaletteStore.write(c,library);
        Activity naming=startActivitySync(new Intent(c,SetupActivity.class).putExtra("rename-palette",entry.id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));waitForIdleSync();
        boolean[] imeVisible={false};for(int attempt=0;attempt<40&&!imeVisible[0];attempt++){
            runOnMainSync(()->{WindowInsets insets=naming.getWindow().getDecorView().getRootWindowInsets();imeVisible[0]=insets!=null&&insets.isVisible(WindowInsets.Type.ime());});if(!imeVisible[0])Thread.sleep(200);
        }
        runOnMainSync(()->{View decor=naming.getWindow().getDecorView();EditText field=nameField(decor);check(field!=null&&field.isShown()&&field.hasFocus(),"renaming focuses real input");check(decor.getRootWindowInsets().isVisible(WindowInsets.Type.ime()),"renaming opens software keyboard");});
        sendStringSync("Ocean");waitForIdleSync();
        runOnMainSync(()->{check(nameField(naming.getWindow().getDecorView()).getText().toString().equals("Ocean"),"real keyboard edits palette name");click(naming.getWindow().getDecorView(),"Save");check(ColorPaletteStore.load(c).find(entry.id).name.equals("Ocean"),"palette rename persists");naming.finish();});waitForIdleSync();
    }
    private void verifyOnlineParser()throws Exception{
        String fixture="{\"word\":\"chat\",\"lang_code\":\"fr\",\"etymology_text\":\"From Latin cattus.\",\"senses\":[{\"glosses\":[\"cat\"],\"synonyms\":[{\"word\":\"minou\"},{\"word\":\"chat\"},{\"word\":\"minou\"}]}]}";
        OnlineWordNotes.Notes notes=OnlineWordNotes.parse(fixture,"fr","chat");
        check(notes.meanings.size()==1&&notes.meanings.get(0).english.equals("cat"),"online definitions parsed");
        check(notes.origins.size()==1&&notes.origins.get(0).text.equals("From Latin cattus."),"online origin parsed");
        check(notes.synonyms.size()==1&&notes.synonyms.contains("minou"),"online synonyms deduplicated and original excluded");
        check(OnlineWordNotes.parse(fixture,"en","chat").empty(),"homographs in another language excluded");
        {// Owner, 28 Nov 2026: hypotypose (fr). Recorded from kaikki.org (Wiktionary, CC BY-SA 4.0), trimmed.
            OnlineWordNotes.Notes english=OnlineWordNotes.parse("{\"senses\": [{\"glosses\": [\"hypotyposis\"]}, {\"glosses\": [\"Translations.\"]}], \"pos\": \"noun\", \"word\": \"hypotypose\", \"lang\": \"French\", \"lang_code\": \"fr\"}","fr","hypotypose");
            check(english.origins.isEmpty()&&english.meanings.size()==1&&english.meanings.get(0).english.equals("hypotyposis"),"the 'Translations.' heading is not a meaning");
            OnlineWordNotes.Notes french=OnlineWordNotes.parse("{\"etymology_texts\": [\"Du grec ancien ὑποτύπωσις, hupotupôsis (« ébauche, modèle »).\"], \"senses\": [{\"glosses\": [\"Figure de style consistant en une description animée, une peinture vive et frappante.\"]}], \"pos\": \"noun\", \"word\": \"hypotypose\", \"lang\": \"Français\", \"lang_code\": \"fr\"}","fr","hypotypose");
            check(french.origins.size()==1&&french.origins.get(0).text.startsWith("Du grec ancien ὑποτύπωσις"),"the French edition's etymology_texts are read");
            check("https://kaikki.org/frwiktionary/Fran%C3%A7ais/meaning/h/hy/hypotypose.jsonl".equals(OnlineWordNotes.nativeUrl("fr","hypotypose")),"native edition URL as verified on 28 Nov 2026: "+OnlineWordNotes.nativeUrl("fr","hypotypose"));
            check(OnlineWordNotes.nativeUrl("hu","szó")==null&&OnlineWordNotes.nativeUrl("en","word")==null,"no native lookup for Hungarian or English");
        }
        check(OnlineWordNotes.parse(fixture,"fr","chats").empty(),"different headword excluded");
        check(OnlineWordNotes.url("fr","été").endsWith("/%C3%A9/%C3%A9t/%C3%A9t%C3%A9.jsonl"),"Unicode lookup paths encoded");
        check(OnlineWordNotes.url("de","Haus").contains("/H/Ha/Haus.jsonl"),"case-sensitive source paths preserved");
        check(OnlineWordNotes.url("personal","hello")==null&&OnlineWordNotes.url("en","https://example.com")==null,"unsupported languages and arbitrary URLs rejected");
        check(OnlineWordNotes.parse("{\"word\":\"chat\",\"lang_code\":\"fr\"}","fr","chat").synonyms.isEmpty(),"missing synonyms remain blank");
    }
    private void verifyRc33(Context c,SharedPreferences prefs)throws Exception{
        for(String code:LanguageEngine.AVAILABLE_CODES)prefs.edit().putInt(code,Arrays.asList("es","en","hu").contains(code)?1:0).apply();
        prefs.edit().putBoolean("confirmed",true).putString("theme","white").putString("layout","QWERTY").remove("recent-emojis").commit();
        Set<String> languages=new LinkedHashSet<>(Arrays.asList("es","en","hu","fr"));
        DictionaryStore dictionary=new DictionaryStore();
        try{
            check(dictionary.open(c),"bundled dictionary opens");
            for(String word:new String[]{"kérek","KÉREK","ke\u0301rek"}){
                List<DictionaryStore.Meaning> request=dictionary.translate(word,null,languages,null);
                check(request.size()==1&&"hu".equals(request.get(0).source),"recognizes Hungarian request: "+word);
                check(request.get(0).words.get("en").get(0).equals("I'd like")&&request.get(0).words.get("es").get(0).equals("quisiera"),"reviewed request in English and Spanish");
            }
            for(String[] pair:new String[][]{{"hu","kerék","kerek"},{"hu","kör","kor"},{"es","sí","si"},{"fr","sûr","sur"}}){
                List<DictionaryStore.Meaning> left=dictionary.translate(pair[1],pair[0],languages,null);
                List<DictionaryStore.Meaning> right=dictionary.translate(pair[2],pair[0],languages,null);
                check(!left.isEmpty()&&!right.isEmpty(),"both spellings have senses: "+Arrays.toString(pair));
                Set<String> rivalIds=new HashSet<>();for(DictionaryStore.Meaning m:right)rivalIds.add(m.id);
                check(left.stream().noneMatch(m->rivalIds.contains(m.id)),"separate accent senses: "+Arrays.toString(pair));
                check(dictionary.translate(pair[1],pair[0],languages,null,"","",right.get(0).id).stream().noneMatch(m->m.id.equals(right.get(0).id)),"locked sense cannot cross spellings: "+Arrays.toString(pair));
                if(pair[1].equals("kerék"))check(left.stream().anyMatch(m->m.words.get("en").contains("wheel")&&m.words.get("es").contains("rueda")),"kerék still means wheel / rueda");
            }
            check(dictionary.conversation.reviewedPhrase("hu","kerék")==null,"review also distinguishes kerék");
        }finally{dictionary.close();}
        ColorPaletteLibrary library=ColorPaletteStore.load(c);
        ColorPaletteLibrary.Entry palette=library.save("rc33 fixture",new int[]{0xffc4bfab,0xff182834,0xffffffff});ColorPaletteStore.write(c,library);
        android.accessibilityservice.AccessibilityServiceInfo info=getUiAutomation().getServiceInfo();
        info.flags|=android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
        getUiAutomation().setServiceInfo(info);
        Activity host=startActivitySync(new Intent(c,SetupActivity.class).putExtra("rename-palette",palette.id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try{
            waitForIdleSync();
            runOnMainSync(()->{
                View decor=host.getWindow().getDecorView();
                check(!hasDescription(decor,"Download Etymology")&&!hasDescription(decor,"Remove Meanings")&&!hasDescription(decor,"Download Synonyms"),"optional download controls absent in setup app");
                EditText field=nameField(decor);
                field.requestFocus();field.setText("");field.setSelection(0);
                android.view.inputmethod.InputMethodManager input=(android.view.inputmethod.InputMethodManager)host.getSystemService(Context.INPUT_METHOD_SERVICE);
                input.restartInput(field);input.showSoftInput(field,android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
            });
            tapNode(awaitNode("Keyboard language settings",false,15000));
            tapNode(awaitNode("Languages",true,3000));
            check(awaitNode("Hungarian",true,3000)!=null,"core language toggles are available in keyboard settings");
            check(findNode("Download Etymology",false)==null&&findNode("Remove Meanings",false)==null&&findNode("Download Synonyms",false)==null,"optional downloads absent in keyboard settings");
            tapNode(awaitNode("Back to keyboard",false,3000));
            tapNode(awaitNode("123",false,15000));
            tapNode(awaitNode("Number keypad",false,3000));
            String[][] rows={{"1","2","3","Backspace"},{"4","5","6","-"},{"7","8","9","."},{"Symbols","0",",","Enter"}};
            android.graphics.Rect[] firstRow=new android.graphics.Rect[4];
            for(int row=0;row<4;row++)for(int col=0;col<4;col++){
                android.graphics.Rect key=bounds(awaitNode("="+rows[row][col],false,3000));
                if(row==0)firstRow[col]=key;
                check(key.left==firstRow[col].left&&key.right==firstRow[col].right,"key aligns with column: "+rows[row][col]+" "+key+" expected x="+firstRow[col].left+".."+firstRow[col].right);
                check(Math.abs(key.width()-firstRow[0].width())<=1&&key.height()==firstRow[0].height(),"uniform key size: "+rows[row][col]);
            }
            tapNode(awaitNode("7",false,3000));tapNode(awaitNode("0",false,3000));tapNode(awaitNode("Backspace",false,3000));
            runOnMainSync(()->check(nameField(host.getWindow().getDecorView()).getText().toString().equals("7"),"number pad inserts and erases digits"));
            tapNode(awaitNode("Symbols",false,3000));
            tapNode(awaitNode("Emojis",false,3000));
            tapNode(awaitNode("Recently used",false,3000));
            tapNode(awaitNode("Search emojis",false,3000));
            for(String letter:new String[]{"h","e","l","i"}){
                String description=letter+(LanguageEngine.accents(letter,Preferences.enabled(c)).isEmpty()?"":", hold for accents");
                tapNode(awaitNode("="+description,false,3000));
            }
            List<EmojiLibrary.Entry> results=EmojiLibrary.search(c,"heli",-1);
            check(results.size()>=3,"tester query has multiple results");
            EmojiLibrary.Entry first=results.get(0);
            check(first.value.equals("🫤"),"tester face is first search result");
            assertVisibleClock();
            android.view.accessibility.AccessibilityNodeInfo search=awaitNode("Search emojis",false,3000);
            check(search!=null&&search.getText()!=null&&search.getText().toString().contains("heli"),"search query is heli: "+(search==null?"missing":search.getText()));
            tapFirstEmoji(c);
            String[] edited={null};runOnMainSync(()->edited[0]=nameField(host.getWindow().getDecorView()).getText().toString());
            check(("7"+first.value).equals(edited[0]),"first displayed result inserts with one touch: "+edited[0]);
            tapNode(awaitNode("=Done",false,3000));
            assertVisibleClock();
            check(awaitNode("Search emojis",false,3000).getText().toString().contains("heli"),"closing search retains the query and clock");
            tapNode(awaitNode("Recently used",false,3000));
            assertVisibleClock();
            tapFirstEmoji(c);
            runOnMainSync(()->check(nameField(host.getWindow().getDecorView()).getText().toString().equals("7"+first.value+first.value),"the newly inserted emoji is first in Recently used"));
        }finally{runOnMainSync(host::finish);}
    }
    private void tapFirstEmoji(Context c)throws Exception{
        android.graphics.Rect search=bounds(awaitNode("Search emojis",false,3000));
        android.graphics.Rect tab=bounds(awaitNode("Recently used",false,3000));
        // Grid cells are displayed but aren't individual nodes on every API level.
        // Tap the center of the first of six columns and the first 46dp row.
        tapPoint(search.left+search.width()/12,tab.bottom+Ui.dp(c,4+23));
        Thread.sleep(250);waitForIdleSync();
    }
    private android.graphics.Rect bounds(android.view.accessibility.AccessibilityNodeInfo node){
        check(node!=null,"control has an accessibility node");
        android.graphics.Rect rect=new android.graphics.Rect();node.getBoundsInScreen(rect);
        check(!rect.isEmpty(),"control has visible bounds");return rect;
    }
    private boolean hasDescription(View view,String text){
        if(text.contentEquals(view.getContentDescription()==null?"":view.getContentDescription()))return true;
        if(view instanceof ViewGroup)for(int i=0;i<((ViewGroup)view).getChildCount();i++)if(hasDescription(((ViewGroup)view).getChildAt(i),text))return true;
        return false;
    }
    private void assertVisibleClock()throws Exception{
        android.graphics.Rect rect=bounds(awaitNode("Recently used",false,3000));
        android.graphics.Bitmap frame=getUiAutomation().takeScreenshot();
        check(frame!=null,"recents screenshot available");
        int ink=0;
        for(int y=rect.top+4;y<rect.bottom-4;y++)for(int x=rect.left+4;x<rect.right-4;x++)if(Color.luminance(frame.getPixel(x,y))<.2f)ink++;
        frame.recycle();check(ink>30,"recents clock remains visible");
    }
    private void verifyRc32(Context c,SharedPreferences prefs)throws Exception{
        prefs.edit().putInt("en",1).putInt("es",1).putBoolean("confirmed",true).putString("theme","white").commit();
        DictionaryStore dictionary=new DictionaryStore();
        try{
            check(dictionary.open(c),"bundled dictionary opens");
            Set<String> languages=new LinkedHashSet<>(Arrays.asList("es","en"));
            List<DictionaryStore.Meaning> phrase=dictionary.translate("me encantas","es",languages,null);
            check(!phrase.isEmpty()&&phrase.get(0).words.get("en").equals(Arrays.asList("you enchant me","I adore you")),"reviewed phrase and alternative order");
            check(dictionary.etymologies("en","Sargent").get(0).text.contains("serviens"),"sourced Sargent entry");
            for(String[] entry:new String[][]{{"es","agua"},{"fr","eau"},{"it","acqua"}})
                check(dictionary.etymologies(entry[0],entry[1]).get(0).text.contains("aqua"),"bundled Romance pilot: "+entry[1]);
            for(String kind:LanguagePacks.DETAIL_KINDS){
                check(!LanguagePacks.installed(c,kind),"optional pack starts absent: "+kind);
                prefs.edit().putBoolean("detail-pack-"+kind,true).commit();
                LanguagePacks.download(c,kind,state->{});
                check(LanguagePacks.installed(c,kind),"pack installs through the real downloader: "+kind);
            }
            check(!dictionary.etymologies("en","elephant").isEmpty(),"downloaded etymology is readable");
            check(!DictionaryStore.optionalDetails(c,"meanings","es","agua").isEmpty(),"downloaded meanings are readable");
            check(!DictionaryStore.optionalDetails(c,"synonyms","en","happy").isEmpty(),"downloaded English synonyms are readable");
        }finally{
            for(String kind:LanguagePacks.DETAIL_KINDS){
                prefs.edit().remove("detail-pack-"+kind).commit();
                LanguagePacks.remove(c,kind);
            }
            dictionary.close();
        }
        check(!LanguagePacks.installed(c,"meanings")&&DictionaryStore.optionalDetails(c,"meanings","es","agua").isEmpty(),"removed meanings unavailable");
        runOnMainSync(()->{
            ScrollView scroll=Ui.scrollbars(new ScrollView(c));
            android.graphics.drawable.GradientDrawable thumb=(android.graphics.drawable.GradientDrawable)scroll.getVerticalScrollbarThumbDrawable();
            check(thumb.getColor().getDefaultColor()==0xff97e2dd,"visible scrollbar thumb is turquoise");
        });
        ColorPaletteLibrary library=ColorPaletteStore.load(c);
        ColorPaletteLibrary.Entry palette=library.save("rc32 fixture",new int[]{0xffc4bfab,0xff182834,0xffffffff});
        ColorPaletteStore.write(c,library);
        android.accessibilityservice.AccessibilityServiceInfo info=getUiAutomation().getServiceInfo();
        info.flags|=android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
        getUiAutomation().setServiceInfo(info);
        Activity host=startActivitySync(new Intent(c,SetupActivity.class).putExtra("rename-palette",palette.id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try{
            waitForIdleSync();Thread.sleep(1000);
            runOnMainSync(()->{
                EditText field=nameField(host.getWindow().getDecorView());
                field.requestFocus();field.setText("");field.setSelection(0);
                android.view.inputmethod.InputMethodManager input=(android.view.inputmethod.InputMethodManager)host.getSystemService(Context.INPUT_METHOD_SERVICE);
                input.restartInput(field);input.showSoftInput(field,android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
            });
            android.view.accessibility.AccessibilityNodeInfo symbols=awaitNode("123",false,15000);
            check(symbols!=null&&symbols.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK),"symbols key opens");
            tapNode(awaitNode("Number keypad",false,10000));
            saveFrame(c,"rc32-number-keypad.png");
            tapNode(awaitNode("7",false,3000));
            runOnMainSync(()->check(nameField(host.getWindow().getDecorView()).getText().toString().equals("7"),"dedicated keypad types numbers"));
            tapNode(awaitNode("Symbols",false,3000));
            check(awaitNode("Number keypad",false,3000)!=null,"return to symbols");
            tapNode(awaitNode("Emojis",false,3000));
            tapNode(awaitNode("Recently used",false,3000));
            waitForIdleSync();
            android.view.accessibility.AccessibilityNodeInfo recents=awaitNode("Recently used",false,3000);
            check(recents!=null,"recents tab is visible");
            android.graphics.Rect clockBounds=new android.graphics.Rect();recents.getBoundsInScreen(clockBounds);
            android.graphics.Bitmap clockFrame=getUiAutomation().takeScreenshot();
            check(clockFrame!=null,"recents screenshot available");
            int ink=0;
            for(int y=clockBounds.top+4;y<clockBounds.bottom-4;y++)
                for(int x=clockBounds.left+4;x<clockBounds.right-4;x++)
                    if(Color.luminance(clockFrame.getPixel(x,y))<.2f)ink++;
            clockFrame.recycle();
            check(ink>30,"9:00 clock has visible dark strokes on the selected tab");
            saveFrame(c,"rc32-recents-clock.png");
            tapNode(awaitNode("ABC",false,3000));
            runOnMainSync(()->{
                EditText field=nameField(host.getWindow().getDecorView());
                field.setText("me encantas ");field.setSelection(field.length());
                ((android.view.inputmethod.InputMethodManager)host.getSystemService(Context.INPUT_METHOD_SERVICE)).restartInput(field);
            });
            waitForIdleSync();Thread.sleep(1000);
            android.view.accessibility.AccessibilityNodeInfo owl=awaitNode("Translate with Google: whole phrase",false,10000);
            check(owl!=null&&owl.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK),"owl opens reviewed targets");
            android.view.accessibility.AccessibilityNodeInfo english=awaitNode("Translate whole phrase to EN",false,10000);
            check(english!=null&&english.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK),"English reviewed target selected");
            runOnMainSync(()->check(nameField(host.getWindow().getDecorView()).getText().toString().trim().equalsIgnoreCase("you enchant me"),"owl inserts reviewed phrase"));
            tapNode(awaitNode("Restore original phrase",false,5000));
            runOnMainSync(()->check(nameField(host.getWindow().getDecorView()).getText().toString().equals("me encantas "),"owl undo restores exact original words and spacing"));
            runOnMainSync(()->{
                EditText field=nameField(host.getWindow().getDecorView());
                field.setText("world ");field.setSelection(field.length());
                ((android.view.inputmethod.InputMethodManager)host.getSystemService(Context.INPUT_METHOD_SERVICE)).restartInput(field);
            });
            tapNode(awaitNode("Meanings ·",true,90000));
            check(awaitNode("Word definitions",false,5000)!=null,"standalone meanings opens");
            tapNode(awaitNode("Show synonyms",false,5000));
            check(awaitNode("Show meanings",false,5000)!=null,"hieroglyph still switches details");
            tapNode(awaitNode("Show meanings",false,5000));
            android.view.accessibility.AccessibilityNodeInfo panel=awaitNode("Word definitions",false,5000);
            check(panel!=null,"definitions visible after switching back");
            android.graphics.Rect area=new android.graphics.Rect();panel.getBoundsInScreen(area);
            long down=android.os.SystemClock.uptimeMillis();
            for(int action:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP}){
                MotionEvent event=MotionEvent.obtain(down,android.os.SystemClock.uptimeMillis(),action,area.left+Ui.dp(c,5),area.centerY(),0);
                event.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
                getUiAutomation().injectInputEvent(event,true);
                event.recycle();
            }
            waitForIdleSync();
            check(findNode("Word definitions",false)==null,"standalone panel background closes details");
        }catch(Throwable failure){
            saveFrame(c,"rc32-failure.png");
            for(android.view.accessibility.AccessibilityWindowInfo window:getUiAutomation().getWindows())android.util.Log.i("AMKTests",describe(window.getRoot()));
            throw failure;
        }finally{
            runOnMainSync(host::finish);
            ColorPaletteLibrary updated=ColorPaletteStore.load(c);updated.delete(palette.id);ColorPaletteStore.write(c,updated);
        }
    }
    private void verifyIme(Context c,SharedPreferences prefs)throws Exception{
        // This interaction fixture needs EN/ES only; avoid an unrelated first-download dependency.
        prefs.edit().putInt("en",1).putInt("es",1).putInt("de",0).putString("theme","white").putBoolean("confirmed",true).apply();
        ColorPaletteLibrary library=ColorPaletteStore.load(c);ColorPaletteLibrary.Entry palette=library.save("IME fixture",new int[]{0xffc4bfab,0xff182834,0xffffffff});ColorPaletteStore.write(c,library);
        android.accessibilityservice.AccessibilityServiceInfo info=getUiAutomation().getServiceInfo();info.flags|=android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;getUiAutomation().setServiceInfo(info);
        Activity host=startActivitySync(new Intent(c,SetupActivity.class).putExtra("rename-palette",palette.id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));waitForIdleSync();
        try{
            Thread.sleep(1000);runOnMainSync(()->{EditText field=nameField(host.getWindow().getDecorView());field.requestFocus();field.setText("world ");field.setSelection(field.length());android.view.inputmethod.InputMethodManager input=(android.view.inputmethod.InputMethodManager)host.getSystemService(Context.INPUT_METHOD_SERVICE);input.restartInput(field);input.showSoftInput(field,android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);});
            android.view.accessibility.AccessibilityNodeInfo original=awaitNode("Original word world",false,180000);check(original!=null,"original word appears in real IME");
            android.view.accessibility.AccessibilityNodeInfo meanings=awaitNode("Meanings",true,5000);check(meanings!=null,"meaning selection control available");meanings.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK);
            check(awaitNode("Word definitions",false,5000)!=null,"Meanings opens full definition box");saveFrame(c,"rc25-meaning-selector.png");
            check(findNode("Word etymology",false)==null,"Meanings leaves etymology closed");
            check(awaitNode("q",false,3000)!=null,"keyboard remains available under Meanings");
            android.view.accessibility.AccessibilityNodeInfo synonymSwitch=awaitNode("Show synonyms",false,3000);check(synonymSwitch!=null,"feather switches to synonyms");synonymSwitch.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK);
            android.view.accessibility.AccessibilityNodeInfo meaningSwitch=awaitNode("Show meanings",false,3000);check(meaningSwitch!=null,"lion switches back to meanings");saveFrame(c,"rc25-synonyms.png");tapNode(awaitNode("Show meanings",false,3000));
            // Physical taps exercise the leading symbol's OnTouchListener as well as clicks.
            tapNode(awaitNode("Meanings",false,3000));check(awaitNode("Synonyms",false,3000)!=null,"leading lion physical tap swaps to feathers");
            tapNode(awaitNode("Synonyms",false,3000));check(awaitNode("Select meaning:",false,3000)!=null,"leading feathers physical tap restores meanings");
            android.view.accessibility.AccessibilityNodeInfo sense=awaitNode("Select meaning:",false,3000);check(sense!=null,"definitions offer selectable senses");check(sense.getText().toString().startsWith("- "),"definitions have dash prefixes");check(sense.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK),"sense action accepted");
            long selectionEnd=android.os.SystemClock.uptimeMillis()+5000;while(findNode("Word definitions",false)!=null&&android.os.SystemClock.uptimeMillis()<selectionEnd)Thread.sleep(100);
            check(findNode("Word definitions",false)==null&&findNode("Word etymology",false)==null,"sense selection returns to keyboard");
            original=awaitNode("Original word world",false,5000);
            original.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK);
            check(awaitNode("Word definitions",false,15000)!=null,"original tap opens definition panel");
            check(awaitNode("Etymology",false,3000)!=null,"pyramid exposes Etymology accessibility name");saveFrame(c,"rc25-word-panels.png");
            // Tapping the same original word again closes the panel and restores the keys; tapping once more reopens it.
            tapNode(awaitNode("Original word world",false,3000));
            long closeEnd=android.os.SystemClock.uptimeMillis()+3000;while(findNode("Word etymology",false)!=null&&android.os.SystemClock.uptimeMillis()<closeEnd)Thread.sleep(100);
            check(findNode("Word etymology",false)==null&&findNode("Word definitions",false)==null,"second tap on the original word closes the panel");
            check(awaitNode("q",false,3000)!=null,"keys return after the second tap");
            tapNode(awaitNode("Original word world",false,3000));check(awaitNode("Word definitions",false,15000)!=null,"third tap reopens the panel");
            for(int swap=0;swap<6;swap++){
                tapNode(awaitNode("Show synonyms",false,3000));check(awaitNode("Show meanings",false,3000)!=null,"physical feathers opens synonyms while etymology stays open");
                tapNode(awaitNode("Show meanings",false,3000));boolean restored=awaitNode("Show synonyms",false,3000)!=null,originVisible=findNode("Word etymology",false)!=null;if(!restored||!originVisible)saveFrame(c,"rc27-switch-failure.png");check(restored,"physical corner lion restores meanings, cycle "+swap);check(originVisible,"physical corner lion preserves etymology, cycle "+swap);
            }
            check(awaitNode("Meanings",true,3000)!=null,"Meanings counter survives asynchronous origin load");
            // Selecting a suggested translation while details are open must refresh both panels.
            android.view.accessibility.AccessibilityNodeInfo replacement=awaitNode("Replace world with",false,3000);check(replacement!=null,"dictionary translation accessible while details open");
            String description=replacement.getContentDescription().toString();String translated=description.substring(description.indexOf(" with ")+6,description.lastIndexOf(", "));
            replacement.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK);
            String[] fieldValue={""};runOnMainSync(()->fieldValue[0]=nameField(host.getWindow().getDecorView()).getText().toString());check(fieldValue[0].trim().equalsIgnoreCase(translated),"translation changed editor to "+translated+"; got "+fieldValue[0]);
            check(awaitNode("Original word "+translated,false,10000)!=null,"replacement updates selected original");
            check(awaitNode("Word definitions",false,10000)!=null,"replacement reopens definitions");
            // Opening and returning from Appearance must never invoke the old meanings handler.
            awaitNode(UiText.text(c,"Keyboard language settings"),false,3000).performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK);
            android.view.accessibility.AccessibilityNodeInfo back=awaitNode(UiText.text(c,"Back to keyboard"),false,3000);check(back!=null,"drawn Back arrow present in settings");back.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK);
            check(awaitNode("Original word "+translated,false,10000)!=null,"Back returns to suggestion strip");check(findNode("Word definitions",false)==null,"Back does not reopen meanings");
            awaitNode(UiText.text(c,"Keyboard language settings"),false,3000).performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK);
            check(awaitNode(UiText.text(c,"Back to keyboard"),false,3000)!=null,"settings open before edge swipe");edgeSwipe(c);
            check(awaitNode("Original word "+translated,false,10000)!=null&&findNode(UiText.text(c,"Back to keyboard"),false)==null,"left-edge swipe returns from settings to keyboard");
            runOnMainSync(()->fieldValue[0]=nameField(host.getWindow().getDecorView()).getText().toString());check(fieldValue[0].trim().equalsIgnoreCase(translated),"releasing settings swipe does not type a revealed key");
            // Exercise held text using accessibility character locations in the visible definition.
            runOnMainSync(()->{EditText field=nameField(host.getWindow().getDecorView());field.requestFocus();field.setText("world ");field.setSelection(field.length());android.view.inputmethod.InputMethodManager input=(android.view.inputmethod.InputMethodManager)host.getSystemService(Context.INPUT_METHOD_SERVICE);input.restartInput(field);input.showSoftInput(field,android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);});
            awaitNode("Original word world",false,10000).performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK);
            android.view.accessibility.AccessibilityNodeInfo panel=awaitNode("Word definitions",false,10000);
            android.view.accessibility.AccessibilityNodeInfo note=firstParagraph(panel);check(note!=null,"definition paragraph is exposed");
            String text=note.getText().toString();check(text.endsWith("."),"displayed meaning ends with a period");int offset=0;while(offset<text.length()&&!Character.isLetter(text.charAt(offset)))offset++;
            String held=DetailText.wordAt(text,offset);check(!held.isEmpty(),"definition has selectable word");
            touchCharacter(note,offset,false);
            check(findNode("Word origin: "+held,false)==null,"tapping definition text does not jump to another word");
            touchCharacter(note,offset,true);
            check(awaitNode("Word origin: "+held,false,10000)!=null,"holding definition text explores that word");
            check(awaitNode("Word definitions",false,10000)!=null,"definition lookup opens meanings");
            runOnMainSync(()->check(nameField(host.getWindow().getDecorView()).getText().toString().equals("world "),"definition lookup leaves editor untouched"));
            runOnMainSync(()->{EditText field=nameField(host.getWindow().getDecorView());field.setText("world ");field.setSelection(field.length());((android.view.inputmethod.InputMethodManager)host.getSystemService(Context.INPUT_METHOD_SERVICE)).restartInput(field);});
            awaitNode("Original word world",false,10000).performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK);
            android.view.accessibility.AccessibilityNodeInfo origin=awaitNode("Word etymology",false,10000);android.view.accessibility.AccessibilityNodeInfo history=firstParagraph(origin);check(history!=null,"etymology paragraph is exposed");
            String originText=history.getText().toString();check(originText.indexOf("From ")>=0&&originText.indexOf("From ")<originText.indexOf("\nEtymology\n"),"installed etymology narrative precedes its family tree");int originOffset=0;while(originOffset<originText.length()&&!Character.isLetter(originText.charAt(originOffset)))originOffset++;
            android.graphics.Bitmap originFrame=getUiAutomation().takeScreenshot();if(originFrame!=null){try(java.io.FileOutputStream out=new java.io.FileOutputStream(new java.io.File(c.getExternalFilesDir(null),"rc24-world-origin.png"))){originFrame.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out);}finally{originFrame.recycle();}}
            String originWord=DetailText.wordAt(originText,originOffset);touchCharacter(history,originOffset,true);
            check(awaitNode("Word origin: "+originWord,false,10000)!=null,"holding etymology text explores that word");
            check(awaitNode("Word definitions",false,10000)!=null,"etymology lookup opens meanings");
            runOnMainSync(()->check(nameField(host.getWindow().getDecorView()).getText().toString().equals("world "),"etymology lookup leaves editor untouched"));
            android.graphics.Bitmap frame=getUiAutomation().takeScreenshot();if(frame!=null){try(java.io.FileOutputStream out=new java.io.FileOutputStream(new java.io.File(c.getExternalFilesDir(null),"rc24-word-details.png"))){frame.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out);}finally{frame.recycle();}}
            String[] beforeSwipe={""};runOnMainSync(()->beforeSwipe[0]=nameField(host.getWindow().getDecorView()).getText().toString());edgeSwipe(c);
            check(findNode("Word definitions",false)==null&&awaitNode("Original word world",false,3000)!=null,"left-edge swipe dismisses word details");
            runOnMainSync(()->check(nameField(host.getWindow().getDecorView()).getText().toString().equals(beforeSwipe[0]),"releasing details swipe does not alter text"));
            runOnMainSync(()->{EditText field=nameField(host.getWindow().getDecorView());field.setText("hello world ");field.setSelection(field.length());((android.view.inputmethod.InputMethodManager)host.getSystemService(Context.INPUT_METHOD_SERVICE)).restartInput(field);});
            android.view.accessibility.AccessibilityNodeInfo owl=awaitNode("Translate with Google: whole phrase",false,10000);check(owl!=null,"owl available for a phrase");owl.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK);
            check(awaitNode("Translate whole phrase to",false,10000)!=null,"owl exposes target-language actions before any model download");
            saveFrame(c,"rc25-phrase-languages.png");
            android.view.accessibility.AccessibilityNodeInfo source=awaitNode("Source phrase:",false,3000);check(source!=null,"phrase source is shown");int phraseWindows=getUiAutomation().getWindows().size();tapNode(source);
            check(awaitNode("Translate whole phrase to",false,3000)!=null,"source tap preserves target strip");
            check(getUiAutomation().getWindows().size()==phraseWindows,"source tap does not open a smaller language picker");
            tapNode(awaitNode("Translate with Google: whole phrase",false,3000));check(awaitNode("Original word world",false,10000)!=null,"second owl tap restores words");
            for(int count:new int[]{4,8}){
                String[] codes=LanguageEngine.AVAILABLE_CODES;
                SharedPreferences.Editor enabledLanguages=prefs.edit();
                for(int i=0;i<codes.length;i++)enabledLanguages.putInt(codes[i],i<count?1:0);
                enabledLanguages.commit();
                runOnMainSync(()->{EditText field=nameField(host.getWindow().getDecorView());((android.view.inputmethod.InputMethodManager)host.getSystemService(Context.INPUT_METHOD_SERVICE)).restartInput(field);});
                awaitNode("Translate with Google: whole phrase",false,10000).performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK);
                android.view.accessibility.AccessibilityNodeInfo sourceSlot=awaitNode("Source phrase:",false,10000);
                check(sourceSlot!=null,"source remains in the fixed row for "+count+" enabled languages");
                String sourceDescription=sourceSlot.getContentDescription().toString();
                android.graphics.Rect bounds=new android.graphics.Rect();sourceSlot.getBoundsInScreen(bounds);
                int rowY=bounds.top,slotWidth=bounds.width();
                for(int i=0;i<count;i++){
                    String code=codes[i].toUpperCase(Locale.ROOT);
                    android.view.accessibility.AccessibilityNodeInfo slot=sourceDescription.endsWith(" "+code)?sourceSlot:findNode("Translate whole phrase to "+code,false);
                    check(slot!=null&&slot.isVisibleToUser(),"visible without scrolling: "+code+" / "+count);
                    slot.getBoundsInScreen(bounds);
                    check(bounds.top==rowY&&Math.abs(bounds.width()-slotWidth)<=1,"equal slot on one row: "+code+" / "+count);
                }
                tapNode(awaitNode("Translate with Google: whole phrase",false,3000));
            }
            SharedPreferences.Editor restoreLanguages=prefs.edit();
            for(String code:LanguageEngine.AVAILABLE_CODES)restoreLanguages.putInt(code,code.equals("es")||code.equals("en")?1:0);
            restoreLanguages.commit();
            runOnMainSync(()->{EditText field=nameField(host.getWindow().getDecorView());((android.view.inputmethod.InputMethodManager)host.getSystemService(Context.INPUT_METHOD_SERVICE)).restartInput(field);});
            tapNode(awaitNode("Emojis",false,3000));saveFrame(c,"rc27-emoji-spacing.png");android.view.accessibility.AccessibilityNodeInfo search=awaitNode("Search emojis",false,3000),category=awaitNode(UiText.text(c,"Faces"),false,3000);check(search!=null&&category!=null,"emoji search and category visible");android.graphics.Rect searchBounds=new android.graphics.Rect(),categoryBounds=new android.graphics.Rect();search.getBoundsInScreen(searchBounds);category.getBoundsInScreen(categoryBounds);check(categoryBounds.top-searchBounds.bottom>=Ui.dp(c,6),"emoji categories have at least 6dp separation from search: "+searchBounds+" / "+categoryBounds);tapNode(awaitNode("ABC",false,3000));
            // A legacy disabled preference must no longer suppress sentence case.
            prefs.edit().putBoolean("capitalize-sentences",false).apply();
            for(String prefix:new String[]{"","Hello.","Hello. ","hello "}){
                runOnMainSync(()->{EditText field=nameField(host.getWindow().getDecorView());field.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);field.setText(prefix);field.setSelection(field.length());((android.view.inputmethod.InputMethodManager)host.getSystemService(Context.INPUT_METHOD_SERVICE)).restartInput(field);});
                Thread.sleep(300);tapNode(awaitNode("q",false,5000));
                runOnMainSync(()->check(nameField(host.getWindow().getDecorView()).getText().toString().equals(prefix+(prefix.equals("hello ")?"q":"Q")),"sentence capitalization in real no-suggestions editor: "+prefix));
            }
            final String deletionFixture="abcdefghijklmno abcdefghijklmno abcdefghijklmno abcdefghijklmno abcdefghijklmno abcdefghijklmno ";
            runOnMainSync(()->{EditText field=nameField(host.getWindow().getDecorView());field.setText(deletionFixture);field.setSelection(field.length());((android.view.inputmethod.InputMethodManager)host.getSystemService(Context.INPUT_METHOD_SERVICE)).restartInput(field);});
            android.view.accessibility.AccessibilityNodeInfo backspace=awaitNode("Backspace",false,10000);android.graphics.Rect deleteBounds=new android.graphics.Rect();backspace.getBoundsInScreen(deleteBounds);long deleteDown=android.os.SystemClock.uptimeMillis();
            MotionEvent deletePress=MotionEvent.obtain(deleteDown,deleteDown,MotionEvent.ACTION_DOWN,deleteBounds.centerX(),deleteBounds.centerY(),0);deletePress.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);getUiAutomation().injectInputEvent(deletePress,true);deletePress.recycle();Thread.sleep(2400);
            MotionEvent deleteUp=MotionEvent.obtain(deleteDown,android.os.SystemClock.uptimeMillis(),MotionEvent.ACTION_UP,deleteBounds.centerX(),deleteBounds.centerY(),0);deleteUp.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);getUiAutomation().injectInputEvent(deleteUp,true);deleteUp.recycle();
            String[] deleted={""};runOnMainSync(()->deleted[0]=nameField(host.getWindow().getDecorView()).getText().toString());check(deleted[0].length()<deletionFixture.length()-30&&(deleted[0].isEmpty()||deleted[0].endsWith(" ")),"held backspace advances to whole-word boundaries: "+deleted[0].length()+" / "+deletionFixture.length());Thread.sleep(400);runOnMainSync(()->check(nameField(host.getWindow().getDecorView()).getText().toString().equals(deleted[0]),"release stops accelerated deletion"));
            runOnMainSync(()->{EditText field=nameField(host.getWindow().getDecorView());field.setText("ety");field.setSelection(field.length());((android.view.inputmethod.InputMethodManager)host.getSystemService(Context.INPUT_METHOD_SERVICE)).restartInput(field);});
            android.view.accessibility.AccessibilityNodeInfo completion=awaitNode("Insert ety",false,10000);check(completion!=null,"ety prefix has an attested completion");
            String completionLabel=completion.getContentDescription().toString(),completionWord=completionLabel.substring(7,completionLabel.indexOf(", "));
            check(!completionWord.contains(" "),"real dictionary ranks a single word above etymologisch verwandt");saveFrame(c,"rc25-completion-order.png");completion.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_LONG_CLICK);
            check(awaitNode("Word definitions",false,10000)!=null&&awaitNode("Word etymology",false,10000)!=null,"suggestion hold opens complete word details");


        }catch(Throwable failure){
            android.graphics.Bitmap frame=getUiAutomation().takeScreenshot();if(frame!=null){try(java.io.FileOutputStream out=new java.io.FileOutputStream(new java.io.File(c.getExternalFilesDir(null),"rc24-failure.png"))){frame.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out);}finally{frame.recycle();}}
            for(android.view.accessibility.AccessibilityWindowInfo window:getUiAutomation().getWindows())android.util.Log.i("AMKTests",describe(window.getRoot()));throw failure;
        }finally{runOnMainSync(host::finish);library=ColorPaletteStore.load(c);library.delete(palette.id);ColorPaletteStore.write(c,library);}
    }
    private void saveFrame(Context c,String name)throws Exception{
        waitForIdleSync();Thread.sleep(200);android.graphics.Bitmap frame=getUiAutomation().takeScreenshot();
        if(frame!=null){try(java.io.FileOutputStream out=new java.io.FileOutputStream(new java.io.File(c.getExternalFilesDir(null),name))){frame.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out);}finally{frame.recycle();}}
    }
    private void edgeSwipe(Context c)throws Exception{
        android.graphics.Rect bounds=new android.graphics.Rect();boolean found=false;
        for(android.view.accessibility.AccessibilityWindowInfo window:getUiAutomation().getWindows())if(window.getType()==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD){window.getBoundsInScreen(bounds);found=true;break;}
        check(found,"IME window exposes edge swipe bounds");float x=bounds.left+Ui.dp(c,8),y=bounds.bottom-Ui.dp(c,130),end=bounds.centerX();long down=android.os.SystemClock.uptimeMillis();
        for(int step=0;step<=9;step++){
            int action=step==0?MotionEvent.ACTION_DOWN:step==9?MotionEvent.ACTION_UP:MotionEvent.ACTION_MOVE;
            MotionEvent event=MotionEvent.obtain(down,android.os.SystemClock.uptimeMillis(),action,x+(end-x)*Math.min(step,8)/8f,y,0);event.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);getUiAutomation().injectInputEvent(event,true);event.recycle();Thread.sleep(25);
        }Thread.sleep(100);
    }
    private void verifyFallback(Context c,SharedPreferences prefs)throws Exception{
        for(String code:LanguageEngine.AVAILABLE_CODES)prefs.edit().putInt(code,code.equals("en")?1:0).apply();prefs.edit().putBoolean("confirmed",true).putString("theme","white").apply();
        DictionaryStore local=new DictionaryStore();check(local.open(c),"local dictionary opens for origin baseline");String candidate=null,language=null;for(String[] fixture:new String[][]{{"fr","chaussette"},{"fr","chausson"},{"tr","muvaffakiyet"},{"hu","napraforgó"},{"es","desenlace"}})if(local.etymologies(fixture[0],fixture[1]).isEmpty()&&!new OnlineWordNotes().lookup(c,fixture[0],fixture[1]).origins.isEmpty()){language=fixture[0];candidate=fixture[1];break;}local.close();check(candidate!=null,"fallback fixture absent locally and available online");final String word=candidate,source=language;prefs.edit().putInt(source,1).apply();
        ColorPaletteLibrary library=ColorPaletteStore.load(c);ColorPaletteLibrary.Entry palette=library.save("Fallback fixture",new int[]{0xffc4bfab,0xff182834,0xffffffff});ColorPaletteStore.write(c,library);
        android.accessibilityservice.AccessibilityServiceInfo info=getUiAutomation().getServiceInfo();info.flags|=android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;getUiAutomation().setServiceInfo(info);
        Activity host=startActivitySync(new Intent(c,SetupActivity.class).putExtra("rename-palette",palette.id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));waitForIdleSync();
        try{
            runOnMainSync(()->{EditText field=nameField(host.getWindow().getDecorView());field.requestFocus();field.setText(word+" ");field.setSelection(field.length());android.view.inputmethod.InputMethodManager input=(android.view.inputmethod.InputMethodManager)host.getSystemService(Context.INPUT_METHOD_SERVICE);input.restartInput(field);input.showSoftInput(field,android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);});
            android.view.accessibility.AccessibilityNodeInfo original=awaitNode("Original word "+word,false,180000);check(original!=null,"missing-origin word appears in IME");original.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK);
            android.view.accessibility.AccessibilityNodeInfo panel=awaitNode("Word etymology",false,3000);
            if(panel==null){android.view.accessibility.AccessibilityNodeInfo en=awaitNode(source.toUpperCase(Locale.ROOT),true,3000);check(en!=null,"unknown source offers language choice");en.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK);panel=awaitNode("Word etymology",false,15000);}
            check(panel!=null,"etymology panel opens");String text="";long end=android.os.SystemClock.uptimeMillis()+25000;
            do{panel=findNode("Word etymology",false);text=longestText(panel);if(text.length()>30&&!text.contains("No etymology available"))break;Thread.sleep(200);}while(android.os.SystemClock.uptimeMillis()<end);
            check(text.length()>30&&!text.contains("No etymology available"),"live missing etymology fetched and displayed: "+text);saveFrame(c,"rc26-online-etymology.png");
        }finally{runOnMainSync(host::finish);}
    }
    private String longestText(android.view.accessibility.AccessibilityNodeInfo node){
        if(node==null)return "";String best=node.getText()==null?"":node.getText().toString();for(int i=0;i<node.getChildCount();i++){String value=longestText(node.getChild(i));if(value.length()>best.length())best=value;}return best;
    }
    private void verifyLandscape(Context c,SharedPreferences prefs)throws Exception{
        prefs.edit().putString("theme","white").putString("layout","QWERTY").putInt("en",1).putInt("es",1).putBoolean("confirmed",true).apply();
        ColorPaletteLibrary library=ColorPaletteStore.load(c);ColorPaletteLibrary.Entry palette=library.save("Landscape fixture",new int[]{0xffc4bfab,0xff182834,0xffffffff});ColorPaletteStore.write(c,library);
        android.accessibilityservice.AccessibilityServiceInfo info=getUiAutomation().getServiceInfo();info.flags|=android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;getUiAutomation().setServiceInfo(info);
        Activity host=startActivitySync(new Intent(c,SetupActivity.class).putExtra("rename-palette",palette.id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));waitForIdleSync();
        try{
            check(c.getResources().getConfiguration().orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE,"landscape test display active");
            android.view.accessibility.AccessibilityNodeInfo q=null;long ready=android.os.SystemClock.uptimeMillis()+15000;
            do{for(android.view.accessibility.AccessibilityWindowInfo window:getUiAutomation().getWindows())if(window.getType()==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD)q=findNode(window.getRoot(),"q",false);if(q!=null)break;Thread.sleep(100);}while(android.os.SystemClock.uptimeMillis()<ready);check(q!=null,"landscape IME letter exposed");
            android.graphics.Rect key=new android.graphics.Rect();q.getBoundsInScreen(key);
            Bundle chars=new Bundle();chars.putInt(android.view.accessibility.AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_START_INDEX,0);chars.putInt(android.view.accessibility.AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_LENGTH,1);q.refreshWithExtraData(android.view.accessibility.AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY,chars);
            android.os.Parcelable[] boxes=q.getExtras().getParcelableArray(android.view.accessibility.AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY);check(boxes!=null&&boxes.length==1&&boxes[0]!=null,"landscape glyph location exposed");
            android.graphics.RectF glyph=(android.graphics.RectF)boxes[0];check(glyph.top>=key.top&&glyph.bottom<=key.bottom,"landscape glyph fits key vertically");check(Math.abs(glyph.centerY()-key.exactCenterY())<=Ui.dp(c,3),"landscape glyph vertically centered");check(Math.abs(glyph.centerX()-key.exactCenterX())<=Ui.dp(c,3),"landscape glyph horizontally centered");
            check(key.height()==Ui.dp(c,26),"landscape key remains proportionate");saveFrame(c,"rc26-landscape.png");
        }finally{runOnMainSync(host::finish);}
    }
    private void tapNode(android.view.accessibility.AccessibilityNodeInfo node)throws Exception{
        check(node!=null,"tap control exists");waitForIdleSync();Thread.sleep(100);CharSequence description=node.getContentDescription();if(description!=null)node=awaitNode("="+description,false,3000);check(node!=null&&node.refresh(),"tap control is current");android.graphics.Rect bounds=new android.graphics.Rect();node.getBoundsInScreen(bounds);check(!bounds.isEmpty(),"tap control is laid out");tapPoint(bounds.centerX(),bounds.centerY());
    }
    private void tapPoint(float x,float y)throws Exception{
        long down=android.os.SystemClock.uptimeMillis();
        for(int action:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP}){MotionEvent event=MotionEvent.obtain(down,android.os.SystemClock.uptimeMillis(),action,x,y,0);event.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);getUiAutomation().injectInputEvent(event,true);event.recycle();Thread.sleep(50);}
    }
    private void touchCharacter(android.view.accessibility.AccessibilityNodeInfo note,int offset,boolean hold)throws Exception{
        Bundle chars=new Bundle();chars.putInt(android.view.accessibility.AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_START_INDEX,offset);chars.putInt(android.view.accessibility.AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_LENGTH,1);
        note.refreshWithExtraData(android.view.accessibility.AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY,chars);
        android.os.Parcelable[] boxes=note.getExtras().getParcelableArray(android.view.accessibility.AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY);check(boxes!=null&&boxes.length==1&&boxes[0]!=null,"word touch location available");
        android.graphics.RectF bounds=(android.graphics.RectF)boxes[0];long down=android.os.SystemClock.uptimeMillis();
        MotionEvent press=MotionEvent.obtain(down,down,MotionEvent.ACTION_DOWN,bounds.centerX(),bounds.centerY(),0);press.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);getUiAutomation().injectInputEvent(press,true);press.recycle();if(hold)Thread.sleep(ViewConfiguration.getLongPressTimeout()+200);
        MotionEvent release=MotionEvent.obtain(down,android.os.SystemClock.uptimeMillis(),MotionEvent.ACTION_UP,bounds.centerX(),bounds.centerY(),0);release.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);getUiAutomation().injectInputEvent(release,true);release.recycle();
    }
    private String describe(android.view.accessibility.AccessibilityNodeInfo node){if(node==null)return "";StringBuilder out=new StringBuilder();if(node.isVisibleToUser())out.append(node.getText()).append(" [").append(node.getContentDescription()).append("]\n");for(int i=0;i<node.getChildCount();i++)out.append(describe(node.getChild(i)));return out.toString();}
    private android.view.accessibility.AccessibilityNodeInfo firstParagraph(android.view.accessibility.AccessibilityNodeInfo node){
        if(node==null)return null;CharSequence text=node.getText();if(text!=null&&text.length()>15&&!node.isClickable())return node;
        for(int i=0;i<node.getChildCount();i++){android.view.accessibility.AccessibilityNodeInfo found=firstParagraph(node.getChild(i));if(found!=null)return found;}return null;
    }
    private android.view.accessibility.AccessibilityNodeInfo awaitNode(String value,boolean text,long timeout)throws Exception{
        long end=android.os.SystemClock.uptimeMillis()+timeout;android.view.accessibility.AccessibilityNodeInfo found;
        do{found=findNode(value,text);if(found!=null)return found;Thread.sleep(100);}while(android.os.SystemClock.uptimeMillis()<end);return null;
    }
    private android.view.accessibility.AccessibilityNodeInfo findNode(String value,boolean text){
        for(android.view.accessibility.AccessibilityWindowInfo window:getUiAutomation().getWindows()){android.view.accessibility.AccessibilityNodeInfo found=findNode(window.getRoot(),value,text);if(found!=null)return found;}return null;
    }
    private android.view.accessibility.AccessibilityNodeInfo findNode(android.view.accessibility.AccessibilityNodeInfo node,String value,boolean text){
        if(node==null)return null;CharSequence actual=text?node.getText():node.getContentDescription();if(actual!=null&&(value.startsWith("=")?actual.toString().equalsIgnoreCase(value.substring(1)):actual.toString().toLowerCase(Locale.ROOT).startsWith(value.toLowerCase(Locale.ROOT)))&&node.isVisibleToUser())return node;
        for(int i=0;i<node.getChildCount();i++){android.view.accessibility.AccessibilityNodeInfo found=findNode(node.getChild(i),value,text);if(found!=null)return found;}return null;
    }
    private EditText nameField(View view){if(view instanceof EditText&&"Color name".contentEquals(view.getContentDescription()))return (EditText)view;if(view instanceof ViewGroup)for(int i=0;i<((ViewGroup)view).getChildCount();i++){EditText found=nameField(((ViewGroup)view).getChildAt(i));if(found!=null)return found;}return null;}
    private static Context localized(Context c,String language){android.content.res.Configuration cfg=new android.content.res.Configuration(c.getResources().getConfiguration());cfg.setLocales(new android.os.LocaleList(java.util.Locale.forLanguageTag(language)));return c.createConfigurationContext(cfg);}
    private void click(View v,String label){Button found=find(v,UiText.text(v.getContext(),label));if(found==null)throw new AssertionError("Missing control "+label);found.performClick();}
    private Button find(View v,String text){if(v instanceof Button&&text.contentEquals(((Button)v).getText()))return (Button)v;if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){Button b=find(g.getChildAt(i),text);if(b!=null)return b;}}return null;}
}
