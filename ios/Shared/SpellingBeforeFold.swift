import Foundation

/// Spelling before fold (contract: docs/form-lemma-order-vectors.json, language-packs-v9). Several spellings can share
/// a fold (hu utálunk "we hate" / utalunk "we refer"; utál / utal). When the typed spelling has rows of its own (a
/// form, a direct source, a sense term), only those count; the fold is a fallback for input without accents or other
/// marks ("ano" finds "año"; "anó" stays exact). Mirrors DirectTranslations.formLemmas / spellingRows (Android).
enum SpellingBeforeFold {
    /// The typed word has no accents or marks, so it may fall back to its fold (LanguageEngine.spelling == fold).
    static func canFold(_ typed: String) -> Bool {
        typed.lowercased().replacingOccurrences(of: "’", with: "'").precomposedStringWithCanonicalMapping == AMKCore.fold(typed)
    }
    static func same(_ a: String, _ b: String) -> Bool { a.caseInsensitiveCompare(b) == .orderedSame }
    /// The rows spelled as the word (case-insensitive) when there are any; otherwise all of them if the fold may be used.
    static func own<T>(_ rows: [T], spelling: (T) -> String, word: String, fold: Bool) -> [T] {
        let mine = rows.filter { same(spelling($0), word) }
        return !mine.isEmpty ? mine : fold ? rows : []
    }
    /// Contract (2): a word's direct rows; only its own spelling's when it is a source spelling in any target.
    static func directRows<T>(_ rows: [T], spelling: (T) -> String, word: String, isSource: Bool, fold: Bool) -> [T] {
        isSource || !fold ? rows.filter { same(spelling($0), word) } : rows
    }
    /// Contract (1): a form's lemmas, distinct and ordered by lemma (Unicode scalar order, as SQLite and Java).
    static func lemmas(_ forms: [(word: String, lemma: String)], typed: String, fold: Bool) -> [String] {
        let chosen = own(forms, spelling: { $0.word }, word: typed, fold: fold).map(\.lemma)
        return Array(Set(chosen)).sorted { $0.unicodeScalars.lexicographicallyPrecedes($1.unicodeScalars) }
    }
}
