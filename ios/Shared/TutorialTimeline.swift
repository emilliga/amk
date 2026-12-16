import Foundation

/// The tutorial's script, the same as Android's TutorialTimeline (owner, 1 Dec 2026: "keep our signature phrase
/// as the example"). Both are checked against tests/fixtures/tutorial-timeline.json. Positions are milliseconds
/// on the slider; `t` maps them to the script's own clock, which shortens deleting to 0.6 s and retyping to 0.9 s.
enum TutorialTimeline {
    static let phrase = "Every word opens a new world", word = "world"
    static let end = 34000
    static func t(_ position: Int) -> Int {
        let p = max(0, min(end, position))
        return p < 15000 ? p : p < 15600 ? 15000 + (p - 15000) * 2000 / 600 : p < 16500 ? 17000 + (p - 15600) * 3500 / 900 : p + 4000
    }
    static func caption(_ t: Int) -> String {
        t < 1600 ? "Switch to AMK" : t < 6800 ? "Type in your languages" : t < 15000 ? "Tap a word to explore" : t < 21500 ? "Type in your languages"
            : t < 30000 ? "Tap the owl to translate the whole phrase" : t < 34000 ? "Words translate automatically" : t < 38000 ? "Tap lion or feathers to switch" : "Ready to type"
    }
    static func standard(_ t: Int) -> Bool { t < 1600 }
    /// The word's meaning and etymology panel; from 12 s it explores the word "etymology" itself.
    static func details(_ t: Int) -> Bool { t >= 7500 && t < 15000 }
    static func exploring(_ t: Int) -> Bool { t >= 12000 && t < 15000 }
    /// The lion/feathers meanings panel; feathers (synonyms) from 36 s.
    static func meanings(_ t: Int) -> Bool { t >= 34000 && t < 38000 }
    static func synonyms(_ t: Int) -> Bool { t >= 36000 }
    /// The Owl's language bar is open.
    static func owlBar(_ t: Int) -> Bool { t >= 22900 && t < 26800 }
    static func translated(_ t: Int) -> Bool { t >= 26800 && t < 30000 }
    private static let characters = Array(phrase)
    private static var wordAt: Int { phrase.range(of: word).map { phrase.distance(from: phrase.startIndex, to: $0.lowerBound) } ?? 0 }
    private static var pauseAt: Int { min(characters.count, wordAt + word.count) }
    /// Phrase characters typed so far. Float arithmetic as on Android, so both truncate alike.
    static func typed(_ t: Int) -> Int {
        let pause = pauseAt
        if t < 1800 { return 0 }
        if t < 5000 { return Int(Float(pause - 1) * min(1, Float(t - 1800) / 3000)) }
        if t < 5800 { return max(0, pause - 1) }
        if t < 11500 { return pause }
        return pause + Int(Float(characters.count - pause) * min(1, Float(t - 11500) / 4400))
    }
    static func shown(_ t: Int, translation: String) -> String {
        let before = String(characters.prefix(wordAt)), letters = Array(word)
        if t >= 15000 && t < 17000 { return before + String(letters.prefix(max(0, letters.count - Int(Float((t - 15000) * letters.count) / 1800)))) }
        if t >= 17000 && t < 20500 { return before + String(letters.prefix(min(letters.count, Int(Float((t - 17000) * letters.count) / 3000)))) }
        if t >= 20500 && t < 26800 { return phrase }
        if translated(t) { return translation }
        return String(characters.prefix(min(characters.count, typed(t))))
    }
    /// The key being pressed while typing, "⌫" while deleting, or "" (lower case; a space is "space").
    static func pressed(_ t: Int) -> String {
        if t >= 15000 && t < 17000 { return "⌫" }
        let letters = Array(word), c: Character
        if t >= 17000 && t < 20500 { c = letters[min(letters.count - 1, Int(Float((t - 17000) * letters.count) / 3000))] }
        else if t >= 1800 && t < 5000 { c = characters[min(characters.count - 1, typed(t))] }
        else { return "" }
        return c == " " ? "space" : String(c).lowercased()
    }
}
