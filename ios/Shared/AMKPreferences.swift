import Foundation

struct FavoriteWord: Codable {
    var word: String
    var language: String
    var origin: String
    var meanings: [String]
    var id: String { language + ":" + word.lowercased() }
}

struct PersonalWord: Codable {
    var word: String
    var english: String
    /// Learned automatically after three uses (P6 item 6); nil for words the user added.
    var learned: Bool? = nil
}
struct PersonalLanguage: Codable {
    var id: String
    var name: String
    var enabled: Bool
    var words: [PersonalWord]
}
final class AMKPreferences {
    static let appGroup = "group.com.emili.amk"
    private let local: UserDefaults
    private let shared: UserDefaults?
    private let sharedFile: URL?
    init(local: UserDefaults = .standard, shared: UserDefaults? = UserDefaults(suiteName: AMKPreferences.appGroup), sharedDirectory: URL? = FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: AMKPreferences.appGroup)) {
        self.local = local; self.shared = shared
        sharedFile = shared == nil ? nil : sharedDirectory?.appendingPathComponent("keyboard-preferences.plist")
        reload()
        if value("theme") == nil {
            let legacyKeys = ["languages", "keyboard-layout", "vibration", "custom-colors", "named-palettes",
                              "saved-palettes", "favorite-words", "personal", "online-phrase-code", "recent-emoji"]
            let existingSettings = legacyKeys.contains { value($0) != nil }
            theme = existingSettings ? Self.sandPalette.id : Self.forestPalette.id
        }
    }
    /// Refresh across processes on keyboard appearance, including a suspended extension.
    /// The atomic App Group snapshot avoids relying on another process's defaults cache.
    func reload() {
        shared?.synchronize()
        // "Delete my data" in the app: the keyboard drops its own copy of every setting on its next reload.
        if let shared, shared.double(forKey: "data-deleted") > local.double(forKey: "data-deleted-seen") {
            let stamp = shared.double(forKey: "data-deleted")
            Self.clear(local); local.set(stamp, forKey: "data-deleted-seen")
        }
        guard let file = sharedFile, let data = try? Data(contentsOf: file),
              let snapshot = try? PropertyListSerialization.propertyList(from: data, format: nil) as? [String: Any] else { return }
        for key in snapshot.keys where !key.hasSuffix("-changed") {
            let stamp = snapshot[key + "-changed"] as? Double ?? 0
            if stamp >= local.double(forKey: key + "-changed") {
                local.set(snapshot[key], forKey: key); local.set(stamp, forKey: key + "-changed")
            }
        }
    }
    /// Owner request (28 Nov 2026): deletes every setting and word list AMK keeps (own and learned words, favorites,
    /// recents, appearance, cached dictionary text), here and in the App Group, and tells the keyboard to drop its
    /// copy. Downloaded language packs stay. The app also removes the cloud session from the Keychain.
    func deleteAllData() {
        let stamp = Date().timeIntervalSince1970
        Self.clear(local); local.set(stamp, forKey: "data-deleted-seen")
        if let shared { Self.clear(shared); shared.set(stamp, forKey: "data-deleted"); shared.synchronize() }
        if let sharedFile { try? FileManager.default.removeItem(at: sharedFile) }
    }
    private static func clear(_ defaults: UserDefaults) {
        for key in defaults.dictionaryRepresentation().keys { defaults.removeObject(forKey: key) }
    }
    // A per-key timestamp preserves extension-only edits when Full Access is off.
    private func value(_ key: String) -> Any? {
        if let shared, let value = shared.object(forKey: key), shared.double(forKey: key + "-changed") >= local.double(forKey: key + "-changed") {
            // Retain the last synchronized choices if Full Access is later disabled.
            local.set(value, forKey: key); local.set(shared.double(forKey: key + "-changed"), forKey: key + "-changed")
            return value
        }
        return local.object(forKey: key)
    }
    private func save(_ value: Any, _ key: String) {
        let stamp = Date().timeIntervalSince1970
        local.set(value, forKey: key); local.set(stamp, forKey: key + "-changed")
        if let file = sharedFile {
            shared?.set(value, forKey: key); shared?.set(stamp, forKey: key + "-changed")
            shared?.synchronize()
            var snapshot: [String: Any] = [:]
            if let data = try? Data(contentsOf: file), let saved = try? PropertyListSerialization.propertyList(from: data, format: nil) as? [String: Any] { snapshot = saved }
            snapshot[key] = value; snapshot[key + "-changed"] = stamp
            if let data = try? PropertyListSerialization.data(fromPropertyList: snapshot, format: .binary, options: 0) { try? data.write(to: file, options: .atomic) }
        }
    }
    var onlinePhraseCode: String {
        get {
            let trial = onlinePhraseTrialCode
            return trial.isEmpty ? (value("online-phrase-code") as? String ?? "") : trial
        }
        set { save(newValue, "online-phrase-code") }
    }
    var onlinePhraseTrialCode: String {
        get { value("online-phrase-trial-code") as? String ?? "" }
        set { save(newValue, "online-phrase-trial-code") }
    }
    var allowsOnlineTranslation: Bool {
        get { value("allows-online-translation") as? Bool ?? false }
        set { save(newValue, "allows-online-translation") }
    }
    /// AMK Plus display state from the gateway (not secret; the access token lives in the Keychain).
    var cloudTier: String {
        get { value("cloud-tier") as? String ?? "free" }
        set { save(newValue, "cloud-tier") }
    }
    /// Cloud phrases left this month; -1 until the gateway has reported it.
    var cloudRemaining: Int {
        get { value("cloud-remaining") as? Int ?? -1 }
        set { save(newValue, "cloud-remaining") }
    }
    /// Cloud phrases used this month (any tier); -1 until the gateway reports it.
    var cloudUsed: Int {
        get { value("cloud-used") as? Int ?? -1 }
        set { save(newValue, "cloud-used") }
    }
    var cloudResetOn: String {
        get { value("cloud-reset-on") as? String ?? "" }
        set { save(newValue, "cloud-reset-on") }
    }
    var cloudAccountToken: String {
        get { value("cloud-account-token") as? String ?? "" }
        set { save(newValue, "cloud-account-token") }
    }
    /// The day the keyboard last showed the "few cloud translations left" note.
    var cloudLowNoticeDay: String {
        get { value("cloud-low-notice-day") as? String ?? "" }
        set { save(newValue, "cloud-low-notice-day") }
    }
    /// Egress decision D1: Kaikki.org word notes are a separate explicit opt-in, off by default.
    /// The retired "Online word notes" switch: notes are on for everyone (owner, 25 Nov 2026), so an old "off" is dropped.
    func dropRetiredOnlineNotesSetting() {
        let key = "allows-online-word-notes"
        for defaults in [local, shared].compactMap({ $0 }) where defaults.object(forKey: key) != nil {
            defaults.removeObject(forKey: key); defaults.removeObject(forKey: key + "-changed")
        }
    }
    func invalidateTrialCode(_ code: String) {
        reload()
        if onlinePhraseTrialCode == code { onlinePhraseTrialCode = "" }
    }

    var favorites: [FavoriteWord] {
        get {
            guard let data = value("favorite-words") as? Data,
                  let words = try? JSONDecoder().decode([FavoriteWord].self, from: data) else { return [] }
            return words
        }
        set { if let data = try? JSONEncoder().encode(newValue) { save(data, "favorite-words") } }
    }
    func isFavorite(_ word: String, language: String) -> Bool {
        favorites.contains { $0.id == FavoriteWord(word: word, language: language, origin: "", meanings: []).id }
    }
    func toggleFavorite(_ entry: FavoriteWord) {
        reload()
        var words = favorites
        if words.contains(where: { $0.id == entry.id }) { words.removeAll { $0.id == entry.id } }
        else { words.insert(entry, at: 0) }
        favorites = words
    }
    // Recent emoji stay on device and work without Full Access.
    var recentEmoji: [String] {
        local.stringArray(forKey: "recent-emoji") ?? []
    }
    func recordEmoji(_ emoji: String) {
        guard EmojiCatalog.groups.joined().contains(where: { $0.value == emoji }) else { return }
        local.set(Array(([emoji] + recentEmoji.filter { $0 != emoji }).prefix(30)), forKey: "recent-emoji")
    }
    var languages: [String] {
        get {
            if let saved = value("languages") as? [String] {
                let active = AMKCore.availableLanguages.filter { saved.contains($0) }; if !active.isEmpty { return active }
            }
            let code = AMKCore.defaultLanguage(Locale.preferredLanguages.first ?? "en")
            return [AMKCore.availableLanguages.contains(code) ? code : "en"]
        }
        set { let active = AMKCore.availableLanguages.filter { newValue.contains($0) }; if !active.isEmpty { save(active, "languages") } }
    }
    /// Offered in Customize keyboard (owner, 16 Dec 2026): the Nordic layouts come with their languages instead. Mirrors KeyboardLayout.NAMES.
    static let keyboardLayouts = ["QWERTY", "QWERTZ", "AZERTY"]
    static let nordicLayouts: [(code: String, layout: String)] = [("sv", "Swedish"), ("nb", "Norwegian"), ("da", "Danish"), ("is", "Icelandic")]
    /// The layout the keyboard draws: a Nordic language that is on brings its own; otherwise the chosen one. Mirrors KeyboardLayout.effective.
    static func effectiveLayout(_ chosen: String, languages: [String]) -> String {
        nordicLayouts.first { languages.contains($0.code) }?.layout ?? (keyboardLayouts.contains(chosen) ? chosen : "QWERTY")
    }
    var letterLayout: String { Self.effectiveLayout(keyboardLayout, languages: languages) }
    var keyboardLayout: String {
        get { let saved = value("keyboard-layout") as? String ?? "QWERTY"; return Self.keyboardLayouts.contains(saved) ? saved : "QWERTY" }
        set { if Self.keyboardLayouts.contains(newValue) { save(newValue, "keyboard-layout") } }
    }
    /// P6 item 13: Russian ЙЦУКЕН. ё is on long-press е, ъ on long-press ь.
    static let cyrillicRows = ["йцукенгшщзх", "фывапролджэ", "ячсмитьбю"].map { Array($0).map(String.init) }
    /// Ukrainian (owner, 15 Dec 2026): ЙЦУКЕН with і ї є, ґ on long press of г, and the apostrophe key. Mirrors KeyboardLayout.UKRAINIAN.
    static let ukrainianRows = ["йцукенгшщзхї", "фівапролджє", "ячсмитьбю'"].map { Array($0).map(String.init) }
    /// Greek: the standard layout, final ς on the top row and added automatically at a word's end.
    /// Urdu (owner, 15 Dec 2026): phonetic rows with ں and ھ on their own keys. Mirrors KeyboardLayout.URDU.
    static let urduRows = ["قوعرتےءیہپ", "اسدفگحجکل", "زشچطبنمںھ"].map { Array($0).map(String.init) }
    static let arabicRows = ["ضصثقفغعهخحج", "شسيبلاتنمكط", "ذءؤرىةوزظد"].map { Array($0).map(String.init) }
    static let greekRows = ["ςερτυθιοπ", "ασδφγηξκλ", "ζχψωβνμ"].map { Array($0).map(String.init) }
    static func letterRows(_ layout: String) -> [[String]] {
        // Owner, 13 Dec 2026: the Nordic phone layouts keep their letters on the keys (KeyboardLayout.rows).
        let nordic = ["Swedish": ["qwertyuiopå", "asdfghjklöä", "zxcvbnm"], "Norwegian": ["qwertyuiopå", "asdfghjkløæ", "zxcvbnm"],
                      "Danish": ["qwertyuiopå", "asdfghjklæø", "zxcvbnm"], "Icelandic": ["qwertyuiopð", "asdfghjklæö", "zxcvbnmþ"]]
        let rows = nordic[layout] ?? (layout == "AZERTY" ? ["azertyuiop", "qsdfghjklm", "wxcvbn"] : layout == "QWERTZ" ? ["qwertzuiop", "asdfghjkl", "yxcvbnm"] : ["qwertyuiop", "asdfghjkl", "zxcvbnm"])
        return rows.map { Array($0).map(String.init) }
    }
    var theme: String {
        get {
            let saved = value("theme") as? String
            return saved == "paper-white" ? Self.sandPalette.id : saved ?? Self.forestPalette.id
        }
        set { save(newValue, "theme") }
    }
    // Keep Sand’s historical identifier so existing selections still work.
    // Renamed Camel (owner, 28 Nov 2026); the id stays "white" so existing selections still work.
    /// "Sand1" or "Sand 1" becomes "Sand" unless another palette already has that name (mirrors ColorPaletteLibrary.sandName).
    static func sandName(_ name: String, others: [String]) -> String {
        let trimmed = name.trimmingCharacters(in: .whitespaces)
        guard trimmed.range(of: #"\A(?i:sand)\s*1\z"#, options: .regularExpression) != nil else { return name }
        return others.contains { $0.trimmingCharacters(in: .whitespaces).caseInsensitiveCompare("Sand") == .orderedSame } ? name : "Sand"
    }
    private static let sandPalette = NamedPalette(id: "white", name: "Camel", colors: ["C4BFAB", "182834", "FFFFFF"])
    private static let porcelainPalette = NamedPalette(id: "porcelain", name: "Porcelain", colors: ["FFFFFF", "19283A", "E8EFF7"])
    private static let dunePalette = NamedPalette(id: "dune", name: "Dune", colors: ["89826F", "FFFFEF", "C3AF94"])
    private static let forestPalette = NamedPalette(id: "forest", name: "Forest", colors: ["414236", "C1A16E", "F1F7E8"])
    private static let pinePalette = NamedPalette(id: "pine", name: "Pine", colors: ["788264", "482800", "F4FAEC"])
    private static let launchPalettes = [
        NamedPalette(id: "neonblu", name: "Neonblu", colors: ["000000", "00EAE4", "2A2A46"]),
        pinePalette
    ]
    /// P6 item 11. The same colours as PaletteContrast.java; AMKCoreTests checks WCAG AA contrast.
    static let marsPalette = NamedPalette(id: "mars", name: "Mars", colors: ["A9502A", "FFE9C7", "2A0E07"])
    /// Monaco (owner, 28 Nov 2026): two dark blues for background and keys, light gold letters.
    static let monacoPalette = NamedPalette(id: "monaco", name: "Monaco", colors: ["0B1A33", "F2D58C", "1F3B6B"])
    private static let monacoV1Colors = ["CE1126", "FFFFFF", "071A33"]
    /// Petra: the rose-red sandstone of the Jordanian city, deep rock keys, sand-cream letters.
    static let petraPalette = NamedPalette(id: "petra", name: "Petra", colors: ["9A4637", "FFF0E3", "4F1C14"])
    private static let marsMonacoPalettes = [marsPalette, monacoPalette]
    private static let additionalPalettes = [
        NamedPalette(id: "giza", name: "Giza", colors: ["FBF2C0", "B7A34D", "2B423A"]),
        NamedPalette(id: "vulkan", name: "Vulkan", colors: ["3E3E3C", "FF5700", "39211D"]),
        dunePalette
    ]
    static let starterPalettes = [
        sandPalette,
        porcelainPalette,
        NamedPalette(id: "black", name: "Black", colors: ["000000", "FFFFFF", "303030"]),
        NamedPalette(id: "grey", name: "Grey", colors: ["3C4044", "FFFFFF", "666C71"]),
        NamedPalette(id: "mint", name: "Mint", colors: ["213D41", "97E2DD", "202133"])
    ] + launchPalettes + additionalPalettes + [forestPalette] + marsMonacoPalettes + [petraPalette]
    var themeColors: [String] { activePalette().colors }
    func activePalette(on date: Date = Date(), timeZone: TimeZone = .current) -> NamedPalette {
        let selected = theme
        let palettes = namedPalettes
        if dailyTheme {
            func day(_ date: Date) -> Int {
                Int(floor((date.timeIntervalSince1970 + Double(timeZone.secondsFromGMT(for: date))) / 86_400))
            }
            let selectedAt = local.double(forKey: "theme-changed")
            let enabledAt = local.double(forKey: "daily-theme-changed")
            let today = day(date)
            // An explicit selection wins for the rest of the current local day.
            if selectedAt <= enabledAt || day(Date(timeIntervalSince1970: selectedAt)) != today {
                let rotation = Self.starterPalettes.compactMap { starter in palettes.first { $0.id == starter.id } }
                if !rotation.isEmpty {
                    let next = ((today % rotation.count) + rotation.count) % rotation.count
                    return rotation[next]
                }
            }
        }
        if selected == "custom" { return NamedPalette(id: selected, name: "", colors: customColors) }
        if let palette = palettes.first(where: { $0.id == selected }) { return palette }
        if selected == Self.forestPalette.id { return Self.forestPalette }
        return selected == Self.dunePalette.id ? Self.dunePalette : Self.sandPalette
    }
    var customColors: [String] {
        get {
            if let colors = value("custom-colors") as? [String], colors.count == 3, colors.allSatisfy({ $0.range(of: "^[0-9A-Fa-f]{6}$", options: .regularExpression) != nil }) { return colors }
            return ["000000", "FFFFFF", "303030"]
        }
        set { if newValue.count == 3 && newValue.allSatisfy({ $0.range(of: "^[0-9A-Fa-f]{6}$", options: .regularExpression) != nil }) { save(newValue, "custom-colors") } }
    }
    struct MissingReport: Codable {
        let word: String
        let source: String
        let target: String
        let created: Date
    }
    var missingReports: [MissingReport] {
        get { guard let data = value("missing-word-reports") as? Data else { return [] }; return (try? JSONDecoder().decode([MissingReport].self, from: data)) ?? [] }
        set { if let data = try? JSONEncoder().encode(Array(newValue.suffix(500))) { save(data, "missing-word-reports") } }
    }
    var vibration: Bool { get { value("vibration") as? Bool ?? true } set { save(newValue, "vibration") } }
    var dailyTheme: Bool { get { value("daily-theme") as? Bool ?? false } set { save(newValue, "daily-theme") } }
    struct NamedPalette: Codable { let id: String; var name: String; var colors: [String] }
    var namedPalettes: [NamedPalette] {
        get {
            if let data = value("named-palettes") as? Data, let values = try? JSONDecoder().decode([NamedPalette].self, from: data) {
                var palettes = values.filter { $0.id != "paper-white" && $0.colors.count == 3 && $0.colors.allSatisfy { $0.range(of: "^[0-9A-Fa-f]{6}$", options: .regularExpression) != nil } }
                if value("android-starter-palettes") == nil {
                    for starter in Self.starterPalettes {
                        if let index = palettes.firstIndex(where: { $0.id == starter.id }) {
                            if starter.id == "grey", palettes[index].colors == ["3D3D3D", "FFFFFF", "6B6B6B"] {
                                palettes[index].colors = starter.colors
                            }
                        } else if !palettes.contains(where: { $0.name.caseInsensitiveCompare(starter.name) == .orderedSame }) {
                            palettes.append(starter)
                        }
                    }
                }
                if let index = palettes.firstIndex(where: { $0.id == Self.sandPalette.id && ($0.name == "White" || $0.name == "Sand") }),
                   !palettes.contains(where: { $0.id != Self.sandPalette.id && $0.name.caseInsensitiveCompare(Self.sandPalette.name) == .orderedSame }) {
                    palettes[index].name = Self.sandPalette.name
                }
                // Owner, 1 Dec 2026: "Change the name of Sand1 to Sand" (a saved palette; no AMK code makes that name).
                for index in palettes.indices {
                    let others = palettes.indices.filter { $0 != index }.map { palettes[$0].name }
                    palettes[index].name = Self.sandName(palettes[index].name, others: others)
                }
                if value("porcelain-palette") == nil, !palettes.contains(where: { $0.id == "porcelain" }) { palettes.append(Self.porcelainPalette) }
                if value("launch-palette-presets") == nil {
                    for starter in Self.launchPalettes where !palettes.contains(where: {
                        $0.id == starter.id || $0.name.caseInsensitiveCompare(starter.name) == .orderedSame
                    }) {
                        palettes.append(starter)
                    }
                }
                if value("expanded-palette-presets") == nil {
                    if let pine = palettes.firstIndex(where: { $0.id == Self.pinePalette.id }),
                       palettes[pine].colors == ["718A6D", "402508", "FFFFFF"] {
                        palettes[pine].colors = Self.pinePalette.colors
                    }
                    for starter in Self.additionalPalettes where !palettes.contains(where: {
                        $0.id == starter.id || $0.name.caseInsensitiveCompare(starter.name) == .orderedSame
                    }) {
                        palettes.append(starter)
                    }
                }
                if value("forest-palette-preset") == nil, !palettes.contains(where: {
                    $0.id == Self.forestPalette.id || $0.name.caseInsensitiveCompare(Self.forestPalette.name) == .orderedSame
                }) {
                    palettes.append(Self.forestPalette)
                }
                if value("mars-monaco-palette-preset") == nil {
                    for starter in Self.marsMonacoPalettes where !palettes.contains(where: {
                        $0.id == starter.id || $0.name.caseInsensitiveCompare(starter.name) == .orderedSame
                    }) {
                        palettes.append(starter)
                    }
                }
                if value("rc41-palette-presets") == nil {
                    if let index = palettes.firstIndex(where: { $0.id == Self.monacoPalette.id && $0.colors == Self.monacoV1Colors }) {
                        palettes[index].colors = Self.monacoPalette.colors
                    }
                    if !palettes.contains(where: { $0.id == Self.petraPalette.id || $0.name.caseInsensitiveCompare(Self.petraPalette.name) == .orderedSame }) {
                        palettes.append(Self.petraPalette)
                    }
                }
                return palettes
            }
            let legacy = savedPalettes.enumerated().map { NamedPalette(id: "legacy-" + String($0.offset), name: "Palette " + String($0.offset + 1), colors: $0.element) }
            return legacy + Self.starterPalettes
        }
        set {
            guard let data = try? JSONEncoder().encode(newValue) else { return }
            save(data, "named-palettes")
            save(true, "android-starter-palettes")
            save(true, "porcelain-palette")
            save(true, "launch-palette-presets")
            save(true, "expanded-palette-presets")
            save(true, "forest-palette-preset")
            save(true, "mars-monaco-palette-preset")
            save(true, "rc41-palette-presets")
        }
    }
    var savedPalettes: [[String]] {
        get { (value("saved-palettes") as? [[String]] ?? []).filter { $0.count == 3 && $0.allSatisfy { $0.range(of: "^[0-9A-Fa-f]{6}$", options: .regularExpression) != nil } } }
        set { save(Array(newValue.prefix(12)), "saved-palettes") }
    }
    // Core keyboard behavior, including upgrades with old disabled preferences.
    var translations: Bool { true }
    var autoCapitals: Bool { true }
    var etymologies: Bool { true }
    var personalWords: [PersonalWord] {
        var seen = Set<String>()
        return personal.flatMap(\.words).filter { seen.insert(AMKCore.fold($0.word)).inserted }
    }
    func savePersonalWord(word: String, english: String) {
        reload()
        guard (1...80).contains(word.count), english.count <= 80 else { return }
        var values = personalWords.filter { AMKCore.fold($0.word) != AMKCore.fold(word) }
        values.append(PersonalWord(word: word, english: english))
        writePersonalWords(values)
    }
    func removePersonalWord(_ word: String) {
        reload()
        writePersonalWords(personalWords.filter { AMKCore.fold($0.word) != AMKCore.fold(word) })
        // Removing a word restarts its count: it is only learned again after three new uses.
        let learner = WordLearner.parse(wordCounts)
        learner.forget(word)
        if learner.dirty { wordCounts = learner.serialize() }
    }
    /// P6 item 6: learn new words automatically after three uses. On by default.
    var learnWords: Bool {
        // Owner, 15 Dec 2026: "disable the automatic word save after the user types a word 3 times". Off unless turned on.
        get { value("learn-words") as? Bool ?? false }
        set { save(newValue, "learn-words"); if !newValue { wordCounts = "" } }
    }
    /// Pending counts for words not learned yet (WordLearner.serialize); on this device only.
    var wordCounts: String {
        get { value("word-counts") as? String ?? "" }
        set { save(newValue, "word-counts") }
    }
    /// Adds a learned word unless it is already a personal word.
    func addLearnedWord(_ word: String) {
        reload()
        guard (1...80).contains(word.count), !contains(word), personalWords.count < 10_000 else { return }
        writePersonalWords(personalWords + [PersonalWord(word: word, english: "", learned: true)])
    }
    private func writePersonalWords(_ words: [PersonalWord]) {
        personal = [PersonalLanguage(id: "personal:dictionary", name: "Personal dictionary", enabled: true, words: words)]
    }
    var personal: [PersonalLanguage] {
        get {
            guard let data = value("personal") as? Data, let values = try? JSONDecoder().decode([PersonalLanguage].self, from: data) else { return [] }
            return values
        }
        set { if let data = try? JSONEncoder().encode(newValue) { save(data, "personal") } }
    }
    func sourceName(_ id: String) -> String {
        personal.first { $0.id == id }?.name ?? id.uppercased()
    }
    func customMeaning(_ word: String) -> (String, String)? {
        for language in personal {
            if let entry = language.words.first(where: { AMKCore.fold($0.word) == AMKCore.fold(word) }) { return (language.id, entry.english) }
        }
        return nil
    }
    func contains(_ word: String) -> Bool {
        personal.contains { language in language.words.contains { AMKCore.fold($0.word) == AMKCore.fold(word) } }
    }
    func candidates(_ prefix: String) -> [AMKCore.Candidate] {
        guard !prefix.isEmpty else { return [] }
        return personal.flatMap { language in
            language.words.filter { AMKCore.fold($0.word).hasPrefix(AMKCore.fold(prefix)) }.map {
                AMKCore.Candidate(word: AMKCore.caseLike($0.word, prefix), language: language.id, score: 2_000_000_000 - $0.word.count, personal: true)
            }
        }
    }
}

/// Owner, 8 Dec 2026: "Add the Rate AMK to our future updates notes." AMK asks for an App Store rating through
/// Apple's own prompt, only in the app (never in the keyboard), and only after real use: five days after first
/// use, and 20 word picks or Owl translations (or the app opened on five occasions, for keyboards without Full
/// Access, which can't record picks). At most three times, 120 days apart; Apple may still show it less often.
/// Mirrors RatePrompt.java.
enum RatePrompt {
    static let days = 5.0, successes = 20, opens = 5, maximum = 3, spacing = 120.0
    static let day = 86_400.0
    struct State: Equatable {
        var firstUse: Double?
        var successes = 0
        var opens = 0
        var asked = 0
        var lastAsked: Double?
    }
    static func used(_ state: State, now: Double, success: Bool) -> State {
        var next = state
        if next.firstUse == nil { next.firstUse = now }
        if success { next.successes += 1 } else { next.opens += 1 }
        return next
    }
    static func due(_ state: State, now: Double) -> Bool {
        guard let first = state.firstUse, now - first >= days * day, state.asked < maximum else { return false }
        if let last = state.lastAsked, now - last < spacing * day { return false }
        return state.successes >= successes || state.opens >= opens
    }
    static func asked(_ state: State, now: Double) -> State {
        var next = state; next.asked += 1; next.lastAsked = now; return next
    }
    private static let key = "amk-rate-prompt"
    static func load(_ defaults: UserDefaults?) -> State {
        let values = defaults?.dictionary(forKey: key) ?? [:]
        return State(firstUse: values["first"] as? Double, successes: values["successes"] as? Int ?? 0,
                     opens: values["opens"] as? Int ?? 0, asked: values["asked"] as? Int ?? 0, lastAsked: values["last"] as? Double)
    }
    static func save(_ state: State, _ defaults: UserDefaults?) {
        var values: [String: Any] = ["successes": state.successes, "opens": state.opens, "asked": state.asked]
        if let first = state.firstUse { values["first"] = first }
        if let last = state.lastAsked { values["last"] = last }
        defaults?.set(values, forKey: key)
    }
    /// The keyboard calls this after a word pick or an Owl translation; the app after it opens.
    static func record(success: Bool, in defaults: UserDefaults? = UserDefaults(suiteName: AMKPreferences.appGroup), now: Double = Date().timeIntervalSince1970) {
        save(used(load(defaults), now: now, success: success), defaults)
    }
}
