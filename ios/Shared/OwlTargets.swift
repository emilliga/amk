import Foundation

/// The Owl's target languages (owner, 1 Dec 2026). Mirrors src/com/emili/adaptivekeyboard/OwlTargets.java:
/// with two languages on, a tap translates straight into the other one; with many, the bar lists every target
/// by name, most used first, and scrolls.
enum OwlTargets {
    /// Up to this many targets share the strip's width; more scroll sideways at a readable size.
    static let fits = 4

    /// Targets other than the source, most used first; ties keep the enabled order.
    static func order(_ enabled: [String], source: String?, uses: [String: Int]) -> [String] {
        let targets = enabled.filter { $0 != source }
        return targets.enumerated().sorted { a, b in
            let ua = uses[a.element] ?? 0, ub = uses[b.element] ?? 0
            return ua != ub ? ua > ub : a.offset < b.offset
        }.map(\.element)
    }
    /// With exactly two languages on: (source, target) to translate straight away, else nil. When detection is
    /// unsure, the phrase is taken as the keyboard's language and goes into the other one.
    static func direct(_ enabled: [String], detected: String?, keyboard: String?) -> (source: String, target: String)? {
        guard enabled.count == 2 else { return nil }
        let source = detected.flatMap { enabled.contains($0) ? $0 : nil } ?? keyboard.flatMap { enabled.contains($0) ? $0 : nil } ?? enabled[0]
        return (source, enabled[0] == source ? enabled[1] : enabled[0])
    }
    static func scrolls(_ targets: Int) -> Bool { targets > fits }
    /// The chip's label (owner, 1 Dec 2026: "the language abreviations are enough"): the code in capitals, and
    /// 简/繁 for Simplified/Traditional Chinese, which read as the script's own name. Full names go to accessibility.
    static func label(_ code: String) -> String {
        code == "zh-Hans" ? "简" : code == "zh-Hant" ? "繁" : code.uppercased()
    }
    /// Use counts kept as "code=count,code=count".
    static func parse(_ stored: String?) -> [String: Int] {
        var out: [String: Int] = [:]
        for part in (stored ?? "").split(separator: ",") {
            let kv = part.split(separator: "=")
            if kv.count == 2, kv[1].count <= 6, let n = Int(kv[1]), n >= 0 { out[String(kv[0])] = n }
        }
        return out
    }
    static func used(_ stored: String?, code: String) -> String {
        var uses = parse(stored); uses[code] = min(999_999, (uses[code] ?? 0) + 1)
        return uses.keys.sorted().map { $0 + "=" + String(uses[$0]!) }.joined(separator: ",")
    }
}
