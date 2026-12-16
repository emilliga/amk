import XCTest
import SQLite3
import UIKit

private final class NullableDocumentProxy: NSObject {
    @objc var documentIdentifier: NSUUID?
}

final class AMKCoreTests: XCTestCase {
    func testPackHashStreamsAcrossChunkBoundaries() throws {
        let file = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer { try? FileManager.default.removeItem(at: file) }
        try Data(repeating: 120, count: 100_000).write(to: file)
        XCTAssertEqual(try LanguagePacks.hash(file), "d69e68988157833272305aaf21f453c800346e8a3640db6578e260215542e5d4")
        try Data().write(to: file)
        XCTAssertEqual(try LanguagePacks.hash(file), "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855")
    }

    func testReviewedSpanishTranslationWorksWithoutAppleModels() {
        let lexicon = ConversationLexicon.load()
        let word = lexicon.starterMeanings("contigo", enabled: ["es", "de", "en"], preferred: "es")
        XCTAssertEqual(word.first?.0.terms["de"]?.first, "mit dir")
        let phrase = lexicon.reviewedPhrase("Me encanta la vida contigo ")
        XCTAssertEqual(phrase?.source, "es")
        XCTAssertEqual(phrase?.terms["de"], "Ich liebe das Leben mit dir")
        XCTAssertNil(lexicon.reviewedPhrase("No me encanta la vida contigo"))
    }

    func testSharedReportedWordsAndCursorLookup() {
        let lexicon = ConversationLexicon.load()
        let up = lexicon.starterMeanings("up", enabled: AMKCore.availableLanguages, preferred: "en").first
        XCTAssertEqual(up?.0.id, "037d1cb2c34235b91718e98c")
        XCTAssertEqual(up?.0.terms["es"]?.first, "arriba")
        let simplified = lexicon.starterMeanings("simplified", enabled: AMKCore.availableLanguages, preferred: "en").first
        XCTAssertEqual(simplified?.0.terms["hu"]?.first, "egyszerűsített")
        XCTAssertEqual(simplified?.0.terms["tr"]?.first, "basitleştirilmiş")
        let immersed = lexicon.starterMeanings("immerse", enabled: AMKCore.availableLanguages, preferred: "en")
        XCTAssertTrue(immersed.contains { $0.0.terms["hu"]?.contains("merít") == true && $0.0.terms["tr"]?.contains("batırmak") == true })
        XCTAssertEqual(lexicon.starterMeanings("enchilada", enabled: ["fr", "es", "en"], preferred: nil).first?.1, "es")
        XCTAssertEqual(lexicon.starterMeanings("enchilada", enabled: ["fr"], preferred: nil).first?.1, "fr")
        XCTAssertEqual(AMKCore.wordAtCursor(before: "say sim", after: "plified now"), "simplified")
        XCTAssertEqual(AMKCore.wordAtCursor(before: "say ", after: "up now"), "up")
        let edit = AMKCore.replacement(before: "say sim", selected: "", after: "plified now", expected: "simplified", value: "egyszerűsített")
        XCTAssertEqual(edit?.deleteCharacters, 3)
        XCTAssertEqual(edit?.deleteAfter, 7)
        XCTAssertNil(AMKCore.replacement(before: "say sim", selected: "", after: "plifies now", expected: "simplified", value: "x"))
        XCTAssertNil(AMKCore.replacement(before: "user_sim", selected: "", after: "plified", expected: "simplified", value: "x"))
    }

    func testDetailsStarProtectsEightPointMargin() {
        let frame = CGRect(x: 300, y: 12, width: 48, height: 44)
        XCTAssertTrue(KeyboardDetailsTap.isProtected(CGPoint(x: 324, y: 34), starFrame: frame))
        XCTAssertTrue(KeyboardDetailsTap.isProtected(CGPoint(x: 293, y: 34), starFrame: frame))
        XCTAssertTrue(KeyboardDetailsTap.isProtected(CGPoint(x: 324, y: 5), starFrame: frame))
        XCTAssertFalse(KeyboardDetailsTap.isProtected(CGPoint(x: 291, y: 34), starFrame: frame))
        XCTAssertFalse(KeyboardDetailsTap.isProtected(CGPoint(x: 324, y: 65), starFrame: frame))
    }

    func testReviewedEverydaySensesBeatImportedHomographs() throws {
        let directory = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: directory) }
        let schema = try String(contentsOf: Bundle(for: AMKCoreTests.self).url(forResource: "pack-schema", withExtension: "sql")!, encoding: .utf8)
        let thank = "e1ccd5683adc60f9f87885db", prayer = "prayer-fixture"
        var files: [String: URL] = [:]
        for (code, word, wrong) in [("es", "gracias", "gracias"), ("en", "thank you", "grace"), ("de", "danke", "Tischgebet"), ("fr", "merci", "bénédicité"), ("hu", "köszönöm", "asztali ima")] {
            let path = directory.appendingPathComponent(code + ".sqlite"); files[code] = path
            var db: OpaquePointer?; XCTAssertEqual(sqlite3_open(path.path, &db), SQLITE_OK)
            defer { sqlite3_close(db) }
            let sql = schema + "INSERT INTO senses VALUES('\(prayer)','mealtime prayer','noun','en','grace',0);" +
                "INSERT INTO senses VALUES('\(thank)','an expression of gratitude','intj','en','thank you',200);" +
                "INSERT INTO terms VALUES('\(prayer)','\(code)','\(wrong)','\(AMKCore.fold(wrong))',0,'');" +
                "INSERT INTO terms VALUES('\(thank)','\(code)','\(word)','\(AMKCore.fold(word))',0,'');"
            XCTAssertEqual(sqlite3_exec(db, sql, nil, nil, nil), SQLITE_OK)
        }
        let dictionary = OfflineDictionary(packFiles: files); try dictionary.open()
        let enabled = ["es", "en", "de", "fr", "hu"]
        let meanings = dictionary.translations("Gracias", preferred: "es", enabled: enabled, personal: nil)
        XCTAssertEqual(meanings.first?.id, thank)
        for (code, word) in [("en", "thank you"), ("de", "danke"), ("fr", "merci"), ("hu", "köszönöm")] { XCTAssertEqual(meanings.first?.words[code]?.first, word) }
        XCTAssertTrue(meanings.contains { $0.id == prayer }, "Alternate meanings remain selectable")
        XCTAssertEqual(dictionary.translations("gracias", preferred: "es", enabled: enabled, personal: nil, retained: prayer).first?.id, prayer)
        let core = ConversationLexicon.load()
        for (word, code) in [("gracias", "es"), ("danke", "de"), ("merci", "fr"), ("grazie", "it"), ("köszönöm", "hu")] {
            XCTAssertEqual(core.starterMeanings(word, enabled: AMKCore.availableLanguages, preferred: code).first?.0.id, thank)
        }
    }
    // pack-schema.sql already creates the v2 `direct_translations` table (f700303). The fixture word is `simio`,
    // which the bundled dictionary does not know: `mono` became a reviewed bundled default ("monkey", 70576c2b…)
    // and outranks any pack sense, so it can no longer isolate the pack paths under test.
    /// es/de/en/fr packs whose English-sense path maps es `simio` to de `Primat`.
    /// `direct` fills the es pack's v2 table with the given INSERT values; nil drops the table (a v1 pack).
    private func monkeyPacks(_ directory: URL, direct: [String]?) throws -> OfflineDictionary {
        let schema = try String(contentsOf: Bundle(for: AMKCoreTests.self).url(forResource: "pack-schema", withExtension: "sql")!, encoding: .utf8)
        var files: [String: URL] = [:]
        for (code, word) in [("es", "simio"), ("de", "Primat"), ("en", "monkey"), ("fr", "singe")] {
            let path = directory.appendingPathComponent(code + ".sqlite"); files[code] = path
            var db: OpaquePointer?; XCTAssertEqual(sqlite3_open(path.path, &db), SQLITE_OK)
            defer { sqlite3_close(db) }
            var sql = schema + "INSERT INTO senses VALUES('monkey-fixture','primate','noun','en','monkey',0);" +
                "INSERT INTO terms VALUES('monkey-fixture','\(code)','\(word)','\(AMKCore.fold(word))',0,'');"
            if let direct {
                if code == "es" { sql += direct.map { "INSERT INTO direct_translations VALUES(" + $0 + ");" }.joined() }
            } else {
                sql += "DROP TABLE direct_translations;"
            }
            XCTAssertEqual(sqlite3_exec(db, sql, nil, nil, nil), SQLITE_OK)
        }
        let dictionary = OfflineDictionary(packFiles: files); try dictionary.open()
        return dictionary
    }
    func testDirectEdgeWinsOverEnglishPivot() throws {
        let directory = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: directory) }
        let dictionary = try monkeyPacks(directory, direct: [
            "'es','simio','simio','de','Affe','d0000000mono','monkey','noun',0,'X',0.9",
            "'es','simio','simio','en','monkey','d0000000mono','monkey','noun',0,'E',0.9",
            "'es','simio','simio','fr','singe','d0000000mono','monkey','noun',0,'G',0.9"])
        let first = try XCTUnwrap(dictionary.translations("simio", preferred: "es", enabled: ["es", "de", "en", "fr"], personal: nil).first)
        XCTAssertTrue(first.direct)
        XCTAssertEqual(first.source, "es")
        XCTAssertEqual(first.words["de"]?.first, "Affe")
        XCTAssertEqual(first.english, "monkey")
        XCTAssertTrue(first.viaEnglish.isEmpty)
    }
    func testPackWithoutDirectTableKeepsSensePath() throws {
        let directory = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: directory) }
        let meanings = try monkeyPacks(directory, direct: nil).translations("simio", preferred: "es", enabled: ["es", "de", "en", "fr"], personal: nil)
        XCTAssertEqual(meanings.first?.id, "monkey-fixture")
        XCTAssertEqual(meanings.first?.words["de"]?.first, "Primat")
        XCTAssertEqual(meanings.first?.words["fr"]?.first, "singe")
        XCTAssertEqual(meanings.first?.direct, false)
        XCTAssertEqual(meanings.first?.viaEnglish, [], "v1 packs are never labelled")
    }
    func testMixedDirectAndEnglishFallbackIsLabelled() throws {
        let directory = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: directory) }
        // Only es→de is direct; fr and en come from the English sense.
        let dictionary = try monkeyPacks(directory, direct: ["'es','simio','simio','de','Affe','d00000mono02','','noun',0,'X',0.9"])
        let first = try XCTUnwrap(dictionary.translations("simio", preferred: "es", enabled: ["es", "de", "en", "fr"], personal: nil).first)
        XCTAssertTrue(first.direct)
        XCTAssertEqual(first.words["de"]?.first, "Affe")
        XCTAssertEqual(first.words["fr"]?.first, "singe")
        XCTAssertEqual(first.words["en"]?.first, "monkey")
        XCTAssertEqual(first.english, "primate", "Empty direct label falls back to the sense gloss")
        XCTAssertEqual(first.viaEnglish, ["fr"], "X→EN is not a pivot; only fr is labelled")
    }
    func testCompactBundledDirectMapParses() {
        let parsed = OfflineDictionary.parseCompactDirect("de=Affe;en=monkey;fr=singe;bad;=x;it=a=b")
        XCTAssertEqual(parsed.map(\.language), ["de", "en", "fr", "it"])
        XCTAssertEqual(parsed.map(\.word), ["Affe", "monkey", "singe", "a=b"])
        XCTAssertTrue(OfflineDictionary.parseCompactDirect("").isEmpty)
    }
    func testDirectEdgesPreferExactSourceSpelling() throws {
        let path = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".sqlite")
        defer { try? FileManager.default.removeItem(at: path) }
        let schema = try String(contentsOf: Bundle(for: AMKCoreTests.self).url(forResource: "pack-schema", withExtension: "sql")!, encoding: .utf8)
        var db: OpaquePointer?; XCTAssertEqual(sqlite3_open(path.path, &db), SQLITE_OK)
        XCTAssertEqual(sqlite3_exec(db, schema +
            "INSERT INTO direct_translations VALUES('de','weg','weg','en','away','d000000weg01','away','adv',0,'X',0.9);" +
            "INSERT INTO direct_translations VALUES('de','weg','Weg','en','path','d000000Weg01','path','noun',0,'X',0.9);", nil, nil, nil), SQLITE_OK)
        sqlite3_close(db)
        let dictionary = OfflineDictionary(packFiles: ["de": path]); try dictionary.open()
        XCTAssertEqual(dictionary.translations("Weg", preferred: "de", enabled: ["de", "en"], personal: nil).first { $0.direct }?.words["en"]?.first, "path")
        XCTAssertEqual(dictionary.translations("weg", preferred: "de", enabled: ["de", "en"], personal: nil).first { $0.direct }?.words["en"]?.first, "away")
    }
    func testEtymologiesFollowAttestedLemmasAndStopCycles() throws {
        let path = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".sqlite")
        defer { try? FileManager.default.removeItem(at: path) }
        var db: OpaquePointer?; XCTAssertEqual(sqlite3_open(path.path, &db), SQLITE_OK)
        let schema = try String(contentsOf: Bundle(for: AMKCoreTests.self).url(forResource: "pack-schema", withExtension: "sql")!, encoding: .utf8)
        XCTAssertEqual(sqlite3_exec(db, schema + "INSERT INTO inflections VALUES('de','gemalt','gemalt','malen','','','verb'); INSERT INTO etymologies VALUES('de','malen','malen','Attested fixture history.','malen'); INSERT INTO inflections VALUES('de','loop','loop','loop','','','noun');", nil, nil, nil), SQLITE_OK)
        sqlite3_close(db)
        let dictionary = OfflineDictionary(packFiles: ["de": path]); try dictionary.open()
        XCTAssertEqual(dictionary.origins("de", "gemalt").first?.sourceWord, "malen")
        XCTAssertTrue(dictionary.origins("de", "loop").isEmpty)
    }
    func testExpandedOriginsAndStandardTurkishPhoto() {
        for (code, word) in [("de", "Karotte"), ("es", "gracias"), ("tr", "yaçın"), ("hu", "fotó")] {
            let note = DeviceText.originNote(code, word)
            // Notes are written in the 12 interface languages (the note shows in DeviceText.language), not in every
            // keyboard language: Greek, Latin, Chinese, Hindi, Sanskrit and Japanese are keyboard-only.
            for language in DeviceText.strings.keys.sorted() { XCTAssertFalse(note?[language]?.isEmpty ?? true, "\(code):\(word) / \(language)") }
        }
        let photo = ConversationLexicon.load().starterMeanings("fotó", enabled: AMKCore.availableLanguages, preferred: "hu")
        XCTAssertEqual(photo.first?.0.terms["tr"]?.first, "fotoğraf")
    }
    func testEmojiSearchAcrossSupportedLanguages() {
        for query in ["heart", "corazón", "Herz", "cœur", "cuore", "szív", "coração", "kalp"] {
            XCTAssertTrue(EmojiCatalog.search(query).contains { $0.value == "❤️" }, query)
        }
        XCTAssertTrue(EmojiCatalog.search("red heart").contains { $0.value == "❤️" })
        XCTAssertTrue(EmojiCatalog.search("zzzzunknownemoji").isEmpty)
        XCTAssertTrue(EmojiCatalog.search("  ").isEmpty)
    }
    func testHungarianPluralAccusativeKeepsNumberOffline() {
        let lexicon = ConversationLexicon.load()
        for word in ["fotók", "fotókat", "Fotókat"] {
            let matches = lexicon.starterMeanings(word, enabled: ["hu", "es", "en"], preferred: "hu")
            XCTAssertEqual(matches.first?.1, "hu")
            XCTAssertEqual(matches.first?.0.terms["es"]?.first, "fotografías")
            XCTAssertEqual(matches.first?.0.terms["en"]?.first, "photographs")
        }
        XCTAssertNil(ConversationLexicon.nounLemma("unknownkat", code: "hu"))
        XCTAssertNil(ConversationLexicon.nounLemma("fotókat", code: "es"))
        XCTAssertTrue(lexicon.starterMeanings("unknownkat", enabled: ["hu", "es", "en"], preferred: "hu").isEmpty)
        XCTAssertEqual(lexicon.starterMeanings("fotó", enabled: ["hu", "es", "en"], preferred: "hu").first?.0.terms["es"]?.first, "fotografía")
        XCTAssertFalse(OfflineDictionary(packFiles: [:]).origins("hu", "fotókat").isEmpty)
    }
    func testInstalledPacksResolveVerifiedHungarianPluralBeforeTranslation() throws {
        let directory = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: directory) }
        let schemaURL = Bundle(for: AMKCoreTests.self).url(forResource: "pack-schema", withExtension: "sql")!
        let schema = try String(contentsOf: schemaURL, encoding: .utf8)
        var files: [String: URL] = [:]
        for (code, lemma, plural) in [("hu", "fotó", "fotók"), ("es", "fotografía", "fotografías"), ("en", "photograph", "photographs")] {
            let path = directory.appendingPathComponent(code + ".sqlite"); files[code] = path
            var db: OpaquePointer?; XCTAssertEqual(sqlite3_open(path.path, &db), SQLITE_OK)
            defer { sqlite3_close(db) }
            let sql = schema + "INSERT INTO senses VALUES('photo','picture','noun','en','photograph',1);" +
                "INSERT INTO terms(sense_id,language,word,folded,priority,notes) VALUES('photo','\(code)','\(lemma)','\(AMKCore.fold(lemma))',0,'');" +
                "INSERT INTO inflections VALUES('\(code)','\(AMKCore.fold(plural))','\(plural)','\(lemma)','','plural','noun');"
            XCTAssertEqual(sqlite3_exec(db, sql, nil, nil, nil), SQLITE_OK)
        }
        let dictionary = OfflineDictionary(packFiles: files); try dictionary.open()
        let matches = dictionary.translations("fotókat", preferred: "hu", enabled: ["hu", "es", "en"], personal: nil)
        XCTAssertEqual(matches.first?.source, "hu")
        XCTAssertEqual(matches.first?.words["es"]?.first, "fotografías")
        XCTAssertEqual(matches.first?.words["en"]?.first, "photographs")
        XCTAssertTrue(dictionary.translations("unknownkat", preferred: "hu", enabled: ["hu", "es", "en"], personal: nil).isEmpty)
    }
    func testReportedHungarianAdverbHasOfflineEquivalents() {
        let lexicon = ConversationLexicon.load()
        for word in ["általánosan", "Általánosan", "altalanosan"] {
            let meaning = lexicon.starterMeanings(word, enabled: ["hu", "es", "en"], preferred: "hu").first
            XCTAssertEqual(meaning?.1, "hu")
            XCTAssertEqual(meaning?.0.terms["es"]?.first, "generalmente")
            XCTAssertEqual(meaning?.0.terms["en"]?.first, "generally")
            XCTAssertEqual(meaning?.0.id, "10b2bf1820cedc73682f189e")
        }
        XCTAssertFalse(lexicon.starterMeanings("generally", enabled: ["en", "hu"], preferred: "en").filter { $0.0.terms["hu"]?.contains("általánosan") == true }.isEmpty)
        XCTAssertGreaterThan(lexicon.senses.count, 1000)
        XCTAssertFalse(lexicon.starterMeanings("always", enabled: ["en", "es"], preferred: "en").isEmpty)
    }
    func testReportedOriginsNeedNoModelOrManualSetup() {
        for (code, word) in [("hu", "általánosan"), ("es", "Maravilloso"), ("es", "Etimología")] {
            let notes = DeviceText.originNote(code, word)
            for language in ["en", "de", "es", "fr", "it", "hu", "pt", "tr"] {
                XCTAssertFalse(notes?[language]?.isEmpty ?? true)
                XCTAssertNotNil(DictionaryLocalization.immediate("popularly or widely", language: language))
                XCTAssertNotNil(DictionaryLocalization.immediate("wonderful", language: language))
            }
        }
        XCTAssertTrue(DeviceText.originNote("hu", "általánosan")?["es"]?.contains("sufijo") == true)
    }
    func testExactAccentedWordsPrecedeMoreFrequentFoldedMatches() {
        let lexicon = ConversationLexicon.load()
        let candidates = lexicon.starterSuggestions(before: "répa", enabled: AMKCore.availableLanguages)
        let mixed = candidates + [.init(word: "reparar", language: "es", score: 150000), .init(word: "repa", language: "pt", score: 180000)]
        XCTAssertEqual(AMKCore.top(mixed, prefix: "répa").first?.word.lowercased(), "répa")
        XCTAssertEqual(lexicon.starterMeanings("répa", enabled: AMKCore.availableLanguages, preferred: nil).first?.1, "hu")
        XCTAssertEqual(AMKCore.top([.init(word: "über", language: "de", score: 1), .init(word: "uber", language: "en", score: 100000)], prefix: "über").first?.language, "de")
    }
    func testDisplayLanguageFollowsPhonePreferences() {
        XCTAssertEqual(DeviceText.displayLanguage(["es-MX", "de-DE", "en"]), "es")
        XCTAssertEqual(DeviceText.displayLanguage(["hu-HU", "en"]), "hu")
        // P6 item 13: Dutch, Russian, Polish and Czech are UI languages now; Swedish is still unsupported.
        XCTAssertEqual(DeviceText.displayLanguage(["sv-SE", "fr-CA"]), "fr")
        XCTAssertEqual(DeviceText.displayLanguage(["sv-SE"]), "en")
        XCTAssertEqual(DeviceText.displayLanguage(["nl-NL"]), "nl"); XCTAssertEqual(DeviceText.displayLanguage(["ru-RU"]), "ru")
        XCTAssertEqual(DeviceText.displayLanguage(["pl-PL"]), "pl"); XCTAssertEqual(DeviceText.displayLanguage(["cs-CZ"]), "cs")
        XCTAssertNotEqual(DictionaryLocalization.cacheKey("water", language: "es"), DictionaryLocalization.cacheKey("water", language: "de"))
    }
    func testDictionaryPresentationKeepsLocalizedNotesAndUsesOnePendingStatus() {
        XCTAssertEqual(DictionaryLocalization.presentation(["amor", nil, nil, "cariño"], status: "Traduciendo…"),
                       ["amor", "Traduciendo…", "", "cariño"])
        XCTAssertEqual(DictionaryLocalization.presentation(["", nil, nil], status: "No disponible"),
                       ["", "No disponible", ""])
        XCTAssertEqual(DictionaryLocalization.presentation(["love", "affection"], status: "Unused"),
                       ["love", "affection"])
        XCTAssertEqual(DictionaryLocalization.presentation([], status: "Unused"), [])
    }
    func testDictionaryCloudChunksPreserveUnicodeAndRespectGatewayLimit() {
        let text = String(repeating: "𓂀 café 👨‍👩‍👧‍👦 word ", count: 180)
        let chunks = DictionaryLocalization.cloudChunks(text)
        XCTAssertGreaterThan(chunks.count, 1)
        XCTAssertEqual(chunks.joined(), text)
        XCTAssertTrue(chunks.allSatisfy { !$0.isEmpty && $0.unicodeScalars.count <= 1000 })
        XCTAssertEqual(DictionaryLocalization.cloudChunks("short note"), ["short note"])
        XCTAssertEqual(DictionaryLocalization.cloudChunks(""), [])
        XCTAssertEqual(DictionaryLocalization.cloudChunks("note", limit: 0), [])
        let unbroken = String(repeating: "𓂀", count: 2100)
        XCTAssertEqual(DictionaryLocalization.cloudChunks(unbroken).map { $0.unicodeScalars.count }, [1000, 1000, 100])
    }
    func testDictionaryCacheTracksGoogleProvenanceAndClearsItForLocalResults() {
        let original = "Dictionary fixture " + UUID().uuidString
        let key = DictionaryLocalization.cacheKey(original, language: "es")
        let shared = UserDefaults(suiteName: AMKPreferences.appGroup)
        defer {
            for store in [UserDefaults.standard, shared].compactMap({ $0 }) {
                store.removeObject(forKey: DictionaryLocalization.cacheSlotKey(key))
            }
        }
        DictionaryLocalization.remember("Una explicación", original: original, language: "es", google: true)
        XCTAssertEqual(DictionaryLocalization.immediate(original, language: "es"), "Una explicación")
        XCTAssertTrue(DictionaryLocalization.usesGoogle(original: original, language: "es"))
        XCTAssertFalse(DictionaryLocalization.usesGoogle(original: original, language: "en"))
        DictionaryLocalization.remember("Explicación local", original: original, language: "es")
        XCTAssertFalse(DictionaryLocalization.usesGoogle(original: original, language: "es"))
    }
    func testDictionaryCacheEvictsCollisionsAndKeepsAttributionForOversizedNotes() throws {
        let prefix = "Dictionary cache fixture " + UUID().uuidString
        var notes: [String] = []
        for index in 0..<65 { notes.append(prefix + String(index)) }
        let groups = Dictionary(grouping: notes) {
            DictionaryLocalization.cacheSlotKey(DictionaryLocalization.cacheKey($0, language: "es"))
        }
        let group = try XCTUnwrap(groups.first { $0.value.count > 1 })
        let first = group.value[0], second = group.value[1]
        defer { UserDefaults.standard.removeObject(forKey: group.key) }
        DictionaryLocalization.remember("Primera", original: first, language: "es", share: false)
        DictionaryLocalization.remember("Segunda", original: second, language: "es", share: false)
        XCTAssertNil(DictionaryLocalization.immediate(first, language: "es"))
        XCTAssertEqual(DictionaryLocalization.immediate(second, language: "es"), "Segunda")
        let oversized = String(repeating: "á", count: 8_193)
        DictionaryLocalization.remember(oversized, original: second, language: "es", google: true, share: false)
        XCTAssertNil(DictionaryLocalization.immediate(second, language: "es"))
        XCTAssertTrue(DictionaryLocalization.usesGoogle(original: second, language: "es"))
    }
    @MainActor func testDictionaryPanelRebuildSharesRequestAndCachesItsResult() async throws {
        let original = "Shared dictionary request " + UUID().uuidString
        let key = DictionaryLocalization.cacheKey(original, language: "es")
        defer {
            for store in [UserDefaults.standard, UserDefaults(suiteName: AMKPreferences.appGroup)].compactMap({ $0 }) {
                store.removeObject(forKey: DictionaryLocalization.cacheSlotKey(key))
            }
        }
        var calls = 0
        let provider: @MainActor () async throws -> String = {
            calls += 1
            try await Task.sleep(nanoseconds: 20_000_000)
            return "Explicación compartida"
        }
        async let first = DictionaryLocalization.cachedGoogleChunk(original, target: "es", translate: provider)
        async let rebuilt = DictionaryLocalization.cachedGoogleChunk(original, target: "es", translate: provider)
        let results = try await [first, rebuilt]
        XCTAssertEqual(results, ["Explicación compartida", "Explicación compartida"])
        XCTAssertEqual(calls, 1)
        let cached = try await DictionaryLocalization.cachedGoogleChunk(original, target: "es", translate: provider)
        XCTAssertEqual(cached, results[0]); XCTAssertEqual(calls, 1)
        XCTAssertTrue(DictionaryLocalization.usesGoogle(original: original, language: "es"))
    }
    func testNearestKeyUsesDistanceToEdgesIncludingWideSpacebar() {
        let frames = [CGRect(x: 0, y: 0, width: 30, height: 40), CGRect(x: 34, y: 0, width: 30, height: 40), CGRect(x: 0, y: 44, width: 100, height: 40)]
        XCTAssertEqual(KeyboardTouchSurface.nearest(CGPoint(x: 31, y: 20), frames: frames), 0)
        XCTAssertEqual(KeyboardTouchSurface.nearest(CGPoint(x: 33, y: 20), frames: frames), 1)
        XCTAssertEqual(KeyboardTouchSurface.nearest(CGPoint(x: 95, y: 43), frames: frames), 2)
        XCTAssertNil(KeyboardTouchSurface.nearest(.zero, frames: []))
    }

    func testFavoriteSnapshotsSharePersistAndKeepLanguageIdentity() throws {
        let directory = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        let names = (0..<3).map { _ in "amk-favorites-" + UUID().uuidString }
        let local = UserDefaults(suiteName: names[0])!, other = UserDefaults(suiteName: names[1])!, shared = UserDefaults(suiteName: names[2])!
        defer { for name in names { UserDefaults(suiteName: name)?.removePersistentDomain(forName: name) }; try? FileManager.default.removeItem(at: directory) }
        let keyboard = AMKPreferences(local: local, shared: shared, sharedDirectory: directory)
        let app = AMKPreferences(local: other, shared: shared, sharedDirectory: directory)
        let entry = FavoriteWord(word: "Cennet", language: "tr", origin: "Arabic janna via Persian and Ottoman Turkish.", meanings: ["heaven"])
        keyboard.toggleFavorite(entry); app.reload()
        XCTAssertTrue(app.isFavorite("cennet", language: "tr"))
        XCTAssertEqual(app.favorites.first?.origin, entry.origin)
        XCTAssertEqual(app.favorites.first?.meanings, ["heaven"])
        app.toggleFavorite(FavoriteWord(word: "Cennet", language: "en", origin: "different word", meanings: []))
        keyboard.reload(); XCTAssertEqual(keyboard.favorites.count, 2)
        keyboard.toggleFavorite(entry); app.reload()
        XCTAssertFalse(app.isFavorite("CENNET", language: "tr"))
        XCTAssertTrue(app.isFavorite("Cennet", language: "en"))
        XCTAssertEqual(AMKPreferences(local: other, shared: nil).favorites.count, 1)
    }
    func testBundledDictionaryProvidesTranslationsAndLanguageSpecificOrigins() {
        let lexicon = ConversationLexicon.load()
        // The bundled dictionary covers the original eight languages (scripts/build-ios-bundled-dictionary.py, the same
        // assets as Android); the languages added since get their words from downloaded packs.
        for code in ["es", "en", "de", "fr", "it", "hu", "pt", "tr"] {
            let water = lexicon.starterMeanings("water", enabled: AMKCore.availableLanguages, preferred: "en").first?.0
            XCTAssertFalse(water?.terms[code]?.isEmpty ?? true, code)
        }
        XCTAssertEqual(lexicon.starterMeanings("house", enabled: ["en", "tr"], preferred: "en").first?.0.definition, "human abode")
        let dictionary = OfflineDictionary(packFiles: [:])
        XCTAssertTrue(dictionary.origins("tr", "cennet").first?.text.contains("Arabic") == true)
        XCTAssertFalse(dictionary.origins("en", "water").isEmpty)
        XCTAssertNotEqual(dictionary.origins("en", "paradise").first?.text, dictionary.origins("tr", "cennet").first?.text)
    }
    func testSingleLetterFallbackUsesCommonWordsRatherThanPhrases() {
        let lexicon = ConversationLexicon.load()
        let candidates = lexicon.starterSuggestions(before: "n", enabled: AMKCore.availableLanguages)
        let first = AMKCore.top(candidates, prefix: "n")
        XCTAssertEqual(first.count, 3)
        XCTAssertTrue(first.allSatisfy { !$0.word.contains(where: \.isWhitespace) && $0.word.count <= 5 })
        XCTAssertTrue(candidates.contains { $0.word == "no" && $0.language == "en" })
        XCTAssertTrue(candidates.contains { $0.word == "nem" && $0.language == "hu" })
        XCTAssertFalse(candidates.contains { $0.word.lowercased() == "nichts zu danken" })
    }
    func testRecentEmojiPersistDeduplicateAndKeepWholeSequences() {
        let name = "amk-recents-" + UUID().uuidString
        let suite = UserDefaults(suiteName: name)!
        defer { suite.removePersistentDomain(forName: name) }
        let preferences = AMKPreferences(local: suite, shared: nil)
        XCTAssertTrue(preferences.recentEmoji.isEmpty)
        preferences.recordEmoji("😀"); preferences.recordEmoji("👨‍👩‍👧‍👦"); preferences.recordEmoji("😀")
        XCTAssertEqual(preferences.recentEmoji, ["😀", "👨‍👩‍👧‍👦"])
        XCTAssertEqual(AMKPreferences(local: suite, shared: nil).recentEmoji, preferences.recentEmoji)
        preferences.recordEmoji("not an emoji")
        XCTAssertEqual(preferences.recentEmoji.count, 2)
        for entry in EmojiCatalog.groups.joined().prefix(35) { preferences.recordEmoji(entry.value) }
        XCTAssertEqual(preferences.recentEmoji.count, 30)
    }
    func testAppColoursReloadIntoAnAlreadyExistingKeyboardPreferences() throws {
        let directory = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        let names = (0..<3).map { _ in "amk-sharing-" + UUID().uuidString }
        let app = UserDefaults(suiteName: names[0])!, keyboard = UserDefaults(suiteName: names[1])!, shared = UserDefaults(suiteName: names[2])!
        defer { for name in names { UserDefaults(suiteName: name)?.removePersistentDomain(forName: name) }; try? FileManager.default.removeItem(at: directory) }
        let appPreferences = AMKPreferences(local: app, shared: shared, sharedDirectory: directory)
        let keyboardPreferences = AMKPreferences(local: keyboard, shared: shared, sharedDirectory: directory)
        keyboardPreferences.theme = "grey"
        appPreferences.customColors = ["478592", "FFFFFF", "30083F"]; appPreferences.theme = "custom"
        keyboardPreferences.reload()
        XCTAssertEqual(keyboardPreferences.theme, "custom")
        XCTAssertEqual(keyboardPreferences.customColors, ["478592", "FFFFFF", "30083F"])
        // The snapshot still works if the other process's defaults are stale.
        shared.removePersistentDomain(forName: names[2])
        keyboardPreferences.reload()
        XCTAssertEqual(keyboardPreferences.theme, "custom")
        XCTAssertEqual(AMKPreferences(local: keyboard, shared: nil).customColors, ["478592", "FFFFFF", "30083F"])
        keyboardPreferences.theme = "pine"
        appPreferences.reload()
        XCTAssertEqual(appPreferences.themeColors, ["788264", "482800", "F4FAEC"])
    }
    func testNewPresetsReachExistingPaletteLibrariesWithoutDuplicates() throws {
        let name = "amk-palettes-" + UUID().uuidString
        let suite = try XCTUnwrap(UserDefaults(suiteName: name))
        defer { suite.removePersistentDomain(forName: name) }
        let existing = AMKPreferences.NamedPalette(id: "own-pine", name: "Pine", colors: ["113355", "FFFFFF", "446688"])
        suite.set(try JSONEncoder().encode([existing]), forKey: "named-palettes")
        suite.set(true, forKey: "android-starter-palettes")
        let preferences = AMKPreferences(local: suite, shared: nil)
        XCTAssertEqual(preferences.namedPalettes.filter { $0.name == "Pine" }.map(\.id), ["own-pine"])
        XCTAssertEqual(preferences.namedPalettes.first { $0.id == "neonblu" }?.colors, ["000000", "00EAE4", "2A2A46"])
        preferences.namedPalettes.removeAll { $0.id == "neonblu" }
        XCTAssertFalse(preferences.namedPalettes.contains { $0.id == "neonblu" })
    }
    func testPresetUpgradeReplacesOriginalPineWithoutChangingExistingSelection() throws {
        let name = "amk-preset-upgrade-" + UUID().uuidString
        let defaults = try XCTUnwrap(UserDefaults(suiteName: name))
        defer { defaults.removePersistentDomain(forName: name) }
        let pine = AMKPreferences.NamedPalette(id: "pine", name: "Pine", colors: ["718A6D", "402508", "FFFFFF"])
        defaults.set(try JSONEncoder().encode([pine]), forKey: "named-palettes")
        defaults.set(true, forKey: "android-starter-palettes")
        defaults.set(true, forKey: "launch-palette-presets")
        let preferences = AMKPreferences(local: defaults, shared: nil)
        XCTAssertEqual(preferences.theme, "white")
        let palettes = preferences.namedPalettes
        XCTAssertEqual(palettes.first { $0.id == "pine" }?.colors, ["788264", "482800", "F4FAEC"])
        XCTAssertEqual(palettes.first { $0.id == "giza" }?.colors, ["FBF2C0", "B7A34D", "2B423A"])
        XCTAssertEqual(palettes.first { $0.id == "vulkan" }?.colors, ["3E3E3C", "FF5700", "39211D"])
        XCTAssertEqual(palettes.first { $0.id == "dune" }?.colors, ["89826F", "FFFFEF", "C3AF94"])
        preferences.namedPalettes.removeAll { $0.id == "giza" }
        XCTAssertFalse(preferences.namedPalettes.contains { $0.id == "giza" })
    }
    func testDailyRotationResumesAfterManualPaletteSelectionExpires() throws {
        let name = "amk-daily-theme-" + UUID().uuidString
        let defaults = try XCTUnwrap(UserDefaults(suiteName: name))
        defer { defaults.removePersistentDomain(forName: name) }
        let preferences = AMKPreferences(local: defaults, shared: nil)
        XCTAssertFalse(preferences.dailyTheme)
        let manual = AMKPreferences.NamedPalette(id: "test", name: "Test", colors: ["123456", "FFFFFF", "543210"])
        preferences.namedPalettes.append(manual)
        preferences.dailyTheme = true
        let zone = try XCTUnwrap(TimeZone(secondsFromGMT: 3600))
        let date = Date()
        let tomorrow = date.addingTimeInterval(86_400)
        let daily = preferences.activePalette(on: date, timeZone: zone)
        let next = preferences.activePalette(on: tomorrow, timeZone: zone)
        XCTAssertNotEqual(daily.id, next.id)
        preferences.theme = manual.id
        XCTAssertEqual(preferences.activePalette(on: date, timeZone: zone).id, manual.id)
        XCTAssertEqual(preferences.activePalette(on: tomorrow, timeZone: zone).id, next.id)
        preferences.dailyTheme = false
        XCTAssertEqual(preferences.activePalette(on: tomorrow, timeZone: zone).id, manual.id)
    }
    func testForestReachesBuild47LibrariesAndRespectsDeletion() throws {
        let name = "amk-forest-upgrade-" + UUID().uuidString
        let defaults = try XCTUnwrap(UserDefaults(suiteName: name))
        defer { defaults.removePersistentDomain(forName: name) }
        let custom = AMKPreferences.NamedPalette(id: "my-theme", name: "My theme", colors: ["121212", "FFFFFF", "323232"])
        defaults.set(try JSONEncoder().encode([custom]), forKey: "named-palettes")
        for key in ["android-starter-palettes", "launch-palette-presets", "porcelain-palette", "expanded-palette-presets"] {
            defaults.set(true, forKey: key)
        }
        defaults.set(custom.id, forKey: "theme")
        let preferences = AMKPreferences(local: defaults, shared: nil)
        XCTAssertEqual(preferences.activePalette().id, custom.id)
        XCTAssertEqual(preferences.namedPalettes.filter { $0.id == "forest" }.map(\.name), ["Forest"])
        preferences.namedPalettes.removeAll { $0.id == "forest" }
        XCTAssertFalse(AMKPreferences(local: defaults, shared: nil).namedPalettes.contains { $0.id == "forest" })
    }
    /// P6 item 24: pinyin and zhuyin (mirrors tests/ChineseInputTest.java) against the recorded zh-Hans readings.
    /// Owner, 1 Dec 2026: paragraphs naming a never_target slur leave origins and meanings (mirrors tests/SensitiveTermsTest.java).
    func testSensitiveTermsFilter() {
        let slur = SensitiveTerms.neverTarget[0]
        let good = "Coined in reference to the phrase the only good \(slur) is a dead \(slur), a popular saying among white supremacists.\n\n"
            + "From English dialectal, from Middle English *goden, of North Germanic origin."
        XCTAssertTrue(SensitiveTerms.mentions(good))
        XCTAssertEqual(SensitiveTerms.clean(good), "From English dialectal, from Middle English *goden, of North Germanic origin.")
        let genau = "From Middle High German genoue. Compare English niggardly (“stingy”) and niggle."
        XCTAssertFalse(SensitiveTerms.mentions(genau)); XCTAssertEqual(SensitiveTerms.clean(genau), genau)
        XCTAssertFalse(SensitiveTerms.mentions("compare Low German Nigges (Paderbornisch)"))
        for term in SensitiveTerms.neverTarget {
            XCTAssertTrue(SensitiveTerms.mentions("“" + term.uppercased() + "”")); XCTAssertTrue(SensitiveTerms.mentions("the \(term)s said")); XCTAssertTrue(SensitiveTerms.mentions(term + "-lover"))
        }
        XCTAssertEqual(SensitiveTerms.clean("the only good \(slur) is a dead \(slur)"), "")
        XCTAssertEqual(SensitiveTerms.clean("A\n\(slur)\n\nB"), "A\n\nB"); XCTAssertEqual(SensitiveTerms.clean("A\n\n\(slur)\n\nB"), "A\n\nB")
        let shown = MeaningText.choose([["en": "(offensive) A \(slur)."], ["en": "Acting in the way society approves of."]], device: "en", source: "en", words: ["good"])
        XCTAssertEqual(shown.texts, ["Acting in the way society approves of."]); XCTAssertEqual(shown.items, [1])
        XCTAssertTrue(MeaningText.choose([["en": "(offensive) A \(slur)."]], device: "en", source: "en", words: ["good"]).isEmpty)
    }
    /// Which origin note leads, against the real language-packs-v6/en rows (mirrors tests/OriginOrderTest.java).
    func testOriginOrderLeadsWithTheWordsOwnLineage() throws {
        let url = URL(fileURLWithPath: #filePath).deletingLastPathComponent().appendingPathComponent("../../tests/fixtures/en-origins-v6.tsv").standardizedFileURL
        var rows: [String: [OfflineDictionary.Origin]] = [:]
        for line in try String(contentsOf: url, encoding: .utf8).split(whereSeparator: \.isNewline) where !line.hasPrefix("#") {
            let p = line.split(separator: "\t", maxSplits: 2, omittingEmptySubsequences: false).map(String.init)
            let text = p[2].replacingOccurrences(of: "\\n", with: "\n").replacingOccurrences(of: "\\\\", with: "\\")
            rows[p[0], default: []].append(OfflineDictionary.Origin(word: p[1], text: text, sourceWord: p[1]))
        }
        let leads = ["good": "Inherited from Middle English good, from Old English gōd", "mother": "Etymology tree", "hang": "From Middle English hangen", "set": "Etymology tree"]
        for (word, lead) in leads {
            let ordered = OriginOrder.order(Array(try XCTUnwrap(rows[word]).reversed()), typed: word, limit: 4)
            XCTAssertTrue(ordered[0].text.hasPrefix(lead), word + ": " + String(ordered[0].text.prefix(60)))
            XCTAssertEqual(ordered[0].text, OriginOrder.order(rows[word]!, typed: word, limit: 4)[0].text, word)
            XCTAssertTrue(ordered.prefix(2).allSatisfy { OriginOrder.tier($0.text) <= 1 }, word)
        }
        XCTAssertTrue(OriginOrder.order(rows["mother"]!, typed: "mother", limit: 4)[0].text.contains("From Middle English moder, from Old English mōdor"))
        XCTAssertEqual(OriginOrder.tier("Clipping of motherfucker."), 3); XCTAssertEqual(OriginOrder.tier("Morphologically see + -n."), 1)
        XCTAssertEqual(OriginOrder.tier("Borrowed from Coptic"), 2); XCTAssertEqual(OriginOrder.tier("(This etymology is missing or incomplete.)"), 4)
    }
    /// Japanese input (owner, rc43). Mirrors tests/JapaneseInputTest.java.
    func testJapaneseInput() {
        func typed(_ letters: String) -> String { letters.reduce("") { JapaneseInput.type($0, String($1)) } }
        XCTAssertEqual(typed("nihon"), "にほn"); XCTAssertEqual(JapaneseInput.finish(typed("nihon")), "にほん")
        XCTAssertEqual(typed("toukyou"), "とうきょう"); XCTAssertEqual(typed("gakkou"), "がっこう"); XCTAssertEqual(typed("matcha"), "まっちゃ")
        XCTAssertEqual(typed("konnichiha"), "こんにちは"); XCTAssertEqual(typed("kanna"), "かんな"); XCTAssertEqual(typed("konnbanha"), "こんばんは")
        XCTAssertEqual(typed("ky"), "ky"); XCTAssertEqual(typed("ko-hi-"), "こーひー"); XCTAssertEqual(JapaneseInput.finish(typed("konn")), "こん")
        XCTAssertEqual(JapaneseInput.searchKey("とうきょう"), "toukyou"); XCTAssertEqual(JapaneseInput.searchKey("まっちゃ"), "matcha")
        XCTAssertEqual(JapaneseInput.searchKey("げんいん"), "genin"); XCTAssertEqual(JapaneseInput.searchKey("ニホン"), "nihon"); XCTAssertEqual(JapaneseInput.searchKey("こーひー"), "koohii")
        XCTAssertEqual(JapaneseInput.flick("か", .left), "き"); XCTAssertEqual(JapaneseInput.flick("か", .down), "こ"); XCTAssertEqual(JapaneseInput.flick("わ", .up), "ん")
        XCTAssertEqual(JapaneseInput.direction(dx: -30, dy: 5, threshold: 18), .left); XCTAssertEqual(JapaneseInput.direction(dx: 2, dy: 3, threshold: 18), .tap)
        XCTAssertEqual(JapaneseInput.modify("は"), "ば"); XCTAssertEqual(JapaneseInput.modify("ば"), "ぱ"); XCTAssertEqual(JapaneseInput.modify("つ"), "っ"); XCTAssertEqual(JapaneseInput.modify("きよ"), "きょ")
        XCTAssertEqual(JapaneseInput.punctuation(","), "、"); XCTAssertEqual(JapaneseInput.punctuation("."), "。")
        XCTAssertTrue(Set(["、", "。", "「", "」", "ー"]).isSubset(of: Set(JapaneseInput.variants("."))))
        let readings: ChineseInput.Readings = { key, _, _ in
            let table: [String: [ChineseInput.Entry]] = ["kyou": [.init(word: "今日", reading: "kyou", rank: 2_000), .init(word: "京", reading: "kyou", rank: 1_001_000)], "toukyou": [.init(word: "東京", reading: "toukyou", rank: 2_000)]]
            return table[key] ?? []
        }
        XCTAssertEqual(JapaneseInput.candidates("きょう", readings: readings, limit: 10).map(\.text).prefix(4), ["今日", "京", "きょう", "キョウ"])
        XCTAssertEqual(JapaneseInput.sentence("きょうはとうきょう", readings: readings)?.text, "今日は東京")
        XCTAssertEqual(JapaneseInput.candidates("ありがとう", readings: { _, _, _ in [] }, limit: 10).map(\.text), ["ありがとう", "アリガトウ"])
        // v8 (P4): kana-reading rows and frequency ranks; letters still being typed use the romaji key.
        XCTAssertEqual(JapaneseInput.lookupKey("きょう", kanaKeys: true), "きょう"); XCTAssertEqual(JapaneseInput.lookupKey("きょう", kanaKeys: false), "kyou")
        XCTAssertEqual(JapaneseInput.lookupKey("にほn", kanaKeys: true), "nihon"); XCTAssertEqual(JapaneseInput.rank("京", packRank: 900, proxy: 5, frequency: true), 900)
        let v8: ChineseInput.Readings = { key, _, _ in key == "きょう" ? [.init(word: "今日", reading: "きょう", rank: 40), .init(word: "京", reading: "きょう", rank: 900)] : [] }
        // P4's v8 kana search key: the 12 kana_search vectors (tests/fixtures/kana-search-v8.tsv).
        let kanaSearch: [(String, String)] = [("かんじ", "かんじ"), ("カンジ", "かんじ"), ("ｶﾝｼﾞ", "かんじ"), ("コーヒー", "こーひー"), ("ガッコウ", "がっこう"), ("ヴァイオリン", "ゔぁいおりん"), ("ッ", "っ"), ("ヽ", "ゝ"), ("ヾ", "ゞ"), ("ヷ", "ヷ"), ("きょう", "きょう"), ("キョウ", "きょう")]
        XCTAssertEqual(kanaSearch.count, 12)
        for (typed, key) in kanaSearch { XCTAssertEqual(JapaneseInput.kanaSearch(typed), key, typed); XCTAssertEqual(JapaneseInput.lookupKey(typed, kanaKeys: true), key, typed) }
        let kanji: ChineseInput.Readings = { key, _, _ in key == "かんじ" ? [.init(word: "漢字", reading: "かんじ", rank: 1), .init(word: "感じ", reading: "かんじ", rank: 2)] : [] }
        for typed in ["かんじ", "カンジ", "ｶﾝｼﾞ"] { XCTAssertEqual(Array(JapaneseInput.candidates(typed, readings: kanji, limit: 10, kanaKeys: true).map(\.text).prefix(2)), ["漢字", "感じ"], typed) }
        XCTAssertEqual(JapaneseInput.candidates("きょう", readings: v8, limit: 10, kanaKeys: true).first?.text, "今日")
        XCTAssertEqual(KeyboardAppearance.alphabets(["ja"]), ["kana", "romaji"]);XCTAssertEqual(KeyboardAppearance.alphabets(["en", "ja"]), ["latin", "kana", "romaji"])
        XCTAssertEqual(KeyboardAppearance.letterRows("QWERTY", alphabet: "kana", scriptKey: true).first, ["あ", "か", "さ", "⌫"])
        XCTAssertTrue(AMKCore.availableLanguages.contains("ja"))
    }
    /// Spelling before fold (language-packs-v9): the shared docs/form-lemma-order-vectors.json, read in place, run through
    /// SpellingBeforeFold the way OfflineDictionary uses it. Mirrors tests/FormLemmaOrderTest.java.
    func testSpellingBeforeFoldVectors() throws {
        let url = URL(fileURLWithPath: #filePath).deletingLastPathComponent().appendingPathComponent("../../docs/form-lemma-order-vectors.json").standardizedFileURL
        let json = try XCTUnwrap(JSONSerialization.jsonObject(with: Data(contentsOf: url)) as? [String: Any])
        let inflections = try XCTUnwrap(json["inflections"] as? [[String: Any]]), direct = try XCTUnwrap(json["direct_translations"] as? [[String: Any]])
        func s(_ row: [String: Any], _ key: String) -> String { row[key] as? String ?? "" }
        func forms(_ language: String, _ typed: String) -> [(word: String, lemma: String)] {
            inflections.filter { s($0, "language") == language && s($0, "folded") == AMKCore.fold(typed) }.map { (word: s($0, "word"), lemma: s($0, "lemma")) }
        }
        /// OfflineDictionary.directEdges for one target: the fold's rows, then contract (2).
        func rows(_ language: String, _ word: String, _ target: String, fold: Bool) -> [String] {
            let all = direct.filter { s($0, "src_lang") == language && s($0, "src_folded") == AMKCore.fold(word) }
            let isSource = all.contains { SpellingBeforeFold.same(s($0, "src_word"), word) }
            let found = all.filter { s($0, "tgt_lang") == target }.sorted { (s($0, "src_word") == word ? 0 : 1) < (s($1, "src_word") == word ? 0 : 1) }
            return SpellingBeforeFold.directRows(found, spelling: { s($0, "src_word") }, word: word, isSource: isSource, fold: fold).map { s($0, "tgt_word") }
        }
        let cases = try XCTUnwrap(json["cases"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(cases.count, 7)
        for c in cases {
            let typed = s(c, "typed")
            XCTAssertEqual(SpellingBeforeFold.lemmas(forms(s(c, "language"), typed), typed: typed, fold: SpellingBeforeFold.canFold(typed)), c["lemmas"] as? [String], typed)
        }
        let directCases = try XCTUnwrap(json["direct_cases"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(directCases.count, 7)
        for c in directCases {
            let language = s(c, "language"), typed = s(c, "typed"), target = s(c, "target"), fold = SpellingBeforeFold.canFold(typed)
            // As DirectTranslations.lookup: the typed word's own rows; else the first of its lemmas with rows.
            var words = rows(language, typed, target, fold: fold)
            if words.isEmpty {
                for lemma in SpellingBeforeFold.lemmas(forms(language, typed), typed: typed, fold: fold) {
                    let found = rows(language, lemma, target, fold: true)
                    if !found.isEmpty { words = found; break }
                }
            }
            XCTAssertEqual(words, c["targets"] as? [String], "\(typed) → \(target)")
        }
        XCTAssertTrue(SpellingBeforeFold.canFold("ano")); XCTAssertFalse(SpellingBeforeFold.canFold("anó"))
        XCTAssertEqual(SpellingBeforeFold.own(["año"], spelling: { $0 }, word: "anó", fold: false), [])
    }
    /// The owner's word-translation report (3 Dec 2026). Mirrors tests/WordTranslationFixesTest.java.
    func testWordTranslationFixes() {
        XCTAssertNil(MachineTranslation.usable(original: "semennyit", input: "semennyit", result: "semennyit"))
        XCTAssertNil(MachineTranslation.usable(original: "semennyit", input: "semennyit", result: " Semennyit. "))
        XCTAssertNil(MachineTranslation.usable(original: "Lenni", input: "lenni", result: "lénni"))
        XCTAssertNil(MachineTranslation.usable(original: "x", input: "x", result: nil)); XCTAssertNil(MachineTranslation.usable(original: "你好", input: "你好", result: "你好"))
        XCTAssertEqual(MachineTranslation.usable(original: "lenni", input: "lenni", result: " sein "), "sein")
        func candidates(_ prefix: String, _ detected: String?, _ rows: [(String, String, Int, Int)]) -> [AMKCore.Candidate] {
            rows.map { AMKCore.Candidate(word: $0.0, language: $0.1, score: AMKCore.score(word: $0.0, token: prefix, rank: $0.2, context: $0.3, detected: $0.1 == detected), nativeSpelling: false, rank: $0.2) }
        }
        let lenni = [("lenni", "de", 86390, 0), ("lenne", "de", 120000, 0), ("lenni", "hu", 198, 2), ("lenne", "hu", 900, 2)]
        for detected in ["hu", "de", nil] as [String?] {
            XCTAssertEqual(AMKCore.top(candidates("lenn", detected, lenni), prefix: "lenn").first { $0.word == "lenni" }?.language, "hu", String(describing: detected))
        }
        let kind = [("kind", "de", 300, 0), ("kind", "en", 500, 0)]
        XCTAssertEqual(AMKCore.top(candidates("kin", "en", kind), prefix: "kin").first { $0.word == "kind" }?.language, "en")
        XCTAssertEqual(AMKCore.tier(198), 2); XCTAssertEqual(AMKCore.tier(-1), 1); XCTAssertEqual(AMKCore.tier(LanguageDetector.knownRank), 0)
    }
    /// rc44 feedback (owner, 1 Dec 2026): many undo steps. Mirrors tests/Rc44FeedbackTest.java.
    /// rc46 (owner, 3 Dec 2026): the Owl always there; with no phrase a tap does nothing. Mirrors Rc46FeedbackTest.java.
    /// The phone warning's arrow (owner, 3–4 Dec 2026): to the side while collapsed, down when open. Mirrors UpdateButtonTest.java.
    func testWarningDisclosure() {
        let warning = Disclosure()
        XCTAssertFalse(warning.expanded); XCTAssertEqual(warning.arrow, "▸"); XCTAssertEqual(warning.state, "Collapsed"); XCTAssertEqual(warning.action, "Show details")
        warning.toggle()
        XCTAssertTrue(warning.expanded); XCTAssertEqual(warning.arrow, "▾"); XCTAssertEqual(warning.state, "Expanded"); XCTAssertEqual(warning.action, "Hide details")
        warning.toggle(); XCTAssertFalse(warning.expanded)
    }
    /// rc49 (owner, 4 Dec 2026): a tap on the blank part of a meanings or etymology text goes back; a tap on a word stays.
    func testRc49BlankTapInDetailText() {
        let text = UITextView(frame: CGRect(x: 0, y: 0, width: 300, height: 200))
        text.font = .systemFont(ofSize: 15); text.isEditable = false; text.isSelectable = false; text.text = "Hello"
        text.layoutIfNeeded()
        let first = text.firstRect(for: text.textRange(from: text.beginningOfDocument, to: text.endOfDocument)!)
        XCTAssertTrue(KeyboardDetailsTap.touchesText(text, at: CGPoint(x: first.midX, y: first.midY)), "on the word")
        XCTAssertFalse(KeyboardDetailsTap.touchesText(text, at: CGPoint(x: 250, y: 160)), "blank space under the text")
        text.text = ""
        XCTAssertFalse(KeyboardDetailsTap.touchesText(text, at: CGPoint(x: 10, y: 10)), "an empty text")
    }
    func testRc46Owl() {
        XCTAssertTrue(OwlButton.shown(typingSurface: true)); XCTAssertFalse(OwlButton.shown(typingSurface: false))
        XCTAssertEqual(OwlButton.tap(phraseMode: false, hasPhrase: false), .nothing)
        XCTAssertEqual(OwlButton.tap(phraseMode: false, hasPhrase: false, allowed: false), .nothing)
        XCTAssertEqual(OwlButton.tap(phraseMode: false, hasPhrase: true, allowed: false), .nothing)
        XCTAssertEqual(OwlButton.tap(phraseMode: false, hasPhrase: true), .open)
        XCTAssertEqual(OwlButton.tap(phraseMode: true, hasPhrase: false), .close)
    }
    /// rc45 word erase (owner, 3 Dec 2026): reads docs/word-erase-vectors.json in place, as Rc45FeedbackTest.java does.
    func testWordEraseVectors() throws {
        let url = URL(fileURLWithPath: #filePath).deletingLastPathComponent().appendingPathComponent("../../docs/word-erase-vectors.json")
        let json = try XCTUnwrap(JSONSerialization.jsonObject(with: Data(contentsOf: url)) as? [String: Any])
        let cursor = try XCTUnwrap(json["cursor"] as? String), cases = try XCTUnwrap(json["cases"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(cases.count, 20)
        for c in cases {
            let name = c["name"] as? String ?? "", text = c["text"] as? String ?? "", steps = c["steps"] as? [String] ?? []
            let parts = text.components(separatedBy: cursor); XCTAssertEqual(parts.count, 2, name)
            var before = parts[0], after = parts[1]
            if let selected = c["selected"] as? String { XCTAssertFalse(WordErase.available(before: before, after: after, selected: selected), name); continue }
            for step in steps {
                XCTAssertTrue(WordErase.available(before: before, after: after), name)
                (before, after) = WordErase.apply(before: before, after: after)
                XCTAssertEqual(before + cursor + after, step, name)
            }
            XCTAssertFalse(WordErase.available(before: before, after: after), name + ": hidden at the end")
        }
    }
    /// rc45 (e): a translation or a pick is reverted first; further taps go word by word. Mirrors Rc45FeedbackTest.java.
    func testRc45Feedback() {
        enum Step { case word(EditingState), phrase(original: String, translation: String) }
        var history = UndoHistory<Step>(), before = "hola mundo"
        func valid(_ step: Step) -> Bool {
            switch step { case .word(let m): return m.matches(before: before, after: ""); case .phrase(_, let t): return before == t }
        }
        func translate(_ t: String) { history.push(.phrase(original: before, translation: t)); before = t }
        func pick(_ typed: String, _ picked: String) {
            let context = String(before.dropLast(typed.count)); var m = EditingState(); m.remember(context: context, after: "", inserted: picked, original: typed)
            history.push(.word(m)); before = context + picked
        }
        func arrow() -> Bool { history.check(valid) || WordErase.available(before: before, after: "") }
        func tap() {
            _ = history.check(valid)
            guard let step = history.pop() else { before = WordErase.apply(before: before, after: "").before; return }
            switch step { case .word(let m): before = String(before.dropLast(m.deleteCount)) + m.restore; case .phrase(let original, _): before = original }
        }
        translate("hello world"); XCTAssertTrue(arrow())
        tap(); XCTAssertEqual(before, "hola mundo")
        tap(); XCTAssertEqual(before, "hola")
        tap(); XCTAssertEqual(before, ""); XCTAssertFalse(arrow())
        before = "teh cat"; pick("cat", "dog ")
        tap(); XCTAssertEqual(before, "teh cat")
        tap(); XCTAssertEqual(before, "teh")
        before = "teh cat"; pick("cat", "dog "); before += "ru"
        tap(); XCTAssertEqual(before, "teh dog"); XCTAssertTrue(history.isEmpty)
    }
    func testRc44Feedback() {
        // A field changed only by the keyboard's steps: picks as EditingState, translations as whole-draft swaps.
        enum Step { case word(EditingState), phrase(original: String, translation: String) }
        var history = UndoHistory<Step>(), before = "hola mundo"
        func valid(_ step: Step) -> Bool {
            switch step { case .word(let m): return m.matches(before: before, after: ""); case .phrase(_, let t): return before == t }
        }
        func translate(_ t: String) { history.push(.phrase(original: before, translation: t)); before = t }
        func pick(_ typed: String, _ picked: String) {
            let context = String(before.dropLast(typed.count)); var m = EditingState(); m.remember(context: context, after: "", inserted: picked, original: typed)
            history.push(.word(m)); before = context + picked
        }
        func undo() -> Bool {
            guard history.check(valid), let step = history.pop() else { return false }
            switch step { case .word(let m): before = String(before.dropLast(m.deleteCount)) + m.restore; case .phrase(let original, _): before = original }
            return true
        }
        translate("hello world"); pick("world", "World "); translate("Hallo Welt ")
        XCTAssertEqual(history.count, 3)
        XCTAssertTrue(undo()); XCTAssertEqual(before, "hello World ")
        XCTAssertTrue(undo()); XCTAssertEqual(before, "hello world")
        XCTAssertTrue(undo()); XCTAssertEqual(before, "hola mundo")
        XCTAssertFalse(undo()); XCTAssertTrue(history.isEmpty)
        translate("hello world"); before += "x"; XCTAssertFalse(history.check(valid)); XCTAssertTrue(history.isEmpty)
        var bounded = UndoHistory<Int>(); for i in 0..<25 { bounded.push(i) }
        XCTAssertEqual(bounded.count, 20); XCTAssertEqual(bounded.peek, 24)
        var old = EditingState(); old.remember(context: "a ", after: "", inserted: "hello", original: "helo", now: 0)
        XCTAssertTrue(old.matches(before: "a hello", after: "")); XCTAssertFalse(old.valid(before: "a hello", after: "", now: 60))
    }
    /// rc43 feedback (owner, 1 Dec 2026). Mirrors tests/Rc43FeedbackTest.java.
    func testRc43Feedback() {
        // 2. The Owl stays after a phrase is translated into a script without spaces.
        for translated in ["你好，世界", "这是一个测试", "こんにちは世界", "नमस्ते दुनिया", "Привет мир"] {
            let words = translated.split { !AMKCore.isLetter($0) && $0 != "'" && $0 != "’" }.filter { $0.contains(where: AMKCore.isLetter) }.map(String.init)
            XCTAssertTrue(PhraseEditing.phraseLike(words), translated)
        }
        XCTAssertFalse(PhraseEditing.phraseLike(["hello"])); XCTAssertFalse(PhraseEditing.phraseLike(["你"])); XCTAssertFalse(PhraseEditing.phraseLike([]))
        // 3. One arrow: it undoes the latest change only.
        // 3. rc44 made the one arrow a history of many steps (testRc44Feedback).
        var one = UndoHistory<String>(); one.push("pick"); XCTAssertEqual(one.pop(), "pick"); XCTAssertNil(one.pop())
    }
    /// Hindi and Sanskrit on the Devanagari keyboard (owner, 1 Dec 2026). Mirrors tests/DevanagariTest.java.
    func testDevanagariKeyboard() {
        func type(_ keys: [String]) -> String {
            keys.reduce("") { text, key in let e = Devanagari.compose(before: text, key); return String(text.unicodeScalars.dropLast(e.delete).map(Character.init)) + e.text }
        }
        XCTAssertEqual(Devanagari.rows.map { $0.unicodeScalars.count }, [11, 11, 8])
        XCTAssertEqual(Devanagari.shiftRows.map { $0.unicodeScalars.count }, [11, 11, 8])
        XCTAssertEqual(Devanagari.shifted("ा"), "आ"); XCTAssertEqual(Devanagari.shifted("क"), "ख"); XCTAssertEqual(Devanagari.shifted("ल"), "ळ"); XCTAssertEqual(Devanagari.shifted("ृ"), "ऋ")
        XCTAssertTrue(Devanagari.key("्") && Devanagari.key("।") && !Devanagari.key("a") && !Devanagari.key("क्ष"))
        let rows = KeyboardAppearance.letterRows("QWERTY", alphabet: "devanagari", scriptKey: true)
        XCTAssertEqual(rows[0].joined(), Devanagari.rows[0]); XCTAssertEqual(rows[2].first, "⇧"); XCTAssertEqual(rows[2].last, "⌫"); XCTAssertEqual(rows[2].count, 10)
        XCTAssertTrue(rows[3].contains("।")); XCTAssertFalse(KeyboardAppearance.letterRows("QWERTY", alphabet: "latin", scriptKey: true)[3].contains("।"))
        XCTAssertEqual(KeyboardAppearance.alphabetLabel("devanagari"), "अआ"); XCTAssertEqual(KeyboardAppearance.alphabetName("devanagari"), "Devanagari letters")
        // Long-press: nukta forms, conjuncts, digits, danda, ॐ; Sanskrit marks only with Sanskrit on.
        XCTAssertEqual(Devanagari.variants("क", sanskrit: false), ["क\u{093C}", "क्ष", "क्र"]); XCTAssertEqual(Devanagari.variants("ग", sanskrit: false), ["८", "ग\u{093C}"])
        XCTAssertEqual(Devanagari.variants("।", sanskrit: false), ["॥", "ॐ", "."]); XCTAssertTrue(Devanagari.variants("।", sanskrit: true).contains("ऽ"))
        XCTAssertEqual(Devanagari.variants("्", sanskrit: true), ["\u{0951}", "\u{0952}"]); XCTAssertTrue(Devanagari.variants("्", sanskrit: false).isEmpty)
        XCTAssertTrue(Devanagari.variants("ऋ", sanskrit: true).contains("ॠ")); XCTAssertEqual(Devanagari.variants("3", sanskrit: false), ["३"])
        // Composition: vowel signs join consonants; alone they are the independent vowel; अ + ा is आ.
        XCTAssertEqual(type(["न", "म", "स", "्", "त", "े"]), "नमस्ते"); XCTAssertEqual(type(["ि", "क"]), "इक"); XCTAssertEqual(type(["अ", "ा"]), "आ"); XCTAssertEqual(type(["क", "ृ"]), "कृ")
        XCTAssertEqual(Devanagari.compose(before: "घर ", "ो"), Devanagari.Edit(delete: 0, text: "ओ"))
        XCTAssertTrue(SuggestionEditing.closingPunctuation("।")); XCTAssertTrue(WordLearner.isSeparator("।")); XCTAssertTrue(AMKCore.isLetter("ि"))
        // Alphabets: Devanagari for Hindi and Sanskrit; romanized input stays on the Latin letters.
        XCTAssertEqual(KeyboardAppearance.alphabets(["hi"]), ["devanagari", "latin"]); XCTAssertEqual(KeyboardAppearance.alphabets(["en", "hi", "sa"]), ["latin", "devanagari"])
        XCTAssertEqual(KeyboardAppearance.alphabets(["ru"]), ["cyrillic"]); XCTAssertEqual(KeyboardAppearance.alphabets(["hi", "ru"]), ["devanagari", "cyrillic", "latin"])
        // Detection and Sanskrit as a language.
        XCTAssertEqual(Devanagari.language("नमस्ते", enabled: ["en", "hi", "sa"]) { _, _ in nil }, "hi")
        XCTAssertEqual(Devanagari.language("सोऽहम्", enabled: ["en", "hi", "sa"]) { _, _ in nil }, "sa")
        XCTAssertEqual(LanguageDetector.phrase("नमस्ते।"), "नमस्ते ")
        XCTAssertEqual(LanguageDetector.recentWords("यह अच्छा है। नमस्ते दोस्त "), ["नमस्ते", "दोस्त"])
        XCTAssertTrue(AMKCore.availableLanguages.contains("sa") && AMKCore.languages.contains("sa")); XCTAssertEqual(AMKCore.languageName("sa"), "Sanskrit")
        XCTAssertTrue(LanguagePacks.offered("sa")); XCTAssertTrue(AMKCore.keyboardOnly("sa")); XCTAssertFalse(LanguagePacks.shouldAutoDownload("sa"))
        XCTAssertTrue(OnlinePhraseTranslation.usesCloud(source: "sa", target: "en"))
        XCTAssertNotNil((DeviceText.strings["es"] as? [String: String])?[Devanagari.onDeviceMessage])
        XCTAssertNotNil((DeviceText.strings["es"] as? [String: String])?[LanguagePacks.keyboardOnlyStatus])
    }
    /// The owner's rc41 feedback (mirrors tests/Rc41FeedbackTest.java).
    /// language-packs-v7 origins (owner, 1 Dec 2026). Mirrors tests/OriginEditionsTest.java.
    func testV7OriginEditions() {
        XCTAssertEqual(OriginEditions.sha(""), "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855")
        let hash = OriginEditions.sha("Del latín rosa.")
        XCTAssertTrue(OriginEditions.names(String(hash.prefix(16)).uppercased(), hash)); XCTAssertFalse(OriginEditions.names(String(hash.prefix(7)), hash))
        // P4's published key: text_hash, the first 16 hex digits; NULL position reads as -1 (unknown).
        XCTAssertEqual(OriginEditions.textHash("Del latín rosa."), String(hash.prefix(16)))
        let editions = OriginEditions.rows([[OriginEditions.textHash("Del latín rosa."), "es", "0"], [OriginEditions.textHash("From Latin rosa."), "en", "-1"]])
        XCTAssertEqual(OriginEditions.position(editions, text: "Del latín rosa."), 0); XCTAssertNil(OriginEditions.position(editions, text: "From Latin rosa."))
        // Inside an edition, page position leads; rows without one keep the lineage order after them.
        let placed: [(String, String?, Int?)] = [("en b", "en", 2), ("es x", "es", nil), ("en a", "en", 0), ("en none", "en", nil), ("es y", "es", 1)]
        XCTAssertEqual(OriginEditions.byEdition(placed, edition: { $0.1 }, position: { $0.2 }, ui: "es").map(\.0), ["es y", "es x", "en a", "en b", "en none"])
        XCTAssertEqual(OriginEditions.edition(editions, text: "Del latín rosa."), "es"); XCTAssertEqual(OriginEditions.edition(editions, text: "From Latin rosa."), "en")
        XCTAssertNil(OriginEditions.edition([], text: "Del latín rosa."))
        let lineage: [(String, String?)] = [("en tree", "en"), ("fr note", "fr"), ("es first", "es"), ("en inherited", "en"), ("de note", "de"), ("es second", "es")]
        XCTAssertEqual(OriginEditions.byEdition(lineage, edition: { $0.1 }, ui: "es").map(\.0), ["es first", "es second", "en tree", "en inherited", "fr note", "de note"])
        XCTAssertEqual(OriginEditions.byEdition(lineage, edition: { $0.1 }, ui: "hu").map(\.0), ["en tree", "en inherited", "fr note", "es first", "es second", "de note"])
        // v6: no editions, so OriginOrder's order is kept exactly.
        let v6: [(String, String?)] = [("Etymology tree", nil), ("From Old English", nil), ("Coined", nil)]
        XCTAssertEqual(OriginEditions.byEdition(v6, edition: { $0.1 }, ui: "fr").map(\.0), v6.map(\.0))
        XCTAssertEqual(OriginEditions.sourceHosts(["es", "en", "es"]), "es.wiktionary.org, en.wiktionary.org")
        XCTAssertNil(OriginEditions.sourceHosts(["en", nil, ""]))
        XCTAssertTrue(OriginEditions.showNames("Rosa", commonOrigins: true)); XCTAssertTrue(OriginEditions.showNames("madrid", commonOrigins: false))
        XCTAssertFalse(OriginEditions.showNames("rosa", commonOrigins: true)); XCTAssertTrue(OriginEditions.showNames("Москва", commonOrigins: true))
        XCTAssertEqual(OriginEditions.kindLabel("Given-Name"), "Given name"); XCTAssertEqual(OriginEditions.kindLabel("city"), "City"); XCTAssertEqual(OriginEditions.kindLabel(nil), "Name")
    }
    /// rc42 (owner, 1 Dec 2026): Chinese as the Owl's source and Chinese words' translations. Mirrors tests/Rc42FeedbackTest.java.
    func testChineseSourceAndWords() {
        let ranks: [String: Int] = ["zh-Hans:这": 13, "zh-Hans:个": 47, "zh-Hans:世界": 168, "zh-Hans:你好": 8941, "zh-Hans:世": 900, "zh-Hans:界": 950,
                                    "zh-Hant:這": 13, "zh-Hant:個": 47, "zh-Hant:世界": 168, "zh-Hant:你好": 8939, "zh-Hant:世": 900, "zh-Hant:界": 950, "en:hello": 300, "en:world": 200]
        let rank: (String, String) -> Int? = { ranks[$0 + ":" + $1] }
        func detect(_ text: String, _ enabled: [String]) -> String? { LanguageDetector.detect(LanguageDetector.phrase(text), enabled: enabled, rank: rank) }
        XCTAssertEqual(detect("你好世界", ["en", "zh-Hans"]), "zh-Hans")
        XCTAssertEqual(detect("你好世界", ["en", "zh-Hant"]), "zh-Hant")
        XCTAssertEqual(detect("这个世界", ["en", "zh-Hans", "zh-Hant"]), "zh-Hans")
        XCTAssertEqual(detect("這個世界", ["en", "zh-Hant", "zh-Hans"]), "zh-Hant")
        XCTAssertEqual(detect("hello world. 你好世界！", ["en", "zh-Hans"]), "zh-Hans")
        XCTAssertEqual(detect("世界のこんにちは", ["ja", "zh-Hans"]), "ja")
        XCTAssertNil(detect("你好世界", ["en", "es"]))
        XCTAssertEqual(detect("hello world", ["en", "zh-Hans"]), "en")
        XCTAssertEqual(LanguageDetector.phrase("你好世界。"), "你好世界 ")
        // NLLanguageRecognizer's "zh-Hans" used to become "zh", no AMK language, so the Owl took Chinese for English.
        let available = AMKCore.availableLanguages
        XCTAssertEqual(HanText.recognized("zh-Hans", enabled: ["en", "zh-Hans"], available: available), "zh-Hans")
        XCTAssertEqual(HanText.recognized("zh-Hant", enabled: ["en", "zh-Hant"], available: available), "zh-Hant")
        XCTAssertEqual(HanText.recognized("zh-Hans", enabled: ["en", "zh-Hant"], available: available), "zh-Hant")
        XCTAssertEqual(HanText.recognized("es", enabled: ["es"], available: available), "es")
        XCTAssertNil(HanText.recognized("ko", enabled: ["es"], available: available))
        let direct = OwlTargets.direct(["en", "zh-Hans"], detected: HanText.recognized("zh-Hans", enabled: ["en", "zh-Hans"], available: available), keyboard: "en")
        XCTAssertEqual(direct?.source, "zh-Hans"); XCTAssertEqual(direct?.target, "en")
        let known: (String) -> Bool = { ranks["zh-Hans:" + $0] != nil }
        XCTAssertEqual(HanText.lastWord("我说你好世界", known: known), "世界")
        XCTAssertEqual(HanText.lastWord("你好", known: known), "你好")
        XCTAssertEqual(HanText.lastWord("我说龘", known: known), "龘")
        XCTAssertEqual(HanText.lastWord("hello", known: known), "hello")
        XCTAssertEqual(HanText.lastWord("一二三四五六七八", known: { $0 == "二三四五六七八" }), "八")
        XCTAssertEqual(HanText.englishGloss("to thank; thanks; thank you"), "thank")
        XCTAssertEqual(HanText.englishGloss("of; ~'s (possessive particle); (used after an attribute)"), "of")
        XCTAssertEqual(HanText.englishGloss("variant of 是[shi4]"), "")
        XCTAssertEqual(HanText.englishGloss("(bound form) a taxi; a cab (abbr. for 的士[di1 shi4])"), "a taxi")
        // The Owl's abbreviations and the speaker reading the whole field.
        XCTAssertEqual(OwlTargets.label("zh-Hans"), "简"); XCTAssertEqual(OwlTargets.label("zh-Hant"), "繁"); XCTAssertEqual(OwlTargets.label("es"), "ES")
        XCTAssertEqual(SpeechText.field("Hola ", "querido", " amigo."), "Hola querido amigo.")
        XCTAssertTrue(SpeechText.showSpeaker(translation: false, field: "Hola")); XCTAssertFalse(SpeechText.showSpeaker(translation: false, field: " \n "))
        XCTAssertEqual(SpeechText.maxLength, 4000)
    }
    /// Owner, 1 Dec 2026: the iOS tutorial plays Android's script with the signature phrase (tests/fixtures/tutorial-timeline.json).
    func testTutorialTimelineMatchesAndroid() throws {
        let url = URL(fileURLWithPath: #filePath).deletingLastPathComponent().appendingPathComponent("../../tests/fixtures/tutorial-timeline.json").standardizedFileURL
        let fixture = try XCTUnwrap(JSONSerialization.jsonObject(with: Data(contentsOf: url)) as? [String: Any])
        XCTAssertEqual(fixture["phrase"] as? String, TutorialTimeline.phrase); XCTAssertEqual(TutorialTimeline.phrase, "Every word opens a new world")
        XCTAssertEqual(fixture["word"] as? String, TutorialTimeline.word); XCTAssertEqual(fixture["end"] as? Int, TutorialTimeline.end)
        let samples = try XCTUnwrap(fixture["samples"] as? [[String: Any]]); XCTAssertEqual(samples.count, 137)
        for sample in samples {
            let position = try XCTUnwrap(sample["position"] as? Int), t = TutorialTimeline.t(position)
            XCTAssertEqual(t, sample["t"] as? Int, "t at \(position)")
            XCTAssertEqual(TutorialTimeline.caption(t), sample["caption"] as? String, "caption at \(position)")
            XCTAssertEqual(TutorialTimeline.shown(t, translation: "<translation>"), sample["shown"] as? String, "shown at \(position)")
            XCTAssertEqual(TutorialTimeline.pressed(t), sample["pressed"] as? String, "pressed at \(position)")
            var panels = (TutorialTimeline.standard(t) ? "standard " : "") + (TutorialTimeline.details(t) ? "details " : "") + (TutorialTimeline.exploring(t) ? "exploring " : "")
            panels += (TutorialTimeline.owlBar(t) ? "owlBar " : "") + (TutorialTimeline.meanings(t) ? (TutorialTimeline.synonyms(t) ? "synonyms " : "meanings ") : "")
            XCTAssertEqual(panels, sample["panels"] as? String, "panels at \(position)")
        }
    }
    /// Item 10: the setup ending types its first sign at once, then one every 210 ms, as on Android.
    func testCompletionTimingMatchesAndroid() {
        XCTAssertEqual(CompletionTiming.visibleSigns(0, signs: 4), 1); XCTAssertEqual(CompletionTiming.visibleSigns(0.209, signs: 4), 1)
        XCTAssertEqual(CompletionTiming.visibleSigns(0.211, signs: 4), 2); XCTAssertEqual(CompletionTiming.visibleSigns(0.631, signs: 4), 4)
        var last = 0.0, shown = 0
        for step in 0...700 {
            let t = Double(step) / 1000, n = CompletionTiming.visibleSigns(t, signs: 4)
            if n > shown { XCTAssertLessThanOrEqual(t - last, CompletionTiming.glyph + 0.0011, "gap before sign \(n)"); last = t; shown = n }
        }
        XCTAssertEqual(shown, 4)
        XCTAssertEqual(CompletionTiming.shrinkStart(4), 1.63, accuracy: 0.0001); XCTAssertEqual(CompletionTiming.end(4), 2.85, accuracy: 0.0001)
    }
    func testRc41OwlTargetsWordArrowAndSand() {
        XCTAssertTrue(OwlTargets.direct(["es", "en"], detected: "es", keyboard: "en")! == (source: "es", target: "en"))
        XCTAssertTrue(OwlTargets.direct(["es", "en"], detected: nil, keyboard: "en")! == (source: "en", target: "es"))
        XCTAssertNil(OwlTargets.direct(["es", "en", "de"], detected: "es", keyboard: "en"))
        let uses = OwlTargets.parse(OwlTargets.used(OwlTargets.used(OwlTargets.used("", code: "la"), code: "la"), code: "de"))
        let order = OwlTargets.order(AMKCore.languages, source: "en", uses: uses)
        XCTAssertEqual(Array(order.prefix(3)), ["la", "de", "es"]); XCTAssertEqual(order.count, AMKCore.languages.count - 1)
        XCTAssertTrue(OwlTargets.scrolls(19)); XCTAssertFalse(OwlTargets.scrolls(4)); XCTAssertEqual(OwlTargets.parse("de=x,la=2"), ["la": 2])
        // rc43: one undo arrow (testRc43Feedback); it no longer erases the word being typed.
        var memory = EditingState(); memory.remember(context: "I ", after: "", inserted: "hello", original: "helo")
        XCTAssertTrue(memory.matches(before: "I hello", after: "")); XCTAssertFalse(memory.matches(before: "I hellox", after: ""))
        XCTAssertEqual(AMKPreferences.sandName("Sand1", others: ["Camel"]), "Sand"); XCTAssertEqual(AMKPreferences.sandName("sand 1", others: []), "Sand")
        XCTAssertEqual(AMKPreferences.sandName("Sand1", others: ["Sand"]), "Sand1"); XCTAssertEqual(AMKPreferences.sandName("Camel", others: []), "Camel")
    }
    func testChinesePinyinAndZhuyin() throws {
        let url = URL(fileURLWithPath: #filePath).deletingLastPathComponent().appendingPathComponent("../../tests/fixtures/zh-readings.tsv").standardizedFileURL
        let rows = try String(contentsOf: url, encoding: .utf8).split(whereSeparator: \.isNewline).filter { !$0.hasPrefix("#") && !$0.isEmpty }
            .map { $0.split(separator: "\t").map(String.init) }.sorted { Int($0[3])! < Int($1[3])! }
        let zh: ChineseInput.Readings = { key, prefix, limit in
            var out: [ChineseInput.Entry] = [], words = Set<String>()
            for r in rows where (prefix ? r[2].hasPrefix(key) : r[2] == key) && words.insert(r[0]).inserted {
                out.append(ChineseInput.Entry(word: r[0], reading: r[1], rank: Int(r[3])!)); if out.count >= limit { break }
            }
            return out
        }
        // Segmentation.
        XCTAssertTrue(ChineseInput.syllables.count > 400 && ChineseInput.syllable("zhuang") && ChineseInput.syllable("lve") && !ChineseInput.syllable("ki"))
        XCTAssertEqual(ChineseInput.segment("nihao", limit: 8).first?.description, "ni'hao")
        let xian = ChineseInput.segment("xian", limit: 8)
        XCTAssertEqual(xian.first?.description, "xian"); XCTAssertTrue(xian.contains { $0.description == "xi'an" })
        XCTAssertEqual(ChineseInput.segment("xi'an", limit: 8).first?.description, "xi'an")
        XCTAssertFalse(ChineseInput.segment("xi'an", limit: 8).contains { $0.syllables.contains("xian") })
        XCTAssertEqual(ChineseInput.segment("fangan", limit: 8).first?.description, "fang'an")
        XCTAssertTrue(ChineseInput.segment("nih", limit: 8).contains { $0.partial && $0.description == "ni'h…" })
        XCTAssertTrue(ChineseInput.segment("q1", limit: 8).isEmpty); XCTAssertEqual(ChineseInput.key(["lv", "xing"], from: 0, to: 2), "luxing")
        // Candidates: most common first, the whole sentence assembled locally.
        let nihaoma = ChineseInput.candidates("nihaoma", readings: zh, limit: 20)
        XCTAssertEqual(nihaoma.first?.text, "你好吗"); XCTAssertEqual(nihaoma.first?.consumed, 7); XCTAssertEqual(nihaoma.first?.sentence, true)
        let nihao = try XCTUnwrap(nihaoma.first { $0.text == "你好" && $0.consumed == 5 })
        XCTAssertEqual(ChineseInput.remainder("nihaoma", picked: nihao), "ma")
        for (typed, expected) in [("ni", "你"), ("nihao", "你好"), ("women", "我们"), ("zhongguo", "中国"), ("shijie", "世界"), ("xianzai", "现在"), ("wohenhao", "我很好"), ("fangan", "方案")] {
            XCTAssertEqual(ChineseInput.candidates(typed, readings: zh, limit: 10).first?.text, expected, typed)
        }
        // P4's v6 frequency-rank cases (30 Nov 2026), where the fixture has the rows.
        XCTAssertEqual(ChineseInput.candidates("de", readings: zh, limit: 3).map(\.text), ["的", "地", "得"])
        XCTAssertEqual(ChineseInput.candidates("shi", readings: zh, limit: 3).map(\.text), ["是", "时", "使"])
        // Owner, 11 Dec 2026: "xiang" after 我 gave 向. The character before the buffer ranks the candidates (chinese-pairs.tsv).
        let pairs = ChinesePairs.bundled(Bundle(for: AMKCoreTests.self))
        let wo = UnicodeScalar("我").value, fang = UnicodeScalar("方").value
        XCTAssertGreaterThan(pairs.size, 50000); XCTAssertGreaterThan(pairs.count(wo, "想"), 10 * pairs.count(wo, "向"))
        XCTAssertEqual(ChineseInput.candidates("xiang", readings: zh, limit: 3).first?.text, "向")
        XCTAssertEqual(ChineseInput.candidates("xiang", readings: zh, limit: 3, previous: wo, pairs: pairs).first?.text, "想")
        XCTAssertEqual(ChineseInput.candidates("xiang", readings: zh, limit: 3, previous: fang, pairs: pairs).first?.text, "向")
        XCTAssertEqual(ChineseInput.candidates("woxiang", readings: zh, limit: 3, pairs: pairs).first?.text, "我想")
        XCTAssertEqual(ChineseInput.candidates("de", readings: zh, limit: 3, previous: wo, pairs: pairs).first?.text, "的")
        XCTAssertEqual(ChineseInput.zhuyinCandidates("ㄒㄧㄤ", readings: zh, limit: 3, previous: wo, pairs: pairs).first?.text, "想")
        XCTAssertEqual(ChinesePairs.previous("你好我"), wo); XCTAssertNil(ChinesePairs.previous("hello")); XCTAssertNil(ChinesePairs.previous(""))
        let x = ChineseInput.candidates("xian", readings: zh, limit: 30)
        XCTAssertEqual(x.first?.consumed, 4); XCTAssertEqual(x.first?.text.count, 1)
        XCTAssertTrue(x.contains { $0.text == "西安" && $0.consumed == 4 }); XCTAssertTrue(x.prefix(15).contains { $0.text == "西" && $0.consumed == 2 })
        let xiAn = ChineseInput.candidates("xi'an", readings: zh, limit: 30)
        XCTAssertEqual(xiAn.first?.text, "西安")
        XCTAssertEqual(ChineseInput.remainder("xi'an", picked: try XCTUnwrap(xiAn.first { $0.text == "西" && $0.consumed == 2 })), "an")
        XCTAssertTrue(ChineseInput.candidates("nih", readings: zh, limit: 20).contains { $0.text == "你好" && $0.consumed == 3 })
        // Zhuyin: deterministic mapping, tones, keyboard and parsing.
        for (p, z) in [("ni", "ㄋㄧ"), ("zhi", "ㄓ"), ("yu", "ㄩ"), ("jue", "ㄐㄩㄝ"), ("you", "ㄧㄡ"), ("wei", "ㄨㄟ"), ("lv", "ㄌㄩ"), ("er", "ㄦ"), ("xiong", "ㄒㄩㄥ"), ("liu", "ㄌㄧㄡ"), ("dui", "ㄉㄨㄟ"), ("lun", "ㄌㄨㄣ"), ("yuan", "ㄩㄢ"), ("zhong", "ㄓㄨㄥ"), ("ying", "ㄧㄥ"), ("qu", "ㄑㄩ")] {
            XCTAssertEqual(ChineseInput.zhuyin(p), z, p)
        }
        for s in ChineseInput.syllables { XCTAssertEqual(ChineseInput.zhuyin(s).flatMap(ChineseInput.pinyin), s, s) }
        XCTAssertEqual(ChineseInput.zhuyinReading("nǐ hǎo"), "ㄋㄧˇ ㄏㄠˇ"); XCTAssertEqual(ChineseInput.zhuyinReading("ma"), "˙ㄇㄚ"); XCTAssertEqual(ChineseInput.zhuyinReading("Zhōng guó"), "ㄓㄨㄥ ㄍㄨㄛˊ")
        XCTAssertEqual(ChineseInput.tone("má"), 2); XCTAssertEqual(ChineseInput.tone("ma"), 5); XCTAssertEqual(ChineseInput.tone("nǚ"), 3); XCTAssertEqual(ChineseInput.toneless("nǚ"), "nv")
        XCTAssertEqual(ChineseInput.zhuyinRows.joined().count, 41); XCTAssertTrue(ChineseInput.zhuyinKey("ˇ")); XCTAssertFalse(ChineseInput.zhuyinKey("a"))
        let parse = ChineseInput.zhuyinToPinyin("ㄋㄧˇㄏㄠˇ")
        XCTAssertEqual(parse.pinyin, "ni'hao"); XCTAssertEqual(parse.tones, [3, 3]); XCTAssertEqual(parse.ends, [3, 6])
        XCTAssertEqual(ChineseInput.zhuyinToPinyin("ㄋㄧㄏㄠ").pinyin, "ni'hao")
        let zn = ChineseInput.zhuyinCandidates("ㄋㄧˇㄏㄠˇ", readings: zh, limit: 10)
        XCTAssertEqual(zn.first?.text, "你好"); XCTAssertEqual(zn.first?.consumed, 6)
        XCTAssertEqual(ChineseInput.zhuyinCandidates("ㄇㄚ˙", readings: zh, limit: 10).first?.text, "吗"); XCTAssertEqual(ChineseInput.zhuyinCandidates("ㄇㄚˇ", readings: zh, limit: 10).first?.text, "马")
        XCTAssertEqual(ChineseInput.label(try XCTUnwrap(zn.first), zhuyin: true), "你好 / ㄋㄧˇ ㄏㄠˇ")
        XCTAssertEqual(ChineseInput.label(try XCTUnwrap(ChineseInput.candidates("nihao", readings: zh, limit: 1).first), zhuyin: false), "你好 / nǐ hǎo")
        // Punctuation, layouts and the restore arrow after a Chinese pick.
        XCTAssertEqual([",", ".", "?", "!", ":", ";"].compactMap { ChineseInput.punctuation($0, quoteOpen: true) }, ["，", "。", "？", "！", "：", "；"])
        XCTAssertEqual(ChineseInput.punctuation("\"", quoteOpen: ChineseInput.quoteOpens("他说", open: "“", close: "”")), "“")
        XCTAssertEqual(ChineseInput.punctuation("\"", quoteOpen: ChineseInput.quoteOpens("他说“你好", open: "“", close: "”")), "”")
        XCTAssertEqual(KeyboardAppearance.alphabets(["en", "zh-Hans"]), ["latin", "pinyin"]); XCTAssertEqual(KeyboardAppearance.alphabets(["zh-Hant"]), ["pinyin", "zhuyin"])
        XCTAssertEqual(KeyboardAppearance.chineseCode("zhuyin", enabled: ["zh-Hans", "zh-Hant"]), "zh-Hant"); XCTAssertEqual(KeyboardAppearance.alphabetLabel("pinyin"), "拼")
        let rowsZ = KeyboardAppearance.letterRows("QWERTY", alphabet: "zhuyin", scriptKey: true)
        XCTAssertEqual(rowsZ.count, 5); XCTAssertEqual(rowsZ[3].last, "⌫"); XCTAssertFalse(rowsZ.joined().contains("⇧"))
        var pick = EditingState(); pick.remember(context: "我说", after: "", inserted: "你好", original: "nihao", now: 1000)
        XCTAssertTrue(pick.valid(before: "我说你好", after: "", selected: "", now: 1002)); XCTAssertEqual(pick.deleteCount, 2); XCTAssertEqual(pick.restore, "nihao")
    }
    /// P6 item 13: Russian, Polish, Dutch and Czech (mirrors tests/NewLanguagesTest.java).
    func testNewLanguagesLayoutsAccentsDetectionAndTypos() {
        // The same list and order as Android's LanguageEngine.AVAILABLE_CODES (Hindi, Sanskrit and Japanese came after).
        XCTAssertEqual(AMKCore.availableLanguages, ["es", "en", "de", "fr", "it", "hu", "pt", "tr", "ru", "pl", "nl", "cs", "el", "la", "zh-Hans", "zh-Hant", "hi", "sa", "ja"])
        // Greek and Latin (owner, 28 Nov 2026).
        XCTAssertEqual(KeyboardAppearance.alphabets(["en", "ru", "el"]), ["latin", "cyrillic", "greek"]); XCTAssertEqual(KeyboardAppearance.alphabets(["el"]), ["greek"])
        XCTAssertEqual(KeyboardAppearance.letterRows("QWERTY", alphabet: "greek", scriptKey: true)[0].joined(), "ςερτυθιοπ")
        XCTAssertTrue(KeyboardAppearance.finalSigma(before: "ο λόγοσ")); XCTAssertFalse(KeyboardAppearance.finalSigma(before: "bσ"))
        XCTAssertEqual(KeyboardAppearance.greekCapsLock("ΆΝΘΡΩΠΟΣ"), "ΑΝΘΡΩΠΟΣ"); XCTAssertEqual(KeyboardAppearance.alphabetLabel("greek"), "ΑΒ")
        XCTAssertTrue(AMKCore.accents("ι", enabled: ["el"]).contains("ΐ")); XCTAssertEqual(AMKCore.accents("a", enabled: ["la"]).last, "ā")
        XCTAssertEqual(LanguageDetector.detect("Καλημέρα σε όλους ", enabled: ["en", "el"], rank: { _, _ in nil }), "el")
        XCTAssertEqual(AMKCore.languageName("cs"), "Czech"); XCTAssertEqual(AMKCore.languageName("nl"), "Dutch")
        XCTAssertEqual(AMKCore.languages.count, AMKCore.names.count)
        // Accents: the new four only when enabled; the original seven as before.
        XCTAssertEqual(AMKCore.accents("е", enabled: ["ru"]), ["ё"]); XCTAssertEqual(AMKCore.accents("ь", enabled: ["ru"]), ["ъ"])
        XCTAssertTrue(AMKCore.accents("z", enabled: ["pl"]).contains("ż")); XCTAssertFalse(AMKCore.accents("z", enabled: ["en"]).contains("ż"))
        XCTAssertTrue(AMKCore.accents("r", enabled: ["cs"]).contains("ř")); XCTAssertTrue(AMKCore.accents("u", enabled: ["cs"]).contains("ů"))
        XCTAssertTrue(AMKCore.accents("e", enabled: ["en"]).contains("é"), "existing accents unchanged")
        // Layouts.
        let cyrillic = KeyboardAppearance.letterRows("QWERTY", cyrillic: true, scriptKey: true)
        XCTAssertEqual(cyrillic[0].count, 11); XCTAssertEqual(cyrillic[1].count, 11); XCTAssertEqual(cyrillic[2], ["⇧"] + AMKPreferences.cyrillicRows[2] + ["⌫"])
        XCTAssertEqual(cyrillic[3], ["123", "script", "☺", "space", "↵"])
        XCTAssertEqual(KeyboardAppearance.letterRows("QWERTY")[3], ["123", "☺", "space", "↵"])
        XCTAssertEqual(AMKPreferences.cyrillicRows.joined().count, 31)
        XCTAssertTrue(KeyboardAppearance.scriptKey(["ru", "en"])); XCTAssertFalse(KeyboardAppearance.scriptKey(["ru"])); XCTAssertTrue(KeyboardAppearance.cyrillicOnly(["ru"]))
        XCTAssertEqual(KeyboardAppearance.scriptLabel(cyrillic: false), "АБ")
        let row = cyrillic[3], plain = KeyboardAppearance.letterRows("QWERTY")[3]
        XCTAssertEqual(row.map { KeyboardAppearance.keyWeight($0, in: row) }.reduce(0, +), plain.map { KeyboardAppearance.keyWeight($0, in: plain) }.reduce(0, +), accuracy: 0.001, "space gives up the script key's width")
        XCTAssertTrue(KeyboardAppearance.dutchCapitalJ(before: "naar I", enabled: ["nl"])); XCTAssertFalse(KeyboardAppearance.dutchCapitalJ(before: "I", enabled: ["en"]))
        // Detection.
        let none: (String, String) -> Int? = { _, _ in nil }
        XCTAssertEqual(LanguageDetector.detect("Привет как дела ", enabled: ["en", "ru"], rank: none), "ru")
        XCTAssertNil(LanguageDetector.detect("Привет ", enabled: ["en", "de"], rank: none))
        XCTAssertEqual(LanguageDetector.detect("Dziękuję bardzo, to było miłe ", enabled: ["pl", "cs", "en"], rank: none), "pl")
        XCTAssertEqual(LanguageDetector.detect("Děkuji moc, bylo to příjemné ", enabled: ["pl", "cs", "en"], rank: none), "cs")
        XCTAssertEqual(LanguageDetector.detect("mijn vrijdag tijd ", enabled: ["nl", "en"], rank: none), "nl")
        XCTAssertEqual(LanguageDetector.detect("I like it. Это очень хорошо ", enabled: ["en", "ru"], rank: none), "ru")
        // Typos on ЙЦУКЕН: в and а are neighbours; Latin and Cyrillic never are.
        let table = TypoSuggestions.adjacency("QWERTY")
        XCTAssertTrue(table[TypoSuggestions.slot(UInt16(("в" as Unicode.Scalar).value)) * TypoSuggestions.slots + TypoSuggestions.slot(UInt16(("а" as Unicode.Scalar).value))])
        XCTAssertFalse(table[TypoSuggestions.slot(UInt16(("ф" as Unicode.Scalar).value)) * TypoSuggestions.slots + TypoSuggestions.slot(UInt16(("a" as Unicode.Scalar).value))])
        var buffer = [Int](repeating: 0, count: 96)
        XCTAssertEqual(TypoSuggestions.distance(Array("приает".utf16), Array("привет".utf16), table, 100, &buffer), TypoSuggestions.neighbour)
        let russian = TypoSuggestions.WordList(language: "ru", rows: [("привет", "привет", 300), ("спасибо", "спасибо", 120), ("хорошо", "хорошо", 90)])
        XCTAssertEqual(TypoSuggestions.corrections("приаеи", lists: [russian], detected: "ru", layout: "QWERTY", limit: 3).first?.word, "привет")
    }
    /// P6 item 7: v1 packs are earlier versions; an update credits the file it replaces (mirrors KeyboardFeaturesTest).
    func testOutdatedPacksAreRecognisedAndUpdatesFitOnAFullPhone() {
        XCTAssertTrue(LanguagePacks.isOlderVersion("es-0123456789abcdef.sqlite", code: "es", current: "es-fedcba9876543210.sqlite"))
        XCTAssertFalse(LanguagePacks.isOlderVersion("es-fedcba9876543210.sqlite", code: "es", current: "es-fedcba9876543210.sqlite"))
        XCTAssertFalse(LanguagePacks.isOlderVersion("en-0123456789abcdef.sqlite", code: "es", current: "x"))
        XCTAssertFalse(LanguagePacks.isOlderVersion("combined-0123456789abcdef.sqlite", code: "es", current: "x"))
        XCTAssertFalse(LanguagePacks.isOlderVersion("es-0123.sqlite", code: "es", current: "x"))
        let mb: Int64 = 1024 * 1024
        XCTAssertEqual(LanguagePacks.requiredSpace(expanded: 100 * mb, compressed: 40 * mb, existing: 300 * mb, replaced: 0), (200 + 300 + 40 + 32) * mb)
        XCTAssertEqual(LanguagePacks.requiredSpace(expanded: 100 * mb, compressed: 40 * mb, existing: 300 * mb, replaced: 90 * mb), (200 + 300 + 40 + 32 - 90) * mb)
        XCTAssertEqual(LanguagePacks.requiredSpace(expanded: 100 * mb, compressed: 40 * mb, existing: 0, replaced: 500 * mb), (100 + 40 + 32) * mb)
    }
    /// Device check (25 Nov 2026): the first meaning of "loco" is the direct adjective in every language,
    /// led by each language's rank-0 word; a German-only sense borrows direct words, not the pivot.
    func testLocoFirstMeaningIsDirectInEveryLanguage() {
        func sense(_ id: String, _ words: [String: [String]]) -> OfflineDictionary.Meaning {
            OfflineDictionary.Meaning(id: id, source: "es", english: "", words: ["es": ["loco"]].merging(words) { a, _ in a }, direct: true)
        }
        let groups = [
            sense("db75", ["de": ["verrückt"]]), sense("da6d", ["de": ["wahnsinnig"]]), sense("da79", ["de": ["toll"]]),
            sense("d115", ["en": ["crazy", "mad", "insane"], "fr": ["fou"], "it": ["matto"], "pt": ["doido", "louco"]]),
            sense("d111", ["fr": ["cinglé"]]), sense("d293", ["it": ["pazzo"]]), sense("d877", ["tr": ["çılgın"]])
        ]
        let ranked = ["de": ["verrückt", "wahnsinnig", "toll"], "en": ["crazy", "mad", "insane"], "fr": ["fou", "cinglé", "dingue"],
                      "it": ["pazzo", "folle", "matto"], "pt": ["doido", "louco", "maluco"], "tr": ["çılgın"]]
        let preferred = OfflineDictionary.preferDirect(groups, ranked: ranked)
        let first = preferred[0]
        XCTAssertEqual(first.id, "d115", "the best-covered direct sense comes first")
        XCTAssertEqual(first.words["en"]?.first, "crazy"); XCTAssertEqual(first.words["fr"]?.first, "fou")
        XCTAssertEqual(first.words["it"]?.first, "pazzo"); XCTAssertEqual(first.words["de"]?.first, "verrückt")
        XCTAssertTrue(first.viaEnglish.isEmpty, "nothing in the first meaning is pivoted")
        let german = preferred.first { $0.id == "db75" }
        XCTAssertEqual(german?.words["en"]?.first, "crazy", "single-language senses borrow direct words")
        XCTAssertNil(preferred.first { $0.id == "db75" }?.words["hu"], "a language with no direct row is left for the pivot")
    }
    /// P6 item 9: "loco" shows English definitions on an English phone, not translations (mirrors MeaningTextTest.java).
    func testLocoMeaningsAreDefinitionsInThePhoneLanguage() {
        // First label per target language of each direct sense group, from the v2 Spanish pack.
        let direct: [[String: String]] = [
            ["de": "geistig verwirrt"], ["de": "verrückt, irre, wahnsinnig"], ["de": "teilweise veraltet, teilweise regional: einfälti"],
            ["en": "loco", "fr": "loco", "it": "loco", "pt": "loco"], ["fr": "fou"], ["fr": "dingue"],
            ["it": "pazzo"], ["it": "folle"], ["pt": "maluco"], ["tr": "çılgın."]
        ]
        let senses = ["mad, crazy", "crazy", "an insane man", "slang: insane person", "mad, crazy, silly", "edible univalve mollusc"].map { ["en": $0] }
        let words = ["loco", "verrückt", "wahnsinnig", "toll", "crazy", "mad", "insane", "fou", "cinglé", "dingue",
                     "pazzo", "folle", "matto", "doido", "louco", "maluco", "çılgın"]
        let english = MeaningText.choose(direct + senses, device: "en", source: "es", words: words)
        XCTAssertEqual(english.language, "en")
        XCTAssertEqual(english.texts, ["mad, crazy", "an insane man", "slang: insane person", "mad, crazy, silly", "edible univalve mollusc"])
        XCTAssertEqual(english.items.first, direct.count, "each definition points at its meaning")
        let german = MeaningText.choose(direct + senses, device: "de", source: "es", words: words)
        XCTAssertEqual(german.language, "de"); XCTAssertEqual(german.texts.first, "geistig verwirrt")
        for device in ["fr", "it", "pt", "tr", "es"] {
            XCTAssertEqual(MeaningText.choose(direct + senses, device: device, source: "es", words: words).language, "en", device)
        }
        XCTAssertEqual(MeaningText.choose([["es": "que ha perdido la razón"]], device: "fr", source: "es", words: words).language, "es")
        XCTAssertTrue(MeaningText.choose([], device: "de", source: "es", words: words).isEmpty)
        XCTAssertFalse(MeaningText.isDefinition("çılgın.", words: ["çılgın"]))
        var meaning = OfflineDictionary.Meaning(id: "d115", source: "es", english: "loco", words: ["en": ["crazy"]], direct: true)
        meaning.labels = ["en": "loco"]
        XCTAssertEqual(MeaningText.labels(meaning), ["en": "loco"])
        meaning.direct = false
        XCTAssertEqual(MeaningText.labels(meaning), ["en": "loco"], "sense-path meanings use their English label")
    }
    /// Owner, 28 Nov 2026: the user's own words lead the strip; read aloud picks a voice per language.
    func testYourWordsLeadSuggestionsAndSpeechRules() {
        let own = AMKCore.Candidate(word: "zorbixa", language: "personal:dictionary", score: 1000, personal: true)
        let exact = AMKCore.Candidate(word: "zor", language: "en", score: 900_000)
        let fix = AMKCore.Candidate(word: "zoo", language: "en", score: 590_000, correction: true)
        XCTAssertEqual(AMKCore.top([exact, fix, own], prefix: "zor").first?.word, "zorbixa")
        XCTAssertNotEqual(AMKCore.top([exact, fix], prefix: "zor").first?.word, "zorbixa")
        XCTAssertEqual(SpeechText.localeTag("pt"), "pt-BR"); XCTAssertEqual(SpeechText.localeTag(nil), "en-US"); XCTAssertEqual(SpeechText.localeTag("ru"), "ru")
        XCTAssertEqual(SpeechText.clean("  hola \n amigo "), "hola amigo")
        XCTAssertEqual(SpeechText.clean(String(repeating: "a", count: 5000)).count, SpeechText.maxLength)
    }
    /// Owner, 28 Nov 2026: Sand is renamed Camel and Petra reaches existing libraries.
    func testCamelAndPetraReachExistingLibraries() throws {
        let name = "amk-camel-petra-" + UUID().uuidString
        let defaults = try XCTUnwrap(UserDefaults(suiteName: name))
        defer { defaults.removePersistentDomain(forName: name) }
        let sand = AMKPreferences.NamedPalette(id: "white", name: "Sand", colors: ["C4BFAB", "182834", "FFFFFF"])
        let oldMonaco = AMKPreferences.NamedPalette(id: "monaco", name: "Monaco", colors: ["CE1126", "FFFFFF", "071A33"])
        defaults.set(try JSONEncoder().encode([sand, oldMonaco]), forKey: "named-palettes")
        for key in ["android-starter-palettes", "launch-palette-presets", "porcelain-palette", "expanded-palette-presets", "forest-palette-preset", "mars-monaco-palette-preset"] { defaults.set(true, forKey: key) }
        let palettes = AMKPreferences(local: defaults, shared: nil).namedPalettes
        XCTAssertEqual(palettes.first { $0.id == "white" }?.name, "Camel")
        XCTAssertEqual(palettes.first { $0.id == "monaco" }?.colors, ["0B1A33", "F2D58C", "1F3B6B"])
        XCTAssertEqual(palettes.first { $0.id == "petra" }?.name, "Petra")
    }
    /// P6 item 11: Mars and Monaco reach existing libraries once, match Android, and meet WCAG AA.
    func testMarsAndMonacoReachExistingLibrariesAndMeetContrast() throws {
        let name = "amk-mars-monaco-" + UUID().uuidString
        let defaults = try XCTUnwrap(UserDefaults(suiteName: name))
        defer { defaults.removePersistentDomain(forName: name) }
        let custom = AMKPreferences.NamedPalette(id: "my-theme", name: "My theme", colors: ["121212", "FFFFFF", "323232"])
        defaults.set(try JSONEncoder().encode([custom]), forKey: "named-palettes")
        for key in ["android-starter-palettes", "launch-palette-presets", "porcelain-palette", "expanded-palette-presets", "forest-palette-preset"] {
            defaults.set(true, forKey: key)
        }
        let preferences = AMKPreferences(local: defaults, shared: nil)
        XCTAssertEqual(preferences.namedPalettes.first { $0.id == "mars" }?.colors, ["A9502A", "FFE9C7", "2A0E07"])
        XCTAssertEqual(preferences.namedPalettes.first { $0.id == "monaco" }?.colors, ["0B1A33", "F2D58C", "1F3B6B"], "Monaco: two dark blues, light gold")
        XCTAssertEqual(preferences.namedPalettes.first { $0.id == "petra" }?.colors, ["9A4637", "FFF0E3", "4F1C14"])
        XCTAssertEqual(preferences.namedPalettes.filter { ["Mars", "Monaco"].contains($0.name) }.count, 2)
        preferences.namedPalettes.removeAll { $0.id == "mars" }
        XCTAssertFalse(AMKPreferences(local: defaults, shared: nil).namedPalettes.contains { $0.id == "mars" })
        func luminance(_ hex: String) -> Double {
            let value = Int(hex, radix: 16)!
            return [16, 8, 0].map { shift -> Double in
                let c = Double((value >> shift) & 255) / 255
                return c <= 0.03928 ? c / 12.92 : pow((c + 0.055) / 1.055, 2.4)
            }.enumerated().map { [0.2126, 0.7152, 0.0722][$0.offset] * $0.element }.reduce(0, +)
        }
        func ratio(_ a: String, _ b: String) -> Double {
            let x = luminance(a), y = luminance(b)
            return (max(x, y) + 0.05) / (min(x, y) + 0.05)
        }
        for palette in [AMKPreferences.marsPalette, AMKPreferences.monacoPalette, AMKPreferences.petraPalette] {
            // Letters on keys and strip text on the background; hieroglyph icons (key colour, or the letters
            // when keys blend into the background) on the background.
            XCTAssertGreaterThanOrEqual(ratio(palette.colors[1], palette.colors[2]), 4.5, palette.name)
            XCTAssertGreaterThanOrEqual(ratio(palette.colors[1], palette.colors[0]), 4.5, palette.name)
            let icon = ratio(palette.colors[2], palette.colors[0]) >= 3 ? palette.colors[2] : palette.colors[1]
            XCTAssertGreaterThanOrEqual(ratio(icon, palette.colors[0]), 3.0, palette.name)
            let tint = KeyboardAppearance.iconColor(key: KeyboardAppearance.color(palette.colors[2]), background: KeyboardAppearance.color(palette.colors[0]), letters: KeyboardAppearance.color(palette.colors[1]))
            XCTAssertEqual(KeyboardAppearance.hex(tint), icon, palette.name)
        }
    }
    func testSeparatePacksProvideRankedWordsMeaningsVariantsAndOrigins() throws {
        let directory = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: directory) }
        let schemaURL = Bundle(for: AMKCoreTests.self).url(forResource: "pack-schema", withExtension: "sql")!
        let schema = try String(contentsOf: schemaURL, encoding: .utf8)
        var files: [String: URL] = [:]
        for (code, word) in [("en", "hello"), ("es", "hola"), ("fr", "bonjour")] {
            let path = directory.appendingPathComponent(code + ".sqlite"); files[code] = path
            var db: OpaquePointer?; XCTAssertEqual(sqlite3_open(path.path, &db), SQLITE_OK)
            defer { sqlite3_close(db) }
            let sql = schema + "INSERT INTO vocabulary VALUES('\(code)','\(word)','\(word)',10);" +
                "INSERT INTO senses VALUES('greeting','a greeting','interj','en','hello',1);" +
                "INSERT INTO terms VALUES('greeting','\(code)','\(word)','\(word)',0,'');" +
                "INSERT INTO etymologies VALUES('\(code)','\(word)','\(word)','Fixture origin for testing.','\(word)');"
            XCTAssertEqual(sqlite3_exec(db, sql, nil, nil, nil), SQLITE_OK)
        }
        let dictionary = OfflineDictionary(packFiles: files)
        try dictionary.open(); XCTAssertTrue(dictionary.available)
        XCTAssertEqual(dictionary.suggestions("h", enabled: ["en"]).first?.word, "hello")
        let meanings = dictionary.translations("hello", preferred: "en", enabled: ["en", "es", "fr"], personal: nil)
        XCTAssertEqual(meanings.first?.english, "a greeting")
        XCTAssertEqual(meanings.first?.words["es"], ["hola"])
        XCTAssertEqual(meanings.first?.words["fr"], ["bonjour"])
        XCTAssertEqual(dictionary.origins("en", "hello").first?.text, "Fixture origin for testing.")
        XCTAssertTrue(dictionary.containsAny("hola"))
        XCTAssertFalse(dictionary.containsAny("not-in-any-pack"))
        try dictionary.open()
        XCTAssertEqual(try FileManager.default.contentsOfDirectory(atPath: directory.path).count, 3, "Lookup must not create a combined database")
        let corrupt = directory.appendingPathComponent("corrupt.sqlite")
        try Data(repeating: 0, count: 4096).write(to: corrupt)
        let mixed = OfflineDictionary(packFiles: ["de": corrupt, "en": try XCTUnwrap(files["en"])])
        try mixed.open()
        XCTAssertEqual(mixed.suggestions("h", enabled: ["de", "en"]).first?.word, "hello")
    }
    /// Owner, 10 Dec 2026: typing fast left the strip two or three words behind. A cancelled lookup returns
    /// nothing and stops at once; repeated keystrokes reuse cached case and rank answers.
    func testCancelledLookupsStopAtOnce() throws {
        let directory = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: directory) }
        let path = directory.appendingPathComponent("en.sqlite")
        var db: OpaquePointer?; XCTAssertEqual(sqlite3_open(path.path, &db), SQLITE_OK)
        let sql = "CREATE TABLE vocabulary(language TEXT,word TEXT,folded TEXT,rank INTEGER);" +
            "CREATE TABLE capitalization(language TEXT,folded TEXT,word TEXT,common INTEGER);" +
            "CREATE TABLE inflections(language TEXT,lemma TEXT,word TEXT,folded TEXT);" +
            "CREATE TABLE terms(sense_id TEXT,language TEXT,word TEXT,folded TEXT,priority INTEGER,notes TEXT);" +
            "INSERT INTO vocabulary VALUES('en','hello','hello',10),('en','help','help',20),('en','house','house',30);"
        XCTAssertEqual(sqlite3_exec(db, sql, nil, nil, nil), SQLITE_OK); sqlite3_close(db)
        let dictionary = OfflineDictionary(packFiles: ["en": path]); try dictionary.open()
        XCTAssertEqual(dictionary.suggestions("he", enabled: ["en"]).first?.word, "hello")
        XCTAssertEqual(dictionary.suggestions("he", enabled: ["en"]).map(\.word), dictionary.suggestions("he", enabled: ["en"]).map(\.word), "cached answers must not change results")
        var polls = 0
        dictionary.stop = { polls += 1; return true }
        XCTAssertTrue(dictionary.suggestions("he", enabled: ["en"]).isEmpty)
        XCTAssertTrue(dictionary.corrections("hwllo", enabled: ["en"], personalWord: false, layout: "QWERTY", detected: "en").isEmpty)
        XCTAssertLessThanOrEqual(polls, 4, "a cancelled lookup must stop at its first check")
        dictionary.stop = { false }
        XCTAssertEqual(dictionary.suggestions("he", enabled: ["en"]).first?.word, "hello")
        // The typo scan polls every 1,024 words: a cancelled scan of a long list returns nothing.
        let rows = (0..<5000).map { ("word\($0)", "word\($0)", $0) } + [("hello", "hello", 5001)]
        let list = TypoSuggestions.WordList(language: "en", rows: rows)
        var scanned = 0
        XCTAssertTrue(TypoSuggestions.corrections("hwllo", lists: [list], detected: "en", layout: "QWERTY", limit: 3, stop: { scanned += 1; return true }).isEmpty)
        XCTAssertEqual(scanned, 1)
        XCTAssertEqual(TypoSuggestions.corrections("hwllo", lists: [list], detected: "en", layout: "QWERTY", limit: 3).first?.word, "hello")
    }
    func testDocumentIdentityHandlesUnconnectedProxy() {
        XCTAssertNil(KeyboardDocumentIdentity.read(from: NullableDocumentProxy()))
        XCTAssertNil(KeyboardDocumentIdentity.read(from: NSObject()))
    }
    func testDocumentIdentityTracksConnectedProxy() {
        let proxy = NullableDocumentProxy(), first = UUID(), second = UUID()
        proxy.documentIdentifier = first as NSUUID
        XCTAssertEqual(KeyboardDocumentIdentity.read(from: proxy), first)
        proxy.documentIdentifier = second as NSUUID
        XCTAssertEqual(KeyboardDocumentIdentity.read(from: proxy), second)
        proxy.documentIdentifier = nil
        XCTAssertNil(KeyboardDocumentIdentity.read(from: proxy))
    }
    func testCuratedOriginsAreScopedAndTranslated() {
        let paradise = DeviceText.originNote("es", "Paraíso")
        XCTAssertEqual(paradise?.count, 12, "One note per interface language")
        XCTAssertTrue(paradise?["de"]?.contains("Garten") == true)
        XCTAssertNil(DeviceText.originNote("tr", "cennet"))
        XCTAssertNil(DeviceText.originNote("en", "bin"))
        XCTAssertTrue(DeviceText.originNote("fr", "poubelle")?["en"]?.contains("Eugène") == true)
    }
    func testSettingsValidateAndMigrateExistingPreferences() {
        let name = "amk-test-" + UUID().uuidString
        let local = UserDefaults(suiteName: name)!
        defer { local.removePersistentDomain(forName: name) }
        local.set(["de", "xx"], forKey: "languages") // "ja" became a real language; "xx" stays unknown
        local.set("grey", forKey: "theme")
        let preferences = AMKPreferences(local: local, shared: nil)
        XCTAssertEqual(preferences.languages, ["de"])
        XCTAssertEqual(preferences.theme, "grey")
        preferences.languages = []
        XCTAssertEqual(preferences.languages, ["de"])
        preferences.customColors = ["GGGGGG", "FFFFFF", "000000"]
        XCTAssertEqual(preferences.customColors, ["000000", "FFFFFF", "303030"])
        XCTAssertEqual(AMKCore.availableLanguages.count, 37)
        XCTAssertEqual(AMKCore.languages.count, 32)
    }
    func testBundledSuggestionsAndTranslationsWithoutDownloads() {
        let lexicon = ConversationLexicon.load()
        let suggestions = lexicon.starterSuggestions(before: "Hol", enabled: ["es", "en"])
        XCTAssertTrue(suggestions.contains { $0.word == "Hola" && $0.language == "es" })
        let englishOnly = lexicon.starterSuggestions(before: "Hol", enabled: ["en"])
        XCTAssertTrue(englishOnly.contains { $0.word == "Hold" })
        XCTAssertTrue(englishOnly.allSatisfy { $0.language == "en" })
        XCTAssertFalse(englishOnly.contains { $0.word == "Hola" })
        XCTAssertTrue(lexicon.starterSuggestions(before: "", enabled: ["en", "es"]).isEmpty)
        let meanings = lexicon.starterMeanings("hola", enabled: ["es", "en", "fr"], preferred: "es")
        XCTAssertEqual(meanings.first?.1, "es")
        XCTAssertEqual(meanings.first?.0.terms["en"]?.first, "hello")
        XCTAssertFalse(meanings.first?.0.terms["fr"]?.isEmpty ?? true)
        XCTAssertTrue(lexicon.starterMeanings("would", enabled: ["en"], preferred: nil).isEmpty)
        XCTAssertTrue(lexicon.starterMeanings("hola", enabled: ["en"], preferred: "es").isEmpty)
    }
    func testSentenceCapitalization() {
        XCTAssertTrue(AMKCore.sentenceStart(""))
        XCTAssertTrue(AMKCore.sentenceStart("hello. "))
        XCTAssertTrue(AMKCore.sentenceStart("hello."))
        XCTAssertTrue(AMKCore.sentenceStart("hello\n"))
        XCTAssertFalse(AMKCore.sentenceStart("hello "))
        XCTAssertFalse(AMKCore.sentenceStart("3.14 "))
        XCTAssertFalse(AMKCore.sentenceStart("3."))
        XCTAssertTrue(AMKCore.sentenceStart("It costs 3.14. "))
        XCTAssertTrue(AMKCore.sentenceStart("Ready? “"))
        XCTAssertTrue(AMKCore.sentenceStart("Done!"))
        XCTAssertTrue(AMKCore.sentenceStart("Hello\r\n"))
        XCTAssertFalse(AMKCore.sentenceStart("Ask Dr. "))
        XCTAssertFalse(AMKCore.sentenceStart("Ask Dra. "))
        XCTAssertFalse(AMKCore.sentenceStart("e.g. "))
        XCTAssertFalse(AMKCore.sentenceStart("U.S. "))
    }
    func testTranslationSentenceCasing() {
        XCTAssertEqual(AMKCore.replacement(before: "hello ", selected: "", after: "", expected: "hello", value: "hola", sentenceCase: true)?.text, "Hola ")
        XCTAssertEqual(AMKCore.replacement(before: "Hi. hello ", selected: "", after: "", expected: "hello", value: "bonjour", sentenceCase: true)?.text, "Bonjour ")
        XCTAssertEqual(AMKCore.replacement(before: "say hello ", selected: "", after: "", expected: "hello", value: "bonjour", sentenceCase: true)?.text, "bonjour ")
        XCTAssertEqual(AMKCore.replacement(before: "say Hello ", selected: "", after: "", expected: "Hello", value: "bonjour")?.text, "Bonjour ")
    }
    func testScrollableMatches() {
        let candidates = (0..<12).map { AMKCore.Candidate(word: "message" + String($0), language: "en", score: 100-$0) }
        XCTAssertEqual(AMKCore.top(candidates, prefix: "mes", limit: 40).count, 12)
        XCTAssertEqual(AMKCore.top(candidates, prefix: "mes", limit: 1).count, 1)
        XCTAssertEqual(AMKCore.top(candidates, prefix: "mes", limit: 0).count, 0)
        XCTAssertEqual(AMKCore.emojiGroups.count, 9)
    }
    /// Owner, 9 Dec 2026: typing Hungarian, "ra" in three languages and three cases came before "rá".
    /// Real v9 ranks; mirrors tests/TypoAndLanguageTest.java.
    func testAccentedWordOfTypingLanguageLeads() {
        func c(_ word: String, _ language: String, _ rank: Int, _ detected: Bool, _ token: String = "ra") -> AMKCore.Candidate {
            var candidate = AMKCore.Candidate(word: word, language: language, score: AMKCore.score(word: word, token: token, rank: rank, context: 0, detected: detected))
            candidate.rank = rank
            return candidate
        }
        let pool = [c("ra", "hu", 3956, true), c("ra", "en", 7077, false), c("ra", "es", 7410, false), c("Ra", "en", 265_318, false), c("RA", "en", 351_537, false), c("rá", "hu", 84, true)]
        let top = AMKCore.top(pool, prefix: "ra")
        XCTAssertEqual(top.first?.word, "rá")
        XCTAssertFalse(top.contains { $0.word == "Ra" || $0.word == "RA" }, "Rare case-only forms take no slot")
        XCTAssertEqual(AMKCore.top([c("ra", "hu", 3956, true), c("rá", "hu", 84, true)], prefix: "rá").first?.word, "rá", "A typed accent still leads")
        // Both forms are real words: the more frequent one leads (es v9 ranks: que 2, qué 13; el 6, él 52).
        XCTAssertEqual(AMKCore.top([c("que", "es", 2, true, "que"), c("qué", "es", 13, true, "que")], prefix: "que").first?.word, "que")
        XCTAssertEqual(AMKCore.top([c("él", "es", 52, true, "el"), c("el", "es", 6, true, "el")], prefix: "el").first?.word, "el")
    }
    /// Owner, 11 Dec 2026: Chinese words show their pinyin; a word with no reading of its own is read character by character.
    func testChineseReadingComposedFromCharacters() {
        let chars = ["学": "xué", "习": "xí", "中": "zhōng"]
        XCTAssertEqual(ChineseInput.composedReading("学习") { chars[$0] ?? "" }, "xué xí")
        XCTAssertEqual(ChineseInput.composedReading("中文") { chars[$0] ?? "" }, "", "no partial reading when a character is missing")
        XCTAssertEqual(ChineseInput.composedReading("学a") { chars[$0] ?? "" }, "", "only all-Hanzi words")
    }
    /// Owner, 11 Dec 2026: typing the next word, the bar still showed the previous word's translations.
    func testStripForAnotherWordIsCleared() {
        XCTAssertTrue(KeyboardStrip.stale(shownFor: "Én", now: "k"))
        XCTAssertFalse(KeyboardStrip.stale(shownFor: "kik", now: "kike"), "the same word typed on keeps its bar")
        XCTAssertFalse(KeyboardStrip.stale(shownFor: "jaro", now: "járó"), "accents typed on the same letters keep it")
        XCTAssertTrue(KeyboardStrip.stale(shownFor: "kike", now: "kik"), "a deletion redraws")
        XCTAssertFalse(KeyboardStrip.stale(shownFor: nil, now: "k"))
    }
    /// Owner, 11 Dec 2026, typing Hungarian "jaro": "Jaro" (en) came first, then French. Real v9 ranks. Mirrors TypoAndLanguageTest.
    func testTypingLanguageBeforeRareForeignWords() {
        func c(_ word: String, _ language: String, _ rank: Int, _ detected: Bool) -> AMKCore.Candidate {
            var candidate = AMKCore.Candidate(word: word, language: language, score: AMKCore.score(word: word, token: "jaro", rank: rank, context: 0, detected: detected))
            candidate.rank = rank
            return candidate
        }
        let pool = [c("Jaro", "en", 83_871, false), c("Jaro", "en", 917_292, false), c("jaro", "es", 209_514, false),
                    c("járok", "hu", 2083, true), c("járó", "hu", 5822, true), c("járőr", "hu", 8075, true)]
        let top = AMKCore.top(pool, prefix: "jaro")
        XCTAssertEqual(top.first?.word, "járó")
        XCTAssertEqual(Set(top.map(\.language)), ["hu"], "Rare foreign spellings take no slot before Hungarian words")
    }
    /// Owner, 13 Dec 2026 (Pixel: "SERT à INTRENDERE LE COMPLEMENT D'AGENTE"): labels are filed by the language they are written in.
    /// Owner, 13 Dec 2026: a definition written in French is translated from French; text already in the phone's
    /// language stays as it is, and English stays the default source.
    func testDefinitionsTranslateFromTheirOwnLanguage() {
        XCTAssertEqual(DictionaryLocalization.immediate("sert à introduire le complément d'agent", language: "fr", source: "fr"), "sert à introduire le complément d'agent")
        XCTAssertNil(DictionaryLocalization.immediate("amk-test sert à introduire \(UUID().uuidString)", language: "es", source: "fr"))
        XCTAssertEqual(DictionaryLocalization.immediate("cat", language: "en"), "cat")
        let panel = try! String(contentsOf: URL(fileURLWithPath: #filePath).deletingLastPathComponent().appendingPathComponent("../Keyboard/KeyboardViewController.swift").standardizedFileURL, encoding: .utf8)
        XCTAssertTrue(panel.contains("render(choices.map { $0.1 }, source: definitionLanguage"))
    }
    func testDirectLabelsFiledByTheirLanguage() {
        let detector: (String, [String]) -> String? = { text, candidates in
            text.hasPrefix("Sert") ? (candidates.contains("fr") ? "fr" : nil) : text.hasPrefix("used") ? "en" : nil
        }
        let filed = MeaningText.relabel(["de": "Sert à introduire le complément d’agent", "en": "Sert à introduire le complément d’agent", "es": "par"], source: "fr", detector: detector)
        XCTAssertEqual(filed["fr"], "Sert à introduire le complément d’agent"); XCTAssertNil(filed["en"]); XCTAssertNil(filed["de"]); XCTAssertEqual(filed["es"], "par")
        let shown = MeaningText.choose([filed], device: "es", source: "fr", words: ["par", "por"])
        XCTAssertEqual(shown.language, "fr")
        XCTAssertEqual(MeaningText.relabel(["en": "used of two things"], source: "de", detector: nil), ["en": "used of two things"])
    }
    /// Owner, 12 Dec 2026: "Update AMK" on iOS when the App Store has a newer version (AppStoreUpdate).
    func testAppStoreUpdate() throws {
        XCTAssertTrue(AppStoreUpdate.newer("1.0.4", than: "1.0.3"))
        XCTAssertTrue(AppStoreUpdate.newer("1.0.10", than: "1.0.4"))
        XCTAssertTrue(AppStoreUpdate.newer("1.1", than: "1.0.9"))
        XCTAssertFalse(AppStoreUpdate.newer("1.0.3", than: "1.0.4"), "a TestFlight build ahead of the store shows nothing")
        XCTAssertFalse(AppStoreUpdate.newer("1.0", than: "1.0.0"))
        let answer = Data(#"{"resultCount":1,"results":[{"version":"1.0.4","trackViewUrl":"https://apps.apple.com/us/app/amk/id6824984875"}]}"#.utf8)
        let store = try XCTUnwrap(AppStoreUpdate.storeVersion(answer))
        XCTAssertEqual(store.version, "1.0.4"); XCTAssertEqual(store.page.host, "apps.apple.com")
        XCTAssertNil(AppStoreUpdate.storeVersion(Data(#"{"resultCount":0,"results":[]}"#.utf8)))
        XCTAssertNil(AppStoreUpdate.storeVersion(Data("not json".utf8)))
        let url = try XCTUnwrap(AppStoreUpdate.lookupURL(country: "MX"))
        XCTAssertEqual(url.host, "itunes.apple.com"); XCTAssertTrue(url.query?.contains("bundleId=com.emili.amk") == true); XCTAssertTrue(url.query?.contains("country=mx") == true)
        XCTAssertTrue(AppStoreUpdate.testInstall(receipt: nil))
        XCTAssertTrue(AppStoreUpdate.testInstall(receipt: URL(fileURLWithPath: "/tmp/StoreKit/sandboxReceipt")))
        var called = false
        AppStoreUpdate.check(installed: "1.0.2", country: "US", testInstall: true) { _ in called = true }
        XCTAssertFalse(called, "TestFlight installs never ask")
    }
    /// Language test on the Pixel, 11 Dec 2026 (docs/language-test-2026-12-11.md). Mirrors tests/Rc55FeedbackTest.java ranking().
    func testLanguageTestRanking() {
        func c(_ word: String, _ language: String, _ rank: Int, _ typed: String, reading: String = "") -> AMKCore.Candidate {
            var candidate = AMKCore.Candidate(word: word, language: language, score: AMKCore.score(word: word, token: typed, rank: rank, context: 0, detected: false))
            candidate.rank = rank; candidate.reading = reading
            return candidate
        }
        func shown(_ typed: String, _ pool: [AMKCore.Candidate]) -> [String] { AMKCore.top(pool, prefix: typed).map(\.word) }
        XCTAssertEqual(shown("perche", [c("perche", "it", 64, "perche"), c("perché", "it", 80, "perche"), c("perchè", "it", 397, "perche")]).first, "perché")
        XCTAssertEqual(shown("schon", [c("schon", "de", 30, "schon"), c("schön", "de", 300, "schon")]).first, "schon")
        XCTAssertEqual(shown("que", [c("que", "es", 1, "que"), c("qué", "es", 100, "que")]).first, "que")
        XCTAssertEqual(shown("спасиб", [c("спасиб", "ru", 42_422, "спасиб"), c("спасибо", "ru", 64, "спасиб"), c("спасибочки", "ru", 30_000, "спасиб")]).first, "спасибо")
        XCTAssertEqual(shown("хорош", [c("хорош", "ru", 1468, "хорош"), c("хорошо", "ru", 41, "хорош"), c("хороший", "ru", 300, "хорош")]).first, "хорош")
        let koszonom = shown("koszonom", [c("koszonom", "hu", 49_575, "koszonom"), c("köszönöm", "hu", 64, "koszonom"), c("kőszőnőm", "hu", 54_187, "koszonom")])
        XCTAssertEqual(koszonom.first, "köszönöm"); XCTAssertFalse(koszonom.contains("kőszőnőm")); XCTAssertTrue(koszonom.contains("koszonom"))
        XCTAssertEqual(shown("prilis", [c("příliš", "cs", 410, "prilis"), c("přiliš", "cs", 44_866, "prilis"), c("príliš", "cs", 52_102, "prilis")]), ["příliš"])
        XCTAssertEqual(AMKCore.withoutRareVariants([c("agyamra", "hu", 16_204, "agya"), c("ágyamra", "hu", 100_810, "agya")], prefix: "agya").count, 2)
        let hous = shown("hous", [c("方針", "ja", 500, "hous", reading: "houshin"), c("house", "en", 200, "hous"), c("houston", "es", 3000, "hous")])
        XCTAssertEqual(hous.first, "house"); XCTAssertGreaterThan(hous.firstIndex(of: "方針") ?? 99, hous.firstIndex(of: "houston") ?? -1)
        let nao = shown("nao", [c("não", "pt", 20, "nao"), c("闹", "zh-Hans", 900, "nao", reading: "nào"), c("鬧", "zh-Hant", 900, "nao", reading: "nào")])
        XCTAssertEqual(nao.first, "não"); XCTAssertEqual(nao.count, 2)
        XCTAssertEqual(shown("nao", [c("não", "pt", 20, "nao"), c("闹", "zh-Hans", 900, "nao", reading: "nào"), c("鬧", "zh-Hant", 900, "nao", reading: "nào"), c("naomi", "nl", 4000, "nao")]), ["não", "naomi", "闹"])
        XCTAssertTrue(AMKCore.latinLetters("Žółty")); XCTAssertFalse(AMKCore.latinLetters("方針")); XCTAssertFalse(AMKCore.latinLetters("спасибо")); XCTAssertFalse(AMKCore.latinLetters("123"))
    }
    /// Owner, 10 Dec 2026: Hyrax's English description was filed as Spanish. Mirrors tests/DirectTranslationsTest.java.
    func testSharedDirectDescriptionsAreEnglish() {
        let gloss = "mammal of the order Hyracoidea"
        XCTAssertEqual(OfflineDictionary.shareLabels(["es": gloss], packTargets: [gloss: 9]), ["en": gloss])
        XCTAssertEqual(OfflineDictionary.shareLabels(["es": gloss, "fr": gloss], packTargets: [:]), ["en": gloss])
        let own = ["de": "Kurzform für because; weil", "fr": "Parce que, car."]
        XCTAssertEqual(OfflineDictionary.shareLabels(own, packTargets: [:]), own)
    }
    func testAccentRestorationPrecedesLongerCompletions() {
        let candidates = [
            AMKCore.Candidate(word: "végig", language: "hu", score: 115_000),
            AMKCore.Candidate(word: "végigjátszik", language: "hu", score: 112_000),
            AMKCore.Candidate(word: "végi", language: "hu", score: 18_000)
        ]
        XCTAssertEqual(AMKCore.top(candidates, prefix: "vegi").first?.word, "végi")
    }
    func testPhraseSpanReadsBeyondBothContextWindowsAndRestoresCursor() {
        let text = "Hello 🦉! How are you?\nI am fine."
        let draft = Array(text)
        let originalCursor = 12
        var cursor = originalCursor
        func move(_ delta: Int) -> PhraseEditing.Context? {
            let offset = String(draft.prefix(cursor)).utf16.count + delta
            guard let index = (0...draft.count).first(where: { String(draft.prefix($0)).utf16.count == offset }) else {
                return nil
            }
            cursor = index
            return .init(before: String(draft.prefix(cursor).suffix(8)),
                         after: String(draft.dropFirst(cursor).prefix(8)), selection: "")
        }
        guard let context = move(0) else { XCTFail("Missing starting context"); return }
        let span = PhraseEditing.readSpan(from: context, limit: 100, move: move)
        XCTAssertEqual(span?.text, text)
        XCTAssertEqual(span?.afterCursor, String(draft.dropFirst(originalCursor)))
        XCTAssertEqual(cursor, originalCursor)
        // Over the limit, or a host that can't move the caret: the sentence around the cursor, as far as it shows.
        let sentence = PhraseEditing.Span(text: "How are you", afterCursor: " are you", partial: true)
        XCTAssertEqual(PhraseEditing.readSpan(from: context, limit: 20, move: move), sentence)
        XCTAssertEqual(cursor, originalCursor)
        XCTAssertEqual(PhraseEditing.readSpan(from: context, limit: 100) { _ in context }, sentence)
    }
    /// Owner, 8 Dec 2026: "Add the Rate AMK". Only after five days and real use; at most three times, 120 days apart.
    func testRatePromptWaitsForRealUse() {
        let day = RatePrompt.day
        var state = RatePrompt.State()
        XCTAssertFalse(RatePrompt.due(state, now: 0))
        for i in 0..<19 { state = RatePrompt.used(state, now: Double(i), success: true) }
        XCTAssertFalse(RatePrompt.due(state, now: 6 * day), "19 picks are not enough")
        state = RatePrompt.used(state, now: 20, success: true)
        XCTAssertFalse(RatePrompt.due(state, now: 4 * day), "not before five days")
        XCTAssertTrue(RatePrompt.due(state, now: 5 * day))
        state = RatePrompt.asked(state, now: 5 * day)
        XCTAssertFalse(RatePrompt.due(state, now: 100 * day))
        XCTAssertTrue(RatePrompt.due(state, now: 125 * day))
        state = RatePrompt.asked(RatePrompt.asked(state, now: 125 * day), now: 250 * day)
        XCTAssertFalse(RatePrompt.due(state, now: 1_000 * day), "never more than three times")
        // A keyboard without Full Access records no picks: five app openings count instead.
        var opened = RatePrompt.State()
        for i in 0..<5 { opened = RatePrompt.used(opened, now: Double(i) * day, success: false) }
        XCTAssertTrue(RatePrompt.due(opened, now: 5 * day))
        let defaults = UserDefaults(suiteName: "amk-rate-test")!
        defer { defaults.removePersistentDomain(forName: "amk-rate-test") }
        RatePrompt.save(state, defaults)
        XCTAssertEqual(RatePrompt.load(defaults), state)
    }
    /// Owner, 9 Dec 2026: a long note showed "Select the text you want to translate" instead of translating.
    func testLongNotesTranslateTheSentenceAroundTheCursor() {
        let long = String(repeating: "Una frase larga de relleno. ", count: 40)
        func span(_ before: String, _ after: String) -> PhraseEditing.Span? {
            PhraseEditing.visibleSpan(from: .init(before: long + before, after: after + long, selection: ""), limit: 1000)
        }
        XCTAssertEqual(span("Me gusta mucho ", "este libro. "), .init(text: "Me gusta mucho este libro.", afterCursor: "este libro.", partial: true))
        // Just after a full stop: the sentence just written, with its space, and nothing after the cursor.
        XCTAssertEqual(span("Hoy hace sol. ", ""), .init(text: "Hoy hace sol. ", afterCursor: "", partial: true))
        XCTAssertEqual(span("Hoy hace sol!", ""), .init(text: "Hoy hace sol!", afterCursor: "", partial: true))
        // A line break ends a sentence too.
        XCTAssertEqual(span("Lista\nleche y pan", "\nhuevos"), .init(text: "leche y pan", afterCursor: "", partial: true))
        // One word is not a phrase; a selection always wins; a short note is still translated whole.
        XCTAssertNil(span("Hola", "."))
        XCTAssertNil(PhraseEditing.visibleSpan(from: .init(before: long, after: "", selection: long), limit: 1000))
        XCTAssertEqual(PhraseEditing.visibleSpan(from: .init(before: "Hola. ", after: "Qué tal", selection: ""), limit: 1000)?.partial, false)
    }
    func testPhrasePreviewAndSelectedTextNeverMoveTheHostCursor() {
        let context = PhraseEditing.Context(before: "Hola 🦉. ", after: "Otra frase.", selection: "")
        XCTAssertEqual(PhraseEditing.visibleSpan(from: context, limit: 100),
                       .init(text: "Hola 🦉. Otra frase.", afterCursor: "Otra frase."))
        XCTAssertNil(PhraseEditing.visibleSpan(from: context, limit: 5))
        let selected = PhraseEditing.Context(before: "before ", after: " after", selection: "👩🏽‍💻 sí")
        let expected = PhraseEditing.Span(text: selected.selection, afterCursor: "")
        XCTAssertEqual(PhraseEditing.readSpan(from: selected, limit: 100) { _ in XCTFail("Caret moved"); return nil }, expected)
        XCTAssertNil(PhraseEditing.readSpan(from: selected, limit: 1) { _ in XCTFail("Caret moved"); return nil })
    }
    func testUnconfirmedCursorMoveCannotBecomeAPhraseEdit() {
        let context = PhraseEditing.Context(before: "Hola 🦉.", after: " Fin.", selection: "")
        var moves: [Int] = []
        let delayed = PhraseEditing.readSpan(from: context, limit: 100) { delta in
            moves.append(delta)
            return context // The host has not acknowledged the cursor move.
        }
        XCTAssertNil(delayed)
        XCTAssertEqual(moves, [-context.before.utf16.count])
        let changed = PhraseEditing.Context(before: "", after: "unrelated draft", selection: "")
        XCTAssertNil(PhraseEditing.readSpan(from: context, limit: 100) { _ in changed })
    }
    func testTurkishAndCommonSpelling() {
        XCTAssertTrue(AMKCore.languages.contains("tr"))
        XCTAssertEqual(AMKCore.fold("ışık"), "isik")
        XCTAssertEqual(AMKCore.caseLike("iyi", "I", language: "tr"), "İyi")
        XCTAssertEqual(AMKCore.replacement(before: "hello ", selected: "", after: "", expected: "hello", value: "iyi", sentenceCase: true, preserveCase: false, language: "tr")?.text, "İyi ")
        let candidates = [AMKCore.Candidate(word: "hola", language: "es", score: AMKCore.score(word: "hola", token: "Hola", rank: 88, context: 0)), AMKCore.Candidate(word: "holà", language: "fr", score: AMKCore.score(word: "holà", token: "Hola", rank: 11681, context: 0)), AMKCore.Candidate(word: "holá", language: "es", score: AMKCore.score(word: "holá", token: "Hola", rank: 65843, context: 0))]
        XCTAssertEqual(AMKCore.top(candidates, prefix: "Hola").map(\.word), ["hola"])
        XCTAssertGreaterThan(AMKCore.score(word: "café", token: "cafe", rank: 1000, context: 0), AMKCore.score(word: "cafeteria", token: "cafe", rank: 10, context: 0))
    }
    func testSuggestionSpacingAndIdentifiers() {
        XCTAssertEqual(SuggestionEditing.plan(before: "hel", selected: "", after: "", expected: "hel", word: "hello", prose: true)?.text, "hello ")
        XCTAssertEqual(SuggestionEditing.plan(before: "hel", selected: "", after: " world", expected: "hel", word: "hello", prose: true)?.consumeSpace, true)
        XCTAssertEqual(SuggestionEditing.plan(before: "hel", selected: "", after: ".", expected: "hel", word: "hello", prose: true)?.text, "hello")
        XCTAssertEqual(SuggestionEditing.plan(before: "hel", selected: "", after: "", expected: "hel", word: "hello", prose: false)?.text, "hello")
        XCTAssertNil(SuggestionEditing.plan(before: "user_hel", selected: "", after: "", expected: "hel", word: "hello", prose: true))
        XCTAssertNil(SuggestionEditing.plan(before: "hel", selected: "", after: "lo", expected: "hel", word: "hello", prose: true))
        XCTAssertTrue(SuggestionEditing.closingPunctuation("!"))
        XCTAssertFalse(SuggestionEditing.closingPunctuation("_"))
    }
    func testOnlinePhraseTranslationAcceptsCloudRunHostnamesOnly() {
        for host in ["amk-owl-example.run.app", "amk-owl-123.europe-west1.run.app", "amk-owl-example-ew.a.run.app"] {
            XCTAssertEqual(OnlinePhraseTranslation.endpoint(forHost: host)?.absoluteString, "https://\(host)/translate")
        }
        for host in ["run.app", "example.com", "example.run.app.evil.example", "example.run.app/path",
                     "example.run.app:443", "https://example.run.app", "example.run.app\n"] {
            XCTAssertNil(OnlinePhraseTranslation.endpoint(forHost: host))
        }
    }

    func testOnlinePhraseTranslationBodyLimitHandlesExactAndOversizedStreams() async throws {
        func body(_ count: Int) -> AsyncStream<UInt8> {
            AsyncStream { continuation in
                for _ in 0..<count { continuation.yield(120) }
                continuation.finish()
            }
        }
        let exact = try await OnlinePhraseTranslation.boundedBody(body(256), limit: 256)
        let oversized = try await OnlinePhraseTranslation.boundedBody(body(257), limit: 256)
        XCTAssertEqual(exact, Data(repeating: 120, count: 256))
        XCTAssertNil(oversized)
    }

    func testOnlinePhraseTranslationRequiresNewOptIn() throws {
        let name = "amk-online-phrase-" + UUID().uuidString
        let defaults = try XCTUnwrap(UserDefaults(suiteName: name))
        defer { defaults.removePersistentDomain(forName: name) }
        defaults.set("old-opt-in", forKey: "phrase-translation-generation")
        let preferences = AMKPreferences(local: defaults, shared: nil, sharedDirectory: nil)
        XCTAssertTrue(preferences.onlinePhraseCode.isEmpty)
        XCTAssertFalse(OnlinePhraseTranslation.validCode(preferences.onlinePhraseCode))
        let betaCode = String(repeating: "A", count: 43)
        let trialCode = String(repeating: "B", count: 43)
        XCTAssertTrue(OnlinePhraseTranslation.validCode(betaCode))
        XCTAssertFalse(OnlinePhraseTranslation.validCode(String(repeating: "A", count: 43) + "\n"))
        preferences.onlinePhraseCode = betaCode
        preferences.onlinePhraseTrialCode = trialCode
        XCTAssertEqual(preferences.onlinePhraseCode, trialCode)
        XCTAssertFalse(preferences.allowsOnlineTranslation)
        preferences.allowsOnlineTranslation = true
        XCTAssertTrue(AMKPreferences(local: defaults, shared: nil, sharedDirectory: nil).allowsOnlineTranslation)
        preferences.invalidateTrialCode(betaCode)
        XCTAssertEqual(preferences.onlinePhraseCode, trialCode)
        preferences.invalidateTrialCode(trialCode)
        XCTAssertEqual(preferences.onlinePhraseCode, betaCode)
    }
    func testDeleteMyDataClearsTheAppAndTheKeyboardCopies() throws {
        let directory = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        let names = (0..<3).map { _ in "amk-delete-" + UUID().uuidString }
        let appLocal = UserDefaults(suiteName: names[0])!, keyboardLocal = UserDefaults(suiteName: names[1])!, shared = UserDefaults(suiteName: names[2])!
        defer { for name in names { UserDefaults(suiteName: name)?.removePersistentDomain(forName: name) }; try? FileManager.default.removeItem(at: directory) }
        let keyboard = AMKPreferences(local: keyboardLocal, shared: shared, sharedDirectory: directory)
        let app = AMKPreferences(local: appLocal, shared: shared, sharedDirectory: directory)
        keyboard.toggleFavorite(FavoriteWord(word: "Cennet", language: "tr", origin: "", meanings: []))
        app.reload(); XCTAssertTrue(app.isFavorite("cennet", language: "tr"))
        app.deleteAllData()
        XCTAssertFalse(app.isFavorite("cennet", language: "tr"))
        keyboard.reload()
        XCTAssertFalse(keyboard.isFavorite("cennet", language: "tr"))
        XCTAssertFalse(AMKPreferences(local: keyboardLocal, shared: shared, sharedDirectory: directory).isFavorite("cennet", language: "tr"))
    }

    func testPlusShowsOnceThirtyCloudPhrasesAreUsedWhateverTheTier() {
        for used in -1..<30 {
            XCTAssertFalse(CloudSession.showPlus(used: used, resetOn: "2027-01-01", today: "2026-12-10", purchased: false))
        }
        XCTAssertTrue(CloudSession.showPlus(used: 30, resetOn: "2027-01-01", today: "2026-12-10", purchased: false))
        XCTAssertTrue(CloudSession.showPlus(used: 31, resetOn: "", today: "2026-12-10", purchased: false))
        XCTAssertFalse(CloudSession.showPlus(used: 45, resetOn: "2027-01-01", today: "2027-01-01", purchased: false))
        XCTAssertTrue(CloudSession.showPlus(used: 0, resetOn: "2027-01-01", today: "2026-12-10", purchased: true))
        XCTAssertEqual(CloudSession.usedPhrases(reported: 31, tier: "plus", remaining: 1469), 31)
        XCTAssertEqual(CloudSession.usedPhrases(reported: -1, tier: "plus", remaining: 1470), 30)
        XCTAssertEqual(CloudSession.usedPhrases(reported: -1, tier: "free", remaining: 0), 30)
        XCTAssertEqual(CloudSession.usedPhrases(reported: -1, tier: "free", remaining: -1), -1)
    }

    func testCloudSessionTokensAndPlusDisplayState() throws {
        let mac = String(repeating: "m", count: 43)
        XCTAssertTrue(CloudSession.validToken("v2.eyJ2IjoyfQ." + mac))
        XCTAssertFalse(CloudSession.validToken("v1.eyJ2IjoyfQ." + mac))
        XCTAssertFalse(CloudSession.validToken("v2.eyJ2IjoyfQ." + mac + "\n"))
        XCTAssertFalse(CloudSession.validToken("v2..x" + mac))
        XCTAssertFalse(OnlinePhraseTranslation.validCode("v2.eyJ2IjoyfQ." + mac))
        let name = "amk-cloud-state-" + UUID().uuidString
        let defaults = try XCTUnwrap(UserDefaults(suiteName: name))
        defer { defaults.removePersistentDomain(forName: name) }
        let preferences = AMKPreferences(local: defaults, shared: nil, sharedDirectory: nil)
        XCTAssertEqual(preferences.cloudTier, "free")
        XCTAssertEqual(preferences.cloudRemaining, -1)
        preferences.cloudTier = "plus"; preferences.cloudRemaining = 12; preferences.cloudResetOn = "2027-01-01"
        let reloaded = AMKPreferences(local: defaults, shared: nil, sharedDirectory: nil)
        XCTAssertEqual(reloaded.cloudTier, "plus")
        XCTAssertEqual(reloaded.cloudRemaining, 12)
        XCTAssertEqual(reloaded.cloudResetOn, "2027-01-01")
    }
    func testFreeLimitStripMessageAndKeyboardPlusStatus() {
        let reset = CloudSession.resetLabel("2027-01-01", locale: Locale(identifier: "en_US"))
        XCTAssertEqual(reset, "Jan 1")
        XCTAssertEqual(CloudSession.resetLabel("not a date"), "not a date")
        // The free-cap strip message names the reset date, says offline still works and where to get AMK Plus.
        let free = CloudSession.limitMessage(tier: "free", reset: reset)
        XCTAssertEqual(free, "Monthly limit reached, resets Jan 1. Offline translation still works. Open AMK for AMK Plus.")
        XCTAssertFalse(free.contains("€"), "the keyboard never shows prices")
        XCTAssertEqual(CloudSession.limitMessage(tier: "plus", reset: reset), "This month's fair-use limit is reached. Cloud translation resumes Jan 1.")
        XCTAssertEqual(CloudSession.limitMessage(tier: "family", reset: reset), CloudSession.limitMessage(tier: "plus", reset: reset))
        // The keyboard's AMK Plus section: status and a pointer to the app, never prices or purchase controls.
        XCTAssertEqual(CloudSession.keyboardStatus(tier: "free", remaining: 12, reset: reset, allowsOnline: true), [
            "Cloud translations: 12 of 30 left this month · resets Jan 1",
            "Offline dictionaries and on-device translation stay free and unlimited.",
            "Open the AMK app to get AMK Plus.",
        ])
        XCTAssertEqual(CloudSession.keyboardStatus(tier: "free", remaining: -1, reset: reset, allowsOnline: false).first,
                       "Cloud translation is off. Allow online translation in the AMK app to use it.")
        XCTAssertEqual(CloudSession.keyboardStatus(tier: "family", remaining: 700, reset: reset, allowsOnline: true),
                       ["You have AMK Plus Family.", "Offline dictionaries and on-device translation stay free and unlimited."])
        for tier in ["free", "plus", "family"] {
            XCTAssertFalse(CloudSession.keyboardStatus(tier: tier, remaining: 0, reset: reset, allowsOnline: true).joined().contains("€"))
        }
    }
    func testPlusScreenStatusShowsPlanAndRemainingAllowance() {
        XCTAssertEqual(CloudSession.planStatus(tier: "free", remaining: 12, reset: "Jan 1"), "Your plan: Free · 12 of 30 cloud translations left this month · resets Jan 1")
        XCTAssertEqual(CloudSession.planStatus(tier: "plus", remaining: 1488, reset: "Jan 1"), "Your plan: AMK Plus · 1488 of 1500 cloud translations left this month · resets Jan 1")
        XCTAssertEqual(CloudSession.planStatus(tier: "family", remaining: 1500, reset: "Jan 1"), "Your plan: AMK Plus Family · 1500 of 1500 cloud translations left this month · resets Jan 1")
        XCTAssertEqual(CloudSession.planStatus(tier: "free", remaining: -1, reset: ""), "Your plan: Free · 30 cloud translations a month")
    }
    func testUndoAnchorsExpiryAndEmoji() {
        var edit = EditingState()
        edit.remember(context: "say ", after: "!", inserted: "👩🏽‍💻 ", original: "he", now: 10)
        XCTAssertTrue(edit.valid(before: "say 👩🏽‍💻 ", after: "!", now: 11))
        XCTAssertEqual(edit.deleteCount, 2)
        XCTAssertEqual(edit.restore, "he")
        XCTAssertFalse(edit.valid(before: "other 👩🏽‍💻 ", after: "!", now: 11))
        XCTAssertFalse(edit.valid(before: "say 👩🏽‍💻 ", after: "?", now: 11))
        XCTAssertFalse(edit.valid(before: "say 👩🏽‍💻 ", after: "!", selected: "x", now: 11))
        XCTAssertFalse(edit.valid(before: "say 👩🏽‍💻 ", after: "!", now: 26))
        edit.clear()
        XCTAssertFalse(edit.valid(before: "say 👩🏽‍💻 ", after: "!", now: 11))
    }
    // P6 item 5: build 39 decoded a 3.8 MB catalog on the emoji tap and iOS killed the extension.
    func testEmojiGridAndSearchStayWithinTheExtensionMemoryBudget() throws {
        let before = try XCTUnwrap(MemoryFootprint.megabytes())
        let groups = EmojiCatalog.loadGroups()
        let afterGrid = try XCTUnwrap(MemoryFootprint.megabytes())
        XCTAssertEqual(groups.joined().count, 3773)
        XCTAssertLessThan(afterGrid - before, MemoryFootprint.emojiDataBudgetMegabytes, "Opening emoji decodes only the grid")
        let index = EmojiCatalog.SearchIndex.shared()
        let afterSearch = try XCTUnwrap(MemoryFootprint.megabytes())
        XCTAssertEqual(index.lineCount, 3773, "emoji-search.txt must follow the grid order")
        // 9 Dec 2026: an in-memory keyword index added 15-20 MB and iOS killed the keyboard; the file is now searched in place.
        XCTAssertLessThan(afterSearch - afterGrid, 2, "Searching emoji keywords reads the mapped file, not a copy")
        XCTAssertTrue(index.search("szív").contains { $0.value == "❤️" })
        XCTAssertTrue(index.search("Fröhlich").contains { $0.value == "😀" }, "Keywords and queries fold the same way")
        XCTAssertTrue(index.search("red heart").contains { $0.value == "❤️" })
        XCTAssertTrue(index.search("❤️").contains { $0.value == "❤️" }, "An emoji typed into search finds itself")
    }
    // 9 Dec 2026: one typo word list per enabled language stayed resident; each must stay compact.
    func testTypoWordListsStayCompact() throws {
        let rows = (0..<TypoSuggestions.commonRank).map { i in ("Pálabra\(i)", "palabra\(i)", i) }
        let before = try XCTUnwrap(MemoryFootprint.megabytes())
        let list = TypoSuggestions.WordList(language: "es", rows: rows)
        let after = try XCTUnwrap(MemoryFootprint.megabytes())
        XCTAssertEqual(list.count, TypoSuggestions.commonRank)
        XCTAssertLessThan(after - before, 3, "A 20,000-word list stays under 3 MB")
        XCTAssertEqual(list.rank("palabra123"), 123)
        XCTAssertEqual(list.word("palabra123"), "Pálabra123", "Native spellings survive")
        XCTAssertNil(list.rank("palabra"))
        let plain = TypoSuggestions.WordList(language: "en", rows: [("the", "the", 1), ("The", "the", 2), ("cat", "cat", 3)])
        XCTAssertEqual(plain.count, 2, "The first spelling per folded form wins")
        XCTAssertEqual(plain.word("the"), "the"); XCTAssertEqual(plain.rank("cat"), 3)
    }
    // 9 Dec 2026: the keyboard was killed at 59-69 MB; decoding all bundled origins kept several MB resident.
    func testBundledOriginsAreSearchedInPlace() throws {
        let before = try XCTUnwrap(MemoryFootprint.megabytes())
        let origins = BundledOrigins()
        XCTAssertGreaterThan(origins.count, 20000)
        XCTAssertTrue(origins.text(for: "tr:cennet")?.contains("Ottoman Turkish") == true)
        XCTAssertNil(origins.text(for: "tr:cenne"), "Only whole keys match")
        XCTAssertNil(origins.text(for: "zz:nothing"))
        XCTAssertTrue(origins.text(for: "de:a")?.contains("\n") == true, "Escaped line breaks are restored")
        XCTAssertEqual(DeviceText.bundledOrigin("tr", "Cennet"), origins.text(for: "tr:cennet"), "Lookups fold the word")
        let after = try XCTUnwrap(MemoryFootprint.megabytes())
        XCTAssertLessThan(after - before, 2, "Origins stay in the mapped file")
    }
    // P6 items 2 and 3. Same rows and answers as the parity section of tests/TypoAndLanguageTest.java
    // (tests/fixtures/mini-lexicon.tsv, real ranks), so both platforms behave alike.
    func testTypoAndLanguageParity() {
        let rows: [String: [(String, String, Int)]] = [
            "de": [("ich", "ich", 1), ("ist", "ist", 4), ("die", "die", 7), ("der", "der", 10), ("im", "im", 64), ("danke", "danke", 98), ("glaube", "glaube", 180), ("fall", "fall", 349), ("katze", "katze", 1772), ("herbst", "herbst", 5804)],
            "en": [("you", "you", 1), ("i", "i", 2), ("the", "the", 3), ("to", "to", 4), ("a", "a", 5), ("that", "that", 9), ("this", "this", 17), ("they", "they", 42), ("like", "like", 43), ("go", "go", 47), ("will", "will", 64), ("think", "think", 67), ("would", "would", 86), ("then", "then", 91), ("love", "love", 123), ("am", "am", 130), ("thank", "thank", 131), ("home", "home", 168), ("done", "done", 202), ("hello", "hello", 203), ("coming", "coming", 212), ("case", "case", 354), ("die", "die", 358), ("fall", "fall", 673), ("government", "government", 894), ("cat", "cat", 1041), ("cash", "cash", 1059), ("example", "example", 1543), ("receive", "receive", 2412), ("thus", "thus", 3345)],
            "es": [("de", "de", 1), ("a", "a", 4), ("la", "la", 5), ("el", "el", 6), ("y", "y", 7), ("por", "por", 12), ("con", "con", 19), ("quiero", "quiero", 67), ("gracias", "gracias", 70), ("voy", "voy", 80), ("hola", "hola", 88), ("casa", "casa", 91), ("ir", "ir", 128), ("amigo", "amigo", 192), ("días", "dias", 199), ("caso", "caso", 288), ("buenos", "buenos", 363), ("playa", "playa", 1619)],
        ]
        let lists = rows.mapValues { TypoSuggestions.WordList(language: "", rows: $0) }
        func pick(_ codes: String...) -> [TypoSuggestions.WordList] { codes.map { TypoSuggestions.WordList(language: $0, rows: rows[$0] ?? []) } }
        func top(_ token: String, _ detected: String?, _ codes: String...) -> String? {
            TypoSuggestions.corrections(token, lists: codes.map { TypoSuggestions.WordList(language: $0, rows: rows[$0] ?? []) }, detected: detected, layout: "QWERTY", limit: 3).first?.word
        }
        func detect(_ text: String, _ codes: [String]) -> String? {
            LanguageDetector.detect(text, enabled: codes) { code, folded in lists[code]?.rank(folded) }
        }
        XCTAssertEqual(top("ths", "en", "en"), "the")
        XCTAssertEqual(top("hte", "en", "en"), "the")
        XCTAssertEqual(top("helllo", "en", "en"), "hello")
        XCTAssertEqual(top("graicas", "es", "es", "en"), "gracias")
        XCTAssertEqual(top("cass", "es", "es", "en"), "casa")
        XCTAssertEqual(top("cass", "en", "es", "en"), "case")
        XCTAssertEqual(TypoSuggestions.split("theexample", lists: pick("en"), detected: "en")?.word, "the example")
        XCTAssertEqual(TypoSuggestions.split("buenosdias", lists: pick("es"), detected: "es")?.word, "buenos días")
        XCTAssertEqual(TypoSuggestions.split("Iloveyou", lists: pick("en"), detected: nil)?.word, "I love you")
        XCTAssertEqual(detect("I think I will fall ", ["en", "de"]), "en")
        XCTAssertEqual(detect("Ich glaube die Katze ", ["en", "de"]), "de")
        XCTAssertEqual(detect("Voy a la playa con ", ["es", "en"]), "es")
        XCTAssertNil(detect("die ", ["en", "de"]))
        XCTAssertEqual(LanguageDetector.recentWords("I would like to sp"), ["I", "would", "like", "to"])
        // Rare listed words: only clear misspellings get a fix (ranks from the v2 packs).
        XCTAssertTrue(TypoSuggestions.rareWord("goverment", sentenceStart: false, bestRank: 45501, commonCompletion: false, personalWord: false))
        XCTAssertEqual(TypoSuggestions.rareCorrections("goverment", lists: pick("en"), detected: "en", layout: "QWERTY", typedRank: 45501, limit: 2).first?.word, "government")
        XCTAssertEqual(TypoSuggestions.rareCorrections("comming", lists: pick("en"), detected: "en", layout: "QWERTY", typedRank: 37785, limit: 2).first?.word, "coming")
        XCTAssertFalse(TypoSuggestions.rareWord("aback", sentenceStart: false, bestRank: 25000, commonCompletion: false, personalWord: false))
        // The trigger leaves real words, partial words, names, acronyms and personal words alone.
        XCTAssertFalse(TypoSuggestions.needsHelp("hel", sentenceStart: false, bestRank: nil, commonCompletion: true, personalWord: false))
        XCTAssertFalse(TypoSuggestions.needsHelp("thus", sentenceStart: false, bestRank: 3345, commonCompletion: false, personalWord: false))
        XCTAssertFalse(TypoSuggestions.needsHelp("Maria", sentenceStart: false, bestRank: nil, commonCompletion: false, personalWord: false))
        XCTAssertFalse(TypoSuggestions.needsHelp("NASA", sentenceStart: true, bestRank: nil, commonCompletion: false, personalWord: false))
        XCTAssertFalse(TypoSuggestions.needsHelp("Zsofi", sentenceStart: false, bestRank: nil, commonCompletion: false, personalWord: true))
        XCTAssertTrue(TypoSuggestions.needsHelp("ths", sentenceStart: false, bestRank: 66955, commonCompletion: false, personalWord: false))
        // Corrections lead the strip, a split included; the detected language's completions come next.
        var fix = AMKCore.Candidate(word: "the", language: "en", score: AMKCore.correctionScore(0.65)); fix.correction = true
        var apart = AMKCore.Candidate(word: "the example", language: "en", score: AMKCore.correctionScore(0.9)); apart.correction = true
        let weak = AMKCore.Candidate(word: "thsomething", language: "en", score: AMKCore.score(word: "thsomething", token: "ths", rank: 90000, context: 0, detected: true))
        XCTAssertEqual(AMKCore.top([weak, apart, fix], prefix: "ths").map(\.word), ["the", "the example", "thsomething"])
        let casa = AMKCore.Candidate(word: "casa", language: "es", score: AMKCore.score(word: "casa", token: "cas", rank: 91, context: 0, detected: false))
        let english = AMKCore.Candidate(word: "case", language: "en", score: AMKCore.score(word: "case", token: "cas", rank: 354, context: 0, detected: true))
        XCTAssertEqual(AMKCore.top([casa, english], prefix: "cas").first?.word, "case")
    }
    func testCompleteEmojiCatalog() {
        let entries = EmojiCatalog.groups.flatMap { $0 }
        XCTAssertEqual(entries.count, 3773)
        XCTAssertEqual(Set(entries.map(\.value)).count, 3773)
        XCTAssertTrue(entries.allSatisfy { !$0.label.isEmpty })
        XCTAssertTrue(entries.contains { $0.value == "👩🏽‍💻" })
        XCTAssertTrue(entries.contains { $0.value == "🇭🇺" })
    }
    func testPhraseAndRetainedMeaningPolicy() {
        let sense = ConversationLexicon.Sense(id: "one", concept: "thank you", terms: ["en": ["thank you"]])
        let lexicon = ConversationLexicon(senses: [sense], labels: [:])
        XCTAssertEqual(lexicon.phrasePrefix(before: "say thank y", word: "thank you"), "thank y")
        XCTAssertEqual(lexicon.phrasePrefix(before: "user_thank y", word: "thank you"), "")
        // Owner, 8 Dec 2026: a missing-space correction can be picked ("Holacomo" → "Hola como").
        XCTAssertEqual(lexicon.phrasePrefix(before: "Holacomo", word: "Hola como"), "Holacomo")
        XCTAssertEqual(lexicon.phrasePrefix(before: "ya Azutolso", word: "Az utolsó"), "Azutolso")
        let plan = SuggestionEditing.plan(before: "Holacomo", selected: "", after: "", expected: "Holacomo", word: "Hola como", prose: true)
        XCTAssertEqual(plan?.deleteBefore, 8); XCTAssertEqual(plan?.text, "Hola como ")
        XCTAssertEqual(lexicon.completedPhrase(before: "Thank you! ", enabled: ["en"]), "Thank you")
        XCTAssertEqual(AMKCore.replacement(before: "Thank you! ", selected: "", after: "", expected: "Thank you", value: "gracias", sentenceCase: true, preserveCase: false)?.text, "Gracias! ")
    }
    func testAccentFolding() {
        XCTAssertEqual(AMKCore.fold("mañana"), "manana")
        XCTAssertEqual(AMKCore.fold("köszönöm"), "koszonom")
        XCTAssertEqual(AMKCore.fold("Straße"), "strasse")
        XCTAssertEqual(AMKCore.fold("ŐŰ"), "ou")
    }
    func testWordReplacementPreservesSuffix() {
        XCTAssertEqual(AMKCore.replacement(before: "hello  ", selected: "", after: "", expected: "hello", value: "hola"), AMKCore.Replacement(deleteCharacters: 7, text: "hola  ", selection: false))
        XCTAssertEqual(AMKCore.replacement(before: "hello! ", selected: "", after: "", expected: "hello", value: "bonjour"), AMKCore.Replacement(deleteCharacters: 7, text: "bonjour! ", selection: false))
        XCTAssertEqual(AMKCore.replacement(before: "e\u{301} ", selected: "", after: "", expected: "e\u{301}", value: "a"), AMKCore.Replacement(deleteCharacters: 2, text: "a ", selection: false))
    }
    func testStaleAndPartialWordRejected() {
        XCTAssertNil(AMKCore.replacement(before: "changed ", selected: "", after: "", expected: "hello", value: "hola"))
        XCTAssertNil(AMKCore.replacement(before: "hel", selected: "", after: "lo", expected: "hel", value: "hola"))
        XCTAssertNil(AMKCore.replacement(before: "hello123", selected: "", after: "", expected: "hello", value: "hola"))
    }
    func testSelectedWord() {
        XCTAssertEqual(AMKCore.replacement(before: "say ", selected: "hello", after: ".", expected: "hello", value: "ciao"), AMKCore.Replacement(deleteCharacters: 0, text: "ciao", selection: true))
    }
    func testLiteralPrefixFilter() {
        let result = AMKCore.top([.init(word: "menstruation", language: "en", score: 999999), .init(word: "message", language: "en", score: 1)], prefix: "mes")
        XCTAssertEqual(result.first?.word, "message")
    }
    func testAccentRankBoost() {
        XCTAssertGreaterThan(AMKCore.score(word: "café", token: "cafe", rank: 1000, context: 0), AMKCore.score(word: "cafeteria", token: "cafe", rank: 10, context: 0))
    }
    func testOmittedApostrophesRemainExplicitCandidates() {
        for (typed, expected) in [("dont","don't"),("id","I'd"),("ill","I'll"),("youre","you're")] {
            XCTAssertTrue(AMKCore.top(AMKCore.contractions(typed, enabled: ["en"]), prefix: typed, limit: 40).contains { $0.word == expected })
        }
        XCTAssertTrue(AMKCore.contractions("dont", enabled: ["hu"]).isEmpty)
        let words = AMKCore.top(AMKCore.contractions("ill", enabled: ["en"]) + [.init(word: "ill", language: "en", score: 100000)], prefix: "ill", limit: 40).map(\.word)
        XCTAssertTrue(words.contains("ill")); XCTAssertTrue(words.contains("I'll"))
    }
    func testNativeScriptReadingsAndDefaults() {
        for (typed, word, reading) in [("nihao","你好","nǐ hǎo"),("arigatou","ありがとう","arigatou"),("namaste","नमस्ते","namaste")] {
            let candidate = AMKCore.Candidate(word: word, language: "ja", score: 240000, reading: reading)
            XCTAssertEqual(AMKCore.top([candidate], prefix: typed).first?.word, word)
            XCTAssertTrue(AMKCore.top([candidate], prefix: "xyz").isEmpty)
        }
        XCTAssertNotEqual(AMKCore.fold("か"), AMKCore.fold("が"))
        XCTAssertNotEqual(AMKCore.fold("नमस्ते"), AMKCore.fold("नमस्त"))
        XCTAssertEqual(AMKCore.defaultLanguage("zh-TW"), "zh-Hant")
        XCTAssertEqual(AMKCore.defaultLanguage("zh-Hans-CN"), "zh-Hans")
        XCTAssertEqual(AMKCore.defaultLanguage("ja-JP"), "ja")
        XCTAssertEqual(AMKCore.defaultLanguage("hi-IN"), "hi")
    }
    func testWouldRequiresContextFromPackagedPolicy() {
        let lexicon = ConversationLexicon.load()
        XCTAssertFalse(lexicon.senses.isEmpty, "Conversation policy must load from this target's resource bundle")
        XCTAssertTrue(lexicon.requiresContext("en", "would"))
        XCTAssertTrue(lexicon.requiresContext("en", "WOULD"))
        XCTAssertFalse(lexicon.requiresContext("es", "would"))
        XCTAssertFalse(lexicon.requiresContext("en", "coffee"))
    }
    func testDecodedContextPolicyPreservesLanguageAndCase() throws {
        let data = Data(#"{"senses":[],"labels":{},"contextRequired":{"en":["would"]}}"#.utf8)
        let lexicon = try JSONDecoder().decode(ConversationLexicon.self, from: data)
        XCTAssertTrue(lexicon.requiresContext("en", "WOULD"))
        XCTAssertFalse(lexicon.requiresContext("hu", "would"))
        XCTAssertFalse(lexicon.requiresContext(nil, "would"))
    }
    func testKeyboardLayoutsAndPreferenceValidation() {
        for layout in AMKPreferences.keyboardLayouts {
            let letters = AMKPreferences.letterRows(layout).flatMap { $0 }
            XCTAssertEqual(letters.count, 26)
            XCTAssertEqual(Set(letters), Set(Array("abcdefghijklmnopqrstuvwxyz").map(String.init)))
        }
        XCTAssertEqual(AMKPreferences.letterRows("AZERTY")[1].last, "m")
        XCTAssertEqual(AMKPreferences.letterRows("QWERTZ")[0][5], "z")
        let name = "layout-test-" + UUID().uuidString
        let defaults = UserDefaults(suiteName: name)!
        defer { defaults.removePersistentDomain(forName: name) }
        let preferences = AMKPreferences(local: defaults, shared: nil, sharedDirectory: nil)
        XCTAssertEqual(preferences.keyboardLayout, "QWERTY")
        preferences.keyboardLayout = "AZERTY"
        XCTAssertEqual(AMKPreferences(local: defaults, shared: nil, sharedDirectory: nil).keyboardLayout, "AZERTY")
        preferences.keyboardLayout = "invalid"
        XCTAssertEqual(preferences.keyboardLayout, "AZERTY")
        XCTAssertTrue(AMKCore.accents("e", enabled: ["en"]).contains("é"))
    }

}


extension AMKCoreTests {
    func testAndroidParityWordFormattingAndExploration() {
        XCTAssertEqual(WordDetailsPresentation.meaning("the earth"), "– The earth.")
        XCTAssertEqual(WordDetailsPresentation.meaning("Already punctuated!"), "– Already punctuated!")
        XCTAssertEqual(WordDetailsPresentation.meaning("  "), "")
        XCTAssertEqual(WordDetailsPresentation.word(at: 4, in: "An l’été word."), "l’été")
        XCTAssertNil(WordDetailsPresentation.word(at: 2, in: "An l’été word."))
        XCTAssertEqual(WordDetailsPresentation.deleteWordCount("Hi 👩🏽‍💻  "), 3)
        XCTAssertEqual(WordDetailsPresentation.deleteWordCount("one two "), 4)
    }
    func testEgressPolicyBlocksSensitiveFields() {
        XCTAssertTrue(EgressPolicy.fieldAllowed(secure: false, keyboardType: .default, contentType: nil))
        XCTAssertTrue(EgressPolicy.fieldAllowed(secure: false, keyboardType: nil, contentType: nil))
        XCTAssertFalse(EgressPolicy.fieldAllowed(secure: true, keyboardType: .default, contentType: nil))
        for type in [UIKeyboardType.emailAddress, .URL, .webSearch, .numberPad, .decimalPad, .phonePad, .asciiCapableNumberPad, .namePhonePad] {
            XCTAssertFalse(EgressPolicy.fieldAllowed(secure: false, keyboardType: type, contentType: nil))
        }
        for content in [UITextContentType.password, .newPassword, .oneTimeCode, .username, .emailAddress, .URL, .creditCardNumber, .telephoneNumber] {
            XCTAssertFalse(EgressPolicy.fieldAllowed(secure: false, keyboardType: .default, contentType: content))
        }
    }
    /// Fold version 2 (docs/fold-rules.md): AMKCore.fold matches the contract shared with LanguageEngine.fold and the data build.
    func testFoldMatchesTheSharedFoldVectors() throws {
        let url = URL(fileURLWithPath: #filePath).deletingLastPathComponent().appendingPathComponent("../../docs/fold-vectors.json").standardizedFileURL
        let contract = try XCTUnwrap(JSONSerialization.jsonObject(with: Data(contentsOf: url)) as? [String: Any])
        XCTAssertEqual(contract["fold_version"] as? Int, 3)
        let vectors = try XCTUnwrap(contract["vectors"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(vectors.count, 31)
        for vector in vectors {
            let input = vector["input"] as? String ?? ""
            XCTAssertEqual(AMKCore.fold(input), vector["folded"] as? String, input)
        }
        XCTAssertEqual(AMKCore.fold("Άνθρωπος"), "ανθρωποσ"); XCTAssertEqual(AMKCore.fold("Йод"), "йод")
    }
    /// Owner, 13 Dec 2026 ("Telex"): Telex.compose matches docs/telex-vectors.json (scripts/telex.py, Telex.java).
    func testVietnameseAddsTheTelexAlphabet() {
        XCTAssertEqual(KeyboardAppearance.alphabets(["en", "vi"]), ["latin", "telex"])
        XCTAssertFalse(KeyboardAppearance.alphabets(["en", "es"]).contains("telex"))
        XCTAssertTrue(AMKCore.availableLanguages.contains("vi") && AMKCore.keyboardOnly("vi"))
        XCTAssertEqual(KeyboardAppearance.alphabetName("telex"), "Vietnamese Telex")
        XCTAssertEqual(KeyboardAppearance.alphabets(["en", "ar"]), ["latin", "arabic"])
        XCTAssertEqual(KeyboardAppearance.alphabets(["ar"]), ["arabic", "latin"])
        XCTAssertEqual(LanguageDetector.arabic("مرحبا"), true)
        XCTAssertEqual(AMKPreferences.letterRows("Swedish")[1].suffix(2), ["ö", "ä"])
        // Owner, 16 Dec 2026: three layouts offered; a Nordic language brings its own. Same cases as Rc55FeedbackTest.java.
        XCTAssertEqual(AMKPreferences.keyboardLayouts, ["QWERTY", "QWERTZ", "AZERTY"])
        XCTAssertEqual(AMKPreferences.effectiveLayout("QWERTZ", languages: ["es", "da"]), "Danish"); XCTAssertEqual(AMKPreferences.effectiveLayout("AZERTY", languages: ["is", "sv"]), "Swedish")
        XCTAssertEqual(AMKPreferences.effectiveLayout("AZERTY", languages: ["fr"]), "AZERTY"); XCTAssertEqual(AMKPreferences.effectiveLayout("Swedish", languages: ["es"]), "QWERTY")
        XCTAssertEqual(AMKCore.languageDisplayName("ca"), "Valencian")
        // Thai (owner, 12 Dec 2026): Kedmanee in four rows, Shift the second layer; Latin stays reachable.
        XCTAssertEqual(KeyboardAppearance.alphabets(["th"]), ["thai", "latin"])
        XCTAssertTrue(AMKCore.keyboardOnly("th"))
        let thai = KeyboardAppearance.letterRows("QWERTY", alphabet: "thai", scriptKey: true)
        XCTAssertEqual(thai.count, 5); XCTAssertEqual(thai[0].count, 12); XCTAssertEqual(thai[3].first, "⇧"); XCTAssertEqual(thai[3].last, "⌫"); XCTAssertEqual(thai[2][2], "ก")
        XCTAssertEqual(ThaiText.shifted("ภ"), "๓"); XCTAssertEqual(ThaiText.shifted("ะ"), "ธ"); XCTAssertEqual(ThaiText.shifted("ด"), "โ")
        XCTAssertTrue(ThaiText.key("ั") && !ThaiText.key("a")); XCTAssertEqual(ThaiText.variants("ข"), ["ฃ"])
        XCTAssertTrue(LanguageDetector.thai("สวัสดี") && !LanguageDetector.thai("hello"))
        // Nahuatl (owner, 13 Dec 2026): Latin letters with the Classical vowel macrons.
        // Yucatec Maya and K'iche': an apostrophe key before delete on the Latin letters.
        let maya = KeyboardAppearance.withApostrophe(KeyboardAppearance.letterRows("QWERTY", alphabet: "latin", scriptKey: false))
        XCTAssertTrue(KeyboardAppearance.apostropheKey(["es", "quc"])); XCTAssertFalse(KeyboardAppearance.apostropheKey(["es"]))
        XCTAssertEqual(Array(maya[2].suffix(2)), ["'", "⌫"]); XCTAssertEqual(AMKCore.languageDisplayName("quc"), "K'iche'"); XCTAssertTrue(AMKCore.accents("a", enabled: ["yua"]).contains("á"))
        XCTAssertTrue(AMKCore.keyboardOnly("nah")); XCTAssertEqual(KeyboardAppearance.alphabets(["nah"]), ["latin"]); XCTAssertTrue(AMKCore.accents("o", enabled: ["nah"]).contains("ō"))
    }
    /// Owner, 15 Dec 2026: "let's add the suggested languages". Mirrors tests/SecondBatchLanguagesTest.java.
    func testSecondBatchLanguages() {
        for code in ["id", "uk", "qu", "gn"] { XCTAssertTrue(AMKCore.availableLanguages.contains(code) && AMKCore.keyboardOnly(code), code) }
        XCTAssertEqual(AMKCore.languageDisplayName("gn"), "Guaraní"); XCTAssertEqual(AMKCore.languageDisplayName("qu"), "Quechua")
        XCTAssertEqual(KeyboardAppearance.alphabets(["uk"]), ["ukrainian"]); XCTAssertEqual(KeyboardAppearance.alphabets(["en", "uk"]), ["latin", "ukrainian"])
        XCTAssertEqual(KeyboardAppearance.alphabets(["ru", "uk"]), ["cyrillic", "ukrainian"]); XCTAssertEqual(KeyboardAppearance.alphabets(["id"]), ["latin"])
        let rows = KeyboardAppearance.letterRows("QWERTY", alphabet: "ukrainian", scriptKey: false)
        XCTAssertEqual(rows[0].count, 12); XCTAssertEqual(rows[1].count, 11); XCTAssertEqual(rows[2].first, "⇧"); XCTAssertEqual(rows[2].last, "⌫")
        XCTAssertTrue(rows.joined().contains("ї") && rows.joined().contains("є") && rows.joined().contains("'") && !rows.joined().contains("ы"))
        XCTAssertEqual(KeyboardAppearance.alphabetLabel("ukrainian"), "ЇЄ"); XCTAssertTrue(AMKCore.accents("г", enabled: ["uk"]).contains("ґ"))
        XCTAssertEqual(LanguageDetector.cyrillicLanguage("привіт", enabled: ["en", "uk"]), "uk"); XCTAssertEqual(LanguageDetector.cyrillicLanguage("ґанок", enabled: ["ru", "uk"]), "uk")
        XCTAssertEqual(LanguageDetector.cyrillicLanguage("это", enabled: ["ru", "uk"]), "ru"); XCTAssertNil(LanguageDetector.cyrillicLanguage("мама", enabled: ["ru", "uk"]))
        XCTAssertTrue(KeyboardAppearance.apostropheKey(["es", "qu"]) && KeyboardAppearance.apostropheKey(["gn"]) && !KeyboardAppearance.apostropheKey(["id"]))
        XCTAssertTrue(AMKCore.accents("n", enabled: ["qu"]).contains("ñ") && AMKCore.accents("y", enabled: ["gn"]).contains("ỹ"))
        XCTAssertEqual(AMKCore.accents("g", enabled: ["gn"]), ["g\u{0303}"])
        XCTAssertTrue(["hangul", "bengali", "devanagari", "thai"].allSatisfy(KeyboardAppearance.secondLayerShift)); XCTAssertFalse(["latin", "cyrillic", "ukrainian", "urdu"].contains(where: KeyboardAppearance.secondLayerShift))
        XCTAssertEqual(KeyboardAppearance.alphabets(["ur"]), ["urdu", "latin"]); XCTAssertEqual(KeyboardAppearance.alphabets(["en", "ur"]), ["latin", "urdu"])
        let urdu = KeyboardAppearance.letterRows("QWERTY", alphabet: "urdu", scriptKey: false).joined()
        XCTAssertTrue(urdu.contains("ں") && urdu.contains("ھ") && urdu.contains("ے") && urdu.contains("ک") && !urdu.contains("ك")); XCTAssertTrue(AMKCore.accents("ت", enabled: ["ur"]).contains("ٹ"))
        XCTAssertEqual(LanguageDetector.arabicLanguage("میں", enabled: ["ar", "ur"]), "ur"); XCTAssertEqual(LanguageDetector.arabicLanguage("مدرسة", enabled: ["ar", "ur"]), "ar")
        XCTAssertNil(LanguageDetector.arabicLanguage("باب", enabled: ["ar", "ur"])); XCTAssertEqual(LanguageDetector.arabicLanguage("باب", enabled: ["en", "ur"]), "ur")
    }
    /// Owner, 16 Dec 2026: a user's screenshot showed shift and delete squeezed on the Russian letters. Every alphabet and
    /// Latin layout is measured with the weights keyRow draws. Mirrors KeyWidthsTest.java.
    func testKeyWidthsInEveryAlphabet() {
        let alphabets = ["latin", "telex", "cyrillic", "ukrainian", "greek", "arabic", "urdu", "hangul", "bengali", "thai", "devanagari", "pinyin", "zhuyin", "kana", "romaji"]
        for alphabet in alphabets {
            for layout in ["QWERTY", "QWERTZ", "AZERTY"] {
                for script in [false, true] {
                    var all = [KeyboardAppearance.letterRows(layout, alphabet: alphabet, scriptKey: script)]
                    if alphabet == "latin" { all.append(KeyboardAppearance.withApostrophe(all[0])) }
                    for rows in all {
                        let pitch = KeyboardAppearance.pitch(rows)
                        for row in rows.dropLast() {
                            let weights = row.map { KeyboardAppearance.keyWeight($0, in: row, pitch: pitch) }
                            let total = weights.reduce(0, +)
                            let letter = zip(row, weights).filter { $0.0 != "⇧" && $0.0 != "⌫" }.map { $0.1 / total }.min() ?? 1
                            for (key, weight) in zip(row, weights) { XCTAssertGreaterThanOrEqual(weight / total, 1.0 / 13, "\(alphabet)/\(layout): \(key)") }
                            if row.count > 2 && row.first == "⇧" {
                                XCTAssertEqual(row.last, "⌫")
                                XCTAssertGreaterThanOrEqual(weights[0] / total, KeyboardAppearance.minSideKey * letter - 1e-5, "\(alphabet)/\(layout): shift")
                                XCTAssertEqual(weights[0], weights[row.count - 1], accuracy: 1e-5)
                                XCTAssertGreaterThanOrEqual(letter, 0.85 / CGFloat(pitch) - 1e-5, "\(alphabet)/\(layout): shift-row letters")
                            }
                        }
                    }
                }
            }
        }
        let russian = KeyboardAppearance.letterRows("QWERTY", alphabet: "cyrillic", scriptKey: true)
        XCTAssertEqual(KeyboardAppearance.pitch(russian), 11); XCTAssertEqual(KeyboardAppearance.keyWeight("⇧", in: russian[2], pitch: 11), 1.35)
        XCTAssertEqual(KeyboardAppearance.keyWeight("⌫", in: KeyboardAppearance.letterRows("QWERTY", alphabet: "latin", scriptKey: false)[2], pitch: 10), 1.5)
    }
    func testTelexMatchesTheSharedVectors() throws {
        let url = URL(fileURLWithPath: #filePath).deletingLastPathComponent().appendingPathComponent("../../docs/telex-vectors.json").standardizedFileURL
        let contract = try XCTUnwrap(JSONSerialization.jsonObject(with: Data(contentsOf: url)) as? [String: Any])
        let vectors = try XCTUnwrap(contract["vectors"] as? [[String: String]])
        XCTAssertGreaterThanOrEqual(vectors.count, 70)
        for vector in vectors { XCTAssertEqual(Telex.compose(vector["keys"] ?? ""), vector["word"], vector["keys"] ?? "") }
    }
    /// Owner, 16 Dec 2026: selected, the 9 most learned under "Languages", an arrow for the rest, capitals. Same cases as LanguageMenuTest.java.
    func testLanguageMenu() {
        let offered = ["ar", "bn", "ko", "zh-Hans", "zh-Hant", "de", "en", "fr", "hi", "id", "it", "ja", "quc", "pt", "ru", "es", "sv", "th"]
        let order = LanguageMenu.order(offered, on: ["it", "es"])
        XCTAssertEqual(Array(order[0..<2]), ["it", "es"])
        XCTAssertEqual(Array(order[2..<9]), ["en", "fr", "de", "ja", "ko", "hi", "zh-Hans"])
        XCTAssertEqual(Array(order[9...]), ["ar", "bn", "zh-Hant", "id", "quc", "pt", "ru", "sv", "th"])
        XCTAssertEqual(LanguageMenu.mostLearned.count, 9)
        for code in LanguageMenu.mostLearned { XCTAssertTrue(AMKCore.availableLanguages.contains(code), code) }
        XCTAssertTrue(LanguageMenu.listed("it", onAtOpen: ["it"]) && LanguageMenu.listed("ko", onAtOpen: ["it"]) && !LanguageMenu.listed("sv", onAtOpen: ["it"]) && !LanguageMenu.listed("id", onAtOpen: ["it"]))
        XCTAssertTrue(LanguageMenu.listed("bn", onAtOpen: ["it"], expanded: true))
        XCTAssertEqual(LanguageMenu.section("it", onAtOpen: ["it"]), "Selected"); XCTAssertEqual(LanguageMenu.section("en", onAtOpen: ["it"]), "Languages")
        XCTAssertEqual(AMKCore.languageDisplayName("ko", locale: Locale(identifier: "es")), "Coreano"); XCTAssertEqual(AMKCore.languageDisplayName("nb", locale: Locale(identifier: "es")), "Noruego")
        XCTAssertTrue(LanguageMenu.matches("core", shownName: "Coreano", englishName: "Korean", code: "ko") && LanguageMenu.matches("beng", shownName: "Bengalí", englishName: "Bengali", code: "bn"))
        XCTAssertTrue(HangulInput.hasLoneJamo("감ㅅ") && !HangulInput.hasLoneJamo("감사"))
        XCTAssertTrue(LanguageMenu.matches("espa", shownName: "Español", englishName: "Spanish", code: "es") && LanguageMenu.matches("SPAN", shownName: "Español", englishName: "Spanish", code: "es"))
        XCTAssertTrue(LanguageMenu.matches("kiche", shownName: "K'iche'", englishName: "K'iche'", code: "quc") && LanguageMenu.matches("nahu", shownName: "Náhuatl", englishName: "Nahuatl", code: "nah"))
        XCTAssertTrue(LanguageMenu.matches("vi", shownName: "Vietnamita", englishName: "Vietnamese", code: "vi")); XCTAssertFalse(LanguageMenu.matches("xyz", shownName: "Sueco", englishName: "Swedish", code: "sv"))
        XCTAssertTrue(LanguageMenu.matches("", shownName: "Sueco", englishName: "Swedish", code: "sv") && LanguageMenu.matches("chinese simp", shownName: "Chinese (Simplified)", englishName: "Chinese (Simplified)", code: "zh-Hans"))
    }
    /// Thai has no spaces: ThaiText splits a run into words as docs/thai-word-vectors.json says (and HanText.lastWord uses it).
    func testHangulMatchesTheSharedVectors() throws {
        let url = URL(fileURLWithPath: #filePath).deletingLastPathComponent().appendingPathComponent("../../docs/hangul-vectors.json").standardizedFileURL
        let contract = try XCTUnwrap(JSONSerialization.jsonObject(with: Data(contentsOf: url)) as? [String: Any])
        let vectors = try XCTUnwrap(contract["vectors"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(vectors.count, 35)
        for vector in vectors {
            if let keys = vector["keys"] as? String {
                var text = ""
                for key in keys { let edit = HangulInput.compose(before: text, String(key)); text = String(text.dropLast(edit.delete)) + edit.text }
                XCTAssertEqual(text, vector["text"] as? String, keys)
            } else if let before = vector["backspace"] as? String {
                XCTAssertEqual(HangulInput.backspace(before: before), Devanagari.Edit(delete: 1, text: vector["insert"] as? String ?? "?"), before)
            } else {
                let edit = HangulInput.compose(before: try XCTUnwrap(vector["before"] as? String), try XCTUnwrap(vector["key"] as? String))
                XCTAssertEqual(edit.delete, vector["delete"] as? Int); XCTAssertEqual(edit.text, vector["insert"] as? String)
            }
        }
        XCTAssertEqual(HangulInput.shifted("ㄱ"), "ㄲ"); XCTAssertEqual(KeyboardAppearance.alphabets(["en", "ko"]), ["latin", "hangul"])
        XCTAssertEqual(KeyboardAppearance.letterRows("QWERTY", alphabet: "hangul", scriptKey: false)[2].count, 9)
        // Bengali: InScript in Bengali script; a vowel sign alone becomes the vowel; য় types letter + nukta. Mirrors SecondBatchLanguagesTest.
        XCTAssertEqual(KeyboardAppearance.alphabets(["en", "bn"]), ["latin", "bengali"]); XCTAssertEqual(KeyboardAppearance.letterRows("QWERTY", alphabet: "bengali", scriptKey: false)[0].count, 11)
        XCTAssertEqual(Bengali.shifted("ক"), "খ"); XCTAssertEqual(Bengali.compose(before: "", "া").text, "আ"); XCTAssertEqual(Bengali.compose(before: "ক", "া").text, "া")
        XCTAssertEqual(Bengali.compose(before: "অ", "া"), Devanagari.Edit(delete: 1, text: "আ")); XCTAssertEqual(Bengali.compose(before: "হ", "\u{09DF}").text, "\u{09AF}\u{09BC}")
        XCTAssertNil(HangulInput.backspace(before: "a")); XCTAssertEqual(HangulInput.backspace(before: "값"), Devanagari.Edit(delete: 1, text: "갑"))
        // The danda beside the space bar, as in Hindi; hold for ॥ and the full stop.
        XCTAssertTrue(KeyboardAppearance.letterRows("QWERTY", alphabet: "bengali", scriptKey: false)[3].contains("।")); XCTAssertEqual(Bengali.variants("।"), ["॥", "."]); XCTAssertTrue(Bengali.key("।"))
    }
    func testThaiWordsMatchTheSharedVectors() throws {
        let url = URL(fileURLWithPath: #filePath).deletingLastPathComponent().appendingPathComponent("../../docs/thai-word-vectors.json").standardizedFileURL
        let contract = try XCTUnwrap(JSONSerialization.jsonObject(with: Data(contentsOf: url)) as? [String: Any])
        let known = Set(try XCTUnwrap(contract["known"] as? [String]))
        let vectors = try XCTUnwrap(contract["vectors"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(vectors.count, 25)
        for vector in vectors {
            let text = try XCTUnwrap(vector["text"] as? String)
            if let words = vector["words"] as? [String] { XCTAssertEqual(ThaiText.words(text, known: known.contains), words, text) }
            XCTAssertEqual(ThaiText.lastWord(text, known: known.contains), vector["last"] as? String, text)
            XCTAssertEqual(HanText.lastWord(text, known: known.contains), vector["last"] as? String, text)
        }
    }
    /// Owner, 13 Dec 2026 ("Prefixes first"): ArabicClitics.stems matches docs/arabic-clitic-vectors.json.
    func testArabicCliticStemsMatchTheSharedVectors() throws {
        let url = URL(fileURLWithPath: #filePath).deletingLastPathComponent().appendingPathComponent("../../docs/arabic-clitic-vectors.json").standardizedFileURL
        let contract = try XCTUnwrap(JSONSerialization.jsonObject(with: Data(contentsOf: url)) as? [String: Any])
        let vectors = try XCTUnwrap(contract["vectors"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(vectors.count, 15)
        for vector in vectors {
            let folded = vector["folded"] as? String ?? ""
            XCTAssertEqual(AMKCore.fold(vector["input"] as? String ?? ""), folded)
            XCTAssertEqual(ArabicClitics.stems(folded), vector["stems"] as? [String], folded)
        }
    }
    /// Owner, 28 Nov 2026: hypotypose (fr). Recorded from kaikki.org (Wiktionary, CC BY-SA 4.0), trimmed.
    func testHypotyposeHasNoJunkMeaningAndAFrenchEditionOrigin() {
        let english = OnlineWordNotes.parse(Data(#"{"senses": [{"glosses": ["hypotyposis"]}, {"glosses": ["Translations."]}], "pos": "noun", "word": "hypotypose", "lang": "French", "lang_code": "fr"}"#.utf8), code: "fr", word: "hypotypose")
        XCTAssertEqual(english.definitions, ["hypotyposis"], "the 'Translations.' heading is not a meaning")
        XCTAssertTrue(english.origins.isEmpty)
        let french = OnlineWordNotes.parse(Data(#"{"etymology_texts": ["Du grec ancien ὑποτύπωσις, hupotupôsis (« ébauche, modèle »)."], "senses": [{"glosses": ["Figure de style consistant en une description animée, une peinture vive et frappante."]}], "pos": "noun", "word": "hypotypose", "lang": "Français", "lang_code": "fr"}"#.utf8), code: "fr", word: "hypotypose")
        XCTAssertEqual(french.origins.first?.hasPrefix("Du grec ancien ὑποτύπωσις"), true)
        XCTAssertEqual(OnlineWordNotes.nativeURL(code: "fr", word: "hypotypose")?.absoluteString, "https://kaikki.org/frwiktionary/Fran%C3%A7ais/meaning/h/hy/hypotypose.jsonl")
        XCTAssertNil(OnlineWordNotes.nativeURL(code: "hu", word: "szó"))
        XCTAssertTrue(WordSources.heading("Translations.")); XCTAssertFalse(WordSources.heading("hypotyposis"))
        XCTAssertFalse(MeaningText.isDefinition("Translations", words: ["hypotypose"]))
        XCTAssertEqual(WordSources.wiktionaryURL(code: "fr", word: "hypotypose"), "https://fr.wiktionary.org/wiki/hypotypose#Fran%C3%A7ais")
        XCTAssertEqual(WordSources.wiktionaryURL(code: "en", word: "word"), "https://en.wiktionary.org/wiki/word#English")
        XCTAssertEqual(DeviceText.text(WordSources.nativeSource).replacingOccurrences(of: "%s", with: WordSources.editionHost("fr")).contains("fr.wiktionary.org"), true)
        XCTAssertEqual(WordSources.sourceSentence(nil, localize: { $0 }), OnlineWordNotes.source, "the info mark carries the source sentence")
        XCTAssertEqual(WordSources.sourceSentence("fr.wiktionary.org", localize: { $0 }), "Origin from fr.wiktionary.org via Kaikki.org (CC BY-SA 4.0)")
    }
    func testOnlineWordNotesKeepLanguageAndWordBoundaries() {
        let json = #"{"word":"world","lang_code":"en","etymology_text":"Old English","senses":[{"glosses":["earth","earth"],"synonyms":[{"word":"globe"},{"word":"world"}]}]}"#
        let other = #"{"word":"world","lang_code":"de","etymology_text":"WRONG","senses":[{"glosses":["WRONG"]}]}"#
        let data = Data((json + "\n" + other).utf8)
        let notes = OnlineWordNotes.parse(data, code: "en", word: "world")
        XCTAssertEqual(notes.definitions, ["earth"])
        XCTAssertEqual(notes.origins, ["Old English"])
        XCTAssertEqual(notes.synonyms, ["globe"])
        XCTAssertTrue(OnlineWordNotes.parse(data, code: "en", word: "word").definitions.isEmpty)
        XCTAssertNil(OnlineWordNotes.url(code: "xx", word: "world"))
        XCTAssertNil(OnlineWordNotes.url(code: "en", word: "https://example.com"))
        XCTAssertNil(OnlineWordNotes.url(code: "en", word: String(repeating: "a", count: 81)))
        XCTAssertEqual(OnlineWordNotes.url(code: "en", word: "world")?.absoluteString, "https://kaikki.org/dictionary/English/meaning/w/wo/world.jsonl")
        XCTAssertTrue(OnlineWordNotes.url(code: "fr", word: "été")?.absoluteString.contains("%C3%A9") == true)
    }
    func testNamedPalettesMigrateAndRespectDeletionAndCustomSelection() {
        let name = "amk-parity-" + UUID().uuidString
        let defaults = UserDefaults(suiteName: name)!
        defer { defaults.removePersistentDomain(forName: name) }
        let preferences = AMKPreferences(local: defaults, shared: nil)
        XCTAssertEqual(preferences.theme, "forest")
        XCTAssertEqual(preferences.themeColors, ["414236", "C1A16E", "F1F7E8"])
        preferences.namedPalettes = preferences.namedPalettes + [.init(id: "paper-white", name: "White", colors: ["FFFFFF","000000","F1E7D6"])]
        preferences.theme = "paper-white"
        XCTAssertEqual(preferences.theme, "white")
        XCTAssertFalse(preferences.namedPalettes.contains { $0.id == "paper-white" })
        defaults.removeObject(forKey: "named-palettes")
        preferences.theme = "custom"; preferences.customColors = ["ABCDEF","123456","FEDCBA"]
        preferences.savedPalettes = [["000000","FFFFFF","303030"]]
        XCTAssertEqual(preferences.namedPalettes.first?.id, "legacy-0")
        var palettes = preferences.namedPalettes; palettes[0].name = "My palette"; preferences.namedPalettes = palettes
        XCTAssertEqual(preferences.namedPalettes.first?.name, "My palette")
        XCTAssertEqual(preferences.theme, "custom")
        XCTAssertEqual(preferences.customColors, ["ABCDEF","123456","FEDCBA"])
        preferences.theme = "legacy-0"
        XCTAssertEqual(preferences.themeColors, ["000000","FFFFFF","303030"])
        preferences.namedPalettes = []
        let reopened = AMKPreferences(local: defaults, shared: nil)
        XCTAssertTrue(reopened.namedPalettes.isEmpty)
        XCTAssertEqual(reopened.themeColors.first, "C4BFAB")
    }
    func testPersonalWordsRemainSuggestionsAcrossMigrationAndDeletion() {
        let name = "amk-words-" + UUID().uuidString
        let defaults = UserDefaults(suiteName: name)!
        defer { defaults.removePersistentDomain(forName: name) }
        let preferences = AMKPreferences(local: defaults, shared: nil)
        preferences.personal = [PersonalLanguage(id: "old", name: "Old list", enabled: false, words: [PersonalWord(word: "nuvato", english: "")])]
        XCTAssertEqual(preferences.candidates("nuv").map(\.word), ["nuvato"])
        preferences.savePersonalWord(word: "nuvex", english: "")
        preferences.removePersonalWord("Nuvato")
        XCTAssertEqual(AMKPreferences(local: defaults, shared: nil).candidates("nuv").map(\.word), ["nuvex"])
    }
    func testExplicitSourceDoesNotBorrowAnotherLanguage() {
        let lexicon = ConversationLexicon.load()
        XCTAssertTrue(lexicon.starterMeanings("hello", enabled: ["en","es"], preferred: "es").isEmpty)
        let dictionary = OfflineDictionary(packFiles: [:]); try? dictionary.open()
        XCTAssertTrue(dictionary.translations("hello", preferred: "es", enabled: ["en","es"], personal: nil).isEmpty)
    }
    func testSingleWordSuggestionsPrecedeCompounds() {
        let words = [AMKCore.Candidate(word: "etymologisch verwandt", language: "de", score: 100000), AMKCore.Candidate(word: "etymology", language: "en", score: 100)]
        XCTAssertEqual(AMKCore.top(words, prefix: "ety").first?.word, "etymology")
    }
}


extension AMKCoreTests {
    func testBrightnessPreservesRGBRatioAndHandlesBlackAndBounds() {
        XCTAssertEqual(RGBBrightness.level("804020"), 128)
        XCTAssertEqual(RGBBrightness.adjusting("804020", to: 64), "402010")
        XCTAssertEqual(RGBBrightness.adjusting("804020", to: 255), "FF8040")
        XCTAssertEqual(RGBBrightness.adjusting("804020", to: 0), "000000")
        XCTAssertEqual(RGBBrightness.adjusting("000000", to: 64), "404040")
        XCTAssertEqual(RGBBrightness.adjusting("FF0000", to: 128), "800000")
        XCTAssertEqual(RGBBrightness.adjusting("00FF80", to: 127.5), "008040")
        XCTAssertEqual(RGBBrightness.adjusting("123456", to: -1), "000000")
        XCTAssertEqual(RGBBrightness.adjusting("FFFFFF", to: 300), "FFFFFF")
        XCTAssertEqual(RGBBrightness.adjusting("FFFFFF", to: .nan), "000000")
        for level in stride(from: 0.0, through: 255.0, by: 5) {
            let result = RGBBrightness.adjusting("804020", to: level)
            let raw = UInt32(result, radix: 16)!
            let red = Double((raw >> 16) & 255), green = Double((raw >> 8) & 255), blue = Double(raw & 255)
            XCTAssertEqual(red, level, accuracy: 0.5)
            XCTAssertEqual(green, red / 2, accuracy: 0.5)
            XCTAssertEqual(blue, red / 4, accuracy: 0.5)
        }
    }

    // MARK: P6 item 6, learning new words (mirrors tests/WordLearnerTest.java)

    /// Drives WordLearner the way KeyboardViewController.learnBeforeInsert does.
    private final class Typist {
        var text = ""
        let learner: WordLearner
        var known: Set<String>
        var learned: [String] = []
        init(_ learner: WordLearner = WordLearner(), known: [String] = []) { self.learner = learner; self.known = Set(known) }
        func count(_ word: String?) {
            guard let word else { return }
            if let result = learner.count(word, known: known.contains(word.lowercased())) { learned.append(result); known.insert(result.lowercased()) }
        }
        @discardableResult func type(_ keys: String) -> Typist {
            for c in keys {
                let key = String(c)
                if AMKCore.isLetter(c) { count(learner.letter(key, before: text)) }
                else if WordLearner.isSeparator(key) { count(learner.separator(before: text)) }
                else if WordLearner.joiner(c) && !WordLearner.trailingWord(text).isEmpty { count(learner.letter(key, before: text)) }
                else { count(learner.other(before: text)) }
                text += key
            }
            return self
        }
        @discardableResult func backspace(_ times: Int = 1) -> Typist {
            for _ in 0..<times { text.removeLast(); learner.deleted(beforeNow: text) }
            return self
        }
        @discardableResult func suggestion(_ inserted: String) -> Typist { text += inserted; return self }
        @discardableResult func finish() -> Typist { count(learner.confirm()); learner.reset(); return self }
    }

    func testWordLearnerRules() {
        XCTAssertTrue(WordLearner.countable("zorbix") && WordLearner.countable("don't") && WordLearner.countable("añoranza"))
        XCTAssertFalse(WordLearner.countable("a") || WordLearner.countable("abc1") || WordLearner.countable("a@b") || WordLearner.countable("www.x"))
        XCTAssertFalse(WordLearner.countable("-ab") || WordLearner.countable("ab-") || WordLearner.countable(String(repeating: "a", count: 41)))
        XCTAssertTrue(WordLearner.isSeparator(" ") && WordLearner.isSeparator("\n") && WordLearner.isSeparator(","))
        XCTAssertFalse(WordLearner.isSeparator("@") || WordLearner.isSeparator("/") || WordLearner.isSeparator("1"))
        XCTAssertEqual(WordLearner.trailingWord("hola zorbix"), "zorbix")
        XCTAssertEqual(WordLearner.token("x (zorbix"), "zorbix")
        XCTAssertEqual(WordLearner.token("a@zorbix"), "a@zorbix")
        XCTAssertEqual(WordLearner.form("Zorbix", sentenceStart: true), "zorbix")
        XCTAssertEqual(WordLearner.form("Zsofi", sentenceStart: false), "Zsofi")
        XCTAssertEqual(WordLearner.form("NASA", sentenceStart: true), "NASA")
    }

    func testWordLearnerThresholdAndExclusions() {
        var t = Typist(known: ["i", "like", "the"])
        t.type("I like zorbix ").type("the ")
        XCTAssertEqual(t.learner.uses("zorbix"), 1)
        t.type("zorbix ").type("the ")
        XCTAssertTrue(t.learned.isEmpty)
        t.type("zorbix.").finish()
        XCTAssertEqual(t.learned, ["zorbix"], "learned on the third use")
        XCTAssertEqual(t.learner.size, 0)

        t = Typist(known: ["hello"])
        for _ in 0..<5 { t.type("hello ") }
        t.finish()
        XCTAssertTrue(t.learned.isEmpty && t.learner.size == 0, "known words never count")

        t = Typist()
        for _ in 0..<4 { t.type("abc1 user@zorbix.com www.zorbix.org http://zorbix/path #zorbix x v2beta ") }
        t.finish()
        XCTAssertTrue(t.learned.isEmpty, "no digits, emails, URLs, tags or single letters: \(t.learned)")
        XCTAssertEqual(t.learner.uses("www") + t.learner.uses("user") + t.learner.uses("http") + t.learner.uses("zorbix"), 0)

        t = Typist()
        t.type("zorbix, ").type("(zorbix) ").type("\"zorbix\"\n").finish()
        XCTAssertEqual(t.learned, ["zorbix"], "punctuation and return end a word")

        t = Typist()
        for _ in 0..<4 { t.type("zo").suggestion("rbix"); t.type(" ") }
        t.finish()
        XCTAssertEqual(t.learner.uses("zorbix"), 0, "inserted suggestions never count")

        // The cursor ends after "hi ", so only the deletion hook keeps "zorbix" from counting.
        t = Typist(known: ["hi", "next"])
        t.type("hi ")
        for _ in 0..<4 { t.type("zorbix ").backspace(7) }
        t.type("next ").finish()
        XCTAssertTrue(t.learned.isEmpty && t.learner.uses("zorbix") == 0, "deleted words never count")
        t = Typist(known: ["hi"])
        t.type("hi, zorbix, ").backspace().type(" next").finish()
        XCTAssertEqual(t.learner.uses("zorbix"), 1, "deleting only the space after a comma keeps the word")

        t = Typist(known: ["hi", "and"])
        t.type("hi Zsofi and Zsofi and Zsofi ").finish()
        XCTAssertEqual(t.learned, ["Zsofi"], "a name keeps its capital")
    }

    func testWordLearnerResetEvictionAndStorage() {
        var learner = WordLearner()
        _ = learner.count("zorbix", known: false); _ = learner.count("zorbix", known: false)
        learner.forget("Zorbix")
        XCTAssertEqual(learner.uses("zorbix"), 0)
        XCTAssertNil(learner.count("zorbix", known: false)); XCTAssertNil(learner.count("zorbix", known: false))
        XCTAssertEqual(learner.count("zorbix", known: false), "zorbix", "three new uses after removal")

        learner = WordLearner()
        func name(_ i: Int) -> String {
            var n = i, out = "w"
            repeat { out.append(Character(UnicodeScalar(UInt8(97 + n % 26)))); n /= 26 } while n > 0
            return out + "q"
        }
        for i in 0..<500 { _ = learner.count(name(i), known: false) }
        _ = learner.count(name(0), known: false)
        _ = learner.count("overflowword", known: false)
        XCTAssertEqual(learner.size, WordLearner.capacity)
        XCTAssertEqual(learner.uses(name(0)), 2); XCTAssertEqual(learner.uses(name(1)), 0); XCTAssertEqual(learner.uses(name(2)), 1)

        learner = WordLearner()
        _ = learner.count("zorbix", known: false); _ = learner.count("zorbix", known: false); _ = learner.count("Zsofi", known: false)
        let saved = learner.serialize()
        XCTAssertFalse(learner.dirty)
        let restored = WordLearner.parse(saved + "garbage\n9\tplimp\nx\t\n2\tab1\n")
        XCTAssertEqual(restored.uses("zorbix"), 2); XCTAssertEqual(restored.uses("zsofi"), 1); XCTAssertEqual(restored.size, 2)
        let again = WordLearner.parse(saved)
        XCTAssertNil(again.count("zsofi", known: false)); XCTAssertEqual(again.count("zsofi", known: false), "Zsofi")
    }

    func testLearnedWordsPreferencesAndPrivateFields() throws {
        let directory = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        let name = "amk-learning-" + UUID().uuidString
        let local = UserDefaults(suiteName: name)!
        defer { UserDefaults(suiteName: name)?.removePersistentDomain(forName: name); try? FileManager.default.removeItem(at: directory) }
        let preferences = AMKPreferences(local: local, shared: nil, sharedDirectory: directory)
        XCTAssertFalse(preferences.learnWords, "off by default (owner, 15 Dec 2026)")
        preferences.learnWords = true; XCTAssertTrue(preferences.learnWords, "the user can turn it on")
        preferences.addLearnedWord("zorbix")
        preferences.addLearnedWord("Zorbix")
        XCTAssertEqual(preferences.personalWords.map(\.word), ["zorbix"])
        XCTAssertEqual(preferences.personalWords.first?.learned, true)
        // Removing a word also clears any pending count for it.
        let learner = WordLearner(); _ = learner.count("plimp", known: false); preferences.wordCounts = learner.serialize()
        preferences.removePersonalWord("plimp")
        XCTAssertEqual(WordLearner.parse(preferences.wordCounts).uses("plimp"), 0)
        preferences.removePersonalWord("zorbix")
        XCTAssertTrue(preferences.personalWords.isEmpty)
        preferences.wordCounts = learner.serialize()
        preferences.learnWords = false
        XCTAssertEqual(preferences.wordCounts, "", "turning learning off forgets pending counts")
        // Private fields never learn: the keyboard checks EgressPolicy before counting.
        XCTAssertFalse(EgressPolicy.fieldAllowed(secure: true, keyboardType: .default, contentType: nil))
        XCTAssertFalse(EgressPolicy.fieldAllowed(secure: false, keyboardType: .emailAddress, contentType: nil))
        XCTAssertFalse(EgressPolicy.fieldAllowed(secure: false, keyboardType: .URL, contentType: nil))
        XCTAssertFalse(EgressPolicy.fieldAllowed(secure: false, keyboardType: .default, contentType: .password))
        XCTAssertTrue(EgressPolicy.fieldAllowed(secure: false, keyboardType: .default, contentType: nil))
    }
}
