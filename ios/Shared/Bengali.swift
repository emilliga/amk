import Foundation

/// Bengali (owner, 15 Dec 2026): InScript in Bengali script, Shift the second set of letters, ৎ on long press of ত,
/// and the danda beside the space bar.
/// Mirrors Bengali.java: a vowel sign with no consonant before it becomes the independent vowel (া → আ).
enum Bengali {
    static let rows = ["ৌৈাীূবহগদজড", "োে্িুপরকতচট", "ংমনয়লসযৃ"]
    static let shiftRows = ["ঔঐআঈঊভঙঘধঝঢ", "ওএঅইউফড়খথছঠ", "ঁণঞষঢ়শঃঋ"]
    private static let matras = Array("ািীুূৃৄেৈোৌ".unicodeScalars), vowels = Array("আইঈউঊঋৠএঐওঔ".unicodeScalars)

    static func key(_ value: String) -> Bool {
        value.unicodeScalars.count == 1 && (rows.contains { $0.unicodeScalars.contains(value.unicodeScalars.first!) } || shiftRows.contains { $0.unicodeScalars.contains(value.unicodeScalars.first!) } || value == "ৎ" || value == Devanagari.danda)
    }
    static func shifted(_ value: String) -> String {
        guard let scalar = value.unicodeScalars.first, value.unicodeScalars.count == 1 else { return value }
        for (row, shifted) in zip(rows, shiftRows) {
            if let at = Array(row.unicodeScalars).firstIndex(of: scalar) { return String(Array(shifted.unicodeScalars)[at]) }
        }
        return value
    }
    /// ৎ on long press of ত; the danda (beside the space bar, as in Hindi) holds ॥ and the full stop.
    static func variants(_ shown: String) -> [String] { shown == "ত" ? ["ৎ"] : shown == Devanagari.danda ? [Devanagari.doubleDanda, "."] : [] }
    static func consonant(_ value: UInt32) -> Bool { (0x0995...0x09B9).contains(value) || (0x09DC...0x09DF).contains(value) }
    static func bengali(_ scalar: Unicode.Scalar) -> Bool { (0x0980...0x09FF).contains(scalar.value) }

    /// য় ড় ঢ় are single keys but typed as letter + nukta, their normalized (NFC) spelling, which the packs use.
    static func typed(_ value: String) -> String {
        ["\u{09DF}": "\u{09AF}\u{09BC}", "\u{09DC}": "\u{09A1}\u{09BC}", "\u{09DD}": "\u{09A2}\u{09BC}"][value] ?? value
    }
    static func compose(before: String, _ raw: String) -> Devanagari.Edit {
        let value = typed(raw)
        guard value.unicodeScalars.count == 1, let sign = matras.firstIndex(of: value.unicodeScalars.first!) else { return Devanagari.Edit(delete: 0, text: value) }
        var scalars = Array(before.unicodeScalars)
        if scalars.last?.value == 0x09BC && scalars.count > 1 { scalars.removeLast() }
        guard let previous = scalars.last else { return Devanagari.Edit(delete: 0, text: String(vowels[sign])) }
        if consonant(previous.value) { return Devanagari.Edit(delete: 0, text: value) }
        if previous == "অ", let joined = Array("াোৌ".unicodeScalars).firstIndex(of: value.unicodeScalars.first!) {
            return Devanagari.Edit(delete: 1, text: String(Array("আওঔ".unicodeScalars)[joined]))
        }
        return Devanagari.Edit(delete: 0, text: String(vowels[sign]))
    }
}
