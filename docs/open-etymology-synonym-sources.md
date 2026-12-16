# Open etymology and synonym sources for every AMK language

Owner, 16 Dec 2026: "find a trustable open etymology source for every language we have so we can use it in our keyboard. Do the same for synonyms."

## Rules

1. **Commercial use must be allowed.** AMK has a paid tier (AMK Plus), so anything marked non-commercial (NC) or no-derivatives (ND) is out.
2. **Share-alike is acceptable.** AMK already ships CC BY-SA 4.0 Wiktionary data. Share-alike sources keep that same obligation: credit the source, and publish the derived pack data under the same licence.
3. **Free to read is not open.** DWDS, CNRTL/TLFi, DLE, Etymonline, Nişanyan, TDK and Íslensk orðsifjabók are good references, but none has an open licence, so AMK cannot ship their text.
4. **Old public-domain dictionaries are a fallback.** They are free to reuse, but their etymologies can be dated, so use them only where Wiktionary is thin, and keep the work's name on the note.

## The base for every language

**Wiktionary, through Kaikki.org/Wiktextract (CC BY-SA 4.0).** This is the only open source that covers all 37 AMK languages, and AMK already uses it. It provides etymologies and synonyms (`etymology_text`, `synonyms`).

- The English edition covers every language.
- Kaikki also hosts native editions: cs, de, es, fr, it, nl, pl, pt, ru and tr are already used.
- Other native editions (el, ja, ko, zh, th, id and more) still need checking on kaikki.org before use.

## Language by language

Licence status: **✓** confirmed on the source's own page or a primary listing; **?** seen only in secondary listings, so confirm before building; **✗** not open, or non-commercial.

| Language | Etymology: what to add to Wiktionary | Synonyms: open source | Licence status |
|---|---|---|---|
| English | — (Etymonline is not open ✗) | Open English WordNet, CC BY 4.0 | ✓ |
| Spanish | es.wiktionary (DLE and Corominas are not open ✗) | MCR Spanish wordnet (OMW), CC BY 3.0 | ✓ |
| Valencian/Catalan | ca.wiktionary (DCVB is not open ✗) | MCR Catalan wordnet (OMW), CC BY 3.0 | ✓ |
| German | de.wiktionary "Herkunft" (DWDS/Pfeifer is free to read but not open ✗) | OpenThesaurus, LGPL 2.1 | ✓ |
| French | fr.wiktionary "Étymologie" (CNRTL is not open ✗) | WOLF, CeCILL-C | ✓ |
| Italian | it.wiktionary | MultiWordNet Italian, CC BY 3.0; ItalWordNet, ODC-BY | ✓ |
| Portuguese | pt.wiktionary | OpenWN-PT, CC BY-SA | ✓ |
| Dutch | nl.wiktionary | Open Dutch WordNet, CC BY-SA 4.0 | ✓ |
| Polish | pl.wiktionary; Brückner 1927 (public domain, scans only) | plWordNet (OMW, WordNet-style licence) | ✓ / ? Brückner |
| Czech | cs.wiktionary | Wiktionary only (Czech WordNet is CC BY-NC-SA ✗) | ✓ |
| Hungarian | Wiktionary only (no native Kaikki edition) | Wiktionary only (HuWN is BY-NC-ND ✗) | ✓ |
| Russian | ru.wiktionary (Vasmer is still in copyright ✗) | YARN, CC BY-SA (RuWordNet is non-commercial ✗) | ? YARN |
| Ukrainian | Wiktionary (ЕСУМ is not open ✗) | Wiktionary only (no open Ukrainian wordnet yet) | ✓ |
| Turkish | tr.wiktionary (Nişanyan and TDK are not open ✗) | KeNet Turkish WordNet (data CC BY-SA 4.0 per one port) | ? KeNet |
| Greek | el.wiktionary (already used) | Greek Wordnet (OMW), Apache 2.0 | ✓ |
| Latin | Lewis & Short (Perseus, CC BY-SA), brief etymologies | Latin WordNet (Exeter), CC BY-SA 4.0 | ✓ (Perseus also asks for modifications back) |
| Swedish | Hellquist 1922 (public domain; Språkbanken digital edition) | WordNet-SALDO (OMW), CC BY 3.0 | ✓ / ? Språkbanken licence |
| Norwegian | Bokmålsordboka (UiB and Språkrådet), CC BY 4.0, short etymologies | Norwegian Wordnet Bokmål (OMW, WordNet-style) | ✓ / ? etymology in the download |
| Danish | Falk & Torp 1903–06 (public domain, scans only) | DanNet (OMW) | ? |
| Icelandic | Wiktionary (Íslensk orðsifjabók is not open ✗) | IceWordNet (OMW), CC BY 3.0 | ✓ |
| Arabic | Wiktionary roots | Arabic WordNet v2 (OMW), CC BY-SA 3.0 | ✓ |
| Chinese (Simplified) | Wiktionary | Chinese Open Wordnet (OMW, WordNet-style) | ✓ |
| Chinese (Traditional) | Wiktionary | Chinese Wordnet (Taiwan): OMW lists it outside its builds for licensing reasons | ? |
| Japanese | JMdict loanword sources (`lsource`), CC BY-SA; Wiktionary | Japanese Wordnet (OMW, WordNet-style) | ✓ / ? JMdict 3.0 or 4.0 |
| Korean | Urimalsaem (National Institute of Korean Language) original forms (원어), CC BY-SA 2.0 KR | Urimalsaem related words (비슷한말), same licence, API key needed | ? (official policy page not yet read) |
| Hindi | Platts 1884 (public domain) | IndoWordNet / Hindi WordNet: licence unclear | ? |
| Urdu | Platts 1884 (public domain) | IndoWordNet: licence unclear | ? |
| Bengali | Wiktionary | IndoWordNet: licence unclear | ? |
| Sanskrit | Monier-Williams 1899 (Cologne CDSL), CC BY-SA 4.0 | IndoWordNet Sanskrit: licence unclear | ✓ / ? |
| Thai | Wiktionary (Royal Institute dictionary is not open ✗) | Thai Wordnet (OMW, WordNet-style) | ✓ |
| Indonesian | Wiktionary (KBBI is not open ✗) | Wordnet Bahasa, MIT | ✓ |
| Vietnamese | Wiktionary (Hán-Việt origins) | Wiktionary only (no open wordnet confirmed) | ✓ |
| Nahuatl | Wiktionary (Gran Diccionario Náhuatl: no open licence found ✗) | Wiktionary only | ✓ |
| Yucatec Maya, K'iche', Quechua, Guaraní | Wiktionary only; no open etymological dictionary exists | Wiktionary only | ✓ |

## Recommended next steps

1. **Synonyms first.** Most of the languages above have an open wordnet. The Open Multilingual Wordnet (`omwn/omw-data`) delivers most of them in one format, with each wordnet's licence alongside. Add OpenThesaurus for German, Open English WordNet, Latin WordNet, and YARN and KeNet once their licences are confirmed. Build per-language synonym tables into the packs, with a credit line for each.
2. **Etymology: add the confirmed open sources.**
   - Norwegian: Bokmålsordboka, after confirming that its etymology field is in the open download.
   - Sanskrit: Monier-Williams.
   - Latin: Lewis & Short.
   - Japanese loanwords: JMdict.
   - Korean original forms: Urimalsaem, after reading its official licence page.
3. **Public-domain scans** (Hellquist, Brückner, Falk & Torp, Platts) need OCR or an existing digital edition. Each is a separate project, worth doing only where Wiktionary is thin.
4. **Confirm before building:** every "?" licence above must be read on the source's own page, and the credit lines added to the app's licence screens.

## Sources consulted (16 Dec 2026)

- OMW component wordnets and licences: [omw-data index.toml](https://github.com/omwn/omw-data/blob/main/index.toml)
- [Open English WordNet](https://github.com/globalwordnet/english-wordnet) (CC BY 4.0)
- [OpenThesaurus (Wikipedia)](https://en.wikipedia.org/wiki/OpenThesaurus) (LGPL)
- [Ordbøkene open data](https://ordbokene.no/eng/about/open-data) (CC BY 4.0)
- [Urimalsaem (Wikipedia)](https://en.wikipedia.org/wiki/Urimalsaem) (CC BY-SA 2.0 KR)
- [Cologne Digital Sanskrit Dictionaries: downloads](https://sanskrit-lexicon.github.io/csl-guides/users/downloads-and-data)
- [Latin WordNet (Exeter)](https://latinwordnet.exeter.ac.uk/)
- [Lewis & Short (latin-dict)](https://latin-dict.github.io/dictionaries/LewisShort1879.html)
- [EDRDG licence](https://www.edrdg.org/edrdg/license.html)
- [Hellquist at Språkbanken](https://spraakbanken.gu.se/en/resources/hellqvist)
- [Platts at DSAL](https://dsal.uchicago.edu/dictionaries/platts/index.html)
- [YARN (GWC 2016)](https://aclanthology.org/2016.gwc-1.10)
- [RuWordNet tools](https://github.com/zebradil/ruwordnet)
- [KeNet PHP port](https://root.packagist.org/packages/olcaytaner/wordnet)
- [HuWN](https://github.com/mmihaltz/huwn)
- [Czech WordNet 1.9 PDT (LINDAT)](https://lindat.mff.cuni.cz/repository/items/7960f676-e7d3-4536-8f2c-deee56f7aec1)
- [lang-uk wordnet drafts](https://github.com/lang-uk/wordnet)
- [DWDS at CLARIN](https://clarin.bbaw.de/en/objects/dwds:4)
- [IndoWordNet (Wikipedia)](https://en.wikipedia.org/wiki/IndoWordNet)

## Licence review of the shipped synonym sources (16 Dec 2026)

I read every LICENSE file inside the pinned archives (`docs/synonym-sources.json`) in full, together with Open English WordNet's own licence field and OpenThesaurus's `LICENSE.txt`. Each one allows commercial use and modification.

| Source | Licence as read | What it asks of AMK |
|---|---|---|
| MCR Spanish, MCR Catalan, MultiWordNet Italian, IceWordNet, WordNet-SALDO | CC BY 3.0 | Credit and say what changed |
| Open English WordNet 2026 | CC BY 4.0 | Credit and say what changed |
| ItalWordNet | ODC-BY | Credit |
| Greek Wordnet | Apache 2.0 | Include the licence text |
| Wordnet Bahasa | MIT | Include the notice |
| WOLF (French) | CeCILL-C | Keep the notice; changes to WOLF itself stay CeCILL-C |
| Chinese Open Wordnet, Japanese WordNet, Thai WordNet, DanNet, Norwegian Wordnet, plWordNet | WordNet-style ("any purpose") | Keep the notice on every copy; the institutions' names may not be used in advertising |
| Arabic WordNet, OpenWN-PT | CC BY-SA 3.0 | Credit; share-alike (3.0 allows 4.0) |
| Open Dutch WordNet, OpenThesaurus (chosen licence), Wiktionary | CC BY-SA 4.0 | Credit; share-alike |

**How the pack meets them:**
- Every licence text is in the pack's `attribution` table.
- `assets/licenses/SYNONYM-SOURCES.txt` (credits screen and release asset) names each source and licence. It says what AMK changed, puts the combined pack under CC BY-SA 4.0, and disclaims endorsement.
- Store listings and marketing must not name NICT, Copenhagen University, the Norwegian Language Bank, Wrocław University of Technology or Princeton.
- **Correction:** the pinned manifest labels OpenWN-PT "CC BY-SA"; its LICENSE says 3.0. The label stays in the manifest so the published pack rebuilds byte for byte; the credits say 3.0.
