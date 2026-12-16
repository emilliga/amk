import Foundation
import CryptoKit
import SQLite3
import CZlib

/// Pack I/O has no access to UITextDocumentProxy or editor context.
final class LanguagePacks {
    struct Pack: Decodable {
        let version: Int, schema: Int
        let url: URL
        let database_bytes: Int64, compressed_bytes: Int64
        let database_sha256: String, compressed_sha256: String
        /// P6 item 24: "frequency" when readings.rank is word frequency (P4's v6 zh packs).
        let reading_rank: String?
    }
    private struct Catalog: Decodable { let schema: Int; let packs: [String: Pack] }
    static let catalog: [String: Pack] = {
        guard let url = Bundle.main.url(forResource: "language-packs", withExtension: "json"),
              let data = try? Data(contentsOf: url), let value = try? JSONDecoder().decode(Catalog.self, from: data), [1, 2].contains(value.schema) else { return [:] }
        return value.packs
    }()
    private static let lock = NSRecursiveLock()
    // Controllers have separate worker queues. Bound transfer/unpacking memory
    // to one pack at a time within the app or extension process.
    private static let transferLock = NSLock()
    private static let validationLock = NSLock()
    private static let sqliteHeader = Data("SQLite format 3\u{0}".utf8)
    private struct FileValidation { let size: Int64; let modified: Date; let valid: Bool }
    private static var validations: [URL: FileValidation] = [:]
    static let tables = ["vocabulary","senses","terms","etymologies","capitalization","native_pos","inflections","sense_preferences","readings"]
    static func directory() throws -> URL {
        let base = try FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: AMKPreferences.appGroup) ?? FileManager.default.url(for: .applicationSupportDirectory, in: .userDomainMask, appropriateFor: nil, create: true)
        let dir = base.appendingPathComponent("language-packs", isDirectory: true)
        if !FileManager.default.fileExists(atPath: dir.path) { try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true) }
        var values = URLResourceValues(); values.isExcludedFromBackup = true
        var result = dir; if FileManager.default.isWritableFile(atPath: dir.path) { try result.setResourceValues(values) }; return result
    }
    static func file(_ code: String) throws -> URL {
        guard let pack = catalog[code], [1, 2].contains(pack.schema), pack.database_sha256.range(of: "^[0-9a-f]{64}$", options: .regularExpression) != nil else { throw CocoaError(.fileReadCorruptFile) }
        let name = code + "-" + pack.database_sha256.prefix(16) + ".sqlite"
        let legacy = try FileManager.default.url(for: .applicationSupportDirectory, in: .userDomainMask, appropriateFor: nil, create: true).appendingPathComponent("language-packs").appendingPathComponent(name)
        if validDatabase(legacy, expected: pack.database_bytes) { return legacy }
        return try directory().appendingPathComponent(name)
    }
    static func installed(_ code: String) -> Bool {
        guard let url = try? file(code), let expected = catalog[code]?.database_bytes else { return false }
        return validDatabase(url, expected: expected)
    }
    /// P6 item 7: older pack files for this language from an earlier catalog, in either pack folder.
    static func olderVersions(_ code: String) -> [URL] {
        guard let current = try? file(code).lastPathComponent else { return [] }
        let legacy = try? FileManager.default.url(for: .applicationSupportDirectory, in: .userDomainMask, appropriateFor: nil, create: false).appendingPathComponent("language-packs")
        return [try? directory(), legacy].compactMap { $0 }.flatMap { dir in
            ((try? FileManager.default.contentsOfDirectory(at: dir, includingPropertiesForKeys: nil)) ?? []).filter { isOlderVersion($0.lastPathComponent, code: code, current: current) }
        }
    }
    /// "es-0123456789abcdef.sqlite" that is not the current catalog's file.
    static func isOlderVersion(_ name: String, code: String, current: String) -> Bool {
        name != current && name.range(of: "^" + NSRegularExpression.escapedPattern(for: code) + "-[0-9a-f]{16}\\.sqlite$", options: .regularExpression) != nil
    }
    /// An earlier version is on the phone but the current catalog's pack is not.
    static func outdated(_ code: String) -> Bool { !installed(code) && !olderVersions(code).isEmpty }
    /// Mirrors PackDownload.requiredSpace: an update credits the older file it replaces.
    static func requiredSpace(expanded: Int64, compressed: Int64, existing: Int64, replaced: Int64) -> Int64 {
        let margin: Int64 = 32 * 1024 * 1024, minimum = expanded + compressed + margin
        return max(minimum, expanded * 2 + existing + compressed + margin - max(0, replaced))
    }
    static func size(_ code: String) -> String { String(format: "%.1f MB", Double(catalog[code]?.compressed_bytes ?? 0) / 1048576) }
    static var fingerprint: String {
        AMKPreferences().languages.filter(installed).compactMap { code in
            guard let url = try? file(code) else { return nil }
            let stamp = (try? url.resourceValues(forKeys: [.contentModificationDateKey]).contentModificationDate)?.timeIntervalSinceReferenceDate ?? 0
            return url.path + ":" + String(stamp)
        }.joined(separator: ";")
    }

    private static func validDatabase(_ url: URL, expected: Int64) -> Bool {
        guard let values = try? url.resourceValues(forKeys: [.fileSizeKey, .contentModificationDateKey]),
              let size = values.fileSize.map(Int64.init), size == expected, let modified = values.contentModificationDate else { return false }
        validationLock.lock(); defer { validationLock.unlock() }
        if let previous = validations[url], previous.size == size, previous.modified == modified { return previous.valid }
        guard let file = try? FileHandle(forReadingFrom: url) else { return false }
        defer { try? file.close() }
        let valid = (try? file.read(upToCount: sqliteHeader.count)) == sqliteHeader
        validations[url] = FileValidation(size: size, modified: modified, valid: valid)
        return valid
    }

    private static func publish(_ temporary: URL, to target: URL) throws {
        let manager = FileManager.default
        if manager.fileExists(atPath: target.path) {
            _ = try manager.replaceItemAt(target, withItemAt: temporary, backupItemName: nil, options: .usingNewMetadataOnly)
        } else {
            try manager.moveItem(at: temporary, to: target)
        }
    }
    /// Run on the extension worker while shared storage is available. The keyboard
    /// keeps its own copies so downloaded dictionaries survive disabling Full Access.
    static func cacheForOffline() throws {
        lock.lock(); defer { lock.unlock() }
        guard Bundle.main.bundleURL.pathExtension == "appex",
              let shared = FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: AMKPreferences.appGroup) else { return }
        let base = try FileManager.default.url(for: .applicationSupportDirectory, in: .userDomainMask, appropriateFor: nil, create: true)
        let local = base.appendingPathComponent("language-packs", isDirectory: true)
        try FileManager.default.createDirectory(at: local, withIntermediateDirectories: true)
        let selected = AMKPreferences().languages
        for code in AMKCore.availableLanguages {
            guard let pack = catalog[code] else { continue }
            let name = code + "-" + pack.database_sha256.prefix(16) + ".sqlite"
            let cached = local.appendingPathComponent(name)
            if !selected.contains(code) { try? FileManager.default.removeItem(at: cached); continue }
            if validDatabase(cached, expected: pack.database_bytes) { continue }
            let source = shared.appendingPathComponent("language-packs").appendingPathComponent(name)
            guard validDatabase(source, expected: pack.database_bytes) else { continue }
            let temp = local.appendingPathComponent(UUID().uuidString + ".tmp")
            defer { try? FileManager.default.removeItem(at: temp) }
            try FileManager.default.copyItem(at: source, to: temp)
            try publish(temp, to: cached)
        }
    }
    /// P6 item 13: a language is offered only when this build's pack catalog lists it.
    static func offered(_ code: String) -> Bool { catalog[code] != nil || AMKCore.keyboardOnly(code) }
    /// Sanskrit before the catalog lists its pack: the keyboard works, there is nothing to download yet.
    static func keyboardOnly(_ code: String) -> Bool { catalog[code] == nil && AMKCore.keyboardOnly(code) }
    static let keyboardOnlyStatus = "Keyboard ready · dictionary coming soon"
    static func frequencyRanks(_ code: String) -> Bool { catalog[code]?.reading_rank == "frequency" }
    static func shouldAutoDownload(_ code: String) -> Bool { !keyboardOnly(code) && !installed(code) && !UserDefaults.standard.bool(forKey: "removed-" + code) }
    static func remove(_ code: String) throws {
        lock.lock(); defer { lock.unlock() }
        UserDefaults.standard.set(true, forKey: "removed-" + code)
        let url = try file(code); if FileManager.default.fileExists(atPath: url.path) { try FileManager.default.removeItem(at: url) }
        let dir = try directory()
        for old in try FileManager.default.contentsOfDirectory(at: dir, includingPropertiesForKeys: nil) where old.lastPathComponent.hasPrefix("combined-") && old.pathExtension == "sqlite" { try? FileManager.default.removeItem(at: old) }
    }
    static func hash(_ url: URL) throws -> String {
        let input = try FileHandle(forReadingFrom: url); defer { try? input.close() }
        var hash = SHA256()
        while true {
            let hasData = try autoreleasepool { () throws -> Bool in
                guard let data = try input.read(upToCount: 32768), !data.isEmpty else { return false }
                hash.update(data: data); return true
            }
            if !hasData { break }
        }
        return hash.finalize().map { String(format: "%02x", $0) }.joined()
    }
    /// Call on the dictionary worker. Download completion is on URLSession's queue.
    static func download(_ code: String, wanted: @escaping () -> Bool = { true }, progress: @escaping (String) -> Void) throws {
        transferLock.lock(); defer { transferLock.unlock() }
        // Do not hold the shared file lock during a potentially long network transfer:
        // UI status checks and typing must remain responsive while packs download.
        guard wanted() else { throw URLError(.cancelled) }
        UserDefaults.standard.set(false, forKey: "removed-" + code)
        if installed(code) { progress("Ready offline"); return }
        guard let pack = catalog[code], pack.url.scheme == "https", pack.url.host == "github.com",
              pack.url.path.hasPrefix("/emilliga/amk-language-packs/releases/download/") else { throw CocoaError(.fileReadCorruptFile) }
        let dir = try directory(), target = try file(code)
        let free = (try? FileManager.default.attributesOfFileSystem(forPath: dir.path)[.systemFreeSize] as? NSNumber)?.int64Value ?? 0
        let existing = AMKCore.languages.filter(installed).reduce(Int64(0)) { $0 + (catalog[$1]?.database_bytes ?? 0) }
        let older = olderVersions(code)
        let replaced = older.reduce(Int64(0)) { $0 + Int64((try? $1.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0) }
        guard free > requiredSpace(expanded: pack.database_bytes, compressed: pack.compressed_bytes, existing: existing, replaced: replaced) else { throw CocoaError(.fileWriteOutOfSpace) }
        // P6 item 7: updating an earlier pack waits for Wi-Fi; a language the user just chose downloads on any network.
        let update = !older.isEmpty
        if update { progress("Updating dictionary…") }
        let transferID = code + "-" + UUID().uuidString
        let compressed = dir.appendingPathComponent(transferID + ".download"), temp = dir.appendingPathComponent(transferID + ".tmp")
        defer { try? FileManager.default.removeItem(at: compressed); try? FileManager.default.removeItem(at: temp) }
        let transfer = PackTransfer(destination: compressed, expected: pack.compressed_bytes, wanted: wanted, progress: progress, allowsExpensive: !update)
        try transfer.run(pack.url)
        guard try hash(compressed) == pack.compressed_sha256 else { throw CocoaError(.fileReadCorruptFile) }
        progress("Preparing offline dictionary")
        try unpack(compressed, to: temp, expected: pack.database_bytes)
        guard try hash(temp) == pack.database_sha256 else { throw CocoaError(.fileReadCorruptFile) }
        var check: OpaquePointer?
        guard sqlite3_open_v2(temp.path, &check, SQLITE_OPEN_READONLY, nil) == SQLITE_OK else {
            if let check { sqlite3_close(check) }; throw CocoaError(.fileReadCorruptFile)
        }
        sqlite3_close(check)
        lock.lock(); defer { lock.unlock() }
        guard wanted() else { throw URLError(.cancelled) }
        do { try publish(temp, to: target) }
        catch { if !validDatabase(target, expected: pack.database_bytes) { throw error } }
        // The new pack verified: delete the earlier version and the combined dictionary built from it.
        for old in older { try? FileManager.default.removeItem(at: old) }
        if update {
            for stale in try FileManager.default.contentsOfDirectory(at: dir, includingPropertiesForKeys: nil) where stale.lastPathComponent.hasPrefix("combined-") && stale.pathExtension == "sqlite" { try? FileManager.default.removeItem(at: stale) }
        }
        progress("Ready offline")
    }
    private static func unpack(_ source: URL, to target: URL, expected: Int64) throws {
        guard let input = gzopen(source.path, "rb") else { throw CocoaError(.fileReadCorruptFile) }
        defer { gzclose(input) }
        _ = FileManager.default.createFile(atPath: target.path, contents: nil)
        let output = try FileHandle(forWritingTo: target); defer { try? output.close() }
        var buffer = [UInt8](repeating: 0, count: 32768), count: Int64 = 0
        while true {
            let n = buffer.withUnsafeMutableBytes { gzread(input, $0.baseAddress, UInt32($0.count)) }
            guard n >= 0 else { throw CocoaError(.fileReadCorruptFile) }
            if n == 0 { break }; count += Int64(n)
            guard count <= expected else { throw CocoaError(.fileReadCorruptFile) }
            try autoreleasepool { try output.write(contentsOf: Data(buffer.prefix(Int(n)))) }
        }
        guard count == expected else { throw CocoaError(.fileReadCorruptFile) }
    }
    static func aggregate() throws -> URL? {
        lock.lock(); defer { lock.unlock() }
        let signature = fingerprint; guard !signature.isEmpty else { return nil }
        let identifier = SHA256.hash(data: Data(signature.utf8)).map { String(format: "%02x", $0) }.joined().prefix(16)
        // Keep combined indexes extension-local: opening them never needs shared writes.
        let base = try FileManager.default.url(for: .applicationSupportDirectory, in: .userDomainMask, appropriateFor: nil, create: true)
        let dir = base.appendingPathComponent("language-indexes", isDirectory: true)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let target = dir.appendingPathComponent("combined-" + identifier + ".sqlite")
        if FileManager.default.fileExists(atPath: target.path) { return target }
        let required = AMKPreferences().languages.filter(installed).reduce(Int64(32 * 1024 * 1024)) { $0 + (catalog[$1]?.database_bytes ?? 0) * 12 / 10 }
        let free = (try? FileManager.default.attributesOfFileSystem(forPath: dir.path)[.systemFreeSize] as? NSNumber)?.int64Value ?? 0
        guard free > required else { throw CocoaError(.fileWriteOutOfSpace) }
        let temp = target.appendingPathExtension("tmp"); try? FileManager.default.removeItem(at: temp)
        var handle: OpaquePointer?
        guard sqlite3_open(temp.path, &handle) == SQLITE_OK, let db = handle else {
            if let handle { sqlite3_close(handle) }; throw CocoaError(.fileWriteUnknown)
        }
        var complete = false
        defer { sqlite3_close(db); if !complete { try? FileManager.default.removeItem(at: temp) } }
        func execute(_ sql: String) throws {
            guard sqlite3_exec(db, sql, nil, nil, nil) == SQLITE_OK else { throw CocoaError(.fileWriteUnknown) }
        }
        guard let schemaURL = Bundle.main.url(forResource: "pack-schema", withExtension: "sql") else { throw CocoaError(.fileNoSuchFile) }
        try execute(String(contentsOf: schemaURL, encoding: .utf8))
        for code in AMKPreferences().languages where installed(code) {
            let path = try file(code).path.replacingOccurrences(of: "'", with: "''")
            try execute("ATTACH DATABASE '" + path + "' AS pack")
            try execute("BEGIN")
            for table in tables { try execute("INSERT OR IGNORE INTO " + table + " SELECT * FROM pack." + table) }
            try execute("COMMIT"); try execute("DETACH DATABASE pack")
        }
        try FileManager.default.moveItem(at: temp, to: target); complete = true
        for old in try FileManager.default.contentsOfDirectory(at: dir, includingPropertiesForKeys: nil) where old.lastPathComponent.hasPrefix("combined-") && old.pathExtension == "sqlite" && old != target { try? FileManager.default.removeItem(at: old) }
        return target
    }
}

private final class PackTransfer: NSObject, URLSessionDownloadDelegate {
    let destination: URL, expected: Int64, progress: (String) -> Void
    let wanted: () -> Bool
    private let done = DispatchSemaphore(value: 0)
    private var error: Error?
    private var lastPercent = -1
    let allowsExpensive: Bool
    init(destination: URL, expected: Int64, wanted: @escaping () -> Bool, progress: @escaping (String) -> Void, allowsExpensive: Bool = true) { self.destination = destination; self.expected = expected; self.wanted = wanted; self.progress = progress; self.allowsExpensive = allowsExpensive }
    func run(_ url: URL) throws {
        let config = URLSessionConfiguration.ephemeral; config.timeoutIntervalForRequest = 45; config.timeoutIntervalForResource = 900
        // Background updates stay off cellular and Low Data Mode networks.
        config.allowsExpensiveNetworkAccess = allowsExpensive; config.allowsConstrainedNetworkAccess = allowsExpensive
        let session = URLSession(configuration: config, delegate: self, delegateQueue: nil)
        defer { session.invalidateAndCancel() }
        progress("Downloading · 0%")
        session.downloadTask(with: url).resume(); done.wait()
        if let error { throw error }
    }
    func urlSession(_ session: URLSession, downloadTask: URLSessionDownloadTask, didWriteData bytesWritten: Int64, totalBytesWritten: Int64, totalBytesExpectedToWrite: Int64) {
        if totalBytesWritten > expected || !wanted() { downloadTask.cancel(); return }
        let percent = Int(totalBytesWritten * 100 / max(1, expected))
        guard percent != lastPercent else { return }; lastPercent = percent
        progress("Downloading · \(percent)%")
    }
    func urlSession(_ session: URLSession, downloadTask: URLSessionDownloadTask, didFinishDownloadingTo location: URL) {
        do {
            guard (downloadTask.response as? HTTPURLResponse)?.statusCode == 200,
                  (try location.resourceValues(forKeys: [.fileSizeKey]).fileSize).map(Int64.init) == expected else { throw CocoaError(.fileReadCorruptFile) }
            try? FileManager.default.removeItem(at: destination)
            try FileManager.default.moveItem(at: location, to: destination)
        } catch { self.error = error }
    }
    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) { if let error { self.error = error }; done.signal() }
}
