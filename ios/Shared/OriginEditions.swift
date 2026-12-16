import CryptoKit
import Foundation

/// language-packs-v7: origin_editions(language, folded, text_hash, edition, position) names each etymology row's
/// Wiktionary edition and page position, and name_origins(language, folded, name, kind, text, edition, position)
/// keeps proper-name origins apart from common words (P4's scripts/patch-etymology-packs.py, 53bdb18). v6 packs
/// lack both. Mirrors
/// src/com/emili/adaptivekeyboard/OriginEditions.java.
enum OriginEditions {
    static let nameLimit = 3
    /// The lookups both apps run; an unknown position (NULL) reads as -1.
    static let editionQuery = "SELECT text_hash,edition,IFNULL(position,-1) FROM origin_editions WHERE language=? AND folded=? LIMIT 256"
    static let nameQuery = "SELECT name,text,kind,edition,IFNULL(position,-1) FROM name_origins WHERE language=? AND folded=? LIMIT 32"
    /// text_hash: the first 16 hex digits of the SHA-256 of the etymologies row's UTF-8 text, lower case.
    static let textHashDigits = 16
    struct Row { let hash: String; let edition: String; let position: Int? }

    /// Lower-case SHA-256 hex of the row's text (UTF-8).
    static func sha(_ text: String) -> String {
        SHA256.hash(data: Data(text.utf8)).map { String(format: "%02x", $0) }.joined()
    }
    /// P4's text_hash for a text: the first 16 hex digits of its SHA-256.
    static func textHash(_ text: String) -> String { String(sha(text).prefix(textHashDigits)) }
    static func position(_ value: String) -> Int? { Int(value.trimmingCharacters(in: .whitespaces)).flatMap { $0 < 0 ? nil : $0 } }
    /// The rows of editionQuery, as read by OfflineDictionary.rows.
    static func rows(_ values: [[String]]) -> [Row] { values.filter { $0.count == 3 }.map { Row(hash: $0[0], edition: $0[1], position: position($0[2])) } }
    /// A stored text_hash names this text: P4's 16 digits, or any prefix of at least 8, in either case.
    static func names(_ stored: String?, _ textSha: String) -> Bool {
        guard let stored, stored.count >= 8 else { return false }
        return textSha.hasPrefix(stored.lowercased())
    }
    /// The edition row of a text, or nil when unknown (v6 packs).
    static func row(_ rows: [Row], text: String) -> Row? {
        guard !rows.isEmpty else { return nil }
        let hash = sha(text)
        return rows.first { names($0.hash, hash) }
    }
    static func edition(_ rows: [Row], text: String) -> String? { row(rows, text: text).flatMap { $0.edition.isEmpty ? nil : $0.edition } }
    static func position(_ rows: [Row], text: String) -> Int? { row(rows, text: text)?.position }
    /// 0 the UI language's edition, 1 English (also unknown), 2 any other.
    static func rank(_ edition: String?, ui: String?) -> Int {
        let e = edition.flatMap { $0.isEmpty ? nil : $0 } ?? "en"
        if let ui, e == ui { return 0 }
        return e == "en" ? 1 : 2
    }
    /// Origins by edition: the UI language's edition first, then English, then the others in the order they
    /// come. The order inside each edition (OriginOrder's lineage) is kept.
    /// Inside each edition rows follow their page position (P4's `position`); rows without one come after, in the
    /// order given (OriginOrder's lineage).
    static func byEdition<T>(_ items: [T], edition: (T) -> String?, position: (T) -> Int?, ui: String?) -> [T] {
        let grouped = byEdition(items, edition: edition, ui: ui)
        var groups: [Int] = [], last: String? = nil
        for item in grouped {
            let e = edition(item).flatMap { $0.isEmpty ? nil : $0 } ?? "en"
            groups.append(e == last ? (groups.last ?? 0) : (groups.last.map { $0 + 1 } ?? 0)); last = e
        }
        return grouped.enumerated().sorted { a, b in
            if groups[a.offset] != groups[b.offset] { return groups[a.offset] < groups[b.offset] }
            let pa = position(a.element) ?? Int.max, pb = position(b.element) ?? Int.max
            return pa != pb ? pa < pb : a.offset < b.offset
        }.map(\.element)
    }
    static func byEdition<T>(_ items: [T], edition: (T) -> String?, ui: String?) -> [T] {
        var firstSeen: [String: Int] = [:]
        for item in items { let e = edition(item) ?? "en"; if firstSeen[e] == nil { firstSeen[e] = firstSeen.count } }
        return items.enumerated().sorted { a, b in
            let x = rank(edition(a.element), ui: ui), y = rank(edition(b.element), ui: ui)
            if x != y { return x < y }
            if x == 2 {
                let fa = firstSeen[edition(a.element) ?? "en"] ?? 0, fb = firstSeen[edition(b.element) ?? "en"] ?? 0
                if fa != fb { return fa < fb }
            }
            return a.offset < b.offset
        }.map(\.element)
    }
    /// Hosts for the ⓘ source sentence in display order, or nil when every shown origin is English or unknown.
    static func sourceHosts(_ editions: [String?]) -> String? {
        var hosts: [String] = [], native = false
        for edition in editions {
            let code = edition.flatMap { $0.isEmpty ? nil : $0 } ?? "en"
            native = native || code != "en"
            let host = code + ".wiktionary.org"
            if !hosts.contains(host) { hosts.append(host) }
        }
        return native ? hosts.joined(separator: ", ") : nil
    }
    /// True when an origin of this edition is written in English, so it may be machine-translated for display.
    static func english(_ edition: String?) -> Bool { edition == nil || edition == "" || edition == "en" }
    /// Name origins show for a capitalized word ("Rosa", "Madrid") or a word with no common-word origin ("madrid").
    static func showNames(_ typed: String, commonOrigins: Bool) -> Bool {
        guard let first = typed.first else { return false }
        return first.isUppercase || !commonOrigins
    }
    /// English key (ui-localizations.json) for a name kind's heading.
    static func kindLabel(_ kind: String?) -> String {
        switch (kind ?? "").lowercased().replacingOccurrences(of: "-", with: "_").replacingOccurrences(of: " ", with: "_") {
        case "given_name", "given", "forename", "first_name": return "Given name"
        case "country": return "Country"
        case "city", "town": return "City"
        case "place", "place_name", "toponym", "region": return "Place name"
        default: return "Name"
        }
    }
}
