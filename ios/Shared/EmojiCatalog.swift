import Foundation

/// Generated Unicode Emoji 15.1; see assets/licenses/UNICODE-LICENSE.txt.
/// The grid reads only emoji-grid.json (values and labels). The multilingual
/// keywords are searched in place in emoji-search.txt, which is folded when it is
/// generated and memory-mapped here, so searching adds almost nothing to the
/// keyboard extension's footprint (9 Dec 2026: building an in-memory index added
/// 15-20 MB and pushed the keyboard to 67 MB, next to iOS's kill limit).
enum EmojiCatalog {
    struct Entry: Decodable {
        let value: String; let label: String
        init(value: String, label: String) { self.value = value; self.label = label }
        init(from decoder: Decoder) throws {
            var pair = try decoder.unkeyedContainer()
            value = try pair.decode(String.self); label = try pair.decode(String.self)
        }
    }
    private final class ResourceAnchor: NSObject {}
    static let names = ["Faces","People","Nature","Food","Travel","Activities","Objects","Symbols","Flags"]
    static let groups: [[Entry]] = loadGroups()
    static func loadGroups() -> [[Entry]] {
        let bundle = Bundle(for: ResourceAnchor.self)
        guard let url = bundle.url(forResource: "emoji-grid", withExtension: "json"),
              let data = try? Data(contentsOf: url),
              let groups = try? JSONDecoder().decode([[Entry]].self, from: data) else { return [] }
        return groups
    }
    /// One folded line of label and keywords per entry, in grid order, read from the mapped file.
    final class SearchIndex {
        let entries: [Entry]
        /// Byte ranges of the lines in `data`; the bytes themselves stay in the mapped file.
        private let lines: [Range<Int>]
        private let data: Data
        private static weak var cached: SearchIndex?
        static func shared() -> SearchIndex {
            if let cached { return cached }
            let index = SearchIndex(); cached = index; return index
        }
        var lineCount: Int { lines.count }
        private init() {
            let entries = Array(EmojiCatalog.groups.joined())
            let bundle = Bundle(for: ResourceAnchor.self)
            var data = Data(), lines: [Range<Int>] = []
            if let url = bundle.url(forResource: "emoji-search", withExtension: "txt"),
               let mapped = try? Data(contentsOf: url, options: .alwaysMapped) {
                data = mapped
                lines.reserveCapacity(entries.count)
                mapped.withUnsafeBytes { (raw: UnsafeRawBufferPointer) in
                    var start = 0
                    for (offset, byte) in raw.enumerated() where byte == 0x0A { lines.append(start..<offset); start = offset + 1 }
                    if start < raw.count { lines.append(start..<raw.count) }
                }
            }
            // A stale or missing keyword file falls back to labels only.
            if lines.count != entries.count {
                data = Data(entries.map { AMKCore.fold($0.label) }.joined(separator: "\n").utf8)
                lines = []; var start = 0
                for label in entries.map({ AMKCore.fold($0.label) }) { let end = start + label.utf8.count; lines.append(start..<end); start = end + 1 }
            }
            self.entries = entries; self.lines = lines; self.data = data
        }
        func search(_ query: String) -> [Entry] {
            let words = AMKCore.fold(query).split(whereSeparator: \.isWhitespace).map(String.init)
            guard !words.isEmpty else { return [] }
            let needles = words.map { Array($0.utf8) }
            return data.withUnsafeBytes { (raw: UnsafeRawBufferPointer) -> [Entry] in
                guard let base = raw.baseAddress else { return [] }
                return entries.indices.filter { index in
                    let line = lines[index]
                    return words.indices.allSatisfy { w in
                        entries[index].value == words[w] || needles[w].withUnsafeBytes { needle in
                            memmem(base + line.lowerBound, line.count, needle.baseAddress, needle.count) != nil
                        }
                    }
                }.map { entries[$0] }
            }
        }
    }
    static func search(_ query: String) -> [Entry] { SearchIndex.shared().search(query) }
}

/// The process footprint that iOS compares with the keyboard extension limit.
enum MemoryFootprint {
    /// Decoding the emoji grid data may add at most this much.
    static let emojiDataBudgetMegabytes = 4.0
    /// Opening emoji, including the rendered glyphs, may add at most this much.
    /// The whole extension should stay under about 40 MB on a device.
    static let emojiOpenBudgetMegabytes = 12.0
    static func megabytes() -> Double? {
        var info = task_vm_info_data_t()
        var count = mach_msg_type_number_t(MemoryLayout<task_vm_info_data_t>.size / MemoryLayout<integer_t>.size)
        let result = withUnsafeMutablePointer(to: &info) {
            $0.withMemoryRebound(to: integer_t.self, capacity: Int(count)) {
                task_info(mach_task_self_, task_flavor_t(TASK_VM_INFO), $0, &count)
            }
        }
        return result == KERN_SUCCESS ? Double(info.phys_footprint) / 1_048_576 : nil
    }
}
