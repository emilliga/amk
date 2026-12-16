# Every language on the Pixel · 11 December 2026

- **Owner:** "test each of the other languages on the phone, let's see where it fails and let's find ways to improve it", and during the run, "some languages start with upper case and some in lower case, shouldn't be all uppercase for the first letter".
- **Build:** AMK rc56 (61) on the Pixel 9 Pro, with all 19 languages turned on. The phone is in Spanish.
- **Method:** each language got 2–3 synthetic words in a Keep note.
  - The words were typed by tapping the keys AMK exposes to accessibility (`uiautomator dump --windows`), so every test went through AMK's own keys.
  - The suggestion bar was read as text after the letters, and again after a space.
  - Afterwards the note was deleted, the keyboard put back on Latin, and the crash log checked: empty.

## Results

The expected word came first in 32 of 37 cases. In the other 5 (schon, perche, спасиб, хорош, नमस्), the typed letters themselves came first, and all but спасиб are real words. Translations after a space appeared for every complete word.

| Language | Typed | Expected | Bar after the letters | Result |
| --- | --- | --- | --- | --- |
| en | beautif / hous | beautiful / house | Beautiful · Beautifully · Beautify / House · Houston · 方針 (JA) | ok; a Japanese reading in slot 3 |
| es | cancion / graci | canción / gracias | Canción · Cancion · Canciones / Gracias · Gracious · Gracie | ok |
| de | uber / schon | über / schön | Über · Uber · Überhaupt / Schon · Schone (NL) · Schön | ok. "schon" is a real word and the more common one; a Dutch form sits above Schön |
| fr | francais / tres | français / très | Français · Francais · Française / Très · Tres · Três | ok |
| it | perche / citta | perché / città | **Perche · Perché · Perchè** / Città · चित्त (SA) · Citta | perché is second; a misspelled Perchè and a Sanskrit reading take slots |
| pt | nao / obrigad | não / obrigado | Não · 闹 (ZH-HANS) · 鬧 (ZH-HANT) / Obrigado · Obrigada | ok; two Chinese readings in slots 2–3 |
| hu | koszonom / jaro | köszönöm / járó | Köszönöm · Koszonom · **Kőszőnőm** / Járó · **Jarod (ES/PT)** · じゃろ (JA) | ok first; a misspelling, a name and a Japanese reading follow |
| tr | tesekkur / guzel | teşekkür / güzel | Teşekkür · **Tesekkür** · Tesekkur / Güzel · Guzel · Güzeldi | ok; a half-accented misspelling in slot 2 |
| pl | dziekuje / zolty | dziękuję / żółty | Dziękuję · **Dziękuje** · Dziekuje / Żółty · Hölgy (HU) · Solta (PT) | ok first; weak foreign typo fixes after żółty |
| cs | dekuji / prilis | děkuji / příliš | Děkuji · Dekuji · DekuJirou (EN) / Příliš · **Přiliš · Príliš** | ok first; two misspellings follow |
| nl | dankj / mooi | dankjewel / mooi | Dankjewel · Dankje / Mooi · Mooie · Mooiste | ok |
| la | puell / amicu | puella / amicus | Puella · Puellae · Puellam / Amicus · Amicum · Amiculo | ok |
| ru | приве / спасиб / хорош | привет / спасибо / хорошо | Привет … / **Спасиб · Спасибо** / Хорош · Хорошо | "спасиб" (not a word) leads спасибо |
| el | καλημερα / ευχαριστω / σπιτ | καλημέρα / ευχαριστώ / σπίτι | Καλημέρα · Καλημερα / Ευχαριστώ … / Σπίτι … | ok |
| hi | नमस् / किताब | नमस्ते / किताब | नमस् · नमस्ते · नमस्कार / किताब … | ok (नमस् is a Sanskrit word) |
| sa | देव | देव | देव · देवताओं · देवी | ok |
| ja (romaji) | arigatou / nihon | ありがとう / 日本 | 有難う · 有り難う · ありがとう / 日本 · 二本 | ok |
| zh-Hant (zhuyin) | ㄋㄧˇㄏㄠˇ / ㄒㄧㄝˋㄒㄧㄝ˙ | 你好 / 謝謝 | 你好 / 謝謝 | ok |
| zh-Hans (pinyin) | wo + xiang | 想 | 想 · 向 · 相 (rc55 check) | ok |

## Where it fails, and improvements

1. **First letter not capitalised in every alphabet** (owner).
   - Switching alphabets kept the old layout's Shift. Opened from Japanese, Latin, Cyrillic and Greek showed lowercase at an empty note. Opened from Latin, they showed capitals, and so did pinyin, which should never show them.
   - **Fixed in code on both platforms (1e0bf20).** Shift is worked out again for the new alphabet. `tests/alphabet_switch_shift_test.py` checks it.
2. **A rare spelling of the typed letters leads the common accented word.**
   - "perche" puts Perche (a fish, plural) above perché. "спасиб" puts the non-word Спасиб above спасибо.
   - **Improvement:** when the exact letters are a much rarer word than an accented spelling or a completion in the same language, the common word comes first. The whole-word lead stays for words of similar frequency: "schon" stays first, since it's more common than schön.
3. **Misspelled accent variants take slots.**
   - Examples: Kőszőnőm (rank 54,187, next to köszönöm at 64), Perchè, Tesekkür, Dziękuje, Přiliš, Príliš.
   - **Improvement:** among spellings with the same letters, hide one that is over 50 times rarer than the best and has no meaning of its own. The hu pack has 664 rare variants with no meaning, but most are real (ágyamra, Ádám). The ratio keeps those and drops Kőszőnőm (846×).
4. **Other-script readings in Latin typing.**
   - Examples: 方針 (houshin), 闹 and 鬧 (nào), चित्त (cittá), じゃろ (jaro).
   - **Improvement:** on the Latin layout, show them only after the Latin candidates, and at most one.
5. **Names and English words in other packs.**
   - "Jarod" also comes from the ES and PT packs, like the Hungarian ones.
   - **Improvement:** apply the language-packs-v10 rule (scripts/build-v10-packs.py) to the other subtitle-ranked packs (es, de, fr, it, pt, tr, pl, cs, nl, ru), each checked against English Wiktionary's dump for that language.
6. **Not an AMK problem:** in the Greek test, "ευχαριστω" ended with "ς" mid-word in the note. My test driver picked the wrong Σ key while the layout showed capitals. Typed by hand, AMK has a separate σ key.

## Also seen

- After a space, an unfinished word ("Beautif", "Obrigad") shows "—" or "…" translation chips. That's harmless but adds clutter.
- iOS 1.0.4 (58) finished on Codemagic during this test: every XCTest passed, and it was signed and uploaded to TestFlight.
