import Foundation

/// The undo arrow's word erase (owner, 3 Dec 2026, rc45): after the keyboard's own steps (UndoHistory) are undone,
/// each tap erases one word. Mirrors WordErase.java (the rules are written there):
///   - inside a word or at its start: that whole word, plus one space;
///   - otherwise the word before the cursor with the spaces after and before it ("I don't see any" → "I don't see");
///   - a word is a run of non-space characters (punctuation attached, "don't" one word);
///   - Han, kana and CJK punctuation one character per tap; a line break on its own.
/// Counts are Characters (grapheme clusters), as UITextDocumentProxy.deleteBackward removes them; Devanagari
/// clusters and decomposed Hungarian accents stay whole.
enum WordErase {
    struct Range: Equatable { let before: Int; let after: Int }

    static func space(_ c: Character) -> Bool { !c.isNewline && c.isWhitespace }
    static func word(_ c: Character) -> Bool { !c.isNewline && !c.isWhitespace }
    static func cjk(_ c: Character) -> Bool {
        guard let v = c.unicodeScalars.first?.value else { return false }
        return (0x2E80...0x2FDF).contains(v) || (0x3000...0x30FF).contains(v) || (0x31F0...0x31FF).contains(v)
            || (0x3400...0x4DBF).contains(v) || (0x4E00...0x9FFF).contains(v) || (0xF900...0xFAFF).contains(v)
            || (0xFE30...0xFE4F).contains(v) || (0xFF00...0xFFEF).contains(v) || (0x20000...0x3FFFF).contains(v)
    }

    static func available(before: String, after: String, selected: String = "") -> Bool { range(before: before, after: after, selected: selected) != nil }

    /// What one tap erases, or nil when there is nothing (empty field, only spaces before the cursor, a selection).
    static func range(before: String, after: String, selected: String = "") -> Range? {
        guard selected.isEmpty else { return nil }
        let b = Array(before), a = Array(after)
        let last = b.last, next = a.first
        if let next, word(next), last == nil || !word(last!) || !cjk(last!) {
            if cjk(next), last == nil || !word(last!) { return Range(before: 0, after: 1) }
            var left = b.count
            while left > 0, word(b[left - 1]), !cjk(b[left - 1]) { left -= 1 }
            var right = 0
            while right < a.count, word(a[right]), !cjk(a[right]) { right += 1 }
            if right == 0 && left == b.count { return nil }
            let prior: Character? = left > 0 ? b[left - 1] : nil
            if right < a.count, space(a[right]), prior == nil || space(prior!) || prior!.isNewline { right += 1 }
            return Range(before: b.count - left, after: right)
        }
        var end = b.count
        while end > 0, space(b[end - 1]) { end -= 1 }
        if end == 0 { return nil }
        let c = b[end - 1]
        if c.isNewline { return Range(before: b.count - end + 1, after: 0) }
        var start = end - 1
        if cjk(c) { return Range(before: b.count - start, after: 0) }
        while start > 0, word(b[start - 1]), !cjk(b[start - 1]) { start -= 1 }
        while start > 0, space(b[start - 1]) { start -= 1 }
        return Range(before: b.count - start, after: 0)
    }

    /// The text after one tap.
    static func apply(before: String, after: String) -> (before: String, after: String) {
        guard let r = range(before: before, after: after) else { return (before, after) }
        return (String(before.dropLast(r.before)), String(after.dropFirst(r.after)))
    }
}
