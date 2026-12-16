import Foundation

/// Curated source-checked defaults, not a trained contextual translator.
struct ConversationLexicon: Decodable {
    private final class ResourceAnchor: NSObject {}
    typealias Sense = DeviceText.DictionarySense
    struct ReviewedPhrase: Decodable {
        let source: String
        let terms: [String: String]
    }
    let senses: [Sense]
    var iosSenses: [Sense]? = nil
    var reviewedPhrases: [ReviewedPhrase]? = nil
    func reviewedPhrase(_ text: String) -> ReviewedPhrase? {
        let normalized = text.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        return reviewedPhrases?.first { $0.terms[$0.source]?.lowercased() == normalized }
    }
    /// The Owl only needs the small conversation file until it requests a dictionary lookup.
    static func reviewedPhraseFromCore(_ text: String) -> ReviewedPhrase? { core.reviewedPhrase(text) }
    let labels: [String: [String]]
    var contextRequired: [String: [String]]? = nil
    func requiresContext(_ language: String?, _ word: String) -> Bool {
        guard let language else { return false }
        return contextRequired?[language]?.contains { AMKCore.fold($0) == AMKCore.fold(word) } ?? false
    }
    static func load() -> ConversationLexicon { bundled }
    private static let core: ConversationLexicon = {
        let bundle = Bundle(for: ResourceAnchor.self)
        guard let url = bundle.url(forResource: "conversation-core", withExtension: "json"),
              let data = try? Data(contentsOf: url), let value = try? JSONDecoder().decode(Self.self, from: data) else { return Self(senses: [], labels: [:]) }
        return value
    }()
    private static let bundled: ConversationLexicon = {
        let value = Self.core
        let supplement = Self.supplement
        let core = value.senses + (value.iosSenses ?? [])
        let existing = Set(core.map(\.id))
        return Self(senses: core + supplement.senses.filter { !existing.contains($0.id) }, reviewedPhrases: value.reviewedPhrases, labels: value.labels, contextRequired: value.contextRequired)
    }()
    static func completedPhraseFromCore(before: String, enabled: [String]) -> String { core.completedPhrase(before: before, enabled: enabled) }
    static var supplement: DeviceText.DictionaryBundle { DeviceText.dictionaryBundle }
    static var defaults: [String: String] { supplement.defaults }
    static var languagePreferences: [String: [String]] { supplement.languagePreferences }
    func preferredLanguage(_ word: String, enabled: [String]) -> String? {
        Self.languagePreferences[AMKCore.fold(word)]?.first { enabled.contains($0) }
    }
    func terms(id: String, language: String) -> [String] { senses.first { $0.id == id }?.terms[language] ?? [] }
    func priority(id: String, language: String, word: String, before: String, after: String) -> Int {
        if Self.defaults[language + ":" + AMKCore.fold(word)] == id { return 900 }
        guard let sense = senses.first(where: { $0.id == id }) else { return 0 }
        if language == "es", AMKCore.fold(word) == "bastante" {
            let context = AMKCore.fold(before).trimmingCharacters(in: .whitespacesAndNewlines)
            let following = AMKCore.fold(after).trimmingCharacters(in: .whitespacesAndNewlines)
            if context.range(of: #"(?:tengo|tienes|tenemos|hay|tienen|tenia|tendre)\s+bastante\s*$"#, options: .regularExpression) != nil { return sense.concept == "enough" ? 300 : 0 }
            if following.range(of: #"^(?:bueno|buena|bien|mal|lejos|cerca|cansado|cansada|grande)(?:\b.*)?$"#, options: .regularExpression) != nil { return sense.concept == "quite" ? 300 : 0 }
        }
        // Reviewed conversational senses precede imported dictionary homographs
        // (gracias: thanking someone, rather than the prayer before a meal).
        // Dictionary-only supplements must never receive this editorial boost.
        return sense.concept == "enough" ? 20 : sense.dictionaryOnly == true ? 100 : 600
    }
    func phrasePrefix(before: String, word: String) -> String {
        guard word.contains(" ") else { return AMKCore.prefix(before) }
        // Spaces are ignored, so a missing-space correction ("Holacomo" → "Hola como", owner, 8 Dec 2026) replaces
        // what was typed instead of doing nothing. Mirrors WordContext.phrasePrefix (Android).
        let target = AMKCore.fold(word).replacingOccurrences(of: " ", with: "")
        for count in stride(from: min(before.count, word.count), through: 3, by: -1) {
            let suffix = String(before.suffix(count))
            if let previous = before.dropLast(count).last, AMKCore.isLetter(previous) || previous.isNumber || previous == "_" { continue }
            let typed = AMKCore.fold(suffix).replacingOccurrences(of: " ", with: "")
            if !typed.isEmpty && target.hasPrefix(typed) { return suffix }
        }
        return ""
    }
    func suggestions(before: String, enabled: [String]) -> [AMKCore.Candidate] {
        var seen = Set<String>(), result: [AMKCore.Candidate] = []
        for sense in senses where sense.dictionaryOnly != true { for code in enabled {
            if let word = sense.terms[code]?.first, word.contains(" "), !phrasePrefix(before: before, word: word).isEmpty, seen.insert(word).inserted {
                result.append(.init(word: word, language: code, score: 0))
            }
        } }
        return result
    }
    /// Bundled conversational words remain useful while full packs are downloading.
    private static let starterWords: [String: [(word: String, rank: Int, folded: String)]] = {
        let data = DeviceText.load("starter-vocabulary")
        let packs = data["packs"] as? [String: [String: Any]] ?? [:]
        return packs.mapValues { pack in
            (pack["words"] as? [[Any]] ?? []).compactMap { entry -> (word: String, rank: Int, folded: String)? in
                guard entry.count == 2, let word = entry[0] as? String, let rank = entry[1] as? Int else { return nil }
                return (word, rank, AMKCore.fold(word))
            }
        }
    }()
    func starterSuggestions(before: String, enabled: [String]) -> [AMKCore.Candidate] {
        let prefix = AMKCore.prefix(before), folded = AMKCore.fold(prefix)
        guard !prefix.isEmpty else { return [] }
        var result: [AMKCore.Candidate] = enabled.flatMap { code in
            (Self.starterWords[code] ?? []).filter { $0.folded.hasPrefix(folded) }.map { word, rank, _ in
                AMKCore.Candidate(word: AMKCore.caseLike(word, prefix, language: code), language: code, score: AMKCore.score(word: word, token: prefix, rank: rank, context: 0))
            }
        }
        for sense in senses { for code in enabled { for word in sense.terms[code] ?? [] {
            if !word.contains(where: \.isWhitespace), AMKCore.fold(word).hasPrefix(folded), !result.contains(where: { $0.language == code && ($0.word.lowercased() == word.lowercased()) }) {
                result.append(.init(word: AMKCore.caseLike(word, prefix), language: code, score: 20000 - word.count))
            }
        } } }
        return result
    }
    func starterMeanings(_ word: String, enabled: [String], preferred: String?) -> [(Sense, String)] {
        let exact = enabled.filter { code in senses.contains { ($0.terms[code] ?? []).contains { $0.lowercased() == word.lowercased() } } }
        let ranked = exact + enabled.filter { !exact.contains($0) }
        let first = preferred ?? preferredLanguage(word, enabled: enabled)
        let ordered = preferred.map { [$0] } ?? first.map { first in [first] + ranked.filter { $0 != first } } ?? ranked
        for code in ordered where enabled.contains(code) {
            guard !requiresContext(code, word) else { continue }
            let matches = senses.filter { sense in (sense.terms[code] ?? []).contains { AMKCore.fold($0) == AMKCore.fold(word) } }
            if !matches.isEmpty {
                return matches.sorted { priority(id: $0.id, language: code, word: word, before: "", after: "") > priority(id: $1.id, language: code, word: word, before: "", after: "") }.map { ($0, code) }
            }
        }
        for code in ordered where enabled.contains(code) {
            guard let lemma = Self.nounLemma(word, code: code) else { continue }
            let matches = senses.filter { ($0.terms[code] ?? []).contains(lemma) }
            if !matches.isEmpty {
                return matches.map { sense in
                    let terms = sense.terms
                    var pluralTerms = terms
                    for language in enabled {
                        pluralTerms[language] = terms[language]?.map { Self.nounPlurals[language]?[$0] ?? $0 }
                    }
                    return (Sense(id: sense.id, concept: sense.concept, terms: pluralTerms, definition: sense.definition, dictionaryOnly: sense.dictionaryOnly), code)
                }
            }
        }
        return []
    }
    private static let nounPlurals = supplement.nounPlurals
    static func nounLemma(_ word: String, code: String) -> String? {
        let candidates = [word.lowercased()] + hungarianPluralBases(word, code: code)
        for candidate in candidates {
            if let lemma = nounPlurals[code]?.first(where: { $0.value.lowercased() == candidate })?.key { return lemma }
        }
        return nil
    }
    static func hungarianPluralBases(_ word: String, code: String) -> [String] {
        guard code == "hu" else { return [] }
        let lower = word.lowercased()
        // Accusative plural: fotók + at, képek + et. Require a verified plural
        // ending in k in the caller; never interpret arbitrary stripped text.
        for suffix in ["at", "et", "ot", "öt"] where lower.hasSuffix("k" + suffix) {
            return [String(lower.dropLast(suffix.count))]
        }
        return []
    }
    func completedPhrase(before: String, enabled: [String]) -> String {
        let text = String(before.reversed().drop { $0.isWhitespace || ".!?;,:".contains($0) }.reversed())
        guard text.contains(" ") else { return "" }
        var best = ""
        for sense in senses where sense.dictionaryOnly != true { for code in enabled { for word in sense.terms[code] ?? [] where word.contains(" ") && word.count > best.count {
            guard text.count >= word.count, AMKCore.fold(String(text.suffix(word.count))) == AMKCore.fold(word) else { continue }
            if let previous = text.dropLast(word.count).last, AMKCore.isLetter(previous) || previous.isNumber || previous == "_" { continue }
            best = String(text.suffix(word.count))
        } } }
        return best
    }
}
