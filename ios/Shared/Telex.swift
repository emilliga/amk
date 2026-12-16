import Foundation

/// Vietnamese Telex (owner, 13 Dec 2026: "Telex"): the word a sequence of keys types. aa â, aw ă, ee ê, oo ô, ow ơ, uw ư,
/// uow ươ, w ư, dd đ; s f r x j are the tones and z removes one; the same key again undoes it (ass → as, aaa → aa). Letters
/// and tone are kept apart and the tone is placed again after every key (hoaf → hoà, + n → hoàn), modern orthography.
/// Keys that cannot form a Vietnamese syllable stay as typed (alpha, adrenalin). Open ươ is written uơ (thuở).
/// Mirrors scripts/telex.py and Telex.java; contract docs/telex-vectors.json.
enum Telex {
    static let toneKeys: [Character] = ["s", "f", "r", "x", "j"]
    static let toneMarks = ["\u{0301}", "\u{0300}", "\u{0309}", "\u{0303}", "\u{0323}"]
    static let vowels = Set("aăâeêioôơuưy"), marked = Set("ăâêôơư")
    static let finals = ["", "c", "ch", "m", "n", "ng", "nh", "p", "t"]
    static let initials = ["", "b", "c", "ch", "d", "đ", "g", "gh", "gi", "h", "k", "kh", "l", "m", "n", "ng", "ngh", "nh", "p", "ph", "q", "qu", "r", "s", "t", "th", "tr", "v", "x"]
    static let nuclei: Set<String> = ["a", "e", "i", "o", "u", "y", "ai", "ao", "au", "ay", "eo", "eu", "ia", "ie", "iu", "oa", "oe", "oi", "ua", "ue", "ui", "uo",
                                      "uy", "ye", "uu", "ieu", "oai", "oao", "oay", "oeo", "uay", "uoi", "uya", "uye", "uyu", "uou", "yeu"]

    static func lower(_ c: Character) -> Character { Character(String(c).lowercased()) }
    static func isVowel(_ c: Character) -> Bool { vowels.contains(lower(c)) }
    static func cased(_ model: Character, _ letter: Character) -> Character { model.isUppercase ? Character(String(letter).uppercased()) : letter }
    static func low(_ letters: [Character], _ from: Int, _ to: Int) -> String { String(letters[from..<to].map(lower)) }
    static func bare(_ text: String) -> String {
        String(text.map { Character(String($0).decomposedStringWithCanonicalMapping.unicodeScalars.first.map(String.init) ?? String($0)) }).replacingOccurrences(of: "đ", with: "d")
    }

    /// (start, end) of the vowel group, after qu- and gi- consonants; nil without a vowel.
    static func vowelSpan(_ letters: [Character]) -> (Int, Int)? {
        guard var start = letters.firstIndex(where: isVowel) else { return nil }
        var end = start
        while end + 1 < letters.count && isVowel(letters[end + 1]) { end += 1 }
        if start > 0 && lower(letters[start - 1]) == "q" && lower(letters[start]) == "u" && end > start { start += 1 }
        else if start > 0 && lower(letters[start - 1]) == "g" && lower(letters[start]) == "i" && end > start { start += 1 }
        return (start, end)
    }

    static func syllable(_ letters: [Character], _ span: (Int, Int)?) -> Bool {
        guard let span else { return false }
        return finals.contains(low(letters, span.1 + 1, letters.count))
    }

    static func vietnamese(_ letters: [Character]) -> Bool {
        let text = Array(low(letters, 0, letters.count))
        guard let start = text.firstIndex(where: { vowels.contains($0) }) else { return initials.contains { $0.hasPrefix(String(text)) } }
        var end = start
        while end + 1 < text.count && vowels.contains(text[end + 1]) { end += 1 }
        var head = String(text[0..<start]), cluster = String(text[start...end]); let tail = String(text[(end + 1)...])
        if tail.contains(where: { vowels.contains($0) }) { return false }
        if head == "q" && cluster.hasPrefix("u") && cluster.count > 1 { head = "qu"; cluster = String(cluster.dropFirst()) }
        else if head == "g" && bare(cluster).hasPrefix("i") && cluster.count > 1 { head = "gi"; cluster = String(cluster.dropFirst()) }
        guard initials.contains(head), nuclei.contains(bare(cluster)) else { return false }
        return finals.contains { $0.hasPrefix(tail) }
    }

    static func tonePosition(_ letters: [Character]) -> Int? {
        guard let (start, end) = vowelSpan(letters) else { return nil }
        let marks = (start...end).filter { marked.contains(lower(letters[$0])) }
        if !marks.isEmpty {
            if let horn = marks.first(where: { lower(letters[$0]) == "ơ" }) { return horn }
            return marks.count > 1 && lower(letters[marks[0]]) == "ư" ? marks[marks.count - 1] : marks[0]
        }
        if end == start { return start }
        if end + 1 < letters.count { return end }
        if end - start == 2 { return start + 1 }
        let pair = low(letters, start, end + 1)
        return ["oa", "oe", "uy"].contains(pair) ? start + 1 : start
    }

    static func render(_ source: [Character], tone: Character?) -> String {
        var letters = source
        let n = letters.count
        if n >= 2 && lower(letters[n - 2]) == "ư" && lower(letters[n - 1]) == "ơ" { letters[n - 2] = cased(letters[n - 2], "u") }
        let at = tone == nil ? nil : tonePosition(letters)
        var out = ""
        for (i, c) in letters.enumerated() {
            out.append(c)
            if i == at, let tone, let index = toneKeys.firstIndex(of: tone) { out += toneMarks[index] }
        }
        return out.precomposedStringWithCanonicalMapping
    }

    static func compose(_ keys: String) -> String {
        var letters: [Character] = [], tone: Character? = nil, undone = false
        for key in keys {
            let k = lower(key)
            if toneKeys.contains(k) && letters.contains(where: isVowel) {
                if tone == k { tone = nil; letters.append(key); undone = true } else { tone = k }
                continue
            }
            if k == "z" && tone != nil { tone = nil; continue }
            if k == "a" || k == "e" || k == "o" {
                let hat: Character = k == "a" ? "â" : k == "e" ? "ê" : "ô"
                var span = vowelSpan(letters); if !syllable(letters, span) { span = nil }
                if let span, lower(letters[span.1]) == k || lower(letters[span.1]) == hat {
                    let i = span.1
                    if lower(letters[i]) == k { letters[i] = cased(letters[i], hat); continue }
                    letters[i] = cased(letters[i], k); letters.append(key); undone = true; continue
                }
            }
            if k == "w" {
                var span = vowelSpan(letters); if !syllable(letters, span) { span = nil }
                let cluster = span.map { Array($0.0...$0.1) } ?? []
                var pair = -1
                for j in 0..<max(0, cluster.count - 1) {
                    let a = lower(letters[cluster[j]]), b = lower(letters[cluster[j + 1]])
                    if (a == "u" || a == "ư") && b == "o" { pair = j }
                }
                if pair >= 0 { let u = cluster[pair]; letters[u] = cased(letters[u], "ư"); letters[u + 1] = cased(letters[u + 1], "ơ"); continue }
                if let target = cluster.last(where: { ["a", "o", "u"].contains(lower(letters[$0])) }) {
                    let c = lower(letters[target]); letters[target] = cased(letters[target], c == "a" ? "ă" : c == "o" ? "ơ" : "ư"); continue
                }
                if let done = cluster.last(where: { ["ă", "ơ", "ư"].contains(lower(letters[$0])) }) {
                    let c = lower(letters[done]); letters[done] = cased(letters[done], c == "ă" ? "a" : c == "ơ" ? "o" : "u"); letters.append(key); undone = true; continue
                }
                letters.append(cased(key, "ư")); continue
            }
            if k == "d" && letters.count == 1 && (lower(letters[0]) == "d" || lower(letters[0]) == "đ") {
                if lower(letters[0]) == "d" { letters[0] = cased(letters[0], "đ"); continue }
                letters[0] = cased(letters[0], "d"); letters.append(key); undone = true; continue
            }
            letters.append(key)
        }
        return undone || vietnamese(letters) ? render(letters, tone: tone) : keys
    }
}
