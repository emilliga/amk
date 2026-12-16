import Foundation

enum WordDetailsPresentation {
    static func meaning(_ text: String) -> String {
        let value = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let first = value.first else { return "" }
        let capitalized = String(first).uppercased(with: Locale.current) + value.dropFirst()
        return "– " + capitalized + (".!?…:;。！？".contains(value.last!) ? "" : ".")
    }
    static func word(at utf16Index: Int, in text: String) -> String? {
        guard let regex = try? NSRegularExpression(pattern: #"[\p{L}\p{M}]+(?:[’'\-][\p{L}\p{M}]+)*"#) else { return nil }
        let source = text as NSString
        return regex.matches(in: text, range: NSRange(location: 0, length: source.length)).first { NSLocationInRange(utf16Index, $0.range) }.map { source.substring(with: $0.range) }
    }
    static func deleteWordCount(_ text: String) -> Int {
        var remaining = text[...], count = 0
        while remaining.last?.isWhitespace == true { remaining.removeLast(); count += 1 }
        while let last = remaining.last, !last.isWhitespace { remaining.removeLast(); count += 1 }
        return max(1, count)
    }
}
