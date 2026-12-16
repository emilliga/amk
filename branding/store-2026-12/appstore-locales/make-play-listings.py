"""Google Play listings (title 30, short description 80, full description 4000) from listings.json.

The full description reuses each App Store description without its iOS-only sentence
(Allow Full Access, the last sentence of the privacy paragraph) and adds the support
and privacy links. Writes play-listings.json and fails on any limit.
Run: python -I make-play-listings.py
"""
import json
import sys
from pathlib import Path

HERE = Path(__file__).parent
PLAY = {"en-US": "en-US", "es-MX": "es-419", "es-ES": "es-ES", "fr-FR": "fr-FR", "de-DE": "de-DE", "hu": "hu-HU",
        "it": "it-IT", "pt-BR": "pt-BR", "pt-PT": "pt-PT", "tr": "tr-TR", "zh-Hans": "zh-CN", "zh-Hant": "zh-TW",
        "ja": "ja-JP", "hi": "hi-IN", "ru": "ru-RU", "pl": "pl-PL", "nl-NL": "nl-NL", "cs": "cs-CZ", "el": "el-GR"}
SHORT = {
    "en-US": "19 languages, one keyboard: meanings, word origins and translation.",
    "es-MX": "19 idiomas, un solo teclado: significados, origen de las palabras y traducción.",
    "es-ES": "19 idiomas, un solo teclado: significados, origen de las palabras y traducción.",
    "fr-FR": "19 langues, un seul clavier : sens, origine des mots et traduction.",
    "de-DE": "19 Sprachen, eine Tastatur: Bedeutungen, Wortherkunft und Übersetzung.",
    "hu": "19 nyelv, egy billentyűzet: jelentések, szóeredet és fordítás.",
    "it": "19 lingue, una sola tastiera: significati, origine delle parole e traduzione.",
    "pt-BR": "19 idiomas, um só teclado: significados, origem das palavras e tradução.",
    "pt-PT": "19 línguas, um só teclado: significados, origem das palavras e tradução.",
    "tr": "19 dil, tek klavye: anlamlar, kelime kökenleri ve çeviri.",
    "zh-Hans": "一个键盘，19种语言：词义、词源与翻译。",
    "zh-Hant": "一個鍵盤，19種語言：詞義、詞源與翻譯。",
    "ja": "ひとつのキーボードで19言語。意味・語源・翻訳も。",
    "hi": "एक कीबोर्ड, 19 भाषाएँ: अर्थ, शब्द-उत्पत्ति और अनुवाद।",
    "ru": "19 языков, одна клавиатура: значения, происхождение слов и перевод.",
    "pl": "19 języków, jedna klawiatura: znaczenia, pochodzenie słów i tłumaczenie.",
    "nl-NL": "19 talen, één toetsenbord: betekenissen, herkomst en vertaling.",
    "cs": "19 jazyků, jedna klávesnice: významy, původ slov a překlad.",
    "el": "19 γλώσσες, ένα πληκτρολόγιο: σημασίες, ετυμολογία και μετάφραση.",
}
LINKS = "\n\nhttps://emilliga.github.io/amk-language-packs/support.html\nhttps://emilliga.github.io/amk-language-packs/privacy.html"


def drop_last_sentence(p):
    body = p.rstrip()
    for end in ("。", "।", "."):
        if body.endswith(end):
            cut = max(body[:-1].rfind(end + " "), body[:-1].rfind(end))
            return body[:cut + 1] if cut > 0 else body
    return body


def main():
    src = json.loads((HERE / "listings.json").read_text(encoding="utf-8"))["locales"]
    out, bad = {}, 0
    for loc, f in src.items():
        paras = f["description"].split("\n\n")
        paras[2] = drop_last_sentence(paras[2])
        full = "\n\n".join(paras) + LINKS
        entry = {"title": f["name"], "short": SHORT[loc], "full": full}
        for key, limit in (("title", 30), ("short", 80), ("full", 4000)):
            if len(entry[key]) > limit:
                print(f"{loc} {key}: {len(entry[key])} > {limit}")
                bad += 1
        if "Full Access" in full or "acceso completo" in full:
            print(f"{loc}: iOS sentence left in")
            bad += 1
        out[PLAY[loc]] = entry
    (HERE / "play-listings.json").write_text(json.dumps(out, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"{len(out)} Play locales, {bad} problem(s)")
    sys.exit(1 if bad else 0)


if __name__ == "__main__":
    main()
