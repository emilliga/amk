import Foundation

/// Only an explicitly inspected headword is requested. Keystrokes never call this service.
enum OnlineWordNotes {
    struct Notes {
        var definitions: [String] = []
        var origins: [String] = []
        var synonyms: [String] = []
        /// Set when the origins came from the word's own Wiktionary edition rather than the English one.
        var originSource: String?
        var isEmpty: Bool { definitions.isEmpty && origins.isEmpty && synonyms.isEmpty }
    }
    /// Settings disclosure and the source label for panels that show online notes (keys in ui-localizations.json).
    static let source = "Online notes from Kaikki.org (Wiktionary, CC BY-SA 4.0)"
    static let names = ["en":"English", "es":"Spanish", "de":"German", "fr":"French", "it":"Italian", "hu":"Hungarian", "pt":"Portuguese", "tr":"Turkish", "ru":"Russian", "pl":"Polish", "nl":"Dutch", "cs":"Czech", "el":"Greek", "la":"Latin"]
    static func url(code: String, word: String) -> URL? {
        guard let name = names[code], word.range(of: #"^[\p{L}\p{M}][\p{L}\p{M} ’'\-]{0,79}$"#, options: .regularExpression) != nil else { return nil }
        let allowed = CharacterSet(charactersIn: "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-._~")
        func encode(_ value: String) -> String { value.addingPercentEncoding(withAllowedCharacters: allowed) ?? "" }
        let scalars = Array(word.unicodeScalars)
        let first = String(String.UnicodeScalarView(scalars.prefix(1)))
        let second = String(String.UnicodeScalarView(scalars.prefix(2)))
        return URL(string: "https://kaikki.org/dictionary/\(name)/meaning/\(encode(first))/\(encode(second))/\(encode(word)).jsonl")
    }
    /// The word's own Wiktionary edition on Kaikki.org (owner, 28 Nov 2026), asked only for an etymology the
    /// English edition lacks. Same host and privacy rules: only the opened word is sent.
    static let nativeNames = ["cs": "čeština", "de": "Deutsch", "es": "Español", "fr": "Français", "it": "Italiano",
                              "nl": "Nederlands", "pl": "język polski", "pt": "Português", "ru": "Русский", "tr": "Türkçe",
                              "el": "Greek"] // the Greek edition names its languages in English
    static func nativeURL(code: String, word: String) -> URL? {
        guard let name = nativeNames[code], url(code: code, word: word) != nil else { return nil }
        let allowed = CharacterSet(charactersIn: "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-._~")
        func encode(_ value: String) -> String { value.addingPercentEncoding(withAllowedCharacters: allowed) ?? "" }
        let scalars = Array(word.unicodeScalars)
        let first = String(String.UnicodeScalarView(scalars.prefix(1))), second = String(String.UnicodeScalarView(scalars.prefix(2)))
        return URL(string: "https://kaikki.org/\(code)wiktionary/\(encode(name))/meaning/\(encode(first))/\(encode(second))/\(encode(word)).jsonl")
    }
    static func parse(_ data: Data, code: String, word: String) -> Notes {
        var result = Notes()
        guard data.count <= 2 * 1024 * 1024, let jsonl = String(data: data, encoding: .utf8) else { return result }
        func add(_ value: String?, to values: inout [String], limit: Int) {
            guard let value, !value.isEmpty, values.count < limit, !values.contains(value) else { return }
            values.append(value)
        }
        for line in jsonl.split(separator: "\n") {
            guard let item = (try? JSONSerialization.jsonObject(with: Data(line.utf8))) as? [String: Any], item["lang_code"] as? String == code, item["word"] as? String == word else { continue }
            // The English edition has etymology_text; native editions have an etymology_texts array.
            add(item["etymology_text"] as? String, to: &result.origins, limit: 4)
            for text in item["etymology_texts"] as? [String] ?? [] where !text.trimmingCharacters(in: .whitespaces).isEmpty { add(text, to: &result.origins, limit: 4) }
            let senses = item["senses"] as? [[String: Any]] ?? []
            for sense in senses { for gloss in sense["glosses"] as? [String] ?? [] where !WordSources.heading(gloss) && !SensitiveTerms.mentions(gloss) { add(gloss, to: &result.definitions, limit: 24) } }
            for section in [item] + senses { for entry in section["synonyms"] as? [[String: Any]] ?? [] {
                if let synonym = entry["word"] as? String, AMKCore.fold(synonym) != AMKCore.fold(word) { add(synonym, to: &result.synonyms, limit: 80) }
            } }
        }
        return result
    }
    static func lookup(code: String, word: String) async -> Notes {
        var notes = await fetch(url(code: code, word: word), code: code, word: word, retryLowercase: true)
        // No origin in the English edition: ask the word's own edition, and name it in the source line.
        if notes.origins.isEmpty, let address = nativeURL(code: code, word: word) {
            let own = await fetch(address, code: code, word: word, retryLowercase: false)
            if !own.origins.isEmpty { notes.origins = own.origins; notes.originSource = WordSources.editionHost(code) }
        }
        return notes
    }
    private static func fetch(_ url: URL?, code: String, word: String, retryLowercase: Bool) async -> Notes {
        // On for everyone (owner, 25 Nov 2026). Callers check the text field (D1); only the opened word is sent.
        guard let address = url else { return Notes() }
        var request = URLRequest(url: address, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 8)
        request.setValue("AMK/1.0 (word lookup; github.com/emilliga/adaptive-multilingual-keyboard)", forHTTPHeaderField: "User-Agent")
        // Ephemeral and redirect-free: looked-up words never reach the on-disk URL cache or another host.
        let session = URLSession(configuration: .ephemeral, delegate: RejectRedirects(), delegateQueue: nil)
        defer { session.invalidateAndCancel() }
        do {
            let (bytes, response) = try await session.bytes(for: request)
            guard let response = response as? HTTPURLResponse else { return Notes() }
            if retryLowercase, response.statusCode == 404, word != word.lowercased(with: Locale(identifier: code)) {
                return await lookup(code: code, word: word.lowercased(with: Locale(identifier: code)))
            }
            guard response.statusCode == 200, response.expectedContentLength <= 2 * 1024 * 1024 else { return Notes() }
            var data = Data()
            for try await byte in bytes { if Task.isCancelled || data.count >= 2 * 1024 * 1024 { return Notes() }; data.append(byte) }
            return parse(data, code: code, word: word)
        } catch { return Notes() }
    }

    private final class RejectRedirects: NSObject, URLSessionTaskDelegate {
        func urlSession(_ session: URLSession, task: URLSessionTask, willPerformHTTPRedirection response: HTTPURLResponse,
                        newRequest request: URLRequest, completionHandler: @escaping (URLRequest?) -> Void) {
            completionHandler(nil)
        }
    }
}
