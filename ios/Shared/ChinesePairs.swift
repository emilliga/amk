import Foundation

/// How often one Chinese character follows another (assets/chinese-pairs.tsv, built by scripts/build-chinese-pairs.py from
/// Tatoeba's Mandarin sentences). Owner, 11 Dec 2026: "xiang" after 我 offered 向 before 想; 我想 is in 1,099 sentences,
/// 我向 in 45. Kept as two sorted arrays (about 56,000 pairs, under 1 MB) and binary-searched, so the keyboard extension's
/// memory stays small. Mirrors src/com/emili/adaptivekeyboard/ChinesePairs.java.
final class ChinesePairs {
    static let none = ChinesePairs(keys: [], counts: [])
    private let keys: [UInt64], counts: [Int32]
    private init(keys: [UInt64], counts: [Int32]) { self.keys = keys; self.counts = counts }

    static func key(_ first: UInt32, _ second: UInt32) -> UInt64 { UInt64(first) << 21 | UInt64(second) }

    /// Reads "<char><char>\t<count>" lines, sorted by code points as the build writes them; anything else is skipped.
    static func read(_ text: String) -> ChinesePairs {
        var keys: [UInt64] = [], counts: [Int32] = []
        keys.reserveCapacity(60000); counts.reserveCapacity(60000)
        var last: UInt64? = nil
        // "\r\n" is one Character in Swift, so split on any newline rather than "\n".
        for line in text.split(whereSeparator: \.isNewline) {
            let fields = line.split(separator: "\t")
            guard fields.count == 2, let count = Int32(fields[1].trimmingCharacters(in: .whitespacesAndNewlines)) else { continue }
            let scalars = Array(fields[0].unicodeScalars)
            guard scalars.count == 2 else { continue }
            let key = key(scalars[0].value, scalars[1].value)
            if let last, key <= last { continue }
            keys.append(key); counts.append(count); last = key
        }
        return ChinesePairs(keys: keys, counts: counts)
    }

    /// The bundled table, or an empty one when it is missing.
    static func bundled(_ bundle: Bundle = Bundle(for: ChinesePairs.self)) -> ChinesePairs {
        guard let url = bundle.url(forResource: "chinese-pairs", withExtension: "tsv"), let text = try? String(contentsOf: url, encoding: .utf8) else { return .none }
        return read(text)
    }

    var size: Int { keys.count }

    /// Sentences in which the word's first character follows `first`; 0 when there is no context or the pair is rare.
    func count(_ first: UInt32?, _ word: String) -> Int {
        guard let first, let second = word.unicodeScalars.first?.value else { return 0 }
        let target = Self.key(first, second)
        var low = 0, high = keys.count - 1
        while low <= high {
            let mid = (low + high) / 2
            if keys[mid] == target { return Int(counts[mid]) }
            if keys[mid] < target { low = mid + 1 } else { high = mid - 1 }
        }
        return 0
    }

    /// The last character before the composition when it is a Hanzi, else nil (no context).
    static func previous(_ before: String?) -> UInt32? {
        guard let scalar = before?.unicodeScalars.last, HanText.hasHan(String(scalar)) else { return nil }
        return scalar.value
    }
}
