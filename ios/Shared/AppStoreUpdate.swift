import Foundation

/// Owner, 12 Dec 2026: "how are the users going to know when there is an update available?" then "yes": an "Update AMK"
/// button on iOS, as on Android (AppUpdate.java). The app asks Apple's public lookup for AMK's App Store version (only the
/// bundle identifier and the storefront country are sent) and shows the button when that version is newer than its own.
/// TestFlight builds never show it: TestFlight announces its own builds. A tap opens AMK's App Store page.
enum AppStoreUpdate {
    static let label = "Update AMK"
    static let bundleID = "com.emili.amk"

    /// Apple's lookup for one app in one storefront.
    static func lookupURL(bundleID: String = bundleID, country: String) -> URL? {
        var parts = URLComponents(string: "https://itunes.apple.com/lookup")
        parts?.queryItems = [URLQueryItem(name: "bundleId", value: bundleID), URLQueryItem(name: "country", value: country.lowercased())]
        return parts?.url
    }

    /// The App Store version and page from a lookup answer, or nil when the app isn't in that storefront.
    static func storeVersion(_ data: Data) -> (version: String, page: URL)? {
        guard let object = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let first = (object["results"] as? [[String: Any]])?.first,
              let version = first["version"] as? String, let link = first["trackViewUrl"] as? String, let page = URL(string: link) else { return nil }
        return (version, page)
    }

    /// True when `store` is a later dotted version than `installed` ("1.0.10" > "1.0.4"; "1.0" == "1.0.0").
    static func newer(_ store: String, than installed: String) -> Bool {
        let a = store.split(separator: ".").map { Int($0) ?? 0 }, b = installed.split(separator: ".").map { Int($0) ?? 0 }
        for index in 0..<max(a.count, b.count) {
            let x = index < a.count ? a[index] : 0, y = index < b.count ? b[index] : 0
            if x != y { return x > y }
        }
        return false
    }

    /// A TestFlight or development install: the App Store receipt is a sandbox one, or there is none.
    static func testInstall(receipt: URL? = Bundle.main.appStoreReceiptURL) -> Bool {
        guard let receipt else { return true }
        return receipt.lastPathComponent == "sandboxReceipt" || !FileManager.default.fileExists(atPath: receipt.path)
    }

    /// Asks once; `found` gets the App Store page on the main queue only when an update is available. Failures stay silent.
    static func check(installed: String? = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String,
                      country: String = Locale.current.region?.identifier ?? "US",
                      testInstall: Bool = AppStoreUpdate.testInstall(),
                      session: URLSession = .shared, found: @escaping (URL) -> Void) {
        guard !testInstall, let installed, let url = lookupURL(country: country) else { return }
        var request = URLRequest(url: url, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 10)
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        session.dataTask(with: request) { data, _, _ in
            guard let data, let store = storeVersion(data), newer(store.version, than: installed) else { return }
            DispatchQueue.main.async { found(store.page) }
        }.resume()
    }
}
