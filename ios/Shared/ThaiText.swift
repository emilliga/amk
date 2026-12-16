import Foundation

/// Thai is written without spaces between words, so a Thai run is split into words here (owner, 12 Dec 2026: "Build a
/// thai ... dictionary and respective keyboard"). Cuts fall only between letter clusters: never before a combining mark
/// or ะ า ำ ๅ ๆ ฯ, never after a leading vowel เ แ โ ใ ไ. The split has the fewest letters outside known words, then the
/// fewest pieces; neighbouring unknown clusters join, so a word still being typed stays whole.
/// Mirrors scripts/thai_text.py and ThaiText.java; contract docs/thai-word-vectors.json. Works on Unicode scalars,
/// as Java's chars and Python's code points do (Thai is all in the BMP).
enum ThaiText {
    static let longest = 20, run = 30
    private static let following: Set<Unicode.Scalar> = Set("ะาำๅๆฯ".unicodeScalars), leading: Set<Unicode.Scalar> = Set("เแโใไ".unicodeScalars)

    /// The Thai keys: Kedmanee (TIS 820-2538) in four rows; Shift gives each key's second character (ภ → ๓, ะ → ธ, ด → โ).
    /// ฃ and ฅ (obsolete) are on long press of ข and ค. Mirrors ThaiText.java.
    static let rows = ["ๅ/-ภถุึคตจขช", "ๆไำพะัีรนยบล", "ฟหกดเ้่าสวง", "ผปแอิืทมใฝ"]
    static let shiftRows = ["+๑๒๓๔ู฿๕๖๗๘๙", "๐\"ฎฑธํ๊ณฯญฐ,", "ฤฆฏโฌ็๋ษศซ.", "()ฉฮฺ์?ฒฬฦ"]
    /// A key of the Thai rows (either layer).
    static func key(_ value: String) -> Bool {
        guard value.unicodeScalars.count == 1, let scalar = value.unicodeScalars.first else { return false }
        return (rows + shiftRows).contains { $0.unicodeScalars.contains(scalar) }
    }
    /// The Shift layer's character on the same key; anything else unchanged.
    static func shifted(_ value: String) -> String {
        guard value.unicodeScalars.count == 1, let scalar = value.unicodeScalars.first else { return value }
        for (row, shift) in zip(rows, shiftRows) {
            if let at = Array(row.unicodeScalars).firstIndex(of: scalar) { return String(Character(Array(shift.unicodeScalars)[at])) }
        }
        return value
    }
    /// Long-press options for the character a key shows, without the character itself.
    static func variants(_ shown: String) -> [String] { shown == "ข" ? ["ฃ"] : shown == "ค" ? ["ฅ"] : [] }

    static func thai(_ scalar: Unicode.Scalar) -> Bool { scalar.value >= 0x0E01 && scalar.value <= 0x0E5B }
    static func endsInThai(_ text: String) -> Bool { text.unicodeScalars.last.map(thai) ?? false }

    static func boundary(_ run: [Unicode.Scalar], _ i: Int) -> Bool {
        let c = run[i], category = c.properties.generalCategory
        return !(category == .nonspacingMark || category == .spacingMark || following.contains(c) || leading.contains(run[i - 1]))
    }

    private static func text(_ scalars: ArraySlice<Unicode.Scalar>) -> String { String(String.UnicodeScalarView(scalars)) }

    /// The run's words, in order.
    static func words(_ runText: String, known: (String) -> Bool) -> [String] {
        let run = Array(runText.unicodeScalars), n = run.count
        var cuts = [0]
        if n > 1 { for i in 1..<n where boundary(run, i) { cuts.append(i) } }
        cuts.append(n)
        // cut -> (unknown letters, pieces, previous cut, known)
        var best: [Int: (Int, Int, Int, Bool)] = [0: (0, 0, -1, false)]
        var seen: [String: Bool] = [:]
        for k in 1..<cuts.count {
            let end = cuts[k]
            for j in 0..<k {
                let start = cuts[j]
                guard let from = best[start] else { continue }
                let piece = text(run[start..<end])
                var isKnown = false
                if end - start <= longest {
                    if let cached = seen[piece] { isKnown = cached } else { isKnown = known(piece); seen[piece] = isKnown }
                }
                if !isKnown && j != k - 1 { continue }
                let candidate = (from.0 + (isKnown ? 0 : end - start), from.1 + 1, start, isKnown)
                if let current = best[end], !(candidate.0 < current.0 || candidate.0 == current.0 && candidate.1 < current.1) { continue }
                best[end] = candidate
            }
        }
        var pieces: [(String, Bool)] = []
        var end = n
        while end > 0, let b = best[end] { pieces.insert((text(run[b.2..<end]), b.3), at: 0); end = b.2 }
        var out: [(String, Bool)] = []
        for (piece, isKnown) in pieces {
            if let last = out.last, !isKnown, !last.1 { out[out.count - 1] = (last.0 + piece, false) } else { out.append((piece, isKnown)) }
        }
        return out.map { $0.0 }
    }

    /// The Thai word at the end of text; text that doesn't end in Thai is returned as is.
    static func lastWord(_ textValue: String, known: (String) -> Bool) -> String {
        guard endsInThai(textValue) else { return textValue }
        let scalars = Array(textValue.unicodeScalars), count = scalars.count
        var start = count
        while start > 0 && count - start < run && thai(scalars[start - 1]) { start -= 1 }
        while start > 0 && thai(scalars[start - 1]) && start < count - 1 && !boundary(scalars, start) { start += 1 }
        return words(text(scalars[start..<count]), known: known).last ?? textValue
    }
}
