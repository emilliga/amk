import json,pathlib,re,unittest
root=pathlib.Path(__file__).resolve().parents[1]
class LocalizationTests(unittest.TestCase):
 def test_complete_language_catalogs(self):
  packs=json.loads((root/'assets/ui-localizations.json').read_text(encoding='utf-8'))
  # P6 item 13: Russian, Polish, Dutch and Czech join the eight UI languages.
  self.assertEqual(set(packs),set(['en','de','es','fr','it','hu','pt','tr','ru','pl','nl','cs']))
  for code,pack in packs.items():
   self.assertEqual(set(pack),set(packs['en']),code)
   self.assertTrue(all(value.strip() for value in pack.values()),code)
 def test_translations_keep_placeholders_and_layout(self):
  packs=json.loads((root/'assets/ui-localizations.json').read_text(encoding='utf-8'))
  for code,pack in packs.items():
   for key,value in pack.items():
    english=packs['en'][key]
    for token in set(re.findall(r'%\d\$[@sd]|%[@sd]',english)):
     self.assertEqual(english.count(token),value.count(token),(code,key))
    self.assertEqual(english.count('\n'),value.count('\n'),(code,key))
    self.assertEqual(english.endswith(': '),value.endswith(': '),(code,key))
    if re.match(r'^\d  ',english): self.assertTrue(value.startswith(english[:3]),(code,key))
 def test_new_language_labels_fit_like_existing_ones(self):
  # Menu buttons, tabs and switches: a short label may be at most a little longer than the longest
  # existing translation, which the menus already fit.
  packs=json.loads((root/'assets/ui-localizations.json').read_text(encoding='utf-8'))
  existing=['en','de','es','fr','it','hu','pt','tr']
  for key,english in packs['en'].items():
   if len(english)>24: continue
   limit=max(len(packs[code][key]) for code in existing)+6
   for code in ['ru','pl','nl','cs']:
    self.assertLessEqual(len(packs[code][key]),limit,(code,english,packs[code][key]))
 def test_word_pick_has_the_restore_arrow(self):
  # Owner, 28 Nov 2026: the arrow shown after a phrase translation also follows a word picked from the strip.
  ime=(root/'src/com/emili/adaptivekeyboard/AdaptiveIme.java').read_text(encoding='utf-8')
  keyboard=(root/'ios/Keyboard/KeyboardViewController.swift').read_text(encoding='utf-8')
  self.assertIn('wordUndoButton.setImageResource(getResources().getIdentifier("amk_restore_phrase"',ime)
  self.assertEqual(ime.count('rememberWordUndo(context'),4)  # suggestion, translation and Chinese candidate picks (item 24), and rc44's overload
  self.assertIn('chineseUndo = true',keyboard)
  self.assertIn('undoButton = restoreWord',keyboard); self.assertIn('amk-restore-word',keyboard)
 def test_online_sources_stay_quiet_but_credited(self):
  # Owner, 28 Nov 2026: no visible source sentence in the word cards, only a small info mark in the hieroglyph
  # colour that shows it on tap; the licence screens name Kaikki.org and every Wiktionary edition used.
  ime=(root/'src/com/emili/adaptivekeyboard/AdaptiveIme.java').read_text(encoding='utf-8')
  keyboard=(root/'ios/Keyboard/KeyboardViewController.swift').read_text(encoding='utf-8')
  for visible in ['Ui.text(this,OnlineWordNotes.SOURCE','Ui.text(this,onlineOrigin.originSource','WordSources.NATIVE_SOURCE),onlineOrigin']:
   self.assertNotIn(visible,ime)
  self.assertNotIn('sourceInfo(',ime); self.assertNotIn('WordSources.INFO',ime); self.assertNotIn('creditOrigin',ime); self.assertNotIn('WordSources.sourceSentence(',ime)  # owner, 8 Dec 2026: no ⓘ
  self.assertNotIn('source.text = ',keyboard); self.assertNotIn('amk-notes-source-info',keyboard); self.assertNotIn('info.circle',keyboard); self.assertNotIn('amk-notes-source',keyboard); self.assertIn('stays in "Dictionary sources and licenses"',keyboard)
  for credits in ['src/com/emili/adaptivekeyboard/SetupActivity.java','ios/App/AppDelegate.swift']:
   text=(root/credits).read_text(encoding='utf-8')
   self.assertIn('Kaikki.org',text,credits); self.assertIn('en.wiktionary.org',text,credits); self.assertIn('CC BY-SA 4.0',text,credits)
   for name in ['Czech (cs)','Dutch (nl)','French (fr)','German (de)','Italian (it)','Polish (pl)','Portuguese (pt)','Russian (ru)','Spanish (es)','Turkish (tr)']:
    self.assertIn(name,text,(credits,name))
 def test_android_warning_note_is_on_the_setup_screen(self):
  # Owner, 28 Nov 2026 (legal): the note about Android's keyboard warning sits beside the step that
  # turns AMK on, as well as in Privacy information, in every UI language.
  source=(root/'src/com/emili/adaptivekeyboard/SetupActivity.java').read_text(encoding='utf-8')
  setup=source.split('"Open keyboard settings"')[1].split('"Your languages"')[0]
  self.assertIn("Your phone shows a warning but don't worry",setup)
  self.assertIn('ANDROID_WARNING_NOTE',setup)
  packs=json.loads((root/'assets/ui-localizations.json').read_text(encoding='utf-8'))
  note=source.split('ANDROID_WARNING_NOTE="')[1].split('";')[0]
  for code,pack in packs.items():
   self.assertTrue(pack.get(note,'').strip(),code)
   self.assertTrue(pack.get("Your phone shows a warning but don't worry",'').strip(),code)
 def test_privacy_notes_say_what_is_sent(self):
  # Owner, 1 Dec 2026: the Android and iOS keyboard-warning notes name what leaves the phone and when
  # (a phrase for the Owl with cloud translation on; the one word whose details are opened), in every UI language.
  packs=json.loads((root/'assets/ui-localizations.json').read_text(encoding='utf-8'))
  android=(root/'src/com/emili/adaptivekeyboard/SetupActivity.java').read_text(encoding='utf-8').split('ANDROID_WARNING_NOTE="')[1].split('";')[0].replace('\\"','"')
  ios=(root/'ios/App/AppDelegate.swift').read_text(encoding='utf-8')
  title=ios.split('static let fullAccessWarningTitle = "')[1].split('"\n')[0]
  note=ios.split('static let fullAccessWarningNote = "')[1].split('"\n')[0]
  self.assertIn('DeviceText.text(Self.fullAccessWarningNote)',ios.split('let details = UIStackView()')[1].split('let offline =')[0])
  for text in (android,note):
   self.assertIn('Owl',text);self.assertIn('Kaikki.org',text);self.assertIn('Privacy information',text)
  for code,pack in packs.items():
   for key in (android,title,note):
    self.assertTrue(pack.get(key,'').strip(),(code,key[:40]))
   self.assertIn('Kaikki.org',pack[android],code);self.assertIn('Owl',pack[note],code)
 def test_no_absolute_never_sent_claims(self):
  # Owner, 1 Dec 2026: Owl phrases and online word notes do leave the phone, so no UI string may say
  # typed text or words are never uploaded, sent or never leave the device.
  packs=json.loads((root/'assets/ui-localizations.json').read_text(encoding='utf-8'))
  claims=re.compile(r'(?i)(typed text|surrounding text|what you type|your words?|text) (is|are) never (uploaded|sent)|never leaves? (your|this|the) (device|phone|iphone)|no internet permission')
  for key in packs['en']:
   self.assertIsNone(claims.search(key),key[:80])
  for path in list((root/'src/com/emili/adaptivekeyboard').glob('*.java'))+list((root/'ios').rglob('*.swift')):
   if 'Tests' in path.parts or 'UITests' in path.parts:continue
   for literal in re.findall(r'"((?:[^"\\\n]|\\.)*)"',path.read_text(encoding='utf-8')):
    self.assertIsNone(claims.search(literal),(path.name,literal[:80]))
 def test_rc41_feedback_wiring(self):
  # Owner, 1 Dec 2026 (rc41): checks on the code paths the JVM tests cannot drive.
  ime=(root/'src/com/emili/adaptivekeyboard/AdaptiveIme.java').read_text(encoding='utf-8')
  keyboard=(root/'ios/Keyboard/KeyboardViewController.swift').read_text(encoding='utf-8')
  # 1. A tap in empty space closes the meanings-only panel too, but a tappable meaning still picks it.
  self.assertIn('boolean meaningsOnly=!originMode&&meaningsPanel!=null;',ime);self.assertIn('clickableAt(meaningsPanel,downX,downY)',ime)
  # 2. Two languages translate straight away on both platforms.
  self.assertIn('OwlTargets.direct(',ime);self.assertIn('autoChip.performClick()',ime)
  self.assertIn('OwlTargets.direct(enabled',keyboard);self.assertIn('autoControl.sendActions(for: .touchUpInside)',keyboard)
  # 3. Named, most-used-first, scrolling targets.
  self.assertIn('OwlTargets.order(',ime);self.assertIn('OwlTargets.order(sortedLanguages',keyboard)
  # 4. Untranslatable targets get the full message on the strip, not the toolbar label.
  self.assertIn('showPhraseMessage(captured,source,name+": "+UiText.text(this,error))',ime)
  # 6. No speaker in the meanings panels; the one speaker comes right after the Owl.
  meanings=ime.split('private void renderMeanings(')[1].split('\n    private ')[0] if 'private void renderMeanings(' in ime else ime
  self.assertNotIn('speakerButton(()->speak(original',ime);self.assertNotIn('amk-speak-word',keyboard)
  self.assertLess(ime.index('phraseSpeakButton=speakerButton('),ime.index('label=Ui.text(this,"Adaptive"'))
  self.assertIn('if control === owl { toolbar.addArrangedSubview(speak) }',keyboard)
  # 7. The arrow beside the eye restores after a pick. rc43: it is the only arrow and undoes the latest change.
  self.assertIn('wordUndoButton.setOnClickListener(v->undoLatest());',ime)
  self.assertIn('self.undoLatest()',keyboard)
  self.assertNotIn('eraseTypedWord',ime);self.assertNotIn('eraseTypedWord',keyboard)
  self.assertLess(ime.index('wordUndoButton=new ImageButton'),ime.index('settings=button("𓂀"'))
  # 5. The Google badge stays beside the translation (Google requires it "adjacent any translation results").
  self.assertLess(ime.index('googleBadge=new ImageView'),ime.index('candidates=new LinearLayout'))
 def test_setup_ending_timing_matches_android(self):
  # Owner, 1 Dec 2026: "it has about a second in the ios version where nothing is being typed."
  java=(root/'src/com/emili/adaptivekeyboard/CompletionTiming.java').read_text(encoding='utf-8')
  swift=(root/'ios/Shared/CompletionTiming.swift').read_text(encoding='utf-8')
  ms=dict(re.findall(r'(GLYPH|HOLD|SHRINK|STAR|CURSOR_BLINK)_MS=(\d+)',java))
  seconds={k:v for k,v in re.findall(r'\b(glyph|hold|shrink|star|cursorBlink): TimeInterval = ([\d.]+)',swift)}
  pairs={'GLYPH':'glyph','HOLD':'hold','SHRINK':'shrink','STAR':'star','CURSOR_BLINK':'cursorBlink'}
  for k,v in pairs.items():self.assertAlmostEqual(int(ms[k])/1000,float(seconds[v]),msg=k)
  self.assertIn('max(0, Int(elapsed / glyph) + 1)',swift)
  view=(root/'ios/App/CompletionView.swift').read_text(encoding='utf-8')
  self.assertNotIn('elapsed-0.8',view.replace(' ',''));self.assertIn('CompletionTiming.visibleSigns(elapsed',view)
  screen=(root/'src/com/emili/adaptivekeyboard/CompletionScreen.java').read_text(encoding='utf-8')
  self.assertIn('CompletionTiming.visibleSigns(elapsed,SIGNS.length)',screen)
 def test_rc42_feedback_wiring(self):
  # Owner, 1 Dec 2026 (rc42): Chinese source, Owl abbreviations, the speaker reads the field, the attribution overlay.
  ime=(root/'src/com/emili/adaptivekeyboard/AdaptiveIme.java').read_text(encoding='utf-8')
  keyboard=(root/'ios/Keyboard/KeyboardViewController.swift').read_text(encoding='utf-8')
  packs=json.loads((root/'assets/ui-localizations.json').read_text(encoding='utf-8'))
  for code,pack in packs.items():self.assertTrue(pack.get('Read the text aloud'),code)
  # 1. Chinese phrases: Hanzi detected by script on Android; the recognizer's zh-Hans/zh-Hant kept on iOS.
  self.assertIn('HanText.hasHan(word)',(root/'src/com/emili/adaptivekeyboard/LanguageDetector.java').read_text(encoding='utf-8'))
  self.assertIn('HanText.hasHan(word)',(root/'ios/Shared/LanguageDetector.swift').read_text(encoding='utf-8'))
  self.assertIn('LanguageDetector.phrase(text)',ime);self.assertIn('HanText.recognized(identifier',keyboard)
  self.assertNotIn('Locale.Language(identifier: identifier).languageCode',keyboard)
  # 2. A picked Chinese word, or the known word ending a run of Hanzi, is what gets translated.
  self.assertIn('completion.accept(c.text)',ime);self.assertIn('accepted = c.text',keyboard)
  self.assertIn('HanText.lastWord(run,dictionary::containsAny)',ime);self.assertIn('HanText.lastWord(target) { store.containsAny($0) }',keyboard)
  # 5. Abbreviations only on the Owl's bar.
  self.assertIn('button(OwlTargets.label(target),16,false)',ime);self.assertIn('control.setTitle(OwlTargets.label(code), for: .normal)',keyboard)
  self.assertNotIn('name+"\\n"+abbreviation',ime);self.assertNotIn('languageDisplayName(code) + "\\n" + code.uppercased()',keyboard)
  # 4. The speaker reads the whole field.
  self.assertIn('SpeechPolicy.showSpeaker(translation,fieldText)',ime);self.assertIn('SpeechText.showSpeaker(translation: translation, field: fieldText)',keyboard)
  # 3. rc45 moved the attribution to its own line under the owl (test_rc45_feedback_wiring); never a toolbar slot.
  self.assertNotIn('toolbar.addView(googleBadge',ime)
  # rc49 (owner, 4 Dec 2026) replaced the always-on badge: only with Google results, in the letters' colour (test_rc49_feedback_wiring).
  self.assertNotIn('attributionSlot.addSubview(badge)',keyboard)
 def test_rc43_feedback_wiring(self):
  ime=(root/'src/com/emili/adaptivekeyboard/AdaptiveIme.java').read_text(encoding='utf-8')
  keyboard=(root/'ios/Keyboard/KeyboardViewController.swift').read_text(encoding='utf-8')
  # 1. rc44 replaced the rc43 top bar; rc45 gave the strip its full height back (test_rc45_feedback_wiring).
  self.assertNotIn('amk.text = "AMK ·"',keyboard)
  # 2. The Owl: Hanzi or kana count as a phrase (PhraseContext.valid / PhraseEditing.phraseLike).
  self.assertIn('PhraseEditing.phraseLike(',keyboard)
  # 3. One arrow: the phrase arrow never shows; the arrow beside the eye undoes the latest change.
  self.assertIn('phraseUndoButton.setVisibility(View.GONE);',ime);self.assertIn('restorePhraseButton?.isHidden = true',keyboard)
  # 4. No ⓘ beside the synonyms toggle: the online notes' source is a line at the panel's foot.
  self.assertNotIn('header.addView(sourceInfo(null)',ime);self.assertNotIn('list.addView(credit)',ime)
 def test_rc44_feedback_wiring(self):
  ime=(root/'src/com/emili/adaptivekeyboard/AdaptiveIme.java').read_text(encoding='utf-8')
  keyboard=(root/'ios/Keyboard/KeyboardViewController.swift').read_text(encoding='utf-8')
  # 1. Nothing of the attribution in the top bar: no AMK, no dot.
  self.assertNotIn('canvas.drawText("AMK"',ime);self.assertNotIn('amk.text = "AMK"',keyboard);self.assertNotIn('dot.text = "·"',keyboard)
  self.assertNotIn('AMK · Powered by Google Translate',ime+keyboard)
  # 2. rc45 moved the badge under the owl (test_rc45_feedback_wiring).
  # 3. Many undo steps: every change pushes, typing clears, each tap pops the newest.
  self.assertIn('history.push(new UndoHistory.PhraseStep(phraseUndo))',ime);self.assertIn('history.push(new UndoHistory.WordStep(step,composing))',ime)
  self.assertIn('private void clearWordUndo(){chineseUndo=false;wordUndo.clear();history.clear();updateWordArrow();}',ime)
  self.assertIn('history.check(phraseBefore,phraseAfter,editorText(selection))',ime);self.assertIn('phraseUndo=captured.undoFor(translated,null)',ime)
  self.assertNotIn('postDelayed(()->{if(ticket==wordUndoTicket)clearWordUndo();},15000)',ime)
  self.assertEqual(keyboard.count('undoHistory.push(.word(editMemory,'),3);self.assertIn('if let phraseUndo { undoHistory.push(.phrase(phraseUndo)) }',keyboard)
  self.assertEqual(keyboard.count('undoHistory.clear(); phraseUndo = nil; setPhraseControlsHidden(true)'),3)  # typing, deleting, and Telex composing (13 Dec 2026)
  self.assertNotIn('DispatchQueue.main.asyncAfter(deadline: .now() + editMemory.remaining',keyboard)
  # Mirror: the same bound and rule on both platforms (UndoHistory.java / EditingState.swift UndoHistory).
  java=(root/'src/com/emili/adaptivekeyboard/UndoHistory.java').read_text(encoding='utf-8');swift=(root/'ios/Shared/EditingState.swift').read_text(encoding='utf-8')
  self.assertIn('static final int LIMIT = 20;',java);self.assertIn('static var limit: Int { 20 }',swift)
  self.assertIn('if (top != null && !top.valid(before, after, selected)) steps.clear();',java);self.assertIn('if let top = peek, !valid(top) { steps.removeAll() }',swift)
  self.assertIn('public boolean matches(String before,String following){return !insert.isEmpty()&&before.endsWith(anchor+insert)&&following.equals(after);}',(root/'src/com/emili/adaptivekeyboard/EditMemory.java').read_text(encoding='utf-8'))
  self.assertIn('selected.isEmpty && !inserted.isEmpty && before.hasSuffix(anchor + inserted) && after == following',swift)
 def test_rc45_feedback_wiring(self):
  # Owner, 3 Dec 2026: "Under the owl." and the arrow erasing word by word.
  ime=(root/'src/com/emili/adaptivekeyboard/AdaptiveIme.java').read_text(encoding='utf-8')
  keyboard=(root/'ios/Keyboard/KeyboardViewController.swift').read_text(encoding='utf-8')
  packs=json.loads((root/'assets/ui-localizations.json').read_text(encoding='utf-8'))
  for code,pack in packs.items():self.assertTrue(pack.get('Erase word'),code)
  # 1. rc49 put the bar on top and the badge inside it (test_rc49_feedback_wiring).
  # 2. The arrow (owner, 15 Dec 2026: "the arrow back should just be a ctrl+z sometimes it just erases everything"):
  # keyboard steps first, then on Android a real Ctrl+Z for the app; it never erases words (rc45's WordErase arrow is gone).
  self.assertIn('else appUndo();',ime);self.assertIn('KeyEvent.KEYCODE_Z,0,meta',ime);self.assertNotIn('eraseWord()',ime)
  self.assertIn('boolean visible=!setupMode&&!originMode&&!emojiMode&&(top!=null||appUndo);',ime)
  self.assertIn('guard let step = undoHistory.pop() else { updateWordArrow(restore: false); return }',keyboard)
  self.assertIn('undoButton?.isHidden = undoHistory.isEmpty\n',keyboard);self.assertNotIn('eraseWordAtCursor',keyboard)
  # Both platforms read the same vectors file in place.
  self.assertIn("'com.emili.adaptivekeyboard.Rc45FeedbackTest',(Join-Path $project 'docs\\word-erase-vectors.json')",(root/'scripts/build.ps1').read_text(encoding='utf-8'))
  self.assertIn('../../docs/word-erase-vectors.json',(root/'ios/Tests/AMKCoreTests.swift').read_text(encoding='utf-8'))
 def test_update_button_and_os_warning(self):
  # Owner, 3 Dec 2026: "Update AMK" only with an update (Play In-App Updates, store build only), in Done's colours;
  # "Your phone shows a warning but don't worry" with an arrow that shows the paragraph below it.
  packs=json.loads((root/'assets/ui-localizations.json').read_text(encoding='utf-8'))
  for code,pack in packs.items():
   for key in ("Your phone shows a warning but don't worry",'Update AMK','Show details','Hide details','Expanded','Collapsed'):
    self.assertTrue(pack.get(key,'').strip(),(code,key))
   self.assertIn('AMK',pack['Update AMK'],code)
  for folder in ('src','ios','res','assets','android'):
   for path in (root/folder).rglob('*'):
    if path.is_file() and path.suffix in ('.java','.swift','.json','.xml','.strings','.txt'):
     text=path.read_text(encoding='utf-8',errors='ignore')
     self.assertNotIn("Android shows a warning but don't worry",text,path);self.assertNotIn('iPhone warns about Full Access',text,path)
  gradle=(root/'build.gradle').read_text(encoding='utf-8')
  self.assertIn("storeImplementation 'com.google.android.play:app-update:",gradle);self.assertNotIn("    implementation 'com.google.android.play:app-update",gradle)
  lock=[l for l in (root/'gradle.lockfile').read_text(encoding='utf-8').splitlines() if l.startswith('com.google.android.play:app-update:')]
  self.assertEqual(len(lock),1);self.assertNotIn('preview',lock[0])
  self.assertIn('com.google.android.play:app-update',(root/'gradle/verification-metadata.xml').read_text(encoding='utf-8').replace('group="com.google.android.play" name="app-update"','com.google.android.play:app-update'))
  preview=(root/'android/preview/java/com/emili/adaptivekeyboard/StoreServices.java').read_text(encoding='utf-8')
  self.assertNotIn('appupdate',preview);self.assertIn('static boolean updateAvailable(Context c){return false;}',preview)
  store=(root/'android/store/java/com/emili/adaptivekeyboard/StoreServices.java').read_text(encoding='utf-8')
  self.assertIn('AppUpdateOptions.newBuilder(type)',store);self.assertIn('manager.completeUpdate()',store)
  ime=(root/'src/com/emili/adaptivekeyboard/AdaptiveIme.java').read_text(encoding='utf-8')
  self.assertIn('open.putExtra("start-update",true)',ime);self.assertIn('keyboardShowing=new Object();',ime)
  ios=(root/'ios/App/AppDelegate.swift').read_text(encoding='utf-8')
  self.assertIn('static let fullAccessWarningTitle = "Your phone shows a warning but don\'t worry"',ios)
  block=ios.split('let warningState = Disclosure()')[1].split('stack.insertArrangedSubview(warningRow')[0]
  self.assertNotIn('details.addArrangedSubview(warningRow)',ios);self.assertIn('firstIndex(of: help)',ios)
  for folder in ('src','ios','assets'):
   for path in (root/folder).rglob('*'):
    if path.is_file() and path.suffix in ('.java','.swift','.json'):self.assertNotIn("Your OS shows a warning",path.read_text(encoding='utf-8',errors='ignore'),path)
  self.assertIn('warning?.isHidden = !warningState.expanded',block);self.assertIn('accessibilityValue = DeviceText.text(warningState.state)',block)
  self.assertIn("'Shared/Disclosure.swift'",(root/'scripts/generate-ios-project.py').read_text(encoding='utf-8'))
 def test_rc49_feedback_wiring(self):
  # Owner, 4 Dec 2026: "Build the layout with the hieroglyphs on top for both ios and android. The powered by google should
  # only appear when we use their services ... as small as possible on the top center with the color of the letters".
  ime=(root/'src/com/emili/adaptivekeyboard/AdaptiveIme.java').read_text(encoding='utf-8')
  keyboard=(root/'ios/Keyboard/KeyboardViewController.swift').read_text(encoding='utf-8')
  order=[ime.index(x) for x in ('root.addView(bar);','root.addView(candidates,','keys=new KeyboardTouchLayout(')]
  self.assertEqual(order,sorted(order))
  self.assertIn('Gravity.TOP|Gravity.CENTER_HORIZONTAL',ime);self.assertNotIn('root.addView(googleBadge',ime);self.assertNotIn('toolbar.addView(googleBadge',ime)
  self.assertIn('showAttribution(AttributionLayout.shown(visible,wordResultUsesGoogle,phraseUndoUsesGoogle));',ime)
  self.assertIn('googleBadge.setImageTintList(android.content.res.ColorStateList.valueOf(theme.symbol));',ime)
  self.assertNotIn('UiText.text(this,"Meanings")+" · "',ime)
  build=keyboard[keyboard.index('let toolbar = UIStackView()'):keyboard.index('addKeyRows(); refresh()')+30]
  order=[build.index(x) for x in ('stack.addArrangedSubview(toolbar)','toolbar.addSubview(mark)','stack.addArrangedSubview(strip)','addKeyRows(); refresh()')]
  self.assertEqual(order,sorted(order))
  self.assertIn('mark.centerXAnchor.constraint(equalTo: toolbar.centerXAnchor)',keyboard);self.assertIn('mark.topAnchor.constraint(equalTo: toolbar.topAnchor)',keyboard)
  self.assertIn('private var typingHeight: CGFloat { compact ? 198 : 290 }',keyboard);self.assertNotIn('attributionLine',keyboard)
  self.assertIn('phraseBadge?.isHidden = showingDetails || emojiMode || !(stripUsesGoogle || phraseOnline)',keyboard)
  self.assertIn('badge.tintColor = stripColor',keyboard)
  # No lion beside the owl on iOS; the speaker plays with the silent switch on; blank taps in the text close the panel.
  self.assertIn('for control in [owl] {',keyboard)
  self.assertIn('setCategory(.playback, mode: .spokenAudio',keyboard)
  touch=(root/'ios/Shared/KeyboardTouchSurface.swift').read_text(encoding='utf-8')
  self.assertIn('return !Self.touchesText(text, at: touch.location(in: text))',touch)
 def test_owl_as_close_to_the_edge_as_the_eye(self):
  ime=(root/'src/com/emili/adaptivekeyboard/AdaptiveIme.java').read_text(encoding='utf-8')
  keyboard=(root/'ios/Keyboard/KeyboardViewController.swift').read_text(encoding='utf-8')
  self.assertIn('((KeyButton)phraseButton).setIconSize(OwlLayout.ICON_DP);',ime);self.assertIn('owlSize.setMarginStart(dp(OwlLayout.MARGIN_START_DP))',ime)
  self.assertIn('owl.contentHorizontalAlignment = .left',keyboard);self.assertIn("'OwlLayout'",(root/'scripts/build.ps1').read_text(encoding='utf-8'))
 def test_ios_favorites_and_your_words_follow_the_theme(self):
  # Owner, 8 Dec 2026: "Your words" and Favorites should match the main menu's colours and layout.
  fav=(root/'ios/App/FavoritesController.swift').read_text(encoding='utf-8')
  app=(root/'ios/App/AppDelegate.swift').read_text(encoding='utf-8')
  self.assertIn('enum MenuTheme',fav); self.assertEqual(fav.count('MenuTheme.apply(theme, to: self)'),3)
  self.assertEqual(fav.count('MenuTheme.style(cell, theme)'),2); self.assertNotIn('.systemBackground',fav.split('enum MenuTheme')[1].split('final class FavoritesController')[1])
  self.assertIn('FavoritesController(style: .insetGrouped)',app); self.assertIn('PersonalWordsController(style: .insetGrouped)',fav)
 def test_language_status_only_while_downloading(self):
  # Owner, 4 Dec 2026: no "Not downloaded · size" or "Ready offline" under the languages; only the download percentage.
  setup=(root/'src/com/emili/adaptivekeyboard/SetupActivity.java').read_text(encoding='utf-8')
  self.assertNotIn('packStatus[i].setText(',setup.replace('packStatus[i].setText(shown)',''))
  self.assertIn('String shown=LanguageStatus.shown(state);',setup)
  self.assertIn("'LanguageStatus'",(root/'scripts/build.ps1').read_text(encoding='utf-8'))
 def test_rc46_feedback_wiring(self):
  # Owner, 3 Dec 2026: the Owl always there; the app named AMK; downloads never wait for the offline library.
  ime=(root/'src/com/emili/adaptivekeyboard/AdaptiveIme.java').read_text(encoding='utf-8')
  keyboard=(root/'ios/Keyboard/KeyboardViewController.swift').read_text(encoding='utf-8')
  packs=(root/'src/com/emili/adaptivekeyboard/LanguagePacks.java').read_text(encoding='utf-8')
  # 1. The Owl: shown phrase or not; a tap with no phrase returns before any change.
  self.assertNotIn('phraseButton.setVisibility(phraseContext==null?View.GONE:View.VISIBLE)',ime)
  self.assertIn('if(tap==OwlButton.Tap.NOTHING)return;',ime)
  self.assertNotIn('phraseButton?.isHidden = !hasPhrase',keyboard);self.assertIn('== .nothing { return }',keyboard)
  owl=keyboard[keyboard.index('let owl = glyph("owl")'):keyboard.index('owl.accessibilityIdentifier')]
  self.assertLess(owl.index('OwlButton.tap('),owl.index('self.phraseMode.toggle()'))
  # 2. Launcher and keyboard picker: "AMK".
  manifest=(root/'android/preview/AndroidManifest.xml').read_text(encoding='utf-8')
  self.assertNotIn('AMK Preview',manifest);self.assertEqual(manifest.count('android:label="AMK"'),2)
  self.assertNotIn("'AMK Preview'",(root/'scripts/build.ps1').read_text(encoding='utf-8'))
  # 3a. Downloads hold PACK_LOCK only; the library has its own lock and never takes PACK_LOCK.
  build=packs[packs.index('private static File buildLatest('):]
  self.assertNotIn('PACK_LOCK',build);self.assertIn('LIBRARY_LOCK.lock();',build)
  self.assertNotIn('synchronized(PACK_LOCK){return aggregateLocked',packs)
  download=packs[packs.index('static void download('):packs.index('private static void downloadLocked(')]
  self.assertNotIn('LIBRARY_LOCK',download);self.assertIn('LIBRARY.queued(code)',download);self.assertIn('scheduleLibrary(c)',download)
  self.assertIn('if(LIBRARY.cancelled(started)||!pack.isFile())throw new LibraryBuild.Cancelled();',packs)
  self.assertIn('temp.delete();new File(temp.getPath()+"-journal").delete();',packs)
  # 3b/c. No library cleared per download or removal; the previous one stays until the new one swaps in.
  self.assertEqual(packs.count('clearAggregates(c,null)'),1)  # only when there is no room for both
  self.assertIn('clearAggregates(c,target);',packs)
  self.assertIn('label.setText(LanguagePacks.LIBRARY.stripStatus())',ime);self.assertNotIn('label.setText("Preparing offline library")',ime)
  setup=(root/'src/com/emili/adaptivekeyboard/SetupActivity.java').read_text(encoding='utf-8')
  self.assertNotIn('"Queued · "',setup);self.assertIn('LibraryBuild.waitingStatus(',setup);self.assertIn('LanguagePacks.LIBRARY.listen(libraryListener)',setup)
  self.assertIn('LanguagePacks.queue(code)',setup);self.assertIn('LanguagePacks.queue(code)',ime)
  self.assertIn('Log.i("AMK-library","Offline library built: "',packs)
 def test_word_translation_fixes_wiring(self):
  # Owner, 3 Dec 2026: echoed machine translations are no translation; a shared spelling takes a known word's language.
  ime=(root/'src/com/emili/adaptivekeyboard/AdaptiveIme.java').read_text(encoding='utf-8')
  keyboard=(root/'ios/Keyboard/KeyboardViewController.swift').read_text(encoding='utf-8')
  self.assertIn('String result=MachineTranslation.usable(original,input,answer);',ime)
  self.assertIn('guard let translated = MachineTranslation.usable(original: original, input: original, result: translated) else {',keyboard)
  ranking=(root/'src/com/emili/adaptivekeyboard/SuggestionRanking.java').read_text(encoding='utf-8');core=(root/'ios/Shared/AMKCore.swift').read_text(encoding='utf-8')
  self.assertIn('static int tier(int rank){return rank<0?1:rank<LanguageDetector.KNOWN_RANK?2:0;}',ranking)
  self.assertIn('static func tier(_ rank: Int) -> Int { rank < 0 ? 1 : rank < LanguageDetector.knownRank ? 2 : 0 }',core)
  self.assertIn('if(tier>0||tier==0&&s.score>best.score)best=s;',ranking);self.assertIn('if t > b || (t == b && s.score > best.score) { best = s }',core)
  self.assertEqual((root/'src/com/emili/adaptivekeyboard/DictionaryStore.java').read_text(encoding='utf-8').count('list.add(SuggestionRanking.ranked(c.getInt(1),'),2)
  self.assertIn('nativeSpelling: row[2] == "1", rank: Int(row[1]) ?? -1))',(root/'ios/Shared/OfflineDictionary.swift').read_text(encoding='utf-8'))
  java=(root/'src/com/emili/adaptivekeyboard/MachineTranslation.java').read_text(encoding='utf-8');swift=(root/'ios/Shared/KeyboardTranslation.swift').read_text(encoding='utf-8')
  self.assertIn('return r.isEmpty() || r.equals(key(original)) || r.equals(key(input));',java);self.assertIn('return r.isEmpty || r == key(original) || r == key(input)',swift)
 def test_spelling_before_fold_sql(self):
  # Spelling before fold (docs/form-lemma-order-vectors.json, the shared contract): Android's lemma SQL run in SQLite
  # on the file's own inflections, with the app's rule (the typed spelling's lemmas when it has any), for every case.
  import sqlite3,re,json
  vectors=json.loads((root/'docs/form-lemma-order-vectors.json').read_text(encoding='utf-8'))
  store=(root/'src/com/emili/adaptivekeyboard/DictionaryStore.java').read_text(encoding='utf-8')
  sql=re.search(r'FORM_LEMMAS_SQL="([^"]+)"',store).group(1)
  self.assertIn('SELECT lemma, max(word=? COLLATE NOCASE) FROM inflections WHERE language=? AND folded=? GROUP BY lemma ORDER BY 2 DESC, lemma',sql)
  self.assertIn('SELECT 1 FROM direct_translations WHERE src_lang=? AND src_folded=? AND src_word=? COLLATE NOCASE LIMIT 1',store)
  db=sqlite3.connect(':memory:');db.execute('CREATE TABLE inflections(language,folded,word,lemma,pos)')
  db.executemany('INSERT INTO inflections VALUES(?,?,?,?,?)',[(r['language'],r['folded'],r['word'],r['lemma'],r['pos']) for r in vectors['inflections']])
  for case in vectors['cases']:
   rows=db.execute(sql,(case['typed'],case['language'],self.fold(case['typed']))).fetchall()
   exact=[lemma for lemma,flag in rows if flag==1]
   self.assertEqual(exact or [lemma for lemma,_ in rows],case['lemmas'],case)
  # iOS runs the same SQL (numbered parameters, language first) and filters the same way.
  ios=(root/'ios/Shared/OfflineDictionary.swift').read_text(encoding='utf-8')
  self.assertIn('static let formLemmasSQL = "SELECT lemma, max(word=?3 COLLATE NOCASE) FROM inflections WHERE language=?1 AND folded=?2 GROUP BY lemma ORDER BY 2 DESC, lemma LIMIT 12"',ios)
  self.assertIn('static let directSourceSQL = "SELECT 1 FROM direct_translations WHERE src_lang=? AND src_folded=? AND src_word=? COLLATE NOCASE LIMIT 1"',ios)
  ios_sql=ios.split('static let formLemmasSQL = "')[1].split('"')[0]
  for case in vectors['cases']:
   rows=db.execute(ios_sql,(case['language'],self.fold(case['typed']),case['typed'])).fetchall()
   exact=[lemma for lemma,flag in rows if flag==1]
   self.assertEqual(exact or [lemma for lemma,_ in rows],case['lemmas'],('ios',case))
 def fold(self,text):
  import unicodedata
  return ''.join(c for c in unicodedata.normalize('NFD',text.lower()) if not unicodedata.combining(c))
 def test_both_tutorials_use_the_signature_phrase(self):
  # Owner, 1 Dec 2026: "For the tutorial let's keep our signature phrase as the example".
  java=(root/'src/com/emili/adaptivekeyboard/TutorialTimeline.java').read_text(encoding='utf-8')
  swift=(root/'ios/Shared/TutorialTimeline.swift').read_text(encoding='utf-8')
  phrase=re.search(r'PHRASE="([^"]+)"',java).group(1);word=re.search(r'WORD="([^"]+)"',java).group(1)
  self.assertEqual(phrase,'Every word opens a new world');self.assertIn('static let phrase = "%s", word = "%s"'%(phrase,word),swift)
  fixture=json.loads((root/'tests/fixtures/tutorial-timeline.json').read_text(encoding='utf-8'));self.assertEqual(fixture['phrase'],phrase)
  screen=(root/'src/com/emili/adaptivekeyboard/TutorialScreen.java').read_text(encoding='utf-8')
  ios=(root/'ios/App/KeyboardTutorialController.swift').read_text(encoding='utf-8')
  self.assertIn('PHRASE=TutorialTimeline.PHRASE',screen);self.assertIn('TutorialTimeline.t(Int(position * 1000))',ios)
  for old in ('Hola mundo','Hello world','ES ▾'):self.assertNotIn(old,ios)
  self.assertIn('OwlTargets.order(',ios)
  packs=json.loads((root/'assets/ui-localizations.json').read_text(encoding='utf-8'))
  for code,pack in packs.items():self.assertTrue(pack.get(phrase),code);self.assertTrue(pack.get(word),code)
 def test_device_locale_picks_the_twelve_ui_languages(self):
  java=(root/'src/com/emili/adaptivekeyboard/UiText.java').read_text(encoding='utf-8')
  swift=(root/'ios/Shared/DeviceText.swift').read_text(encoding='utf-8')
  for code in ['ru','pl','nl','cs']:
   self.assertIn('"'+code+'"',java.split('static String language(')[1].split('}')[0],code)
   self.assertIn('"'+code+'"',swift.split('static func displayLanguage(')[1].split('return "en"')[0],code)
 def test_origin_notes_and_fallbacks(self):
  origins=json.loads((root/'assets/origins-localized.json').read_text(encoding='utf-8'))
  self.assertEqual(origins['aliases']['holanda'],'holland')
  self.assertEqual(len(origins['notes']['holland']),12)
  for key,note in origins['notes'].items():
   self.assertEqual(set(note),{'en','de','es','fr','it','hu','pt','tr','ru','pl','nl','cs'},key)
   self.assertTrue(all(text.strip() for text in note.values()),key)
   self.assertTrue(origins['sources'].get(key),key)
  for file in ['src/com/emili/adaptivekeyboard/UiText.java','ios/Shared/DeviceText.swift']:
   source=(root/file).read_text(encoding='utf-8')
   self.assertNotIn('This etymology is not yet available in your device language.',source)
   if file.endswith('.java'): self.assertIn('Original dictionary note (English)',source)
   else: self.assertNotIn('Original dictionary note (English)',source)
 def test_stories_are_scoped_to_the_words_history(self):
  origins=json.loads((root/'assets/origins-localized.json').read_text(encoding='utf-8'))
  aliases=origins['word_aliases']
  for word,key in [('es:paraiso','paradise'),('pt:paraiso','paradise'),('de:paradies','paradise'),('fr:poubelle','poubelle'),('tr:siluet','silhouette'),('es:asesino','assassin')]:
   self.assertEqual(aliases[word],key)
  for word in ['en:bin','de:mulleimer','tr:cennet','hu:gyilkos']:
   self.assertNotIn(word,aliases)
  self.assertTrue(all(key in origins['notes'] for key in aliases.values()))
 def test_decel_notes_are_spanish_only_and_cite_both_references(self):
  origins=json.loads((root/'assets/origins-localized.json').read_text(encoding='utf-8'))
  for word in ['aceite','aguacate','ajedrez','alcalde','almohada','canoa','hamaca','tomate']:
   key=origins['word_aliases']['es:'+word]
   self.assertEqual([alias for alias,target in origins['word_aliases'].items() if target==key],['es:'+word])
   self.assertNotIn(key,origins['aliases'].values())
   self.assertIn('https://etimologias.dechile.net/?'+word,origins['sources'][key])
   self.assertIn('https://dle.rae.es/'+word,origins['sources'][key])
 def test_romance_pilot_covers_all_three_lookup_languages(self):
  origins=json.loads((root/'assets/origins-localized.json').read_text(encoding='utf-8'))
  aliases=origins['word_aliases']
  pilot={key for key in origins['notes'] if key.startswith('romance-')}
  self.assertEqual(len(pilot),20)
  for key in pilot:
   scoped={alias for alias,target in aliases.items() if target==key}
   self.assertEqual({alias.split(':')[0] for alias in scoped},{'es','fr','it'},key)
   self.assertEqual(len(scoped),4 if key=='romance-ojo' else 3,key)
   self.assertNotIn(key,origins['aliases'].values())
   self.assertEqual(len(origins['sources'][key]),4,key)
  for words in [('es:agua','fr:eau','it:acqua'),('es:padre','fr:pere','it:padre'),('es:ojo','fr:œil','fr:oeil','it:occhio')]:
   self.assertEqual({aliases[word] for word in words},{'romance-'+words[0][3:]})
 def test_removed_google_activity_and_clean_origin_panel(self):
  self.assertNotIn('GoogleTranslateActivity',(root/'AndroidManifest.xml').read_text())
  self.assertFalse((root/'src/com/emili/adaptivekeyboard/GoogleTranslateActivity.java').exists())
  source=(root/'src/com/emili/adaptivekeyboard/AdaptiveIme.java').read_text(encoding='utf-8')
  self.assertNotIn('openGoogle',source)
  self.assertNotIn('source==null?"?"',source)
  self.assertNotIn('Read source',source)
 def test_swift_helpers_are_unique(self):
  source=(root/'ios/Shared/OfflineDictionary.swift').read_text(encoding='utf-8')
  self.assertEqual(source.count('func containsAny('),1)
  self.assertEqual(source.count('func languageOf('),1)
if __name__=='__main__':unittest.main()
