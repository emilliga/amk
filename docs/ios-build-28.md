# iOS build 28 — emoji search and word forms

- Added the Egyptian eye 𓂀 before Adaptive Multilingual Keyboard in the main
  menu, immediately after the localized Your languages. One keyboard. heading.

- Added an emoji search bar and a query keyboard. Letters, spaces, accents and
  held deletion edit only the local query. Tapping a result inserts the emoji
  into the host app. Cancel returns to categories; recent emoji remain available.
  Unicode CLDR 46 names/keywords support all eight AMK languages offline.
  Search replaces the suggestion/settings rows, leaving usable result rows in
  landscape. The normal emoji grid also retains room below its headings.
- Added a bundled photograph sense with its existing source sense ID and
  equivalents. Exported attested noun plurals from the verified language packs.
  Hungarian plural accusatives such as fotókat resolve through verified fotók
  to fotó, giving fotografías / photographs. Installed-pack lookup uses the same
  bounded case-ending resolution. Exact dictionary terms retain precedence.
  Unknown forms remain unknown. This is dictionary word lookup, not sentence
  translation; unsupported grammatical forms still have finite coverage.
- Added eight-language editorial etymology for Spanish etimología, the exact
  word in the screenshot, with historical references in origins-localized.json.
  Build 27's automatic model translation and readable English source fallback
  remain; dictionary content is never replaced by preparation instructions.
- Added an independent continuous rounded background inside AMK's input view.
  Both upper corners use a 20 pt radius, including the suggestion area.

The gray area above AMK also appears in the native simulator test host, so the
earlier WhatsApp-only explanation was too narrow. AMK's rounded root is visible
below the surrounding system/host chrome. Removal or coverage of that gray area
remains unresolved; no private host view access is used. Physical WhatsApp
appearance remains a device check.

Validation: local syntax/project/plists, generated catalog parity, data regression
tests and dictionary pack checks. On source 781b6a7, all 38 native unit tests and
all three UI tests passed; Xcode reported TEST SUCCEEDED. Signed archive/export
and Apple validation/upload succeeded. Apple receipt
6223bc28-fdeb-4863-a309-6eebccb4bd7a confirms version 28 / 1.0.0. Processing
completed with VALID state and usesNonExemptEncryption=false. Assigned to the
existing AMK RC12 Internal group and verified membership by read-back;
internalBuildState=IN_BETA_TESTING, autoNotifyEnabled=true. Available in TestFlight
to the existing internal testers; no external beta or public release submitted.
New UI checks verify emoji query editing does not change the message and selecting
a result inserts only the emoji. New unit checks cover eight-language search,
offline and installed-pack Hungarian case/plural lookup, unknown words, and the
reported etymology's immediate localized text.

Native previews in ios-build-28-previews/ were captured on the preceding app
source 3c717d6. The release source changes only that run's test fixture and notes;
the app UI is identical. Eye placement, rounded AMK corners and readable source
etymology were visually inspected. Next upload number reserved: 29.

Device checks: open Spanish Etimología without setup; open fotókat with HU/ES/EN;
search corazón / szív; query deletion; result insertion; categories/recents/Cancel;
portrait/landscape and WhatsApp rounded corners. General machine-translated
etymologies still depend on iOS 18+ and supported Apple models.
