import Foundation
import NaturalLanguage
import OSLog
import Security
import Translation

/// AMK Plus sessions. The app stores the Apple-signed proofs (AppTransaction and the latest AMK Plus
/// transaction) in the shared Keychain group; the app or the keyboard exchanges them at the gateway's
/// /session for a one-hour access token. Tier, remaining phrases and reset date are not secret and live
/// in the shared preferences for display.
enum CloudSession {
    static let plusProductID = "amk_plus_monthly"
    static let familyProductID = "amk_plus_family_monthly"
    /// Either AMK Plus product; Family Sharing members also hold the family product.
    static let paidProductIDs: Set<String> = [plusProductID, familyProductID]
    static let freePhrases = 30
    /// D4 (owner, 25 Nov 2026): AMK Plus 1,500 a month (fair use); Family 1,500 for each member.
    static let paidPhrases = 1500
    private static let service = "amk.cloud-session"

    struct Status: Decodable {
        let token: String
        let tier: String
        let expiresAt: String
        let remaining: Int?
        /// Phrases used this month whatever the tier; nil from a gateway that doesn't report it.
        let used: Int?
        let resetOn: String
        let accountToken: String
        let refresh: String?
    }

    static func read(_ account: String) -> String? {
        var query = baseQuery(account)
        query[kSecReturnData as String] = true
        query[kSecMatchLimit as String] = kSecMatchLimitOne
        var item: CFTypeRef?
        guard SecItemCopyMatching(query as CFDictionary, &item) == errSecSuccess, let data = item as? Data else { return nil }
        return String(data: data, encoding: .utf8)
    }

    static func write(_ account: String, _ value: String?) {
        let query = baseQuery(account)
        SecItemDelete(query as CFDictionary)
        guard let value else { return }
        var item = query
        item[kSecValueData as String] = Data(value.utf8)
        // Readable by the keyboard after the first unlock; never synced or included in other devices' backups.
        item[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        SecItemAdd(item as CFDictionary, nil)
    }

    private static func baseQuery(_ account: String) -> [String: Any] {
        [kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: service,
         kSecAttrAccount as String: account, kSecAttrAccessGroup as String: AMKPreferences.appGroup]
    }

    static var hasProof: Bool { read("app-transaction") != nil }

    /// "Jan 1" for the gateway's reset day (YYYY-MM-DD, the first of the next Pacific month).
    static func resetLabel(_ day: String, locale: Locale = .current) -> String {
        let parse = DateFormatter(); parse.locale = Locale(identifier: "en_US_POSIX"); parse.timeZone = TimeZone(secondsFromGMT: 0)
        parse.dateFormat = "yyyy-MM-dd"
        guard let date = parse.date(from: day) else { return day }
        let format = DateFormatter(); format.locale = locale; format.timeZone = TimeZone(secondsFromGMT: 0)
        format.setLocalizedDateFormatFromTemplate("MMMd")
        return format.string(from: date)
    }

    /// The strip message when the monthly cloud allowance is used up: when it resets, that offline translation
    /// still works and, for free users, where to get AMK Plus. The keyboard never shows prices or purchase buttons.
    static func limitMessage(tier: String, reset: String, localize: (String) -> String = { $0 }) -> String {
        if tier != "free" {
            return String(format: localize("This month's fair-use limit is reached. Cloud translation resumes %@."), reset)
        }
        return String(format: localize("Monthly limit reached, resets %@. Offline translation still works. Open AMK for AMK Plus."), reset)
    }

    /// P6 item 10: Plus or Family hides the keyboard's AMK Plus row; the app's entry says it is active.
    static func plusActive(tier: String) -> Bool { tier == "plus" || tier == "family" }
    static func menuLabel(tier: String) -> String { plusActive(tier: tier) ? "AMK Plus active" : "AMK Plus" }
    /// Owl phrases after which AMK Plus becomes visible (owner, 28 Nov 2026).
    static let plusVisibleAfter = 30
    /// Owner decision (28 Nov 2026): nothing about AMK Plus shows until this user has used 30 cloud phrases this
    /// month; from then on the app entry and keyboard row show as before, whatever the tier (everyone keeps full
    /// access). A store purchase always shows them. Per month (assumption): after the reset day the count is stale.
    static func showPlus(used: Int, resetOn: String, today: String, purchased: Bool) -> Bool {
        if purchased { return true }
        guard used >= plusVisibleAfter else { return false }
        return resetOn.isEmpty || today < resetOn
    }
    /// Phrases used this month: the gateway's count, or allowance minus remaining from an older gateway.
    static func usedPhrases(reported: Int, tier: String, remaining: Int) -> Int {
        if reported >= 0 { return reported }
        guard remaining >= 0 else { return -1 }
        return max(0, (tier == "free" ? freePhrases : paidPhrases) - remaining)
    }
    /// showPlus for this device: the gateway's Pacific month and the AMK Plus transaction in the shared Keychain.
    static func plusVisible(_ preferences: AMKPreferences) -> Bool {
        let pacific = TimeZone(identifier: "America/Los_Angeles") ?? .current
        let today = ISO8601DateFormatter.string(from: Date(), timeZone: pacific, formatOptions: [.withFullDate])
        let used = usedPhrases(reported: preferences.cloudUsed, tier: preferences.cloudTier, remaining: preferences.cloudRemaining)
        return showPlus(used: used, resetOn: preferences.cloudResetOn, today: today, purchased: read("plus-transaction") != nil)
    }

    /// The AMK Plus screen's status line: current plan and how much of this month's allowance is left.
    static func planStatus(tier: String, remaining: Int, reset: String, localize: (String) -> String = { $0 }) -> String {
        let name = tier == "plus" ? "AMK Plus" : tier == "family" ? "AMK Plus Family" : localize("Free")
        let allowance = tier == "free" ? freePhrases : paidPhrases
        guard remaining >= 0 else { return String(format: localize("Your plan: %@ · %ld cloud translations a month"), name, allowance) }
        return String(format: localize("Your plan: %@ · %ld of %ld cloud translations left this month · resets %@"), name, remaining, allowance, reset)
    }

    /// Lines for the keyboard's AMK Plus section. Status only: keyboard extensions can't present alerts (build 46
    /// crashed doing so) or reliably open the app, so the section tells people to open the AMK app themselves.
    static func keyboardStatus(tier: String, remaining: Int, reset: String, allowsOnline: Bool,
                               localize: (String) -> String = { $0 }) -> [String] {
        var lines: [String] = []
        switch tier {
        case "plus": lines.append(localize("You have AMK Plus."))
        case "family": lines.append(localize("You have AMK Plus Family."))
        default:
            if !allowsOnline {
                lines.append(localize("Cloud translation is off. Allow online translation in the AMK app to use it."))
            } else if remaining >= 0 {
                lines.append(String(format: localize("Cloud translations: %ld of %ld left this month · resets %@"), remaining, freePhrases, reset))
            }
        }
        lines.append(localize("Offline dictionaries and on-device translation stay free and unlimited."))
        if tier == "free" { lines.append(localize("Open the AMK app to get AMK Plus.")) }
        return lines
    }

    static func validToken(_ token: String) -> Bool {
        token.range(of: #"\Av2\.[A-Za-z0-9_-]{1,400}\.[A-Za-z0-9_-]{43}\z"#, options: .regularExpression) != nil
    }

    /// Stores the proofs the app read from StoreKit. A nil transaction means no active AMK Plus purchase.
    /// Changed proofs (a purchase, restore or expiry) force a full session so the gateway sees them.
    static func saveProofs(appTransaction: String, transaction: String?) {
        let changed = read("app-transaction") != appTransaction || read("plus-transaction") != transaction
        write("app-transaction", appTransaction)
        write("plus-transaction", transaction)
        if changed { write("session-token", nil); write("refresh-credential", nil) }
    }

    static func clearToken() { write("session-token", nil) }

    @MainActor private static var refreshing: Task<String?, Never>?

    private static func storedToken() -> String? {
        guard let stored = read("session-token"), let separator = stored.firstIndex(of: " "),
              let expiry = TimeInterval(stored[..<separator]), expiry - 60 > Date().timeIntervalSince1970 else { return nil }
        return String(stored[stored.index(after: separator)...])
    }

    /// A valid access token. Renews it with the rotating refresh credential, and only falls back to a full
    /// session with the Apple-signed proofs when that credential is missing, revoked or due for re-attestation.
    @MainActor static func token() async -> String? {
        if let token = storedToken() { return token }
        if let refreshing { return await refreshing.value }
        let task = Task { @MainActor () -> String? in
            if let token = await renew() { return token }
            return (try? await refresh())?.token
        }
        refreshing = task
        defer { refreshing = nil }
        return await task.value
    }

    /// POST /session/refresh. The app and the keyboard share the credential, so a 409 means the other process
    /// rotated it a moment ago: read what it stored instead of retrying with the old one.
    @MainActor private static func renew() async -> String? {
        for attempt in 0..<2 {
            guard let credential = read("refresh-credential") else { return nil }
            guard let result = try? await post(gateway?.appendingPathComponent("session/refresh"), ["refresh": credential]) else { return nil }
            let (code, status) = result
            if let status { return store(status).token }
            if code == 409 {
                try? await Task.sleep(nanoseconds: 1_000_000_000)
                if let token = storedToken() { return token }
                if attempt == 0 { continue }
            }
            if code == 401 { write("refresh-credential", nil) }
            return nil
        }
        return nil
    }

    /// A full session from the stored proofs. Throws `Failure.unavailable` (including when the gateway
    /// does not offer sessions yet) so callers can fall back to the legacy trial code.
    @discardableResult @MainActor static func refresh() async throws -> Status {
        guard let appTransaction = read("app-transaction") else { throw OnlinePhraseTranslation.Failure.unavailable }
        var body: [String: String] = ["platform": "ios", "appTransaction": appTransaction]
        if let transaction = read("plus-transaction") { body["transaction"] = transaction }
        let (code, status) = try await post(gateway?.appendingPathComponent("session"), body)
        if code == 401 { write("session-token", nil); throw OnlinePhraseTranslation.Failure.invalidCode }
        guard let status else { throw OnlinePhraseTranslation.Failure.unavailable }
        return store(status)
    }

    /// The gateway base. Callers append literal paths so guardrail G2b can list every endpoint this file contacts.
    private static var gateway: URL? { OnlinePhraseTranslation.endpoint?.deletingLastPathComponent() }

    private static func post(_ url: URL?, _ body: [String: String]) async throws -> (Int?, Status?) {
        guard let url else { throw OnlinePhraseTranslation.Failure.unavailable }
        var request = URLRequest(url: url,
                                 cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 15)
        request.httpMethod = "POST"
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.httpBody = try JSONEncoder().encode(body)
        let session = OnlinePhraseTranslation.privateSession()
        defer { session.invalidateAndCancel() }
        let (bytes, response) = try await session.bytes(for: request)
        let code = (response as? HTTPURLResponse)?.statusCode
        guard code == 200, let data = try await OnlinePhraseTranslation.boundedBody(bytes, limit: 4096),
              let status = try? JSONDecoder().decode(Status.self, from: data), validToken(status.token),
              ISO8601DateFormatter().date(from: status.expiresAt) != nil else { return (code, nil) }
        return (code, status)
    }

    @discardableResult private static func store(_ status: Status) -> Status {
        if let expiry = ISO8601DateFormatter().date(from: status.expiresAt) {
            write("session-token", String(Int(expiry.timeIntervalSince1970)) + " " + status.token)
        }
        if let refresh = status.refresh { write("refresh-credential", refresh) }
        let preferences = AMKPreferences()
        preferences.cloudTier = status.tier
        preferences.cloudAccountToken = status.accountToken
        preferences.cloudResetOn = status.resetOn
        if let remaining = status.remaining { preferences.cloudRemaining = remaining }
        preferences.cloudUsed = status.used ?? -1
        return status
    }

}

/// Owl and dictionary-note fallback use credentials assigned by the AMK gateway.
/// Machine translations of a single word (owner, 3 Dec 2026): a word the translator doesn't know comes back
/// unchanged, and that echo is not a translation. Mirrors MachineTranslation.java.
enum MachineTranslation {
    static func key(_ text: String) -> String {
        let letters = AMKCore.searchKey(text)
        return letters.isEmpty ? text.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() : letters
    }
    static func echo(original: String, input: String, result: String) -> Bool {
        let r = key(result)
        return r.isEmpty || r == key(original) || r == key(input)
    }
    static func usable(original: String, input: String, result: String?) -> String? {
        guard let result, !echo(original: original, input: input, result: result) else { return nil }
        return result.trimmingCharacters(in: .whitespacesAndNewlines)
    }
}

enum OnlinePhraseTranslation {
    static let maximumLength = 1000
    static var endpoint: URL? {
        guard let host = Bundle.main.object(forInfoDictionaryKey: "AMKPhraseTranslationHost") as? String else { return nil }
        return endpoint(forHost: host)
    }

    static func endpoint(forHost host: String) -> URL? {
        let cloudRun = #"\A(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+run\.app\z"#
        guard host.utf8.count <= 253, host.range(of: cloudRun, options: .regularExpression) != nil else { return nil }
        return URL(string: "https://" + host + "/translate")
    }

    static func usesCloud(source: String, target: String) -> Bool {
        source != target
            && AMKCore.availableLanguages.contains(source) && AMKCore.availableLanguages.contains(target)
    }

    static func validCode(_ code: String) -> Bool {
        code.range(of: #"\A[A-Za-z0-9_-]{43}\z"#, options: .regularExpression) != nil
    }

    /// Cloud translation can be attempted with a stored AMK Plus session proof or a legacy trial/tester code.
    static func hasCredential(_ code: String) -> Bool {
        validCode(code) || CloudSession.hasProof
    }

    enum Failure: Error { case unavailable, invalidCode, tooLong, rateLimited, monthlyLimit(Date) }
    /// kind "phrase" (Owl) counts towards the monthly phrase allowance; "note" (dictionary notes) only towards characters (D4).
    private struct Input: Encodable { let text: String, source: String, target: String, kind: String }
    private struct Output: Decodable { let translation: String }
    private struct QuotaResponse: Decodable { let resetOn: String }
    private struct TrialRequest: Encodable { let transaction: String }
    private struct TrialResponse: Decodable { let code: String }

    static func requestTrial(_ transaction: String) async throws -> String {
        guard let endpoint else { throw Failure.unavailable }
        let url = endpoint.deletingLastPathComponent().appendingPathComponent("trial")
        var request = URLRequest(url: url, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 15)
        request.httpMethod = "POST"
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.httpBody = try JSONEncoder().encode(TrialRequest(transaction: transaction))
        let session = privateSession()
        defer { session.invalidateAndCancel() }
        let (body, response) = try await session.bytes(for: request)
        let status = (response as? HTTPURLResponse)?.statusCode
        if status == 401 { throw Failure.invalidCode }
        guard status == 200, let data = try await boundedBody(body, limit: 256),
              let result = try? JSONDecoder().decode(TrialResponse.self, from: data),
              validCode(result.code) else { throw Failure.unavailable }
        return result.code
    }

    static func translate(_ text: String, source: String, target: String, code: String, kind: String = "phrase") async throws -> String {
        guard let endpoint, usesCloud(source: source, target: target) else { throw Failure.unavailable }
        guard text.unicodeScalars.count <= maximumLength else { throw Failure.tooLong }
        guard hasCredential(code) else { throw Failure.invalidCode }
        // Prefer the AMK Plus session; legacy codes keep working until the gateway's announced end date.
        let sessionToken = CloudSession.hasProof ? await CloudSession.token() : nil
        guard let credential = sessionToken ?? (validCode(code) ? code : nil) else { throw Failure.unavailable }
        var request = URLRequest(url: endpoint, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 15)
        request.httpMethod = "POST"
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.setValue("Bearer " + credential, forHTTPHeaderField: "Authorization")
        request.httpBody = try JSONEncoder().encode(Input(text: text, source: source, target: target, kind: kind))
        let session = privateSession()
        defer { session.invalidateAndCancel() }
        let (body, response) = try await session.bytes(for: request)
        let http = response as? HTTPURLResponse
        if let remaining = http?.value(forHTTPHeaderField: "X-AMK-Remaining").flatMap(Int.init) {
            AMKPreferences().cloudRemaining = remaining
        }
        if let used = http?.value(forHTTPHeaderField: "X-AMK-Used").flatMap(Int.init) {
            AMKPreferences().cloudUsed = used
        }
        if http?.statusCode == 401, sessionToken != nil {
            // An expired or revoked session: the next attempt fetches a fresh one. Never discard the legacy code here.
            CloudSession.clearToken()
            throw Failure.unavailable
        }
        switch http?.statusCode {
        case 200:
            guard let data = try await boundedBody(body, limit: 16_384),
                  let value = try? JSONDecoder().decode(Output.self, from: data),
                  !value.translation.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { throw Failure.unavailable }
            return value.translation
        case 401: throw Failure.invalidCode
        case 413: throw Failure.tooLong
        case 429:
            if let data = try await boundedBody(body, limit: 256),
               let quota = try? JSONDecoder().decode(QuotaResponse.self, from: data),
               let reset = ISO8601DateFormatter().date(from: quota.resetOn + "T00:00:00Z") {
                throw Failure.monthlyLimit(reset)
            }
            throw Failure.rateLimited
        default: throw Failure.unavailable
        }
    }

    static func privateSession() -> URLSession {
        let configuration = URLSessionConfiguration.ephemeral
        configuration.timeoutIntervalForResource = 16
        return URLSession(configuration: configuration, delegate: RejectRedirects(), delegateQueue: nil)
    }

    static func boundedBody<Body: AsyncSequence>(_ bytes: Body, limit: Int) async throws -> Data? where Body.Element == UInt8 {
        var data = Data()
        for try await byte in bytes {
            guard data.count < limit else { return nil }
            data.append(byte)
        }
        return data
    }

    private final class RejectRedirects: NSObject, URLSessionTaskDelegate {
        func urlSession(_ session: URLSession, task: URLSessionTask, willPerformHTTPRedirection response: HTTPURLResponse,
                        newRequest request: URLRequest, completionHandler: @escaping (URLRequest?) -> Void) {
            completionHandler(nil)
        }
    }
}

/// Keyboard requests use installed models without presenting system UI.
@MainActor enum KeyboardTranslation {
    private static let log = Logger(subsystem: "amk.keyboard", category: "translation")
    private static var running = false

    static func sourceLanguage(of phrase: String) -> String? {
        let recognizer = NLLanguageRecognizer()
        recognizer.processString(phrase)
        return recognizer.dominantLanguage?.rawValue
    }

    enum PhraseResult {
        case translated(String), needsDownload, unsupported, needsNewerIOS, busy, failed
    }

    static func requestPhrase(_ text: String, source: String, target: String) async -> PhraseResult {
        guard #available(iOS 26.0, *) else { return .needsNewerIOS }
        guard source != target else { return .unsupported }
        guard !Task.isCancelled else { return .failed }
        guard !running else { return .busy }
        running = true
        defer { running = false }
        let availability = LanguageAvailability()
        let direct = await installedTranslation(text, source: source, target: target, availability: availability)
        guard !Task.isCancelled else { return .failed }
        if case .translated = direct { return direct }
        guard source != "en", target != "en" else { return direct }

        let intoEnglish = await availability.status(from: AMKCore.translationModelLanguage(source), to: AMKCore.translationModelLanguage("en"))
        guard !Task.isCancelled else { return .failed }
        let fromEnglish = await availability.status(from: AMKCore.translationModelLanguage("en"), to: AMKCore.translationModelLanguage(target))
        if intoEnglish == .installed, fromEnglish == .installed,
           case let .translated(english) = await installedTranslation(text, source: source, target: "en", availability: availability),
           case let .translated(result) = await installedTranslation(english, source: "en", target: target, availability: availability) {
            return .translated(result)
        }
        if case .needsDownload = direct { return direct }
        if intoEnglish != .unsupported, fromEnglish != .unsupported,
           intoEnglish == .supported || fromEnglish == .supported { return .needsDownload }
        if case .unsupported = direct, intoEnglish == .installed, fromEnglish == .installed { return .failed }
        return direct
    }

    @available(iOS 26.0, *)
    private static func installedTranslation(_ text: String, source: String, target: String, availability: LanguageAvailability) async -> PhraseResult {
        let from = AMKCore.translationModelLanguage(source), to = AMKCore.translationModelLanguage(target)
        switch await availability.status(from: from, to: to) {
        case .supported: return .needsDownload
        case .unsupported: return .unsupported
        case .installed: break
        @unknown default: return .failed
        }
        guard !Task.isCancelled else { return .failed }
        let session = TranslationSession(installedSource: from, target: to)
        log.info("Starting Apple translation \(source, privacy: .public) to \(target, privacy: .public)")
        do {
            let response = try await session.translate(text)
            guard !Task.isCancelled,
                  !response.targetText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return .failed }
            return .translated(response.targetText)
        } catch {
            if !Task.isCancelled {
                let failure = error as NSError
                log.error("Apple translation failed: \(failure.domain, privacy: .public) (\(failure.code))")
            }
            return .failed
        }
    }

    static func request(_ text: String, source: String, target: String, completion: @escaping (String?) -> Void) {
        guard #available(iOS 26.0, *), source != target else { completion(nil); return }
        Task {
            let result = await requestPhrase(text, source: source, target: target)
            if case let .translated(value) = result { completion(value) }
            else { completion(nil) }
        }
    }
}
