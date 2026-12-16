import Foundation

/// Chinese text has no spaces, so the word-by-word rules elsewhere saw a whole Hanzi sentence as one unknown
/// word (owner, 1 Dec 2026). Mirrors src/com/emili/adaptivekeyboard/HanText.java.
enum HanText {
    /// The longest Chinese word looked up from the end of a Hanzi run.
    static let longest = 6

    static func han(_ scalar: Unicode.Scalar) -> Bool {
        switch scalar.value {
        case 0x2E80...0x2FDF, 0x3005, 0x3007, 0x3021...0x3029, 0x3038...0x303B, 0x3400...0x4DBF, 0x4E00...0x9FFF, 0xF900...0xFAFF, 0x20000...0x323AF: return true
        default: return false
        }
    }
    static func han(_ character: Character) -> Bool { character.unicodeScalars.first.map { han($0) } ?? false }
    static func hasHan(_ text: String) -> Bool { text.unicodeScalars.contains { han($0) } }
    static func hasKana(_ text: String) -> Bool { text.unicodeScalars.contains { (0x3041...0x309F).contains($0.value) || (0x30A0...0x30FF).contains($0.value) || (0x31F0...0x31FF).contains($0.value) } }

    /// The language of text with Hanzi: Japanese when it has kana and Japanese is on; otherwise the Chinese
    /// script whose pack knows the characters the other doesn't (这/這), else the first Chinese language on.
    static func language(_ text: String, enabled: [String], rank: (String, String) -> Int?) -> String? {
        guard hasHan(text) else { return nil }
        let japanese = enabled.first { $0.hasPrefix("ja") }, chinese = enabled.filter { $0.hasPrefix("zh") }
        if let japanese, hasKana(text) || chinese.isEmpty { return japanese }
        guard let first = chinese.first else { return nil }
        guard chinese.contains("zh-Hans"), chinese.contains("zh-Hant") else { return first }
        var simplified = 0, traditional = 0
        for character in text where han(character) {
            let c = String(character)
            let s = (rank("zh-Hans", c) ?? -1) >= 0, t = (rank("zh-Hant", c) ?? -1) >= 0
            if s && !t { simplified += 1 } else if t && !s { traditional += 1 }
        }
        return traditional > simplified ? "zh-Hant" : simplified > traditional ? "zh-Hans" : first
    }

    /// The word at the end of `text` when it ends in Hanzi: the longest known run of up to `longest`
    /// characters, else the last character. Text that doesn't end in Hanzi is returned as is.
    static func lastWord(_ text: String, known: (String) -> Bool) -> String {
        // Thai has no spaces either (ThaiText).
        if ThaiText.endsInThai(text) { return ThaiText.lastWord(text, known: known) }
        guard let last = text.last, han(last) else { return text }
        let run = Array(text.reversed().prefix { han($0) }.prefix(longest).reversed())
        for start in run.indices {
            let candidate = String(run[start...])
            if run.count - start == 1 || known(candidate) { return candidate }
        }
        return String(last)
    }

    /// The language NLLanguageRecognizer reports, as an AMK code: "zh-Hans"/"zh-Hant" (or "zh") would otherwise
    /// become "zh", which isn't an AMK language, and the Owl took Chinese for the keyboard's language.
    static func recognized(_ identifier: String, enabled: [String], available: [String]) -> String? {
        if identifier.hasPrefix("zh") {
            let script = identifier.contains("Hant") ? "zh-Hant" : identifier.contains("Hans") ? "zh-Hans" : nil
            if let script, enabled.contains(script) { return script }
            return enabled.first { $0.hasPrefix("zh") } ?? script
        }
        if identifier.hasPrefix("ja") { return enabled.first { $0.hasPrefix("ja") } ?? "ja" }
        let code = identifier.split(separator: "-").first.map(String.init) ?? identifier
        return available.contains(code) ? code : nil
    }

    /// The English word for a CEDICT gloss ("to thank; thanks; thank you" → "thank"), or "" when the gloss is
    /// only notes ("variant of …", "(bound form) …") or longer than three words.
    static func englishGloss(_ gloss: String) -> String {
        for part in gloss.split(separator: ";") {
            var value = String(part).replacingOccurrences(of: "\\([^)]*\\)", with: " ", options: .regularExpression)
                .replacingOccurrences(of: "\\[[^\\]]*\\]", with: " ", options: .regularExpression)
                .replacingOccurrences(of: "\\s+", with: " ", options: .regularExpression).trimmingCharacters(in: .whitespaces)
            if value.hasPrefix("to ") { value = String(value.dropFirst(3)) }
            if value.isEmpty || hasHan(value) || value.contains("~") || value.contains("|") || value.hasPrefix("variant of") || value.hasPrefix("see ")
                || value.hasPrefix("abbr") || value.hasPrefix("surname") || value.hasPrefix("old variant") || value.split(separator: " ").count > 3 { continue }
            return value
        }
        return ""
    }
}
