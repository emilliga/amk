import Foundation

enum AMKCore {
    // P6 item 13: Russian, Polish, Dutch and Czech, offered only once the pack catalog lists them (LanguagePacks.offered).
    // Owner, 1 Dec 2026: Hindi and Sanskrit, with the Devanagari keyboard (Devanagari). Sanskrit works without its pack.
    static let availableLanguages = ["es", "en", "de", "fr", "it", "hu", "pt", "tr", "ru", "pl", "nl", "cs", "el", "la", "zh-Hans", "zh-Hant", "hi", "sa", "ja", "vi", "ar", "sv", "nb", "da", "is", "ca", "th", "nah", "yua", "quc", "id", "uk", "qu", "gn", "ur", "ko", "bn"]
    static let languages = ["es", "en", "de", "fr", "it", "hu", "pt", "tr", "zh-Hans", "zh-Hant", "ja", "ja-Hira", "ja-Kana", "hi", "ru", "pl", "nl", "cs", "el", "la", "sa", "vi", "ar", "sv", "nb", "da", "is", "ca", "th", "nah", "yua", "quc", "id", "uk", "qu", "gn", "ur", "ko", "bn"]
    static let names = ["Spanish", "English", "German", "French", "Italian", "Hungarian", "Portuguese", "Turkish", "Chinese (Simplified)", "Chinese (Traditional)", "Japanese (Kanji)", "Japanese (Hiragana)", "Japanese (Katakana)", "Hindi", "Russian", "Polish", "Dutch", "Czech", "Greek", "Latin", "Sanskrit", "Vietnamese", "Arabic", "Swedish", "Norwegian", "Danish", "Icelandic", "Valencian", "Thai", "Nahuatl", "Yucatec Maya", "K'iche'", "Indonesian", "Ukrainian", "Quechua", "Guaraní", "Urdu", "Korean", "Bengali"]
    /// Offered before its pack is published: the Devanagari keyboard works on its own (Sanskrit's pack comes with v8).
    static func keyboardOnly(_ code: String) -> Bool { code == "sa" || code == "vi" || code == "ar" || ["sv", "nb", "da", "is", "ca", "th", "nah", "yua", "quc", "id", "uk", "qu", "gn", "ur", "ko", "bn"].contains(code) } // Vietnamese: Telex before its pack
    static func translationModelLanguage(_ code: String) -> Locale.Language {
        Locale.Language(identifier: code == "pt" ? "pt-BR" : code == "nb" ? "nb" : code)
    }
    static func fold(_ text: String) -> String {
        var result = "", latin = false
        for scalar in text.lowercased().decomposedStringWithCanonicalMapping.unicodeScalars {
            let mark = CharacterSet.nonBaseCharacters.contains(scalar)
            if mark && latin { continue }
            // Fold version 3 (docs/fold-rules.md): marks are dropped after Latin, Greek and Arabic letters; Cyrillic й and ё stay.
            if !mark {
                let greek = (0x0370...0x03FF).contains(scalar.value) || (0x1F00...0x1FFF).contains(scalar.value)
                let arabic = (0x0600...0x06FF).contains(scalar.value) || (0x0750...0x077F).contains(scalar.value) || (0x08A0...0x08FF).contains(scalar.value)
                    || (0xFB50...0xFDFF).contains(scalar.value) || (0xFE70...0xFEFF).contains(scalar.value)
                latin = (scalar.value < 0x0250 || (0x1E00...0x1EFF).contains(scalar.value) || greek || arabic) && CharacterSet.letters.contains(scalar)
            }
            result.unicodeScalars.append(scalar)
        }
        // Arabic: tatweel goes, alef maqsura reads as ya, ta marbuta as ha, alef wasla as alef (hamza seats and vowel marks went with the marks).
        return result.precomposedStringWithCanonicalMapping.replacingOccurrences(of: "ß", with: "ss").replacingOccurrences(of: "ı", with: "i").replacingOccurrences(of: "’", with: "'").replacingOccurrences(of: "ς", with: "σ")
            .replacingOccurrences(of: "\u{0640}", with: "").replacingOccurrences(of: "\u{0649}", with: "\u{064A}").replacingOccurrences(of: "\u{0629}", with: "\u{0647}").replacingOccurrences(of: "\u{0671}", with: "\u{0627}")
    }
    static func defaultLanguage(_ identifier: String) -> String {
        let locale = Locale(identifier: identifier), code = locale.languageCode ?? "en"
        if code == "zh" { return locale.scriptCode == "Hant" || ["TW","HK","MO"].contains(locale.regionCode ?? "") ? "zh-Hant" : "zh-Hans" }
        return languages.contains(code) ? code : "en"
    }
    static func languageName(_ code: String) -> String { languages.firstIndex(of: code).map { names[$0] } ?? code }
    static func languageDisplayName(_ code: String, locale: Locale = .current) -> String {
        // Chinese names keep their script: "Chinese (Simplified)", "Chinesisch (traditionell)".
        // Owner, 16 Dec 2026: Valencian (not the system's "Catalan"), Sanskrit, Nahuatl and Yucatec Maya are named from
        // ui-localizations.json in the 12 app languages. Mirrors UiText.TRANSLATED_NAMES.
        if ["ca", "sa", "nah", "yua"].contains(code) { return DeviceText.text(languageName(code), language: String(locale.identifier.prefix(2))) }
        if ["quc", "qu", "gn"].contains(code) { return languageName(code) } // the system has no names for them
        // Owner, 16 Dec 2026: Norwegian is named by "no", so it reads "Norwegian", not "Norwegian Bokmål" (the written standard AMK follows).
        let name = (code.hasPrefix("zh-") ? locale.localizedString(forIdentifier: code) : locale.localizedString(forLanguageCode: code == "nb" ? "no" : code)) ?? languageName(code)
        return String(name.prefix(1)).uppercased(with: locale) + String(name.dropFirst())
    }
    static func languagesByDisplayName(_ codes: [String], locale: Locale = .current) -> [String] {
        let names = codes.map { (code: $0, name: languageDisplayName($0, locale: locale)) }
        return names.sorted {
            let order = $0.name.compare($1.name, options: .caseInsensitive, locale: locale)
            return order == .orderedSame ? $0.code < $1.code : order == .orderedAscending
        }.map(\.code)
    }
    static func searchKey(_ text: String) -> String { String(fold(text).filter { isLetter($0) }) }
    static func matches(_ item: Candidate, _ token: String) -> Bool {
        fold(item.word).hasPrefix(fold(token)) || !item.reading.isEmpty && !searchKey(token).isEmpty && searchKey(item.reading).hasPrefix(searchKey(token))
    }
    static func contractions(_ token: String, enabled: [String]) -> [Candidate] {
        guard enabled.contains("en"), token.count >= 2 else { return [] }
        let words = ["don't","doesn't","didn't","can't","couldn't","won't","wouldn't","shouldn't","mustn't","isn't","aren't","wasn't","weren't","I'm","I'd","I'll","I've","you're","you've","you'll","you'd","we're","we've","we'll","we'd","they're","they've","they'll","they'd","let's","that's","what's","who's","where's","here's","there's","it's","he's","she's","haven't","hasn't","hadn't"]
        return words.filter { searchKey($0) == searchKey(token) && fold($0) != fold(token) }.map { Candidate(word: $0, language: "en", score: 250000, reading: $0) }
    }
    private static let sentenceAbbreviations: Set<String> = [
        "mr", "mrs", "ms", "dr", "prof", "sr", "sra", "srta", "dra", "ud", "uds",
        "mme", "mlle", "av", "etc", "vs", "e.g", "i.e", "p.ex", "z.b", "d.h",
        "sig", "sig.ra", "dott", "jr", "kb", "pl", "örn", "sn",
    ]

    static func sentenceStart(_ before: String) -> Bool {
        for index in before.indices.reversed() {
            let character = before[index]
            if character.isNewline { return true }
            if character.isWhitespace || "\"'“”‘’)]}([{¿¡".contains(character) { continue }
            guard character == "." else { return character == "!" || character == "?" }
            let preceding = before[..<index]
            if before.index(after: index) == before.endIndex, preceding.last?.isNumber == true { return false }
            let token = String(preceding.reversed().prefix { isLetter($0) || $0 == "." }.reversed())
            if sentenceAbbreviations.contains(token.lowercased()) { return false }
            let parts = token.split(separator: ".", omittingEmptySubsequences: false)
            return parts.count < 2 || !parts.allSatisfy { $0.count == 1 }
        }
        return true
    }
    static func isLetter(_ c: Character) -> Bool {
        c.unicodeScalars.contains { CharacterSet.letters.contains($0) }
    }
    static func prefix(_ text: String) -> String {
        String(text.reversed().prefix { isLetter($0) || $0 == "'" || $0 == "’" || $0 == "-" }.reversed().drop { $0 == "-" })
    }
    static func wordAtCursor(before: String, after: String) -> String {
        let left = prefix(before)
        let right = String(after.prefix { isLetter($0) || $0 == "'" || $0 == "’" || $0 == "-" })
        return left + right
    }
    static func lastWord(_ text: String) -> String {
        let trimmed = text.reversed().drop { !isLetter($0) }
        return String(trimmed.prefix { isLetter($0) || $0 == "'" || $0 == "’" || $0 == "-" }.reversed().drop { $0 == "-" })
    }
    struct Replacement: Equatable {
        let deleteCharacters: Int
        let text: String
        let selection: Bool
        var deleteAfter: Int = 0
    }
    static func replacement(before: String, selected: String, after: String, expected: String, value: String, sentenceCase: Bool = false, preserveCase: Bool = true, language: String? = nil) -> Replacement? {
        guard !expected.isEmpty, !value.isEmpty else { return nil }
        func cased(_ context: String) -> String {
            let locale = Locale(identifier: language == "tr" ? "tr" : "en_US_POSIX")
            if preserveCase && expected.count > 1 && expected == expected.uppercased() { return value.uppercased(with: locale) }
            if preserveCase && expected.first?.isUppercase == true || sentenceCase && sentenceStart(context) { return String(value.prefix(1)).uppercased(with: locale) + String(value.dropFirst()) }
            return value
        }
        if selected.isEmpty, let next = after.first, isLetter(next) {
            let left = prefix(before), right = String(after.prefix { isLetter($0) || $0 == "'" || $0 == "’" || $0 == "-" })
            guard left + right == expected else { return nil }
            let context = String(before.dropLast(left.count))
            if let previous = context.last, isLetter(previous) || previous.isNumber || previous == "_" { return nil }
            if let next = after.dropFirst(right.count).first, next.isNumber || next == "_" { return nil }
            return Replacement(deleteCharacters: left.count, text: cased(context), selection: false, deleteAfter: right.count)
        }
        if let next = after.first, isLetter(next) || next.isNumber { return nil }
        if !selected.isEmpty {
            guard selected.trimmingCharacters(in: .whitespacesAndNewlines) == expected else { return nil }
            if let previous = before.last, isLetter(previous) { return nil }
            guard let range = selected.range(of: expected) else { return nil }
            return Replacement(deleteCharacters: 0, text: String(selected[..<range.lowerBound]) + cased(before + String(selected[..<range.lowerBound])) + String(selected[range.upperBound...]), selection: true)
        }
        let trailing = String(before.reversed().prefix { !isLetter($0) }.reversed())
        let body = String(before.dropLast(trailing.count))
        guard body.hasSuffix(expected) else { return nil }
        if let previous = body.dropLast(expected.count).last, isLetter(previous) || previous.isNumber || previous == "_" { return nil }
        guard !trailing.contains(where: { $0.isNumber || isLetter($0) }) else { return nil }
        // UITextDocumentProxy.deleteBackward deletes grapheme clusters, not UTF-16 units.
        let context = String(before.dropLast(expected.count + trailing.count))
        return Replacement(deleteCharacters: expected.count + trailing.count, text: cased(context) + trailing, selection: false)
    }
    static func caseLike(_ word: String, _ token: String, language: String? = nil) -> String {
        let locale = Locale(identifier: language == "tr" ? "tr" : "en_US_POSIX")
        guard let first = token.first, first.isUppercase else { return word }
        if token.count > 1 && token == token.uppercased() { return word.uppercased(with: locale) }
        return String(word.prefix(1)).uppercased(with: locale) + String(word.dropFirst())
    }
    static func score(word: String, token: String, rank: Int, context: Int) -> Int {
        let frequency = rank < 100_000 ? 100_000 - rank : -100_000 - min(rank, 1_000_000)
        let exact = word.lowercased() == token.lowercased() ? 10_000 : 0
        let accent = rank < 5_000 && fold(word) == fold(token) && word.lowercased() != token.lowercased() ? 15_000 : 0
        return frequency + exact + accent + min(context, 4) * 15_000
    }
    /// P6 item 3: completions in the detected sentence language outrank every other language's.
    static let detectedLanguageBonus = 150_000
    static func score(word: String, token: String, rank: Int, context: Int, detected: Bool) -> Int {
        score(word: word, token: token, rank: rank, context: context) + (detected ? detectedLanguageBonus : 0)
    }
    /// Corrections only exist for unrecognised words, so they lead the strip, cheapest first.
    static func correctionScore(_ cost: Double) -> Int { 600_000 - Int((cost * 10_000).rounded()) }
    struct Candidate {
        let word: String
        var language: String
        let score: Int
        var languages: [String] = []
        var nativeSpelling: Bool = true
        var reading: String = ""
        /// P6 item 2: a typo correction or missing-space split, not a completion of the typed letters.
        var correction: Bool = false
        /// One of the user's own words ("Your words"), shown before everything else for a matching prefix.
        var personal: Bool = false
        /// The pack's vocabulary rank, or -1 when the candidate didn't come from a pack's vocabulary.
        var rank: Int = -1
    }
    /// 2: a known word; 1: no pack rank; 0: a rare word (rank at or above LanguageDetector.knownRank). Mirrors SuggestionRanking.tier.
    static func tier(_ rank: Int) -> Int { rank < 0 ? 1 : rank < LanguageDetector.knownRank ? 2 : 0 }
    /// The language a shown word carries when several packs share its spelling: a known word before an unranked one
    /// before a rare one, then the score (owner, 3 Dec 2026: "lenni show as german"). Mirrors SuggestionRanking.lead.
    static func lead(_ chosen: Candidate, _ input: [Candidate]) -> Candidate {
        var best = chosen
        for s in input where !s.correction && !s.personal && s.word == chosen.word {
            let t = tier(s.rank), b = tier(best.rank)
            if t > b || (t == b && s.score > best.score) { best = s }
        }
        return best
    }
    static func top(_ input: [Candidate], prefix: String, limit: Int = 3) -> [Candidate] {
        guard limit > 0 else { return [] }
        let foldedPrefix = fold(prefix)
        let lowercasePrefix = prefix.lowercased()
        let preferred = DeviceText.dictionaryBundle.languagePreferences[foldedPrefix]?.first { code in input.contains { $0.language == code && $0.word.lowercased() == lowercasePrefix } }
        let literal = input.filter { $0.word.lowercased() == lowercasePrefix }.map(\.score).max()
        // Owner, 9 Dec 2026 ("ra" in HU/IT/EN before "rá"): an exact spelling only leads when the user typed accents
        // ("über", "répa"). Typed without accents, the word and its accented forms compete on frequency and the detected
        // sentence language, without the fixed exact and accent bonuses (so "que" stays before "qué", and "rá" leads "ra").
        // scripts/sweep-accent-ranking.py measures it on the v9 packs; a much stronger exact word still hides rare variants.
        let typedMarks = foldedPrefix != lowercasePrefix
        let restoreAccents = !typedMarks
        let pool = input.filter { candidate in
            guard candidate.correction || matches(candidate, prefix) else { return false }
            if let literal, fold(candidate.word) == foldedPrefix, candidate.word.lowercased() != lowercasePrefix, literal - candidate.score >= 20_000 { return false }
            return true
        }
        // Owner, 11 Dec 2026 (every language tested on the Pixel): ratios on the packs' ranks. Mirrors SuggestionRanking.
        let demoted = rareWholeWords(pool, folded: foldedPrefix)
        let accentLead = accentLead(pool, prefix: lowercasePrefix, folded: foldedPrefix)
        let ranked = pool.enumerated().map { index, candidate in
            (candidate: candidate, literal: candidate.word.lowercased() == lowercasePrefix,
             // Owner, 11 Dec 2026 (typing Hungarian "jaro"): a rare word of another language spelled the same ("jaro", en
             // rank 83,871, shown "Jaro") came before "járó" and the Hungarian words. Only known words (or the user's own
             // and unranked ones) get the whole-word lead; rare ones compete on score with the completions.
             wholeWord: restoreAccents && fold(candidate.word) == foldedPrefix && candidate.rank < LanguageDetector.knownRank && !demoted.contains(index),
             phrase: candidate.word.contains(where: \.isWhitespace),
             frequency: accentLead[index] ?? frequency(candidate, prefix: lowercasePrefix, folded: foldedPrefix))
        }.sorted { left, right in
            // Owner, 28 Nov 2026: the user's own words come first, ahead of corrections and dictionary words.
            if left.candidate.personal != right.candidate.personal { return left.candidate.personal }
            if typedMarks && left.literal != right.literal { return left.literal }
            if left.candidate.correction != right.candidate.correction { return left.candidate.correction }
            // Splits are phrases; among corrections only the cost decides.
            if left.candidate.correction { return left.candidate.score > right.candidate.score }
            if left.literal, right.literal, let preferred, (left.candidate.language == preferred) != (right.candidate.language == preferred) {
                return left.candidate.language == preferred
            }
            if left.wholeWord != right.wholeWord { return left.wholeWord }
            if left.wholeWord && left.frequency != right.frequency { return left.frequency > right.frequency }
            if !prefix.contains(where: \.isWhitespace) && left.phrase != right.phrase { return !left.phrase }
            return left.candidate.score > right.candidate.score
        }
        let sorted = latinFirst(withoutRareVariants(ranked, prefix: lowercasePrefix) { $0.candidate }, prefix: prefix) { $0.candidate }
        var result: [Candidate] = [], seen = Set<String>(), languageSet = Set<String>()
        func add(_ item: Candidate) {
            // Owner, 9 Dec 2026: a rare form that differs only by capitals ("Ra" 265,318, "RA" 351,537) never takes a slot next
            // to its common spelling ("ra"); two known words ("fall", "Fall") both stay. Mirrors SuggestionRanking.add.
            if item.rank >= LanguageDetector.knownRank && result.contains(where: { $0.word.lowercased() == item.word.lowercased() }) { return }
            if seen.insert(item.word).inserted { result.append(item); languageSet.insert(item.language) }
        }
        guard let first = sorted.first?.candidate else { return [] }
        add(first)
        for match in sorted.prefix(while: { $0.wholeWord }) where result.count < limit { add(match.candidate) }
        // Typed in Latin letters, another script never joins through this language spread (闹 before Naomi for "nao").
        let latinPrefix = latinLetters(prefix)
        if first.score < 500_000 && result.count < min(3, limit) {
            for code in languages where !languageSet.contains(code) {
                if let candidate = sorted.first(where: { $0.candidate.language == code && $0.candidate.score >= first.score - 20_000 && !seen.contains($0.candidate.word) && (!latinPrefix || latinLetters($0.candidate.word)) })?.candidate { add(candidate) }
                if result.count == min(3, limit) { break }
            }
        }
        for match in sorted where result.count < limit { add(match.candidate) }
        return result.map { chosen in
            var grouped = chosen
            let lead = chosen.correction || chosen.personal ? chosen : AMKCore.lead(chosen, input)
            grouped.language = lead.language; grouped.rank = lead.rank
            let matching = input.filter { $0.word == chosen.word && ($0.nativeSpelling || $0.language == chosen.language || $0.language == lead.language) }.map(\.language)
            grouped.languages = languages.filter { matching.contains($0) }
            if !grouped.languages.contains(chosen.language) { grouped.languages.append(chosen.language) }
            return grouped
        }
    }
    /// The score without the fixed exact (+10,000) and accent (+15,000) bonuses.
    static func frequency(_ candidate: Candidate, prefix lowercasePrefix: String, folded: String) -> Int {
        candidate.score - (candidate.word.lowercased() == lowercasePrefix ? 10_000 : ((candidate.rank >= 0 && candidate.rank < 5_000 && fold(candidate.word) == folded) ? 15_000 : 0))
    }
    /// The typed letters are a word far rarer than a completion of the same language ("спасиб" 42,422 vs спасибо 64).
    static let rareWholeRatio = 100
    /// An accented spelling within this factor of the typed letters' rank leads it ("perché" 80 vs "perche" 64).
    static let accentLeadRatio = 2
    /// A spelling this much rarer than the best spelling of the same letters is a misspelling ("kőszőnőm" 54,187 vs 64).
    static let rareVariantRatio = 50
    /// Indexes of whole words that lose the whole-word lead to a much more common completion in their own language.
    static func rareWholeWords(_ items: [Candidate], folded: String) -> Set<Int> {
        var out = Set<Int>()
        for (index, whole) in items.enumerated() where !whole.personal && !whole.correction && whole.rank >= 0 && fold(whole.word) == folded {
            if items.contains(where: { !$0.personal && !$0.correction && $0.rank >= 0 && $0.language == whole.language && fold($0.word) != folded && $0.rank * rareWholeRatio < whole.rank }) { out.insert(index) }
        }
        return out
    }
    /// Accented spellings of the typed letters (4+ letters) close to the unaccented word's rank take its frequency + 1.
    static func accentLead(_ items: [Candidate], prefix lowercasePrefix: String, folded: String) -> [Int: Int] {
        var out: [Int: Int] = [:]
        guard folded.count >= 4 else { return out }
        for plain in items where !plain.personal && !plain.correction && plain.rank >= 0 && plain.word.lowercased() == lowercasePrefix {
            for (index, marked) in items.enumerated() where !marked.personal && !marked.correction && marked.rank >= 0 && marked.language == plain.language
                && marked.word.lowercased() != lowercasePrefix && fold(marked.word) == folded && marked.rank <= plain.rank * accentLeadRatio {
                out[index] = max(out[index] ?? Int.min, frequency(plain, prefix: lowercasePrefix, folded: folded) + 1)
            }
        }
        return out
    }
    /// Drops spellings far rarer than the best spelling of the same letters in the same language (never the user's own,
    /// nor the letters exactly as typed).
    static func withoutRareVariants<T>(_ items: [T], prefix lowercasePrefix: String, candidate: (T) -> Candidate) -> [T] {
        var best: [String: Int] = [:]
        for item in items.map(candidate) where !item.personal && !item.correction && item.rank >= 0 {
            let key = item.language + "\n" + fold(item.word); best[key] = min(best[key] ?? Int.max, item.rank)
        }
        return items.filter { item in
            let c = candidate(item)
            guard !c.personal, !c.correction, c.word.lowercased() != lowercasePrefix, let top = best[c.language + "\n" + fold(c.word)] else { return true }
            return !(c.rank >= 2000 && c.rank > top * rareVariantRatio)
        }
    }
    static func withoutRareVariants(_ items: [Candidate], prefix: String) -> [Candidate] { withoutRareVariants(items, prefix: prefix.lowercased()) { $0 } }
    /// Typed in Latin letters, words in other scripts (方針, चित्त) come after the Latin ones, at most one of them.
    static func latinFirst<T>(_ items: [T], prefix: String, candidate: (T) -> Candidate) -> [T] {
        guard latinLetters(prefix) else { return items }
        var latin: [T] = [], other: [T] = []
        for item in items { let c = candidate(item); if c.personal || c.correction || latinLetters(c.word) { latin.append(item) } else { other.append(item) } }
        if let first = other.first { latin.append(first) }
        return latin
    }
    /// True when the text has letters and all of them are Latin (Basic Latin to Latin Extended Additional).
    static func latinLetters(_ text: String) -> Bool {
        var any = false
        for scalar in text.unicodeScalars where scalar.properties.isAlphabetic {
            any = true
            if !(scalar.value < 0x250 || (scalar.value >= 0x1E00 && scalar.value < 0x1F00)) { return false }
        }
        return any
    }
    static var emojiGroups: [[String]] { EmojiCatalog.groups.map { $0.map(\.value) } }
    static func accents(_ letter: String, enabled: [String]) -> [String] {
        let entries = ["es":"aá eé ií oó uúü nñ", "de":"aä oö uü sß", "fr":"aàâ eéèêë iîï oô uùûü yÿ cç", "it":"aà eèé iì oò uù", "hu":"aá eé ií oóöő uúüű", "pt":"aáàâã eéê ií oóôõ uú cç", "tr":"cç gğ iıİ oö sş uü",
                       // P6 item 13: Russian ё and ъ on е and ь; Polish and Czech letters; Dutch ë ï é.
                       "ru":"её ьъ", "pl":"aą cć eę lł nń oó sś zźż", "cs":"aá cč dď eéě ií nň oó rř sš tť uúů yý zž", "nl":"eéëè iïí oöó uü aá",
                       // Greek tonos and dialytika; Latin macrons (owner, 28 Nov 2026).
                       "el":"αά εέ ηή ιίϊΐ οό υύϋΰ ωώ", "la":"aā eē iī oō uū yȳ", "ar":"اأإآٱ ىئ وؤ هة", "sv":"aåä oö eé", "nb":"aæå oøó eéèê", "da":"aæå oøó eé", "is":"aáæ dð eé ií oóö uú yý tþ", "ca":"aàá eèé iíï oòó uúü cç l·", "nah":"aā eē iī oō", "yua":"aáà eéè iíì oóò uúù", "quc":"aä eë iï oö uü", "uk":"гґ", "qu":"nñ", "gn":"aã eẽ iĩ oõ uũ yỹ nñ gg̃", "ur":"اآ تٹث دڈذ رڑ زذژظض حخ عغ سصث طظ ہۂۃ یئ وؤ"]
        var result: [String] = []
        // The original seven are always offered, as before; the new four only when enabled.
        for code in ["es", "de", "fr", "it", "hu", "pt", "tr", "ru", "pl", "cs", "nl", "el", "la"] where !["ru", "pl", "cs", "nl", "el", "la"].contains(code) || enabled.contains(code) {
            for group in (entries[code] ?? "").split(separator: " ") where group.hasPrefix(letter) {
                for character in group.dropFirst() {
                    let value = String(character); if !result.contains(value) { result.append(value) }
                }
            }
        }
        return result
    }
}

/// The suggestion bar belongs to one word. While that word is typed on ("kik", "kike") the bar stays until the new
/// lookup replaces it; for any other word (the next word, a word after a deletion) it is cleared at once.
enum KeyboardStrip {
    static func stale(shownFor shown: String?, now word: String) -> Bool {
        guard let shown, !shown.isEmpty else { return false }
        let before = AMKCore.fold(shown), current = AMKCore.fold(word)
        return current.isEmpty || !current.hasPrefix(before)
    }
}
