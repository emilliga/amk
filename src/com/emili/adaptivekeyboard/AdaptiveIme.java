package com.emili.adaptivekeyboard;

import android.content.BroadcastReceiver;
import android.content.Intent;
import android.content.SharedPreferences;
import android.inputmethodservice.InputMethodService;
import android.graphics.Color;
import android.text.InputType;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;
import android.os.Handler;
import android.os.Looper;

public final class AdaptiveIme extends InputMethodService {
    private final LanguageEngine engine=new LanguageEngine();
    private final DictionaryStore dictionary=new DictionaryStore();
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final ExecutorService onlineWorker=Executors.newSingleThreadExecutor();
    private final OnlineWordNotes onlineDictionary=new OnlineWordNotes();
    private final Map<String,OnlineWordNotes.Notes> onlineNotes=new LinkedHashMap<String,OnlineWordNotes.Notes>(64,.75f,true){protected boolean removeEldestEntry(Map.Entry<String,OnlineWordNotes.Notes> e){return size()>64;}};
    private final Set<String> onlinePending=new HashSet<>();
    private View meaningLion,meaningSwitch;private String meaningWordKey="";private Runnable switchMeanings;
    private final ExecutorService packDownloads=Executors.newSingleThreadExecutor();
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Handler repeatHandler=new Handler(Looper.getMainLooper());
    private final RepeatDelete repeatDelete=new RepeatDelete();
    private final Runnable deleteTick=new Runnable(){public void run(){if(!repeatDelete.held())return;repeatDelete.advance();key("⌫");repeatHandler.postDelayed(this,repeatDelete.interval());}};
    private volatile int generation;
    private List<PersonalVocabulary.Language> personal=Collections.emptyList();
    private KeyboardTheme theme;
    private String renderedLayout;
    /** P6 item 13: Cyrillic letters are showing (Russian with a Latin-script language; Russian alone is always Cyrillic). */
    /** Which of the enabled alphabets (KeyboardLayout.alphabets) is showing; the script key moves to the next. */
    private int alphabet;
    private String currentAlphabet(){java.util.List<String> a=KeyboardLayout.alphabets(languages);return a.get(Math.floorMod(alphabet,a.size()));}
    private String nextAlphabet(){java.util.List<String> a=KeyboardLayout.alphabets(languages);return a.get(Math.floorMod(alphabet+1,a.size()));}
    /** P6 item 24: the pinyin or zhuyin being composed, shown in the field as composing text. */
    private String chineseBuffer="";
    private List<ChineseInput.Candidate> chineseCandidates=Collections.emptyList();private String chineseCandidatesFor="";
    /** The word undo puts a Chinese pick back as composing pinyin or zhuyin. */
    private boolean chineseUndo;
    /** Pinyin, zhuyin, and Japanese kana or romaji (owner, rc43) compose in chineseBuffer and convert from the strip. */
    private boolean chineseAlphabet(){return KeyboardLayout.composing(currentAlphabet())&&!numeric&&suggestionsAllowed;}
    private boolean japaneseAlphabet(){return KeyboardLayout.japanese(currentAlphabet());}
    private boolean kanaAlphabet(){return KeyboardLayout.KANA_ALPHABET.equals(currentAlphabet());}
    private boolean zhuyinAlphabet(){return KeyboardLayout.ZHUYIN_ALPHABET.equals(currentAlphabet());}
    /** Hindi and Sanskrit (owner, 1 Dec 2026): the InScript letters, whose Shift layer is another set of letters. */
    private boolean devanagariAlphabet(){return KeyboardLayout.devanagari(currentAlphabet());}
    /** Thai (owner, 12 Dec 2026): Kedmanee, whose Shift layer is another set of letters, as on Devanagari. */
    private boolean thaiAlphabet(){return KeyboardLayout.thai(currentAlphabet());}
    private boolean thaiKey(String raw){return thaiAlphabet()&&ThaiText.key(raw);}
    /** Korean (owner, 15 Dec 2026): jamo keys compose syllables (HangulInput); Shift gives the tense consonants. */
    private boolean hangulKey(String raw){return KeyboardLayout.hangul(currentAlphabet())&&HangulInput.key(raw);}
    /** True while a Korean syllable is being typed: backspace then removes its last jamo (값 → 갑 → 가 → ㄱ), not the whole syllable. */
    private boolean hangulComposing,hangulKeep;
    private boolean jamoBackspace(InputConnection ic){
        if(!hangulComposing||symbols||!KeyboardLayout.hangul(currentAlphabet()))return false;
        CharSequence b=ic.getTextBeforeCursor(1,0);Devanagari.Edit edit=HangulInput.backspace(b==null?"":b.toString());if(edit==null)return false;
        ic.beginBatchEdit();try{ic.deleteSurroundingText(1,0);if(!edit.text.isEmpty())ic.commitText(edit.text,1);}finally{ic.endBatchEdit();}
        hangulKeep=!edit.text.isEmpty();return true;
    }
    /** Bengali (owner, 15 Dec 2026): InScript letters whose Shift layer is another set of letters, as on Devanagari. */
    private boolean bengaliKey(String raw){return KeyboardLayout.bengali(currentAlphabet())&&Bengali.key(raw);}
    /** What a letter key shows and types: Shift capitalizes, or on the Devanagari letters picks the Shift layer. */
    private String shownKey(String raw){
        if(!shift)return raw;
        return devanagariAlphabet()&&Devanagari.key(raw)?Devanagari.shifted(raw):thaiKey(raw)?ThaiText.shifted(raw):hangulKey(raw)?HangulInput.shifted(raw):bengaliKey(raw)?Bengali.shifted(raw):upperForTyping(raw);
    }
    private void resetChinese(){chineseBuffer="";chineseCandidates=Collections.emptyList();chineseCandidatesFor="";}
    /** Owner, 13 Dec 2026 ("Telex"): the keys of the Vietnamese word being composed; the editor shows Telex.compose of them. */
    private String telexKeys="";
    private boolean telexAlphabet(){return KeyboardLayout.telex(currentAlphabet())&&!numeric&&!symbols;}
    /** A Telex letter or backspace composes the word; anything else ends it and is handled as usual. */
    private boolean telexKey(InputConnection ic,String value){
        if(!telexAlphabet())return false;
        if(value.equals("⌫")){
            if(telexKeys.isEmpty())return false;
            telexKeys=telexKeys.substring(0,telexKeys.length()-1);
            if(telexKeys.isEmpty()){ic.setComposingText("",1);ic.finishComposingText();}else ic.setComposingText(Telex.compose(telexKeys),1);
            refreshSuggestions();return true;
        }
        if(value.length()==1&&value.charAt(0)<128&&Character.isLetter(value.charAt(0))){
            clearWordUndo();clearEditing();completion.clear();
            telexKeys+=shift?upperForTyping(value):value;ic.setComposingText(Telex.compose(telexKeys),1);
            manualShift=null;updateShift(true);refreshSuggestions();return true;
        }
        if(!telexKeys.isEmpty()){ic.finishComposingText();telexKeys="";}
        return false;
    }
    private final SharedPreferences.OnSharedPreferenceChangeListener themeListener=(prefs,key)->{if(KeyboardTheme.isPreference(key))syncKeyboardTheme();};
    private BroadcastReceiver calendarReceiver;
    private final CompletionState completion=new CompletionState();
    private String displayWord="",preferredWord="",preferredLanguage=null;
    /** The language last detected in the text being typed; word details of a shared word follow it (DetailLanguage). */
    private volatile String lastTypingLanguage=null;
    private Set<String> languages=Collections.emptySet();
    private LinearLayout root, keys, candidates, accents;
    private TextView label;private ImageView googleBadge;private Button settings,phraseButton;private ImageButton phraseUndoButton,phraseSpeakButton,wordUndoButton;
    /** Owner, 28 Nov 2026: the restore arrow also appears after a word picked from the strip; held 15 s, in memory only. */
    private final EditMemory wordUndo=new EditMemory();
    /** Owner, rc44: the arrow goes back many steps, newest first (UndoHistory, at most 20). */
    private final UndoHistory history=new UndoHistory();
    /** Read aloud (owner, 28 Nov 2026): the system text-to-speech engine, created on first use. */
    private android.speech.tts.TextToSpeech speech;private boolean speechReady;private String pendingSpeech,pendingSpeechLanguage;
    /** The last Owl translation and its language, read by the speaker beside the owl. */
    private String phraseSpoken="",phraseSpokenLanguage;private LinearLayout toolbar;
    private PhraseContext.Undo phraseUndo;
    private boolean phraseUndoUsesGoogle,wordResultUsesGoogle,restoredPhrase;
    private int cursorPosition=-1;private ScrollView meaningsPanel;private PhraseContext phraseContext;
    private String reopenWord="";private boolean detailGesture;private View pyramidControl;
    private ScrollView originPanel;private Button originStar;private boolean originMode;private String originWordKey="";private PopupWindow meaningsPopup;
    private String autoSpaceBefore="",autoSpaceAfter="",senseBefore="",senseAfter="",lockedSense=null;
    private PopupWindow keyPreview;
    private final Handler previewHandler=new Handler(Looper.getMainLooper());
    private boolean shift, caps, symbols, numeric, numberPad, suggestionsAllowed, autoCapitalize, learningAllowed=true, cloudFieldAllowed, wordLearning;
    private WordLearner learner;
    private Boolean manualShift;
    private final Map<Button,String> letterKeys=new LinkedHashMap<>();
    private Button shiftKey;
    private boolean emojiMode,emojiSearching,setupMode;private int emojiCategory=-1;
    private final int[] emojiStarts=new int[EmojiCatalog.NAMES.length+1];private LinearLayout emojiTabs;private HorizontalScrollView emojiTabScroll;
    private String emojiQuery="";private TextView emojiSearch;private GridView emojiGrid;private View emojiTypingStart;private boolean dismissEmojiGesture;
    private LinearLayout setupPanel,setupTabs,setupPlus;
    /** Owner, 3 Dec 2026: "Update AMK" under the menu's three tabs, only when an update is available (AppUpdate). */
    private Button setupUpdate;private ScrollView setupScroll;private Object keyboardShowing=new Object();
    private final Runnable updateListener=()->main.post(this::showMenuUpdate);
    private KeyboardAppearance setupAppearance;
    private void roundedPanel(){android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();bg.setColor(theme.background);float r=dp(18);bg.setCornerRadii(new float[]{r,r,r,r,0,0,0,0});root.setBackground(bg);root.setClipToOutline(true);}

    private Map<String,List<DictionaryStore.Etymology>> origins=Collections.emptyMap(),nameOrigins=Collections.emptyMap();
    private static String onlineKey(String code,String word){return code+":"+word;}
    private static String originKey(String code,String word){return code+":"+LanguageEngine.fold(word);}
    private int keyHeight=48;
    @Override public void onCreate(){super.onCreate();Preferences.get(this).registerOnSharedPreferenceChangeListener(themeListener);calendarReceiver=KeyboardTheme.watchCalendar(this,this::syncKeyboardTheme);ConversationLexicon.loadReviewedPhrases(this);worker.execute(()->dictionary.open(getApplicationContext()));}
    @Override public void onDestroy(){Preferences.get(this).unregisterOnSharedPreferenceChangeListener(themeListener);unregisterReceiver(calendarReceiver);closeOrigin();hideKeyPreview();stopDelete();clearPhraseUndo();generation++;main.removeCallbacksAndMessages(null);worker.execute(()->dictionary.close());worker.shutdown();packDownloads.shutdownNow();if(speech!=null){speech.shutdown();speech=null;}onlineWorker.shutdownNow();DictionaryText.close();LocalTranslation.close();super.onDestroy();}

    @Override public boolean onEvaluateFullscreenMode(){return false;}
    @Override public View onCreateInputView(){
        theme=KeyboardTheme.get(this);
        root=new LinearLayout(this){
            float downX,downY;boolean favoriteGesture,starGesture,consumeBackSwipe;final EdgeBackGesture edgeBack=new EdgeBackGesture();
            @Override public boolean dispatchTouchEvent(MotionEvent event){
                int action=event.getActionMasked();
                if(action==MotionEvent.ACTION_DOWN){
                    detailGesture=false;consumeBackSwipe=false;
                    edgeBack.begin(event.getX(),event.getY(),dp(24),Math.max(dp(64),Math.min(dp(120),getWidth()*0.3f)),ViewConfiguration.get(AdaptiveIme.this).getScaledTouchSlop(),setupMode||originMode);
                }
                if(consumeBackSwipe){if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL)consumeBackSwipe=false;return true;}
                if(action==MotionEvent.ACTION_POINTER_DOWN||!setupMode&&!originMode)edgeBack.cancel();
                if(action==MotionEvent.ACTION_MOVE&&edgeBack.move(event.getX(),event.getY())){
                    MotionEvent cancel=MotionEvent.obtain(event);cancel.setAction(MotionEvent.ACTION_CANCEL);super.dispatchTouchEvent(cancel);cancel.recycle();
                    consumeBackSwipe=true;if(setupMode)closeSetup();else closeOrigin();return true;
                }
                if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL)edgeBack.cancel();
                if(dismissEmojiGesture){if(event.getActionMasked()==MotionEvent.ACTION_UP||event.getActionMasked()==MotionEvent.ACTION_CANCEL)dismissEmojiGesture=false;return true;}
                if(emojiMode&&emojiSearching&&event.getActionMasked()==MotionEvent.ACTION_DOWN){
                    float x=event.getRawX(),y=event.getRawY();
                    int[] typingPosition=new int[2];emojiTypingStart.getLocationOnScreen(typingPosition);
                    if(y<typingPosition[1]&&!inside(emojiSearch,x,y)&&!inside(emojiTabScroll,x,y)&&!inside(emojiGrid,x,y)){
                        dismissEmojiGesture=true;collapseEmojiSearch();return true;
                    }
                }
                // Owner, 1 Dec 2026: the meanings-only panel (the eye) closes on a tap in empty space too, like the full panel.
                boolean meaningsOnly=!originMode&&meaningsPanel!=null;
                if(!meaningsOnly&&(!originMode||originPanel==null))return super.dispatchTouchEvent(event);
                boolean inOrigin=false;if(originPanel!=null&&originMode){int[] panelPosition=new int[2];originPanel.getLocationOnScreen(panelPosition);inOrigin=event.getRawY()>=panelPosition[1]&&event.getRawY()<=panelPosition[1]+originPanel.getHeight();}
                boolean inMeaning=false;if(meaningsPanel!=null){int[] pos=new int[2];meaningsPanel.getLocationOnScreen(pos);inMeaning=event.getRawY()>=pos[1]&&event.getRawY()<=pos[1]+meaningsPanel.getHeight();}
                if(!inOrigin&&!inMeaning)return super.dispatchTouchEvent(event);
                if(event.getActionMasked()==MotionEvent.ACTION_DOWN){
                    downX=event.getRawX();downY=event.getRawY();starGesture=inside(originStar,downX,downY,dp(8));favoriteGesture=starGesture||inside(pyramidControl,downX,downY)||inside(meaningLion,downX,downY)||inside(meaningSwitch,downX,downY);
                    // In the meanings-only panel a meaning is tappable (it picks that sense): only empty space closes.
                    if(meaningsOnly&&clickableAt(meaningsPanel,downX,downY))favoriteGesture=true;
                }
                if(starGesture){if(event.getActionMasked()==MotionEvent.ACTION_UP&&Math.hypot(event.getRawX()-downX,event.getRawY()-downY)<ViewConfiguration.get(AdaptiveIme.this).getScaledTouchSlop())originStar.performClick();return true;}
                if(!favoriteGesture&&event.getActionMasked()==MotionEvent.ACTION_UP&&!detailGesture&&Math.hypot(event.getRawX()-downX,event.getRawY()-downY)<android.view.ViewConfiguration.get(AdaptiveIme.this).getScaledTouchSlop()){
                    MotionEvent cancel=MotionEvent.obtain(event);cancel.setAction(MotionEvent.ACTION_CANCEL);super.dispatchTouchEvent(cancel);cancel.recycle();closeOrigin();return true;
                }
                return super.dispatchTouchEvent(event);
            }
        }; root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(theme.background); root.setPadding(dp(4),dp(3),dp(4),dp(4));
        toolbar=new LinearLayout(this); toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setOnClickListener(v->{if(setupMode)closeSetup();});
        boolean landscape=getResources().getConfiguration().orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        final int fallback=android.os.Build.VERSION.SDK_INT>=35?dp(landscape?36:48):0;
        // OEM hide/switch buttons occupy the system navigation band, not the key row.
        root.setPadding(dp(4),dp(3),dp(4),NavigationSpace.bottom(dp(4),0,fallback));
        root.setOnApplyWindowInsetsListener((view,insets)->{
            int left=0,right=0,bottom=0;
            if(android.os.Build.VERSION.SDK_INT>=30){
                android.graphics.Insets bars=insets.getInsets(WindowInsets.Type.navigationBars()|WindowInsets.Type.displayCutout());
                left=bars.left;right=bars.right;bottom=bars.bottom;
            }else{
                left=insets.getSystemWindowInsetLeft();right=insets.getSystemWindowInsetRight();bottom=insets.getStableInsetBottom();
            }
            view.setPadding(dp(4)+left,dp(3),dp(4)+right,NavigationSpace.bottom(dp(4),bottom,fallback));
            return insets;
        });
        root.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){
            public void onViewAttachedToWindow(View v){v.requestApplyInsets();}
            public void onViewDetachedFromWindow(View v){hideKeyPreview();stopDelete();}
        });
        int toolbarHeight=landscape?24:32, suggestionHeight=landscape?40:52;
        phraseButton=button("𓅓",24,false);phraseButton.setTextColor(theme.icon());phraseButton.setContentDescription("Translate with Google: whole phrase");phraseButton.setVisibility(View.GONE);phraseButton.setOnClickListener(v->preparePhrase());
        // Owner, 4 Dec 2026: the owl as close to the edge as the eye, and no bigger. Both are fitted to a square by their
        // longer side, so the tall owl came out taller than the wide eye; 21 dp matches the eye's height (OwlLayout).
        if(phraseButton instanceof KeyButton)((KeyButton)phraseButton).setIconSize(OwlLayout.ICON_DP);
        LinearLayout.LayoutParams owlSize=new LinearLayout.LayoutParams(dp(OwlLayout.WIDTH_DP),dp(toolbarHeight));owlSize.setMarginStart(dp(OwlLayout.MARGIN_START_DP));toolbar.addView(phraseButton,owlSize);
        // Owner, 1 Dec 2026: the speaker sits next to the Owl only, and reads the typed word, or the translation once there is one.
        phraseSpeakButton=speakerButton(this::speakTypedOrTranslation);phraseSpeakButton.setContentDescription(UiText.text(this,"Read the word aloud"));phraseSpeakButton.setVisibility(View.GONE);
        toolbar.addView(phraseSpeakButton,new LinearLayout.LayoutParams(dp(40),dp(toolbarHeight)));
        label=Ui.text(this,"Adaptive",12,theme.symbol); label.setSingleLine(true);label.setEllipsize(android.text.TextUtils.TruncateAt.END);toolbar.addView(label,new LinearLayout.LayoutParams(0,dp(toolbarHeight),1)); label.setGravity(Gravity.CENTER_VERTICAL); label.setPadding(dp(8),dp(AttributionLayout.markHeight(landscape)/2),0,0);label.setOnClickListener(v->{if(setupMode)closeSetup();});
        googleBadge=new ImageView(this);googleBadge.setScaleType(ImageView.ScaleType.FIT_CENTER);googleBadge.setAdjustViewBounds(true);googleBadge.setContentDescription("Powered by Google Translate");googleBadge.setVisibility(View.GONE);
        // Owner, 4 Dec 2026 (rc49): small, at the top centre of the symbol bar, in the letters' colour, only while a Google
        // result is shown; an overlay on the bar, so the keyboard never grows for it (AttributionLayout).
        phraseUndoButton=new ImageButton(this);
        phraseUndoButton.setImageResource(getResources().getIdentifier("amk_restore_phrase","drawable",getPackageName()));
        phraseUndoButton.setBackground(Ui.background(theme.background,8,this));
        phraseUndoButton.setContentDescription(UiText.text(this,"Restore original phrase"));phraseUndoButton.setVisibility(View.GONE);
        phraseUndoButton.setOnClickListener(v->undoLatest());toolbar.addView(phraseUndoButton,new LinearLayout.LayoutParams(dp(44),dp(toolbarHeight)));
        wordUndoButton=new ImageButton(this);
        wordUndoButton.setImageResource(getResources().getIdentifier("amk_restore_phrase","drawable",getPackageName()));
        wordUndoButton.setBackground(Ui.background(theme.background,8,this));
        wordUndoButton.setContentDescription(UiText.text(this,"Restore original word"));wordUndoButton.setVisibility(View.GONE);
        // Owner, 1 Dec 2026: next to the eye. After a pick it restores the typed word; while a word is being typed it erases it.
        // Owner, rc43: one back arrow, like Ctrl+Z: it undoes the latest change (a phrase translation or a word pick).
        wordUndoButton.setOnClickListener(v->undoLatest());toolbar.addView(wordUndoButton,new LinearLayout.LayoutParams(dp(44),dp(toolbarHeight)));
        settings=button("𓂀",24,false);settings.setTextColor(theme.icon());settings.setContentDescription(UiText.text(this,"Keyboard language settings"));settings.setOnClickListener(v->openSetup());LinearLayout.LayoutParams eyeSize=new LinearLayout.LayoutParams(dp(40),dp(toolbarHeight));eyeSize.setMarginEnd(-dp(4));toolbar.addView(settings,eyeSize);
        // Owner, 4 Dec 2026 (rc49): rows in AttributionLayout.ROWS order: the symbol bar on top, then the suggestions, then the keys.
        android.widget.FrameLayout bar=new android.widget.FrameLayout(this);bar.addView(toolbar,new android.widget.FrameLayout.LayoutParams(-1,-2));
        bar.addView(googleBadge,new android.widget.FrameLayout.LayoutParams(-2,dp(AttributionLayout.markHeight(landscape)),Gravity.TOP|Gravity.CENTER_HORIZONTAL));
        root.addView(bar);
        candidates=new LinearLayout(this);root.addView(candidates,new LinearLayout.LayoutParams(-1,dp(suggestionHeight)));
        accents=new LinearLayout(this);accents.setVisibility(View.GONE);root.addView(accents,new LinearLayout.LayoutParams(-1,dp(suggestionHeight)));
        keys=new KeyboardTouchLayout(this,letterKeys);keys.setOrientation(LinearLayout.VERTICAL);root.addView(keys);
        startSession(getCurrentInputEditorInfo());roundedPanel();return root;
    }
    @Override public void onStartInput(EditorInfo info,boolean restarting){super.onStartInput(info,restarting);startSession(info);}
    @Override public void onStartInputView(EditorInfo info,boolean restarting){super.onStartInputView(info,restarting);startSession(info);}
    @Override public void onWindowShown(){super.onWindowShown();keyboardShowing=new Object();syncKeyboardTheme();}
    private void startSession(EditorInfo info){
        stopDelete();closeOrigin();clearEditing();clearPhraseUndo();
        cursorPosition=info==null?-1:Math.min(info.initialSelStart,info.initialSelEnd);phraseContext=null;
        languages=Preferences.enabled(this); resetChinese(); shift=false;caps=false;symbols=false;numberPad=false;manualShift=null;emojiMode=false;emojiSearching=false;emojiQuery="";removeSetupPanel();if(keys!=null)keys.setVisibility(View.VISIBLE);origins=Collections.emptyMap();
        personal=PersonalVocabulary.load(this);completion.clear();displayWord="";preferredWord="";preferredLanguage=null;
        theme=KeyboardTheme.get(this);
        int type=info==null?0:info.inputType;
        int cls=type&InputType.TYPE_MASK_CLASS, variation=type&InputType.TYPE_MASK_VARIATION;
        numeric=cls==InputType.TYPE_CLASS_NUMBER || cls==InputType.TYPE_CLASS_PHONE || cls==InputType.TYPE_CLASS_DATETIME;
        suggestionsAllowed=TypingPolicy.suggestions(type);
        // Incognito fields: no automatic history and no online lookups; explicit favorites and reports still work.
        learningAllowed=TypingPolicy.personalizedLearning(info==null?0:info.imeOptions);
        // Cloud translation never runs in password, incognito, URL or email fields.
        cloudFieldAllowed=TypingPolicy.cloudAllowed(type,info==null?0:info.imeOptions);
        // P6 item 6: count unknown typed words in plain text fields only, never private ones.
        finishLearning();
        wordLearning=TypingPolicy.wordLearning(type,info==null?0:info.imeOptions)&&PersonalVocabulary.learningEnabled(this);
        // P6 item 7: bring packs from an earlier catalog up to date, in the background on unmetered networks.
        LanguagePacks.updateOutdated(this,packDownloads);
        // Reload each field: removing a word in the app resets its stored count.
        learner=wordLearning?PersonalVocabulary.learner(this):null;
        autoCapitalize=TypingPolicy.autoCapitalization(type);
        updateShift(false);
        keyHeight=getResources().getConfiguration().orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE?26:48;
        if(root!=null){
            refreshThemeColors();
            Window window=getWindow().getWindow();
            if(window!=null){window.addFlags(WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH);window.setNavigationBarColor(theme.background);View decor=window.getDecorView();decor.setOnTouchListener((v,event)->{if(event.getActionMasked()==MotionEvent.ACTION_OUTSIDE){closeOrigin();collapseEmojiSearch();return true;}return false;});decor.setSystemUiVisibility(decor.getSystemUiVisibility()&~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);}
            root.requestApplyInsets();hideAccents();renderKeys();refreshSuggestions();
        }
    }
    @Override public void onFinishInput(){hangulComposing=false;resetChinese();clearWordUndo();finishLearning();hideKeyPreview();stopDelete();generation++;main.removeCallbacksAndMessages(null);displayWord="";phraseContext=null;clearEditing();clearPhraseUndo();LocalTranslation.cancelPending();super.onFinishInput();if(candidates!=null)candidates.removeAllViews();hideAccents();}
    @Override public void onFinishInputView(boolean finishing){closeOrigin();hideKeyPreview();stopDelete();generation++;phraseContext=null;wordResultUsesGoogle=false;clearPhraseUndo();LocalTranslation.cancelPending();super.onFinishInputView(finishing);}
    @Override public void onUpdateSelection(int oldStart,int oldEnd,int newStart,int newEnd,int composingStart,int composingEnd){
        super.onUpdateSelection(oldStart,oldEnd,newStart,newEnd,composingStart,composingEnd);
        // Korean: a tap elsewhere or a selection ends the syllable being typed (AMK's own edits move the cursor by 2 at most).
        if(oldStart!=oldEnd||newStart!=newEnd||Math.abs(newStart-oldStart)>2)hangulComposing=false;
        // The editor ended the composition, or the cursor left it: keep what is in the field as typed.
        if(!chineseBuffer.isEmpty()&&(composingStart<0||newStart!=newEnd||newEnd!=composingEnd)){resetChinese();InputConnection ic=getCurrentInputConnection();if(ic!=null)ic.finishComposingText();}
        // The cursor left the Telex word, or the editor ended its composition: the next key starts a new word.
        if(!telexKeys.isEmpty()&&(composingStart<0||newStart!=newEnd||newEnd!=composingEnd))telexKeys="";cursorPosition=Math.min(newStart,newEnd);hideAccents();if(oldStart!=newStart||oldEnd!=newEnd){closeOrigin();manualShift=null;}updateShift(true);refreshSuggestions();
    }
    private void updateShift(boolean redraw){
        if(repeatDelete.held())return;
        InputConnection ic=getCurrentInputConnection();CharSequence before=ic==null?null:ic.getTextBeforeCursor(256,0);
        CharSequence after=ic==null?null:ic.getTextAfterCursor(64,0);EditorInfo editor=getCurrentInputEditorInfo();
        boolean next=caps||(manualShift!=null?manualShift:autoCapitalize&&TypingPolicy.capitalize(before==null?null:before.toString(),after==null?null:after.toString(),cursorPosition,editor==null?0:editor.inputType));
        if(KeyboardLayout.composing(currentAlphabet()))next=false; // pinyin and romaji are typed in lower case; zhuyin and kana have no case
        // Devanagari, Thai, Korean and Bengali have no capitals: Shift is the second layer, never turned on at a sentence start.
        else if(KeyboardLayout.secondLayerShift(currentAlphabet()))next=caps||Boolean.TRUE.equals(manualShift);
        if(next!=shift){shift=next;if(redraw&&!emojiMode)updateKeyCase();}
    }
    // Keep the live touch targets attached when the first capital consumes Shift.
    // Replacing the rows here cancels a second finger's already-started key press.
    private void updateKeyCase(){
        for(Map.Entry<Button,String> entry:letterKeys.entrySet()){
            String raw=entry.getValue(),shown=shownKey(raw);Button key=entry.getKey();
            if(!shown.contentEquals(key.getText()))key.setText(shown);
            boolean hold=devanagariAlphabet()&&Devanagari.key(raw)?!Devanagari.variants(shown,languages.contains("sa")).isEmpty():thaiKey(raw)?!ThaiText.variants(shown).isEmpty():bengaliKey(raw)?!Bengali.variants(shown).isEmpty():!LanguageEngine.accents(raw,languages).isEmpty();
            key.setContentDescription(shown+(hold?", hold for accents":""));
        }
        if(shiftKey!=null){if(shiftKey instanceof KeyButton)((KeyButton)shiftKey).setShiftState(shift,caps);shiftKey.setContentDescription(caps?"Caps lock on":shift?"Shift on":"Shift off");}
    }
    /** The chosen layout, or the Nordic one of a Nordic language that is on (KeyboardLayout.effective). */
    private String letterLayout(){return KeyboardLayout.effective(Preferences.get(this).getString("layout","QWERTY"),Preferences.enabled(this));}
    private void renderKeys(){
        hideKeyPreview();stopDelete();if(keys==null)return;letterKeys.clear();shiftKey=null;keys.removeAllViews();
        renderedLayout=letterLayout();
        updateOwlControls();
        if(emojiMode&&!numeric){candidates.setVisibility(View.GONE);phraseButton.setVisibility(View.GONE);renderEmojiKeys();return;}
        if(!setupMode)candidates.setVisibility(View.VISIBLE);
        if(numeric||numberPad){
            row(new String[]{"1","2","3","⌫"},true);
            row(new String[]{"4","5","6","-"},true);
            row(new String[]{"7","8","9","."},true);
            row(new String[]{numeric?"+":"#+=","0",",","↵"},true);
            return;
        }
        if(symbols){for(String[] values:KeyboardLayout.SYMBOL_ROWS)row(values);}
        else{boolean script=KeyboardLayout.scriptKey(languages);String[][] layout=KeyboardLayout.keyRowsFor(renderedLayout,currentAlphabet(),script);if(KeyboardLayout.LATIN_ALPHABET.equals(currentAlphabet())&&KeyboardLayout.apostropheKey(languages))layout=KeyboardLayout.withApostrophe(layout);rowPitch=KeyboardLayout.pitch(java.util.Arrays.copyOf(layout,layout.length-1));for(int i=0;i<layout.length-1;i++)row(layout[i]);rowPitch=10;}
        row(KeyboardLayout.bottomRowFor(currentAlphabet(),symbols,!symbols&&KeyboardLayout.scriptKey(languages)));
        updateKeyCase();
    }
    private void hideKeyPreview(){previewHandler.removeCallbacksAndMessages(null);if(keyPreview!=null){keyPreview.dismiss();keyPreview=null;}}
    private void showKeyPreview(View anchor,String value){
        hideKeyPreview();TextView text=Ui.text(this,value,32,theme.symbol);text.setGravity(Gravity.CENTER);text.setBackground(Ui.background(theme.key,10,this));
        int width=Math.max(dp(48),anchor.getWidth()+dp(14)),height=dp(64);keyPreview=new PopupWindow(text,width,height,false);
        keyPreview.setTouchable(false);keyPreview.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);keyPreview.setClippingEnabled(false);keyPreview.setElevation(dp(6));
        try{keyPreview.showAsDropDown(anchor,(anchor.getWidth()-width)/2,-anchor.getHeight()-height+dp(8));}catch(WindowManager.BadTokenException ignored){hideKeyPreview();}
    }
    private void renderEmojiKeys(){
        emojiSearch=Ui.text(this,"",14,theme.strip);emojiSearch.setGravity(Gravity.CENTER_VERTICAL);emojiSearch.setPadding(dp(12),0,dp(8),0);emojiSearch.setBackground(Ui.background(theme.key,18,this));
        emojiSearch.setOnClickListener(v->{emojiSearching=true;shift=false;caps=false;manualShift=null;renderKeys();});emojiSearch.setContentDescription(UiText.text(this,"Search emojis"));keys.addView(emojiSearch,new LinearLayout.LayoutParams(-1,dp(38)));
        HorizontalScrollView tabs=Ui.scrollbars(new HorizontalScrollView(this));emojiTabScroll=tabs;tabs.setHorizontalScrollBarEnabled(false);LinearLayout choices=new LinearLayout(this);emojiTabs=choices;tabs.addView(choices);LinearLayout.LayoutParams tabsLayout=new LinearLayout.LayoutParams(-1,dp(34));tabsLayout.topMargin=dp(6);keys.addView(tabs,tabsLayout);
        for(int i=-1;i<EmojiCatalog.NAMES.length;i++){
            final int cat=i;
            View tab;
            if(i==-1){
                ImageButton clock=new ImageButton(this);
                clock.setPadding(0,0,0,0);
                clock.setScaleType(ImageView.ScaleType.CENTER);
                clock.setStateListAnimator(null);
                tab=clock;
            }else{
                Button category=button(EmojiCatalog.NAMES[i],11,false);
                category.setSingleLine(true);
                category.setEllipsize(android.text.TextUtils.TruncateAt.END);
                tab=category;
            }
            tab.setContentDescription(UiText.text(this,i==-1?"Recently used":EmojiCatalog.NAMES[i]));
            tab.setOnClickListener(v->{emojiCategory=cat;if(emojiSearching||!emojiQuery.isEmpty()){emojiQuery="";emojiSearching=false;renderKeys();}else{emojiGrid.setSelection(emojiStarts[cat+1]);selectEmojiTab(cat);}});
            choices.addView(tab,new LinearLayout.LayoutParams(dp(i==-1?42:82),dp(30)));
        }
        emojiGrid=Ui.scrollbars(new GridView(this));emojiGrid.setNumColumns(6);emojiGrid.setVerticalSpacing(0);emojiGrid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);keys.addView(emojiGrid,new LinearLayout.LayoutParams(-1,dp(emojiSearching?70:70+3*(keyHeight+6))));
        emojiGrid.setOnScrollListener(new AbsListView.OnScrollListener(){
            public void onScrollStateChanged(AbsListView view,int state){}
            public void onScroll(AbsListView view,int first,int visible,int total){if(!emojiQuery.isEmpty()||total==0)return;int cat=-1;for(int i=0;i<emojiStarts.length;i++)if(emojiStarts[i]<=first)cat=i-1;selectEmojiTab(cat);}
        });
        int requestedCategory=emojiCategory;updateEmojiResults();
        if(emojiQuery.isEmpty())emojiGrid.setSelection(emojiStarts[requestedCategory+1]);
        selectEmojiTab(requestedCategory);
        if(emojiSearching){boolean old=emojiMode;emojiMode=false;String[] layout=KeyboardLayout.rows(letterLayout());int start=keys.getChildCount();row(layout[0].split(""));emojiTypingStart=keys.getChildAt(start);row(layout[1].split(""));row((layout[2]+"⌫").split(""));emojiMode=old;row(new String[]{"ABC","space","Done"});}
        else row(new String[]{"ABC","space","⌫","↵"});
    }
    private void updateEmojiResults(){
        if(emojiSearch==null||emojiGrid==null)return;emojiSearch.setText("⌕  "+(emojiQuery.isEmpty()?UiText.text(this,"Search emojis"):emojiQuery)+(emojiSearching?"▏":""));
        List<EmojiLibrary.Entry> entries=new ArrayList<>();
        if(emojiQuery.isEmpty()){
            for(int cat=-1;cat<EmojiCatalog.NAMES.length;cat++){
                while(entries.size()%6!=0)entries.add(null);
                emojiStarts[cat+1]=entries.size();
                List<EmojiLibrary.Entry> section=cat==-1?EmojiLibrary.recent(this):EmojiLibrary.search(this,"",cat);
                // Give empty recents a row so it does not share the next tab's scroll position.
                if(cat==-1&&section.isEmpty())entries.add(null);
                entries.addAll(section);
            }
        }else entries.addAll(EmojiLibrary.search(this,emojiQuery,-1));
        if(entries.isEmpty())emojiSearch.setText(emojiSearch.getText()+" · "+UiText.text(this,emojiQuery.isEmpty()?"No recently used emojis":"No emojis found"));
        emojiGrid.setAdapter(new BaseAdapter(){
            public int getCount(){return entries.size();}
            public Object getItem(int position){return entries.get(position);}
            public long getItemId(int position){return position;}
            @Override public boolean areAllItemsEnabled(){return false;}
            @Override public boolean isEnabled(int position){return entries.get(position)!=null;}
            public View getView(int position,View recycled,ViewGroup parent){
                EmojiLibrary.Entry entry=entries.get(position);
                TextView cell=recycled==null?Ui.text(AdaptiveIme.this,"",28,theme.strip):(TextView)recycled;
                cell.setGravity(Gravity.CENTER);cell.setIncludeFontPadding(false);
                cell.setLayoutParams(new AbsListView.LayoutParams(-1,dp(46)));
                cell.setVisibility(entry==null?View.INVISIBLE:View.VISIBLE);
                cell.setText(entry==null?"":entry.value);
                cell.setContentDescription(entry==null?null:entry.label);
                return cell;
            }
        });
        emojiGrid.setOnItemClickListener((parent,view,position,id)->{
            EmojiLibrary.Entry entry=entries.get(position);
            InputConnection ic=getCurrentInputConnection();
            if(entry==null||ic==null)return;
            KeyboardHaptics.press(this);clearEditing();completion.clear();ic.commitText(entry.value,1);
            if(suggestionsAllowed&&learningAllowed)EmojiLibrary.remember(this,entry.value);
            manualShift=null;updateShift(true);refreshSuggestions();
        });
    }
    private void selectEmojiTab(int category){
        emojiCategory=category;if(emojiTabs==null)return;
        for(int i=0;i<emojiTabs.getChildCount();i++){
            View tab=emojiTabs.getChildAt(i);boolean selected=i==category+1;
            int surface=selected?theme.key:theme.background;
            tab.setSelected(selected);tab.setBackground(Ui.background(surface,13,this));
            if(tab instanceof ImageButton){
                ImageButton clock=(ImageButton)tab;
                clock.setBackgroundTintList(null);
                clock.setImageDrawable(new RecentsClockDrawable(this,Ui.contrast(surface,theme.strip)));
            }
            if(selected&&emojiTabScroll!=null)emojiTabScroll.smoothScrollTo(Math.max(0,tab.getLeft()-dp(70)),0);
        }
    }
    private void collapseEmojiSearch(){if(emojiMode&&emojiSearching){emojiSearching=false;hideKeyPreview();stopDelete();renderKeys();}}
    private String upperForTyping(String value){return LanguageEngine.upper(value,languages.size()==1&&languages.contains("tr")?"tr":null);}
    /** The letter rows' pitch while they are drawn (KeyboardLayout.pitch); 10 for every other row. */
    private int rowPitch=10;
    private void row(String[] values){row(values,false);}
    private void row(String[] values,boolean equalColumns){
        LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER);
        for(String raw:values){
            String shown=raw.equals("space")?"":raw.equals(KeyboardLayout.SCRIPT)?KeyboardLayout.alphabetLabel(nextAlphabet()):(!symbols?shownKey(raw):raw);
            Button b=button(shown,raw.length()>1?13:keyHeight==26?17:21,true);
            if(b instanceof KeyButton&&keyHeight==26)((KeyButton)b).setIconSize(20);
            else if(keyHeight==26){b.setSingleLine(true);b.setAutoSizeTextTypeUniformWithConfiguration(10,raw.length()>1?13:17,1,android.util.TypedValue.COMPLEX_UNIT_SP);}
            String description=raw.equals("⌫")?"Backspace":raw.equals("⇧")?"Shift":raw.equals("↵")?"Enter":raw.equals("☺")?"Emojis":raw.equals("▦")?"Number keypad":raw.equals("#+=")?"Symbols":raw.equals(KeyboardLayout.SCRIPT)?UiText.text(this,KeyboardLayout.alphabetName(nextAlphabet())):raw;
            b.setContentDescription(description);
            b.setOnClickListener(v->key(raw));
            if(raw.equals("⌫")){
                b.setOnTouchListener((v,event)->{
                    switch(event.getActionMasked()){
                        case MotionEvent.ACTION_DOWN:stopDelete();repeatDelete.start();key("⌫");repeatHandler.postDelayed(deleteTick,RepeatDelete.START_DELAY_MS);return true;
                        case MotionEvent.ACTION_UP:case MotionEvent.ACTION_CANCEL:stopDelete();updateShift(true);return true;
                        case MotionEvent.ACTION_MOVE:
                            if(event.getX()<0||event.getY()<0||event.getX()>v.getWidth()||event.getY()>v.getHeight())stopDelete();
                            return true;
                    }
                    return true;
                });
            }else if(raw.equals("⇧")){shiftKey=b;b.setOnLongClickListener(v->{caps=!caps;manualShift=caps;shift=caps;updateKeyCase();return true;});}
            else if(raw.equals("?")||raw.equals("!"))b.setOnLongClickListener(v->{showAccents(raw,raw.equals("?")?"¿":"¡");return true;});
            else if(kanaAlphabet()&&!symbols&&JapaneseInput.flickKey(raw))flickKey(b,raw);
            else if(japaneseAlphabet()&&!symbols&&(raw.equals(".")||raw.equals(",")||raw.equals("「")||raw.equals("」")||raw.equals("ー")))b.setOnLongClickListener(v->{showVariants(JapaneseInput.variants("."));return true;});
            else if(raw.equals(Devanagari.DANDA))b.setOnLongClickListener(v->{List<String> all=new ArrayList<>();all.add(raw);all.addAll(KeyboardLayout.bengali(currentAlphabet())?Bengali.variants(raw):Devanagari.variants(raw,languages.contains("sa")));showVariants(all);return true;});
            else if(raw.length()==1 && (Character.isLetter(raw.charAt(0))||devanagariAlphabet()&&Devanagari.key(raw)||thaiKey(raw))){
                letterKeys.put(b,raw);
                b.setOnTouchListener((v,event)->{
                    if(event.getActionMasked()==MotionEvent.ACTION_DOWN)showKeyPreview(b,b.getText().toString());
                    else if(event.getActionMasked()==MotionEvent.ACTION_UP){previewHandler.postDelayed(()->hideKeyPreview(),65);}
                    else if(event.getActionMasked()==MotionEvent.ACTION_CANCEL||event.getActionMasked()==MotionEvent.ACTION_MOVE&&(event.getX()<0||event.getY()<0||event.getX()>v.getWidth()||event.getY()>v.getHeight()))hideKeyPreview();
                    return false;
                });
                // Devanagari: nukta forms, conjuncts, digits, ॐ and Sanskrit marks, for whichever layer is showing.
                if(devanagariAlphabet()&&Devanagari.key(raw))b.setOnLongClickListener(v->{String base=shownKey(raw);List<String> options=Devanagari.variants(base,languages.contains("sa"));if(options.isEmpty())return false;List<String> all=new ArrayList<>();all.add(base);all.addAll(options);showVariants(all);return true;});
                // Thai: ฃ and ฅ on ข and ค.
                if(bengaliKey(raw))b.setOnLongClickListener(v->{String base=shownKey(raw);List<String> options=Bengali.variants(base);if(options.isEmpty())return false;List<String> all=new ArrayList<>();all.add(base);all.addAll(options);showVariants(all);return true;});
                if(thaiKey(raw))b.setOnLongClickListener(v->{String base=shownKey(raw);List<String> options=ThaiText.variants(base);if(options.isEmpty())return false;List<String> all=new ArrayList<>();all.add(base);all.addAll(options);showVariants(all);return true;});
                String variants=devanagariAlphabet()&&Devanagari.key(raw)||thaiKey(raw)?"":LanguageEngine.accents(raw,languages);
                if(!variants.isEmpty()){b.setContentDescription(description+", hold for accents");b.setOnLongClickListener(v->{showAccents(raw,variants);return true;});}
            }
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(keyHeight),equalColumns?1:KeyboardLayout.weight(raw,values,rowPitch));
            p.setMargins(dp(2),dp(3),dp(2),dp(3));row.addView(b,p);
        }
        keys.addView(row);
    }
    private Button button(String title,int size,boolean key){
        Button b=KeyButton.supports(title)?new KeyButton(this,title):Ui.button(this,title);b.setTextSize(size);b.setPadding(0,0,0,0);
        b.setTag(key);b.setTextColor(b instanceof KeyButton&&((KeyButton)b).isHieroglyph()?theme.icon():key?theme.symbol:theme.strip);b.setBackground(Ui.background(key?theme.key:theme.background,8,this));
        if(title.equals("▦")){b.setBackgroundTintList(null);b.setBackgroundColor(theme.background);b.setTextColor(theme.key);}
        b.setIncludeFontPadding(false);b.setGravity(Gravity.CENTER);b.setMinHeight(0);b.setMinimumHeight(0);b.setMinWidth(0);b.setMinimumWidth(0);b.setStateListAnimator(null);b.setElevation(0);b.setFocusable(false);return b;
    }
    private void recolor(View v){
        if(v instanceof KeyboardAppearance)return;
        if(v!=null&&v==setupUpdate){UpdateButton.paint((Button)v,AppUpdate.MENU_RADIUS_DP,this);return;}
        if(v==setupTabs||v==setupPlus){
            LinearLayout row=(LinearLayout)v;
            row.setBackground(Ui.background((theme.key&0x00ffffff)|0x33000000,22,this));
            for(int i=0;i<row.getChildCount();i++){
                Button tab=(Button)row.getChildAt(i);
                tab.setBackground(Ui.background(tab.isSelected()?theme.key:Color.TRANSPARENT,20,this));
                tab.setTextColor(Ui.contrast(tab.isSelected()?theme.key:theme.background,theme.strip));
            }
            return;
        }
        if(v instanceof Switch)((Switch)v).setTextColor(Ui.contrast(theme.background,theme.strip));
        else if(v instanceof Button){Button b=(Button)v;boolean key=Boolean.TRUE.equals(b.getTag());b.setTextColor(b instanceof KeyButton&&((KeyButton)b).isHieroglyph()?theme.icon():key?theme.symbol:theme.strip);b.setBackground(Ui.background(key?theme.key:theme.background,8,this));}
        if(v instanceof KeyButton&&((KeyButton)v).isNumberPad()){v.setBackgroundColor(theme.background);((Button)v).setTextColor(theme.key);}
        if(v instanceof android.view.ViewGroup){android.view.ViewGroup group=(android.view.ViewGroup)v;for(int i=0;i<group.getChildCount();i++)recolor(group.getChildAt(i));}
    }
    private void syncKeyboardTheme(){
        if(root==null||!root.isAttachedToWindow())return;
        if(setupAppearance!=null){setupAppearance.syncAppliedColors();return;}
        KeyboardTheme current=KeyboardTheme.get(this);
        String layout=letterLayout();
        if(current.sameColors(theme)&&layout.equals(renderedLayout))return;
        theme=current;refreshThemeColors();
        if(!setupMode&&!originMode)renderKeys();
        Window window=getWindow().getWindow();if(window!=null)window.setNavigationBarColor(theme.background);
    }
    private void previewSetupTheme(KeyboardTheme preview){
        if(preview.sameColors(theme))return;
        theme=preview;refreshThemeColors();
        Window window=getWindow().getWindow();if(window!=null)window.setNavigationBarColor(theme.background);
    }
    private void refreshThemeColors(){
        roundedPanel();recolor(root);label.setTextColor(theme.symbol);
        phraseUndoButton.setImageTintList(android.content.res.ColorStateList.valueOf(theme.symbol));
        if(wordUndoButton!=null){wordUndoButton.setImageTintList(android.content.res.ColorStateList.valueOf(theme.symbol));wordUndoButton.setBackground(Ui.background(theme.background,8,this));}
        if(phraseSpeakButton!=null){phraseSpeakButton.setImageTintList(android.content.res.ColorStateList.valueOf(theme.icon()));phraseSpeakButton.setBackground(Ui.background(theme.background,8,this));}
        phraseUndoButton.setBackground(Ui.background(theme.background,8,this));
        String badge=Color.luminance(theme.background)<.179?"google_translate_white":"google_translate_color";
        googleBadge.setImageResource(getResources().getIdentifier(badge,"drawable",getPackageName()));
        googleBadge.setImageTintList(android.content.res.ColorStateList.valueOf(theme.symbol)); // the letters' colour (owner, rc49)
    }
    private void key(String value){
        KeyboardHaptics.press(this);
        if(emojiMode&&emojiSearching){
            if(value.equals("ABC")){emojiMode=false;emojiSearching=false;emojiQuery="";renderKeys();return;}
            if(value.equals("Done")||value.equals("↵")){emojiSearching=false;renderKeys();return;}
            if(value.equals("⌫")){if(!emojiQuery.isEmpty())emojiQuery=emojiQuery.substring(0,emojiQuery.offsetByCodePoints(emojiQuery.length(),-1));}
            else if(value.equals("space"))emojiQuery+=" ";else if(!value.equals("⇧"))emojiQuery+=value;
            updateEmojiResults();return;
        }
        InputConnection ic=getCurrentInputConnection();if(ic==null)return;hideAccents();hangulKeep=false;
        if(chineseKey(ic,value))return;
        if(telexKey(ic,value))return;
        if(!Arrays.asList("⇧","123","ABC","☺","▦","#+=",KeyboardLayout.SCRIPT).contains(value))clearWordUndo(); // typing on ends the undo
        if(!Arrays.asList("⇧","123","ABC","☺","▦","#+=",KeyboardLayout.SCRIPT).contains(value)){
            clearPhraseUndo();
            if(!autoSpaceBefore.isEmpty()){
                CharSequence b=ic.getTextBeforeCursor(256,0),a=ic.getTextAfterCursor(64,0),selected=ic.getSelectedText(0);
                if(selected==null||selected.length()==0)if(b!=null&&a!=null&&b.toString().endsWith(autoSpaceBefore)&&a.toString().equals(autoSpaceAfter)){
                    if(SuggestionEdit.closingPunctuation(value)){ic.beginBatchEdit();try{if(ic.deleteSurroundingText(1,0))ic.commitText(value,1);}finally{ic.endBatchEdit();}clearEditing();completion.clear();manualShift=null;updateShift(true);refreshSuggestions();return;}
                    if(value.equals("space")){autoSpaceBefore="";return;}
                }
            }
            clearEditing();
        }
        if(value.equals("⌫")||(value.length()==1&&WordContext.isLetter(value.codePointAt(0))))completion.clear();
        learnBeforeKey(ic,value);
        // Greek: σ ending a word becomes ς when a space, return or punctuation follows.
        if(languages.contains("el")&&(value.equals("space")||value.equals("↵")||value.length()==1&&".,!?;:".contains(value))){
            CharSequence b=ic.getTextBeforeCursor(2,0);
            if(b!=null&&KeyboardLayout.finalSigma(b.toString())){ic.beginBatchEdit();try{if(ic.deleteSurroundingText(1,0))ic.commitText("ς",1);}finally{ic.endBatchEdit();}}
        }
        switch(value){
            case "⇧":shift=!shift;caps=false;manualShift=shift;updateKeyCase();return;
            case "123":case "#+=":numberPad=false;symbols=true;renderKeys();return;
            case "▦":numberPad=true;renderKeys();return;
            // Owner, 11 Dec 2026: every alphabet starts a sentence the same way. Shift is worked out for the new layout
            // (capital in Latin, Cyrillic and Greek; never in pinyin, romaji or Devanagari), not carried over from the old one.
            case KeyboardLayout.SCRIPT:if(!telexKeys.isEmpty()){ic.finishComposingText();telexKeys="";}alphabet++;manualShift=null;updateShift(false);renderKeys();return;
            case "ABC":numberPad=false;symbols=false;emojiMode=false;renderKeys();return;
            case "☺":emojiMode=true;emojiSearching=false;emojiQuery="";renderKeys();return;
            case "⌫":
                CharSequence selection=ic.getSelectedText(0);
                if(selection!=null && selection.length()>0)ic.commitText("",1);
                else if(!jamoBackspace(ic)){
                    CharSequence context=ic.getTextBeforeCursor(repeatDelete.words()?2048:128,0);int count=context==null?0:repeatDelete.words()&&suggestionsAllowed?DeletionUnit.wordLength(context.toString()):DeletionUnit.length(context.toString());
                    if(count==0||!ic.deleteSurroundingText(count,0))sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);
                }
                break;
            case "↵":
                EditorInfo info=getCurrentInputEditorInfo();int action=info==null?0:info.imeOptions&EditorInfo.IME_MASK_ACTION;
                if(info!=null && (info.imeOptions&EditorInfo.IME_FLAG_NO_ENTER_ACTION)==0 && action!=EditorInfo.IME_ACTION_NONE && action!=EditorInfo.IME_ACTION_UNSPECIFIED)ic.performEditorAction(action);
                else ic.commitText("\n",1);
                break;
            default:{
                // The kana pad without composing (a password field): 小゛゜ does nothing, 、。?! is a comma.
                if(JapaneseInput.MODIFY.equals(value))break;
                if(JapaneseInput.PUNCTUATION_KEY.equals(value)){ic.commitText("、",1);break;}
                if(devanagariAlphabet()&&!symbols&&Devanagari.key(value)){
                    // A vowel sign with no consonant before it becomes the independent vowel (ा → आ).
                    CharSequence b=ic.getTextBeforeCursor(2,0);Devanagari.Edit edit=Devanagari.compose(b==null?"":b.toString(),shownKey(value));
                    ic.beginBatchEdit();try{if(edit.delete>0)ic.deleteSurroundingText(edit.delete,0);ic.commitText(edit.text,1);}finally{ic.endBatchEdit();}
                    break;
                }
                if(bengaliKey(value)&&!symbols){
                    // A vowel sign with no consonant before it becomes the independent vowel (া → আ); য় ড় ঢ় type letter + nukta.
                    CharSequence b=ic.getTextBeforeCursor(2,0);Devanagari.Edit edit=Bengali.compose(b==null?"":b.toString(),shownKey(value));
                    ic.beginBatchEdit();try{if(edit.delete>0)ic.deleteSurroundingText(edit.delete,0);ic.commitText(edit.text,1);}finally{ic.endBatchEdit();}
                    break;
                }
                if(hangulKey(value)&&!symbols){
                    // A jamo joins the syllable before the cursor (가 + ㄱ → 각, 각 + ㅏ → 가가).
                    CharSequence b=ic.getTextBeforeCursor(1,0);Devanagari.Edit edit=HangulInput.compose(b==null?"":b.toString(),shownKey(value));
                    ic.beginBatchEdit();try{if(edit.delete>0)ic.deleteSurroundingText(edit.delete,0);ic.commitText(edit.text,1);}finally{ic.endBatchEdit();}
                    hangulKeep=true;break;
                }
                String typed=value.equals("space")?" ":(shift&&!symbols?(thaiKey(value)?ThaiText.shifted(value):upperForTyping(value)):value);
                if(caps)typed=KeyboardLayout.greekCapsLock(typed);
                if(typed.equals("j")){CharSequence b=ic.getTextBeforeCursor(2,0);if(KeyboardLayout.dutchCapitalJ(b==null?null:b.toString(),languages))typed="J";}
                ic.commitText(typed,1);
            }
        }
        if(value.equals("⌫")&&wordLearning&&learner!=null){CharSequence now=ic.getTextBeforeCursor(64,0);learner.deleted(now==null?"":now.toString());}
        hangulComposing=hangulKeep;manualShift=null;updateShift(true);refreshSuggestions();
    }
    /**
     * P6 item 24: letters (pinyin) or zhuyin symbols and tone keys compose; space picks the first candidate,
     * return keeps the typed letters, punctuation becomes full width. Returns true when the key was handled.
     */
    private boolean chineseKey(InputConnection ic,String value){
        if(!chineseAlphabet())return false;
        if(japaneseAlphabet())return japaneseKey(ic,value);
        boolean letters=!symbols&&!numberPad,zhuyin=zhuyinAlphabet();
        boolean compose=zhuyin?letters&&ChineseInput.zhuyinKey(value):letters&&value.length()==1&&value.charAt(0)>='a'&&value.charAt(0)<='z'||value.equals("'")&&!chineseBuffer.isEmpty();
        if(compose){clearWordUndo();clearEditing();setChineseBuffer(ic,chineseBuffer+value);return true;}
        String mark=value.length()==1?ChineseInput.punctuation(value,quoteOpens(ic,value)):null;
        if(chineseBuffer.isEmpty()){
            if(mark==null)return false;
            clearWordUndo();clearEditing();ic.commitText(mark,1);manualShift=null;updateShift(true);refreshSuggestions();return true;
        }
        switch(value){
            case "⇧":case "123":case "ABC":case "#+=":case "▦":return false;
            case "⌫":setChineseBuffer(ic,chineseBuffer.substring(0,chineseBuffer.length()-1));return true;
            case "↵":clearWordUndo();commitChinese(ic,null);refreshSuggestions();return true;
            case "space":withFirstChinese(this::pickChinese);return true;
            default:
                // Anything else ends the composition with the first candidate, then types as usual.
                clearWordUndo();commitChinese(ic,freshChinese()?firstChinese():null);
                if(mark!=null){ic.commitText(mark,1);refreshSuggestions();return true;}
                return false;
        }
    }
    /**
     * Owner, rc43: Japanese. Romaji letters or flicked kana compose (JapaneseInput); 小゛゜ voices or shrinks the last
     * kana; space converts with the first candidate; return keeps the kana; punctuation is full width (、。「」).
     */
    private boolean japaneseKey(InputConnection ic,String value){
        boolean letters=!symbols&&!numberPad,kana=kanaAlphabet();
        String add=null;
        if(letters&&!kana&&value.length()==1&&(value.charAt(0)>='a'&&value.charAt(0)<='z'||value.equals("'")&&!chineseBuffer.isEmpty()))add=value;
        else if(JapaneseInput.kana(value)&&(kana||!chineseBuffer.isEmpty()||value.equals("ー")))add=value;
        else if(value.equals("-")&&!chineseBuffer.isEmpty())add="ー";
        if(add!=null){clearWordUndo();clearEditing();setChineseBuffer(ic,JapaneseInput.type(chineseBuffer,add));return true;}
        if(value.equals(JapaneseInput.MODIFY)){if(!chineseBuffer.isEmpty())setChineseBuffer(ic,JapaneseInput.modify(chineseBuffer));return true;}
        String mark=JapaneseInput.punctuation(value);
        if(chineseBuffer.isEmpty()){
            if(mark==null)return false;
            clearWordUndo();clearEditing();ic.commitText(mark,1);manualShift=null;updateShift(true);refreshSuggestions();return true;
        }
        switch(value){
            case "⇧":case "123":case "ABC":case "#+=":case "▦":return false;
            case "⌫":setChineseBuffer(ic,chineseBuffer.substring(0,chineseBuffer.length()-1));return true;
            case "↵":clearWordUndo();chineseBuffer=JapaneseInput.finish(chineseBuffer);commitChinese(ic,null);refreshSuggestions();return true;
            case "space":withFirstChinese(this::pickChinese);return true;
            default:
                // Anything else ends the composition with the first candidate, then types as usual.
                clearWordUndo();commitChinese(ic,freshChinese()?firstChinese():null);
                if(mark!=null){ic.commitText(mark,1);refreshSuggestions();return true;}
                return false;
        }
    }
    private boolean quoteOpens(InputConnection ic,String value){
        CharSequence b=ic.getTextBeforeCursor(256,0);String before=b==null?"":b.toString();
        return value.equals("'")?ChineseInput.quoteOpens(before,'‘','’'):ChineseInput.quoteOpens(before,'“','”');
    }
    private void setChineseBuffer(InputConnection ic,String text){
        chineseBuffer=text;
        if(text.isEmpty())ic.commitText("",1);else ic.setComposingText(text,1);
        refreshSuggestions();
    }
    private boolean freshChinese(){return chineseCandidatesFor.equals(chineseBuffer);}
    private ChineseInput.Candidate firstChinese(){return chineseCandidates.isEmpty()?null:chineseCandidates.get(0);}
    /** Commits a candidate and the rest of the buffer as typed, or the whole buffer when there is no candidate. */
    private void commitChinese(InputConnection ic,ChineseInput.Candidate c){
        String text=c==null?chineseBuffer:c.text+ChineseInput.remainder(chineseBuffer,c);
        resetChinese();ic.commitText(text,1);
    }
    /** Space can arrive before the worker has ranked the buffer: wait for it rather than commit raw letters. */
    private void withFirstChinese(java.util.function.Consumer<ChineseInput.Candidate> action){
        if(freshChinese()){action.accept(firstChinese());return;}
        final String buffer=chineseBuffer;final boolean zhuyin=zhuyinAlphabet(),japanese=japaneseAlphabet();final String code=KeyboardLayout.chineseCode(currentAlphabet(),languages);
        final int previous=chineseContext(buffer);
        worker.execute(()->{List<ChineseInput.Candidate> found=findChinese(buffer,zhuyin,japanese,code,previous);main.post(()->{if(!buffer.equals(chineseBuffer))return;chineseCandidates=found;chineseCandidatesFor=buffer;action.accept(firstChinese());});});
    }
    /** The Hanzi before the composing pinyin, or -1: it ranks the candidates (ChinesePairs). Main thread. */
    private int chineseContext(String buffer){
        InputConnection ic=getCurrentInputConnection();CharSequence b=ic==null?null:ic.getTextBeforeCursor(buffer.length()+8,0);
        String before=b==null?"":b.toString();
        return ChinesePairs.previous(before.endsWith(buffer)?before.substring(0,before.length()-buffer.length()):before);
    }
    private static volatile ChinesePairs chinesePairs;
    /** assets/chinese-pairs.tsv, read once on the worker the first time Chinese is typed. */
    private ChinesePairs chinesePairs(){
        ChinesePairs pairs=chinesePairs;if(pairs!=null)return pairs;
        try(java.io.Reader r=new java.io.InputStreamReader(getAssets().open("chinese-pairs.tsv"),java.nio.charset.StandardCharsets.UTF_8)){pairs=ChinesePairs.read(r);}
        catch(java.io.IOException|RuntimeException e){pairs=ChinesePairs.NONE;}
        chinesePairs=pairs;return pairs;
    }
    /** Worker only. */
    private List<ChineseInput.Candidate> findChinese(String buffer,boolean zhuyin,boolean japanese,String code,int previous){
        try{
            // Japanese: the kana themselves are candidates even before the pack is downloaded.
            if(japanese){
                boolean open=dictionary.open(getApplicationContext());
                return JapaneseInput.candidates(buffer,open?dictionary.japaneseReadings(code):(key,prefix,limit)->Collections.emptyList(),40,open&&dictionary.japaneseKanaKeys(code));
            }
            if(!dictionary.open(getApplicationContext()))return Collections.emptyList();
            ChineseInput.Readings readings=dictionary.chineseReadings(code);
            ChinesePairs pairs=chinesePairs();
            return zhuyin?ChineseInput.zhuyinCandidates(buffer,readings,40,previous,pairs):ChineseInput.candidates(buffer,readings,40,previous,pairs);
        }catch(RuntimeException e){return Collections.emptyList();}
    }
    /** Picks a candidate: its characters are committed and the syllables it did not use stay composing. */
    private void pickChinese(ChineseInput.Candidate c){
        InputConnection ic=getCurrentInputConnection();if(ic==null)return;
        if(c==null){commitChinese(ic,null);refreshSuggestions();return;}
        String buffer=chineseBuffer,rest=ChineseInput.remainder(buffer,c);
        CharSequence b=ic.getTextBeforeCursor(128,0),a=ic.getTextAfterCursor(64,0);String before=b==null?"":b.toString();
        String context=before.endsWith(buffer)?before.substring(0,before.length()-buffer.length()):before;
        clearWordUndo();chineseBuffer=rest;
        ic.beginBatchEdit();try{ic.commitText(c.text,1);if(!rest.isEmpty())ic.setComposingText(rest,1);}finally{ic.endBatchEdit();}
        if(rest.isEmpty()){rememberWordUndo(context,a==null?"":a.toString(),c.text,buffer.substring(0,Math.min(buffer.length(),c.consumed)),true);
            // Owner, 1 Dec 2026: a picked Chinese word shows its translations, even inside a longer run of Hanzi.
            completion.accept(c.text);preferredWord=c.text;preferredLanguage=KeyboardLayout.chineseCode(currentAlphabet(),languages);}
        refreshSuggestions();
    }
    private void renderChinese(int ticket){
        final String buffer=chineseBuffer;final boolean zhuyin=zhuyinAlphabet(),japanese=japaneseAlphabet();final String code=KeyboardLayout.chineseCode(currentAlphabet(),languages);
        if(dictionary.loadState.equals("loading"))label.setText(LanguagePacks.LIBRARY.stripStatus());
        final int previous=japanese?-1:chineseContext(buffer);
        worker.execute(()->{
            if(ticket!=generation)return;
            List<ChineseInput.Candidate> found=findChinese(buffer,zhuyin,japanese,code,previous);
            main.post(()->{
                if(ticket!=generation||candidates==null||!buffer.equals(chineseBuffer))return;
                chineseCandidates=found;chineseCandidatesFor=buffer;candidates.removeAllViews();label.setText("");
                if(found.isEmpty()){hint(dictionary.loadState.equals("ready")?"Keep typing":"Download your languages in AMK settings");return;}
                HorizontalScrollView scroll=Ui.scrollbars(new HorizontalScrollView(this));scroll.setHorizontalScrollBarEnabled(false);LinearLayout strip=new LinearLayout(this);scroll.addView(strip);
                for(ChineseInput.Candidate c:found){
                    Button b=button(japanese?JapaneseInput.label(c):ChineseInput.label(c,zhuyin),15,false);b.setAllCaps(false);b.setSingleLine(true);b.setPadding(dp(12),0,dp(12),0);
                    b.setContentDescription("Insert "+c.text);b.setOnClickListener(v->{KeyboardHaptics.press(this);pickChinese(c);});
                    strip.addView(b,new LinearLayout.LayoutParams(-2,-1));
                }
                candidates.addView(scroll,new LinearLayout.LayoutParams(-1,-1));
            });
        });
    }
    /** P6 item 6: feed typed letters and separators to the word learner. Suggestions never reach it. */
    private void learnBeforeKey(InputConnection ic,String value){
        if(!wordLearning||learner==null||value.equals("⌫")||Arrays.asList("⇧","123","ABC","☺","▦","#+=",KeyboardLayout.SCRIPT).contains(value))return;
        CharSequence sequence=ic.getTextBeforeCursor(64,0);String before=sequence==null?"":sequence.toString();
        String text=value.equals("space")?" ":value.equals("↵")?"\n":!symbols?shownKey(value):value;
        if(text.equals("j")&&KeyboardLayout.dutchCapitalJ(before,languages))text="J";
        String done;
        // Devanagari vowel signs and the virama belong to the word being typed (WordContext.isLetter counts marks).
        if(text.codePointCount(0,text.length())==1&&WordContext.isLetter(text.codePointAt(0)))done=learner.letter(text,before);
        else if(WordLearner.isSeparator(text))done=learner.separator(before);
        else if(WordLearner.joiner(text.codePointAt(0))&&!WordLearner.trailingWord(before).isEmpty())done=learner.letter(text,before);
        else done=learner.other(before);
        countLearned(done);
    }
    /** Pivoted chips shown in this process, per "source>target" pair. Local only (D1): never sent, never stored. */
    private final Map<String,Integer> pivotCounts=new TreeMap<>();
    private void countPivot(String source,String target){
        String pair=(source!=null?source:"unknown")+">"+target;pivotCounts.merge(pair,1,Integer::sum);
        android.util.Log.d("AMKPivot","via English: "+pivotCounts); // language codes and counts only, no words
    }
    private void learnAccent(String text){
        if(!wordLearning||learner==null)return;
        InputConnection ic=getCurrentInputConnection();if(ic==null)return;
        CharSequence sequence=ic.getTextBeforeCursor(64,0);
        countLearned(learner.letter(text,sequence==null?"":sequence.toString()));
    }
    private void finishLearning(){if(learner!=null){if(wordLearning)countLearned(learner.confirm());learner.reset();}}
    private void countLearned(String word){
        if(word==null||learner==null)return;
        boolean known;
        // A dictionary that is missing or being reopened counts as knowing the word: never learn by mistake.
        try{known=dictionary.containsAny(word)||PersonalVocabulary.contains(personal,word);}catch(RuntimeException e){known=true;}
        String learned=learner.count(word,known);
        if(learned!=null)personal=PersonalVocabulary.addLearned(this,learned);
        if(learner.dirty())PersonalVocabulary.saveCounts(this,learner);
    }
    private void showAccents(String base,String variants){
        String options=base+variants;List<String> values=new ArrayList<>();
        for(String value:LanguageEngine.letters(options))values.add(shift?upperForTyping(value):value);
        showVariants(values);
    }
    /**
     * Owner, rc43: the 12-key pad's flick. A tap types the key's kana (あ); a flick left, up, right or down types
     * い, う, え or お of its row, previewed while the finger moves; holding shows all five on the strip.
     */
    private void flickKey(Button b,String raw){
        final float[] start=new float[2];final int[] shown={JapaneseInput.TAP};final boolean[] held={false};
        b.setContentDescription(raw+", flick for more kana");
        b.setOnLongClickListener(v->{held[0]=true;hideKeyPreview();showVariants(JapaneseInput.variants(raw));return true;});
        b.setOnTouchListener((v,event)->{
            float threshold=dp(18);
            switch(event.getActionMasked()){
                case MotionEvent.ACTION_DOWN:start[0]=event.getX();start[1]=event.getY();held[0]=false;shown[0]=JapaneseInput.TAP;showKeyPreview(b,JapaneseInput.flick(raw,JapaneseInput.TAP));return false;
                case MotionEvent.ACTION_MOVE:{
                    int d=JapaneseInput.direction(event.getX()-start[0],event.getY()-start[1],threshold);
                    if(d!=shown[0]&&!held[0]){shown[0]=d;if(d!=JapaneseInput.TAP)v.cancelLongPress();showKeyPreview(b,JapaneseInput.flick(raw,d));}
                    return false;
                }
                case MotionEvent.ACTION_UP:{
                    hideKeyPreview();if(held[0])return false;
                    int d=JapaneseInput.direction(event.getX()-start[0],event.getY()-start[1],threshold);
                    if(d==JapaneseInput.TAP)return false; // the click types the key's own kana
                    v.setPressed(false);key(JapaneseInput.flick(raw,d));return true;
                }
                case MotionEvent.ACTION_CANCEL:hideKeyPreview();return false;
                default:return false;
            }
        });
    }
    /** The accent strip: one button per option (a letter, or a Devanagari conjunct of several characters). */
    private void showVariants(List<String> values){
        hideKeyPreview();
        accents.removeAllViews();
        Set<String> visible=new HashSet<>();
        for(String value:values) {
            final String commit=value;if(!visible.add(commit))continue;
            Button b=button(value,20,false);b.setContentDescription("Insert "+value);
            b.setOnClickListener(v->{clearEditing();completion.clear();learnAccent(commit);InputConnection ic=getCurrentInputConnection();if(ic!=null)ic.commitText(commit,1);hideAccents();manualShift=null;updateShift(true);refreshSuggestions();});
            accents.addView(b,new LinearLayout.LayoutParams(0,-1,1));
        }
        Button cancel=button("×",20,false);cancel.setContentDescription("Close accents");cancel.setOnClickListener(v->hideAccents());accents.addView(cancel,new LinearLayout.LayoutParams(dp(36),-1));
        accents.setVisibility(View.VISIBLE);
        candidates.setVisibility(View.GONE);
    }
    private void hideAccents(){if(accents!=null){accents.setVisibility(View.GONE);accents.removeAllViews();}if(candidates!=null)candidates.setVisibility(setupMode?View.GONE:View.VISIBLE);}
    private void refreshSuggestions(){
        phraseMode=false;
        if(emojiMode){wordResultUsesGoogle=false;updateOwlControls();generation++;phraseContext=null;if(phraseButton!=null)phraseButton.setVisibility(View.GONE);if(candidates!=null)candidates.setVisibility(View.GONE);if(label!=null){label.setCompoundDrawables(null,null,null,null);label.setText("");}return;}
        if(setupMode||originMode)return;
        wordResultUsesGoogle=false;
        updateOwlControls();
        // Owner, rc46: "keeping the owl always there" on the typing surface, phrase or not (OwlButton).
        phraseContext=null;fieldText="";if(phraseButton!=null)phraseButton.setVisibility(OwlButton.shown(true)?View.VISIBLE:View.GONE);
        final int ticket=++generation;main.removeCallbacksAndMessages(null);
        if(candidates==null)return;candidates.removeAllViews();displayWord="";
        label.setOnClickListener(v->{if(setupMode)closeSetup();});label.setCompoundDrawables(null,null,null,null);label.setText("");
        if(!chineseBuffer.isEmpty()&&chineseAlphabet()){renderChinese(ticket);return;}
        InputConnection ic=getCurrentInputConnection();
        if(languages.isEmpty()){hint("Open Setup to confirm your languages");return;}
        if(!suggestionsAllowed || ic==null){hint("Password or non-text field · suggestions off");return;}
        CharSequence selection=ic.getSelectedText(0);
        CharSequence before=ic.getTextBeforeCursor(128,0), after=ic.getTextAfterCursor(64,0);
        if(before==null){hint("Suggestions unavailable in this field");return;}
        String phraseBefore=editorText(ic.getTextBeforeCursor(PhraseContext.CONTEXT_LIMIT,0)),phraseAfter=editorText(ic.getTextAfterCursor(PhraseContext.CONTEXT_LIMIT,0));
        if(phraseUndo!=null&&!phraseUndo.matches(phraseBefore,phraseAfter,editorText(selection)))clearPhraseUndo();
        history.check(phraseBefore,phraseAfter,editorText(selection));updateWordArrow();
        phraseContext=PhraseContext.capture(phraseBefore,phraseAfter,editorText(selection));fieldText=SpeechPolicy.field(phraseBefore,editorText(selection),phraseAfter);
        phraseButton.setVisibility(OwlButton.shown(true)?View.VISIBLE:View.GONE);
        final boolean selected=selection!=null&&selection.length()>0;
        final boolean editingWord=!selected&&after!=null&&after.length()>0&&WordContext.isLetter(Character.codePointAt(after,0));
        // Hanzi have no spaces: the word is the Chinese word just picked, else the longest known word ending the run.
        final String run=LanguageEngine.prefix(before.toString()),picked=completion.acceptedHan(run);
        final String prefix=picked!=null?picked:HanText.lastWord(run,dictionary::containsAny);
        if(prefix.length()>48){hint("Keep typing");return;}
        final String phrase=dictionary.conversation.completedPhrase(before.toString(),languages);
        final String target=selected?selection.toString().trim():editingWord?WordContext.atCursor(before.toString(),after.toString()):!phrase.isEmpty()?phrase:prefix.isEmpty()?HanText.lastWord(WordContext.lastWord(before.toString()),dictionary::containsAny):prefix;
        if(target.length()>80 || (selected && !ConversationPolicy.validSelection(target))){hint("Select a single word for translations");return;}
        displayWord=target;
        composingWord=selected||editingWord?"":prefix;typedWord=selected?"":target;typedLanguage=null;updateOwlControls();
        final boolean completeNow=(editingWord||completion.translate(before.toString(),selected)||!phrase.isEmpty()&&prefix.isEmpty())&&!target.isEmpty();
        final boolean translateNow=completeNow;
        final String context=before.toString(),following=after==null?"":after.toString();
        if(!autoSpaceBefore.isEmpty()&&(!context.endsWith(autoSpaceBefore)||!following.equals(autoSpaceAfter))){autoSpaceBefore=autoSpaceAfter="";}
        final String retained=!senseBefore.isEmpty()&&context.endsWith(senseBefore)&&following.equals(senseAfter)?lockedSense:null;
        if(retained==null){lockedSense=null;senseBefore="";}
        final Set<String> enabled=new LinkedHashSet<>(languages);
        final List<PersonalVocabulary.Language> custom=personal;
        final String preferred=preferredWord.equalsIgnoreCase(target)?preferredLanguage:null;
        final String ownEnglish=PersonalVocabulary.english(custom,preferred,target);
        hint("");
        if(dictionary.loadState.equals("loading"))label.setText(LanguagePacks.LIBRARY.stripStatus());
        main.postDelayed(()->worker.execute(()->{
            if(ticket!=generation)return;
            dictionary.stop=()->ticket!=generation; // a newer keystroke stops this lookup's long stages
            List<LanguageEngine.Suggestion> suggestions=new ArrayList<>();
            List<DictionaryStore.Meaning> meanings=Collections.emptyList();boolean available=dictionary.open(getApplicationContext());String source=preferred;boolean unknown=false;String typingLanguage=null;
            try{
                if(available){
                    if(!selected&&!translateNow){
                        String detected=dictionary.detectLanguage(context,enabled);typingLanguage=detected;lastTypingLanguage=detected;
                        suggestions.addAll(dictionary.suggest(context,enabled,detected));
                        if(ticket!=generation)return;
                        // P6 item 2: offered on the strip only; AMK never corrects by itself.
                        suggestions.addAll(dictionary.corrections(context,enabled,PersonalVocabulary.contains(custom,prefix),letterLayout(),detected));
                    }
                    if(translateNow){
                        meanings=dictionary.translate(target,preferred,enabled,ownEnglish,context,following,retained);
                        if(ticket!=generation)return;
                    }
                    if(!target.isEmpty()&&(translateNow||suggestions.isEmpty()))unknown=!dictionary.containsAny(target)&&!PersonalVocabulary.contains(custom,target);
                }else if(!selected)suggestions.addAll(engine.suggest(context,enabled));
                if(!selected){suggestions.addAll(PersonalVocabulary.suggest(custom,prefix));suggestions.addAll(LanguageEngine.contractions(prefix,enabled));}
            }catch(RuntimeException ignored){available=false;}
            if(source==null&&!meanings.isEmpty())source=meanings.get(0).source;
            if(translateNow&&source==null)source=dictionary.languageOf(target,enabled);
            if(ticket!=generation)return;
            final Map<String,List<DictionaryStore.Etymology>> historyResult=Collections.emptyMap();
            final Map<String,String> readingResult=new HashMap<>();if(source!=null){String reading=dictionary.reading(source,target);if(!reading.isEmpty())readingResult.put(originKey(source,target),reading);}
            for(LanguageEngine.Suggestion item:suggestions)if(!item.reading.isEmpty())readingResult.put(originKey(item.language,item.word),item.reading);
            for(DictionaryStore.Meaning meaning:meanings)for(Map.Entry<String,List<String>> values:meaning.words.entrySet())for(String word:values.getValue()){String reading=dictionary.reading(values.getKey(),word);if(!reading.isEmpty())readingResult.put(originKey(values.getKey(),word),reading);}
            // Cursor edits can show meanings but must never rewrite the word being edited.
            final List<LanguageEngine.Suggestion> result=new ArrayList<>();if(!translateNow&&!selected)result.addAll(dictionary.conversation.suggest(context,enabled));for(LanguageEngine.Suggestion candidate:SuggestionRanking.matching(suggestions,prefix,40))if(result.stream().noneMatch(item->item.word.equals(candidate.word)))result.add(candidate);result.sort((x,y)->Boolean.compare(y.personal,x.personal)); /* stable: the user's own words first */final List<DictionaryStore.Meaning> translated=meanings;final String originalSource=source;final boolean offerSave=unknown;final boolean dictionaryReady=available;
            final String spokenLanguage=source!=null?source:typingLanguage!=null?typingLanguage:result.isEmpty()?null:result.get(0).language;
            main.post(()->{
                if(ticket!=generation||candidates==null)return;candidates.removeAllViews();origins=historyResult;readings=readingResult;
                if(target.equals(typedWord)){typedLanguage=spokenLanguage;updateOwlControls();}
                label.setText("");
                // Owner, 15 Dec 2026: "none of the words typed should change automatically unless the user selects them from the
                // suggestions". A finished word is no longer replaced by its dictionary capitalization (html stayed HTML); the
                // suggestion strip still offers HTML to pick.
                if(translateNow){renderTranslations(translated,0,target,originalSource);return;}
                if(result.isEmpty()){if(!dictionaryReady&&prefix.isEmpty()){hint("Download your languages in AMK settings");return;}if(offerSave)showSaveUnknown(target);else hint("");return;}
                renderSuggestions(result,context);
            });
        }),20);
    }
    private Map<String,String> readings=Collections.emptyMap();
    private String wordLabel(String code,String word){String reading=readings.get(originKey(code,word));return reading==null||reading.equalsIgnoreCase(word)?word:word+" / "+reading;}
    private void renderSuggestions(List<LanguageEngine.Suggestion> suggestions,String context){
        HorizontalScrollView scroll=Ui.scrollbars(new HorizontalScrollView(this));scroll.setHorizontalScrollBarEnabled(false);LinearLayout strip=new LinearLayout(this);scroll.addView(strip);
        int width=Math.max(dp(110),(root.getWidth()>0?root.getWidth():getResources().getDisplayMetrics().widthPixels)/3);
        for(LanguageEngine.Suggestion suggestion:suggestions){
            Set<String> labels=dictionary.conversation.labels(suggestion.word);String language=(labels==null?suggestion.languages:labels.stream().filter(languages::contains).collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new))).stream().map(code->PersonalVocabulary.name(personal,code)).collect(java.util.stream.Collectors.joining(" / "));Button b=button(wordLabel(suggestion.language,suggestion.word)+"\n"+language,12,false);b.setMaxLines(2);b.setEllipsize(android.text.TextUtils.TruncateAt.END);
            b.setContentDescription("Insert "+suggestion.word+", "+suggestion.language+", hold for word origin");
            b.setOnLongClickListener(v->{final int ticket=++generation;final Set<String> enabled=new LinkedHashSet<>(languages);
                final Set<String> wordLanguages=labels==null?suggestion.languages:labels.stream().filter(languages::contains).collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));final String detail=DetailLanguage.choose(suggestion.language,wordLanguages,lastTypingLanguage,getResources().getConfiguration().getLocales().get(0).getLanguage());
                worker.execute(()->{List<DictionaryStore.Meaning> values=dictionary.translate(suggestion.word,detail,enabled,null);main.post(()->{if(ticket==generation&&!setupMode)showWordDetails(values,b,suggestion.word,detail);});});return true;});
            b.setOnClickListener(v->{preferredWord=suggestion.word;preferredLanguage=suggestion.language;acceptSuggestion(suggestion.word,!suggestion.reading.isEmpty()?LanguageEngine.prefix(context):dictionary.conversation.phrasePrefix(context,suggestion.word));});strip.addView(b,new LinearLayout.LayoutParams(width,-1));
        }
        candidates.addView(scroll,new LinearLayout.LayoutParams(-1,-1));
    }
    private void renderTranslations(List<DictionaryStore.Meaning> meanings,int index,String original,String sourceHint){
        wordResultUsesGoogle=false;updateOwlControls();
        candidates.removeAllViews();DictionaryStore.Meaning meaning=meanings.isEmpty()?null:meanings.get(index);
        String source=meaning==null||meaning.source==null?sourceHint:meaning.source;
        HorizontalScrollView scroll=Ui.scrollbars(new HorizontalScrollView(this));scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout strip=new LinearLayout(this);scroll.addView(strip);
        label.setText("");label.setOnClickListener(null);
        // Owner, 4 Dec 2026 (rc49): no "Meanings · n/n" in the bar; the word's chip keeps its "· n/n" count.
        String originalLanguages=source==null?"":PersonalVocabulary.name(personal,source);
        if(meaning!=null&&!meaning.languages.isEmpty()){List<String> names=new ArrayList<>();for(String code:meaning.languages)names.add(PersonalVocabulary.name(personal,code));originalLanguages=String.join(" / ",names);}
        Button originalChip=button(wordLabel(source,original)+"\n"+originalLanguages+(meanings.size()>1?" · "+(index+1)+"/"+meanings.size():""),12,false);
        originalChip.setContentDescription("Original word "+original+", "+(source==null?"language unknown":PersonalVocabulary.name(personal,source)));
        originalChip.setHapticFeedbackEnabled(false);
        // Feature map: docs/agent-workflow/feature-maps/word-details.md (how to drive and prove this on a device).
        originalChip.setOnClickListener(v->{KeyboardHaptics.wordDetails(this);
            // Tapping the word whose panel is open closes it; a different word switches the panel.
            if(originMode&&source!=null&&originKey(source,original).equals(originWordKey)){closeOrigin();return;}
            showWordDetails(meanings,originalChip,original,source);});
        originalChip.setMaxLines(2);originalChip.setEllipsize(android.text.TextUtils.TruncateAt.END);originalChip.setOnLongClickListener(v->{KeyboardHaptics.wordDetails(this);showWordDetails(meanings,originalChip,original,source);return true;});
        strip.addView(originalChip,new LinearLayout.LayoutParams(dp(138),-1));
        if(dictionary.conversation.requiresContext(source,original)){
            TextView note=Ui.text(this,UiText.text(this,"This word needs sentence context"),12,theme.strip);note.setGravity(Gravity.CENTER);strip.addView(note,new LinearLayout.LayoutParams(dp(220),-1));candidates.addView(scroll,new LinearLayout.LayoutParams(-1,-1));return;
        }
        for(String code:LanguageEngine.CODES){
            if(!languages.contains(code)||code.equals(source))continue;
            List<String> words=meaning==null?null:meaning.words.get(code);String value=words==null||words.isEmpty()?"—":words.get(0);
            String alternatives=words==null||words.isEmpty()?"No dictionary entry":String.join(" / ",meaning.variants.get(code));
            // P6 item 8: English-pivot words are shown like direct ones, with no "via English" label.
            // The channel stays observable to developers: a local count per language pair in the debug log only.
            if(words!=null&&!words.isEmpty()&&meaning.viaEnglish.contains(code))countPivot(source,code);
            TextView chip=Ui.text(this,wordLabel(code,value)+"\n"+code.toUpperCase(Locale.ROOT),13,theme.strip);chip.setGravity(Gravity.CENTER);chip.setMaxLines(2);chip.setEllipsize(android.text.TextUtils.TruncateAt.END);chip.setPadding(dp(10),0,dp(10),0);
            chip.setContentDescription(words==null||words.isEmpty()?code+" translation unavailable":"Replace "+original+" with "+value+", "+code);
            if(words!=null&&!words.isEmpty()){
                chip.setOnClickListener(v->replaceTranslation(original,value,code,meaning.id));
                chip.setOnLongClickListener(v->{showTranslationActions(original,source,value,code,meaning,chip);return true;});
            }
            if(words==null||words.isEmpty()){
                chip.setText("…\n"+code.toUpperCase(Locale.ROOT));
                final String input=meaning!=null&&!meaning.translationInput.isEmpty()?meaning.translationInput:original;
                final String translationSource=meaning!=null&&!meaning.translationLanguage.isEmpty()?meaning.translationLanguage:source;
                if(translationSource!=null)translateMissingWord(original,input,source,translationSource,code,meaning==null?null:meaning.id,chip);
                else chip.setOnClickListener(v->translateMissingWord(original,input,source,translationSource,code,meaning==null?null:meaning.id,chip));
                chip.setOnLongClickListener(v->{reportMissing(original,source,code);return true;});
            }
            strip.addView(chip,new LinearLayout.LayoutParams(dp(150),-1));
        }
        candidates.addView(scroll,new LinearLayout.LayoutParams(-1,-1));
        if(!reopenWord.isEmpty()&&reopenWord.equalsIgnoreCase(original)){
            reopenWord="";final int ticket=generation;originalChip.post(()->{if(ticket==generation&&!setupMode&&originalChip.isAttachedToWindow())showWordDetails(meanings,originalChip,original,source);});
        }
    }
    private void translateMissingWord(String original,String input,String originalSource,String source,String target,String sense,TextView chip){
        if(source==null){chooseSource(code->translateMissingWord(original,input,originalSource==null?code:originalSource,code,target,sense,chip));return;}
        final int ticket=generation;chip.setText("…\n"+target.toUpperCase(Locale.ROOT));
        java.util.function.Consumer<String> done=answer->{
            if(ticket!=generation||!chip.isAttachedToWindow())return;
            // Owner, 3 Dec 2026: a word the translator doesn't know comes back unchanged; that echo is no translation.
            String result=MachineTranslation.usable(original,input,answer);
            if(result==null){
                chip.setText("—\n"+target.toUpperCase(Locale.ROOT));chip.setContentDescription(target+" translation unavailable");
                chip.setOnClickListener(null);chip.setOnLongClickListener(v->{reportMissing(original,originalSource,target);return true;});
                return;
            }
            wordResultUsesGoogle=true;updateOwlControls();
            chip.setText(result+"\n"+target.toUpperCase(Locale.ROOT));chip.setContentDescription(result+", "+target+", machine translation");
            chip.setOnClickListener(v->replaceTranslation(original,result,target,null));chip.setOnLongClickListener(v->{reportMissing(original,originalSource,target);return true;});
        };
        LocalTranslation.translate(this,source,target,input,done,error->{if(ticket==generation&&chip.isAttachedToWindow()){
            chip.setText("Retry\n"+target.toUpperCase(Locale.ROOT));chip.setContentDescription(error);
            // On-device translation can't write Latin or Traditional Chinese: a tap asks the opt-in cloud path where allowed.
            boolean cloud=TranslationLanguages.unavailable(source,target,false)!=null&&cloudFieldAllowed&&CloudTranslation.allowed(this)&&CloudPolicy.supportedPair(source,target);
            chip.setOnClickListener(v->{
                if(!cloud){translateMissingWord(original,input,originalSource,source,target,sense,chip);return;}
                chip.setText("…\n"+target.toUpperCase(Locale.ROOT));
                CloudTranslation.translate(this,source,target,input,done,failure->{if(ticket==generation&&chip.isAttachedToWindow()){chip.setText("Retry\n"+target.toUpperCase(Locale.ROOT));chip.setContentDescription(failure);if(CloudTranslation.isLimitMessage(failure))showLimitOnStrip(failure);}});
            });
        }});
    }
    private void chooseSource(java.util.function.Consumer<String> selected){
        if(meaningsPopup!=null)meaningsPopup.dismiss();
        LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER);row.setBackgroundColor(theme.background);
        PopupWindow popup=new PopupWindow(row,Math.max(dp(120),root.getWidth()-dp(16)),dp(56),true);meaningsPopup=popup;
        popup.setBackgroundDrawable(Ui.background(theme.background,8,this));popup.setOutsideTouchable(true);
        List<String> choices=new ArrayList<>(languages);Collections.sort(choices);
        for(String code:choices){Button option=button(code.toUpperCase(Locale.ROOT),18,false);option.setBackground(null);option.setTextColor(Ui.contrast(theme.background,theme.strip));row.addView(option,new LinearLayout.LayoutParams(0,-1,1));option.setOnClickListener(v->{popup.dismiss();selected.accept(code);});}
        popup.setOnDismissListener(()->{if(meaningsPopup==popup)meaningsPopup=null;});
        popup.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);popup.showAsDropDown(candidates,dp(4),-candidates.getHeight()); // over the suggestions, under the bar (rc49)
    }

    private boolean phraseMode;
    private void preparePhrase(){
        // Owner, rc46: with no phrase, a tap "does nothing at all" (OwlButton.tap): no message, no state change.
        OwlButton.Tap tap=OwlButton.tap(phraseMode,phraseContext!=null,suggestionsAllowed&&!setupMode);
        if(tap==OwlButton.Tap.CLOSE){phraseMode=false;refreshSuggestions();return;}
        if(tap==OwlButton.Tap.NOTHING)return;
        InputConnection ic=getCurrentInputConnection();
        if(ic==null||!matchesDraft(ic,phraseContext)){machineStatus("Whole draft unavailable in this field");return;}
        phraseMode=true;
        final PhraseContext captured=phraseContext;final Set<String> enabled=new LinkedHashSet<>(languages);final int ticket=++generation;main.removeCallbacksAndMessages(null);
        org.json.JSONObject reviewed=dictionary.conversation.reviewedPhrase(null,captured.text);
        if(reviewed!=null&&enabled.contains(reviewed.optString("source"))){
            String[] direct=OwlTargets.direct(new ArrayList<>(enabled),reviewed.optString("source"),keyboardLanguage());
            renderPhrase(captured,reviewed.optString("source"),direct==null?null:direct[1]);return;
        }
        // Source detection uses dictionary evidence. The owner can override ambiguous input.
        worker.execute(()->{
            final String detected=phraseLanguage(captured.text,enabled);main.post(()->{
                if(ticket!=generation||phraseContext!=captured)return;
                // Owner, 1 Dec 2026: with two languages on, the Owl translates straight into the other one.
                String[] direct=OwlTargets.direct(new ArrayList<>(enabled),detected,keyboardLanguage());
                if(direct!=null)renderPhrase(captured,direct[0],direct[1]);
                else if(detected==null)chooseSource(source->renderPhrase(captured,source));else renderPhrase(captured,detected);
            });
        });
    }
    /** A phrase's language, on the worker: the typing-language detector (P6 item 3; Hanzi by script), else per-word votes. */
    private String phraseLanguage(String text,Set<String> enabled){
        String code=dictionary.detectLanguage(LanguageDetector.phrase(text),enabled);Map<String,Integer> votes=new LinkedHashMap<>();
        if(code==null)for(String word:text.split("[^\\p{L}’'-]+")){String found=dictionary.languageOf(word,enabled);if(found!=null)votes.put(found,votes.getOrDefault(found,0)+1);}
        int best=0;for(Map.Entry<String,Integer> vote:votes.entrySet())if(vote.getValue()>best){best=vote.getValue();code=vote.getKey();}
        return code;
    }
    private void renderPhrase(PhraseContext captured,String source){renderPhrase(captured,source,null);}
    /**
     * The Owl's language bar (owner, 1 Dec 2026). Each language shows its name and code; the phrase's own
     * language comes first, dimmed, then the targets most used first. Up to OwlTargets.FITS targets share
     * the width; more scroll sideways at a readable size. {@code autoTarget} translates straight away.
     */
    private void renderPhrase(PhraseContext captured,String source,String autoTarget){
        if(phraseContext!=captured)return;final int ticket=++generation;
        candidates.removeAllViews();LinearLayout strip=new LinearLayout(this);
        label.setText("");label.setOnClickListener(null);
        List<String> targets=OwlTargets.order(new ArrayList<>(languages),source,OwlTargets.parse(Preferences.get(this).getString("owl-target-uses","")));
        boolean scrolls=OwlTargets.scrolls(targets.size());
        if(scrolls){HorizontalScrollView scroll=Ui.scrollbars(new HorizontalScrollView(this));scroll.setHorizontalScrollBarEnabled(false);scroll.addView(strip);candidates.addView(scroll,new LinearLayout.LayoutParams(-1,-1));}
        else candidates.addView(strip,new LinearLayout.LayoutParams(-1,-1));
        List<String> order=new ArrayList<>();if(source!=null&&languages.contains(source))order.add(source);order.addAll(targets);
        Button autoChip=null;
        for(String target:order){
            // Owner, 1 Dec 2026: abbreviations only (简/繁 for Chinese); the full name is read out by TalkBack.
            String name=UiText.text(this,LanguageEngine.name(target));
            Button chip=button(OwlTargets.label(target),16,false);chip.setMaxLines(1);chip.setAllCaps(false);
            LinearLayout.LayoutParams slot=scrolls?new LinearLayout.LayoutParams(dp(64),-1):new LinearLayout.LayoutParams(0,-1,1);slot.setMargins(dp(1),0,dp(1),0);
            chip.setBackground(null);chip.setTextColor(Ui.contrast(theme.background,theme.strip));chip.setPadding(dp(4),0,dp(4),0);
            strip.addView(chip,slot);
            if(target.equals(source)){
                chip.setAlpha(.55f);chip.setContentDescription("Source phrase: "+captured.text+". "+name);
                chip.setOnClickListener(v->{});
                continue;
            }
            if(target.equals(autoTarget))autoChip=chip;
            chip.setContentDescription("Translate whole phrase to "+name);
            chip.setOnClickListener(v->{
                Preferences.get(this).edit().putString("owl-target-uses",OwlTargets.used(Preferences.get(this).getString("owl-target-uses",""),target)).apply();
                org.json.JSONObject reviewed=dictionary.conversation.reviewedPhrase(source,captured.text);
                if(reviewed!=null){
                    List<String> terms=dictionary.conversation.terms(reviewed,target);
                    if(!terms.isEmpty()){replacePhrase(captured,terms.get(0),false,target);return;}
                }
                chip.setEnabled(false);chip.setAlpha(.5f);label.setText("On-device translation · first download needs Wi-Fi");
                LocalTranslation.translate(this,source,target,captured.text,result->{
                    if(ticket!=generation||phraseContext!=captured||!chip.isAttachedToWindow())return;
                    replacePhrase(captured,result,true,target);
                },error->{
                    if(ticket!=generation||!chip.isAttachedToWindow())return;
                    // On-device translation could not do it (Latin, Traditional Chinese): the opt-in cloud path where allowed.
                    if(cloudFieldAllowed&&CloudTranslation.allowed(this)&&CloudPolicy.supportedPair(source,target))cloudPhrase(captured,source,target,chip,ticket);
                    else{chip.setEnabled(true);chip.setAlpha(1);label.setText("");showPhraseMessage(captured,source,name+": "+UiText.text(this,error));}
                });
            });
            // Long press asks for cloud translation directly (higher quality), when the user allowed it.
            chip.setOnLongClickListener(v->{
                if(!cloudFieldAllowed||!CloudTranslation.allowed(this)||!CloudPolicy.supportedPair(source,target))return false;
                cloudPhrase(captured,source,target,chip,ticket);return true;
            });
        }
        if(autoChip!=null)autoChip.performClick();
    }
    /** A message too long for the toolbar label, in full on the strip; a tap brings the language bar back. */
    private void showPhraseMessage(PhraseContext captured,String source,String message){
        candidates.removeAllViews();
        TextView note=Ui.text(this,message,12,theme.strip);note.setMaxLines(3);note.setEllipsize(android.text.TextUtils.TruncateAt.END);
        note.setGravity(Gravity.CENTER);note.setPadding(dp(8),0,dp(8),0);note.setContentDescription(message);
        note.setOnClickListener(v->renderPhrase(captured,source));
        candidates.addView(note,new LinearLayout.LayoutParams(-1,-1));
    }
    /** The phone's language when it is one of the typing languages: the Owl's default source when detection is unsure. */
    private String keyboardLanguage(){String ui=UiText.language(this);return languages.contains(ui)?ui:null;}
    private void cloudPhrase(PhraseContext captured,String source,String target,Button chip,int ticket){
        chip.setEnabled(false);chip.setAlpha(.5f);label.setText(UiText.text(this,"Cloud translation by Google…"));
        CloudTranslation.translate(this,source,target,captured.text,result->{
            if(ticket!=generation||phraseContext!=captured||!chip.isAttachedToWindow())return;
            replacePhrase(captured,result,true,target);
        },error->{
            if(ticket!=generation||!chip.isAttachedToWindow())return;
            chip.setEnabled(true);chip.setAlpha(1);
            if(CloudTranslation.isLimitMessage(error)){showLimitOnStrip(error);return;}
            label.setText(UiText.text(this,error));
        });
    }
    /** The monthly-limit message needs more room than the toolbar label, so it replaces the target chips on the strip. */
    private void showLimitOnStrip(String message){
        candidates.removeAllViews();label.setText("");
        TextView note=Ui.text(this,message,12,theme.strip);note.setMaxLines(3);note.setEllipsize(android.text.TextUtils.TruncateAt.END);
        note.setGravity(Gravity.CENTER);note.setPadding(dp(8),0,dp(8),0);note.setContentDescription(message);
        // Tapping the note goes back to normal suggestions; the Owl is still there for on-device translation.
        note.setOnClickListener(v->{phraseMode=false;refreshSuggestions();});
        candidates.addView(note,new LinearLayout.LayoutParams(-1,-1));
    }
    private static String editorText(CharSequence value){return value==null?null:value.toString();}
    private boolean matchesDraft(InputConnection ic,PhraseContext captured){
        String before=editorText(ic.getTextBeforeCursor(PhraseContext.CONTEXT_LIMIT,0));
        String after=editorText(ic.getTextAfterCursor(PhraseContext.CONTEXT_LIMIT,0));
        String selected=editorText(ic.getSelectedText(0));
        if(!captured.matches(before,after,selected))return false;
        ExtractedTextRequest request=new ExtractedTextRequest();
        request.hintMaxChars=PhraseContext.CONTEXT_LIMIT;
        ExtractedText extracted=ic.getExtractedText(request,0);
        if(extracted==null)return cursorPosition<0||cursorPosition==captured.before.length();
        return extracted.startOffset==0&&extracted.text!=null
            &&(captured.before+captured.selection+captured.after).contentEquals(extracted.text)
            &&Math.min(extracted.selectionStart,extracted.selectionEnd)==captured.before.length()
            &&Math.max(extracted.selectionStart,extracted.selectionEnd)==captured.before.length()+captured.selection.length();
    }
    private boolean replaceWholeDraft(InputConnection ic,int length,String replacement){
        ic.beginBatchEdit();
        try{return ic.finishComposingText()&&ic.setSelection(0,length)&&ic.commitText(replacement,1);}
        finally{ic.endBatchEdit();}
    }
    private void replacePhrase(PhraseContext captured,String translated,boolean google,String target){
        InputConnection ic=getCurrentInputConnection();if(ic==null||phraseContext!=captured||translated==null||translated.trim().isEmpty())return;
        if(captured.partial){
            if(!captured.matches(editorText(ic.getTextBeforeCursor(PhraseContext.CONTEXT_LIMIT,0)),editorText(ic.getTextAfterCursor(PhraseContext.CONTEXT_LIMIT,0)),editorText(ic.getSelectedText(0)))){refreshSuggestions();return;}
            String inserted=captured.sentenceReplacement(translated);boolean done=false;
            ic.beginBatchEdit();
            try{if(ic.finishComposingText()&&ic.deleteSurroundingText(captured.headLength,captured.tailLength))done=ic.commitText(inserted,1);}
            finally{ic.endBatchEdit();}
            if(done){
                phraseUndo=captured.sentenceUndo(inserted,editorText(ic.getTextBeforeCursor(PhraseContext.CONTEXT_LIMIT,0)),editorText(ic.getTextAfterCursor(PhraseContext.CONTEXT_LIMIT,0)));
                if(phraseUndo!=null)history.push(new UndoHistory.PhraseStep(phraseUndo));
                phraseUndoUsesGoogle=google&&phraseUndo!=null;
            }
            phraseSpoken=translated;phraseSpokenLanguage=target;Preferences.recordSuccess(this);
            clearEditing();completion.clear();manualShift=null;updateShift(true);refreshSuggestions();return;
        }
        if(!matchesDraft(ic,captured)){refreshSuggestions();return;}
        if(replaceWholeDraft(ic,captured.length(),captured.replacement(translated))){
            phraseUndo=captured.undoFor(translated,null); // each translation is its own step: undo restores the text just before it
            if(phraseUndo!=null)history.push(new UndoHistory.PhraseStep(phraseUndo));
            phraseUndoUsesGoogle=google&&phraseUndo!=null;Preferences.recordSuccess(this);
            phraseSpoken=translated;phraseSpokenLanguage=target;
        }
        clearEditing();completion.clear();manualShift=null;updateShift(true);refreshSuggestions();
    }
    private void undoPhrase(PhraseContext.Undo restore){
        InputConnection ic=getCurrentInputConnection();
        if(restore==null||ic==null)return;
        clearPhraseUndo();
        String before=editorText(ic.getTextBeforeCursor(PhraseContext.CONTEXT_LIMIT,0));
        String after=editorText(ic.getTextAfterCursor(PhraseContext.CONTEXT_LIMIT,0));
        if(!restore.matches(before,after,editorText(ic.getSelectedText(0)))){history.clear();refreshSuggestions();return;}
        boolean restored;
        if(restore.partial){
            ic.beginBatchEdit();
            try{restored=ic.finishComposingText()&&ic.deleteSurroundingText(restore.translatedLength,0)&&ic.commitText(restore.original,1);}
            finally{ic.endBatchEdit();}
        }else restored=replaceWholeDraft(ic,restore.translatedLength,restore.original);
        clearEditing();restoredPhrase=restored;completion.clear();manualShift=null;updateShift(true);refreshSuggestions();
    }
    private void rememberWordUndo(String context,String following,String inserted,String replaced){rememberWordUndo(context,following,inserted,replaced,false);}
    /** A pick, replacement or conversion becomes the newest undo step (it doesn't expire: UndoHistory). */
    private void rememberWordUndo(String context,String following,String inserted,String replaced,boolean composing){
        EditMemory step=new EditMemory();step.remember(context,following,inserted,replaced,System.currentTimeMillis());
        Preferences.recordSuccess(this);
        history.push(new UndoHistory.WordStep(step,composing));
        updateWordArrow();
    }
    /** Typing, deleting, or another field: the keyboard's own changes can no longer be undone (UndoHistory). */
    private void clearWordUndo(){chineseUndo=false;wordUndo.clear();history.clear();updateWordArrow();}
    /** Puts the typed word back, only if the text around the cursor is still exactly what the pick left. */
    private void undoWord(EditMemory step,boolean composing){
        KeyboardHaptics.press(this);
        InputConnection ic=getCurrentInputConnection();if(ic==null){clearWordUndo();return;}
        CharSequence before=ic.getTextBeforeCursor(128,0),after=ic.getTextAfterCursor(64,0);
        if(before==null||after==null||!step.matches(before.toString(),after.toString())){clearWordUndo();refreshSuggestions();return;}
        ic.beginBatchEdit();
        // A Chinese or Japanese pick comes back as composing pinyin, zhuyin or kana, with its candidates on the strip.
        boolean chinese=composing&&chineseAlphabet();String restore=step.restore();
        try{if(ic.deleteSurroundingText(step.deleteCount(),0)){if(chinese){chineseBuffer=restore;ic.setComposingText(restore,1);}else ic.commitText(restore,1);}}finally{ic.endBatchEdit();}
        chineseUndo=false;clearEditing();completion.clear();manualShift=null;updateShift(true);refreshSuggestions();
    }
    private void clearPhraseUndo(){phraseUndo=null;phraseUndoUsesGoogle=false;phraseSpoken="";phraseSpokenLanguage=null;updateOwlControls();}
    private ImageButton speakerButton(Runnable action){
        ImageButton b=new ImageButton(this);
        b.setImageResource(getResources().getIdentifier("amk_speaker","drawable",getPackageName()));
        b.setImageTintList(android.content.res.ColorStateList.valueOf(theme.icon()));b.setBackgroundColor(Color.TRANSPARENT);
        b.setOnClickListener(v->{KeyboardHaptics.press(this);action.run();});
        return b;
    }
    /** Reads text aloud with the system voice for its language; says so on the strip when no voice is installed. */
    private void speak(String value,String code){
        String text=SpeechPolicy.text(value);if(text.isEmpty())return;
        if(speech==null){
            pendingSpeech=text;pendingSpeechLanguage=code;
            speech=new android.speech.tts.TextToSpeech(getApplicationContext(),status->main.post(()->{
                speechReady=status==android.speech.tts.TextToSpeech.SUCCESS;
                if(!speechReady){machineStatus(UiText.text(this,"Read aloud is unavailable on this phone"));return;}
                if(pendingSpeech!=null){String t=pendingSpeech,l=pendingSpeechLanguage;pendingSpeech=null;speak(t,l);}
            }));
            return;
        }
        if(!speechReady){pendingSpeech=text;pendingSpeechLanguage=code;return;}
        int result;
        try{result=speech.setLanguage(SpeechPolicy.locale(code));}catch(RuntimeException e){result=android.speech.tts.TextToSpeech.LANG_NOT_SUPPORTED;}
        if(!SpeechPolicy.voiceAvailable(result)){machineStatus(UiText.text(this,"No voice installed for this language"));return;}
        speech.speak(text,android.speech.tts.TextToSpeech.QUEUE_FLUSH,null,"amk-read-aloud");
    }
    private void updateOwlControls(){
        if(phraseUndoButton==null||googleBadge==null)return;
        boolean visible=!setupMode&&!originMode&&!emojiMode;
        if(settings!=null)settings.setContentDescription(UiText.text(this,setupMode?"Back to keyboard":"Keyboard language settings"));
        phraseUndoButton.setVisibility(View.GONE); // the arrow beside the eye undoes translations too (WordArrow)
        if(phraseSpeakButton!=null){
            boolean translation=phraseUndo!=null&&!phraseSpoken.isEmpty();
            phraseSpeakButton.setVisibility(visible&&SpeechPolicy.showSpeaker(translation,fieldText)?View.VISIBLE:View.GONE);
            phraseSpeakButton.setContentDescription(UiText.text(this,translation?"Read the translation aloud":"Read the text aloud"));
        }
        updateWordArrow();
        // Owner, 4 Dec 2026 (rc49): "should only appear when we use their services, not all the time".
        showAttribution(AttributionLayout.shown(visible,wordResultUsesGoogle,phraseUndoUsesGoogle));
    }
    /** Owner, rc49: the badge at the top centre of the symbol bar, only while a Google result is shown. */
    private void showAttribution(boolean shown){
        if(googleBadge==null)return;
        googleBadge.setVisibility(shown&&googleBadge.getDrawable()!=null?View.VISIBLE:View.GONE);
        if(candidates!=null)candidates.setContentDescription(null);
    }
    /** What the speaker reads: the Owl's translation while it can be restored, otherwise all the text in the field. */
    private String typedWord="",typedLanguage=null,fieldText="";
    private void speakTypedOrTranslation(){
        if(phraseUndo!=null&&!phraseSpoken.isEmpty()){speak(phraseSpoken,phraseSpokenLanguage);return;}
        InputConnection ic=getCurrentInputConnection();if(ic==null||!suggestionsAllowed)return;
        final String text=SpeechPolicy.text(SpeechPolicy.field(editorText(ic.getTextBeforeCursor(SpeechPolicy.MAX_LENGTH,0)),editorText(ic.getSelectedText(0)),editorText(ic.getTextAfterCursor(SpeechPolicy.MAX_LENGTH,0))));
        if(text.isEmpty())return;
        final Set<String> enabled=new LinkedHashSet<>(languages);
        final String fallback=typedLanguage!=null?typedLanguage:keyboardLanguage()!=null?keyboardLanguage():enabled.isEmpty()?null:enabled.iterator().next();
        // Owner, 1 Dec 2026: "The speaker icon should say all the text writen in the text box", in its detected language.
        worker.execute(()->{String code=phraseLanguage(text,enabled);final String language=code!=null?code:fallback;main.post(()->speak(text,language));});
    }
    /** The word being typed (letters before the cursor, none after), for the erase arrow. */
    private String composingWord="";
    /**
     * Owner, 15 Dec 2026: "the arrow back should just be a ctrl+z sometimes it just erases everything". The arrow shows
     * while the keyboard has a step to undo, or while the field has text the app can undo; it never erases words itself
     * (the rc45 word-by-word erasing is gone).
     */
    private void updateWordArrow(){
        if(wordUndoButton==null)return;
        UndoHistory.Step top=history.peek();
        boolean appUndo=top==null&&appUndoable();
        boolean visible=!setupMode&&!originMode&&!emojiMode&&(top!=null||appUndo);
        wordUndoButton.setVisibility(visible?View.VISIBLE:View.GONE);
        wordUndoButton.setContentDescription(UiText.text(this,top instanceof UndoHistory.PhraseStep?"Restore original phrase":appUndo?"Undo":"Restore original word"));
    }
    private boolean appUndoable(){
        InputConnection ic=getCurrentInputConnection();if(ic==null||!suggestionsAllowed||!chineseBuffer.isEmpty())return false;
        CharSequence before=ic.getTextBeforeCursor(1,0),after=ic.getTextAfterCursor(1,0);
        return before!=null&&before.length()>0||after!=null&&after.length()>0;
    }
    /**
     * Owner, rc44: like Ctrl+Z, each tap undoes the newest step; the one before it becomes the next.
     * Owner, 15 Dec 2026: with no keyboard step left, the tap is a real Ctrl+Z for the app (its own undo of typing),
     * never an erase.
     */
    private void undoLatest(){
        UndoHistory.Step step=history.pop();
        if(step instanceof UndoHistory.PhraseStep)undoPhrase(((UndoHistory.PhraseStep)step).undo);
        else if(step instanceof UndoHistory.WordStep){UndoHistory.WordStep w=(UndoHistory.WordStep)step;undoWord(w.memory,w.composing);}
        else appUndo();
        updateWordArrow();
    }
    private void appUndo(){
        InputConnection ic=getCurrentInputConnection();if(ic==null)return;
        KeyboardHaptics.press(this);
        long now=android.os.SystemClock.uptimeMillis();int meta=KeyEvent.META_CTRL_ON|KeyEvent.META_CTRL_LEFT_ON;
        ic.finishComposingText();
        ic.sendKeyEvent(new KeyEvent(now,now,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_Z,0,meta));
        ic.sendKeyEvent(new KeyEvent(now,now,KeyEvent.ACTION_UP,KeyEvent.KEYCODE_Z,0,meta));
        clearPhraseUndo();clearEditing();completion.clear();manualShift=null;updateShift(true);refreshSuggestions();
    }
    private void machineStatus(String text){
        label.setCompoundDrawables(null,null,null,null);label.setText(text);label.setContentDescription(text);
    }
    private void reportMissing(String word,String source,String target){
        Intent intent=new Intent(this,FeedbackActivity.class);intent.putExtra("word",word);intent.putExtra("source",source);intent.putExtra("target",target);intent.putExtra("kind","missing_translation");intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);startActivity(intent);requestHideSelf(0);
    }
    private void closeOrigin(){
        if(meaningsPopup!=null){PopupWindow old=meaningsPopup;meaningsPopup=null;old.dismiss();}
        if(meaningsPanel!=null){if(root!=null)root.removeView(meaningsPanel);meaningsPanel=null;}meaningLion=null;meaningSwitch=null;switchMeanings=null;
        if(!originMode)return;originMode=false;originWordKey="";if(originPanel!=null){root.removeView(originPanel);originPanel=null;}originStar=null;pyramidControl=null;keys.setVisibility(View.VISIBLE);candidates.setVisibility(View.VISIBLE);updateOwlControls();
    }
    private boolean inside(View view,float x,float y){return inside(view,x,y,0);}
    /** A clickable view (a meaning, a button) under this screen point inside the given panel. */
    private boolean clickableAt(View view,float x,float y){
        if(view==null||view.getVisibility()!=View.VISIBLE||!inside(view,x,y))return false;
        if(view.isClickable()&&view!=meaningsPanel)return true;
        if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++)if(clickableAt(group.getChildAt(i),x,y))return true;}
        return false;
    }
    private boolean inside(View view,float x,float y,int margin){
        if(view==null)return false;int[] p=new int[2];view.getLocationOnScreen(p);
        // Location is the transformed local origin: a mirrored lion starts at its right edge.
        float right=p[0]+view.getWidth()*view.getScaleX(),bottom=p[1]+view.getHeight()*view.getScaleY();
        return x>=Math.min(p[0],right)-margin&&x<=Math.max(p[0],right)+margin&&y>=Math.min(p[1],bottom)-margin&&y<=Math.max(p[1],bottom)+margin;
    }
    private TextView detailText(String value,String language,View anchor){
        TextView note=Ui.text(this,value,15,theme.symbol);note.setContentDescription(value);
        note.setMinHeight(dp(48));note.setGravity(Gravity.CENTER_VERTICAL);note.setPadding(dp(6),dp(8),dp(6),dp(8));note.setLineSpacing(dp(4),1);
        note.setOnTouchListener(new View.OnTouchListener(){
            float x,y;boolean pending;String pressedWord="",pressedText="";
            final Runnable choose=()->{
                if(!pending||!note.isAttachedToWindow())return;pending=false;
                if(!pressedText.contentEquals(note.getText()))return;
                String word=pressedWord;
                KeyboardHaptics.wordDetails(AdaptiveIme.this);final int ticket=++generation;
                Set<String> enabled=new LinkedHashSet<>(languages);
                // Prefer the displayed dictionary-note language when the token is attested there.
                worker.execute(()->{Set<String> search=new LinkedHashSet<>(enabled);search.add(language);String detected=dictionary.languageOf(word,search);if(!dictionary.translate(word,language,Collections.singleton(language),null).isEmpty())detected=language;final String source=detected==null?language:detected;
                    List<DictionaryStore.Meaning> meanings=dictionary.translate(word,source,enabled,null);
                    main.post(()->{if(ticket==generation&&!setupMode&&note.isAttachedToWindow())showWordDetails(meanings,anchor,word,source);});});
            };
            private void cancelHold(){pending=false;note.removeCallbacks(choose);}
            public boolean onTouch(View v,MotionEvent e){
                switch(e.getActionMasked()){
                    case MotionEvent.ACTION_DOWN:x=e.getX();y=e.getY();
                        pressedText=note.getText().toString();pressedWord=detailWordAt(note,pressedText,x,y);
                        pending=!pressedWord.isEmpty();
                        detailGesture=pending;
                        if(!pending)return false;
                        note.postDelayed(choose,ViewConfiguration.getLongPressTimeout());break;
                    case MotionEvent.ACTION_MOVE:if(Math.hypot(e.getX()-x,e.getY()-y)>ViewConfiguration.get(AdaptiveIme.this).getScaledTouchSlop())cancelHold();break;
                    case MotionEvent.ACTION_UP:
                        boolean selectMeaning=pending&&note.hasOnClickListeners();cancelHold();
                        if(selectMeaning)note.performClick();
                        break;
                    case MotionEvent.ACTION_POINTER_DOWN:case MotionEvent.ACTION_CANCEL:cancelHold();break;
                }return true;
            }
        });return note;
    }
    private String detailWordAt(TextView note,String text,float x,float y){
        android.text.Layout layout=note.getLayout();if(layout==null)return "";
        float lineY=y-note.getTotalPaddingTop(),lineX=x-note.getTotalPaddingLeft();
        int line=layout.getLineForVertical((int)lineY),slop=dp(8);
        if(lineY < -slop || lineY > layout.getHeight()+slop ||
                lineX < layout.getLineLeft(line)-slop || lineX > layout.getLineRight(line)+slop)return "";
        String word=DetailText.wordAt(text,note.getOffsetForPosition(x,y));
        if(!word.isEmpty())return word;
        word=DetailText.wordAt(text,note.getOffsetForPosition(x-slop,y));
        return word.isEmpty()?DetailText.wordAt(text,note.getOffsetForPosition(x+slop,y)):word;
    }
    private void showWordDetails(List<DictionaryStore.Meaning> meanings,View anchor,String word,String source){
        if(source==null){chooseSource(code->showWordDetails(meanings,anchor,word,code));return;}
        showEtymology(word,source,anchor,()->showMeanings(meanings,anchor,word,source));
    }
    private void showEtymology(String word,String code,View anchor,Runnable alternatives){
        String cacheKey=originKey(code,word);
        if(!origins.containsKey(cacheKey)){
            if(setupMode)return;final String detailLabel=label.getText().toString();final int ticket=++generation;label.setText("Loading word details…");
            worker.execute(()->{
                List<DictionaryStore.Etymology> loaded=dictionary.etymologies(code,word);
                // v7 name origins, kept in their own cache so they never mix with the word's origins.
                List<DictionaryStore.Etymology> loadedNames=OriginEditions.showNames(word,!loaded.isEmpty())?dictionary.nameOrigins(code,word):Collections.emptyList();
                main.post(()->{if(ticket!=generation||setupMode)return;Map<String,List<DictionaryStore.Etymology>> cache=new HashMap<>(origins);cache.put(cacheKey,loaded);origins=cache;
                    Map<String,List<DictionaryStore.Etymology>> nameCache=new HashMap<>(nameOrigins);nameCache.put(cacheKey,loadedNames);nameOrigins=nameCache;
                    label.setText(detailLabel);showEtymology(word,code,anchor,alternatives);});
            });return;
        }
        closeOrigin();generation++;main.removeCallbacksAndMessages(null);hideKeyPreview();stopDelete();hideAccents();
        List<DictionaryStore.Etymology> found=origins.get(originKey(code,word));OnlineWordNotes.Notes onlineOrigin=onlineNotes.get(onlineKey(code,word));final List<DictionaryStore.Etymology> entries=(found==null||found.isEmpty())&&onlineOrigin!=null?onlineOrigin.origins:found==null?Collections.emptyList():found;
        int height=keys.getHeight();if(height<=0)height=dp(4*(keyHeight+6));
        keys.setVisibility(View.GONE);originMode=true;originWordKey=cacheKey;updateOwlControls();
        originPanel=Ui.scrollbars(new ScrollView(this));originPanel.setContentDescription("Word etymology");originPanel.setFillViewport(true);originPanel.setBackgroundColor(theme.background);originPanel.setVerticalScrollBarEnabled(false);
        LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(dp(16),dp(8),dp(16),dp(12));originPanel.addView(body);root.addView(originPanel,new LinearLayout.LayoutParams(-1,height));
        TextView tooltip=Ui.text(this,"Etymology",11,theme.symbol);tooltip.setGravity(Gravity.CENTER);tooltip.setVisibility(View.INVISIBLE);body.addView(tooltip,new LinearLayout.LayoutParams(-1,dp(18)));
        LinearLayout heading=new LinearLayout(this);heading.setGravity(Gravity.CENTER_VERTICAL);body.addView(heading);
        // Every online origin names its source, but quietly (owner, 28 Nov 2026): a small ⓘ in the heading shows it on tap.
        boolean onlineSource=onlineOrigin!=null&&entries==onlineOrigin.origins&&!entries.isEmpty();
        Button pyramid=button("△",24,false);((KeyButton)pyramid).setIconSize(22);pyramid.setTextColor(theme.icon());pyramid.setBackgroundColor(Color.TRANSPARENT);pyramid.setContentDescription(UiText.text(this,"Etymology"));pyramidControl=pyramid;heading.addView(pyramid,new LinearLayout.LayoutParams(dp(48),dp(48)));
        pyramid.setOnTouchListener((v,event)->{if(event.getActionMasked()==MotionEvent.ACTION_DOWN)tooltip.setVisibility(View.VISIBLE);else if(event.getActionMasked()==MotionEvent.ACTION_UP||event.getActionMasked()==MotionEvent.ACTION_CANCEL)tooltip.setVisibility(View.INVISIBLE);return true;});
        TextView title=Ui.text(this,"",20,theme.strip);title.setText(word);title.setContentDescription("Word origin: "+word);Ui.bold(title);heading.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        final Button star=button(SavedWords.contains(this,code,word)?"★":"☆",24,false);originStar=star;star.setBackgroundColor(Color.TRANSPARENT);
        star.setContentDescription(UiText.text(this,SavedWords.contains(this,code,word)?"Remove favorite":"Favorite words"));
        star.setOnClickListener(v->{SavedWords.toggle(this,code,word);boolean saved=SavedWords.contains(this,code,word);((KeyButton)star).setSymbol(saved?"★":"☆");star.setContentDescription(UiText.text(this,saved?"Remove favorite":"Favorite words"));});heading.addView(star,new LinearLayout.LayoutParams(dp(48),dp(48)));
        List<DictionaryStore.Etymology> names=nameOrigins.getOrDefault(cacheKey,Collections.emptyList());
        // Owner, 8 Dec 2026: no ⓘ and no source line in the word panels; the CC BY-SA credit for Kaikki.org and every
        // Wiktionary edition stays in "Dictionary sources and licenses".
        // Owner, 1 Dec 2026: paragraphs naming a never_target slur are dropped from every origin before display.
        // Pixel, 15 Dec 2026 (phone in Spanish): "casa" showed its Spanish-written origin under "Original dictionary note
        // (English)", and the English-edition paragraph after it was never translated, because one native paragraph
        // marked the whole text as native. Each edition is now its own paragraph group (OriginGroups): English ones are
        // labelled and translated, native ones are shown as written, or translated from their own language.
        boolean wholeNative=onlineOrigin!=null&&entries==onlineOrigin.origins&&onlineOrigin.originSource!=null;
        Map<String,String> groups=OriginGroups.byLanguage(entries,e->wholeNative?OriginGroups.AS_WRITTEN:e.edition,e->SensitiveTerms.clean(DetailText.etymology(e.text,"Etymology",code,e.word)));
        String source=groups.getOrDefault(OriginGroups.ENGLISH,"");groups.remove(OriginGroups.ENGLISH);
        String noteWord=UiText.originNote(this,code,word)==null&&!entries.isEmpty()?entries.get(0).sourceWord:word;
        String ui=UiText.language(this);
        for(Map.Entry<String,String> group:groups.entrySet()){
            String language=group.getKey(),text=group.getValue();
            TextView written=detailText(DetailText.etymology(text,UiText.text(this,"Etymology")),OriginGroups.AS_WRITTEN.equals(language)?code:language,anchor);body.addView(written);
            if(OriginGroups.translateFrom(language,ui))DictionaryText.translateMeaningFrom(this,language,DetailText.etymology(text),written,()->originMode&&written.isAttachedToWindow());
        }
        String origin=source.isEmpty()&&!groups.isEmpty()?"":SensitiveTerms.clean(UiText.origin(this,code,noteWord,source));
        String ordered=DetailText.etymology(origin,UiText.text(this,"Etymology"));
        // Last resort: open the word's Wiktionary page in the browser, only when the user taps it (and never from private fields).
        String search=ordered.isEmpty()&&groups.isEmpty()&&cloudFieldAllowed?WordSources.wiktionaryUrl(code,word):null;
        if(search!=null){
            Button open=button(UiText.text(this,"Search on Wiktionary"),15,false);open.setContentDescription(UiText.text(this,"Search on Wiktionary")+": "+word);
            open.setOnClickListener(v->{try{Intent i=new Intent(Intent.ACTION_VIEW,android.net.Uri.parse(search));i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);startActivity(i);requestHideSelf(0);}catch(android.content.ActivityNotFoundException ignored){}});
            body.addView(open,new LinearLayout.LayoutParams(-1,dp(48)));
        }
        if(!ordered.isEmpty()||groups.isEmpty()){
            TextView note=detailText(ordered.isEmpty()?UiText.text(this,"No etymology available"):ordered,ui,anchor);if(search==null)body.addView(note);
            if(!source.isEmpty()&&UiText.originNote(this,code,noteWord)==null)DictionaryText.translate(this,DetailText.etymology(source),note,()->originMode&&note.isAttachedToWindow());
        }
        // v7 name origins ("Rosa", "Madrid"): their own section under a kind heading, never mixed into the word's origins.
        for(DictionaryStore.Etymology name:names){
            TextView kind=Ui.text(this,UiText.text(this,OriginEditions.kindLabel(name.kind))+" · "+name.word,13,theme.symbol);Ui.bold(kind);kind.setPadding(0,dp(10),0,dp(2));body.addView(kind);
            String text=SensitiveTerms.clean(name.text);if(text.isEmpty())continue;
            TextView nameNote=detailText(text,OriginEditions.english(name.edition)?"en":name.edition,anchor);body.addView(nameNote);
            if(OriginEditions.english(name.edition))DictionaryText.translate(this,text,nameNote,()->originMode&&nameNote.isAttachedToWindow());
        }
        if(alternatives!=null)alternatives.run();
    }
    private void showAboveWord(PopupWindow popup,View anchor){
        int[] position=new int[2];anchor.getLocationOnScreen(position);
        android.graphics.Rect visible=new android.graphics.Rect();anchor.getWindowVisibleDisplayFrame(visible);
        int width=Math.min(dp(280),Math.max(1,visible.width()-dp(16)));
        int available=Math.max(1,position[1]-visible.top-dp(8));
        View content=popup.getContentView();content.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(available,View.MeasureSpec.AT_MOST));
        int height=Math.min(available,popup.getHeight()>0?popup.getHeight():content.getMeasuredHeight());
        popup.setWidth(width);popup.setHeight(Math.max(1,height));popup.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);popup.setElevation(dp(6));
        int x=Math.max(visible.left+dp(8),Math.min(position[0]+anchor.getWidth()/2-width/2,visible.right-width-dp(8)));
        popup.showAtLocation(anchor,Gravity.TOP|Gravity.LEFT,x,position[1]-height-dp(8));
    }
    private void showMeanings(List<DictionaryStore.Meaning> meanings,View anchor,String original,String sourceHint){
        OnlineWordNotes.Notes cached=onlineNotes.get(onlineKey(sourceHint,original));
        List<DictionaryStore.Meaning> available=missingDefinitions(meanings)&&cached!=null?cached.meanings:meanings;
        renderMeanings(available,anchor,original,sourceHint,false);
        String key=onlineKey(sourceHint,original);
        // D1: Kaikki notes (on for everyone) never from password, incognito, URL or email fields; only the opened word.
        if(!cloudFieldAllowed||cached!=null||onlinePending.contains(key)||OnlineWordNotes.url(sourceHint,original)==null)return;
        Set<String> synonyms=new LinkedHashSet<>();collectSynonyms(meanings,original,sourceHint,synonyms);
        List<DictionaryStore.Etymology> localOrigins=origins.get(originKey(sourceHint,original));
        if(!missingDefinitions(meanings)&&!synonyms.isEmpty()&&localOrigins!=null&&!localOrigins.isEmpty())return;
        onlinePending.add(key);
        onlineWorker.execute(()->{OnlineWordNotes.Notes loaded=onlineDictionary.lookup(getApplicationContext(),sourceHint,original);main.post(()->{
            onlinePending.remove(key);if(loaded.empty())return;onlineNotes.put(key,loaded);
            if(setupMode||meaningsPanel==null||!meaningsPanel.isAttachedToWindow()||!key.equals(meaningWordKey))return;
            boolean synonymsShown=Boolean.TRUE.equals(meaningsPanel.getTag());
            List<DictionaryStore.Meaning> updated=missingDefinitions(meanings)&&!loaded.meanings.isEmpty()?loaded.meanings:meanings;
            if(originMode&&(localOrigins==null||localOrigins.isEmpty())&&!loaded.origins.isEmpty()){
                // Online origins remain in the exact-case cache, preserving OP/op distinctions.
                showWordDetails(updated,anchor,original,sourceHint);
                if(synonymsShown)renderMeanings(updated,anchor,original,sourceHint,true);
            }else if(synonymsShown||missingDefinitions(meanings))renderMeanings(updated,anchor,original,sourceHint,synonymsShown);
        });});
    }
    /** The language a definition is written in, among candidates, from the installed packs (MeaningText.relabel). */
    private MeaningText.Detector labelDetector(){return (text,candidates)->dictionary.detectLanguage(text,new LinkedHashSet<>(candidates));}
    /** Nothing in these meanings would show as a definition (offline senses labelled "Translations" don't count). */
    private boolean missingDefinitions(List<DictionaryStore.Meaning> meanings){
        List<MeaningText.Item> items=new ArrayList<>();Set<String> words=new LinkedHashSet<>();
        for(DictionaryStore.Meaning m:meanings){
            org.json.JSONObject core=dictionary.conversation.sense(m.id);Map<String,String> labels=new LinkedHashMap<>();
            if(core!=null)labels.put("en",core.optString("title"));else if(m.direct)labels.putAll(MeaningText.relabel(m.labels,m.source,labelDetector()));else labels.put("en",m.english);
            items.add(new MeaningText.Item(labels));for(List<String> values:m.words.values())words.addAll(values);if(m.sourceWord!=null)words.add(m.sourceWord);
        }
        return MeaningText.choose(items,UiText.language(this),"en",words).empty();
    }
    private void collectSynonyms(List<DictionaryStore.Meaning> meanings,String original,String source,Set<String> result){
        for(DictionaryStore.Meaning meaning:meanings){List<String> words=meaning.words.get(source);if(words!=null)for(String word:words)if(!LanguageEngine.fold(word).equals(LanguageEngine.fold(original)))result.add(word);}
    }
    private void renderMeanings(List<DictionaryStore.Meaning> meanings,View anchor,String original,String sourceHint,boolean synonyms){
        switchMeanings=()->{if(meaningsPanel!=null)renderMeanings(meanings,anchor,original,sourceHint,!Boolean.TRUE.equals(meaningsPanel.getTag()));};
        if(meaningsPanel!=null)root.removeView(meaningsPanel);
        meaningsPanel=Ui.scrollbars(new ScrollView(this));meaningsPanel.setFillViewport(true);meaningsPanel.setBackgroundColor(theme.background);meaningsPanel.setVerticalScrollBarEnabled(false);meaningsPanel.setTag(synonyms);
        meaningWordKey=onlineKey(sourceHint,original);meaningsPanel.setContentDescription("Word definitions");
        LinearLayout list=new LinearLayout(this);list.setOrientation(LinearLayout.VERTICAL);list.setPadding(dp(16),dp(8),dp(16),dp(12));meaningsPanel.addView(list);
        if(!originMode)list.setOnClickListener(v->closeOrigin());
        TextView tooltip=Ui.text(this,UiText.text(this,synonyms?"Synonyms":"Meanings"),11,theme.symbol);tooltip.setGravity(Gravity.CENTER);tooltip.setVisibility(View.INVISIBLE);list.addView(tooltip,new LinearLayout.LayoutParams(-1,dp(18)));
        LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);list.addView(header);
        Button lion=button(synonyms?"𓇌":"𓃭",24,false);meaningLion=lion;lion.setTextColor(theme.icon());lion.setContentDescription(UiText.text(this,synonyms?"Synonyms":"Meanings"));header.addView(lion,new LinearLayout.LayoutParams(dp(44),dp(40)));
        lion.setOnTouchListener((v,event)->{if(event.getActionMasked()==MotionEvent.ACTION_DOWN)tooltip.setVisibility(View.VISIBLE);else if(event.getActionMasked()==MotionEvent.ACTION_UP||event.getActionMasked()==MotionEvent.ACTION_CANCEL)tooltip.setVisibility(View.INVISIBLE);return false;});
        lion.setOnClickListener(v->{if(switchMeanings!=null)switchMeanings.run();});
        TextView heading=Ui.text(this,original,20,theme.strip);Ui.bold(heading);heading.setOnClickListener(v->{});header.addView(heading,new LinearLayout.LayoutParams(0,-2,1));
        // Read the word aloud in its own language (owner, 28 Nov 2026), in the hieroglyphs' colour.
        // Owner, 1 Dec 2026: no speaker in the meanings panel; the one beside the Owl reads the word.
        Button toggle=button(synonyms?"𓃭":"𓇌",24,false);meaningSwitch=toggle;toggle.setTextColor(theme.icon());if(synonyms)toggle.setScaleX(-1);toggle.setContentDescription(UiText.text(this,synonyms?"Show meanings":"Show synonyms"));header.addView(toggle,new LinearLayout.LayoutParams(dp(44),dp(40)));
        toggle.setOnClickListener(v->{if(switchMeanings!=null)switchMeanings.run();});
        OnlineWordNotes.Notes online=onlineNotes.get(onlineKey(sourceHint,original));
        Set<String> displayed=new HashSet<>();
        if(synonyms){
            Set<String> values=new LinkedHashSet<>();
            collectSynonyms(meanings,original,sourceHint,values);
            if(online!=null)values.addAll(online.synonyms);
            TextView note=detailText(String.join(" · ",values),sourceHint,anchor);
            note.setClickable(!values.isEmpty());
            list.addView(note);
            appendPackDetails("synonyms",sourceHint,original,list,extra->{
                values.addAll(extra);
                note.setText(String.join(" · ",values));
                note.setContentDescription(note.getText());
                note.setClickable(!values.isEmpty());
            });
        }else{
            // P6 item 9: definitions in the phone's language, else English, else the word's own; never translations.
            String device=UiText.language(this);
            List<MeaningText.Item> items=new ArrayList<>();Set<String> words=new LinkedHashSet<>();words.add(original);
            for(DictionaryStore.Meaning m:meanings){
                org.json.JSONObject core=dictionary.conversation.sense(m.id);
                Map<String,String> labels=new LinkedHashMap<>();
                if(core!=null){String example=core.optString("example");labels.put("en",core.optString("title")+(example.isEmpty()?"":"\n"+example));}
                else if(m.direct)labels.putAll(MeaningText.relabel(m.labels,m.source,labelDetector()));
                else labels.put("en",m.english);
                items.add(new MeaningText.Item(labels));for(List<String> values:m.words.values())words.addAll(values);
            }
            MeaningText.Shown shown=MeaningText.choose(items,device,sourceHint,words);
            TextView empty=shown.empty()?Ui.text(this,"No dictionary definition available",15,theme.symbol):null;
            if(empty!=null)list.addView(empty);
            TextView languageNote=null;
            if(!shown.empty()&&!shown.language.equals(device)){
                // Say which language the definitions are in when it is not the phone's.
                String name=java.util.Locale.forLanguageTag(shown.language).getDisplayLanguage(getResources().getConfiguration().getLocales().get(0));
                languageNote=Ui.text(this,UiText.text(this,"Definitions in")+" "+name,11,theme.symbol);
                list.addView(languageNote);
            }
            final TextView shownLanguage=languageNote;
            for(int k=0;k<shown.texts.size();k++){
                DictionaryStore.Meaning m=meanings.get(shown.items.get(k));String text=shown.texts.get(k);
                if(!displayed.add(DetailText.identity(text)))continue;
                TextView note=detailText(text,shown.language,anchor);list.addView(note,new LinearLayout.LayoutParams(-1,-2));
                if(!originMode){note.setContentDescription("Select meaning: "+text);note.setOnClickListener(v->{rememberSense(m.id);closeOrigin();renderTranslations(meanings,meanings.indexOf(m),original,sourceHint);});}
                // Definitions not in the phone's language are translated on the device from the language they are written
                // in (owner, 13 Dec 2026: French and German definitions were translated as if English).
                if(!shown.language.equals(device)){
                    DictionaryText.translateMeaningFrom(this,shown.language,text,note,()->note.isAttachedToWindow());
                    // Owner, 11 Dec 2026 (Pixel): "Definiciones en inglés" stayed above a definition already translated
                    // into the phone's language. Once a definition is translated, the note no longer applies.
                    if(shownLanguage!=null){
                        Runnable translated=()->{if(!note.getText().toString().contains(text))shownLanguage.setVisibility(View.GONE);};
                        translated.run();
                        note.addTextChangedListener(new android.text.TextWatcher(){
                            public void beforeTextChanged(CharSequence s,int a,int b,int c){}
                            public void onTextChanged(CharSequence s,int a,int b,int c){}
                            public void afterTextChanged(android.text.Editable s){translated.run();}
                        });
                    }
                }
            }
            appendPackDetails("meanings",sourceHint,original,list,extra->{
                if(empty!=null)list.removeView(empty);
                for(String text:extra){
                    if(!displayed.add(DetailText.identity(text)))continue;
                    TextView note=detailText(text,"en",anchor);
                    note.setClickable(true);
                    list.addView(note);
                    DictionaryText.translateMeaning(this,text,note,note::isAttachedToWindow);
                }
            });
        }
        // Owner, 8 Dec 2026: no source line here either (credited in "Dictionary sources and licenses").
        root.addView(meaningsPanel,0,new LinearLayout.LayoutParams(-1,dp(keyHeight==26?100:180)));
    }
    private void appendPackDetails(String kind,String source,String word,LinearLayout list,java.util.function.Consumer<List<String>> show){
        if(!LanguagePacks.detailSelected(this,kind))return;
        worker.execute(()->{
            List<String> values=DictionaryStore.optionalDetails(getApplicationContext(),kind,source,word);
            if(!values.isEmpty())main.post(()->{
                if(list.isAttachedToWindow()&&LanguagePacks.detailSelected(this,kind))show.accept(values);
            });
        });
    }
    private void showAlternatives(String code,String value,String meaning,View anchor){
        TextView text=Ui.text(this,code.toUpperCase(Locale.ROOT)+" · "+value+"\nDictionary alternatives for “"+meaning+"”. Meanings may differ by context.",15,theme.strip);text.setPadding(dp(16),dp(16),dp(16),dp(16));text.setBackgroundColor(theme.background);
        ScrollView scroll=Ui.scrollbars(new ScrollView(this));scroll.addView(text);PopupWindow popup=new PopupWindow(scroll,dp(280),-2,true);popup.setBackgroundDrawable(Ui.background(theme.background,8,this));popup.setOutsideTouchable(true);text.setOnClickListener(v->popup.dismiss());showAboveWord(popup,anchor);
    }
    private void acceptSuggestion(String word,String expected){
        KeyboardHaptics.press(this);
        InputConnection ic=getCurrentInputConnection();if(ic==null)return;
        CharSequence selection=ic.getSelectedText(0), before=ic.getTextBeforeCursor(128,0),after=ic.getTextAfterCursor(64,0);
        if(before==null||after==null){refreshSuggestions();return;}
        EditorInfo info=getCurrentInputEditorInfo();int type=info==null?0:info.inputType;
        boolean prose=TypingPolicy.autoCapitalization(type);
        if(autoCapitalize&&TypingPolicy.sentenceStart(before.toString().substring(0,Math.max(0,before.length()-expected.length()))))word=DictionaryStore.caseLike(word,"A",preferredLanguage);
        SuggestionEdit edit=SuggestionEdit.plan(before.toString(),selection==null?"":selection.toString(),after.toString(),expected,word,prose&&!(preferredLanguage!=null&&(preferredLanguage.startsWith("zh")||preferredLanguage.startsWith("ja"))));
        if(edit==null){refreshSuggestions();return;}clearEditing();clearPhraseUndo();
        String context=before.toString().substring(0,before.length()-edit.before),following=after.toString().substring(edit.after);
        ic.beginBatchEdit();
        try {if(ic.deleteSurroundingText(edit.before,edit.after)&&ic.commitText(edit.text,1)){
            completion.accept(word);
            if(edit.automaticSpace){autoSpaceBefore=context.substring(Math.max(0,context.length()-64))+edit.text;autoSpaceAfter=following;}
            String replaced=before.toString().substring(before.length()-edit.before);
            if(edit.after==0&&!replaced.equals(edit.text))rememberWordUndo(context,following,edit.text,replaced);
        }}finally{ic.endBatchEdit();}
        manualShift=null;updateShift(true);refreshSuggestions();
    }
    private void replaceTranslation(String original,String translated,String code,String sense){
        boolean keepDetails=originMode;closeOrigin();
        KeyboardHaptics.press(this);
        if(!suggestionsAllowed)return;
        InputConnection ic=getCurrentInputConnection();if(ic==null)return;
        CharSequence before=ic.getTextBeforeCursor(256,0),selected=ic.getSelectedText(0),after=ic.getTextAfterCursor(64,0);
        if(before==null)return;
        WordReplacement.Edit edit=WordReplacement.plan(before.toString(),selected==null?"":selected.toString(),after==null?"":after.toString(),original,caps?translated.toUpperCase("tr".equals(code)?Locale.forLanguageTag("tr"):Locale.ROOT):translated,autoCapitalize,false,code);
        if(edit==null){refreshSuggestions();return;}
        clearPhraseUndo();
        String context=edit.selection?before.toString():before.toString().substring(0,before.length()-edit.deleteBefore);
        String replaced=edit.selection?selected.toString():before.toString().substring(before.length()-edit.deleteBefore);
        boolean ownedSpace=!autoSpaceBefore.isEmpty()&&before.toString().endsWith(autoSpaceBefore)&&after!=null&&after.toString().equals(autoSpaceAfter);clearEditing();
        ic.beginBatchEdit();
        try{
            if((edit.selection||ic.deleteSurroundingText(edit.deleteBefore,edit.deleteAfter))&&ic.commitText(edit.insert,1)){
                preferredWord=edit.word;preferredLanguage=code;completion.accept(edit.word);if(keepDetails)reopenWord=edit.word;
                rememberSense(sense);if(ownedSpace&&edit.insert.endsWith(" ")){autoSpaceBefore=context.substring(Math.max(0,context.length()-64))+edit.insert;autoSpaceAfter=after.toString();}
                if(!edit.selection&&edit.deleteAfter==0)rememberWordUndo(context,after==null?"":after.toString(),edit.insert,replaced);
            }
        }finally{ic.endBatchEdit();}
        refreshSuggestions();
    }
    private void clearEditing(){restoredPhrase=false;reopenWord="";autoSpaceBefore=autoSpaceAfter=senseBefore=senseAfter="";lockedSense=null;}
    private void rememberSense(String id){InputConnection ic=getCurrentInputConnection();if(ic==null)return;CharSequence b=ic.getTextBeforeCursor(128,0),a=ic.getTextAfterCursor(64,0);if(b!=null&&a!=null){senseBefore=b.toString();senseAfter=a.toString();lockedSense=id;}}
    private void showTranslationActions(String original,String source,String translated,String code,DictionaryStore.Meaning meaning,View anchor){
        LinearLayout list=new LinearLayout(this);list.setOrientation(LinearLayout.VERTICAL);list.setPadding(dp(8),dp(8),dp(8),dp(8));list.setBackgroundColor(theme.background);PopupWindow popup=new PopupWindow(list,dp(290),-2,true);popup.setBackgroundDrawable(Ui.background(theme.background,8,this));popup.setOutsideTouchable(true);
        Button alternatives=button("Other equivalents",14,false);list.addView(alternatives);alternatives.setOnClickListener(v->{popup.dismiss();showAlternatives(code,String.join(" / ",meaning.variants.get(code)),meaning.english,anchor);});
        {Button origin=button("Word origin",14,false);list.addView(origin);origin.setOnClickListener(v->{popup.dismiss();showEtymology(translated,code,anchor,null);});}
        Button favorite=button(UiText.text(this,SavedWords.contains(this,code,translated)?"Remove favorite":"Favorite words"),14,false);favorite.setCompoundDrawablesWithIntrinsicBounds(new RoundedStarDrawable(this,theme.strip,SavedWords.contains(this,code,translated)),null,null,null);favorite.setCompoundDrawablePadding(dp(8));list.addView(favorite);favorite.setOnClickListener(v->{SavedWords.toggle(this,code,translated);popup.dismiss();});
        Button report=button("Report this translation",14,false);list.addView(report);report.setOnClickListener(v->{popup.dismiss();Intent intent=new Intent(this,FeedbackActivity.class);intent.putExtra("word",original);intent.putExtra("source",source);intent.putExtra("translation",translated);intent.putExtra("target",code);intent.putExtra("sense",meaning.english);intent.putExtra("sense_id",meaning.id);intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);startActivity(intent);requestHideSelf(0);});popup.showAsDropDown(anchor);
    }
    private void showSaveUnknown(String word){
        // Owner, 16 Dec 2026: in the phone's language, and never for a half-typed Korean syllable (감ㅅ).
        if(HangulInput.hasLoneJamo(word)){hint("");return;}
        Button save=button(String.format(Locale.ROOT,UiText.text(this,"Add “%s”\nto your personal language"),word),13,false);
        save.setContentDescription(String.format(Locale.ROOT,UiText.text(this,"Save unknown word %s to your personal language"),word));save.setOnClickListener(v->openPersonal(word));
        candidates.addView(save,new LinearLayout.LayoutParams(0,-1,1));
        Button report=button("Flag missing translation",12,false);report.setOnClickListener(v->reportMissing(word,"",String.join(",",languages)));candidates.addView(report,new LinearLayout.LayoutParams(0,-1,1));
    }
    private void hint(String value){TextView t=Ui.text(this,value,12,theme.strip);t.setGravity(Gravity.CENTER);candidates.addView(t,new LinearLayout.LayoutParams(-1,-1));}
    private void stopDelete(){repeatDelete.stop();repeatHandler.removeCallbacksAndMessages(null);}
    private void openPersonal(String word){Intent i=new Intent(this,PersonalWordsActivity.class);i.putExtra("word",word);i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);startActivity(i);requestHideSelf(0);}
    private int setupHeight(){
        // More vertical space in portrait, capped so the host field stays visible.
        int screen=getResources().getDisplayMetrics().heightPixels;
        return Math.min(dp(keyHeight==26?190:420),Math.round(screen*0.58f));
    }
    private void openSetup(){
        if(setupMode){closeSetup();return;}closeOrigin();hideKeyPreview();stopDelete();hideAccents();setupMode=true;updateOwlControls();generation++;main.removeCallbacksAndMessages(null);phraseContext=null;phraseButton.setVisibility(View.GONE);label.setText("");label.setOnClickListener(v->closeSetup());keys.setVisibility(View.GONE);candidates.setVisibility(View.GONE);
        setupPanel=new LinearLayout(this);setupPanel.setOrientation(LinearLayout.VERTICAL);root.addView(setupPanel);
        LinearLayout tabs=new LinearLayout(this);setupTabs=tabs;tabs.setPadding(dp(3),dp(3),dp(3),dp(3));LinearLayout.LayoutParams tabsSize=new LinearLayout.LayoutParams(-1,dp(44));tabsSize.setMargins(dp(6),dp(8),dp(6),dp(8));setupPanel.addView(tabs,tabsSize);
        // Across the three tabs' own area and height, in the main menu's Done colours; checked once per keyboard showing.
        AppUpdate updates=UpdateButton.updates(this);Button updateRow=UpdateButton.create(this,AppUpdate.MENU_RADIUS_DP);setupUpdate=updateRow;updateRow.setTextSize(13);updateRow.setPadding(0,0,0,0);
        LinearLayout.LayoutParams updateSize=new LinearLayout.LayoutParams(-1,dp(AppUpdate.MENU_HEIGHT_DP));updateSize.setMargins(dp(AppUpdate.MENU_SIDE_DP),0,dp(AppUpdate.MENU_SIDE_DP),dp(AppUpdate.MENU_GAP_DP));setupPanel.addView(updateRow,updateSize);
        updateRow.setOnClickListener(v->updates.tap(this,AdaptiveIme::openUpdate));
        updateRow.setVisibility(updates.shown()?View.VISIBLE:View.GONE);updates.listen(updateListener);UpdateButton.check(this,keyboardShowing);
        // AMK Plus sits directly under the three tabs in the same tab style and opens the app's AMK Plus screen.
        // No prices in the keyboard. The scroll area gives up the row's height so the keyboard height is unchanged.
        LinearLayout plusRow=new LinearLayout(this);setupPlus=plusRow;plusRow.setPadding(0,0,0,0);LinearLayout.LayoutParams plusRowSize=new LinearLayout.LayoutParams(-1,dp(38));plusRowSize.setMargins(dp(9),0,dp(9),dp(6));setupPanel.addView(plusRow,plusRowSize);
        Button plusTab=button("AMK Plus",13,false);plusTab.setBackground(Ui.background(Color.TRANSPARENT,20,this));plusTab.setTextColor(theme.strip);plusTab.setContentDescription(UiText.text(this,"Open AMK Plus in the AMK app"));
        LinearLayout.LayoutParams plusTabSize=new LinearLayout.LayoutParams(0,-1,1);plusRow.addView(plusTab,plusTabSize);
        plusTab.setOnClickListener(v->{Intent open=new Intent(this,PlusActivity.class);open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);try{startActivity(open);closeSetup();requestHideSelf(0);}catch(android.content.ActivityNotFoundException|SecurityException ignored){}});
        // Owner decision (28 Nov 2026): the row shows only once this month's free cloud phrases are used up (or with a
        // store purchase); otherwise the scroll area takes the row's height back.
        boolean plusShown=CloudTranslation.plusVisible(this);
        if(!plusShown)plusRow.setVisibility(View.GONE);
        ScrollView scroll=Ui.scrollbars(new ScrollView(this));setupScroll=scroll;setupPanel.addView(scroll,new LinearLayout.LayoutParams(-1,menuPagesHeight(plusShown)));
        LinearLayout content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);scroll.addView(content);
        String[] names={"Languages","Appearance","Favorites"};
        for(int i=0;i<names.length;i++){final int page=i;Button tab=button(names[i],13,false);LinearLayout.LayoutParams tabSize=new LinearLayout.LayoutParams(0,-1,1);tabSize.setMargins(dp(3),0,dp(3),0);tab.setBackground(Ui.background(Color.TRANSPARENT,20,this));tab.setTextColor(theme.strip);tabs.addView(tab,tabSize);tab.setOnClickListener(v->{
            if(tabs!=setupTabs||tab.isSelected())return;
            for(int n=0;n<tabs.getChildCount();n++)tabs.getChildAt(n).setSelected(n==page);
            scroll.scrollTo(0,0);content.removeAllViews();setupAppearance=null;
            previewSetupTheme(KeyboardTheme.get(this));
            if(page==1){
                setupAppearance=new KeyboardAppearance(this,()->Toast.makeText(this,UiText.text(this,"Saved"),Toast.LENGTH_SHORT).show(),this::previewSetupTheme);
                content.addView(setupAppearance);
            }
            else if(page==0)showSetupLanguages(content);else showFavorites(content);
            recolor(tabs);recolor(plusRow);
        });if(i==1)tab.post(tab::performClick);}
    }
    private void removeSetupPanel(){
        setupMode=false;
        if(setupPanel!=null)root.removeView(setupPanel);
        setupPanel=null;setupTabs=null;setupPlus=null;setupAppearance=null;
        UpdateButton.updates(this).unlisten(updateListener);setupUpdate=null;setupScroll=null;
    }
    /** The pages give the AMK Plus and Update AMK rows' height back, so the keyboard keeps its height. */
    private int menuPagesHeight(boolean plusShown){return Math.max(dp(80),setupHeight()-(plusShown?dp(44):0)-dp(AppUpdate.menuRowDp(updates().shown())));}
    private AppUpdate updates(){return UpdateButton.updates(this);}
    private void showMenuUpdate(){
        if(setupUpdate==null||setupScroll==null||setupPlus==null)return;
        boolean shown=updates().shown();if((setupUpdate.getVisibility()==View.VISIBLE)==shown)return;
        setupUpdate.setVisibility(shown?View.VISIBLE:View.GONE);
        android.view.ViewGroup.LayoutParams size=setupScroll.getLayoutParams();size.height=menuPagesHeight(setupPlus.getVisibility()==View.VISIBLE);setupScroll.setLayoutParams(size);
    }
    /** In-app updates need an Activity: the app opens and starts Google Play's update screen. */
    private void openUpdate(){
        Intent open=new Intent(this,SetupActivity.class);open.putExtra("start-update",true);open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try{startActivity(open);closeSetup();requestHideSelf(0);}catch(android.content.ActivityNotFoundException|SecurityException ignored){}
    }
    private void closeSetup(){if(meaningsPopup!=null)meaningsPopup.dismiss();removeSetupPanel();keys.setVisibility(View.VISIBLE);candidates.setVisibility(View.VISIBLE);languages=Preferences.enabled(this);previewSetupTheme(KeyboardTheme.get(this));updateShift(false);renderKeys();refreshSuggestions();}
    private void showSetupLanguages(LinearLayout content){
        for(int i:UiText.languageOrder(this)){final String code=LanguageEngine.AVAILABLE_CODES[i];Switch toggle=Ui.toggle(this);toggle.setText(UiText.text(this,LanguageEngine.name(code)));toggle.setTextColor(Ui.contrast(theme.background,theme.strip));toggle.setPadding(dp(12),dp(6),dp(12),dp(6));toggle.setChecked(Preferences.enabled(this).contains(code));content.addView(toggle,new LinearLayout.LayoutParams(-1,dp(48)));
            toggle.setOnCheckedChangeListener((b,on)->{Set<String> enabled=Preferences.enabled(this);if(!on&&enabled.size()==1&&enabled.contains(code)){toggle.setChecked(true);return;}Preferences.get(this).edit().putInt(code,on?1:0).putBoolean("confirmed",true).apply();languages=Preferences.enabled(this);
                if(on&&!LanguagePacks.keyboardOnly(this,code))LanguagePacks.queue(code); // downloads first: no rebuild starts meanwhile
                packDownloads.execute(()->{
                    if(Preferences.enabled(this).contains(code)!=on){if(on)LanguagePacks.unqueue(getApplicationContext(),code);return;}
                    if(LanguagePacks.keyboardOnly(this,code)){postLanguagePackStatus(code,on,on?LanguagePacks.KEYBOARD_ONLY:"Dictionary removed",true);return;}
                    try{
                        if(on)LanguagePacks.download(getApplicationContext(),code,state->{});
                        else LanguagePacks.remove(getApplicationContext(),code);
                        postLanguagePackStatus(code,on,on?"Ready offline":"Dictionary removed",true);
                    }catch(Exception error){
                        if(!Thread.currentThread().isInterrupted())postLanguagePackStatus(code,on,LanguagePacks.failureMessage(error),false);
                    }
                });
            });}
    }
    private void postLanguagePackStatus(String code,boolean enabled,String message,boolean success){
        main.post(()->{
            if(root==null||!root.isAttachedToWindow()||Preferences.enabled(this).contains(code)!=enabled)return;
            Toast.makeText(this,UiText.text(this,message),success?Toast.LENGTH_SHORT:Toast.LENGTH_LONG).show();
            if(success&&!setupMode)refreshSuggestions();
        });
    }
    private void showFavorites(LinearLayout content){
        // Owner, 28 Nov 2026: "Your words" inside Favorites opens the list of the user's own words.
        Button own=button(UiText.text(this,"Your words"),15,false);own.setContentDescription(UiText.text(this,"Your words"));
        own.setOnClickListener(v->{Intent i=new Intent(this,PersonalWordsActivity.class);i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);startActivity(i);requestHideSelf(0);});
        content.addView(own,new LinearLayout.LayoutParams(-1,dp(48)));
        org.json.JSONArray favorites=SavedWords.all(this);if(favorites.length()==0)content.addView(Ui.text(this,"Save a word using the star in its word origin.",14,theme.strip));
        for(int i=0;i<favorites.length();i++){org.json.JSONObject o=favorites.optJSONObject(i);if(o==null)continue;String word=o.optString("word"),code=o.optString("language");LinearLayout line=new LinearLayout(this);Button insert=button(word+" · "+code.toUpperCase(Locale.ROOT),15,false);line.addView(insert,new LinearLayout.LayoutParams(0,dp(48),1));insert.setOnClickListener(v->{InputConnection ic=getCurrentInputConnection();if(ic!=null)ic.commitText(word,1);closeSetup();});Button remove=button("×",18,false);line.addView(remove,new LinearLayout.LayoutParams(dp(44),dp(48)));remove.setContentDescription(UiText.text(this,"Remove favorite")+" "+word);remove.setOnClickListener(v->{SavedWords.toggle(this,code,word);content.removeAllViews();showFavorites(content);});content.addView(line);}
    }
    private int dp(int n){return Ui.dp(this,n);}
}
