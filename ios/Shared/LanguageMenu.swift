import Foundation

/// The language list in the AMK app (owner, 16 Dec 2026: the selected languages, the 9 most learned under "Languages",
/// an arrow to expand the rest, names with a capital). Search still finds any. Order is fixed while the screen is open.
/// Mirrors LanguageMenu.java.
enum LanguageMenu {
    /// The most learned AMK languages (Duolingo Language Report): English, Spanish, French, German, Italian, Japanese, Korean, Hindi, Chinese.
    static let mostLearned = ["en", "es", "fr", "de", "it", "ja", "ko", "hi", "zh-Hans"]
    static let selected = "Selected", languages = "Languages"

    /// The offered codes (already in display-name order) in menu order: on, then most learned, then the rest.
    static func order(_ offered: [String], on: [String]) -> [String] {
        var out = offered.filter { on.contains($0) }
        for code in mostLearned where offered.contains(code) && !out.contains(code) { out.append(code) }
        for code in offered where !out.contains(code) { out.append(code) }
        return out
    }
    /// Shown before the arrow is opened: switched on when the screen opened, or one of the most learned; every one once open.
    static func listed(_ code: String, onAtOpen: [String], expanded: Bool = false) -> Bool { expanded || onAtOpen.contains(code) || mostLearned.contains(code) }
    static func section(_ code: String, onAtOpen: [String]) -> String { onAtOpen.contains(code) ? selected : languages }

    /// The query, ignoring case and accents, in the shown name, the English name or the code.
    static func matches(_ query: String, shownName: String, englishName: String, code: String) -> Bool {
        let q = plain(query)
        if q.isEmpty { return true }
        return plain(shownName).contains(q) || plain(englishName).contains(q) || plain(code) == q
    }
    static func plain(_ text: String) -> String {
        let folded = text.folding(options: [.diacriticInsensitive, .caseInsensitive], locale: Locale(identifier: "en_US_POSIX")).lowercased()
        return String(folded.filter { !"'’ʼ()-".contains($0) && !$0.isWhitespace })
    }
}
