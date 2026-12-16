import Foundation

/// Owner, 1 Dec 2026: origins and meanings never show a racial slur. Wiktionary's etymology for English
/// "good" quoted a racist saying; packs, bundled data and online notes may all carry such text.
/// Mirrors src/com/emili/adaptivekeyboard/SensitiveTerms.java.
enum SensitiveTerms {
    /// The never_target words of docs/sensitive-terms.json. Guardrail G10 fails when the lists differ.
    static let neverTarget = ["nigger", "nigga", "niggerboy"]

    /// A paragraph names a term as a whole word (plural s allowed); "niggardly" and other words do not count.
    static func mentions(_ text: String) -> Bool {
        text.split(whereSeparator: { !$0.isLetter }).contains { piece in
            let word = piece.lowercased()
            return neverTarget.contains { word == $0 || word == $0 + "s" }
        }
    }
    /// Drops every paragraph (line) that mentions a term, keeping the others as written. Returns "" when
    /// nothing remains, so the caller shows its usual fallback ("Search on Wiktionary").
    static func clean(_ text: String) -> String {
        guard mentions(text) else { return text }
        let kept = text.components(separatedBy: "\n").filter { !mentions($0) }.joined(separator: "\n")
        // A dropped paragraph leaves no run of blank lines behind.
        return kept.replacingOccurrences(of: "\n[ \t]*(\n[ \t]*)+\n", with: "\n\n", options: .regularExpression)
            .trimmingCharacters(in: .whitespacesAndNewlines)
    }
}
