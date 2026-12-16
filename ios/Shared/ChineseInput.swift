import Foundation

/// Pinyin and zhuyin (Bopomofo) composition for Chinese (owner, 30 Nov 2026). Mirrors
/// src/com/emili/adaptivekeyboard/ChineseInput.java: pure, no UIKit and no database. The keyboard passes
/// the zh packs' CC-CEDICT readings in through `Readings`; everything runs on the device.
///
/// Typed letters (or zhuyin symbols) stay in a composing buffer, split into syllables. Candidates are a
/// whole-sentence assembly, words covering every syllable, then words covering the first syllables, so
/// picking one consumes only those letters and leaves the rest composing. Buffer offsets count Characters.
enum ChineseInput {
    /// Owner, 11 Dec 2026: Chinese words show their pinyin next to them ("中文 / zhōng wén"). A word the pack has no reading for
    /// (a machine translation, a compound) gets one built from its characters' own readings; if any character has none, or
    /// the word is not all Hanzi, nothing is shown rather than a partial reading. Mirrors ChineseInput.composedReading (Android).
    static func composedReading(_ word: String, single: (String) -> String) -> String {
        guard !word.isEmpty, word.count <= 8 else { return "" }
        var parts: [String] = []
        for character in word {
            let text = String(character)
            guard HanText.hasHan(text) else { return "" }
            let reading = single(text).trimmingCharacters(in: .whitespaces)
            guard !reading.isEmpty else { return "" }
            parts.append(reading)
        }
        return parts.joined(separator: " ")
    }
    /// A reading row: the word, its tone-marked pinyin ("nǐ hǎo") and a rank (lower is more common).
    struct Entry: Equatable { let word: String; let reading: String; let rank: Int }
    /// Looks up words by toneless pinyin key ("nihao"): exactly, or as a key prefix for the syllable being typed.
    typealias Readings = (_ key: String, _ prefix: Bool, _ limit: Int) -> [Entry]
    /// A strip candidate: the characters, their reading, and how many buffer characters picking it consumes.
    struct Candidate: Equatable { let text: String; let reading: String; let consumed: Int; let sentence: Bool }

    // MARK: Syllables

    /// Every toneless Mandarin syllable, ü typed as v (lv, nve).
    static let syllables: Set<String> = Set((
        "a o e ai ei ao ou an en ang eng er yi ya yo ye yao you yan yin yang ying yong wu wa wo wai wei wan wen wang weng yu yue yuan yun " +
        "ba bo bai bei bao ban ben bang beng bi bie biao bian bin bing bu pa po pai pei pao pou pan pen pang peng pi pie piao pian pin ping pu " +
        "ma mo me mai mei mao mou man men mang meng mi mie miao miu mian min ming mu fa fo fei fou fan fen fang feng fu " +
        "da de dai dei dao dou dan den dang deng dong di dia die diao diu dian ding du duo dui duan dun " +
        "ta te tai tao tou tan tang teng tong ti tie tiao tian ting tu tuo tui tuan tun " +
        "na ne nai nei nao nou nan nen nang neng nong ni nie niao niu nian nin niang ning nu nuo nuan nv nve " +
        "la lo le lai lei lao lou lan lang leng long li lia lie liao liu lian lin liang ling lu luo luan lun lv lve " +
        "ga ge gai gei gao gou gan gen gang geng gong gu gua guo guai gui guan gun guang " +
        "ka ke kai kei kao kou kan ken kang keng kong ku kua kuo kuai kui kuan kun kuang " +
        "ha he hai hei hao hou han hen hang heng hong hu hua huo huai hui huan hun huang " +
        "ji jia jie jiao jiu jian jin jiang jing jiong ju jue juan jun qi qia qie qiao qiu qian qin qiang qing qiong qu que quan qun " +
        "xi xia xie xiao xiu xian xin xiang xing xiong xu xue xuan xun " +
        "zha zhe zhi zhai zhei zhao zhou zhan zhen zhang zheng zhong zhu zhua zhuo zhuai zhui zhuan zhun zhuang " +
        "cha che chi chai chao chou chan chen chang cheng chong chu chua chuo chuai chui chuan chun chuang " +
        "sha she shi shai shei shao shou shan shen shang sheng shu shua shuo shuai shui shuan shun shuang " +
        "re ri rao rou ran ren rang reng rong ru rua ruo rui ruan run " +
        "za ze zi zai zei zao zou zan zen zang zeng zong zu zuo zui zuan zun " +
        "ca ce ci cai cao cou can cen cang ceng cong cu cuo cui cuan cun " +
        "sa se si sai sao sou san sen sang seng song su suo sui suan sun").split(separator: " ").map(String.init))
    private static let prefixes: Set<String> = {
        var out = Set<String>()
        for s in syllables { for i in 1...s.count { out.insert(String(s.prefix(i))) } }
        return out
    }()
    static func syllable(_ s: String) -> Bool { syllables.contains(s) }
    static func syllablePrefix(_ s: String) -> Bool { prefixes.contains(s) }

    /// One way to read the buffer: syllables, where each ends in the buffer, and whether the last is still being typed.
    struct Parse: CustomStringConvertible {
        let syllables: [String]; let ends: [Int]; let partial: Bool
        var description: String { syllables.joined(separator: "'") + (partial ? "…" : "") }
    }

    /// Readings of pinyin letters, longest syllables first ("xian" before "xi'an"); an apostrophe forces a
    /// boundary. The last syllable may be incomplete ("nih" = ni + h…). At most `limit` parses.
    static func segment(_ input: String, limit: Int) -> [Parse] {
        let text = Array(input.lowercased())
        guard !text.isEmpty, text.allSatisfy({ ("a"..."z").contains($0) || $0 == "'" }) else { return [] }
        var out: [Parse] = []
        var syllables: [String] = [], ends: [Int] = []
        func walk(_ start: Int) {
            if out.count >= limit { return }
            var at = start
            while at < text.count && text[at] == "'" { at += 1 }
            if at >= text.count { if !syllables.isEmpty { out.append(Parse(syllables: syllables, ends: ends, partial: false)) }; return }
            let stop = text[at...].firstIndex(of: "'") ?? text.count
            var end = min(stop, at + 6)
            while end > at {
                let piece = String(text[at..<end])
                if syllable(piece) {
                    syllables.append(piece); ends.append(end); walk(end); syllables.removeLast(); ends.removeLast()
                } else if end == stop && stop == text.count && syllablePrefix(piece) {
                    out.append(Parse(syllables: syllables + [piece], ends: ends + [end], partial: true))
                }
                if out.count >= limit { return }
                end -= 1
            }
        }
        walk(0)
        // Complete readings first, then fewer syllables (stable, as Java's sort is).
        return out.enumerated().sorted { a, b in
            if a.element.partial != b.element.partial { return !a.element.partial }
            if a.element.syllables.count != b.element.syllables.count { return a.element.syllables.count < b.element.syllables.count }
            return a.offset < b.offset
        }.map(\.element)
    }

    private static func parts(_ reading: String) -> [String] {
        reading.split(whereSeparator: { $0.isWhitespace }).map(String.init)
    }
    /// The reading has exactly these syllables (the packs key on joined pinyin, so "xian" alone would also
    /// match 西安 xī ān). The last syllable may be a prefix while it is still being typed.
    static func fits(_ reading: String, _ syllables: [String], from: Int, to: Int, lastPartial: Bool) -> Bool {
        let parts = parts(reading)
        if parts.count != to - from { return lastPartial && parts.count > to - from && prefixFits(parts, syllables, from: from, to: to) }
        for i in 0..<parts.count {
            let typed = syllables[from + i].replacingOccurrences(of: "v", with: "u"), read = toneless(parts[i]).replacingOccurrences(of: "v", with: "u")
            let last = i == parts.count - 1 && lastPartial
            if last ? !read.hasPrefix(typed) : read != typed { return false }
        }
        return true
    }
    // An unfinished last syllable may stand for several ("nih" → ni + hao…): the typed ones match, the rest follow.
    private static func prefixFits(_ parts: [String], _ syllables: [String], from: Int, to: Int) -> Bool {
        for i in 0..<(to - from) {
            let typed = syllables[from + i].replacingOccurrences(of: "v", with: "u"), read = toneless(parts[i]).replacingOccurrences(of: "v", with: "u")
            if i == to - from - 1 ? !read.hasPrefix(typed) : read != typed { return false }
        }
        return true
    }
    /// The search key the packs store: toneless pinyin without separators, ü folded to u.
    static func key(_ syllables: [String], from: Int, to: Int) -> String {
        syllables[from..<to].joined().replacingOccurrences(of: "v", with: "u")
    }

    // MARK: Candidates

    static let maxWordSyllables = 8

    /// Strip candidates for a pinyin buffer: a whole-sentence assembly, words covering every syllable,
    /// then words covering the first syllables (picking one leaves the rest composing). Most common first.
    /// `previous` is the character before the composition: a word's pack rank is divided by 1 + the sentences in which its
    /// first character follows it (ChinesePairs), so after 我, "xiang" gives 想 (1,099) before 向 (45).
    static func candidates(_ buffer: String, readings: Readings, limit: Int, previous: UInt32? = nil, pairs: ChinesePairs = .none) -> [Candidate] {
        var out: [Candidate] = [], seen = Set<String>()
        let parses = segment(buffer, limit: 8)
        guard let main = parses.first else { return out }
        if let sentence = sentence(main, buffer: buffer, readings: readings, previous: previous, pairs: pairs), seen.insert(sentence.text + "|\(sentence.consumed)").inserted { out.append(sentence) }
        struct Ranked { let candidate: Candidate; let rank: Double; let completion: Bool; let order: Int }
        var words: [Ranked] = []
        for parse in parses {
            let n = parse.syllables.count
            for k in stride(from: min(n, maxWordSyllables), through: 1, by: -1) {
                let last = k == n && parse.partial
                for e in readings(key(parse.syllables, from: 0, to: k), last, limit) where fits(e.reading, parse.syllables, from: 0, to: k, lastPartial: last) {
                    words.append(Ranked(candidate: Candidate(text: e.word, reading: e.reading, consumed: parse.ends[k - 1], sentence: false), rank: weight(e.rank, pairs.count(previous, e.word)), completion: last, order: words.count))
                }
            }
        }
        // Longer coverage first; exact syllables before completions of an unfinished one; then the more common word.
        words.sort { a, b in
            if a.candidate.consumed != b.candidate.consumed { return a.candidate.consumed > b.candidate.consumed }
            if a.completion != b.completion { return !a.completion }
            if a.rank != b.rank { return a.rank < b.rank }
            return a.order < b.order
        }
        // The strip shows the best full matches, then the best few partial picks (西 for xi'an), then the rest.
        var ordered: [Candidate] = [], rest: [Candidate] = [], taken: [Int: Int] = [:]
        let top = words.first?.candidate.consumed ?? 0
        for r in words {
            let count = taken[r.candidate.consumed] ?? 0, quota = r.candidate.consumed == top ? 8 : 3
            if count < quota { ordered.append(r.candidate); taken[r.candidate.consumed] = count + 1 } else { rest.append(r.candidate) }
        }
        for c in ordered + rest {
            if out.count >= limit { break }
            if seen.insert(c.text + "|\(c.consumed)").inserted { out.append(c) }
        }
        return out
    }
    /// What is left in the buffer after a pick, without the boundary apostrophe.
    static func remainder(_ buffer: String, picked: Candidate) -> String {
        var rest = String(buffer.dropFirst(min(buffer.count, picked.consumed)))
        while rest.hasPrefix("'") { rest.removeFirst() }
        return rest
    }

    /// The most likely characters for the whole buffer: fewest words, then the most common ones
    /// (a short dynamic program over the syllables). Nil when one word already covers it all.
    /// A pack rank weighed by context: count is how many sentences have the word's first character after the previous one.
    static func weight(_ rank: Int, _ count: Int) -> Double { Double(rank) / (1 + Double(count)) }
    /// How many spellings of one syllable span the sentence weighs against each other by context.
    static let sentenceChoices = 8
    static func sentence(_ parse: Parse, buffer: String, readings: Readings, previous: UInt32? = nil, pairs: ChinesePairs = .none) -> Candidate? {
        let n = parse.syllables.count
        guard n >= 2 else { return nil }
        var cost = [Double](repeating: .greatestFiniteMagnitude, count: n + 1), text = [String](repeating: "", count: n + 1), reading = [String](repeating: "", count: n + 1)
        var tail = [UInt32?](repeating: nil, count: n + 1)
        cost[0] = 0; tail[0] = previous
        var best: [String: [Entry]] = [:]
        for i in 0..<n where cost[i] < .greatestFiniteMagnitude {
            for j in stride(from: min(n, i + maxWordSyllables), to: i, by: -1) {
                let last = j == n && parse.partial, k = key(parse.syllables, from: i, to: j) + (last ? "…" : "")
                let found: [Entry]
                if let cached = best[k] { found = cached } else {
                    found = Array(readings(key(parse.syllables, from: i, to: j), last, 64).filter { fits($0.reading, parse.syllables, from: i, to: j, lastPartial: last) }.prefix(sentenceChoices))
                    best[k] = found
                }
                // Each word costs 1, plus up to 1 for rarity: fewer, more common words win. The few most common
                // spellings of the span compete, weighed by the character before them (the previous word's last,
                // or the text before the buffer): after 我, xiang is 想 rather than 向.
                for e in (pairs.size == 0 ? Array(found.prefix(1)) : found) {
                    let c = cost[i] + 1 + min(1, weight(e.rank, pairs.count(tail[i], e.word)) / 200000)
                    if c < cost[j] { cost[j] = c; tail[j] = e.word.unicodeScalars.last?.value; text[j] = text[i] + e.word; reading[j] = reading[i].isEmpty ? e.reading : reading[i] + " " + e.reading }
                }
            }
        }
        guard cost[n] < .greatestFiniteMagnitude else { return nil }
        // The best single word for the whole buffer already says it: no separate sentence candidate.
        if let whole = readings(key(parse.syllables, from: 0, to: n), parse.partial, 64).first(where: { fits($0.reading, parse.syllables, from: 0, to: n, lastPartial: parse.partial) }), whole.word == text[n] { return nil }
        return Candidate(text: text[n], reading: reading[n], consumed: buffer.count, sentence: true)
    }

    // MARK: Tones and labels

    private static let toned: [String] = ["āáǎà", "ēéěè", "īíǐì", "ōóǒò", "ūúǔù", "ǖǘǚǜ"]
    private static let plain: [Character] = ["a", "e", "i", "o", "u", "ü"]
    /// Tone 1-4 of a tone-marked syllable, 5 for the neutral tone.
    static func tone(_ syllable: String) -> Int {
        for c in syllable.precomposedStringWithCanonicalMapping {
            for marks in toned { if let t = marks.firstIndex(of: c) { return marks.distance(from: marks.startIndex, to: t) + 1 } }
        }
        return 5
    }
    /// "nǚ" → "nv", "Zhōng" → "zhong".
    static func toneless(_ syllable: String) -> String {
        String(syllable.precomposedStringWithCanonicalMapping.lowercased().map { c -> Character in
            var out = c
            for (v, marks) in toned.enumerated() where marks.contains(c) { out = plain[v] }
            return out == "ü" ? "v" : out
        })
    }

    // MARK: Zhuyin

    private static let initials: [(String, String)] = [("zh", "ㄓ"), ("ch", "ㄔ"), ("sh", "ㄕ"), ("b", "ㄅ"), ("p", "ㄆ"), ("m", "ㄇ"), ("f", "ㄈ"), ("d", "ㄉ"), ("t", "ㄊ"), ("n", "ㄋ"), ("l", "ㄌ"),
        ("g", "ㄍ"), ("k", "ㄎ"), ("h", "ㄏ"), ("j", "ㄐ"), ("q", "ㄑ"), ("x", "ㄒ"), ("r", "ㄖ"), ("z", "ㄗ"), ("c", "ㄘ"), ("s", "ㄙ")]
    private static let finals: [String: String] = {
        var out: [String: String] = [:]
        let f = "a ㄚ,o ㄛ,e ㄜ,ê ㄝ,ai ㄞ,ei ㄟ,ao ㄠ,ou ㄡ,an ㄢ,en ㄣ,ang ㄤ,eng ㄥ,er ㄦ,ong ㄨㄥ,i ㄧ,ia ㄧㄚ,io ㄧㄛ,ie ㄧㄝ,iao ㄧㄠ,iou ㄧㄡ,ian ㄧㄢ,in ㄧㄣ,iang ㄧㄤ,ing ㄧㄥ,iong ㄩㄥ," +
            "u ㄨ,ua ㄨㄚ,uo ㄨㄛ,uai ㄨㄞ,uei ㄨㄟ,uan ㄨㄢ,uen ㄨㄣ,uang ㄨㄤ,ueng ㄨㄥ,v ㄩ,ve ㄩㄝ,van ㄩㄢ,vn ㄩㄣ"
        for pair in f.split(separator: ",") { let p = pair.split(separator: " "); out[String(p[0])] = String(p[1]) }
        return out
    }()
    /// Toneless pinyin syllable → zhuyin, deterministically (standard Taiwanese spelling). Nil if not a syllable.
    static func zhuyin(_ pinyin: String) -> String? {
        let s = pinyin.lowercased().replacingOccurrences(of: "ü", with: "v")
        guard syllable(s) else { return nil }
        switch s { case "zhi": return "ㄓ"; case "chi": return "ㄔ"; case "shi": return "ㄕ"; case "ri": return "ㄖ"; case "zi": return "ㄗ"; case "ci": return "ㄘ"; case "si": return "ㄙ"; default: break }
        var initial = "", rest = s
        for (letters, symbol) in initials where s.hasPrefix(letters) { initial = symbol; rest = String(s.dropFirst(letters.count)); break }
        if initial.isEmpty {
            // y and w spellings stand for i, u and ü.
            if rest.hasPrefix("yu") { rest = "v" + rest.dropFirst(2) }
            else if ["yi", "yin", "ying"].contains(rest) { rest = String(rest.dropFirst()) }
            else if rest.hasPrefix("y") { rest = "i" + rest.dropFirst() }
            else if rest == "wu" { rest = "u" }
            else if rest.hasPrefix("w") { rest = "u" + rest.dropFirst() }
            if rest == "iu" { rest = "iou" }
        } else {
            if ["ㄐ", "ㄑ", "ㄒ"].contains(initial) && rest.hasPrefix("u") { rest = "v" + rest.dropFirst() }
            if rest == "iu" { rest = "iou" } else if rest == "ui" { rest = "uei" } else if rest == "un" { rest = "uen" }
        }
        guard let fin = finals[rest] else { return nil }
        return initial + fin
    }
    private static let pinyinOf: [String: String] = {
        var out: [String: String] = [:]
        for s in syllables.sorted() { if let z = zhuyin(s), out[z] == nil { out[z] = s } }
        return out
    }()
    /// Zhuyin syllable (no tone mark) → toneless pinyin, or nil.
    static func pinyin(_ zhuyin: String) -> String? { pinyinOf[zhuyin] }
    static let toneMarks: [Character] = ["ˊ", "ˇ", "ˋ", "˙"]
    /// Tone number of a zhuyin tone key: ˊ 2, ˇ 3, ˋ 4, ˙ 5 (neutral); tone 1 has no mark.
    static func zhuyinTone(_ mark: Character) -> Int { toneMarks.firstIndex(of: mark).map { $0 + 2 } ?? 1 }
    /// Tone-marked pinyin reading ("nǐ hǎo") → zhuyin with tone marks ("ㄋㄧˇ ㄏㄠˇ").
    static func zhuyinReading(_ reading: String) -> String {
        parts(reading).map { part -> String in
            guard let z = zhuyin(toneless(part)) else { return part }
            let t = tone(part)
            return t == 5 ? "˙" + z : t == 1 ? z : z + String(toneMarks[t - 2])
        }.joined(separator: " ")
    }

    /// Standard Taiwanese (Dachen) zhuyin keyboard: four rows; tone keys ˊˇˋ˙ sit on the top row.
    static let zhuyinRows = ["ㄅㄉˇˋㄓˊ˙ㄚㄞㄢㄦ", "ㄆㄊㄍㄐㄔㄗㄧㄛㄟㄣ", "ㄇㄋㄎㄑㄕㄘㄨㄜㄠㄤ", "ㄈㄌㄏㄒㄖㄙㄩㄝㄡㄥ"]
    private static let zhuyinKeys = Set(zhuyinRows.joined())
    static func zhuyinKey(_ key: String) -> Bool { key.count == 1 && zhuyinKeys.contains(key.first!) }

    /// Zhuyin buffer → pinyin letters and per-syllable tones (0 = not typed), with each syllable's end in the buffer.
    struct ZhuyinParse { let pinyin: String; let tones: [Int]; let ends: [Int]; let pinyinEnds: [Int] }
    /// Splits typed zhuyin into syllables: a tone key or a symbol that cannot continue the syllable ends it.
    /// Each syllable is spelled in pinyin with apostrophes between, so the pinyin engine reads the same boundaries.
    static func zhuyinToPinyin(_ buffer: String) -> ZhuyinParse {
        var pinyin = "", current = "", tones: [Int] = [], ends: [Int] = [], pinyinEnds: [Int] = []
        func finish(_ tone: Int, _ end: Int) {
            guard !current.isEmpty else { return }
            let p = self.pinyin(current) ?? prefixPinyin(current)
            if !pinyin.isEmpty { pinyin += "'" }
            pinyin += p; pinyinEnds.append(pinyin.count); tones.append(tone); ends.append(end); current = ""
        }
        for (i, c) in buffer.enumerated() {
            if toneMarks.contains(c) { finish(zhuyinTone(c), i + 1); continue }
            // Initials never follow anything, so a symbol that cannot continue the syllable starts the next one.
            if !current.isEmpty && !mayFollow(current, c) { finish(0, i) }
            current.append(c)
        }
        finish(0, buffer.count)
        return ZhuyinParse(pinyin: pinyin, tones: tones, ends: ends, pinyinEnds: pinyinEnds)
    }
    /// Candidates for a zhuyin buffer: the pinyin engine's, with readings whose tones match the typed tone
    /// keys first, and each candidate's consumed length mapped back to zhuyin symbols.
    static func zhuyinCandidates(_ buffer: String, readings: Readings, limit: Int, previous: UInt32? = nil, pairs: ChinesePairs = .none) -> [Candidate] {
        let parse = zhuyinToPinyin(buffer)
        guard !parse.pinyin.replacingOccurrences(of: "'", with: "").isEmpty else { return [] }
        let found = candidates(parse.pinyin, readings: readings, limit: limit * 2, previous: previous, pairs: pairs)
        var ranked: [(Candidate, Int, Int)] = []
        for (i, c) in found.enumerated() {
            var syllables = parse.pinyinEnds.firstIndex(of: c.consumed) ?? -1
            if c.consumed >= parse.pinyin.count { syllables = parse.ends.count - 1 }
            guard syllables >= 0 else { continue }
            let parts = parts(c.reading)
            var mismatches = 0
            for k in 0...syllables where k < parts.count { let typed = parse.tones[k]; if typed != 0 && tone(parts[k]) != typed { mismatches += 1 } }
            ranked.append((Candidate(text: c.text, reading: c.reading, consumed: parse.ends[syllables], sentence: c.sentence), mismatches, i))
        }
        ranked.sort { $0.1 != $1.1 ? $0.1 < $1.1 : $0.2 < $1.2 }
        return Array(ranked.prefix(limit).map(\.0))
    }
    private static func mayFollow(_ current: String, _ next: Character) -> Bool {
        let candidate = current + String(next)
        return pinyinOf.keys.contains { $0.hasPrefix(candidate) }
    }
    /// An incomplete zhuyin syllable ("ㄋ") as the pinyin letters it starts with ("n").
    private static func prefixPinyin(_ zhuyin: String) -> String {
        var best: String?
        for (z, p) in pinyinOf where z.hasPrefix(zhuyin) && (best == nil || p.count < best!.count || (p.count == best!.count && p < best!)) { best = p }
        guard let best else { return "" }
        // The letters the syllable starts with: its initial, or the whole syllable when it has none.
        for (letters, symbol) in initials where best.hasPrefix(letters) && zhuyin == symbol { return letters }
        return best
    }

    // MARK: Punctuation and labels

    /// Full-width Chinese punctuation in Chinese mode; quotes alternate open and close. Nil for other keys.
    static func punctuation(_ key: String, quoteOpen: Bool) -> String? {
        switch key {
        case ",": return "，"; case ".": return "。"; case "?": return "？"; case "!": return "！"; case ":": return "："; case ";": return "；"
        case "\"": return quoteOpen ? "“" : "”"; case "'": return quoteOpen ? "‘" : "’"; case "(": return "（"; case ")": return "）"
        default: return nil
        }
    }
    /// Whether the next quote opens: an odd count of open quotes before the cursor means it closes.
    static func quoteOpens(_ before: String, open: Character, close: Character) -> Bool {
        var depth = 0
        for c in before { if c == open { depth += 1 } else if c == close && depth > 0 { depth -= 1 } }
        return depth == 0
    }
    /// "你好 / nǐ hǎo" (pinyin) or "你好 / ㄋㄧˇ ㄏㄠˇ" (zhuyin): the label the owner likes.
    static func label(_ c: Candidate, zhuyin: Bool) -> String {
        let reading = c.reading.trimmingCharacters(in: .whitespaces)
        return reading.isEmpty ? c.text : c.text + " / " + (zhuyin ? zhuyinReading(reading) : reading)
    }
}
