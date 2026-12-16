import Foundation

/// One explicit edit, held in memory for 15 seconds. Never stores typing history.
struct EditingState {
    private var anchor = "", following = "", inserted = "", original = ""
    private var expires: TimeInterval = 0
    mutating func clear() { self = EditingState() }
    mutating func remember(context: String, after: String, inserted: String, original: String, now: TimeInterval = ProcessInfo.processInfo.systemUptime) {
        anchor = String(context.suffix(64)); following = after
        self.inserted = inserted; self.original = original; expires = now + 15
    }
    func valid(before: String, after: String, selected: String = "", now: TimeInterval = ProcessInfo.processInfo.systemUptime) -> Bool {
        now < expires && matches(before: before, after: after, selected: selected)
    }
    /// The text around the cursor is still exactly what the edit left (UndoHistory: steps don't expire).
    func matches(before: String, after: String, selected: String = "") -> Bool {
        selected.isEmpty && !inserted.isEmpty && before.hasSuffix(anchor + inserted) && after == following
    }
    var deleteCount: Int { inserted.count }
    var restore: String { original }
    var remaining: TimeInterval { max(0, expires - ProcessInfo.processInfo.systemUptime) }
}

/// The one back arrow's history (owner, rc44: "keep the ctrl + z arrow so the user can go back many steps"). Each
/// change the keyboard makes pushes a step; each tap undoes the newest and the one before it becomes the next; at most
/// `limit` are kept. The history lasts while the text around the cursor is exactly what the newest step left;
/// typing, deleting, moving the cursor, or another field or app clears it. Mirrors UndoHistory.java.
struct UndoHistory<Step> {
    static var limit: Int { 20 }
    private(set) var steps: [Step] = []
    mutating func push(_ step: Step) { steps.append(step); if steps.count > Self.limit { steps.removeFirst(steps.count - Self.limit) } }
    mutating func pop() -> Step? { steps.popLast() }
    var peek: Step? { steps.last }
    var isEmpty: Bool { steps.isEmpty }
    var count: Int { steps.count }
    mutating func clear() { steps.removeAll() }
    /// Keeps the history only while the newest step still matches the text; returns whether anything is undoable.
    @discardableResult mutating func check(_ valid: (Step) -> Bool) -> Bool {
        if let top = peek, !valid(top) { steps.removeAll() }
        return !steps.isEmpty
    }
}

enum SuggestionEditing {
    struct Plan: Equatable {
        let deleteBefore: Int
        let consumeSpace: Bool
        let text: String
        let automaticSpace: Bool
    }
    static func plan(before: String, selected: String, after: String, expected: String, word: String, prose: Bool) -> Plan? {
        guard !expected.isEmpty, !word.isEmpty, selected.isEmpty, before.hasSuffix(expected) else { return nil }
        if let previous = before.dropLast(expected.count).last, AMKCore.isLetter(previous) || previous.isNumber || previous == "_" { return nil }
        if let next = after.first, AMKCore.isLetter(next) || next.isNumber || next == "_" { return nil }
        let space = prose && (after.isEmpty || after.hasPrefix(" "))
        return Plan(deleteBefore: expected.count, consumeSpace: space && after.hasPrefix(" "), text: word + (space ? " " : ""), automaticSpace: space)
    }
    static func closingPunctuation(_ text: String) -> Bool {
        text.count == 1 && ",.!?:;)]}»\"।॥".contains(text)
    }
}

enum PhraseEditing {
    /// The Owl shows for two words, or for Chinese or Japanese, which write a phrase without spaces (owner, rc43:
    /// "the owl disapears after the phrase is in chinese"). Mirrors PhraseContext.valid.
    static func phraseLike(_ words: [String]) -> Bool {
        if words.count >= 2 { return true }
        guard let word = words.first, word.filter(AMKCore.isLetter).count >= 2 else { return false }
        return HanText.hasHan(word) || HanText.hasKana(word)
    }
    struct Context: Equatable {
        let before: String
        let after: String
        let selection: String
    }

    struct Span: Equatable {
        let text: String
        let afterCursor: String
        /// The sentence around the cursor, not the whole field (the field is over the limit).
        var partial = false
    }

    /// Merely displaying language choices must never move the host's insertion point.
    static func visibleSpan(from context: Context, limit: Int) -> Span? {
        let selected = !context.selection.isEmpty
        let text = selected ? context.selection : context.before + context.after
        guard !text.isEmpty else { return nil }
        guard text.unicodeScalars.count <= limit else { return sentenceSpan(from: context, limit: limit) }
        return Span(text: text, afterCursor: selected ? "" : context.after)
    }

    /// Owner, 9 Dec 2026: "Sometimes is showing select the text to translate. instead of just translating". In a
    /// note longer than the limit, the Owl translates the sentence around the cursor; just after a full stop, the
    /// sentence just written. A line break also ends a sentence. Mirrors PhraseContext.sentence.
    static let sentenceEnds: Set<Character> = [".", "!", "?", "。", "！", "？", "\n"]
    static func sentenceSpan(from context: Context, limit: Int) -> Span? {
        guard context.selection.isEmpty else { return nil }
        let before = context.before
        func previous(_ index: String.Index) -> Character { before[before.index(before: index)] }
        // Just after a full stop (and any spaces), the sentence just written; otherwise the one the cursor is in.
        var stop = before.endIndex
        while stop > before.startIndex, previous(stop).isWhitespace, previous(stop) != "\n" { stop = before.index(before: stop) }
        let spaced = stop
        while stop > before.startIndex, previous(stop) != "\n", sentenceEnds.contains(previous(stop)) { stop = before.index(before: stop) }
        let ended = stop < spaced
        if !ended { stop = before.endIndex }
        var start = stop
        while start > before.startIndex, !sentenceEnds.contains(previous(start)) { start = before.index(before: start) }
        while start < before.endIndex, before[start].isWhitespace { start = before.index(after: start) }
        let head = String(before[start...])
        var tail = ""
        if !ended {
            for character in context.after {
                if character == "\n" { break }
                tail.append(character)
                if sentenceEnds.contains(character) { break }
            }
        }
        let text = head + tail
        guard phraseLike(text.split { !AMKCore.isLetter($0) }.map(String.init)),
              text.unicodeScalars.count <= limit else { return nil }
        return Span(text: text, afterCursor: tail, partial: true)
    }

    /// Resolve limited host windows only for an explicit translation or restore action.
    static func readSpan(from initial: Context, limit: Int, move: (Int) -> Context?) -> Span? {
        if !initial.selection.isEmpty { return visibleSpan(from: initial, limit: limit) }
        if let sentence = visibleSpan(from: initial, limit: limit), sentence.partial { return sentence }

        func readSide(forward: Bool) -> String? {
            var total = 0
            var offset = 0
            var context = initial
            var parts: [String] = []
            defer {
                // A changed selection, draft or document belongs to the host.
                if offset != 0, move(0) == context { _ = move(-offset) }
            }

            for _ in 0..<16 {
                let window = forward ? context.after : context.before
                if window.isEmpty {
                    return forward ? parts.joined() : parts.reversed().joined()
                }
                total += window.unicodeScalars.count
                guard total <= limit else { return nil }
                let step = window.utf16.count * (forward ? 1 : -1)
                guard let next = move(step), next != context else { return nil }
                guard next.selection.isEmpty else { return nil }
                let crossed = forward ? next.before : next.after
                let matches = forward
                    ? window.hasSuffix(crossed) || crossed.hasSuffix(window)
                    : window.hasPrefix(crossed) || crossed.hasPrefix(window)
                guard !crossed.isEmpty, matches else { return nil }
                offset += step
                parts.append(window)
                context = next
            }
            return nil
        }

        guard let before = readSide(forward: false), move(0) == initial,
              let after = readSide(forward: true), move(0) == initial,
              (before + after).unicodeScalars.count <= limit else { return sentenceSpan(from: initial, limit: limit) }
        return Span(text: before + after, afterCursor: after)
    }
}
