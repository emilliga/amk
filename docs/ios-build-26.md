# AMK iOS build 26 — keyboard flow and phone language

- Favorite words moved to immediately before Offline by design.
- Nearest-key routing fills row gutters; Space, Return and comma respond on touch-down.
- Delete repeats after 220 ms, every 35 ms, accelerating after 24 repeats.
- Suggestion strip 40 pt and toolbar 24 pt in portrait; keyboard 268 pt, keys remain 44 pt.
- Removed empty dictionary/download sentence from word detail.
- Literal accented matches rank first. Merge bundled and installed suggestions; preserve accent variants.
- Added verified carrot sense including Hungarian répa and sárgarépa from existing licensed packs.
- Declare eight UI localizations and resolve display language from phone preferences, independently of learned languages.
- Existing editorial etymologies use the phone language. Raw English dictionary notes and definitions use Apple on-device Translation on iOS 26+, with content/language keyed local caches. Prepare the language models in AMK → Offline by design → Prepare dictionary translations. Unsupported or unprepared models show localized guidance rather than an English definition. Earlier iOS versions retain editorial notes but cannot translate raw source notes through this new API.
- Removed AMK’s own top corner clipping. iOS-owned host chrome above the extension may remain; needs physical WhatsApp verification. No private API or host-view modification.

Validation: local Swift syntax/project/plist checks and localization/starter data checks pass. Codemagic run 18 on 4f59b26 passed all 33 native unit tests and all 3 UI tests; TEST SUCCEEDED. Apple archive validation and upload succeeded with no errors. Delivery UUID 9ec07968-213f-4e60-ba9c-6b7dfc15b402. Apple processing VALID; assigned to AMK RC12 Internal. Independent buildBetaDetail read-back confirms IN_BETA_TESTING and autoNotifyEnabled=true.
Physical checks: quick taps/typing, horizontal/vertical gutters, accent hold/slide, repeated space, held delete release, Spanish phone with German enabled, etymology/favorites localization, WhatsApp top edge.

Build log: https://codemagic.io/app/6ad9e3c9d9be86c82ce56dcb/build/6adfa8dc4a72334e32e57680
