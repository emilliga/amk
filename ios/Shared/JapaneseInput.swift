import Foundation

/// Japanese input (owner, rc43: "add the japanese and it's keyboards"). QWERTY romaji ("nihon" → にほん) and the
/// 12-key flick pad compose kana in the Chinese composer's buffer; space converts with the ja pack's romaji
/// readings (Hepburn). Mirrors src/com/emili/adaptivekeyboard/JapaneseInput.java. Kana are single Characters,
/// so buffer positions (Candidate.consumed) count Characters.
enum JapaneseInput {
    // MARK: Romaji to kana

    private static let tables: (map: [String: String], prefixes: Set<String>) = {
        var map: [String: String] = [:], prefixes: Set<String> = ["n"]
        func put(_ romaji: String, _ kana: String) { map[romaji] = kana; for i in 1..<max(1, romaji.count) { prefixes.insert(String(romaji.prefix(i))) } }
        func row(_ c: String, _ kana: String) { for (i, v) in ["a", "i", "u", "e", "o"].enumerated() { let k = Array(kana)[i]; if k != "・" { put(c + v, String(k)) } } }
        func yoon(_ c: String, _ kana: String) { put(c + "ya", kana + "ゃ"); put(c + "yu", kana + "ゅ"); put(c + "yo", kana + "ょ") }
        row("", "あいうえお"); row("k", "かきくけこ"); row("s", "さしすせそ"); row("t", "たちつてと"); row("n", "なにぬねの")
        row("h", "はひふへほ"); row("m", "まみむめも"); row("y", "や・ゆ・よ"); row("r", "らりるれろ"); row("w", "わ・う・を")
        row("g", "がぎぐげご"); row("z", "ざじずぜぞ"); row("d", "だぢづでど"); row("b", "ばびぶべぼ"); row("p", "ぱぴぷぺぽ")
        row("l", "ぁぃぅぇぉ"); row("x", "ぁぃぅぇぉ")
        for (r, k) in [("ye", "いぇ"), ("wi", "うぃ"), ("we", "うぇ"), ("wo", "を"), ("wu", "う"), ("shi", "し"), ("chi", "ち"), ("tsu", "つ"), ("fu", "ふ"), ("ji", "じ"),
                       ("sha", "しゃ"), ("shu", "しゅ"), ("sho", "しょ"), ("she", "しぇ"), ("cha", "ちゃ"), ("chu", "ちゅ"), ("cho", "ちょ"), ("che", "ちぇ"),
                       ("ja", "じゃ"), ("ju", "じゅ"), ("jo", "じょ"), ("je", "じぇ"), ("fa", "ふぁ"), ("fi", "ふぃ"), ("fe", "ふぇ"), ("fo", "ふぉ"), ("fyu", "ふゅ"),
                       ("va", "ゔぁ"), ("vi", "ゔぃ"), ("vu", "ゔ"), ("ve", "ゔぇ"), ("vo", "ゔぉ"), ("tsa", "つぁ"), ("thi", "てぃ"), ("dhi", "でぃ"), ("twu", "とぅ"), ("dwu", "どぅ"),
                       ("xtu", "っ"), ("ltu", "っ"), ("xtsu", "っ"), ("ltsu", "っ"), ("xya", "ゃ"), ("xyu", "ゅ"), ("xyo", "ょ"), ("lya", "ゃ"), ("lyu", "ゅ"), ("lyo", "ょ"),
                       ("xwa", "ゎ"), ("lwa", "ゎ"), ("nn", "ん"), ("n'", "ん"), ("xn", "ん")] { put(r, k) }
        for (c, k) in [("k", "き"), ("s", "し"), ("t", "ち"), ("c", "ち"), ("n", "に"), ("h", "ひ"), ("m", "み"), ("r", "り"), ("g", "ぎ"), ("z", "じ"), ("j", "じ"), ("d", "ぢ"), ("b", "び"), ("p", "ぴ")] { yoon(c, k) }
        return (map, prefixes)
    }()
    static func romajiLetter(_ c: Character) -> Bool { ("a"..."z").contains(c) || c == "'" }
    private static func vowel(_ c: Character) -> Bool { "aeiou".contains(c) }

    /// Converts the Latin letters in a composing buffer to kana, leaving kana as they are; a trailing prefix of a
    /// syllable ("k", "ky", "n") stays in Latin letters until the next letter decides it.
    static func toKana(_ buffer: String) -> String {
        let s = Array(buffer.lowercased()); var out = "", i = 0
        while i < s.count {
            let c = s[i]
            if !romajiLetter(c) { out.append(c == "-" ? "ー" : c); i += 1; continue }
            let next: Character? = i + 1 < s.count ? s[i + 1] : nil
            if let next, c == next, !vowel(c), c != "n", c != "'" { out.append("っ"); i += 1; continue }
            if c == "t", i + 2 < s.count, s[i + 1] == "c", s[i + 2] == "h" { out.append("っ"); i += 1; continue }
            // "nn" writes ん and keeps the second n for what follows: konnichiha → こんにちは, kanna → かんな.
            if c == "n", out.last == "ん", let next, next == "n" || (romajiLetter(next) && !vowel(next) && next != "y" && next != "'") { i += 1; continue }
            if c == "n", next == "n" { out.append("ん"); i += 1; continue }
            if c == "n", let next, romajiLetter(next), !vowel(next), next != "y", next != "n", next != "'" { out.append("ん"); i += 1; continue }
            var matched: String?
            for length in stride(from: min(4, s.count - i), through: 1, by: -1) {
                let part = String(s[i..<i + length]); if tables.map[part] != nil { matched = part; break }
            }
            if let matched { out += tables.map[matched]!; i += matched.count; continue }
            let rest = String(s[i...])
            if tables.prefixes.contains(rest) { out += rest; break }
            out.append(c); i += 1
        }
        return out
    }
    /// Ends a composition: a trailing n is ん (or dropped after ん: "konn"); other unfinished letters stay.
    static func finish(_ buffer: String) -> String {
        let kana = toKana(buffer)
        guard kana.hasSuffix("n") else { return kana }
        let head = String(kana.dropLast())
        return head.hasSuffix("ん") ? head : head + "ん"
    }
    static func type(_ buffer: String, _ key: String) -> String { toKana(buffer + key) }

    // MARK: Kana to the packs' romaji key

    private static let hepburn: [String: String] = {
        var m: [String: String] = [:]
        func h(_ kana: String, _ romaji: [String]) { for (k, r) in zip(Array(kana), romaji) { m[String(k)] = r } }
        h("あいうえお", ["a", "i", "u", "e", "o"]); h("かきくけこ", ["ka", "ki", "ku", "ke", "ko"]); h("さしすせそ", ["sa", "shi", "su", "se", "so"])
        h("たちつてと", ["ta", "chi", "tsu", "te", "to"]); h("なにぬねの", ["na", "ni", "nu", "ne", "no"]); h("はひふへほ", ["ha", "hi", "fu", "he", "ho"])
        h("まみむめも", ["ma", "mi", "mu", "me", "mo"]); h("やゆよ", ["ya", "yu", "yo"]); h("らりるれろ", ["ra", "ri", "ru", "re", "ro"])
        h("わをん", ["wa", "wo", "n"]); h("がぎぐげご", ["ga", "gi", "gu", "ge", "go"]); h("ざじずぜぞ", ["za", "ji", "zu", "ze", "zo"])
        h("だぢづでど", ["da", "ji", "zu", "de", "do"]); h("ばびぶべぼ", ["ba", "bi", "bu", "be", "bo"]); h("ぱぴぷぺぽ", ["pa", "pi", "pu", "pe", "po"])
        h("ぁぃぅぇぉゎゔ", ["a", "i", "u", "e", "o", "wa", "vu"])
        for (k, r) in [("き", "ky"), ("に", "ny"), ("ひ", "hy"), ("み", "my"), ("り", "ry"), ("ぎ", "gy"), ("び", "by"), ("ぴ", "py")] { m[k + "ゃ"] = r + "a"; m[k + "ゅ"] = r + "u"; m[k + "ょ"] = r + "o" }
        for (k, r) in [("し", "sh"), ("ち", "ch"), ("じ", "j"), ("ぢ", "j")] { m[k + "ゃ"] = r + "a"; m[k + "ゅ"] = r + "u"; m[k + "ょ"] = r + "o"; m[k + "ぇ"] = r + "e" }
        for (k, r) in [("ふぁ", "fa"), ("ふぃ", "fi"), ("ふぇ", "fe"), ("ふぉ", "fo"), ("ゔぁ", "va"), ("ゔぃ", "vi"), ("ゔぇ", "ve"), ("ゔぉ", "vo"), ("うぃ", "wi"), ("うぇ", "we"), ("いぇ", "ye")] { m[k] = r }
        return m
    }()
    static func hiragana(_ text: String) -> String {
        String(String.UnicodeScalarView(text.unicodeScalars.map { (0x30A1...0x30F6).contains($0.value) ? Unicode.Scalar($0.value - 0x60)! : $0 }))
    }
    static func katakana(_ text: String) -> String {
        String(String.UnicodeScalarView(text.unicodeScalars.map { (0x3041...0x3096).contains($0.value) ? Unicode.Scalar($0.value + 0x60)! : $0 }))
    }
    /// The packs' search key: Hepburn without apostrophes ("とうきょう" → "toukyou", "まっちゃ" → "matcha"); ー repeats the vowel.
    static func searchKey(_ kana: String) -> String {
        let s = Array(hiragana(kana)); var out = "", tsu = false, i = 0
        while i < s.count {
            var roman: String
            if i + 1 < s.count, let two = hepburn[String(s[i...i + 1])] { roman = two; i += 2 }
            else {
                let c = s[i]; i += 1
                if c == "っ" { tsu = true; continue }
                if c == "ー" { roman = out.last(where: vowel).map(String.init) ?? (out.isEmpty ? "" : "u") }
                else if romajiLetter(c) { roman = String(c) }
                else { roman = hepburn[String(c)] ?? "" }
            }
            if tsu && !roman.isEmpty { out += roman.hasPrefix("ch") ? "t" : String(roman.prefix(1)); tsu = false }
            out += roman
        }
        if tsu { out += "t" }
        return out
    }

    // MARK: The 12-key flick pad

    enum Flick: Int { case tap = 0, left, up, right, down }
    static let modify = "小゛゜", punctuationKey = "、。?!"
    private static let flicks: [String: [String]] = [
        "あ": "あいうえお", "か": "かきくけこ", "さ": "さしすせそ", "た": "たちつてと", "な": "なにぬねの", "は": "はひふへほ",
        "ま": "まみむめも", "や": "や「ゆ」よ", "ら": "らりるれろ", "わ": "わをんー", punctuationKey: "、。？！…",
    ].mapValues { Array($0).map(String.init) }
    static let flickRows = [["あ", "か", "さ", "⌫"], ["た", "な", "は", "ー"], ["ま", "や", "ら", "「"], [modify, "わ", punctuationKey, "」"]]
    static func flickKey(_ key: String) -> Bool { flicks[key] != nil }
    static func flick(_ key: String, _ direction: Flick) -> String {
        guard let set = flicks[key] else { return key }
        return set[min(direction.rawValue, set.count - 1)]
    }
    static func direction(dx: CGFloat, dy: CGFloat, threshold: CGFloat) -> Flick {
        if abs(dx) < threshold && abs(dy) < threshold { return .tap }
        return abs(dx) >= abs(dy) ? (dx < 0 ? .left : .right) : (dy < 0 ? .up : .down)
    }
    static let fullWidth = ["、", "。", "「", "」", "ー", "・", "！", "？"]
    static func variants(_ key: String) -> [String] {
        var out = flicks[key] ?? []
        if key == punctuationKey || key == "." || key == "," { for p in fullWidth where !out.contains(p) { out.append(p) } }
        return out
    }
    private static let modified = ["かが", "きぎ", "くぐ", "けげ", "こご", "さざ", "しじ", "すず", "せぜ", "そぞ", "ただ", "ちぢ", "つっづ", "てで", "とど",
                                   "はばぱ", "ひびぴ", "ふぶぷ", "へべぺ", "ほぼぽ", "あぁ", "いぃ", "うぅゔ", "えぇ", "おぉ", "やゃ", "ゆゅ", "よょ", "わゎ"].map(Array.init)
    /// 小゛゜ on the last kana: plain → voiced → semi-voiced or small → plain.
    static func modify(_ buffer: String) -> String {
        guard let last = buffer.last else { return buffer }
        for group in modified { if let at = group.firstIndex(of: last) { return String(buffer.dropLast()) + String(group[(at + 1) % group.count]) } }
        return buffer
    }
    static func kana(_ key: String) -> Bool {
        guard key.unicodeScalars.count == 1, let v = key.unicodeScalars.first?.value else { return false }
        return (0x3041...0x3096).contains(v) || (0x30A1...0x30FA).contains(v) || v == 0x30FC
    }

    // MARK: Punctuation

    static func punctuation(_ key: String) -> String? {
        if key == punctuationKey { return "、" }
        switch key {
        case ",": return "、"; case ".": return "。"; case "?": return "？"; case "!": return "！"; case "[": return "「"; case "]": return "」"
        case ":": return "："; case ";": return "；"; case "(": return "（"; case ")": return "）"
        case "、", "。", "？", "！", "「", "」", "・", "…": return key
        default: return nil
        }
    }

    // MARK: Candidates

    static func packCode(_ enabled: [String]) -> String { ["ja", "ja-Hira", "ja-Kana"].first(where: enabled.contains) ?? "ja" }
    static func japanese(_ code: String) -> Bool { code.hasPrefix("ja") }
    static func boundary(_ kana: [Character], _ at: Int) -> Bool {
        if at <= 0 || at >= kana.count { return true }
        return !"ぁぃぅぇぉゃゅょゎァィゥェォャュョヮー".contains(kana[at])
    }
    static let maxWord = 10
    private static let particles = "はがをにでともへやかねよの"
    /// Strip order for a reading's words (DictionaryStore.japaneseLookup / OfflineDictionary.japaneseLookup).
    /// v8 packs rank readings by real frequency (catalog "reading_rank": "frequency"): that order is used as is.
    static func rank(_ word: String, packRank: Int, proxy: Int, frequency: Bool) -> Int { frequency ? max(0, packRank) : rank(word, packRank: packRank, proxy: proxy) }
    /// v8 kana-reading rows (search = hiragana) are looked up as they are; letters still being typed, and v6 packs,
    /// use the romaji key, which v8 keeps.
    static func lookupKey(_ buffer: String, kanaKeys: Bool) -> String {
        if kanaKeys, let last = buffer.last, !romajiLetter(last) { return kanaSearch(buffer) }
        return searchKey(buffer)
    }
    static func sameKey(_ reading: String, _ key: String) -> Bool { reading.replacingOccurrences(of: "'", with: "") == key || kanaSearch(reading) == key }
    /// P4's v8 kana search key: NFKC (ｶﾝｼﾞ → カンジ), katakana U+30A1–U+30F6 to hiragana, ヽ ヾ to ゝ ゞ; ー, ヷ–ヺ and
    /// small kana stay as typed. Mirrors JapaneseInput.kanaSearch; vectors: tests/fixtures/kana-search-v8.tsv.
    static func kanaSearch(_ text: String) -> String {
        String(String.UnicodeScalarView(text.precomposedStringWithCompatibilityMapping.unicodeScalars.map { s -> Unicode.Scalar in
            switch s.value {
            case 0x30A1...0x30F6: return Unicode.Scalar(s.value - 0x60)!
            case 0x30FD: return Unicode.Scalar(0x309D)!
            case 0x30FE: return Unicode.Scalar(0x309E)!
            default: return s
            }
        }))
    }
    static func rank(_ word: String, packRank: Int, proxy: Int) -> Int {
        (packRank >= 20000 ? 2_000_000 : 0) + (word.unicodeScalars.count == 1 ? 1_000_000 : 0) + max(0, min(999, packRank % 1000)) * 1000 + max(0, min(999, proxy / 100))
    }
    static func candidates(_ buffer: String, readings: ChineseInput.Readings, limit: Int, kanaKeys: Bool = false) -> [ChineseInput.Candidate] {
        var out: [ChineseInput.Candidate] = [], seen = Set<String>()
        func add(_ c: ChineseInput.Candidate) { if !c.text.isEmpty, seen.insert(c.text + "|" + String(c.consumed)).inserted { out.append(c) } }
        let characters = Array(buffer); guard !characters.isEmpty else { return out }
        var pending = 0; while pending < characters.count && romajiLetter(characters[characters.count - 1 - pending]) { pending += 1 }
        let kana = Array(characters.prefix(characters.count - pending)), key = lookupKey(buffer, kanaKeys: kanaKeys), n = characters.count
        if pending == 0, let s = sentence(String(kana), readings: readings, kanaKeys: kanaKeys) { add(s) }
        for e in readings(key, false, limit) { add(.init(text: e.word, reading: e.reading, consumed: n, sentence: false)) }
        let plain = pending == 0 ? String(kana) : finish(buffer)
        add(.init(text: plain, reading: "", consumed: n, sentence: false)); add(.init(text: katakana(plain), reading: "", consumed: n, sentence: false))
        for e in readings(key, true, 8) where !sameKey(e.reading, key) { add(.init(text: e.word, reading: e.reading, consumed: n, sentence: false)) }
        var end = kana.count - 1
        while end >= 1 && out.count < limit {
            if boundary(kana, end) { for e in readings(lookupKey(String(kana[..<end]), kanaKeys: kanaKeys), false, 3) { add(.init(text: e.word, reading: e.reading, consumed: end, sentence: false)) } }
            end -= 1
        }
        return Array(out.prefix(limit))
    }
    /// The best kanji for the whole kana run: fewest words, then the best ranked; lone particles stay kana.
    static func sentence(_ text: String, readings: ChineseInput.Readings, kanaKeys: Bool = false) -> ChineseInput.Candidate? {
        let kana = Array(text), n = kana.count; guard n >= 3 else { return nil }
        var cost = [Double](repeating: .greatestFiniteMagnitude, count: n + 1), words = [Int](repeating: 0, count: n + 1), built = [String](repeating: "", count: n + 1)
        cost[0] = 0
        for i in 0..<n where cost[i] < .greatestFiniteMagnitude && boundary(kana, i) {
            for j in stride(from: min(n, i + maxWord), to: i, by: -1) where boundary(kana, j) {
                let part = String(kana[i..<j]); var c: Double, w: String
                if j == i + 1 { c = cost[i] + (particles.contains(kana[i]) ? 0.9 : 2.5); w = part }
                else {
                    guard let found = readings(lookupKey(part, kanaKeys: kanaKeys), false, 1).first else { continue }
                    c = cost[i] + 1 + min(1, Double(found.rank) / 100000); w = found.word
                }
                if c < cost[j] { cost[j] = c; built[j] = built[i] + w; words[j] = words[i] + 1 }
            }
        }
        guard cost[n] < .greatestFiniteMagnitude, words[n] >= 2, built[n] != text else { return nil }
        return .init(text: built[n], reading: "", consumed: n, sentence: true)
    }
}
