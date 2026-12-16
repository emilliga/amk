import Foundation

/// Korean 2-beolsik typing (owner, 15 Dec 2026: "let's add the suggested languages"). Mirrors scripts/hangul_input.py and
/// HangulInput.java, checked against docs/hangul-vectors.json. Stateless, like Devanagari.compose: a key looks only at the
/// character before the cursor (가 + ㄱ → 각, 갑 + ㅅ → 값, 각 + ㅏ → 가가, 값 + ㅏ → 갑사, 고 + ㅏ → 과).
enum HangulInput {
    static let rows = ["ㅂㅈㄷㄱㅅㅛㅕㅑㅐㅔ", "ㅁㄴㅇㄹㅎㅗㅓㅏㅣ", "ㅋㅌㅊㅍㅠㅜㅡ"]
    private static let shift: [String: String] = ["ㅂ": "ㅃ", "ㅈ": "ㅉ", "ㄷ": "ㄸ", "ㄱ": "ㄲ", "ㅅ": "ㅆ", "ㅐ": "ㅒ", "ㅔ": "ㅖ"]
    private static let initials = Array("ㄱㄲㄴㄷㄸㄹㅁㅂㅃㅅㅆㅇㅈㅉㅊㅋㅌㅍㅎ")
    private static let vowels = Array("ㅏㅐㅑㅒㅓㅔㅕㅖㅗㅘㅙㅚㅛㅜㅝㅞㅟㅠㅡㅢㅣ")
    private static let finals = Array(" ㄱㄲㄳㄴㄵㄶㄷㄹㄺㄻㄼㄽㄾㄿㅀㅁㅂㅄㅅㅆㅇㅈㅊㅋㅌㅍㅎ")
    private static let vowelPairs: [String: Character] = ["ㅗㅏ": "ㅘ", "ㅗㅐ": "ㅙ", "ㅗㅣ": "ㅚ", "ㅜㅓ": "ㅝ", "ㅜㅔ": "ㅞ", "ㅜㅣ": "ㅟ", "ㅡㅣ": "ㅢ"]
    private static let finalPairs: [String: Character] = ["ㄱㅅ": "ㄳ", "ㄴㅈ": "ㄵ", "ㄴㅎ": "ㄶ", "ㄹㄱ": "ㄺ", "ㄹㅁ": "ㄻ", "ㄹㅂ": "ㄼ", "ㄹㅅ": "ㄽ",
                                                         "ㄹㅌ": "ㄾ", "ㄹㅍ": "ㄿ", "ㄹㅎ": "ㅀ", "ㅂㅅ": "ㅄ"]
    private static let split: [Character: (Character, Character)] = {
        var out: [Character: (Character, Character)] = [:]
        for (pair, joined) in finalPairs { out[joined] = (pair.first!, pair.last!) }
        return out
    }()
    private static let base: UInt32 = 0xAC00, syllables: UInt32 = 11172

    static func key(_ value: String) -> Bool { value.count == 1 && (rows.contains { $0.contains(value) } || shift.values.contains(value)) }
    static func shifted(_ value: String) -> String { shift[value] ?? value }
    /// A lone compatibility jamo (ㄱ, ㅏ): a syllable still being typed, never a word to save. Mirrors HangulInput.java.
    static func hasLoneJamo(_ text: String) -> Bool { text.unicodeScalars.contains { (0x3131...0x318E).contains($0.value) } }
    static func hangul(_ scalar: Unicode.Scalar) -> Bool {
        (base..<(base + syllables)).contains(scalar.value) || (0x3131...0x318E).contains(scalar.value) || (0x1100...0x11FF).contains(scalar.value)
    }

    private static func syllable(_ initial: Character, _ vowel: Character, _ final: Character = " ") -> String {
        let value = base + UInt32((initials.firstIndex(of: initial)! * 21 + vowels.firstIndex(of: vowel)!) * 28 + finals.firstIndex(of: final)!)
        return String(Character(Unicode.Scalar(value)!))
    }

    static func compose(before: String, _ value: String) -> Devanagari.Edit {
        guard value.count == 1, let key = value.first, let last = before.last else { return Devanagari.Edit(delete: 0, text: value) }
        let vowel = vowels.contains(key)
        if let scalar = last.unicodeScalars.first, last.unicodeScalars.count == 1, scalar.value >= base, scalar.value < base + syllables {
            let code = Int(scalar.value - base)
            let initial = initials[code / 588], middle = vowels[code % 588 / 28], final = finals[code % 28]
            if vowel {
                if final == " " {
                    guard let joined = vowelPairs[String([middle, key])] else { return Devanagari.Edit(delete: 0, text: value) }
                    return Devanagari.Edit(delete: 1, text: syllable(initial, joined))
                }
                if let pair = split[final] { return Devanagari.Edit(delete: 1, text: syllable(initial, middle, pair.0) + syllable(pair.1, key)) }
                if initials.contains(final) { return Devanagari.Edit(delete: 1, text: syllable(initial, middle) + syllable(final, key)) }
                return Devanagari.Edit(delete: 0, text: value)
            }
            if final == " " {
                return finals.dropFirst().contains(key) ? Devanagari.Edit(delete: 1, text: syllable(initial, middle, key)) : Devanagari.Edit(delete: 0, text: value)
            }
            guard let joined = finalPairs[String([final, key])] else { return Devanagari.Edit(delete: 0, text: value) }
            return Devanagari.Edit(delete: 1, text: syllable(initial, middle, joined))
        }
        if vowel && initials.contains(last) { return Devanagari.Edit(delete: 1, text: syllable(last, key)) }
        if vowel, vowels.contains(last), let joined = vowelPairs[String([last, key])] { return Devanagari.Edit(delete: 1, text: String(joined)) }
        return Devanagari.Edit(delete: 0, text: value)
    }

    /// Backspace while a syllable is being typed: its last jamo goes (값 → 갑, 각 → 가, 과 → 고, 가 → ㄱ, ㅘ → ㅗ,
    /// ㄱ → nothing). Nil when the character before the cursor is not Hangul.
    static func backspace(before: String) -> Devanagari.Edit? {
        guard let last = before.last, let scalar = last.unicodeScalars.first, last.unicodeScalars.count == 1 else { return nil }
        if scalar.value >= base, scalar.value < base + syllables {
            let code = Int(scalar.value - base)
            let initial = initials[code / 588], middle = vowels[code % 588 / 28], final = finals[code % 28]
            if let pair = split[final] { return Devanagari.Edit(delete: 1, text: syllable(initial, middle, pair.0)) }
            if final != " " { return Devanagari.Edit(delete: 1, text: syllable(initial, middle)) }
            if let first = vowelStart(middle) { return Devanagari.Edit(delete: 1, text: syllable(initial, first)) }
            return Devanagari.Edit(delete: 1, text: String(initial))
        }
        if let first = vowelStart(last) { return Devanagari.Edit(delete: 1, text: String(first)) }
        return initials.contains(last) || vowels.contains(last) ? Devanagari.Edit(delete: 1, text: "") : nil
    }
    private static func vowelStart(_ joined: Character) -> Character? { vowelPairs.first { $0.value == joined }?.key.first }
}
