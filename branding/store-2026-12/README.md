# Store media, December 2026

Made on 8 December 2026 from the real app on the owner's Pixel 9 Pro (rc51, Sand theme), with synthetic text only, in a Google Keep note and the AMK app.

- `feature-1024x500.png`: the Play feature graphic. The October design, with "19 languages · Works offline" in place of "Offline · Eight languages".
- `play-phone/01–08`: 1080×1920 Play phone screenshots with captions. Each is a cropped real screen (status bar removed) on the AMK teal background (#024F50, Segoe UI):
  1. Suggestions from all your languages
  2. Pick a word, see it in your other languages
  3. Meanings and word origins
  4. Tap the owl to translate a phrase
  5. One tap, and it's in English (with the Google Translate mark)
  6. 19 languages, one keyboard
  7. Make it yours (Saved Themes)
  8. Set up in a minute
- `video/amk-demo-raw.mp4`: a 40 s raw screen recording (adb screenrecord) of typing "hola", the translations, meanings, then the Owl turning "Hola amigo, como estas" into "Hello friend, how are you". Not yet trimmed or captioned, and not uploaded. Play needs a YouTube link.

- `video/amk-demo-play.mp4`: the edited 26 s version (ffmpeg 9.0.2 from imageio-ffmpeg in `C:\Users\emili\Documents\Codex\AMK\tools\media`). Status bar cropped, 1080×1920, five captioned parts: words from all your languages, meanings and word origins, keep typing (2× speed), tap the owl, one tap and it's in English. On YouTube (unlisted, not made for kids, not age-restricted): https://www.youtube.com/watch?v=MNxoi6pBFKs (shown as a Short at youtube.com/shorts/MNxoi6pBFKs), channel Emilio De Alba, 8 Dec 2026.

- `video/iphone-raw.mp4`: the owner's iPhone 13 Pro screen recording (IMG_2094, 24.65 s, HEVC 1170×2532, 8 Dec 2026). It covers setup, languages, the theme editor, "You're all set!", then Notes with "Every word opens a new world", the "world" meanings and synonyms, and the word origin.
- `video/amk-appstore-preview.mp4`: the App Store app preview made from it. Specs: 886×1920 (the 6.5"/6.7" portrait preview size), H.264 High at 30 fps, BT.709 tv range, AAC 256k stereo, 24.67 s, 16.9 MB, SHA-256 `b8697639f67238d7ff6fb86de31297c10bd3b956693286a69080580ebb8eb410`. Three things are masked so the video matches build 54:
  - the red recording pill and clock in the status bar (covered with nearby status-bar background);
  - Notes' yellow check button, desaturated to grey from 15.15 s;
  - the old "Online notes from Kaikki.org" line, shown 19.8–22.4 s, covered with panel background copied from just below it.

  Uploaded to App Store 1.0.3 (54), iPhone 6.1"/6.3" app previews, by the owner's drag and drop. 1.0.3 was pulled from review for this and resubmitted on 8 Dec 2026 at 18:03.

## Uploaded

- Google Play default listing (en-US), 8 Dec 2026: the 7 October screenshots and the old feature graphic were replaced by these 8 screenshots and the new feature graphic. The AI-asset declaration was left as already set ("Label assets as created or edited using AI"; the icon came from an image generator). Sent for review from Publishing overview; Google published it the same day ("App update published", 8 Dec 2026). The YouTube link was then added to the listing's Video field and sent for review.
- App Store: not yet. iOS screenshots need iPhone-sized captures (Codemagic `ios-store-assets` or the iPhone).

## App Store (iPhone)

- `appstore-iphone/01–08`: 1206×2622 (iPhone 6.3", "medium display"), made on 8 Dec 2026 from the owner's own iPhone 13 Pro screenshots (received at 739×1600 and enlarged about 1.37×; status bar cropped). Order: suggestions ("Every word opens a new world"), Pyramid in EN/ES/FR, Silhouette meanings and etymology (the "Online notes from Kaikki.org" line painted over, as it's removed in 1.0.3 (54)), the Owl's language buttons, the Giza theme in the keyboard, the Vulkan theme editor, the language list, and setup. Apple Notes' yellow check button and cursor are turned neutral grey in the five Notes shots (owner, 8 Dec 2026), so the keyboard stands out; AMK's own colours are untouched. Uploaded on 8 Dec 2026 to version 1.0.3 (iPhone 6.1"/6.3" slot, used for all iPhone sizes), replacing the single October setup screenshot (owner: "Yes, upload them").

## App Store product page header

- `header/amk-header-3840x1646.png`: the header asset (21:9, 3840×1646 PNG, RGB with no alpha). The eye, "AMK" and "Your languages. One keyboard." sit inside Apple's art safe area (1646×661 at 1097, 493). The word "world" in 15 languages fills the auxiliary area as faint texture. Hindi and Arabic are left out because Pillow here has no text shaping. `header/make-header.py` rebuilds it; `header/preview-safe-area.png` shows the safe area outlined.
- Not uploaded: the header can't be edited while 1.0.3 is Waiting for Review (8 Dec 2026).

## App Store listings in 19 languages (8 Dec 2026)

- `appstore-locales/listings.json` holds the name, subtitle, keywords, promotional text, description, What's New and header tagline for each locale. `check-listings.py` enforces Apple's limits, and `REVIEW.md` is the owner's review summary.
- The localized headers are `header/locales/amk-header-<locale>.png`, made by `header/render-locale-headers.py` (Edge headless, so Hindi shapes correctly).
- Entered in App Store Connect on 8 Dec 2026 (owner: "Yes, enter them"):
  - **Locales:** es-MX, es-ES, fr-FR, de-DE, hu, it, pt-BR, pt-PT, tr, zh-Hans, zh-Hant, ja, hi, ru, pl, nl-NL, cs and el.
  - **Per locale:** texts, keywords, support and marketing links, privacy policy link, name and subtitle, and a header. es-ES uses the identical es-MX header.
  - **English:** the subtitle is now "Type & translate 19 languages", and the description was refreshed.
  - **Media:** screenshots and the preview video fall back to English.
  - **Check:** every locale was read back after a reload.
- 1.0.3 (54) was pulled from review a third time for this and resubmitted at 20:47 ("1 Item Submitted", Waiting for Review). The secondary category (Reference) and the two new age-rating answers (both No; rating unchanged at 13+) go with it.

## Google Play listings in 19 languages (8 Dec 2026)

- `appstore-locales/make-play-listings.py` builds `play-listings.json` from the App Store texts (Play limits: title 30, short description 80, full description 4000). It drops the iOS-only "Allow Full Access" sentence and adds the support and privacy links.
- Entered in Play Console on 8 Dec 2026 (owner: "Play listing first"):
  - **English:** the title is now "AMK Multilingual Keyboard" (was "AMK"). New short description: "19 languages, one keyboard: meanings, word origins and translation." The full description is refreshed.
  - **Translations:** 18, for es-419, es-ES, fr-FR, de-DE, hu-HU, it-IT, pt-BR, pt-PT, tr-TR, zh-CN, zh-TW, ja-JP, hi-IN, ru-RU, pl-PL, nl-NL, cs-CZ and el-GR. Graphics fall back to the English ones.
  - **Check:** all 19 were read back after a reload.
  - **Store tags:** Dictionary, Emoji, Keyboard, Language education (category stays Tools). Saved.
- **Pending:** the 21 listing changes are saved in Publishing overview but not sent. Sending them restarts the rc53 review that began on 8 Dec, so that waits for the owner's choice.
- **Noted, not changed:** the Play contact website is https://amk-privacy.steadytetra.chatgpt.site/, not the emilliga.github.io pages.
