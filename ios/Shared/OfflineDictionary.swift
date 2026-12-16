import Foundation
import SQLite3

final class OfflineDictionary {
    struct Meaning {
        let id: String
        let source: String
        var english: String
        var words: [String: [String]]
        var languages: [String] = []
        /// Target languages whose words came from the English-sense pivot
        /// rather than a direct per-pair edge. Empty for v1 packs.
        var viaEnglish: Set<String> = []
        /// True when at least one target came from `direct_translations`.
        var direct = false
        /// P6 item 9: a direct meaning's sense labels by the language they are written in.
        var labels: [String: String] = [:]
    }
    /// Optional compact `direct` map of the bundled dictionary (bundle schema 2):
    /// {"<src_lang>": {"<src_folded>": "de=Affe;en=monkey;fr=singe"}}, the
    /// first-ranked target per language. Absent map → behave as before.
    /// It comes from the one shared decode in DeviceText, never a second pass over the file.
    private static var bundledDirect: [String: [String: String]] { DeviceText.dictionaryBundle.direct ?? [:] }
    /// Split on `;`, then on the first `=`; malformed parts are skipped.
    static func parseCompactDirect(_ value: String) -> [(language: String, word: String)] {
        value.split(separator: ";").compactMap { part in
            guard let split = part.firstIndex(of: "=") else { return nil }
            let language = part[..<split].trimmingCharacters(in: .whitespaces), word = part[part.index(after: split)...].trimmingCharacters(in: .whitespaces)
            return language.isEmpty || word.isEmpty ? nil : (language, word)
        }
    }
    /// Packs that contain `direct_translations` (schema v2).
    private var directPacks = Set<String>()
    private static var excludedSenses: Set<String> { DeviceText.dictionaryBundle.excludedSenses ?? [] }
    private var conversation: ConversationLexicon { ConversationLexicon.load() }
    private var databases: [String: OpaquePointer] = [:]
    private var languageOrder: [String] = []
    private let packFiles: [String: URL]?
    init(packFiles: [String: URL]? = nil) { self.packFiles = packFiles }
    private let transient = unsafeBitCast(-1, to: sqlite3_destructor_type.self)
    var available: Bool { !databases.isEmpty }
    /// Owner, 10 Dec 2026: fast typing left the strip two or three words behind. A keystroke cancels the lookup
    /// before it; the long stages poll this so the stale one stops at once and the new one starts.
    var stop: () -> Bool = { false }
    /// Repeated keystrokes ask about the same candidates and preceding words: their case and rank are remembered
    /// (bounded; dropped by open() and releaseMemory()).
    private var caseCache: [String: String] = [:]
    private var rankCache: [String: Int?] = [:]
    static let cacheLimit = 4096
    deinit { for database in databases.values { sqlite3_close(database) } }
    /// The keyboard calls this on the same serial worker used for queries.
    func releaseMemory() {
        for database in databases.values { sqlite3_db_release_memory(database) }
        commonWordLists = [:]; caseCache = [:]; rankCache = [:]
    }
    private var signature = "unopened"
    func open() throws {
        let current = packFiles.map { $0.keys.sorted().joined(separator: ";") } ?? LanguagePacks.fingerprint
        if current == signature { return }
        for database in databases.values { sqlite3_close(database) }; databases = [:]; commonWordLists = [:]; productivity = [:]; caseCache = [:]; rankCache = [:]
        let candidates = packFiles.map { $0.keys.sorted() } ?? AMKPreferences().languages.filter(LanguagePacks.installed)
        languageOrder = []; directPacks = []
        // Query each immutable pack directly. Never copy/merge gigabytes before a keystroke.
        for code in candidates {
            guard let target = packFiles?[code] ?? (try? LanguagePacks.file(code)) else { continue }
            var handle: OpaquePointer?
            guard sqlite3_open_v2(target.path, &handle, SQLITE_OPEN_READONLY, nil) == SQLITE_OK, let handle else {
                if let handle { sqlite3_close(handle) }
                continue
            }
            var probe: OpaquePointer?
            let readable = sqlite3_prepare_v2(handle, "SELECT 1 FROM vocabulary LIMIT 1", -1, &probe, nil) == SQLITE_OK
            if let probe { sqlite3_finalize(probe) }
            guard readable else {
                sqlite3_close(handle)
                continue
            }
            sqlite3_exec(handle, "PRAGMA cache_size=-512", nil, nil, nil)
            // Schema v2 packs add direct_translations; v1 packs simply lack it.
            var direct: OpaquePointer?
            if sqlite3_prepare_v2(handle, "SELECT 1 FROM direct_translations LIMIT 1", -1, &direct, nil) == SQLITE_OK { directPacks.insert(code) }
            if let direct { sqlite3_finalize(direct) }
            databases[code] = handle
            languageOrder.append(code)
        }
        signature = current
    }
    private func rows(_ sql: String, _ arguments: [String] = []) -> [[String]] {
        // Every language-qualified query uses that pack's own senses/terms/indexes.
        // Direct per-pair edges for source X live only in X's pack: route
        // `src_lang=?` queries strictly to the first argument's pack.
        let code: String?
        if sql.contains("src_lang=?") {
            guard let first = arguments.first, databases[first] != nil else { return [] }
            code = first
        } else {
            code = sql.contains("language=?") ? arguments.first(where: { databases[$0] != nil }) : nil
        }
        let selected = code.map { [$0] } ?? languageOrder
        return selected.flatMap { language -> [[String]] in
        guard let database = databases[language] else { return [] }
        var statement: OpaquePointer?
        guard sqlite3_prepare_v2(database, sql, -1, &statement, nil) == SQLITE_OK, let statement else { return [] }
        defer { sqlite3_finalize(statement) }
        for (offset, value) in arguments.enumerated() {
            value.withCString { _ = sqlite3_bind_text(statement, Int32(offset + 1), $0, -1, transient) }
        }
        var result: [[String]] = []
        while sqlite3_step(statement) == SQLITE_ROW {
            var row: [String] = []
            for index in 0..<sqlite3_column_count(statement) {
                row.append(sqlite3_column_text(statement, index).map { String(cString: $0) } ?? "")
            }
            result.append(row)
        }
        return result
        }
    }
    func nativeCase(_ language: String, _ word: String) -> String {
        let key = language + ":" + word
        if let known = caseCache[key] { return known }
        let value = lookUpNativeCase(language, word)
        if caseCache.count >= Self.cacheLimit { caseCache = [:] }
        caseCache[key] = value
        return value
    }
    private func lookUpNativeCase(_ language: String, _ word: String) -> String {
        if language == "en" && ["i'll","i'd","i'm","i've"].contains(AMKCore.fold(word)) { return "I" + word.dropFirst() }
        guard word.first?.isUppercase != true else { return word }
        if language == "en" && word == "i" { return "I" }
        if !rows("SELECT 1 FROM inflections WHERE language=? AND folded=? AND word=? LIMIT 1", [language,AMKCore.fold(word),word]).isEmpty { return word }
        let candidates = rows("SELECT word,common FROM capitalization WHERE language=? AND folded=?", [language, AMKCore.fold(word)])
        if candidates.contains(where: { $0.count == 2 && $0[1] == "1" && $0[0] == word }) { return word }
        return candidates.first(where: { $0.count == 2 && $0[1] == "0" && $0[0].lowercased() == word.lowercased() })?.first ?? word
    }
    // P6 item 2: each language's common words, loaded on the first unrecognised word and
    // dropped by releaseMemory().
    private var commonWordLists: [String: TypoSuggestions.WordList] = [:]
    private func commonWordList(_ code: String) -> TypoSuggestions.WordList? {
        if let list = commonWordLists[code] { return list }
        guard databases[code] != nil else { return nil }
        let found = rows("SELECT word,folded,rank FROM vocabulary WHERE language=? AND rank<? ORDER BY rank", [code, String(TypoSuggestions.commonRank)])
        let list = TypoSuggestions.WordList(language: code, rows: found.compactMap { row in row.count == 3 ? (row[0], row[1], Int(row[2]) ?? Int.max) : nil })
        commonWordLists[code] = list
        return list
    }
    private func vocabularyRank(_ code: String, _ folded: String) -> Int? {
        guard !folded.isEmpty else { return nil }
        let key = code + ":" + folded
        if let known = rankCache[key] { return known }
        let value = rows("SELECT rank FROM vocabulary WHERE language=? AND folded=? ORDER BY rank LIMIT 1", [code, folded]).first?.first.flatMap { Int($0) }
        if rankCache.count >= Self.cacheLimit { rankCache = [:] }
        rankCache[key] = value
        return value
    }
    /// P6 item 3: the language of the sentence being typed, or nil when unsure.
    func detectLanguage(_ before: String, enabled: [String]) -> String? {
        guard available else { return nil }
        var cache: [String: Int?] = [:]
        return LanguageDetector.detect(before, enabled: enabled) { code, folded in
            let key = code + ":" + folded
            if let known = cache[key] { return known }
            let value = vocabularyRank(code, folded)
            cache[key] = value
            return value
        }
    }
    /// P6 item 2: corrections and a missing-space split for an unrecognised word, never applied automatically.
    func corrections(_ before: String, enabled: [String], personalWord: Bool, layout: String, detected: String?) -> [AMKCore.Candidate] {
        guard available, !enabled.isEmpty else { return [] }
        let token = AMKCore.prefix(before), folded = AMKCore.fold(token)
        let start = AMKCore.sentenceStart(String(before.dropLast(token.count)))
        guard TypoSuggestions.eligible(token, sentenceStart: start) else { return [] }
        let upper = folded + String(Unicode.Scalar(0xFFFF)!)
        var best: Int?, completion = false
        for code in enabled {
            if stop() { return [] }
            if let value = vocabularyRank(code, folded), best.map({ value < $0 }) ?? true { best = value }
            if !rows("SELECT 1 FROM vocabulary WHERE language=? AND folded>? AND folded<? AND rank<? LIMIT 1", [code, folded, upper, String(TypoSuggestions.commonRank)]).isEmpty { completion = true }
        }
        var unknown = TypoSuggestions.needsHelp(token, sentenceStart: start, bestRank: best, commonCompletion: completion, personalWord: personalWord)
        // Owner, 10 Dec 2026: "Hyrax" (en rank 215,918, with a meaning) got "Horas" (pt) and "Harás" (es) ahead of it. A word
        // with a dictionary meaning in an enabled pack is never treated as a misspelling: it gets only a clear
        // misspelling-shaped fix (rareCorrections), as a rare listed word does. Mirrors DictionaryStore.corrections.
        let headword = unknown && best != nil && enabled.contains { !rows("SELECT 1 FROM terms WHERE language=? AND folded=? LIMIT 1", [$0, folded]).isEmpty }
        if headword { unknown = false }
        guard unknown || headword || TypoSuggestions.rareWord(token, sentenceStart: start, bestRank: best, commonCompletion: completion, personalWord: personalWord) else { return [] }
        let first = detected.flatMap { enabled.contains($0) ? [$0] : nil } ?? []
        let lists = (first + enabled.filter { $0 != detected }).compactMap { stop() ? nil : commonWordList($0) }
        if stop() { return [] }
        // A rare listed word gets only a clear misspelling fix, never a split.
        var found = unknown ? TypoSuggestions.corrections(token, lists: lists, detected: detected, layout: layout, limit: 3, stop: stop)
            : TypoSuggestions.rareCorrections(token, lists: lists, detected: detected, layout: layout, typedRank: best ?? 0, limit: 2, stop: stop)
        if stop() { return [] }
        if unknown, let split = TypoSuggestions.split(token, lists: lists, detected: detected) { found.append(split) }
        found.sort { $0.cost < $1.cost }
        return found.prefix(3).map { item in
            let word = item.split ? item.word : AMKCore.caseLike(nativeCase(item.language, item.word), token, language: item.language)
            var candidate = AMKCore.Candidate(word: word, language: item.language, score: AMKCore.correctionScore(item.cost))
            candidate.correction = true
            return candidate
        }
    }
    func suggestions(_ before: String, enabled: [String], detected: String? = nil) -> [AMKCore.Candidate] {
        let token = AMKCore.prefix(before), folded = AMKCore.fold(token)
        guard !token.isEmpty, token.count <= 48 else { return [] }
        let previous = String(before.dropLast(token.count)).split { !AMKCore.isLetter($0) }.suffix(4)
        var context: [String: Int] = [:], result: [AMKCore.Candidate] = []
        for code in enabled {
            if stop() { return [] }
            for word in previous {
                if let n = vocabularyRank(code, AMKCore.fold(String(word))), n < 4000 { context[code, default: 0] += 1 }
            }
            let candidates = rows("SELECT word,rank,EXISTS(SELECT 1 FROM capitalization c WHERE c.language=v.language AND c.folded=v.folded AND c.word=v.word COLLATE NOCASE) FROM vocabulary v WHERE language=? AND folded>=? AND folded<? ORDER BY rank LIMIT 60", [code, folded, folded + "\u{FFFF}"]) + rows("SELECT word,rank,EXISTS(SELECT 1 FROM capitalization c WHERE c.language=v.language AND c.folded=v.folded AND c.word=v.word COLLATE NOCASE) FROM vocabulary v WHERE language=? AND folded=? ORDER BY rank LIMIT 12", [code, folded])
            for row in candidates where row.count == 3 && !row[0].contains(where: \.isWhitespace) {
                if stop() { return [] }
                result.append(.init(word: AMKCore.caseLike(nativeCase(code, row[0]), token, language: code), language: code, score: AMKCore.score(word: row[0], token: token, rank: Int(row[1]) ?? 999999, context: context[code, default: 0], detected: code == detected), nativeSpelling: row[2] == "1", rank: Int(row[1]) ?? -1))
            }
        }
        let search = AMKCore.searchKey(token)
        if !search.isEmpty {
            for code in enabled {
                for row in rows("SELECT word,reading,rank FROM readings WHERE language=? AND search>=? AND search<? ORDER BY (search=?) DESC,rank,length(word) LIMIT 60", [code, search, search + "\u{FFFF}", search]) where row.count == 3 {
                    result.append(.init(word: AMKCore.caseLike(row[0], token, language: code), language: code, score: AMKCore.searchKey(row[1]) == search ? 240000 : 85000 - min(Int(row[2]) ?? 50000, 50000), reading: row[1]))
                }
            }
        }
        return result
    }
    /// P6 item 24: the pack's pinyin readings for the Chinese composer, local only (mirrors DictionaryStore.chineseLookup).
    /// Ranked by frequency when the catalog says readings.rank is frequency; otherwise by how many words use each character.
    func chineseReadings(_ code: String) -> ChineseInput.Readings {
        { [weak self] key, prefix, limit in self?.chineseLookup(code, key: key, prefix: prefix, limit: limit) ?? [] }
    }
    /// Owner, rc43: Japanese conversion from the ja pack's romaji readings (JapaneseInput.rank orders them). Mirrors
    /// DictionaryStore.japaneseLookup.
    func japaneseReadings(_ code: String) -> ChineseInput.Readings {
        { [weak self] key, prefix, limit in self?.japaneseLookup(code, key: key, prefix: prefix, limit: limit) ?? [] }
    }
    private func japaneseLookup(_ code: String, key: String, prefix: Bool, limit: Int) -> [ChineseInput.Entry] {
        guard !key.isEmpty else { return [] }
        let count = String(max(limit * 4, 60))
        let found = prefix
            ? rows("SELECT word,reading,rank FROM readings WHERE language=? AND search>=? AND search<? ORDER BY rank,length(search) LIMIT ?", [code, key, key + "\u{FFFF}", count])
            : rows("SELECT word,reading,rank FROM readings WHERE language=? AND search=? ORDER BY rank LIMIT ?", [code, key, count])
        // v8 (P4): real frequency ranks; the character counts (a one-off query) are only needed for v6 packs.
        let frequency = LanguagePacks.frequencyRanks(code)
        let counts = frequency ? [:] : characterCounts(code)
        var best: [String: ChineseInput.Entry] = [:], order: [String] = []
        for row in found where row.count >= 3 {
            let word = row[0]
            guard let first = word.unicodeScalars.first, first.value >= 0x3000 else { continue }
            let rank = JapaneseInput.rank(word, packRank: Int(row[2]) ?? 20000, proxy: frequency ? 0 : Self.proxyRank(word, counts), frequency: frequency)
            if let seen = best[word] { if rank < seen.rank { best[word] = ChineseInput.Entry(word: word, reading: row[1], rank: rank) } }
            else { best[word] = ChineseInput.Entry(word: word, reading: row[1], rank: rank); order.append(word) }
        }
        let sorted = order.compactMap { best[$0] }.enumerated().sorted { $0.element.rank != $1.element.rank ? $0.element.rank < $1.element.rank : $0.offset < $1.offset }.map(\.element)
        return Array(sorted.prefix(limit))
    }
    /// v8 (P4): the ja packs also hold kana-reading rows (search = hiragana); v6 packs have romaji rows only.
    private var kanaKeys: [String: Bool] = [:]
    func japaneseKanaKeys(_ code: String) -> Bool {
        if let known = kanaKeys[code] { return known }
        let found = !rows(OfflineDictionary.japaneseKanaSQL, [code]).isEmpty
        kanaKeys[code] = found; return found
    }
    static let japaneseKanaSQL = "SELECT 1 FROM readings WHERE language=? AND search>='ぁ' AND search<'゗' LIMIT 1"
    private var productivity: [String: [Character: Int]] = [:]
    private func chineseLookup(_ code: String, key: String, prefix: Bool, limit: Int) -> [ChineseInput.Entry] {
        guard !key.isEmpty else { return [] }
        let frequency = LanguagePacks.frequencyRanks(code)
        let count = String(frequency ? max(limit * 3, 30) : 400)
        let found = prefix
            ? rows("SELECT word,reading,rank FROM readings WHERE language=? AND search>=? AND search<? ORDER BY length(search),rank LIMIT ?", [code, key, key + "\u{FFFF}", count])
            : rows("SELECT word,reading,rank FROM readings WHERE language=? AND search=? ORDER BY rank LIMIT ?", [code, key, count])
        let counts = frequency ? [:] : characterCounts(code)
        var best: [String: ChineseInput.Entry] = [:], order: [String] = []
        for row in found where row.count >= 3 {
            let word = row[0]
            guard let first = word.unicodeScalars.first, first.value >= 0x2E80 else { continue }
            let rank = frequency ? Int(row[2]) ?? Int.max : Self.proxyRank(word, counts)
            if let seen = best[word] { if rank < seen.rank { best[word] = ChineseInput.Entry(word: word, reading: row[1], rank: rank) } }
            else { best[word] = ChineseInput.Entry(word: word, reading: row[1], rank: rank); order.append(word) }
        }
        let sorted = order.compactMap { best[$0] }.enumerated().sorted { $0.element.rank != $1.element.rank ? $0.element.rank < $1.element.rank : $0.offset < $1.offset }.map(\.element)
        return Array(sorted.prefix(limit))
    }
    /// Characters that build many words are the common ones: a stand-in until P4's frequency ranks arrive.
    /// Counted in SQLite (characters 1-4 of each multi-character word), so the keyboard never holds the word list.
    private func characterCounts(_ code: String) -> [Character: Int] {
        if let cached = productivity[code] { return cached }
        var counts: [Character: Int] = [:]
        for row in rows("WITH w AS (SELECT DISTINCT word AS w FROM readings WHERE language=?1 AND length(word)>1) SELECT c,COUNT(*) FROM (SELECT substr(w,1,1) AS c FROM w UNION ALL SELECT substr(w,2,1) FROM w UNION ALL SELECT substr(w,3,1) FROM w WHERE length(w)>2 UNION ALL SELECT substr(w,4,1) FROM w WHERE length(w)>3) GROUP BY c", [code]) where row.count >= 2 {
            if let c = row[0].first { counts[c, default: 0] += Int(row[1]) ?? 0 }
        }
        productivity[code] = counts
        return counts
    }
    static func proxyRank(_ word: String, _ counts: [Character: Int]) -> Int {
        let characters = Array(word), sum = characters.reduce(0) { $0 + (counts[$1] ?? 0) }
        return 100000 - min(99999, sum / max(1, characters.count))
    }
    func reading(_ code: String, _ word: String) -> String {
        let sql = "SELECT reading FROM readings WHERE language=? AND word=? ORDER BY rank LIMIT 1"
        if let whole = rows(sql, [code, word]).first?.first { return whole }
        guard code.hasPrefix("zh") else { return "" }
        return ChineseInput.composedReading(word) { rows(sql, [code, $0]).first?.first ?? "" }
    }
    func containsAny(_ word: String) -> Bool {
        guard available else { return true }
        let folded = AMKCore.fold(word)
        return languageOrder.contains { code in
            ["vocabulary", "terms", "inflections"].contains { table in
                !rows("SELECT 1 FROM " + table + " WHERE language=? AND folded=? LIMIT 1", [code, folded]).isEmpty
            }
        }
    }
    func languageOf(_ word: String, enabled: [String]) -> String? {
        if let reviewed = conversation.preferredLanguage(word, enabled: enabled) { return reviewed }
        return enabled.compactMap { code -> (String, Int)? in
            guard let value = rows("SELECT rank FROM vocabulary WHERE language=? AND folded=? ORDER BY rank LIMIT 1", [code, AMKCore.fold(word)]).first?.first, let rank = Int(value) else { return nil }; return (code, rank)
        }.min {
            let left = !rows("SELECT 1 FROM vocabulary WHERE language=? AND folded=? AND word=? COLLATE NOCASE LIMIT 1", [$0.0, AMKCore.fold(word), word]).isEmpty
            let right = !rows("SELECT 1 FROM vocabulary WHERE language=? AND folded=? AND word=? COLLATE NOCASE LIMIT 1", [$1.0, AMKCore.fold(word), word]).isEmpty
            return left == right ? $0.1 < $1.1 : left
        }?.0
    }
    func translations(_ word: String, preferred: String?, enabled: [String], personal: String?, before: String = "", after: String = "", retained: String? = nil) -> [Meaning] {
        var ordered = enabled
        if personal?.isEmpty != false && conversation.requiresContext(preferred ?? languageOf(word, enabled: enabled), word) { return [] }
        if let first = preferred ?? languageOf(word, enabled: enabled), let index = ordered.firstIndex(of: first) { ordered.remove(at: index); ordered.insert(first, at: 0) }
        if personal?.isEmpty != false, let preferred, enabled.contains(preferred) { ordered = [preferred] }
        let lookup = personal?.isEmpty == false ? personal! : word
        if personal?.isEmpty == false { ordered = ["en"] }
        var selected: [(String, String, String, String, String, String)] = [], seen = Set<String>()
        // Owner, 9 Dec 2026 ("casa" showed an English town): a suggestion's language locks the lookup, but a locked
        // language with no meaning in its pack falls back to the other enabled languages, the word's own first,
        // before any online note is fetched for the locked language.
        var fallback: [String] = []
        if ordered.count == 1, personal?.isEmpty != false, enabled.count > 1 {
            let own = languageOf(lookup, enabled: enabled)
            fallback = (own.map { [$0] } ?? []) + enabled.filter { $0 != own }
            fallback.removeAll { $0 == ordered[0] }
        }
        for code in ordered + fallback {
            // Spelling before fold (docs/form-lemma-order-vectors.json): "utal" never takes utál's senses.
            let senseRows = rows("SELECT s.id,s.label,t.word FROM terms t JOIN senses s ON s.id=t.sense_id WHERE t.language=? AND t.folded=? ORDER BY (t.word=? COLLATE NOCASE) DESC,EXISTS(SELECT 1 FROM sense_preferences p WHERE p.language=t.language AND p.folded=t.folded AND p.sense_id=s.id) DESC,(EXISTS(SELECT 1 FROM native_pos n WHERE n.language=t.language AND n.folded=t.folded) AND NOT EXISTS(SELECT 1 FROM native_pos n WHERE n.language=t.language AND n.folded=t.folded AND n.pos=s.pos)),s.priority,t.priority LIMIT 24", [code, AMKCore.fold(lookup), lookup]).filter { $0.count == 3 }
            for row in SpellingBeforeFold.own(senseRows, spelling: { $0[2] }, word: lookup, fold: SpellingBeforeFold.canFold(lookup)) {
                if !Self.excludedSenses.contains(row[0]), seen.insert(row[0]).inserted { selected.append((code, row[0], row[1], "", "", "")) }
            }
            if selected.isEmpty {
                let forms = ([lookup] + ConversationLexicon.hungarianPluralBases(lookup, code: code)).flatMap { candidate in
                    SpellingBeforeFold.own(rows("SELECT lemma,gender,number,pos,word FROM inflections WHERE language=? AND folded=? ORDER BY (word=? COLLATE NOCASE) DESC,lemma LIMIT 12", [code, AMKCore.fold(candidate), candidate])
                        .filter { $0.count == 5 && (candidate == lookup || ($0[2] == "plural" && $0[3] == "noun")) }, spelling: { $0[4] }, word: candidate, fold: SpellingBeforeFold.canFold(candidate))
                }
                for form in forms where form.count >= 4 {
                    let lemmaRows = rows("SELECT s.id,s.label,t.word FROM terms t JOIN senses s ON s.id=t.sense_id WHERE t.language=? AND t.folded=? AND s.pos=? ORDER BY s.priority,t.priority LIMIT 24", [code, AMKCore.fold(form[0]), form[3]]).filter { $0.count == 3 }
                    for row in SpellingBeforeFold.own(lemmaRows, spelling: { $0[2] }, word: form[0], fold: true) {
                        if !Self.excludedSenses.contains(row[0]), seen.insert(row[0]).inserted { selected.append((code,row[0],row[1],form[1],form[2],form[3])) }
                    }
                }
            }
            // Owner, 13 Dec 2026 ("Prefixes first"): an Arabic word with attached prefixes or pronouns (وبالكتاب) takes the
            // meanings of its cheapest stem that the pack knows, directly or as a form (ArabicClitics; mirrors DictionaryStore).
            if selected.isEmpty && code == "ar" {
                for stem in ArabicClitics.stems(AMKCore.fold(lookup)) {
                    for row in rows("SELECT s.id,s.label,t.word FROM terms t JOIN senses s ON s.id=t.sense_id WHERE t.language=? AND t.folded=? ORDER BY s.priority,t.priority LIMIT 24", [code, stem]).filter({ $0.count == 3 }) {
                        if !Self.excludedSenses.contains(row[0]), seen.insert(row[0]).inserted { selected.append((code, row[0], row[1], "", "", "")) }
                    }
                    if selected.isEmpty {
                        for form in rows("SELECT lemma,gender,number,pos FROM inflections WHERE language=? AND folded=? LIMIT 12", [code, stem]).filter({ $0.count == 4 }) {
                            for row in rows("SELECT s.id,s.label,t.word FROM terms t JOIN senses s ON s.id=t.sense_id WHERE t.language=? AND t.folded=? ORDER BY s.priority,t.priority LIMIT 24", [code, AMKCore.fold(form[0])]).filter({ $0.count == 3 }) {
                                if !Self.excludedSenses.contains(row[0]), seen.insert(row[0]).inserted { selected.append((code, row[0], row[1], form[1], form[2], form[3])) }
                            }
                        }
                    }
                    if !selected.isEmpty { break }
                }
            }
            if !selected.isEmpty { break }
        }
        let nativeLanguages: [String] = personal?.isEmpty == false ? [] : enabled.filter { !rows("SELECT 1 FROM capitalization WHERE language=? AND folded=? AND word=? COLLATE NOCASE LIMIT 1", [$0,AMKCore.fold(word),word]).isEmpty }
        let bundled = conversation.starterMeanings(lookup, enabled: enabled, preferred: preferred ?? languageOf(lookup, enabled: enabled))
        var supplementalTerms: [String: [String: [String]]] = [:]
        let needsFallback = selected.isEmpty
        for (sense, code) in bundled where !seen.contains(sense.id) && (needsFallback || ConversationLexicon.defaults[code + ":" + AMKCore.fold(lookup)] == sense.id) {
            supplementalTerms[sense.id] = sense.terms
            seen.insert(sense.id); selected.append((code, sense.id, sense.definition ?? sense.concept, "", "", ""))
        }
        let senseMeanings: [Meaning] = selected.map { code, identifier, label, gender, number, pos in
            var values: [String: [String]] = [:]
            for language in enabled { values[language] = rows("SELECT t.word FROM terms t WHERE t.sense_id=? AND t.language=? ORDER BY t.priority,COALESCE((SELECT min(v.rank) FROM vocabulary v WHERE v.language=t.language AND v.folded=t.folded),2000000000),length(t.word),t.word LIMIT 12", [identifier, language]).compactMap(\.first).map { value in
                inflect(value, language: language, gender: gender, number: number, pos: pos)
            } }
            for language in enabled {
                let preferredTerms = supplementalTerms[identifier]?[language] ?? conversation.terms(id: identifier, language: language)
                let existing = values[language] ?? []
                // One shared, source-checked supplement fills gaps in old downloaded packs.
                // Do not replace generated plural/gender forms with a base lemma.
                if gender.isEmpty && number.isEmpty {
                    values[language] = preferredTerms + existing.filter { !preferredTerms.contains($0) }
                }
            }
            let source = personal?.isEmpty == false ? preferred ?? code : code
            // Chinese packs (CEDICT) give each sense an English gloss but no words in other languages: English shows
            // the gloss's word; the other languages are machine-translated on the strip (owner, 1 Dec 2026).
            if source.hasPrefix("zh"), enabled.contains("en"), values["en"]?.isEmpty != false {
                let gloss = HanText.englishGloss(label); if !gloss.isEmpty { values["en"] = [gloss] }
            }
            var languages = nativeLanguages
            if !languages.contains(source) { languages.append(source) }
            return Meaning(id: identifier, source: source, english: label, words: values, languages: languages)
        }
        // Retained sense first, reviewed defaults (900) next, then direct
        // per-pair meanings (+500) ahead of English-sense alternates.
        let lexicon = conversation
        func order(_ list: [Meaning]) -> [Meaning] {
            func score(_ meaning: Meaning) -> Int {
                (meaning.id == retained ? 1000 : 0) + (meaning.direct ? 500 : 0) + lexicon.priority(id: meaning.id, language: meaning.source, word: word, before: before, after: after)
            }
            return list.enumerated().sorted { a, b in
                let left = score(a.element), right = score(b.element)
                return left == right ? a.offset < b.offset : left > right
            }.map(\.element)
        }
        // Custom (personal) meanings are English glosses by design: no direct lookup.
        guard personal?.isEmpty != false else { return order(senseMeanings) }
        let direct = directMeanings(lookup, ordered: ordered, enabled: enabled, nativeLanguages: nativeLanguages)
        return order(merge(direct, senses: order(senseMeanings), enabled: enabled, bundled: Set(supplementalTerms.keys)))
    }
    private func inflect(_ value: String, language: String, gender: String, number: String, pos: String) -> String {
        let adjective = pos == "adj" && ["es","fr","it","pt"].contains(language) && !gender.isEmpty
        guard adjective || (pos == "noun" && number == "plural") else { return value }
        let sql = "SELECT word FROM inflections WHERE language=? AND lemma=? AND pos=? AND number=?" + (adjective ? " AND gender=?" : "") + " ORDER BY length(word),word LIMIT 1"
        return rows(sql, [language,value,pos,number] + (adjective ? [gender] : [])).first?.first ?? value
    }
    private struct Edge { let target: String, word: String, sense: String, label: String, pos: String }
    /// Ranked edges from the source pack's `direct_translations` (schema v2),
    /// or, only when that pack lacks the table, the bundled compact map.
    /// v1 packs with no bundled map yield [].
    static let directSourceSQL = "SELECT 1 FROM direct_translations WHERE src_lang=? AND src_folded=? AND src_word=? COLLATE NOCASE LIMIT 1"
    /// Contract (1) of docs/form-lemma-order-vectors.json, with numbered parameters so the language comes first (rows()
    /// picks the pack from the first argument that is a language code). Args: language, folded, typed word.
    static let formLemmasSQL = "SELECT lemma, max(word=?3 COLLATE NOCASE) FROM inflections WHERE language=?1 AND folded=?2 GROUP BY lemma ORDER BY 2 DESC, lemma LIMIT 12"
    private func directEdges(_ code: String, folded: String, word: String, targets: [String], pos: String?, fold: Bool = true) -> [Edge] {
        guard !targets.isEmpty else { return [] }
        guard directPacks.contains(code) else {
            // Bundled entries carry no sense or POS; one meaning per word.
            return Self.bundledDirect[code]?[folded].map(Self.parseCompactDirect)?.filter { targets.contains($0.language) }
                .map { Edge(target: $0.language, word: $0.word, sense: "", label: "", pos: "") } ?? []
        }
        let placeholders = Array(repeating: "?", count: targets.count).joined(separator: ",")
        let sql = "SELECT tgt_lang,tgt_word,sense_id,sense_label,pos,src_word FROM direct_translations WHERE src_lang=? AND src_folded=? AND tgt_lang IN (" + placeholders + ")" +
            (pos == nil ? "" : " AND (pos=? OR pos IS NULL OR pos='')") + " ORDER BY (src_word=?) DESC,rank,tgt_word LIMIT 96"
        // Exact typed spelling first (German Weg vs weg), then rank.
        let found = rows(sql, [code, folded] + targets + (pos.map { [$0] } ?? []) + [word]).filter { $0.count == 6 && !$0[1].isEmpty }
        // Spelling before fold (docs/form-lemma-order-vectors.json): a source spelling in any target keeps only its own rows.
        let isSource = !rows(Self.directSourceSQL, [code, folded, word]).isEmpty
        return SpellingBeforeFold.directRows(found, spelling: { $0[5] }, word: word, isSource: isSource, fold: fold)
            .map { Edge(target: $0[0], word: $0[1], sense: $0[2], label: $0[3], pos: $0[4]) }
    }
    /// Owner, 10 Dec 2026 (Hyrax's meaning stayed English on a Spanish phone): a description several target languages share
    /// is the English gloss or the source word, never in those languages, so it is filed as English and gets translated into
    /// the phone's language. A description only one target carries stays that target's. Mirrors DirectTranslations.shareLabels.
    static func shareLabels(_ labels: [String: String], packTargets: [String: Int]) -> [String: String] {
        var local: [String: Int] = [:]
        for label in labels.values { local[label, default: 0] += 1 }
        var result: [String: String] = [:], shared: String?
        for (target, label) in labels.sorted(by: { $0.key < $1.key }) {
            if target != "en" && max(local[label] ?? 0, packTargets[label] ?? 0) >= 2 { shared = shared ?? label } else { result[target] = label }
        }
        if let shared, result["en"] == nil { result["en"] = shared }
        return result
    }
    private func directMeanings(_ lookup: String, ordered: [String], enabled: [String], nativeLanguages: [String]) -> [Meaning] {
        for code in ordered {
            let targets = enabled.filter { $0 != code }
            var edges = directEdges(code, folded: AMKCore.fold(lookup), word: lookup, targets: targets, pos: nil, fold: SpellingBeforeFold.canFold(lookup))
            var gender = "", number = "", pos = "", edgeFolded = AMKCore.fold(lookup)
            if edges.isEmpty {
                // Same inflection → lemma fallback as the sense path.
                let forms = ([lookup] + ConversationLexicon.hungarianPluralBases(lookup, code: code)).flatMap { candidate in
                    SpellingBeforeFold.own(rows("SELECT lemma,gender,number,pos,word FROM inflections WHERE language=? AND folded=? ORDER BY (word=? COLLATE NOCASE) DESC,lemma LIMIT 12", [code, AMKCore.fold(candidate), candidate])
                        .filter { $0.count == 5 && (candidate == lookup || ($0[2] == "plural" && $0[3] == "noun")) }, spelling: { $0[4] }, word: candidate, fold: SpellingBeforeFold.canFold(candidate))
                }
                for form in forms where form.count >= 4 && AMKCore.fold(form[0]) != AMKCore.fold(lookup) {
                    edges = directEdges(code, folded: AMKCore.fold(form[0]), word: form[0], targets: targets, pos: form[3])
                    if !edges.isEmpty { (gender, number, pos) = (form[1], form[2], form[3]); edgeFolded = AMKCore.fold(form[0]); break }
                }
            }
            guard !edges.isEmpty else { continue }
            var order: [String] = [], groups: [String: [Edge]] = [:]
            for edge in edges {
                let key = edge.sense.isEmpty ? "direct:" + code + ":" + AMKCore.fold(lookup) + ":" + edge.pos : edge.sense
                guard !Self.excludedSenses.contains(key) else { continue }
                if groups[key] == nil { order.append(key) }
                groups[key, default: []].append(edge)
            }
            var languages = nativeLanguages
            if !languages.contains(code) { languages.append(code) }
            // Every direct word per target language in query order (exact spelling first, then rank).
            var ranked: [String: [String]] = [:]
            for edge in edges where !Self.excludedSenses.contains(edge.sense) {
                let value = inflect(edge.word, language: edge.target, gender: gender, number: number, pos: pos.isEmpty ? edge.pos : pos)
                if !(ranked[edge.target] ?? []).contains(value) && (ranked[edge.target]?.count ?? 0) < 12 { ranked[edge.target, default: []].append(value) }
            }
            var packTargets: [String: Int] = [:]
            for row in rows("SELECT sense_label,count(DISTINCT tgt_lang) FROM direct_translations WHERE src_lang=? AND src_folded=? AND sense_label!='' GROUP BY sense_label", [code, edgeFolded]) where row.count == 2 { packTargets[row[0]] = Int(row[1]) ?? 0 }
            let built = order.map { key -> Meaning in
                let group = groups[key] ?? []
                var words: [String: [String]] = [code: [lookup]]
                for edge in group {
                    let value = inflect(edge.word, language: edge.target, gender: gender, number: number, pos: pos.isEmpty ? edge.pos : pos)
                    if !(words[edge.target] ?? []).contains(value) { words[edge.target, default: []].append(value) }
                }
                var labels: [String: String] = [:]
                for edge in group where labels[edge.target] == nil && !edge.label.trimmingCharacters(in: .whitespaces).isEmpty { labels[edge.target] = edge.label }
                labels = Self.shareLabels(labels, packTargets: packTargets)
                return Meaning(id: key, source: code, english: group.first { !$0.label.isEmpty }?.label ?? "", words: words, languages: languages, direct: true, labels: labels)
            }
            let meanings = Self.preferDirect(built, ranked: ranked)
            if !meanings.isEmpty { return meanings }
        }
        return []
    }
    /// Device check (25 Nov 2026), mirrors DirectTranslations.prefer and fill: v2 rows split a word into
    /// many single-language senses, so the first could be German-only and borrow every other language
    /// from the English pivot ("madman"). The best-covered direct sense goes first, each language's
    /// best-ranked direct word leads it, and a sense missing a language borrows that language's direct
    /// words; only languages with no direct row at all are left for the pivot.
    static func preferDirect(_ meanings: [Meaning], ranked: [String: [String]]) -> [Meaning] {
        guard !meanings.isEmpty else { return meanings }
        var out = meanings
        func coverage(_ meaning: Meaning) -> Int { meaning.words.filter { $0.key != meaning.source && !$0.value.isEmpty }.count }
        var best = 0
        for index in out.indices.dropFirst() where coverage(out[index]) > coverage(out[best]) { best = index }
        out.insert(out.remove(at: best), at: 0)
        for (language, words) in out[0].words where language != out[0].source {
            guard let top = ranked[language]?.first, !words.isEmpty else { continue }
            out[0].words[language] = [top] + words.filter { $0 != top }
        }
        for index in out.indices {
            for (language, words) in ranked where language != out[index].source && (out[index].words[language] ?? []).isEmpty && !words.isEmpty {
                out[index].words[language] = words
            }
        }
        return out
    }
    /// Fill targets that lack a direct edge from the English-sense path and
    /// label them `viaEnglish`. With no direct table at all (v1) the sense
    /// meanings come back untouched.
    private func merge(_ direct: [Meaning], senses: [Meaning], enabled: [String], bundled: Set<String>) -> [Meaning] {
        // English-headword senses are native data for X→EN and EN→Y; only
        // X→Y with X, Y ≠ en is a pivot. Bundled reviewed senses are not pivots.
        func pivoted(_ meaning: Meaning) -> Meaning {
            guard meaning.source != "en", !bundled.contains(meaning.id), directPacks.contains(meaning.source) || !direct.isEmpty else { return meaning }
            var copy = meaning
            copy.viaEnglish = Set(enabled.filter { $0 != meaning.source && $0 != "en" && !(meaning.words[$0] ?? []).isEmpty })
            return copy
        }
        guard !direct.isEmpty else { return senses.map(pivoted) }
        let filled = direct.map { meaning -> Meaning in
            var meaning = meaning
            let candidates = senses.filter { $0.source == meaning.source }
            // Prefer the same sense id, then the sense sharing most direct words.
            let overlap = { (sense: Meaning) in enabled.reduce(0) { total, language in total + Set(sense.words[language] ?? []).intersection(meaning.words[language] ?? []).count } }
            let fallback = candidates.first { $0.id == meaning.id }
                ?? candidates.enumerated().max { (overlap($0.element), -$0.offset) < (overlap($1.element), -$1.offset) }?.element
            guard let fallback else { return meaning }
            if meaning.english.isEmpty { meaning.english = fallback.english }
            for language in enabled where language != meaning.source && (meaning.words[language] ?? []).isEmpty {
                guard let words = fallback.words[language], !words.isEmpty else { continue }
                meaning.words[language] = words
                if language != "en" && meaning.source != "en" && !bundled.contains(fallback.id) { meaning.viaEnglish.insert(language) }
            }
            return meaning
        }
        let directIDs = Set(direct.map(\.id))
        return filled + senses.filter { !directIDs.contains($0.id) }.map(pivoted)
    }
    struct Origin {
        let word: String; let text: String; let sourceWord: String
        /// v7: the Wiktionary edition the text comes from ("fr"), or nil when unknown (v6 packs, bundled notes).
        var edition: String? = nil
        /// v7 name origins only: the name's kind ("given_name", "city"…); nil for a word's own origins.
        var kind: String? = nil
        /// v7: the text's position on its edition's page (P4's `position`), or nil when unknown.
        var position: Int? = nil
    }
    /// v7 proper-name origins ("Rosa", "Madrid"), kept apart from origins(): never in suggestions or translations.
    /// Slur paragraphs are dropped; the UI language's edition first, then English. Empty for v6 packs.
    func nameOrigins(_ code: String, _ word: String) -> [Origin] {
        let found = rows(OriginEditions.nameQuery, [code, AMKCore.fold(word)])
            .filter { $0.count == 5 }
            .compactMap { row -> Origin? in
                let text = SensitiveTerms.clean(row[1])
                return text.isEmpty ? nil : Origin(word: row[0], text: text, sourceWord: row[0], edition: row[3].isEmpty ? nil : row[3], kind: row[2], position: OriginEditions.position(row[4]))
            }
        let ordered = OriginEditions.byEdition(OriginOrder.order(found, typed: word, limit: found.count), edition: { $0.edition }, position: { $0.position }, ui: DeviceText.language)
        return Array(ordered.prefix(OriginEditions.nameLimit))
    }
    func origins(_ code: String, _ word: String) -> [Origin] {
        origins(code, word, visited: [])
    }
    private func origins(_ code: String, _ word: String, visited: Set<String>) -> [Origin] {
        let key = code + ":" + AMKCore.fold(word)
        guard !visited.contains(key), visited.count < 4 else { return [] }
        let visited = visited.union([key])
        if let note = DeviceText.originNote(code, word), let text = note["en"] { return [Origin(word: word, text: text, sourceWord: word)] }
        // The word's own lineage leads (OriginOrder): rows keep no page order.
        // v7: each row's Wiktionary edition; the UI language's edition leads, then English (OriginEditions).
        // v6 packs have no origin_editions table: every edition is unknown and the order is exactly as before.
        let editions = OriginEditions.rows(rows(OriginEditions.editionQuery, [code, AMKCore.fold(word)]))
        let lineage = OriginOrder.order(rows("SELECT word,text,source_word FROM etymologies WHERE language=? AND folded=? LIMIT 64", [code, AMKCore.fold(word)]).filter { $0.count == 3 }.map { Origin(word: $0[0], text: $0[1], sourceWord: $0[2], edition: OriginEditions.edition(editions, text: $0[1]), position: OriginEditions.position(editions, text: $0[1])) }, typed: word, limit: 64)
        let installed = Array(OriginEditions.byEdition(lineage, edition: { $0.edition }, position: { $0.position }, ui: DeviceText.language).prefix(4))
        if !installed.isEmpty { return installed }
        if let text = DeviceText.bundledOrigin(code, word) { return [Origin(word: word, text: text, sourceWord: word)] }
        // Inflected nouns, verbs and adjectives share their attested lemma's
        // history. Only follow explicit dictionary links, never guessed stems.
        let lemmaRows = rows(Self.formLemmasSQL, [code, AMKCore.fold(word), word]).filter { $0.count == 2 }
        let lemmas = Array((lemmaRows.contains { $0[1] == "1" } ? lemmaRows.filter { $0[1] == "1" } : lemmaRows).map { $0[0] }.prefix(8))
        for lemma in lemmas {
            let notes = origins(code, lemma, visited: visited)
            if !notes.isEmpty { return notes }
        }
        if let lemma = ConversationLexicon.nounLemma(word, code: code) { return origins(code, lemma, visited: visited) }
        return []
    }
}
