# Current checkpoint — 2 November 2026

Current status, completed product-page work, tester-access troubleshooting and
remaining release gates: [release completion audit](release-completion-2026-11-02.md).
Android rc17 is active on closed Alpha (8 opted in; production access locked).
iOS build 30 remains Waiting for Review. Hosted support/privacy and listing text
have been updated; device acceptance and linguistic review remain pending.
Older build instructions, storage/network claims and statuses below are historical.

---

# RC7 acceptance additions

Install RC7 as an update using the development-signed test APK if retaining a
previous sideload's personal words/settings. Play installations have a different
signer; do not uninstall wanted local vocabulary to work around this.

- Rapidly type the first two letters of a sentence, allowing the second finger
  to touch down before the first finger lifts. Repeat after punctuation/newline,
  with Shift tapped on/off, and with Caps Lock. Both letters must appear once,
  with correct case, without waiting between taps. Repeat across several apps.
- Confirm accent holds, previews, held deletion, numeric and symbol layouts still
  behave correctly in portrait/landscape and all three themes.
- Open each of nine emoji categories, scroll quickly through the entire catalog,
  jump between categories, close/reopen and insert entries from recycled rows.
  Check labels match the inserted emoji and there is no opening/scrolling freeze.
- Try flags, skin tones, professions, families and keycaps; one backspace should
  delete the complete sequence. Newer emoji require device font support: verify
  actual glyphs on the oldest supported phones and record missing-glyph boxes.

RC7 has build/core-test evidence, but no completed phone acceptance run yet.

---

RC4 Android acceptance additions: see [android-rc4.md](android-rc4.md).

# AMK 1.0.0-rc3 phone test

This Android alpha supports Android 8.0 and newer, eight confirmed Latin-script languages, 1,718,930 word forms including conversational vocabulary, offline dictionary translations, personal languages, and three keyboard themes. Vocabulary and translation coverage are finite.

## Install and activate

1. Download `AMK-1.0.0-rc3.apk` to your Android phone and open it. It uses the same signing key as earlier versions, so install it as an update without uninstalling to retain your settings. If Android asks, allow installation from the source you used to open the APK. The download is about 257 MB; the new dictionary needs about 913 MB of private storage. Allow roughly 2 GB free space during installation and first-use upgrades. AMK removes the old generated dictionary after successfully opening the new one. Saved personal words are retained.
2. Open **AMK**. Check only the languages you want and tap **Confirm languages**. There are no proficiency menus. Existing selected languages are retained.
3. Tap **Open keyboard settings**, enable **AMK**, and return to the app. Android displays a standard keyboard trust warning. This build has no internet permission and does not store typed text.
4. Tap **Choose AMK** and select it.
5. Test in messaging, notes, email, and a browser text field. Setup now goes directly from preferences to Offline by design. It works where an app accepts Android's system keyboard; custom keypads may use their own input controls.

Use Android's keyboard selector to return to your usual keyboard. AMK has no duplicate switch key. To remove the alpha, choose your usual keyboard and uninstall AMK. Uninstalling deletes your saved personal words.

## Typing checks

- Type prefixes in each enabled language, including informal words such as English `gonna`, Spanish `tío`, French `salut`, Italian `ciao`, Hungarian `szia`, and Portuguese `cara`. Tap a suggestion to replace the current prefix; it does not add a space automatically.
- Type `mes` in an empty field with all eight languages enabled. The strip should show matching suggestions, including `message`, and no translation such as `menstruation`. Typing a dictionary headword such as `mo` must also stay in suggestion mode until completion.
- Select a suggested word, or finish typing with a space/punctuation. Translations should appear automatically: original word and language first, followed by translated words with abbreviations underneath. Swipe horizontally for other selected languages. Tap the original word for alternate meanings; tap a translated word to replace the original in the text, preserving trailing spaces/punctuation. Tap the original to choose another sense; available origin panels include translation alternatives. Start the next word and verify that suggestions return. Translations change text only when you tap one; a dash means no dictionary entry.
- Select a single word already in the text to look up its translations. Select several words or focus a password field and verify that no word translation is shown.
- Type a mixed-language sentence. Suggestions consider recent sample words across every enabled language. They never automatically replace text.
- Hold **a, e, i, o, u, n, c, s, y** to see applicable accent variants, then tap a character. Try ñ, ő, ű, ß, ç, and ã. Only variants for enabled languages appear.
- Tap Shift for one uppercase character. Hold Shift to toggle caps lock.
- Test space, backspace, symbols, enter, selected-text replacement, and cursor movement. Suggestions pause in the middle of a word.
- Tap backspace once: it should erase once. Hold it: deletion should repeat after a short delay and stop on release, sliding off the key, hiding the keyboard or changing fields. Test deleting a selected range and an emoji as well.
- Verify the strip is above the language-abbreviation and Setup row, which contains no Offline, Words, Translate or +Word controls. Check that Android's hide/switch buttons remain below the keys and do not overlap 123 or the period. Test portrait, landscape, gesture navigation and three-button navigation.
- Test the numeric and password fields. Numeric fields should show a number keypad; passwords should show no word suggestions.
- Disable a language in setup, confirm, and reopen a text field. Its vocabulary and accent variants should be excluded.
- In setup, choose **Black** or **Grey**, then reopen a text field. Black should have a black background, dark grey keys, and white characters; Grey should have a grey background and lighter grey keys with white characters.
- Open **Your own languages and words**, create a name such as **Emilio’s words**, and save a word with an optional English meaning. Enable the personal language and test its prefix. Use the personal-word editor to save known words too. Test editing, renaming, disabling, deleting and persistence. Resetting built-in language settings should not erase personal vocabularies.
- Close and reopen the app to verify that your settings and personal words persist.

- Type `cafe`, `koszonom` and `obrigado` with the matching languages enabled; check accent suggestions such as café and köszönöm. Accent-insensitive matching remains literal-prefix matching.
- Finish a made-up word such as `zorbelflix`. Tap the personal-language save option, name the language, save explicitly, and check that the new word is suggested. Existing words in a disabled built-in language must not be falsely offered as unknown.
- After a translation appears, move the cursor into another word before tapping; verify stale text is not replaced. Check replacement of a selected single word and preservation of spaces, punctuation and emoji.

## Version 0.5 checks

- Confirm the launcher label and Android keyboard selector say AMK. The white eye on teal should fill the circular launcher background with no white border; check other launcher masks and Android themed-icon mode as well.
- In a fresh Notes or Gmail message body, type a sentence: the first letter should be uppercase. After a period (also !, ?, or a newline), the next letter should be uppercase, including without a space. Mid-sentence typing stays lowercase. Tap Shift to deliberately override one letter; hold Shift for caps lock. Email addresses and URL fields do not force capitals.
- Test Chrome search/ordinary web text fields, Maps search, Gmail subject/body and recipient entry. Local dictionary suggestions should work for text fields with no-suggestion/no-learning flags. Check Chrome incognito too: suggestions stay local and passive history remains absent. Password, visible-password, web-password and numeric-password fields must still suppress word suggestions.
- Repeat held-backspace tests near sentence boundaries to verify shift-state updates do not interrupt deletion.

## Release candidate acceptance checks

- Allow roughly 2 GB free space for installation/first-use upgrades. Wait for the
  new library to finish its first private extraction. Check startup latency, typing
  responsiveness and storage on the phone; desktop database timings do not prove
  these. If the library is unavailable, free storage and restart the keyboard.
- Type `mes` and swipe for more than three prefix matches (up to 40). No
  nonmatching menstruation completion should appear. With no active word, the
  strip should stay blank without the old accent instruction.
- Finish `roundabout` and inspect the traffic meaning: ES rotonda, FR rond-point,
  DE Kreisverkehr, IT rotonda, HU körforgalom, PT rotunda. Tap the original and
  choose a playground/other sense; equivalents must change together. Check bank
  (financial vs river bank), light (illumination vs weight) and coffee (drink vs
  beans). Regional alternatives should carry source usage notes where available.
- At field start and after a period, translate into another language: capitalization
  should remain correct. Mid-sentence, translate German Kaffee into English coffee
  or English I into Spanish yo: source capitals should not leak into the target.
  Check proper targets such as Paris and native German nouns. Test selected-word
  replacement, hyphenated rond-point and suffix spaces/punctuation/emoji.
- Try countries/cities/personal names present in the selected dictionaries. Choose
  uppercase proper spelling when a lower-case common-word spelling also exists.
  Save an absent name with its intended casing in a named personal vocabulary.
  Automatic sentence/name capitals can be disabled in Setup for deliberate casing.
- Tap ☺ and try each of nine emoji categories. Insert flags, skin-tone emoji,
  families and keycaps; single backspace should delete each combined emoji whole.
  Hold deletion and release/slide away; verify it stops in the emoji panel too.
- Hold words such as robot to read the sourced origin, then
  return to typing. Test the Setup toggle, words without an origin note and missing
  origins. Holding a word without an origin note should show no popup.
- Repeat layout and held-delete checks in Chrome, Maps, Gmail, Notes and messaging
  apps, all three appearances, small screens and landscape. Password suggestions
  stay suppressed. Confirm settings and personal words survive this APK update.

These checks are pending on a physical phone. Record language, exact text, cursor
position, chosen sense, app/Android version and screenshot for any failure.

## Feedback

Record your phone model, Android version, app being used, steps to reproduce, and expected versus actual result. Use invented example text when reporting a problem. Avoid sharing passwords or personal conversations.

Known gaps: vocabulary is not exhaustive; subtitle word lists may contain names, unusual spellings and offensive terms; dictionary translations can mix senses when bridged through English and do not cover every slang expression or inflected form. There is no trained language detector, automatic correction, next-word model, learning explanation, swipe typing. The iOS source prototype is documented in ../ios/README.md and requires Mac/Xcode validation. This update still needs real-device testing.

## RC2 refinement checks

- Enable Turkish (TR) in Setup; existing selections/personal words should persist.
  Try merhaba, teşekkür, güneş, ışık, İstanbul and Türkiye. ASCII isik/tesekkur/gunes
  should match Turkish letters; hold c/g/i/o/s/u for ç/ğ/ı/İ/ö/ş/ü. Translate hello,
  coffee and water to Turkish. At sentence start Turkish iyi must become İyi. With only Turkish selected, shifted i should type İ and shifted ı should type I.
- Type Hola: the ordinary Spanish greeting should lead; much rarer holá/holà
  variants should not crowd the bar. Type an explicit accent to retain that choice.
  Repeat cafe/koszonom to ensure useful accented completions remain available.
- The bar shows only word and language abbreviation: no asterisk or definition.
  Tap the original for meanings; hold a word only opens an available etymology.
- Check the exact supplied eye logo is complete under circular launcher masking.
  Smile/shift/enter/backspace use the key's symbol color in White/Black/Grey;
  shift is filled and enter/backspace are larger. Press letters to see previews;
  previews must disappear on release/cancel, accent hold, keyboard switch or hide.
- Emoji cells are larger and have no individual tiles/shadows. Scroll through all
  nine categories in one panel and use category shortcuts. Insert an emoji without
  the panel jumping back to the start. Check ABC, enter and held deletion.

## RC3 translation regression

Type hola/Hola, complete it and check the greeting: English hello, French bonjour and appropriate greetings in the other selected languages. Coptic/Koptisch must never appear for Spanish hola. Select a word or tap a suggestion and repeat. Look up Coptic separately: legitimate Coptic-language equivalents must remain. Check choosing alternate senses for bank/light/roundabout. First use installs a newly hashed dictionary while retaining personal settings/words.

## RC3 language and form regressions

- Finish `only`: the original must show EN. Try a normal word with no personal
  meaning saved, and a personal word with a saved English meaning; their source
  labels must remain correct. An unknown word must not be assigned a fake language.
- Type/select `Holanda`: verify ES / PT on its chip; confirm each translation still
  replaces the original correctly. Subtitle-only occurrence must not add EN.
- Type `I'll`, `I'd`, `we'll`, and versions using curly apostrophes. Verify matching,
  persistence of the apostrophe and capital I, also in the middle of a sentence.
- Complete French `merveilleuse`; verify its adjective meaning and sourced target
  forms. Comparatives, possessives, verb tense and grammatical cases must not be
  silently reduced to unrelated base-form translations.
- Switch the device language between the eight supported languages and reopen
  AMK/Setup. Check menus, language names, personal-word dialogs and origin panels.
  English is the fallback for other device languages. Long-press Holanda in a
  supported device language; only the localized origin note should appear.
  Other non-English origin notes currently show a localized availability message.
- Confirm there is no Google Translate action and no extra source/save buttons
  in origin panels. Dictionary credits must remain available in Setup.
