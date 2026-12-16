# RC12 language packs — 20 October 2026

Android 1.0.0-rc12, versionCode 17; iOS source build 17.

Replace bundled dictionary extraction with individually downloadable, SHA-256
verified gzip/SQLite packs. Only the selected phone language is selected on first
setup; existing language choices and personal words remain separate and intact.
Additional languages download when selected. Settings expose sizes, progress,
retry and removal. Removed downloads are not silently restored on reopening.
No editor text enters the downloader. Downloaded dictionaries work offline.
Legacy bundled assets remain in Git for reproducibility but are excluded from
Android packages and the iOS project. Shared sense IDs survive pack splitting;
translations between installed original languages keep their existing meaning.

English omitted-apostrophe suggestions include dont/don't, id/I'd and ill/I'll.
Literal alternatives remain selectable. Hungarian accent restoration uses the
existing indexed native dictionary. New phonetic lookup survives final ranking.
Japanese voicing and Hindi vowel marks are preserved during text normalization.

Add Simplified/Traditional Chinese (CC-CEDICT), Japanese Kanji/Hiragana/Katakana
(JMdict, kana readings rendered with pykakasi), and Hindi (Wiktionary/Kaikki).
Candidates display native spelling / Latin reading. Japanese kana options include
alphabet syllables. This is word-level candidate selection, not a continuous
sentence IME. New-source glosses are definitions; they are not joined to existing
multilingual senses by matching English text. No invented cross-language links.

iOS requires Allow Full Access for network downloads, then uses extension-local
packs offline without it. There is no App Group or shared signing entitlement.
Setup completion now includes the typed motto, decorative glyph sequence,
logo shrink and sparkle, with reduced motion and background pausing.

Public pack hosting was explicitly authorized by the owner:
https://github.com/emilliga/amk-language-packs
Only dictionary data, provenance, licenses and data-maintenance instructions are
published there; application source stays in its private repository.

Release verification and actual store status are recorded in handover.md.
Physical Android/iPhone testing remains necessary for first download, interrupted
download retry, insufficient storage, remove/reinstall, airplane mode, upgrades,
pronunciation candidates and the ending animation. Native language review of
the new source dictionaries and derived Latin readings is still pending.
