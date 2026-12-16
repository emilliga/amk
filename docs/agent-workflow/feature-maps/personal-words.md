# Personal words and automatic learning

Words the user saves, and (P6 item 6) words AMK learns after the user types them three times.

## Sub-features
- `manual-words`: add, edit and delete words, with an optional English meaning. Android groups them into named personal languages (`PersonalVocabulary`, `PersonalWordsActivity`). iOS keeps one "Personal dictionary" (`AMKPreferences.personal`, `PersonalWordsController` in the app, and the keyboard's own list).
- `auto-learn` (*P6 item 6, implemented 25 Nov 2026 on `claude/p6-auto-learn-words`*): a word no installed dictionary knows, typed key by key and ended by a space, punctuation or return, counts once the user moves on. The third use saves it as a personal word marked "learned".
  - **Never counted:** tapped suggestions, corrections or translations; tokens with digits, `@`, `/` or dots (emails, URLs, `v2beta`); single letters; words the user deleted right after typing them.
  - **Never in private fields:** passwords, incognito (no personalized learning), URLs and email addresses. Android uses `TypingPolicy.wordLearning`; iOS uses `EgressPolicy.fieldAllowed`.
  - **Storage:** counts stay on the device, capped at 500 words with the least recently used evicted. Android stores them in `personal_vocabulary` prefs under `word_counts`; iOS stores them in the `word-counts` preference. Deleting a word, or its language, resets its count.
  - **Where learned words go.** Android: the first enabled personal language; if there is none, a "Learned words" list it creates. iOS: the single personal dictionary.
  - **Switch:** "Learn new words automatically (after 3 uses)", on by default. It is on Android's personal-words screen and in the iOS app's "Add your own words" screen. Turning it off forgets the pending counts.
  - **Code:** `WordLearner.java` and `ios/Shared/WordLearner.swift` share the same rules. They are fed by `AdaptiveIme.learnBeforeKey` and `KeyboardViewController.learnBeforeInsert`. Tests: `tests/WordLearnerTest.java` and `AMKCoreTests.testWordLearner*` / `testLearnedWordsPreferencesAndPrivateFields`.

## How to get to it (user POV)
Android: AMK app → Your own languages. iOS: AMK app → Favorites → Add your own words. To learn a word, type an invented word such as `zorbix` followed by a space three times in a plain text field, then open the list.

## Driving it
**Android:** in a new Keep note, type `zorbix ` and then a second word, three times → open Your own languages → `zorbix · learned` is listed. Delete it → type it twice → it is not back yet. Repeat in Chrome's address bar and in an incognito tab: nothing is learned.

**iOS:** the same flow in Notes and in a Safari private tab. The app's switch has the accessibility ID `amk-learn-words`.

**Proof:** screenshots of the list before and after, and of the switch.

## Gotchas
- Android: if the personal-words screen is open while the keyboard learns a word (for example while typing in its own dialog), saving that screen keeps its older copy of the list. Reopening the screen shows learned words.
- Android personal languages have no dictionary language, so learned words cannot follow the detected language (item 3). They go into the first enabled personal language.
- A word counts only after the user moves on (the next word, or leaving the field), so the third use is saved when the user types the following word.
