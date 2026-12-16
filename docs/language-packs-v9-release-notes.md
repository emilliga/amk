Language packs v9: full Hindi, new Sanskrit and enriched Japanese, direct translations into them from every word pack, and conjugated and declined word forms for eight languages.

New since v7 (built as v8, first released here):
- hi (Hindi, rebuilt) and sa (Sanskrit, new): vocabulary with frequency ranks, romanization readings, spelling-variant form rows (nukta, chandrabindu, nasal + virama), direct translations and origin notes.
- ja (rebuilt): JMdict glosses as direct translations, frequency-ranked readings, and kana-reading rows for kana input (search key: kana normalised to hiragana; see docs/fold-rules.md).
- ja-Hira and ja-Kana: the v6 packs re-ranked, plus kana-reading rows.
- en, es, de, fr, it, hu, pt, tr, ru, pl, nl, cs, el, la: direct translations into hi, sa and ja. Every v7 row is unchanged.

New in v9:
- en, es, de, fr, it, pt, tr, hu: conjugated verbs and other word forms now reach their dictionary word, so typed forms such as hu utálunk (utál), es comemos (comer), de gehst and ging (gehen) and fr mangeons (manger) get the lemma's translations. These are form-to-lemma links only (no change to how forms are generated), kept when the form is in the language's frequency vocabulary.
- Lookup order for forms shared by two words (hu utálunk "we hate" / utalunk "we refer"): the lemma of the exactly typed spelling comes first (docs/form-lemma-order-vectors.json).
- Every v8 translation, vocabulary, origin and reading row is unchanged; only inflections gain rows.
- ru, pl, nl, cs, el, la, hi, sa, ja, ja-Hira and ja-Kana are the v8 builds unchanged (content version 8), published here under the v9 release. zh-Hans and zh-Hant stay on their earlier assets.

Sources: English and Japanese Wiktionary (Kaikki/Wiktextract, CC BY-SA 4.0), JMdict (EDRDG, CC BY-SA 4.0), FrequencyWords (CC BY-SA 4.0), Hindi and Sanskrit Wikipedia word counts (CC BY-SA 4.0), OPUS alignments for ranking only.

Hashes and sizes: language-packs.json in the app repository (catalog schema 2).
