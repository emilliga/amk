import Foundation

/// Typo corrections and missing-space splits for an unrecognised word (P6 item 2).
/// Mirrors src/com/emili/adaptivekeyboard/TypoSuggestions.java: a keyboard-aware
/// Damerau-Levenshtein distance over each language's common words (neighbouring keys,
/// swapped and doubled letters are cheap; accents are folded), with frequency breaking
/// ties and the detected language first. Offered on the strip only, never applied.
enum TypoSuggestions {
    /// Words of one language with rank below `commonRank`, most frequent first.
    /// Compact (9 Dec 2026): the keyboard keeps one list per enabled language, and 20,000 separate
    /// strings, arrays and dictionary entries per language pushed it towards iOS's memory limit.
    /// Folded forms share one UTF-16 buffer; native spellings are kept only where they differ.
    final class WordList {
        let language: String
        let ranks: [Int]
        fileprivate let letters: [UInt64]
        /// Entry i's folded form is buffer[starts[i]..<starts[i + 1]].
        private let buffer: [UInt16]
        private let starts: [Int32]
        /// Native spellings that differ from the folded form, by entry.
        private let spellings: [Int32: String]
        /// Entries sorted by folded form, for rank(_:) and word(_:).
        private let order: [Int32]

        /// `rows` are (word, folded, rank) in rank order; the first spelling per folded form wins.
        init(language: String, rows: [(String, String, Int)]) {
            var seen = Set<String>(), buffer: [UInt16] = [], starts: [Int32] = [0], ranks: [Int] = [], letters: [UInt64] = [], spellings: [Int32: String] = [:]
            for (word, form, rank) in rows where seen.insert(form).inserted {
                let units = Array(form.utf16)
                if word != form { spellings[Int32(ranks.count)] = word }
                buffer.append(contentsOf: units); starts.append(Int32(buffer.count))
                ranks.append(rank); letters.append(TypoSuggestions.letters(units))
            }
            let bounds = { (i: Int) in Int(starts[i])..<Int(starts[i + 1]) }
            self.order = ranks.indices.sorted { buffer[bounds($0)].lexicographicallyPrecedes(buffer[bounds($1)]) }.map { Int32($0) }
            self.language = language
            self.buffer = buffer; self.starts = starts; self.ranks = ranks; self.letters = letters; self.spellings = spellings
        }
        var count: Int { ranks.count }
        fileprivate func units(_ i: Int) -> ArraySlice<UInt16> { buffer[Int(starts[i])..<Int(starts[i + 1])] }
        fileprivate func folded(_ i: Int) -> String { String(decoding: units(i), as: UTF16.self) }
        fileprivate func spelling(_ i: Int) -> String { spellings[Int32(i)] ?? folded(i) }
        private func find(_ form: String) -> Int? {
            let key = Array(form.utf16)
            var low = 0, high = order.count - 1
            while low <= high {
                let mid = (low + high) / 2, entry = Int(order[mid]), value = units(entry)
                if value.elementsEqual(key) { return entry }
                if value.lexicographicallyPrecedes(key) { low = mid + 1 } else { high = mid - 1 }
            }
            return nil
        }
        func rank(_ form: String) -> Int? { find(form).map { ranks[$0] } }
        func word(_ form: String) -> String { find(form).map { spelling($0) } ?? form }
    }

    struct Correction {
        let word: String, language: String, cost: Double, split: Bool
        var distance: Double = 0, lengthChange: Int = 0
    }

    static let commonRank = 20_000
    static let minLength = 3, maxLength = 24
    // Edit costs in tenths.
    static let substituteCost = 10, neighbour = 5, transpose = 6, insert = 10, delete = 10, repeatCost = 5
    static let otherLanguage = 0.4
    // Measured on the v2 packs' en/es/de words ranked 20,000-50,000: about 0.7% get an offer.
    static let rareRatio = 20, rareMinLength = 6

    /// Largest accepted distance for a typed word of this length.
    static func limit(_ length: Int) -> Double { length <= 4 ? 1.0 : length <= 7 ? 1.5 : 2.0 }

    static func letters(_ units: [UInt16]) -> UInt64 {
        var mask: UInt64 = 0
        for unit in units { mask |= 1 << UInt64(unit & 63) }
        return mask
    }

    /// Letters only, not a name (capitalised mid-sentence) or acronym, and long enough.
    static func eligible(_ token: String, sentenceStart: Bool) -> Bool {
        let length = token.unicodeScalars.count
        guard length >= minLength, length <= maxLength, let first = token.first else { return false }
        guard token.unicodeScalars.allSatisfy({ CharacterSet.letters.contains($0) || $0 == "'" || $0 == "\u{2019}" }) else { return false }
        let upper = first.isUppercase
        if upper && !sentenceStart { return false }
        return !(upper && token == token.uppercased())
    }

    /// The whole trigger: an eligible token that is not a known word, has no common
    /// completion and is not one of the user's own words.
    static func needsHelp(_ token: String, sentenceStart: Bool, bestRank: Int?, commonCompletion: Bool, personalWord: Bool) -> Bool {
        if personalWord || commonCompletion || !eligible(token, sentenceStart: sentenceStart) { return false }
        guard let bestRank else { return true }
        return bestRank >= LanguageDetector.knownRank
    }

    /// A rare but listed word (often a frequent misspelling, such as "goverment" at 45,501)
    /// gets a fix only when a much more frequent word is one misspelling-shaped edit away.
    static func rareWord(_ token: String, sentenceStart: Bool, bestRank: Int?, commonCompletion: Bool, personalWord: Bool) -> Bool {
        if personalWord || commonCompletion || !eligible(token, sentenceStart: sentenceStart) { return false }
        guard token.unicodeScalars.count >= rareMinLength, let bestRank else { return false }
        return bestRank >= commonRank && bestRank < LanguageDetector.knownRank
    }

    /// Neighbouring key, swapped or doubled letters (0.6 or less), or one missing letter;
    /// dropped or replaced letters are how real words differ, so they don't count.
    static func rareCorrections(_ token: String, lists: [WordList], detected: String?, layout: String, typedRank: Int, limit count: Int, stop: () -> Bool = { false }) -> [Correction] {
        let found = search(token, lists: lists, detected: detected, layout: layout, limit: Int.max, maximum: 1.0, maxRank: typedRank / rareRatio, stop: stop)
        return Array(found.filter { $0.distance <= 0.6 || $0.lengthChange == 1 }.prefix(count))
    }

    /// Up to `limit` corrections, cheapest first, the detected language preferred.
    static func corrections(_ token: String, lists: [WordList], detected: String?, layout: String, limit count: Int, stop: () -> Bool = { false }) -> [Correction] {
        search(token, lists: lists, detected: detected, layout: layout, limit: count, maximum: limit(AMKCore.fold(token).utf16.count), maxRank: Int.max, stop: stop)
    }

    private static func search(_ token: String, lists: [WordList], detected: String?, layout: String, limit count: Int, maximum: Double, maxRank: Int, stop: () -> Bool) -> [Correction] {
        let typed = AMKCore.fold(token)
        let units = Array(typed.utf16)
        guard units.count >= 2 else { return [] }
        let bound = Int((maximum * 10).rounded())
        let table = adjacency(layout)
        let typedLetters = letters(units)
        let t0 = units[0], t1 = units[1]
        var buffer = [Int](repeating: 0, count: 3 * (maxLength + 4))
        var best: [String: Correction] = [:]
        for list in lists {
            let penalty = detected != nil && detected != list.language ? otherLanguage : 0
            for i in 0..<list.count {
                if list.ranks[i] > maxRank { break } // lists are in rank order
                // A newer keystroke has cancelled this lookup: stop within 1,024 words.
                if i & 1023 == 0 && stop() { return [] }
                let candidate = list.units(i)
                let size = candidate.count
                if size < 2 || size > maxLength + 2 || Double(abs(size - units.count)) > maximum { continue }
                let c0 = candidate[candidate.startIndex], c1 = candidate[candidate.startIndex + 1]
                // Typos rarely hit both of the first two letters.
                if !(c0 == t0 || c1 == t1 || c1 == t0 || c0 == t1) { continue }
                if candidate.elementsEqual(units) { continue }
                // Each letter only one side uses needs an edit of at least `neighbour`.
                let missing = max((typedLetters & ~list.letters[i]).nonzeroBitCount, (list.letters[i] & ~typedLetters).nonzeroBitCount)
                if missing * neighbour > bound { continue }
                let tenths = distance(units, candidate, table, bound, &buffer)
                if tenths > bound { continue }
                let cost = Double(tenths) / 10 + 0.15 * log10(Double(list.ranks[i] + 10)) + penalty
                let key = list.folded(i)
                if best[key].map({ cost < $0.cost }) ?? true {
                    best[key] = Correction(word: list.spelling(i), language: list.language, cost: cost, split: false, distance: Double(tenths) / 10, lengthChange: size - units.count)
                }
            }
        }
        let sorted = best.values.sorted { $0.cost != $1.cost ? $0.cost < $1.cost : $0.word < $1.word }
        return Array(sorted.prefix(count))
    }

    /// Splits a run-together word into two or three common words of one language,
    /// for example "theexample" into "the example". Nil when no split is convincing.
    static func split(_ token: String, lists: [WordList], detected: String?) -> Correction? {
        let characters = Array(AMKCore.fold(token))
        let n = characters.count
        guard n >= 4 else { return nil }
        var best: Correction?
        for list in lists {
            let penalty = detected != nil && detected != list.language ? otherLanguage : 0
            for i in 1..<n {
                let first = String(characters[0..<i])
                guard usable(list, first) else { continue }
                let rest = Array(characters[i...])
                let restText = String(rest)
                if usable(list, restText) { best = cheaper(best, list, [first, restText], penalty) }
                if n > 16 { continue }
                for j in 1..<rest.count {
                    let second = String(rest[0..<j]), third = String(rest[j...])
                    if usable(list, second) && usable(list, third) { best = cheaper(best, list, [first, second, third], penalty) }
                }
            }
        }
        guard let best else { return nil }
        // Keep the user's capital on the first word.
        let word = token.first?.isUppercase == true ? best.word.prefix(1).uppercased() + best.word.dropFirst() : best.word
        return Correction(word: word, language: best.language, cost: best.cost, split: true)
    }

    // Single letters are only words when very common ("a", "y", "e", "à").
    private static func usable(_ list: WordList, _ form: String) -> Bool {
        guard let rank = list.rank(form) else { return false }
        return form.count > 1 || rank < 50
    }

    private static func cheaper(_ best: Correction?, _ list: WordList, _ parts: [String], _ penalty: Double) -> Correction? {
        var cost = penalty + Double(parts.count - 2)
        for part in parts { cost += 0.25 * log10(Double((list.rank(part) ?? 0) + 10)) }
        if let best, cost >= best.cost { return best }
        return Correction(word: parts.map { list.word($0) }.joined(separator: " "), language: list.language, cost: cost, split: true)
    }

    /// Optimal-string-alignment distance in tenths over three rows of `buffer`;
    /// stops as soon as a whole row exceeds `bound`.
    static func distance<B: RandomAccessCollection>(_ a: [UInt16], _ b: B, _ table: [Bool], _ bound: Int, _ buffer: inout [Int]) -> Int where B.Element == UInt16, B.Index == Int {
        let n = a.count, m = b.count, width = m + 1, first = b.startIndex
        if buffer.count < 3 * width { buffer = [Int](repeating: 0, count: 3 * width) }
        var older = 0, previous = width, current = 2 * width
        for j in 0...m { buffer[previous + j] = j * insert }
        if n == 0 || m == 0 { return n == 0 ? m * insert : n * delete }
        for i in 1...n {
            let x = a[i - 1]
            buffer[current] = i * delete
            var rowBest = buffer[current]
            // Typing a letter twice ("helllo") is cheaper than another extra letter.
            let deletion = i > 1 && a[i - 2] == x ? repeatCost : delete
            for j in 1...m {
                let y = b[first + j - 1]
                let sx = slot(x), sy = slot(y)
                let substitute = x == y ? 0 : (sx >= 0 && sy >= 0 && table[sx * slots + sy]) ? neighbour : substituteCost
                var value = min(min(buffer[previous + j] + deletion, buffer[current + j - 1] + insert), buffer[previous + j - 1] + substitute)
                if i > 1 && j > 1 && x == b[first + j - 2] && a[i - 2] == y && x != y { value = min(value, buffer[older + j - 2] + transpose) }
                buffer[current + j] = value
                if value < rowBest { rowBest = value }
            }
            if rowBest > bound { return rowBest }
            (older, previous, current) = (previous, current, older)
        }
        return buffer[previous + m]
    }

    /// Table slots: ASCII as is, Cyrillic U+0400-U+047F after it (P6 item 13).
    static let slots = 400
    static func slot(_ unit: UInt16) -> Int {
        unit < 128 ? Int(unit) : (0x400..<0x480).contains(unit) ? 128 + Int(unit - 0x400) : (0x370..<0x400).contains(unit) ? 256 + Int(unit - 0x370) : -1
    }

    /// Letters whose key centres are at most about one key apart, as a 256 x 256 table. Latin and
    /// Cyrillic keys are never on screen together, so the two layouts are measured separately.
    static func adjacency(_ layout: String) -> [Bool] {
        var table = [Bool](repeating: false, count: slots * slots)
        for letters in [AMKPreferences.letterRows(layout), AMKPreferences.cyrillicRows, AMKPreferences.greekRows] {
            var centres: [(Int, Double, Double)] = []
            for (r, row) in letters.map({ $0.joined() }).enumerated() {
                // The top two rows are centred in ten key widths; the bottom row starts after shift.
                let offset = r < 2 ? Double(10 - row.count) / 2 : 1.0
                for (c, unit) in row.utf16.enumerated() where slot(unit) >= 0 { centres.append((slot(unit), offset + Double(c), Double(r))) }
            }
            for a in centres { for b in centres where a.0 != b.0 {
                let dx = a.1 - b.1, dy = a.2 - b.2
                if dx * dx + dy * dy <= 1.3 * 1.3 { table[a.0 * slots + b.0] = true }
            } }
        }
        return table
    }
}
