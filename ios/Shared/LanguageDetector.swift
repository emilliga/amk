import Foundation

/// Detects the language of the sentence being typed (P6 item 3), so suggestions in that
/// language rank first. Mirrors src/com/emili/adaptivekeyboard/LanguageDetector.java:
/// the last few completed words of the sentence give evidence by frequency, split evenly
/// between the enabled languages that share a word, plus letters only some languages use.
enum LanguageDetector {
    static let window = 6
    static let knownRank = 50_000
    static let minimum = 0.6, margin = 0.3
    private static let letters: [(Character, [String])] = [
        ("ñ", ["es"]), ("¿", ["es"]), ("¡", ["es"]), ("ß", ["de"]), ("ä", ["de"]), ("ö", ["de", "hu", "tr"]), ("ü", ["de", "hu", "tr"]),
        ("ő", ["hu"]), ("ű", ["hu"]), ("ç", ["fr", "pt", "tr"]), ("ã", ["pt"]), ("õ", ["pt"]), ("ğ", ["tr"]), ("ş", ["tr"]), ("ı", ["tr"]),
        ("â", ["fr", "pt", "tr"]), ("ê", ["fr", "pt"]), ("î", ["fr"]), ("û", ["fr"]), ("ë", ["fr"]), ("ï", ["fr"]), ("è", ["fr", "it"]), ("ù", ["fr", "it"]),
        ("à", ["fr", "it", "pt"]), ("ì", ["it"]), ("ò", ["it"]), ("ô", ["fr", "pt"]), ("á", ["es", "hu", "pt", "cs"]), ("í", ["es", "hu", "pt", "cs"]), ("ó", ["es", "hu", "pt", "it", "pl", "cs"]),
        ("ú", ["es", "hu", "pt", "cs"]), ("é", ["es", "fr", "it", "hu", "pt", "cs"]),
        // P6 item 13: Polish and Czech share no letter beyond ó, so these never confuse the two.
        ("ą", ["pl"]), ("ę", ["pl"]), ("ł", ["pl"]), ("ń", ["pl"]), ("ś", ["pl"]), ("ź", ["pl"]), ("ż", ["pl"]), ("ć", ["pl"]),
        ("ě", ["cs"]), ("ř", ["cs"]), ("ů", ["cs"]), ("č", ["cs"]), ("ď", ["cs"]), ("ň", ["cs"]), ("š", ["cs"]), ("ť", ["cs"]), ("ž", ["cs"]), ("ý", ["cs"]),
        ("ā", ["la"]), ("ē", ["la"]), ("ī", ["la"]), ("ō", ["la"]), ("ū", ["la"]), ("ȳ", ["la"])
    ]
    /// P6 item 13: letter pairs typical of one language when typed without diacritics.
    private static let pairs: [(String, [String])] = [
        ("ij", ["nl"]), ("aa", ["nl"]), ("uu", ["nl"]), ("oe", ["nl"]),
        ("rz", ["pl"]), ("cz", ["pl"]), ("sz", ["pl", "hu"]), ("dz", ["pl", "hu"]),
        ("ou", ["cs", "fr", "en"]), ("ch", ["cs", "pl", "de", "fr"])
    ]
    /// Any Cyrillic letter: Russian is the only Cyrillic-script language AMK offers.
    /// Any Greek letter: Greek is the only Greek-script language AMK offers.
    /// Any Thai letter: Thai is the only Thai-script language AMK offers.
    static func thai(_ word: String) -> Bool { word.unicodeScalars.contains { (0x0E01...0x0E5B).contains($0.value) } }
    static func arabic(_ word: String) -> Bool { word.unicodeScalars.contains { (0x0600...0x06FF).contains($0.value) || (0x0750...0x077F).contains($0.value) || (0xFB50...0xFDFF).contains($0.value) || (0xFE70...0xFEFF).contains($0.value) } }
    static func greek(_ word: String) -> Bool { word.unicodeScalars.contains { (0x0370...0x03FF).contains($0.value) || (0x1F00...0x1FFF).contains($0.value) } }
    static func cyrillic(_ word: String) -> Bool { word.unicodeScalars.contains { (0x400...0x4FF).contains($0.value) } }
    /// Arabic or Urdu by script (owner, 15 Dec 2026), mirroring the Android LanguageDetector.arabicLanguage.
    static func arabicLanguage(_ word: String, enabled: [String]) -> String? {
        let ar = enabled.contains("ar"), ur = enabled.contains("ur")
        if !ar && !ur { return nil }
        if ar != ur { return ar ? "ar" : "ur" }
        for c in word { if "ٹڈڑںھےکیگپچژۂۃ".contains(c) { return "ur" }; if "ةكيىأإ".contains(c) { return "ar" } }
        return nil
    }
    /// Russian or Ukrainian by script (owner, 15 Dec 2026), mirroring the Android LanguageDetector.cyrillicLanguage.
    static func cyrillicLanguage(_ word: String, enabled: [String]) -> String? {
        let ru = enabled.contains("ru"), uk = enabled.contains("uk")
        if !ru && !uk { return nil }
        if ru != uk { return ru ? "ru" : "uk" }
        for c in word.lowercased() { if "іїєґ".contains(c) { return "uk" }; if "ыэъё".contains(c) { return "ru" } }
        return nil
    }

    /// The detected language, or nil when the evidence is too weak or too close to call.
    /// `rank` returns a folded word's rank in one language (1 = most frequent), or nil.
    static func detect(_ before: String, enabled: [String], rank: (String, String) -> Int?) -> String? {
        let values = scores(before, enabled: enabled, rank: rank)
        var best: String?, top = 0.0, second = 0.0
        for code in enabled {
            let value = values[code] ?? 0
            if value > top { second = top; top = value; best = code } else if value > second { second = value }
        }
        guard let best, top >= minimum, top - second >= margin else { return nil }
        return best
    }

    /// A whole phrase as detector input: its closing sentence end ("。", "!") is dropped so the last sentence
    /// isn't empty, and a space completes the last word.
    static func phrase(_ text: String) -> String {
        text.replacingOccurrences(of: "[\\s.!?。！？।॥…\"'”’)）]+$", with: "", options: .regularExpression) + " "
    }

    /// Completed words of the current sentence, most recent last; the word being typed is not evidence.
    static func recentWords(_ before: String) -> [String] {
        let typing = AMKCore.prefix(before)
        let text = String(before.dropLast(typing.count))
        let sentence = text.split(omittingEmptySubsequences: false) { $0 == "." || $0 == "!" || $0 == "?" || $0 == "。" || $0 == "！" || $0 == "？" || $0 == "।" || $0 == "॥" || $0.isNewline }.last.map(String.init) ?? ""
        let words = sentence.split { !(AMKCore.isLetter($0) || $0 == "’" || $0 == "'" || $0 == "¿" || $0 == "¡" || $0 == "-") }.map(String.init)
        return Array(words.suffix(window))
    }

    static func scores(_ before: String, enabled: [String], rank: (String, String) -> Int?) -> [String: Double] {
        var scores: [String: Double] = [:]
        for code in enabled { scores[code] = 0 }
        guard enabled.count >= 2 else { return scores }
        let words = recentWords(before)
        for (index, word) in words.enumerated() {
            let recency = pow(0.85, Double(words.count - 1 - index))
            let folded = AMKCore.fold(word.filter { $0 != "¿" && $0 != "¡" })
            var evidence: [String: Double] = [:]
            for code in enabled {
                guard !folded.isEmpty, let value = rank(code, folded), value >= 0, value < knownRank else { continue }
                evidence[code] = value < 1000 ? 1.0 : value < 10_000 ? 0.7 : 0.4
            }
            // A Cyrillic word is Russian evidence whatever the packs say (script detection).
            if cyrillic(word) { if let code = cyrillicLanguage(word, enabled: enabled) { evidence = [code: 1.0] } else { evidence = evidence.filter { ["ru", "uk"].contains($0.key) } } }
            if enabled.contains("el") && greek(word) { evidence = ["el": 1.0] }
            if arabic(word) { if let code = arabicLanguage(word, enabled: enabled) { evidence = [code: 1.0] } else { evidence = evidence.filter { ["ar", "ur"].contains($0.key) } } }
            if enabled.contains("th") && thai(word) { evidence = ["th": 1.0] }
            if enabled.contains("bn") && word.unicodeScalars.contains(where: Bengali.bengali) { evidence = ["bn": 1.0] }
            if enabled.contains("ko") && word.unicodeScalars.contains(where: HangulInput.hangul) { evidence = ["ko": 1.0] }
            // A Devanagari word is Hindi or Sanskrit evidence (owner, 1 Dec 2026).
            if Devanagari.hasDevanagari(word), let indic = Devanagari.language(word, enabled: enabled, rank: rank) { evidence = [indic: 1.0] }
            // Hanzi have no spaces, so a whole Chinese sentence arrives as one "word" (owner, 1 Dec 2026).
            if HanText.hasHan(word) { evidence = HanText.language(word, enabled: enabled, rank: rank).map { [$0: 1.0] } ?? [:] }
            share(&scores, evidence, recency)
            let lower = word.lowercased()
            for (pair, codes) in pairs where lower.contains(pair) {
                var marks: [String: Double] = [:]
                for code in codes where enabled.contains(code) { marks[code] = 0.3 }
                share(&scores, marks, recency)
            }
            for (letter, codes) in letters where lower.contains(letter) {
                var marks: [String: Double] = [:]
                for code in codes where enabled.contains(code) { marks[code] = 0.6 }
                share(&scores, marks, recency)
            }
        }
        return scores
    }

    // Split a word's evidence between the languages that share it.
    private static func share(_ scores: inout [String: Double], _ evidence: [String: Double], _ weight: Double) {
        for (code, value) in evidence { scores[code, default: 0] += value * weight / Double(evidence.count) }
    }
}
