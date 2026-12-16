import Foundation

/// Which origin note leads (owner, 1 Dec 2026, before rc41). Mirrors src/com/emili/adaptivekeyboard/OriginOrder.java.
/// Pack etymology rows keep no Wiktionary page order (WITHOUT ROWID, keyed on the text), so the word's own
/// lineage leads: the etymology tree (main entries), inherited lineage, borrowings, then coinages, clippings
/// and surnames, and placeholders last; within a tier the fuller note first.
enum OriginOrder {
    private static let derived = ["Coined", "Clipping of", "Alteration of", "Ellipsis of", "Abbreviation of", "Shortening of", "Short for", "Back-formation", "Blend of", "Acronym", "Initialism", "Named after", "Euphemism", "Minced oath", "* "]
    /// 0 tree, 1 inherited ("Inherited from", "From", "Morphologically"), 2 borrowed or other, 3 coinage/clipping/surname, 4 placeholder.
    static func tier(_ text: String) -> Int {
        let t = text.trimmingCharacters(in: .whitespacesAndNewlines)
        if t.isEmpty || t.hasPrefix("(This etymology is missing") { return 4 }
        if t.hasPrefix("Etymology tree") { return 0 }
        if t.hasPrefix("Inherited from") || t.hasPrefix("From ") || t.hasPrefix("Morphologically") { return 1 }
        if derived.contains(where: { t.hasPrefix($0) }) { return 3 }
        return 2
    }
    /// Exact spelling first ("good" before "Good"), then tier, then the longer note, then text for a stable order.
    /// Lengths count UTF-16 units, as Java's String.length does.
    static func order(_ rows: [OfflineDictionary.Origin], typed: String, limit: Int) -> [OfflineDictionary.Origin] {
        Array(rows.sorted { a, b in
            let x = a.word == typed, y = b.word == typed
            if x != y { return x }
            let ta = tier(a.text), tb = tier(b.text)
            if ta != tb { return ta < tb }
            let la = a.text.utf16.count, lb = b.text.utf16.count
            if la != lb { return la > lb }
            return Array(a.text.utf16).lexicographicallyPrecedes(Array(b.text.utf16))
        }.prefix(limit))
    }
}
