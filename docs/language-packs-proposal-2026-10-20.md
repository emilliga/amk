# Language packs and learning scripts proposal - 20 October 2026

Owner proposal: ship a small base application; download only the language data
selected during setup, keeping installed packs available offline. This is a
roadmap proposal, not part of RC11 and not yet implemented.

First milestone: inventory shared versus per-language dictionary, origin,
frequency and translation data. The current shared compressed dictionary and
English-pivot translations cannot simply be split by filename. Define a
versioned pack manifest, compatibility rules, checksums, upstream licenses,
interrupted-download recovery, storage estimates and remove/reinstall controls.
Keep saved personal vocabulary separate from removable downloaded packs.

Choose delivery/hosting and the privacy model before implementation. Preserve
local typing and lookup: downloading packs should not transmit typed text.
Explain the initial download, its size and offline readiness during setup.
Start with the existing languages, measure installation/startup/storage and test
upgrades from the bundled-dictionary release before expanding the language set.

Second milestone: pilot one new script with proper input composition and native
speaker evaluation. Chinese needs a defined writing/language scope, candidate
conversion and tone-marked pinyin; Japanese needs kana/kanji composition and an
optional romaji learning aid. Hindi needs Devanagari composition and suitable
transliteration; Arabic needs right-to-left/bidirectional editing, shaping and
an explicit pronunciation/transliteration policy. Word-level reading can depend
on context, so do not label ambiguous automatic readings as authoritative.

Learning UI: show characters beside optional Latin-script reading in the
suggestion/translation area, allow hiding it, and preserve practical typing
space. Pilot and measure comprehension and typing friction before broad rollout.

Measured RC11 packaging: eight compressed dictionary chunks total about 248.2
MiB; all other bundled assets total about 1.4 MiB. These are source-asset sizes,
not a forecast of the final base-app download. Per-language sizes remain unknown
until the shared data is partitioned.

Official Android delivery reference for feasibility review (not a selected
architecture): https://developer.android.com/guide/playcore/asset-delivery/integrate-java
