import Foundation
private final class DeviceTextResources {}
enum DeviceText {
    struct DictionarySense: Decodable {
        let id: String
        let concept: String
        let terms: [String: [String]]
        var definition: String? = nil
        var dictionaryOnly: Bool? = nil
    }
    struct DictionaryBundle: Decodable {
        let senses: [DictionarySense]
        let defaults: [String: String]
        let languagePreferences: [String: [String]]
        let nounPlurals: [String: [String: String]]
        // `origins` stays out of the decoded bundle: BundledOrigins searches assets/bundled-origins.tsv in place.
        var excludedSenses: Set<String>? = nil
        /// Compact first-ranked translations, {"<src_lang>": {"<src_folded>": "de=Affe;en=monkey"}} (OfflineDictionary).
        var direct: [String: [String: String]]? = nil
    }
    // Every target compiles DeviceText. Decode this shared graph only once, from the compact iOS copy
    // (scripts/build-ios-bundled-origins.py): 15 Dec 2026, decoding the whole 7.8 MB bundled-dictionary.json
    // twice pushed the keyboard towards its 77 MB limit, and iOS killed it while it was on screen.
    static let dictionaryBundle: DictionaryBundle = {
        guard let url = Bundle(for: DeviceTextResources.self).url(forResource: "bundled-dictionary-ios", withExtension: "json"),
              let data = try? Data(contentsOf: url, options: .alwaysMapped), let result = try? JSONDecoder().decode(DictionaryBundle.self, from: data) else {
            return DictionaryBundle(senses: [], defaults: [:], languagePreferences: [:], nounPlurals: [:])
        }
        return result
    }()

 static func displayLanguage(_ preferred: [String]) -> String {
  for identifier in preferred {
   let code = Locale(identifier: identifier).languageCode ?? ""
   if ["en","de","es","fr","it","hu","pt","tr","ru","pl","nl","cs"].contains(code) { return code }
  }
  return "en"
 }
 static var language: String { displayLanguage(Locale.preferredLanguages) }
 static func load(_ name: String) -> [String: Any] { guard let url = Bundle(for: DeviceTextResources.self).url(forResource: name, withExtension: "json"), let data = try? Data(contentsOf: url), let value = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else { return [:] }; return value }
 static let strings = load("ui-localizations")
 static let origins = load("origins-localized")
 static func bundledOrigin(_ code: String, _ word: String) -> String? {
  BundledOrigins.shared.text(for: code + ":" + AMKCore.fold(word))
 }
 /// A string in a given app language (falls back to English, then the key). Used for language names in a chosen locale.
 static func text(_ value: String, language code: String) -> String {
  (strings[code] as? [String: String])?[value] ?? (strings["en"] as? [String: String])?[value] ?? value
 }
 static func text(_ value: String) -> String {
  if value.hasPrefix("☑ ") || value.hasPrefix("☐ ") { return String(value.prefix(2)) + text(String(value.dropFirst(2))) }
  return (strings[language] as? [String: String])?[value] ?? value
 }
 static func originNote(_ code: String, _ word: String) -> [String: String]? {
  let aliases = origins["word_aliases"] as? [String: String] ?? [:], legacy = origins["aliases"] as? [String: String] ?? [:]
  let notes = origins["notes"] as? [String: [String: String]] ?? [:]
  let folded = AMKCore.fold(word)
  return notes[aliases[code + ":" + folded] ?? legacy[folded] ?? ""]
 }
 static func origin(_ word: String, code: String, original: String) -> String {
  if let note = originNote(code, word)?[language], !note.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { return note }
  if original.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { return "" }
  return DictionaryLocalization.immediate(original, language: language)
   ?? text("Translation unavailable")
 }
}

/// The bundled origins, searched in place in the memory-mapped assets/bundled-origins.tsv
/// (scripts/build-ios-bundled-origins.py): one `code:folded<TAB>text` line per origin, sorted by key bytes.
/// 9 Dec 2026: decoding all 22,500 origins kept several MB resident for the keyboard's whole life.
final class BundledOrigins {
    static let shared = BundledOrigins()
    private let data: Data
    /// Start offset of every line; 4 bytes per origin.
    private let starts: [Int32]
    init(url: URL? = Bundle(for: DeviceTextResources.self).url(forResource: "bundled-origins", withExtension: "tsv")) {
        let data = url.flatMap { try? Data(contentsOf: $0, options: .alwaysMapped) } ?? Data()
        var starts: [Int32] = []
        data.withUnsafeBytes { (raw: UnsafeRawBufferPointer) in
            var lineStart = 0
            for (offset, byte) in raw.enumerated() where byte == 0x0A {
                if offset > lineStart { starts.append(Int32(lineStart)) }
                lineStart = offset + 1
            }
            if lineStart < raw.count { starts.append(Int32(lineStart)) }
        }
        self.data = data; self.starts = starts
    }
    var count: Int { starts.count }
    func text(for key: String) -> String? {
        let needle = Array(key.utf8)
        return data.withUnsafeBytes { (raw: UnsafeRawBufferPointer) -> String? in
            guard let base = raw.baseAddress?.assumingMemoryBound(to: UInt8.self) else { return nil }
            func lineEnd(_ start: Int) -> Int {
                var end = start
                while end < raw.count && base[end] != 0x0A { end += 1 }
                return end
            }
            func keyEnd(_ start: Int, _ end: Int) -> Int {
                var tab = start
                while tab < end && base[tab] != 0x09 { tab += 1 }
                return tab
            }
            var low = 0, high = starts.count - 1
            while low <= high {
                let mid = (low + high) / 2, start = Int(starts[mid]), end = lineEnd(start), tab = keyEnd(start, end)
                // Compare the line's key with the needle byte by byte (the file is sorted the same way).
                var order = 0, i = 0
                while order == 0 {
                    let a: Int = start + i < tab ? Int(base[start + i]) : -1
                    let b: Int = i < needle.count ? Int(needle[i]) : -1
                    if a == -1 && b == -1 { break }
                    order = a < b ? -1 : a > b ? 1 : 0
                    i += 1
                }
                if order == 0 {
                    guard tab < end else { return nil }
                    var textEnd = end
                    if textEnd > tab + 1 && base[textEnd - 1] == 0x0D { textEnd -= 1 }
                    let escapedText = String(decoding: UnsafeBufferPointer(start: base + tab + 1, count: textEnd - tab - 1), as: UTF8.self)
                    return BundledOrigins.unescape(escapedText)
                }
                if order < 0 { low = mid + 1 } else { high = mid - 1 }
            }
            return nil
        }
    }
    static func unescape(_ value: String) -> String {
        guard value.contains("\\") else { return value }
        var result = "", escaped = false
        for character in value {
            if escaped { result.append(character == "n" ? "\n" : character); escaped = false }
            else if character == "\\" { escaped = true }
            else { result.append(character) }
        }
        return result
    }
}
