package com.emili.adaptivekeyboard;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.provider.Settings;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;

public final class SetupActivity extends Activity {
    private KeyboardTheme menuTheme;
    private ScrollView menuScroll;
    private KeyboardAppearance appearance;
    private Button done,plus,update;
    /** Owner, 3 Dec 2026: "Update AMK", only when Google Play has an update for this install (AppUpdate). */
    private AppUpdate updates;
    private final Runnable updateListener=()->runOnUiThread(this::showUpdate);
    /** Rate AMK: Google Play's review card, in the app only, once RatePrompt says real use has happened. */
    private boolean ratingChecked;
    private void askForRatingIfDue(){
        if(ratingChecked)return;ratingChecked=true; // once per app start
        SharedPreferences prefs=Preferences.get(this);long now=System.currentTimeMillis();
        RatePrompt state=Preferences.rating(prefs).used(now,false);
        if(state.due(now)){state.asked(now);new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(()->{if(!isFinishing())StoreServices.requestReview(this);},2000);}
        Preferences.saveRating(prefs,state);
    }
    private void showUpdate(){if(update!=null&&!isDestroyed())update.setVisibility(updates.shown()?View.VISIBLE:View.GONE);}
    /** The note shown under the Android keyboard warning (localized in ui-localizations.json). */
    // Owner, 1 Dec 2026: says exactly what is sent and when (cloud phrase translation, online word notes),
    // matching the privacy information; the old absolute claim about typed text stopped being true.
    static final String ANDROID_WARNING_NOTE="AMK works out suggestions on this phone and keeps no typing history. It sends text in only two cases. With cloud translation turned on, a phrase you ask the Owl to translate, and dictionary notes the phone can't translate itself, go to Google Cloud Translation through AMK's server. When you open a word's details, that one word can be looked up on Kaikki.org (Wiktionary). Nothing is sent from password, private, web address or email fields. Dictionary and translation-model downloads use the Internet, and Google's translation SDK may send performance and usage metrics. Saved words and reports stay on this device unless you export them. Privacy information has the details.";
    private BroadcastReceiver calendarReceiver;
    private final SharedPreferences.OnSharedPreferenceChangeListener themeListener=(prefs,key)->{if(KeyboardTheme.isPreference(key))syncMenuTheme();};
    private final CompoundButton[] selected=new CompoundButton[LanguageEngine.AVAILABLE_CODES.length];
    private final TextView[] packStatus=new TextView[LanguageEngine.AVAILABLE_CODES.length];
    private final java.util.concurrent.ExecutorService downloads=java.util.concurrent.Executors.newSingleThreadExecutor();
    private final java.util.Set<String> queued=java.util.Collections.synchronizedSet(new java.util.HashSet<>());
    /** Owner, rc46: installed packs say honestly whether the offline library is still being prepared (LibraryBuild). */
    private final Runnable libraryListener=()->runOnUiThread(this::refreshReady);
    private void refreshReady(){
        if(isDestroyed())return;
        String state=LanguagePacks.LIBRARY.readyStatus(),shown=state.equals("Ready offline")?UiText.text(this,state):state;
        for(int i=0;i<packStatus.length;i++){
            String code=LanguageEngine.AVAILABLE_CODES[i];
            if(packStatus[i]==null||selected[i]==null||!selected[i].isChecked()||queued.contains(code)||LanguagePacks.keyboardOnly(this,code)||!LanguagePacks.installed(this,code))continue;
            showStatus(i,shown);
        }
    }
    private boolean updatingLanguages;
    private android.net.ConnectivityManager connectivity;
    private final android.net.ConnectivityManager.NetworkCallback networkCallback=new android.net.ConnectivityManager.NetworkCallback(){
        @Override public void onCapabilitiesChanged(android.net.Network network,android.net.NetworkCapabilities capabilities){
            if(capabilities.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED))runOnUiThread(()->retrySelected());
        }
    };
    @Override protected void onStart(){super.onStart();Preferences.get(this).registerOnSharedPreferenceChangeListener(themeListener);calendarReceiver=KeyboardTheme.watchCalendar(this,this::syncMenuTheme);connectivity=(android.net.ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);connectivity.registerDefaultNetworkCallback(networkCallback);retrySelected();}
    @Override protected void onStop(){Preferences.get(this).unregisterOnSharedPreferenceChangeListener(themeListener);unregisterReceiver(calendarReceiver);if(connectivity!=null)connectivity.unregisterNetworkCallback(networkCallback);super.onStop();}
    private void retrySelected(){
        if(isDestroyed())return;boolean unmetered=LanguagePacks.unmetered(this);
        for(int i=0;i<selected.length;i++)if(selected[i]!=null&&selected[i].isChecked()){
            // P6 item 7: updates from an earlier catalog wait for an unmetered network.
            String code=LanguageEngine.AVAILABLE_CODES[i];
            if(LanguagePacks.outdated(this,code)&&!unmetered){showStatus(i,UiText.text(this,"Update waiting for Wi-Fi"));continue;}
            downloadLanguage(i);
        }
    }
    /** Owner, 4 Dec 2026: only the download percentage (or a problem) under a language; otherwise nothing (LanguageStatus). */
    private void showStatus(int i,String state){
        String shown=LanguageStatus.shown(state);
        packStatus[i].setText(shown);packStatus[i].setVisibility(shown.isEmpty()?View.GONE:View.VISIBLE);
    }
    @Override protected void onDestroy(){downloads.shutdown();super.onDestroy();}
    private void downloadLanguage(int i){
        final String code=LanguageEngine.AVAILABLE_CODES[i];
        if(LanguagePacks.keyboardOnly(this,code)){showStatus(i,UiText.text(this,LanguagePacks.KEYBOARD_ONLY));return;}
        if(LanguagePacks.installed(this,code)||!queued.add(code))return;
        final boolean update=LanguagePacks.outdated(this,code);
        // Owner, rc46: never a silent "Queued": downloads no longer wait for the offline library, only for each other.
        showStatus(i,update?UiText.text(this,"Updating dictionary…"):LibraryBuild.waitingStatus(LanguagePacks.size(this,code)));
        LanguagePacks.queue(code);
        downloads.execute(()->{boolean cancelled=false;
            try{LanguagePacks.download(getApplicationContext(),code,state->runOnUiThread(()->{if(!isDestroyed()&&selected[i].isChecked())showStatus(i,update&&!"Ready offline".equals(state)?UiText.text(this,"Updating dictionary…")+" · "+state:UiText.text(this,state));}));}
            catch(Exception e){cancelled=e instanceof java.io.InterruptedIOException&&"Download deselected".equals(e.getMessage());if(!cancelled)runOnUiThread(()->{if(!isDestroyed()&&selected[i].isChecked())showStatus(i,LanguagePacks.failureMessage(e));});}
            finally{queued.remove(code);if(cancelled)runOnUiThread(()->{if(!isDestroyed()&&selected[i].isChecked())downloadLanguage(i);});}});
    }
    private void removeLanguage(int i){
        final String code=LanguageEngine.AVAILABLE_CODES[i];
        if(LanguagePacks.keyboardOnly(this,code)){showStatus(i,UiText.text(this,LanguagePacks.KEYBOARD_ONLY));return;}
        if(!LanguagePacks.installed(this,code)){showStatus(i,"Not downloaded · "+LanguagePacks.size(this,code));return;}showStatus(i,"Removing dictionary…");
        downloads.execute(()->{try{
            if(!Preferences.enabled(getApplicationContext()).contains(code))LanguagePacks.remove(getApplicationContext(),code);
            runOnUiThread(()->{if(!isDestroyed()&&!selected[i].isChecked())showStatus(i,"Not downloaded · "+LanguagePacks.size(this,code));});
        }catch(Exception e){runOnUiThread(()->{if(!isDestroyed())showStatus(i,"Could not remove dictionary · reopen AMK to retry");});}});
    }
    private LinearLayout body;

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        menuTheme=KeyboardTheme.get(this);
        ScrollView scroll=Ui.scrollbars(new ScrollView(this));menuScroll=scroll;scroll.setFillViewport(true);scroll.setBackgroundColor(menuTheme.background);
        body=new LinearLayout(this); body.setOrientation(LinearLayout.VERTICAL);
        // Keep the hidden palette-name editor from pulling first launch down the page.
        body.setFocusableInTouchMode(true);body.setDescendantFocusability(android.view.ViewGroup.FOCUS_BEFORE_DESCENDANTS);body.requestFocus();
        body.setPadding(dp(22),dp(24),dp(22),dp(30)); scroll.addView(body);
        // Target 35 uses edge-to-edge; reserve system bars without reserving the IME twice.
        scroll.setOnApplyWindowInsetsListener((v,insets)-> {
            if(android.os.Build.VERSION.SDK_INT>=30){
                android.graphics.Insets bars=insets.getInsets(WindowInsets.Type.systemBars());
                v.setPadding(bars.left,bars.top,bars.right,bars.bottom);
            }else{
                v.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),insets.getSystemWindowInsetRight(),insets.getStableInsetBottom());
            }
            return insets;
        });
        setContentView(scroll);
        TextView brand=text("AMK",22);brand.setGravity(Gravity.CENTER); Ui.bold(brand); add(brand,0);
        android.widget.ImageView logo=new android.widget.ImageView(this);logo.setImageResource(getResources().getIdentifier("icon_foreground","drawable",getPackageName()));logo.setBackground(Ui.background(android.graphics.Color.rgb(0,95,96),12,this));logo.setContentDescription("AMK");LinearLayout.LayoutParams logoSize=new LinearLayout.LayoutParams(dp(132),dp(132));logoSize.gravity=Gravity.CENTER;logoSize.topMargin=dp(24);body.addView(logo,logoSize);
        TextView title=text("Your languages.\nOne keyboard.",32); Ui.bold(title); add(title,14);
        add(text("Adaptive Multilingual Keyboard",16),12);
        // Between the subtitle and Enable AMK, in the Done button's colours; a tap gets the update from Google Play.
        updates=UpdateButton.updates(this);update=UpdateButton.create(this,12);update.setOnClickListener(v->updates.tap(this,StoreServices::startUpdate));
        add(update,14,52);UpdateButton.paint(update,12,this);showUpdate();UpdateButton.check(this,this); // once per app start, off the main thread
        SharedPreferences prefs=Preferences.get(this);
        LinearLayout enableHeading=new LinearLayout(this);enableHeading.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        TextView eye=text("\uD80C\uDC80",30);
        eye.setTypeface(android.graphics.Typeface.createFromAsset(getAssets(),"fonts/NotoSansEgyptianHieroglyphs-Regular.ttf"));
        eye.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        enableHeading.addView(eye);
        TextView enableTitle=text("Enable AMK",20);
        LinearLayout.LayoutParams enableTitleLayout=new LinearLayout.LayoutParams(0,-2,1);enableTitleLayout.setMarginStart(dp(12));
        enableHeading.addView(enableTitle,enableTitleLayout);add(enableHeading,24);
        add(text("Go to Android settings, then choose AMK as your keyboard.",15),10);
        Button enable=Ui.button(this,"Open keyboard settings"); enable.setOnClickListener(v->startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))); add(enable,14,52);
        // Restored at the owner's request (28 Nov 2026, legal): Android warns that a keyboard can collect what you type.
        // Shown right where the user turns AMK on; the same text stays in Privacy information.
        // Owner, 3 Dec 2026: "Your phone shows a warning but don't worry", then an arrow; the paragraph starts hidden.
        LinearLayout warningRow=new LinearLayout(this);warningRow.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        TextView warningTitle=text("Your phone shows a warning but don't worry",16);Ui.bold(warningTitle);warningTitle.setTag("android-warning-note");warningRow.addView(warningTitle,new LinearLayout.LayoutParams(0,-2,1));
        TextView warningArrow=text("▸",22);warningArrow.setGravity(Gravity.CENTER);warningArrow.setMinWidth(dp(48));warningArrow.setMinHeight(dp(48));warningArrow.setTag("android-warning-arrow");
        warningArrow.setAccessibilityDelegate(new View.AccessibilityDelegate(){@Override public void onInitializeAccessibilityNodeInfo(View host,android.view.accessibility.AccessibilityNodeInfo info){super.onInitializeAccessibilityNodeInfo(host,info);info.setClassName(Button.class.getName());}});
        warningRow.addView(warningArrow,new LinearLayout.LayoutParams(-2,-2));add(warningRow,14);
        TextView warningNote=text(ANDROID_WARNING_NOTE,14);add(warningNote,6);
        Disclosure warningState=new Disclosure();
        Runnable showWarning=()->{
            warningNote.setVisibility(warningState.expanded()?View.VISIBLE:View.GONE);warningArrow.setText(warningState.arrow());
            warningArrow.setContentDescription(UiText.text(this,warningState.action()));
            if(android.os.Build.VERSION.SDK_INT>=30)warningArrow.setStateDescription(UiText.text(this,warningState.state()));
        };
        showWarning.run();
        View.OnClickListener toggleWarning=v->{warningState.toggle();showWarning.run();warningArrow.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_SELECTED);};
        warningArrow.setOnClickListener(toggleWarning);warningTitle.setOnClickListener(toggleWarning);
        // Owner, 16 Dec 2026: the selected languages, then the 9 most learned under "Languages", then an arrow for the rest;
        // the search icon still finds any (LanguageMenu). The order is fixed while the screen is open, so a row never jumps.
        LinearLayout languagesHeader=new LinearLayout(this);languagesHeader.setGravity(Gravity.CENTER_VERTICAL);
        TextView languagesTitle=text("Your languages",20);languagesHeader.addView(languagesTitle,new LinearLayout.LayoutParams(0,-2,1));
        EditText languageSearch=new EditText(this);languageSearch.setHint(UiText.text(this,"Search languages"));languageSearch.setSingleLine(true);languageSearch.setTextColor(menuTheme.symbol);languageSearch.setHintTextColor((menuTheme.symbol&0x00ffffff)|0x8c000000);
        languageSearch.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);languageSearch.setVisibility(View.GONE);languageSearch.setContentDescription(UiText.text(this,"Search languages"));
        languagesHeader.addView(languageSearch,new LinearLayout.LayoutParams(0,-2,1));
        ImageButton searchButton=new ImageButton(this);searchButton.setImageResource(getResources().getIdentifier("amk_search","drawable",getPackageName()));searchButton.setColorFilter(menuTheme.symbol);
        searchButton.setBackground(Ui.background(menuTheme.key,22,this));searchButton.setContentDescription(UiText.text(this,"Search languages"));
        LinearLayout.LayoutParams searchSize=new LinearLayout.LayoutParams(dp(44),dp(44));searchSize.leftMargin=dp(8);languagesHeader.addView(searchButton,searchSize);
        add(languagesHeader,24);
        TextView languagesHelp=text("Check a language to download its dictionary. Uncheck it to remove the download. Installed dictionaries work offline.",16);add(languagesHelp,12);
        java.util.Set<String> enabledLanguages=Preferences.enabled(this);
        final java.util.Set<String> onAtOpen=new java.util.HashSet<>(enabledLanguages);
        java.util.List<String> offered=new java.util.ArrayList<>();for(int i:UiText.languageOrder(this))offered.add(LanguageEngine.AVAILABLE_CODES[i]);
        final java.util.Map<String,View> languageEntries=new java.util.LinkedHashMap<>();final java.util.Map<String,TextView> sectionLabels=new java.util.HashMap<>();
        final TextView searchResult=text("",13);searchResult.setVisibility(View.GONE);add(searchResult,10);
        String lastSection=null;final LinearLayout[] moreRow={null};
        for(String code:LanguageMenu.order(offered,onAtOpen)) {
            int i=java.util.Arrays.asList(LanguageEngine.AVAILABLE_CODES).indexOf(code);
            String section=LanguageMenu.listed(code,onAtOpen)?LanguageMenu.section(code,onAtOpen):null;
            if(section!=null&&!section.equals(lastSection)){TextView label=text(section,13);label.setAlpha(0.7f);add(label,14);sectionLabels.put(section,label);lastSection=section;}
            if(section==null&&moreRow[0]==null){moreRow[0]=new LinearLayout(this);moreRow[0].setGravity(Gravity.START|Gravity.CENTER_VERTICAL);add(moreRow[0],6);}
            LinearLayout entry=new LinearLayout(this);entry.setOrientation(LinearLayout.VERTICAL);
            LinearLayout row=new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(0,dp(4),0,dp(4));
            Switch check=Ui.toggle(this); check.setText(UiText.text(this,LanguageEngine.name(code))); check.setTextSize(20); check.setTextColor(menuTheme.symbol);
            check.setChecked(enabledLanguages.contains(code));
            selected[i]=check; row.addView(check,new LinearLayout.LayoutParams(0,dp(52),1));
            entry.addView(row,new LinearLayout.LayoutParams(-1,-2));
            String initial=LanguagePacks.keyboardOnly(this,code)?UiText.text(this,LanguagePacks.KEYBOARD_ONLY):LanguagePacks.installed(this,code)?"Ready offline":LanguagePacks.outdated(this,code)?"Updating dictionary…":"Not downloaded · "+LanguagePacks.size(this,code);packStatus[i]=text("",12);entry.addView(packStatus[i],new LinearLayout.LayoutParams(-1,-2));showStatus(i,initial);
            add(entry,0);languageEntries.put(code,entry);
        }
        int hidden=0;for(String code:languageEntries.keySet())if(!LanguageMenu.listed(code,onAtOpen))hidden++;
        TextView moreTitle=text("",16);TextView moreArrow=text("▸",22);moreArrow.setGravity(Gravity.CENTER);moreArrow.setMinWidth(dp(48));moreArrow.setMinHeight(dp(48));moreArrow.setTag("language-more-arrow");
        moreArrow.setAccessibilityDelegate(new View.AccessibilityDelegate(){@Override public void onInitializeAccessibilityNodeInfo(View host,android.view.accessibility.AccessibilityNodeInfo info){super.onInitializeAccessibilityNodeInfo(host,info);info.setClassName(Button.class.getName());}});
        if(moreRow[0]!=null){moreRow[0].addView(moreTitle,new LinearLayout.LayoutParams(0,-2,1));moreRow[0].addView(moreArrow,new LinearLayout.LayoutParams(-2,-2));}
        final Disclosure moreState=new Disclosure();final int hiddenCount=hidden;
        final boolean[] searching={false};
        Runnable filter=()->{
            String query=languageSearch.getText().toString();int found=0;
            for(java.util.Map.Entry<String,View> e:languageEntries.entrySet()){
                String code=e.getKey();boolean shown=searching[0]?LanguageMenu.matches(query,UiText.text(this,LanguageEngine.name(code)),LanguageEngine.name(code),code):LanguageMenu.listed(code,onAtOpen,moreState.expanded());
                e.getValue().setVisibility(shown?View.VISIBLE:View.GONE);if(shown)found++;
            }
            for(TextView label:sectionLabels.values())label.setVisibility(searching[0]?View.GONE:View.VISIBLE);
            if(moreRow[0]!=null){moreRow[0].setVisibility(searching[0]?View.GONE:View.VISIBLE);moreArrow.setText(moreState.arrow());
                moreTitle.setText(moreState.expanded()?UiText.text(this,"Show fewer languages"):String.format(java.util.Locale.ROOT,UiText.text(this,"Show %d more languages"),hiddenCount));
                moreArrow.setContentDescription(moreTitle.getText());if(android.os.Build.VERSION.SDK_INT>=30)moreArrow.setStateDescription(UiText.text(this,moreState.state()));}
            searchResult.setVisibility(searching[0]&&!query.trim().isEmpty()?View.VISIBLE:View.GONE);
            searchResult.setText(found==0?UiText.text(this,"No language matches"):found==1?UiText.text(this,"1 found"):String.format(java.util.Locale.ROOT,UiText.text(this,"%d found"),found));
        };
        java.util.function.Consumer<Boolean> openSearch=open->{
            searching[0]=open;languagesTitle.setVisibility(open?View.GONE:View.VISIBLE);languageSearch.setVisibility(open?View.VISIBLE:View.GONE);languagesHelp.setVisibility(open?View.GONE:View.VISIBLE);
            searchButton.setImageResource(getResources().getIdentifier(open?"amk_search_close":"amk_search","drawable",getPackageName()));searchButton.setContentDescription(UiText.text(this,open?"Close search":"Search languages"));
            InputMethodManager keyboard=(InputMethodManager)getSystemService(INPUT_METHOD_SERVICE);
            if(open){languageSearch.requestFocus();if(keyboard!=null)keyboard.showSoftInput(languageSearch,InputMethodManager.SHOW_IMPLICIT);}
            else{languageSearch.setText("");if(keyboard!=null)keyboard.hideSoftInputFromWindow(languageSearch.getWindowToken(),0);}
            filter.run();
        };
        searchButton.setOnClickListener(v->openSearch.accept(!searching[0]));View.OnClickListener toggleMore=v->{moreState.toggle();filter.run();};moreArrow.setOnClickListener(toggleMore);moreTitle.setOnClickListener(toggleMore);
        languageSearch.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence t,int a,int b,int c){}public void onTextChanged(CharSequence t,int a,int b,int c){}public void afterTextChanged(android.text.Editable e){filter.run();}});
        filter.run();
        for(CompoundButton check:selected)if(check!=null)check.setOnCheckedChangeListener((button,on)->{
            if(updatingLanguages)return;
            if(!saveLanguages()){
                updatingLanguages=true;button.setChecked(true);updatingLanguages=false;
                Toast.makeText(this,UiText.text(this,"Select at least one language"),Toast.LENGTH_SHORT).show();
            }else{for(int i=0;i<selected.length;i++)if(selected[i]==button){if(on)downloadLanguage(i);else removeLanguage(i);}}
        });
        saveLanguages();
        for(int i=0;i<selected.length;i++){if(selected[i]==null)continue;if(selected[i].isChecked())downloadLanguage(i);else removeLanguage(i);}
        Preferences.dropRetired(this);
        add(text("Customize keyboard",24),26);
        appearance=new KeyboardAppearance(this,()->Toast.makeText(this,UiText.text(this,"Saved"),Toast.LENGTH_SHORT).show(),this::previewMenuTheme);add(appearance,12);
        if(getIntent().getBooleanExtra("new-palette",false))appearance.post(()->appearance.loadNewPaletteDraft(getIntent()));
        // The keyboard menu's Update AMK opens the app, which starts Google Play's update screen.
        if(getIntent().getBooleanExtra("start-update",false))body.post(()->updates.tap(this,StoreServices::startUpdate));
        String rename=getIntent().getStringExtra("rename-palette");if(rename!=null)appearance.post(()->appearance.renamePalette(rename));
        // Owner, 28 Nov 2026: "Add your own words" is now "Your words".
        Button personal=menuButton("Your words");personal.setOnClickListener(v->startActivity(new Intent(this,PersonalWordsActivity.class)));add(personal,12,52);
        Button favorites=menuButton(UiText.text(this,"Favorites"));favorites.setCompoundDrawablesWithIntrinsicBounds(new RoundedStarDrawable(this,Ui.INK),null,null,null);favorites.setCompoundDrawablePadding(dp(10));favorites.setOnClickListener(v->startActivity(new Intent(this,FavoritesActivity.class)));add(favorites,16,52);
        if(CloudTranslation.configured()){
            // Owner decision (28 Nov 2026): AMK Plus stays hidden until the free monthly phrases are used, so the
            // cloud translation switch lives here in the main menu, not only on the AMK Plus screen.
            Switch cloud=Ui.toggle(this);cloud.setText(UiText.text(this,"Allow cloud translation"));cloud.setTextSize(18);cloud.setChecked(CloudTranslation.allowed(this));
            cloud.setOnCheckedChangeListener((view,checked)->{CloudTranslation.setAllowed(this,checked);if(checked)CloudTranslation.refresh(this,this::updatePlusLabel);});
            add(cloud,16,52);
            add(text(UiText.text(this,"When on, AMK sends only the phrase you choose to translate to Google Cloud Translation, through AMK's server, when on-device translation can't do it or when you long-press a language. Never from password, private (incognito), web address or email fields. AMK does not store the text."),14),6);
        }
        done=Ui.button(this,"Done");
        done.setGravity(Gravity.CENTER);
        done.setOnClickListener(v->showCompletion());
        add(done,26,52);
        // The app's one entry to the premium screen, directly under Done, in the main menu button style.
        plus=menuButton(CloudPolicy.menuLabel(CloudTranslation.status(this).tier));plus.setGravity(Gravity.CENTER);plus.setOnClickListener(v->startActivity(new Intent(this,PlusActivity.class)));add(plus,12,52);if(!CloudTranslation.plusVisible(this))plus.setVisibility(View.GONE);
        Button tutorial=footerButton("Replay tutorial");tutorial.setOnClickListener(v->{TutorialScreen screen=new TutorialScreen(this,()->{finish();startActivity(new Intent(this,SetupActivity.class));});setContentView(screen);Ui.insetScreen(screen);});add(tutorial,16);
        Button privacy=footerButton("Privacy information");privacy.setOnClickListener(v->showPrivacy());add(privacy,16);
        Button erase=footerButton("Delete my data");erase.setOnClickListener(v->confirmDeleteData());add(erase,4);
        Button credits=footerButton("Dictionary sources and licenses");credits.setOnClickListener(v->showCredits());add(credits,4);
        Button improvements=footerButton("Improvements");improvements.setOnClickListener(v->startActivity(new Intent(this,ImprovementsActivity.class)));add(improvements,4);
        paintMenuTheme(menuTheme);
        if(rename==null&&!getIntent().getBooleanExtra("new-palette",false)){
            // The embedded appearance editor requests focus while constructing itself.
            // Restore neutral focus only for a normal menu visit; explicit renaming still opens input.
            body.requestFocus();scroll.post(()->scroll.scrollTo(0,0));
        }
    }
    @Override protected void onPause(){LanguagePacks.LIBRARY.unlisten(libraryListener);updates.unlisten(updateListener);super.onPause();}
    @Override protected void onResume(){super.onResume();LanguagePacks.LIBRARY.listen(libraryListener);refreshReady();updates.listen(updateListener);showUpdate();StoreServices.resumeUpdate(this);askForRatingIfDue();syncMenuTheme();updatePlusLabel();CloudTranslation.refresh(this,this::updatePlusLabel);}
    /** Shown only at the free monthly limit or with a purchase (owner, 28 Nov 2026); "AMK Plus active" with Plus or Family. */
    private void updatePlusLabel(){
        if(plus==null||isFinishing())return;
        plus.setText(UiText.text(this,CloudPolicy.menuLabel(CloudTranslation.status(this).tier)));
        plus.setVisibility(CloudTranslation.plusVisible(this)?View.VISIBLE:View.GONE);
    }
    private void syncMenuTheme(){
        if(body==null||!body.isAttachedToWindow())return;
        if(appearance!=null)appearance.syncAppliedColors();
    }
    private void previewMenuTheme(KeyboardTheme theme){
        if(!theme.sameColors(menuTheme))paintMenuTheme(theme);
    }
    private void paintMenuTheme(KeyboardTheme theme){
        menuTheme=theme;menuScroll.setBackgroundColor(menuTheme.background);
        getWindow().setStatusBarColor(menuTheme.background);getWindow().setNavigationBarColor(menuTheme.background);
        int brightness=android.graphics.Color.red(menuTheme.background)*299+android.graphics.Color.green(menuTheme.background)*587+android.graphics.Color.blue(menuTheme.background)*114;
        getWindow().getDecorView().setSystemUiVisibility(brightness>=128000?View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR:0);
        colorMenu(body);
    }
    private void colorMenu(View view){
        // The color editor owns its draft colors; the original logo artwork stays unchanged.
        if(view instanceof KeyboardAppearance||view instanceof ImageView)return;
        if(view==done||view==update){UpdateButton.paint((Button)view,12,this);return;}
        if(view instanceof TextView)((TextView)view).setTextColor(Ui.contrast(menuTheme.background,menuTheme.symbol));
        // Switch extends Button but keeps the native background over the menu surface.
        if(view instanceof Button && !(view instanceof Switch)){
            Button button=(Button)view;
            boolean footer=Boolean.TRUE.equals(view.getTag());
            int textColor=Ui.contrast(footer?menuTheme.background:menuTheme.key,menuTheme.symbol);
            button.setTextColor(textColor);
            button.setBackground(footer?new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT):Ui.background(menuTheme.key,12,this));
            if(button.getText().toString().equals(UiText.text(this,"Favorites")))button.setCompoundDrawablesWithIntrinsicBounds(new RoundedStarDrawable(this,textColor),null,null,null);
        }
        if(view instanceof ViewGroup)for(int i=0;i<((ViewGroup)view).getChildCount();i++)colorMenu(((ViewGroup)view).getChildAt(i));
    }
    private void showCompletion(){
        ((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(body.getWindowToken(),0);
        getWindow().setStatusBarColor(CompletionScreen.GREEN);
        getWindow().setNavigationBarColor(CompletionScreen.GREEN);
        getWindow().getDecorView().setSystemUiVisibility(0);
        boolean seen=Preferences.get(this).getInt("setup-tutorial-version",0)>=2;
        Preferences.get(this).edit().putBoolean("setup-tutorial-seen",true).putInt("setup-tutorial-version",2).apply();
        if(!seen){TutorialScreen screen=new TutorialScreen(this,this::showClosing);setContentView(screen);Ui.insetScreen(screen);}
        else showClosing();
    }
    private void showClosing(){CompletionScreen screen=new CompletionScreen(this,this::finish);setContentView(screen);Ui.insetScreen(screen);}
    private Button footerButton(String title){Button button=Ui.button(this,title);button.setTag(Boolean.TRUE);button.setTextColor(CompletionScreen.GREEN);button.setBackgroundColor(android.graphics.Color.TRANSPARENT);button.setPadding(dp(8),dp(12),dp(8),dp(12));return button;}
    private boolean saveLanguages(){
        int count=0;
        for(int i=0;i<LanguageEngine.AVAILABLE_CODES.length;i++) if(selected[i]!=null&&selected[i].isChecked()) {
            count++;
        }
        if(count==0)return false;
        SharedPreferences.Editor editor=Preferences.get(this).edit();
        for(int i=0;i<LanguageEngine.AVAILABLE_CODES.length;i++)if(selected[i]!=null)editor.putInt(LanguageEngine.AVAILABLE_CODES[i],selected[i].isChecked()?1:0);
        editor.putBoolean("confirmed",true).apply();return true;
    }
    private void showPrivacy(){
        String content;
        try(java.io.InputStream in=getAssets().open("privacy-policy.txt")){
            java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();byte[] bytes=new byte[4096];int n;while((n=in.read(bytes))!=-1)out.write(bytes,0,n);content=out.toString("UTF-8");
        }catch(java.io.IOException e){content="Privacy information unavailable. Please reopen AMK or consult its store listing.";}
        content=UiText.text(this,"Your phone shows a warning but don't worry")+"\n\n"+UiText.text(this,ANDROID_WARNING_NOTE)+"\n\n"+content;
        ScrollView scroll=Ui.scrollbars(new ScrollView(this));scroll.setBackgroundColor(android.graphics.Color.rgb(24,28,30));TextView policy=text(content,15);policy.setPadding(dp(18),dp(18),dp(18),dp(18));policy.setTextIsSelectable(true);policy.setTextColor(android.graphics.Color.WHITE);policy.setLinkTextColor(android.graphics.Color.rgb(154,230,225));
        android.text.util.Linkify.addLinks(policy,android.text.util.Linkify.WEB_URLS|android.text.util.Linkify.EMAIL_ADDRESSES);
        policy.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());scroll.addView(policy);
        new android.app.AlertDialog.Builder(this).setTitle("AMK privacy information").setView(scroll).setPositiveButton(UiText.text(this,"Close"),null).show();
    }
    /**
     * Owner request (28 Nov 2026): one way to delete everything AMK keeps on this phone. Android's own "Clear storage"
     * removes personal and learned words, favorites, settings, downloaded languages and the cloud translation
     * session and install id. Cloud records are pseudonymous and keyed to that install id, so they can no longer be
     * linked to this phone. AMK closes afterwards.
     */
    private void confirmDeleteData(){
        new android.app.AlertDialog.Builder(this).setTitle(UiText.text(this,"Delete my data"))
            .setMessage(UiText.text(this,"Delete all AMK data on this device? Your own and learned words, favorites, settings and the cloud translation sign-in are removed. This can't be undone."))
            .setNegativeButton(UiText.text(this,"Cancel"),null)
            .setPositiveButton(UiText.text(this,"Delete"),(dialog,which)->{
                android.app.ActivityManager manager=(android.app.ActivityManager)getSystemService(ACTIVITY_SERVICE);
                if(manager==null||!manager.clearApplicationUserData())Toast.makeText(this,UiText.text(this,"Could not delete the data. Use Android Settings > Apps > AMK > Storage > Clear storage."),Toast.LENGTH_LONG).show();
            }).show();
    }
    private void showCredits(){
        StringBuilder content=new StringBuilder("Powered by Google Translate. On-device machine translation: Google ML Kit / Google Translate. Translation models download over Wi-Fi; installed models work offline. https://developers.google.com/ml-kit/language/translation\n\nVocabulary: Hermit Dave / FrequencyWords, OpenSubtitles 2018, CC BY-SA 4.0. Filtered to word forms for this build.\n\nOnline missing word details: Kaikki.org per-word JSONL, English Wiktionary edition, filtered by the selected word language. When that entry has no etymology, the same word is requested from its own language's Wiktionary edition on Kaikki.org (Czech, Dutch, French, German, Italian, Polish, Portuguese, Russian, Spanish, Turkish), and the origin names that edition. Only explicitly opened words are requested; successful responses are cached in memory. When no source has an origin, Search on Wiktionary opens the word's Wiktionary page in your browser, only when you tap it. https://kaikki.org/dictionary/ and https://kaikki.org/. Wiktionary editions used: English (en.wiktionary.org), Czech (cs), Dutch (nl), French (fr), German (de), Italian (it), Polish (pl), Portuguese (pt), Russian (ru), Spanish (es) and Turkish (tr) .wiktionary.org, all CC BY-SA 4.0. In word cards the source is behind the small info mark.\n\nWords, translations and origins: Wiktionary contributors via Kaikki/Wiktextract, CC BY-SA 4.0. Emoji catalog: Unicode Emoji 15.1 test data, Unicode License v3. Emoji artwork is provided by your device. Full notices, source links and license texts follow. Older FreeDict notices are retained for historical attribution only; this library does not use FreeDict data.\n\n");
        try{
            for(String file:getAssets().list("licenses")){
                content.append("\n\n—— ").append(file).append(" ——\n");
                try(java.io.BufferedReader reader=new java.io.BufferedReader(new java.io.InputStreamReader(getAssets().open("licenses/"+file),"UTF-8"))){String line;while((line=reader.readLine())!=null)content.append(line).append('\n');}
            }
        }catch(java.io.IOException e){content.append("See docs/lexicon-manifest.json in the source repository.");}
        ScrollView scroll=Ui.scrollbars(new ScrollView(this));scroll.setBackgroundColor(android.graphics.Color.rgb(24,28,30));TextView t=text(content.toString(),13);t.setTextColor(android.graphics.Color.WHITE);t.setTextIsSelectable(true);t.setPadding(dp(16),dp(16),dp(16),dp(16));scroll.addView(t);
        new android.app.AlertDialog.Builder(this).setTitle(UiText.text(this,"Dictionary credits")).setView(scroll).setPositiveButton(UiText.text(this,"Close"),null).show();
    }
    private int dp(int n){return Ui.dp(this,n);}
    private Button menuButton(String title){Button button=Ui.button(this,title);button.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);button.setPadding(dp(16),dp(12),dp(16),dp(12));return button;}
    private TextView text(String s,int size){return Ui.text(this,s,size,menuTheme.symbol);}
    private void add(View v,int top){add(v,top,LinearLayout.LayoutParams.WRAP_CONTENT);}
    private void add(View v,int top,int height){if(v instanceof Button){((Button)v).setTextColor(menuTheme.symbol);v.setBackground(Ui.background(menuTheme.key,12,this));}LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,height>0?LinearLayout.LayoutParams.WRAP_CONTENT:height);p.topMargin=dp(top);if(height>0)v.setMinimumHeight(dp(height));body.addView(v,p);}
}
