# iOS build 29 — conversational meanings and keyboard setup

Available in TestFlight to the existing AMK RC12 Internal group. Apple build 29
is VALID; verified group membership and IN_BETA_TESTING with automatic tester
notifications enabled. No public release or external beta submission.

- The keyboard settings affordance is now an SF Symbols gear, with its localized
  accessibility label and existing settings action retained.
- Fixed the installed-pack ranking path: imported dictionary priorities could
  put the mealtime-prayer meaning of Spanish gracias ahead of thanking someone.
  Source-checked conversational senses now receive precedence over imported
  homographs. This covers all nine reviewed everyday senses, including greetings,
  thanks, requests and farewells. Explicitly selected alternate meanings still win.
  Gracias defaults to thank you / danke / merci / köszönöm / grazie / obrigado(a)
  / teşekkürler with the corresponding enabled languages.
- Photograph translations prefer standard Turkish fotoğraf over the imported
  alternative yaçın, including when the full packs are installed. The yaçın
  history explains the source limitation instead of inventing an ancient root.
- Exported etymologies for all terms in the bounded offline sense bundle:
  7,194 language-specific origins across all eight available iOS languages.
  The generated bundle is about 3 MB. Full dictionary downloads remain unchanged.
  Added expanded editorial histories in all eight display languages for Karotte,
  gracias, the photograph family and the documented limitation for yaçın.
  Karotte now includes the older Dutch route and distinguishes hypotheses from
  established history. Sources are recorded in assets/origins-localized.json.
- Installed inflected nouns, verbs and adjectives can resolve their attested
  dictionary lemma's history, with cycle detection and a four-link bound.
  Editorial lemma histories retain their immediate localized text in details.
- Embedded Languages and Appearance settings use a transparent child surface
  over the keyboard's selected background, with matching readable controls and
  labels. AMK's root surface is opaque in its theme rather than clear.

The surrounding gray band remains unresolved. Apple's extension API limits AMK
to its primary input view; this update fills AMK-owned transparency but cannot
guarantee removal or coverage of iOS/host chrome outside that view. No private
view hierarchy access or host-app manipulation is used. Physical tests across
WhatsApp, Notes, Mail and Safari remain necessary, including reopening each app.

Unknown etymologies remain finite: imported sources sometimes lack a history.
Raw English notes use the existing Apple translation session when supported;
offline editorial histories are immediate. The update does not claim a complete
historical dictionary or offline localization of every imported note.

Validation: the native gate passed. Three new unit tests cover installed
gracias ranking and explicit alternate selection, lemma/cycle resolution, eight
editorial localizations and standard Turkish photo. The real-extension UI test
also checks gracias → thank you / merci. All existing native checks remain.
The simulator gate, signing/upload, Apple processing and assignment to the
existing AMK RC12 Internal group are complete.

Native validation on release source 1a04d84: all 41 unit tests and 3 UI tests
passed (TEST SUCCEEDED). Signed archive/export and Apple validation/upload
succeeded with no errors. Delivery UUID eddd756b-8643-407c-bd38-816341561257.
Uploaded 28 October 2026 at 20:10 Europe/Paris. Apple processing and verified
tester-group assignment are complete; IN_BETA_TESTING, autoNotifyEnabled=true.
Codemagic run 27: https://codemagic.io/app/6ad9e3c9d9be86c82ce56dcb/build/6ae2441c206ce93970c6f745
Local validation: 34 regression tests, all 14 pack checks, Swift syntax/project/
plist checks and clean whitespace check passed. Next upload number reserved: 30.
