import Foundation

/// Arabic clitic stems (owner, 13 Dec 2026: "Prefixes first"; docs/arabic-plan.md phase 3). Arabic writes و ف, ب ك ل,
/// the article ال (ل + ال is لل) and the future س onto a word, and pronouns after it: وبالكتاب must reach كتاب. A lookup
/// tries these stems only after the exact word and its forms fail, and only for Arabic. Input: the folded word (fold v3).
/// Cheapest strip first (costs in tenths). Mirrors scripts/arabic_clitics.py and ArabicClitics.java;
/// contract docs/arabic-clitic-vectors.json.
enum ArabicClitics {
    static let suffixes = ["كما", "هما", "ني", "نا", "ها", "هم", "هن", "كم", "كن", "ه", "ك", "ي"]
    static let prefixes: [(String, Int)] = {
        let conjunctions = [("", 0), ("و", 12), ("ف", 12)], prepositions = [("", 0), ("ب", 15), ("ك", 15), ("ل", 15)], article = [("", 0), ("ال", 5)]
        var all: [(String, Int)] = [], seen = Set<String>()
        func add(_ text: String, _ cost: Int) { if seen.insert(text).inserted { all.append((text, cost)) } }
        for (c, cc) in conjunctions {
            for (p, pc) in prepositions { for (a, ac) in article {
                let lil = p == "ل" && a == "ال"
                add(c + (lil ? "لل" : p + a), cc + pc + ac - (lil ? 10 : 0))  // لل is nearly always li + al
            } }
            add(c + "س", cc + 15)
        }
        return all.sorted { x, y in
            if x.1 != y.1 { return x.1 < y.1 }
            if x.0.unicodeScalars.count != y.0.unicodeScalars.count { return x.0.unicodeScalars.count > y.0.unicodeScalars.count }
            return Array(x.0.utf16).lexicographicallyPrecedes(Array(y.0.utf16))
        }
    }()

    /// Candidate stems of a folded Arabic word, cheapest strip first; never the word itself, each at least 2 letters.
    static func stems(_ folded: String) -> [String] {
        let word = Array(folded.unicodeScalars)
        var found: [(Int, Int, Int, String)] = []
        for (prefix, cost) in prefixes {
            let p = Array(prefix.unicodeScalars)
            guard word.count >= p.count, Array(word[0..<p.count]) == p else { continue }
            let base = Array(word[p.count...])
            for suffix in [""] + suffixes {
                let s = Array(suffix.unicodeScalars)
                if !s.isEmpty && !(base.count >= s.count && Array(base[(base.count - s.count)...]) == s) { continue }
                let stemScalars = Array(base[0..<(base.count - s.count)])
                let stem = String(String.UnicodeScalarView(stemScalars))
                guard stemScalars.count >= 2, stem != folded else { continue }
                let total = cost + 10 * s.count
                found.append((total, -stemScalars.count, found.count, stem))
                if !s.isEmpty, stemScalars.last == "ت" {
                    found.append((total, -stemScalars.count, found.count, String(String.UnicodeScalarView(stemScalars.dropLast())) + "ه"))
                }
            }
        }
        var out: [String] = []
        for item in found.sorted(by: { ($0.0, $0.1, $0.2) < ($1.0, $1.1, $1.2) }) where !out.contains(item.3) { out.append(item.3) }
        return out
    }
}
