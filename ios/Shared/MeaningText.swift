import Foundation

/// P6 item 9: which definitions the meanings panel shows, and in which language. Mirrors
/// src/com/emili/adaptivekeyboard/MeaningText.java. v2 direct rows label their sense with the
/// source word ("loco") or a translation ("fou") far more often than with a gloss; the sense
/// path's labels are English definitions. Show real definitions in the phone's language, else
/// English, else the word's own language, and never a word that is only a translation.
enum MeaningText {
    struct Shown {
        let language: String
        var texts: [String] = []
        /// For each text, the index of its meaning.
        var items: [Int] = []
        var isEmpty: Bool { texts.isEmpty }
    }

    /// A definition says something the translation words don't: never just a word from this lookup.
    static func isDefinition(_ label: String?, words: [String]) -> Bool {
        let text = normalize(label ?? "")
        // Owner, 28 Nov 2026: Wiktextract section headings ("Translations") are never definitions.
        guard !text.isEmpty, !WordSources.heading(label) else { return false }
        return !words.contains { normalize($0) == text }
    }
    private static func normalize(_ value: String) -> String {
        var text = value.trimmingCharacters(in: .whitespacesAndNewlines)
        while let last = text.last, ".;:,!?…".contains(last) { text.removeLast(); text = text.trimmingCharacters(in: .whitespaces) }
        return AMKCore.fold(text)
    }
    /// Languages to try, in order: the phone's, English, then the word's own.
    static func order(device: String, source: String) -> [String] {
        var out: [String] = []
        for code in [device, "en", source] where !code.isEmpty && !out.contains(code) { out.append(code) }
        return out
    }
    /// `labels` are each meaning's definitions by language; `words` the source word and every translation.
    static func choose(_ labels: [[String: String]], device: String, source: String, words: [String]) -> Shown {
        for language in order(device: device, source: source) {
            var shown = Shown(language: language), seen = Set<String>()
            for (index, entry) in labels.enumerated() {
                // Owner, 1 Dec 2026: a definition paragraph naming a never_target slur is never shown.
                guard let label = entry[language].map(SensitiveTerms.clean), isDefinition(label, words: words), seen.insert(normalize(label)).inserted else { continue }
                shown.texts.append(label.trimmingCharacters(in: .whitespacesAndNewlines)); shown.items.append(index)
            }
            if !shown.isEmpty { return shown }
        }
        return Shown(language: device)
    }
    /// Labels for one meaning: a direct meaning's per-language labels (filed by the language they are written in), otherwise
    /// its English sense label.
    static func labels(_ meaning: OfflineDictionary.Meaning, detector: ((String, [String]) -> String?)? = nil) -> [String: String] {
        meaning.direct && !meaning.labels.isEmpty ? relabel(meaning.labels, source: meaning.source, detector: detector) : ["en": meaning.english]
    }
    /// Owner, 13 Dec 2026 (Pixel: French "par" showed "SERT à INTRENDERE LE COMPLEMENT D'AGENTE"): a direct label is written in
    /// the edition it came from, which can be the word's own language, not the row's target. Each label is filed under the
    /// language the installed packs recognise among the target, English and the word's language; a label too short to
    /// tell stays under its target; the first label per language is kept. Mirrors MeaningText.relabel (Android).
    static func relabel(_ labels: [String: String], source: String, detector: ((String, [String]) -> String?)?) -> [String: String] {
        var out: [String: String] = [:]
        for target in labels.keys.sorted() {
            guard let label = labels[target], !label.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { continue }
            var candidates = [target, "en"]; if !source.isEmpty && !candidates.contains(source) { candidates.append(source) }
            let written = detector?(label, candidates) ?? target
            if out[written] == nil { out[written] = label }
        }
        return out
    }
}

/// Where word details come from (owner, 28 Nov 2026). Mirrors WordSources.java; the network lookups stay
/// in OnlineWordNotes.swift, the reviewed network file (guardrails G2 and G2b).
enum WordSources {
    /// Wiktionary editions Kaikki.org extracts, with each edition's own name for its language (checked 28 Nov 2026).
    static let nativeEditions = ["cs": "čeština", "de": "Deutsch", "es": "Español", "fr": "Français", "it": "Italiano",
                                 "nl": "Nederlands", "pl": "język polski", "pt": "Português", "ru": "Русский", "tr": "Türkçe", "el": "Greek"]
    private static let headings: Set<String> = ["translations", "translation", "see also", "synonyms", "antonyms", "derived terms",
        "related terms", "references", "usage notes", "anagrams", "descendants", "further reading", "alternative forms",
        "pronunciation", "etymology", "hyponyms", "hypernyms", "coordinate terms", "compounds", "conjugation", "declension", "inflection"]
    /// Section headings carried as glosses or sense labels are never definitions.
    static func heading(_ text: String?) -> Bool {
        guard let text else { return true }
        var plain = text.trimmingCharacters(in: .whitespacesAndNewlines)
        while let last = plain.last, ".:;,!?…".contains(last) { plain.removeLast() }
        plain = plain.trimmingCharacters(in: .whitespaces).lowercased()
        return plain.isEmpty || headings.contains(plain)
    }
    static let nativeSource = "Origin from %s via Kaikki.org (CC BY-SA 4.0)"
    static let englishSource = "Online notes from Kaikki.org (Wiktionary, CC BY-SA 4.0)"
    /// The source sentence behind the ⓘ: the English edition, or the word's own (owner, 28 Nov 2026).
    static func sourceSentence(_ originSource: String?, localize: (String) -> String) -> String {
        originSource.map { localize(nativeSource).replacingOccurrences(of: "%s", with: $0) } ?? localize(englishSource)
    }
    static func editionHost(_ code: String?) -> String { ((code?.isEmpty ?? true) ? "en" : code!) + ".wiktionary.org" }
    private static let wiktionaryEditions: Set<String> = ["cs", "de", "el", "en", "es", "fr", "hu", "it", "la", "nl", "pl", "pt", "ru", "tr"]
    /// The word's Wiktionary page in its own edition, else English with the language anchor.
    static func wiktionaryURL(code: String?, word: String) -> String? {
        let title = word.trimmingCharacters(in: .whitespacesAndNewlines).replacingOccurrences(of: " ", with: "_")
        guard !title.isEmpty else { return nil }
        let allowed = CharacterSet.urlPathAllowed.subtracting(CharacterSet(charactersIn: "#?"))
        func encode(_ value: String) -> String { value.addingPercentEncoding(withAllowedCharacters: allowed) ?? value }
        if let code, wiktionaryEditions.contains(code), code != "en" {
            let anchor = nativeEditions[code].map { "#" + encode($0.replacingOccurrences(of: " ", with: "_")) } ?? ""
            return "https://" + editionHost(code) + "/wiki/" + encode(title) + anchor
        }
        let english = code.map(AMKCore.languageName) ?? ""
        return "https://en.wiktionary.org/wiki/" + encode(title) + (english.isEmpty || english == code ? "" : "#" + encode(english))
    }
}
