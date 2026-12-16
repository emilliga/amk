Current Android release: **1.0.0-rc29 (code 34)**. Color settings adds a fourth, linked brightness slider matching iOS. See [rc29 behavior, checks and delivery](docs/android-rc29.md).


## Android rc16 preview — 28 October 2026

The keyboard now uses a right-aligned gear, a taller three-tab settings panel, rounded favorite stars and an etymology view that replaces the keys. Main setup uses a single scroll, larger language names, monochrome keyboard previews and an Improvements suggestion form that opens the user's mail app. Undo and redundant menu disclosures are removed. Full changes, build instructions and phone test checklist: [Android rc16 notes](docs/android-rc16.md).

## Android rc15 preview — 28 October 2026

Build the complete Android preview with `scripts/build-android-preview.ps1 -Sdk '<SDK path>' -Jdk '<JDK path>'`. This runs the JVM gate and packages the on-device dictionary translation client through the pinned Gradle wrapper. The installer is `build/AMK-1.0.0-rc29-local-test.apk`. Supply the existing local test keystore at `build/alpha.keystore` to update rc14 Preview; signing keys stay outside Git. The older `scripts/build.ps1 -Preview` produces a **core-test** APK without the ML Kit client and is only a development fallback.

Android automatic dictionary explanations use Google Translate on the device through ML Kit. Connect to Wi-Fi once for the phone-language model; downloaded models work offline. Android rc20 also translates missing word equivalents and explicitly requested phrases locally. Typed text is not sent to a remote translation server. Google may receive SDK performance/use metrics; see the bundled privacy information and [ML Kit privacy](https://developers.google.com/ml-kit/terms). Google Translate attribution is in Dictionary sources and licenses. [Translation documentation](https://cloud.google.com/translate). English source text remains labeled while models are unavailable. Editorial localized notes work immediately. Details, checks and phone test steps: [Android rc15 notes](docs/android-rc15.md).

## RC13 Android preview — 21 October 2026

Language checkboxes now download/remove dictionaries directly. Chinese, Japanese
and Hindi are hidden from Android selection while their full library is retained.
Customize keyboard adds background, letter and button colours with a palette,
brightness, hex input and a preview. Downloads gain retry/resume and a verified
alternate GitHub address. See [RC13 testing and build](docs/android-rc13.md).
Use `scripts/build-android-preview.ps1` with SDK/JDK paths for a preview APK (package `com.emili.adaptivekeyboard.preview`, shown as "AMK" since rc47) that
installs alongside the current Play app. iOS remains at its existing RC12 source.

## RC12 upgrade — 20 October 2026

RC12 adds individual language downloads, English contraction candidates,
Hungarian accent restoration, and Simplified/Traditional Chinese, Japanese
Kanji/Hiragana/Katakana and Hindi word candidates with Latin readings. Downloads
are SHA-256 verified; installed packs work offline. iOS downloads require Allow
Full Access, which may be disabled after installation. See
[Network use](#network-use) for what may leave the device.

The legacy dictionary chunks remain as reproducible source data; Android and iOS
distributions exclude them. See [RC12 behavior and limits](docs/android-rc12.md)
and [current handover](docs/handover/README.md) for verified release status. Historical
release descriptions below describe their original bundled-data releases.

# AMK — Adaptive Multilingual Keyboard

## Android 1.0.0-rc7 and iOS RC7 source candidate

RC7 is available to selected internal testers on Google Play. It links to the
[public privacy policy](https://emilliga.github.io/amk-language-packs/privacy.html). Public
production is not approved. See [current Play handover](docs/android-rc7.md).

RC5 adds the signed Play App Bundle pipeline, Android 16 secondary-screen insets,
in-app privacy information and safe conversational-data publication. See
[RC5 release preparation](docs/android-rc5.md) and [store listing](docs/play-store-listing.md).
RC5 preparation was followed by the RC6 internal release; public production remains pending.

Android RC4 adds automatic suggestion spacing, immediate punctuation cleanup,
Undo, conversational defaults/phrases, retained meanings and local tester reports.
See [Android tester update](docs/android-rc4.md) for behavior, review-table export
and acceptance tests. The source-derived review table has no native-speaker
approvals; iOS development is deferred until Android is settled.

AMK provides an offline Latin QWERTY keyboard for Spanish, English, German,
French, Italian, Hungarian, Portuguese and Turkish. First use selects the phone's
default language (English if unsupported); saved choices are preserved. Language
choices save immediately and names are sorted in the device language. Choose languages with checkboxes and
choose White, Black or Grey appearance. The icon is a white Egyptian eye on teal.

- Swipe the suggestion strip for up to 40 matching words. Unaccented prefixes
  match accented spellings; suggestions always match the typed prefix.
- Complete a word or select a suggestion to see the original, then translations
  in the enabled languages. Each word has its language underneath. Tap a
  translation to replace the original; start typing again to return to suggestions.
- Tap the original to choose another meaning. Translations share a source entry's
  explicitly labeled sense; missing equivalents remain unavailable. These are
  dictionary word senses, not automatic sentence translation.
- Sentence beginnings and translated replacements capitalize automatically.
  Known names, countries, cities and German nouns retain their dictionary casing.
  Ambiguous common-word/name spellings remain choices; the library is finite.
- Save unknown words or names explicitly in a personal language you name yourself.
  AMK keeps no passive typing history. URLs/email identifiers preserve normal casing.
- Tap the theme-colored smile key for nine categories with 3,773 Unicode 15.1 emoji in one continuous
  scrolling panel, with larger emojis and no individual tiles. Hold backspace for repeated deletion.
  Combined emoji are removed as a unit. Hold letters for available accents.
- Hold a word to read its etymology when a sourced origin note is available.
  Word origins, offline translations and automatic capitals are core keyboard
  behavior and have no menu switches. Idle suggestions stay blank.

The library has **1,718,930 word forms, 161,114 translation sense groups and
474,802 sourced origin notes**. French has **127,875 translation terms**.
English Wiktionary data extracted by Kaikki/Wiktextract provide explicit senses,
native spelling and origins; subtitle frequencies rank suggestions and alternatives. The supplied master
logo is preserved byte for byte; launcher exports are resized without redesign.
Informal language and regional alternatives are retained with available usage notes.
Community and extraction errors remain possible; see
[data sources and validation](docs/dictionary-research.md).

Local suggestions work in ordinary text fields, including apps that ask for no
personalization; passwords and non-text fields remain excluded. Android's own
keyboard selector remains outside AMK's keys.

## Network use

AMK works offline; it uses the Internet only for downloads and features you turn on.

There is one app version (owner decision D3, 25 November 2026). It requests the
`INTERNET` and `ACCESS_NETWORK_STATE` permissions (`AndroidManifest.xml`), and
guardrails G1, G2 and G2b keep every network call site and endpoint reviewed. The
rule (owner egress decision D1) is
that only text the user explicitly asks to translate or look up may leave the
device. Nothing is sent while typing or for suggestions. The permitted network uses
are:

- **Language packs and translation models.** Dictionary packs come from the
  `amk-language-packs` GitHub releases and are SHA-256 verified. Android's on-device
  ML Kit translation downloads its models from Google. No typed text is sent.
- **Online word notes (Kaikki.org).** These are off by default and turned on with
  **Online word notes** in settings. They send only the single word whose meaning
  or origin the user opens. They never run in password, private (incognito),
  email or web-address fields. Panels using them name Kaikki.org as the source.
- **iOS online translation (Google Cloud Translation).** This is off by default
  and needs Allow Full Access plus **Allow online translation**. It sends only the
  phrase the user chooses to translate, or a dictionary note, through the AMK
  gateway, and shows the Google badge. It never runs in password, email,
  web-address, number or personal-data fields.

Decision D2 names Google Cloud Translation as the only text provider and excludes
DeepSeek's hosted API. The gateway enforces this with an allow-list in
`services/phrase-translation/providers.mjs`. See the
[egress decision memo](docs/egress-decision.md) and
[guardrails](docs/agent-workflow/guardrails.md).

This is an **unreviewed internal release candidate for device testing**. Public production is not approved.
The local test APK uses the existing development key for in-place upgrades. Google Play uses separate signing; see the current handover before moving a sideload with saved vocabulary to Play.
iOS RC7 updates the keyboard source and includes a portable [Mac handoff](README-MAC.md); Xcode compilation and iPhone testing are still required;
there is no signed IPA. See [installation/testing](docs/phone-testing.md),
[iOS build instructions](ios/README.md) and [launch gates](docs/launch-readiness.md).

## Translation quality

RC3 corrects an erroneous hola→Coptic link in the pinned source and adds native
grammatical evidence to sense selection. The whole-library audit prioritizes
suspect common-word links for review; it does not certify semantic accuracy.
The versioned review ledger distinguishes source checks from native-speaker
approval. See [validation and incident analysis](docs/translation-validation.md)
and [audit summary](docs/translation-audit.json).

## Language identity, forms and interface

Recognized completed words retain their detected abbreviation, including EN for
only. Native dictionary spellings shared between languages show both labels,
such as Holanda (ES / PT); subtitle occurrence alone is not native-language proof.
Unknown words no longer display a question mark or an invented language.
Common English contractions support straight and curly apostrophes, including
I'll, I'd and we'll. Their expansion or translation is not guessed.

Simple dictionary-supplied adjective gender and noun/adjective plural forms can
resolve through their lemma: merveilleuse → merveilleux. Where the target has a
sourced matching Romance adjective form, AMK uses it. Verb tenses, comparisons,
possessive and case changes are excluded from this fallback. Missing forms remain
finite coverage; no automatic suffix rules invent translations.

Menus follow the device language for the eight supported languages, with English
fallback elsewhere. Origin panels contain only the note. Credits remain in the
separate dictionary licenses screen. English notes retain the source text;
localized notes currently cover the Holland/Holanda family only. Other notes in
non-English device languages show a localized unavailable message. There is no
download or machine-translation service. Catalog translations and localized notes
still need native-speaker review before launch.

## Build and reproduce

Use JDK 17 and Android SDK platform 36/build-tools 36.0.0, then run
`scripts/build.ps1 -Sdk '<SDK path>' -Jdk '<JDK path>'` in PowerShell.
It runs JVM checks, compiles Android sources/resources and verifies the signed
`build/AMK-1.0.0-rc4.apk`, including SHA-256/size checks for every packaged asset.
To check an existing APK, run `scripts/verify-apk.ps1 -Apk <APK path>`. The ignored development
key must be retained for test updates and must not be used for public distribution.

The versioned data are one gzip stream split into 8 assets, each at most 32 MiB.
They occupy 260,285,106 bytes compressed and 912,728,064 bytes unpacked. The
keyboard streams them into private storage and validates the database SHA-256.
Allow roughly 2 GB free space for installation/first-use upgrades and test actual
storage/startup on phones. Cached data are keyed by the content hash.

Turkish adds 112,754 word forms, 50,165 translation terms and native dotted/dotless
I handling. Existing users can enable Turkish in Setup without changing their
other selected languages. Frequent literal words outrank obscure accent variants;
common accent restorations remain available. Letter keys show press previews.
Shift uses a filled arrow; enter/backspace symbols and key widths are enlarged.

With Python 3.12, first run `scripts/download-turkish-frequency.py <external-frequency-cache>`, then run `scripts/download-lexicon.py <external-source-cache>` then
`scripts/build-lexicon.py <external-source-cache> <external-frequency-cache>`.
Then run `scripts/audit-translations.py <external-source-cache> --apply` and
`scripts/extend-word-forms.py <external-source-cache>`, in that order, then regenerate
the iOS project with `scripts/generate-ios-project.py`.
The historical frequency downloader is `scripts/download-dictionaries.py`; its
FreeDict downloads are not used by the new library. Source hashes/snapshots and
data counts are in `docs/lexicon-sources.json` and `docs/lexicon-manifest.json`.
Keep caches outside Git. Licenses and attribution are in `assets/licenses`.

## License

AMK's source code is licensed under the [Apache License 2.0](LICENSE). Dictionary data and language packs are CC BY-SA 4.0, documentation is CC BY 4.0, and third-party parts keep their own licences: see [LICENSING.md](LICENSING.md). Contributions are welcome; see [CONTRIBUTING.md](CONTRIBUTING.md).
Run `tests/lexicon_model_test.py` and `tests/dictionary_test.py` for source-sense
and packaged database checks. Structural iOS checks require the pinned packages
in `tests/ios-qa-requirements.txt`; these are not an Xcode build.

The concept below describes the intended direction. Model training, federated
learning, automatic correction, and phone performance claims have not been
implemented or validated in this alpha.
Concept by Emilio De Alba — An intelligent keyboard that automatically detects and adapts to the language being typed.

<p align="center">
  <img src="https://img.shields.io/badge/License-Apache%202.0-blue.svg" alt="License: Apache 2.0">
  <img src="https://img.shields.io/badge/Project-Innovation-blue.svg" alt="Project Type">
  <img src="https://img.shields.io/badge/Status-Concept%20Stage-yellow.svg" alt="Project Status">
</p>

<h1 align="center"> Adaptive Multilingual Keyboard</h1>
<p align="center">
  <i>Concept by <b>Emilio De Alba</b> — November 2025</i><br>
  <b>A smart keyboard that automatically detects and adapts to the language you're typing.</b>
</p>

---


Adaptive Multilingual Keyboard

Concept by Emilio De Alba – November 2025

💡 Overview

Typing in multiple languages is a daily struggle for bilingual and multilingual users.
Current smartphone keyboards require manual switching or fail to handle mixed-language sentences gracefully.

This project introduces a smart keyboard that automatically detects the language you’re typing and adapts instantly — no switching needed.

🔍 Problem

Constant manual switching between keyboards.

Incorrect autocorrections when using mixed languages.

Poor user experience for international users, students, and travelers.

💡 Solution

The Adaptive Multilingual Keyboard uses lightweight on-device AI to:

Detect the current typing language in real time.

Switch word predictions, autocorrect, and layout dynamically.

Support true code-switching (e.g., “Hola dude, cómo estás?”).

Operate fully offline for privacy and speed.

⚙️ Technical Concept

Token-level language detection using a compact ML model (fastText or DistilBERT).

Context-aware adaptation at the phrase level.

Federated learning for personalization without sharing private data.

Modular structure for Android InputMethodService integration.

🔒 Privacy

100% local processing by default.

GDPR-compliant design.

No cloud uploads unless the user opts in.

🌍 Target Users

Multilingual professionals, students, and travelers.

People who switch between languages daily.

🚀 Next Steps

Build a prototype using Android’s InputMethodService.

Train or fine-tune a lightweight multilingual model for detection.

Publish alpha for testers.

Seek partnerships or open collaboration.

✍️ Authored by Emilio De Alba
📅 Published November 2025
🔗 Feel free to share or collaborate with credit.

🤝 Collaboration

Interested in helping build this?
Feel free to open an Issue, start a Discussion, or contact me on LinkedIn
https://www.linkedin.com/in/emilio-gabriel-de-alba-aguado-610a59132/?skipRedirect=true
.
