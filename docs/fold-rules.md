# Lookup fold rules (shared by the data build and the apps)

The apps find a typed word in the packs by its *folded* form (`src_folded`, `folded`). The fold must be identical in:

- the data build: `scripts/direct_edges.py` `fold` and `scripts/lookup_model.py` `fold`;
- Android: `LanguageEngine.fold`;
- iOS: `AMKCore.fold`.

The test vectors in [fold-vectors.json](fold-vectors.json) are the contract. Each implementation must give `folded` for every `input`. A pack whose fold does not match these vectors must not ship.

## Rules (fold version 2, from language-packs-v6; version 3 adds Arabic, below)

The fold applies the steps below in order. It does not depend on the language.

1. **Lowercase.** Use full Unicode lowercasing of the whole string: Python `str.lower`, Java `toLowerCase(Locale.ROOT)`, Swift `lowercased()`. Do not use a locale: Turkish İ/I are handled in step 4.
2. **Decompose** the string to NFD.
3. **Drop combining marks** (category M) that follow a **Latin or Greek** letter. Keep marks after any other script: Cyrillic й and ё, Devanagari, and so on.
   - **New in version 2:** Greek joins Latin. Greek tonos, dialytika and the polytonic marks (breathings, perispomeni, iota subscript) are dropped, so ά→α, ϊ→ι, ΐ→ι and ᾅ→α.
   - Version 1 dropped marks after Latin letters only.
4. **Recompose** to NFC. Then replace:

   | From | To | Note |
   |---|---|---|
   | ß | ss | |
   | ı (dotless i) | i | |
   | ’ (U+2019) | ' | |
   | ς (final sigma) | σ | new in version 2 |

## Version 3 (13 Dec 2026, for Arabic)

Version 3 changes only Arabic script. The owner asked for "the arabic dictionaries and keyboard".

- **Rule 3** now also drops combining marks after **Arabic** letters.
  - This removes the harakat (fatha, kasra, damma, sukun, shadda, tanwin) and superscript alef.
  - In NFD the hamza forms decompose into a seat plus a mark, so they fold to the bare seat: أ إ آ → ا, ؤ → و, ئ → ي.
- **Step 4** also replaces:

  | From | To | Note |
  |---|---|---|
  | ـ (tatweel, U+0640) | removed | |
  | ى (alef maqsura) | ي | |
  | ة (ta marbuta) | ه | |
  | ٱ (alef wasla) | ا | |

- **Typing:** كتاب, كِتَابٌ and كتـاب all find the same word, and so do احمد and أحمد.
- **Not part of the fold:** clitic stripping (ال، و، ب، ل, attached pronouns) is lookup logic for the ar pack, not part of the fold.
- **Vectors:** `since: v3` in [fold-vectors.json](fold-vectors.json).
- **Effect on existing packs:** they contain Arabic only in rare terms. An app with fold version 3 may miss those terms in packs built with version 2 until the packs are rebuilt. No other script changes.

## What the fold does not do

- **Latin i/j and u/v:** there is no j→i or v→u fold, because the fold is language-independent and it would merge English and other words. The la pack adds j and v spellings of its common words as inflection rows that point to the Wiktionary lemma (*justitia* → *iustitia*). The lookup's existing form → lemma fallback finds them.
- **Latin macrons:** ā→a is already covered by rule 3.
- **Greek question mark and ano teleia:** these are punctuation and never part of a word.
- **Script changes:** there is no transliteration, so Greek typed in Latin letters is not matched.

## Kana reading search (language-packs-v8)

From v8, the ja, ja-Hira and ja-Kana packs have kana-reading rows beside their romaji rows in `readings`, for kana input (12-key flick) and kana→kanji conversion without a romaji round trip:

| Column | Value |
|---|---|
| `word` | The dictionary word (漢字, 感じ; in ja-Hira and ja-Kana, the kana word itself) |
| `reading` | The kana reading as written in JMdict (かんじ; katakana stays katakana, as in コーヒー) |
| `search` | The kana search key of the reading (below) |
| `rank` | The word's rank, the same as its romaji rows (frequency order, lower first) |

A row is a kana row when its `reading` is all kana. The romaji rows are unchanged, so existing romaji lookups find the same rows as before.

**Kana search key.** This is a separate key for `readings.search` on kana rows, not a change to the word fold (which stays version 2 and leaves kana unchanged). The apps apply it to the typed kana before querying `readings` by `search`:

1. **NFKC**, so half-width katakana (ｶﾝｼﾞ) becomes full-width (カンジ) and composes voiced marks.
2. **Katakana to hiragana:** U+30A1–U+30F6 (ァ…ヶ) minus 0x60, and ヽ ヾ → ゝ ゞ.
3. **Kept as typed:** the long-vowel mark ー, ヷ ヸ ヹ ヺ (no hiragana form) and small kana.

Typed カンジ, ｶﾝｼﾞ and かんじ all find 漢字 and 感じ. The vectors are under `kana_search` in [fold-vectors.json](fold-vectors.json). The data build's implementation is `scripts/v8_languages.py` `kana_search`.

## Effect on existing packs

Rule 3 and the ς rule change only words in Greek script. The 12 existing word packs contain Greek letters only in rare terms, such as π and Ω. Those terms are refolded in the v6 build, so the old packs need no app change: an old app with fold version 1 still finds every non-Greek word.

## Ownership

- The data build owns `direct_edges.fold` and `lookup_model.fold` (dictionary session).
- The app folds are owned by P6.
- Change this doc, the vectors and all four implementations together.
