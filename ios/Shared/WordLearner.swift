import Foundation

/// Learns words the user types that no dictionary knows (P6 item 6). Mirrors
/// src/com/emili/adaptivekeyboard/WordLearner.java: a word typed key by key and ended by a
/// space, punctuation or return is pending; it counts once the user moves on, is dropped if
/// they delete back into it, and its third use returns it to be saved as a personal word.
/// Suggestions and corrections never count. Counts stay on the device, at most 500 words.
final class WordLearner {
    static let threshold = 3, capacity = 500, maxLength = 40
    private static let closing: Set<Character> = [".", ",", "!", "?", ";", ":", "…", ")", "]", "}", "\"", "”", "»", "।", "॥"]
    private static let opening: Set<Character> = ["(", "[", "{", "\"", "'", "“", "‘", "«", "¿", "¡"]

    private struct Count { var word: String; var uses: Int }
    /// Keys in least-recently-used order (oldest first).
    private var order: [String] = []
    private var counts: [String: Count] = [:]
    private var pending: String?
    /// Letters typed by key since the last separator; nil when the text was not typed here.
    private var typed: String?
    private(set) var dirty = false

    // MARK: Pure rules

    static func joiner(_ c: Character) -> Bool { c == "'" || c == "’" || c == "-" }

    /// Letters only (apostrophes and hyphens inside), 2-40 long: no digits, @, URLs or emails.
    static func countable(_ word: String) -> Bool {
        let characters = Array(word)
        guard characters.count >= 2, characters.count <= maxLength,
              let first = characters.first, let last = characters.last,
              AMKCore.isLetter(first), AMKCore.isLetter(last) else { return false }
        var letters = 0
        for c in characters {
            if AMKCore.isLetter(c) && !c.isNumber { letters += 1 } else if !joiner(c) { return false }
        }
        return letters >= 2
    }
    /// A space, return or closing punctuation ends the word being typed; digits, @, / do not.
    static func isSeparator(_ text: String) -> Bool {
        guard text.count == 1, let c = text.first else { return false }
        return c.isWhitespace || c.isNewline || closing.contains(c)
    }
    /// The word touching the end of `before`, or "".
    static func trailingWord(_ before: String) -> String {
        var word = Substring(String(before.reversed().prefix { AMKCore.isLetter($0) || joiner($0) }.reversed()))
        while let first = word.first, joiner(first) { word.removeFirst() }
        while let last = word.last, joiner(last) { word.removeLast() }
        return String(word)
    }
    /// The whitespace-separated token at the end of `before`, without surrounding quotes or brackets.
    static func token(_ before: String) -> String {
        var raw = Substring(String(before.reversed().prefix { !$0.isWhitespace && !$0.isNewline }.reversed()))
        while let first = raw.first, opening.contains(first) || joiner(first) { raw.removeFirst() }
        while let last = raw.last, closing.contains(last) || joiner(last) { raw.removeLast() }
        return String(raw)
    }
    /// "Casa" at the start of a sentence is saved as "casa"; "Zsofi" mid-sentence keeps its capital.
    static func form(_ word: String, sentenceStart: Bool) -> String {
        guard sentenceStart, word.count >= 2, let first = word.first, first.isUppercase else { return word }
        let rest = word.dropFirst()
        return rest == rest.lowercased() ? word.lowercased() : word
    }
    static func key(_ word: String) -> String { word.lowercased() }

    // MARK: Typing events (each takes the text before the cursor, before the key's own effect)

    /// A letter key. Returns a pending word that now counts, or nil.
    func letter(_ text: String, before: String) -> String? {
        let done = moveOn(before, separatorKey: false)
        let word = Self.trailingWord(before)
        if word.isEmpty { typed = "" } else if typed != word { typed = nil } // a suggestion or cursor move put this here
        if typed != nil { typed! += text }
        return done
    }
    /// A separator key. Holds the word it ends as pending; returns the previous pending word.
    func separator(before: String) -> String? {
        let done = moveOn(before, separatorKey: true)
        let word = Self.trailingWord(before)
        // The whole token must be the word: "a@mail" or "v2beta" never counts.
        if let typed, !word.isEmpty, word == typed, word == Self.token(before), Self.countable(word) {
            pending = Self.form(word, sentenceStart: AMKCore.sentenceStart(String(before.dropLast(word.count))))
        }
        typed = ""
        return done
    }
    /// A digit, @, / or other symbol: the token is not a plain word.
    func other(before: String) -> String? {
        let done = moveOn(before, separatorKey: false)
        typed = nil
        return done
    }
    /// After a deletion: deleting back into the pending word means it was a mistake.
    func deleted(beforeNow: String) {
        let word = Self.trailingWord(beforeNow)
        if !word.isEmpty { pending = nil }
        if let current = typed { typed = current.hasPrefix(word) ? word : nil }
    }
    /// Leaving the field or the keyboard: the pending word counts.
    func confirm() -> String? { defer { pending = nil }; return pending }
    /// A new field or an unexpected cursor jump.
    func reset() { typed = nil; pending = nil }

    /// Another closing mark keeps a pending word waiting ("hola," then space); anything else
    /// glued to it drops it ("www." then "g").
    private func moveOn(_ before: String, separatorKey: Bool) -> String? {
        guard pending != nil else { return nil }
        if let last = before.last, last.isWhitespace || last.isNewline { return confirm() }
        if !separatorKey { pending = nil }
        return nil
    }

    // MARK: Counting

    /// Counts one use of an unknown word. Returns the word to save on its third use.
    func count(_ word: String, known: Bool) -> String? {
        let k = Self.key(word)
        if known || !Self.countable(word) { if remove(k) { dirty = true }; return nil }
        var entry = counts[k] ?? Count(word: word, uses: 0)
        _ = remove(k)
        // Keep a capital once it was seen mid-sentence.
        if word != Self.key(word) || entry.word == Self.key(entry.word) { entry.word = word }
        entry.uses += 1; dirty = true
        if entry.uses >= Self.threshold { return entry.word }
        counts[k] = entry; order.append(k)
        while order.count > Self.capacity { counts[order.removeFirst()] = nil }
        return nil
    }
    /// The user removed the word from their list: start its count again from zero.
    func forget(_ word: String) { if remove(Self.key(word)) { dirty = true } }
    func clear() { if !counts.isEmpty { dirty = true }; counts.removeAll(); order.removeAll(); pending = nil }
    func uses(_ word: String) -> Int { counts[Self.key(word)]?.uses ?? 0 }
    var size: Int { counts.count }

    private func remove(_ key: String) -> Bool {
        guard counts.removeValue(forKey: key) != nil else { return false }
        order.removeAll { $0 == key }
        return true
    }

    /// One "uses<TAB>word" line per word, oldest first.
    func serialize() -> String {
        dirty = false
        return order.compactMap { counts[$0].map { "\($0.uses)\t\($0.word)\n" } }.joined()
    }
    static func parse(_ data: String?) -> WordLearner {
        let learner = WordLearner()
        for line in (data ?? "").split(separator: "\n") {
            let parts = line.split(separator: "\t", maxSplits: 1)
            guard parts.count == 2, let uses = Int(parts[0]), uses > 0, uses < threshold else { continue }
            let word = String(parts[1])
            guard countable(word), learner.counts[key(word)] == nil else { continue }
            learner.counts[key(word)] = Count(word: word, uses: uses); learner.order.append(key(word))
        }
        while learner.order.count > capacity { learner.counts[learner.order.removeFirst()] = nil }
        return learner
    }
}
