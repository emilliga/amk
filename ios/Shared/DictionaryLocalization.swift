import UIKit
import Translation
import CryptoKit
import SwiftUI

/// Dictionary text is English unless a caller names its language (owner, 13 Dec 2026: French and German definitions,
/// written in their own language, were translated as if English). Cache translations by content and display language.
enum DictionaryLocalization {
    @MainActor private static var cloudRequests: [String: Task<String, Error>] = [:]
    private static let cacheSlots = 64
    private static let maxCachedBytes = 16 * 1024
    private static let cacheLock = NSLock()
    private static let migrationKey = "amk-dictionary-cache-migrated-v1"
    private static var migratedDomains: Set<String> = []

    static func cacheKey(_ text: String, language: String) -> String {
        "dictionary-translation-" + language + "-" + SHA256.hash(data: Data(text.utf8)).map { String(format: "%02x", $0) }.joined()
    }
    static func cacheSlotKey(_ key: String) -> String {
        var digest = SHA256.hash(data: Data(key.utf8)).makeIterator()
        let slot = Int(digest.next() ?? 0) % cacheSlots
        return "amk-dictionary-cache-v1-" + String(slot)
    }
    private static func cached(_ key: String, in store: UserDefaults) -> (text: String?, google: Bool)? {
        if let entry = store.dictionary(forKey: cacheSlotKey(key)), entry["key"] as? String == key {
            return (entry["text"] as? String, entry["google"] as? Bool ?? false)
        }
        // A read-only App Group may still hold legacy results until the app migrates them.
        guard let text = store.string(forKey: key) else { return nil }
        return (text, store.bool(forKey: key + "-google"))
    }
    private static func cached(_ key: String) -> (text: String?, google: Bool)? {
        if let shared = UserDefaults(suiteName: AMKPreferences.appGroup), let entry = cached(key, in: shared) { return entry }
        return cached(key, in: .standard)
    }
    private static func store(_ text: String, key: String, google: Bool, in defaults: UserDefaults) {
        var entry: [String: Any] = ["key": key, "google": google]
        // Keep attribution for the displayed note even when it is too large to persist.
        if text.utf8.count <= maxCachedBytes { entry["text"] = text }
        defaults.set(entry, forKey: cacheSlotKey(key))
    }
    private static func migrate(in defaults: UserDefaults, domain: String?) {
        guard let domain, migratedDomains.insert(domain).inserted, !defaults.bool(forKey: migrationKey),
              let values = defaults.persistentDomain(forName: domain) else { return }
        let format = #"^dictionary-translation-[a-zA-Z0-9-]{2,35}-[0-9a-f]{64}$"#
        for key in values.keys.sorted() where key.range(of: format, options: .regularExpression) != nil {
            if let text = values[key] as? String, defaults.object(forKey: cacheSlotKey(key)) == nil {
                store(text, key: key, google: values[key + "-google"] as? Bool ?? false, in: defaults)
            }
            defaults.removeObject(forKey: key)
            defaults.removeObject(forKey: key + "-google")
        }
        defaults.set(true, forKey: migrationKey)
    }
    static func immediate(_ original: String, language: String, source: String = "en") -> String? {
        if original.isEmpty || language == source { return original }
        if let localized = (DeviceText.strings[language] as? [String: String])?[original] { return localized }
        return cached(cacheKey(original, language: language))?.text
    }
    static var displayLanguage: String {
        guard let preferred = Locale.preferredLanguages.first else { return DeviceText.language }
        let language = Locale.Language(identifier: preferred)
        guard let code = language.languageCode?.identifier else { return DeviceText.language }
        return code == "zh" ? language.minimalIdentifier : code
    }

    static func remember(_ text: String, original: String, language: String, google: Bool = false, share: Bool = true) {
        let key = cacheKey(original, language: language)
        cacheLock.lock(); defer { cacheLock.unlock() }
        migrate(in: .standard, domain: Bundle.main.bundleIdentifier)
        store(text, key: key, google: google, in: .standard)
        if share, let shared = UserDefaults(suiteName: AMKPreferences.appGroup) {
            migrate(in: shared, domain: AMKPreferences.appGroup)
            store(text, key: key, google: google, in: shared)
        }
    }

    static func usesGoogle(original: String, language: String) -> Bool {
        guard !original.isEmpty, language != "en",
              (DeviceText.strings[language] as? [String: String])?[original] == nil else { return false }
        return cached(cacheKey(original, language: language))?.google ?? false
    }

    /// The gateway counts Unicode scalars, including spaces. Preserve all source
    /// characters while preferring word boundaries for long dictionary notes.
    static func cloudChunks(_ text: String, limit: Int = OnlinePhraseTranslation.maximumLength) -> [String] {
        guard limit > 0 else { return [] }
        let scalars = Array(text.unicodeScalars)
        var chunks: [String] = [], start = 0
        while start < scalars.count {
            var end = min(start + limit, scalars.count)
            if end < scalars.count,
               let boundary = scalars[start..<end].lastIndex(where: { CharacterSet.whitespacesAndNewlines.contains($0) }) {
                end = boundary + 1
            }
            chunks.append(String(String.UnicodeScalarView(scalars[start..<end])))
            start = end
        }
        return chunks
    }

    @MainActor private static func googleTranslation(_ original: String, source: String = "en", target: String, code: String,
                                                     active: () -> Bool, permitted: () -> Bool) async throws -> String {
        var translated: [String] = []
        for chunk in cloudChunks(original) {
            guard active(), permitted(), !Task.isCancelled else { throw CancellationError() }
            if chunk.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { continue }
            translated.append(try await googleChunk(chunk, source: source, target: target, code: code, share: permitted))
        }
        guard !translated.isEmpty else { throw OnlinePhraseTranslation.Failure.unavailable }
        return translated.joined(separator: " ")
    }

    @MainActor private static func googleChunk(_ text: String, source: String, target: String, code: String, share: () -> Bool) async throws -> String {
        try await cachedGoogleChunk(text, target: target, share: share) {
            try await OnlinePhraseTranslation.translate(text, source: source, target: target, code: code, kind: "note")
        }
    }

    @MainActor static func cachedGoogleChunk(_ text: String, target: String,
                                             share: () -> Bool = { true },
                                             translate: @escaping @MainActor () async throws -> String) async throws -> String {
        if let cached = immediate(text, language: target) { return cached }
        let key = cacheKey(text, language: target)
        if let request = cloudRequests[key] { return try await request.value }
        // A panel rebuild shares this request instead of charging for the same note twice.
        // Cache a completed response even if the initiating view has since disappeared.
        let request = Task { try await translate() }
        cloudRequests[key] = request
        defer { cloudRequests.removeValue(forKey: key) }
        let translated = try await request.value
        remember(translated, original: text, language: target, google: true, share: share())
        return translated
    }

    /// Untranslated English is never presented as a phone-language definition.
    /// One status is enough for a list containing several unresolved meanings.
    static func presentation(_ known: [String?], status: String) -> [String] {
        var needsStatus = true
        return known.map { value in
            if let value { return value }
            guard needsStatus else { return "" }
            needsStatus = false
            return status
        }
    }

    /// Editorial/cached notes and installed Apple models come first. Missing local
    /// translations use the owner's enabled Google gateway and its existing quota.
    @MainActor static func render(_ originals: [String], source: String = "en", localized: [Int: String] = [:], in owner: UIViewController,
                                  visibleIn anchor: UIView? = nil, update: @escaping ([String]) -> Void) {
        let target = displayLanguage
        var known = originals.indices.map { localized[$0] ?? immediate(originals[$0], language: target, source: source) }
        let missing = originals.indices.filter { known[$0] == nil }
        update(presentation(known, status: DeviceText.text("Translating…")))
        guard !missing.isEmpty else { return }
        let unavailable = DeviceText.text("Translation unavailable")
        let hasAnchor = anchor != nil
        let active = { [weak owner, weak anchor] in
            displayLanguage == target && (hasAnchor ? anchor?.window != nil : owner?.viewIfLoaded?.window != nil)
        }
        let preferences = AMKPreferences()
        let code = preferences.onlinePhraseCode
        let canShare = { [weak owner] in
            guard let owner else { return false }
            // The containing app has no text field; the keyboard needs Full Access and an allowed field (D1).
            guard let keyboard = owner as? UIInputViewController else { return true }
            return keyboard.hasFullAccess && EgressPolicy.fieldAllowed(keyboard.textDocumentProxy)
        }
        let permitted = {
            preferences.reload()
            return preferences.allowsOnlineTranslation && OnlinePhraseTranslation.hasCredential(code)
                && OnlinePhraseTranslation.endpoint != nil && canShare()
        }
        let cloudFill = { (values: [String?]) async in
            var values = values
            for index in originals.indices where values[index] == nil {
                guard active(), !Task.isCancelled else { return }
                do {
                    let translated = try await googleTranslation(originals[index], source: source, target: target, code: code, active: active, permitted: permitted)
                    remember(translated, original: originals[index], language: target, google: true, share: canShare())
                    guard active(), !Task.isCancelled else { return }
                    values[index] = translated
                    update(presentation(values, status: DeviceText.text("Translating…")))
                } catch {
                    if case OnlinePhraseTranslation.Failure.invalidCode? = error as? OnlinePhraseTranslation.Failure {
                        preferences.invalidateTrialCode(code)
                    }
                    if active() { update(presentation(values, status: unavailable)) }
                    return
                }
            }
        }
        if owner is UIInputViewController {
            Task {
                for index in missing {
                    guard active(), !Task.isCancelled else { return }
                    var result: KeyboardTranslation.PhraseResult = .needsNewerIOS
                    if #available(iOS 26.0, *) {
                        result = await KeyboardTranslation.requestPhrase(originals[index], source: source, target: target)
                    }
                    // Meanings and etymology share the local provider. Wait briefly for the
                    // other panel rather than treating its in-flight request as unavailable.
                    for _ in 0..<20 {
                        guard case .busy = result, active(), !Task.isCancelled else { break }
                        do { try await Task.sleep(nanoseconds: 250_000_000) } catch { return }
                        result = await KeyboardTranslation.requestPhrase(originals[index], source: source, target: target)
                    }
                    guard active(), !Task.isCancelled else { return }
                    if case let .translated(text) = result {
                        remember(text, original: originals[index], language: target, share: canShare())
                        known[index] = text
                        update(presentation(known, status: DeviceText.text("Translating…")))
                    } else {
                        // Prefer local translation again for each later note when available.
                        do {
                            let text = try await googleTranslation(originals[index], source: source, target: target, code: code, active: active, permitted: permitted)
                            remember(text, original: originals[index], language: target, google: true, share: canShare())
                            guard active(), !Task.isCancelled else { return }
                            known[index] = text
                            update(presentation(known, status: DeviceText.text("Translating…")))
                        } catch {
                            if active() { update(presentation(known, status: unavailable)) }
                            return
                        }
                    }
                }
            }
            return
        }
        guard #available(iOS 18.0, *) else {
            Task { await cloudFill(known) }; return
        }
        Task {
            let availability = LanguageAvailability()
            guard await availability.status(from: AMKCore.translationModelLanguage(source), to: AMKCore.translationModelLanguage(target)) == .installed else {
                await cloudFill(known); return
            }
            guard active(), !Task.isCancelled else { return }
            let requests = missing.map { TranslationSession.Request(sourceText: originals[$0], clientIdentifier: String($0)) }
            weak var activeHost: UIViewController?
            let translator = AutomaticDictionaryTranslation(requests: requests, source: source, target: target) { responses in
                defer {
                    activeHost?.willMove(toParent: nil)
                    activeHost?.view.removeFromSuperview()
                    activeHost?.removeFromParent()
                }
                guard active() else { return }
                for response in responses {
                    guard let identifier = response.clientIdentifier, let index = Int(identifier), originals.indices.contains(index), !response.targetText.isEmpty else { continue }
                    remember(response.targetText, original: originals[index], language: target, share: canShare())
                    known[index] = response.targetText
                }
                update(presentation(known, status: DeviceText.text("Translating…")))
                if known.contains(where: { $0 == nil }) { Task { await cloudFill(known) } }
            }
            let host = UIHostingController(rootView: translator)
            activeHost = host
            owner.addChild(host); host.view.backgroundColor = .clear
            host.view.isUserInteractionEnabled = false; host.view.accessibilityElementsHidden = true
            host.view.frame = CGRect(x: 0, y: 0, width: 1, height: 1)
            owner.view.addSubview(host.view); host.didMove(toParent: owner)
        }
    }
    static func localizedOrigin(_ word: String, code: String) -> [Int: String] {
        if let note = DeviceText.originNote(code, word)?[displayLanguage].map(SensitiveTerms.clean), !note.isEmpty { return [0: note] }
        return [:]
    }
}

@available(iOS 18.0, *)
private struct AutomaticDictionaryTranslation: View {
    let requests: [TranslationSession.Request]
    let source: String
    let target: String
    let update: ([TranslationSession.Response]) -> Void
    var body: some View {
        Color.clear.translationTask(source: AMKCore.translationModelLanguage(source), target: AMKCore.translationModelLanguage(target)) { session in
            do {
                let responses = try await session.translations(from: requests)
                guard !Task.isCancelled else { return }
                await MainActor.run { update(responses) }
            } catch {
                // Finish and remove the hidden host after unavailable or declined models too.
                await MainActor.run { update([]) }
            }
        }
    }
}

/// Egress decision D1: typed or looked-up text leaves the device only on an explicit request, and never from
/// these fields. Same rule as the live lookup experiment's `LiveLookupPolicy.fieldAllowed`.
enum EgressPolicy {
    static func fieldAllowed(secure: Bool, keyboardType: UIKeyboardType?, contentType: UITextContentType?) -> Bool {
        if secure { return false }
        if let keyboardType, [.emailAddress, .URL, .webSearch, .numberPad, .decimalPad, .phonePad, .asciiCapableNumberPad, .namePhonePad].contains(keyboardType) { return false }
        if let contentType {
            let blocked: [UITextContentType] = [.password, .newPassword, .oneTimeCode, .username, .emailAddress, .URL,
                                                 .creditCardNumber, .telephoneNumber, .name, .givenName, .familyName,
                                                 .fullStreetAddress, .streetAddressLine1, .streetAddressLine2, .postalCode]
            if blocked.contains(contentType) { return false }
        }
        return true
    }

    static func fieldAllowed(_ proxy: UITextDocumentProxy) -> Bool {
        fieldAllowed(secure: proxy.isSecureTextEntry ?? false, keyboardType: proxy.keyboardType, contentType: proxy.textContentType ?? nil)
    }
}
