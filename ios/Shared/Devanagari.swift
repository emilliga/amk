import Foundation

/// Hindi and Sanskrit on a Devanagari keyboard (owner, 1 Dec 2026). Mirrors Devanagari.java: InScript letters with
/// vowel signs on the main keys and Shift giving the independent vowel or aspirated consonant on the same key;
/// long-press for nukta forms, conjuncts, Devanagari digits, ॐ and Sanskrit marks; the danda ends sentences.
enum Devanagari {
    static let rows = ["ौैाीूबहगदजड", "ोे्िुपरकतचट", "ंमनवलसयृ"]
    static let shiftRows = ["औऐआईऊभङघधझढ", "ओएअइउफऱखथछठ", "ँणञषळशःऋ"]
    static let danda = "।", doubleDanda = "॥", avagraha = "ऽ", om = "ॐ"
    static let digits = Array("१२३४५६७८९०").map(String.init)
    private static let nukta = "\u{093C}"
    private static let matras = Array("ािीुूृॄॢॣेैोौॉॅ".unicodeScalars).map(String.init)
    private static let vowels = Array("आइईउऊऋॠऌॡएऐओऔऑऍ".unicodeScalars).map(String.init)
    private static let hold: [String: [String]] = [
        "क": ["क" + nukta, "क्ष", "क्र"], "ख": ["ख" + nukta], "ग": ["ग" + nukta], "ज": ["ज" + nukta, "ज्ञ"],
        "ड": ["ड" + nukta], "ढ": ["ढ" + nukta], "फ": ["फ" + nukta], "य": ["य" + nukta],
        "त": ["त्र", "त्त"], "द": ["द्ध", "द्व"], "श": ["श्र"], "स": ["स्त्र"], "न": ["ऩ"], "ळ": ["ऴ"],
        "ं": ["ँ", "ः", nukta], "ो": ["ॉ", "ॊ", om], "ओ": ["ऑ", "ऒ", om], "े": ["ॅ", "ॆ"], "ए": ["ऍ", "ऎ"],
        danda: [doubleDanda, om, "."],
    ]
    private static let sanskrit: [String: [String]] = [
        "ा": [avagraha], "ृ": ["ॄ", "ॢ", "ॣ"], "ऋ": ["ॠ", "ऌ", "ॡ"], "्": ["\u{0951}", "\u{0952}"],
        "ं": ["\u{0951}", "\u{0952}"], danda: [avagraha],
    ]
    private static func keys(_ row: String) -> [String] { row.unicodeScalars.map(String.init) }

    /// A key of the Devanagari letter rows (either layer) or the danda.
    static func key(_ value: String) -> Bool {
        guard value.unicodeScalars.count == 1 else { return false }
        return value == danda || (rows + shiftRows).contains { keys($0).contains(value) }
    }
    /// The Shift layer's character on the same key; keys outside the rows are unchanged.
    static func shifted(_ value: String) -> String {
        for (index, row) in rows.enumerated() { if let at = keys(row).firstIndex(of: value) { return keys(shiftRows[index])[at] } }
        return value
    }
    /// The long-press options for the character a key shows, without the character itself.
    static func variants(_ shown: String, sanskrit withSanskrit: Bool) -> [String] {
        var out: [String] = []
        if let top = keys(rows[0]).firstIndex(of: shown) ?? keys(shiftRows[0]).firstIndex(of: shown), top < digits.count { out.append(digits[top]) }
        if let digit = Array("1234567890").map(String.init).firstIndex(of: shown) { out.append(digits[digit]) }
        for map in withSanskrit ? [hold, sanskrit] : [hold] {
            for value in map[shown] ?? [] where !out.contains(value) { out.append(value) }
        }
        return out
    }
    static func consonant(_ v: UInt32) -> Bool { (0x0915...0x0939).contains(v) || (0x0958...0x095F).contains(v) || (0x0978...0x097F).contains(v) }
    static func devanagari(_ v: UInt32) -> Bool { (0x0900...0x097F).contains(v) || (0xA8E0...0xA8FF).contains(v) || (0x1CD0...0x1CFF).contains(v) }
    static func hasDevanagari(_ text: String) -> Bool {
        text.unicodeScalars.contains { devanagari($0.value) && CharacterSet.letters.contains($0) && !CharacterSet.nonBaseCharacters.contains($0) }
    }
    /// A Devanagari vowel sign or other mark: backspace removes it alone, so कि becomes क.
    static func mark(_ scalar: Unicode.Scalar) -> Bool { devanagari(scalar.value) && CharacterSet.nonBaseCharacters.contains(scalar) }

    /// What a key writes: delete this many characters (Unicode scalars) before the cursor, then insert the text.
    struct Edit: Equatable { let delete: Int; let text: String }
    /// A vowel sign needs a consonant: after one (or its nukta) it is written as typed; with nothing to attach to it
    /// becomes the independent vowel (ा → आ), and right after अ it joins it (अ + ा → आ, अ + ो → ओ).
    static func compose(before: String, _ value: String) -> Edit {
        guard let sign = matras.firstIndex(of: value) else { return Edit(delete: 0, text: value) }
        let scalars = Array(before.unicodeScalars)
        var previous = scalars.last?.value ?? 0
        if previous == 0x093C, scalars.count > 1 { previous = scalars[scalars.count - 2].value }
        if consonant(previous) { return Edit(delete: 0, text: value) }
        if previous == 0x0905, let joined = ["ा", "ो", "ौ", "ॉ", "ॅ"].firstIndex(of: value) { return Edit(delete: 1, text: ["आ", "ओ", "औ", "ऑ", "ऍ"][joined]) }
        return Edit(delete: 0, text: vowels[sign])
    }
    /// Which of Hindi and Sanskrit a Devanagari word is evidence for: the avagraha and Vedic accents are Sanskrit;
    /// otherwise the language whose pack ranks the word higher; otherwise Hindi when it is on.
    static func language(_ word: String, enabled: [String], rank: (String, String) -> Int?) -> String? {
        let hi = enabled.contains("hi"), sa = enabled.contains("sa")
        guard hi || sa else { return nil }
        if hi != sa { return hi ? "hi" : "sa" }
        if word.unicodeScalars.contains(where: { [0x093D, 0x0951, 0x0952].contains($0.value) }) { return "sa" }
        let folded = AMKCore.fold(word)
        let h = rank("hi", folded) ?? -1, s = rank("sa", folded) ?? -1
        return s >= 0 && (h < 0 || s < h) ? "sa" : "hi"
    }
    static func indic(_ code: String) -> Bool { code == "hi" || code == "sa" }
    /// Shown when Sanskrit is asked of on-device translation, which has no Sanskrit (iOS wording: online translation).
    static let onDeviceMessage = "Sanskrit isn't available for on-device translation. Allow online translation in AMK to translate Sanskrit."
}
