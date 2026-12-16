import Foundation

/// The setup ending's timing, the same numbers as Android's CompletionTiming (owner, 1 Dec 2026: iOS waited
/// about a second before typing the first sign; Android shows it at once, then one every 210 ms).
enum CompletionTiming {
    static let glyph: TimeInterval = 0.210, hold: TimeInterval = 1.0, shrink: TimeInterval = 0.9, star: TimeInterval = 0.32, cursorBlink: TimeInterval = 1.0
    static func visibleSigns(_ elapsed: TimeInterval, signs: Int) -> Int { min(signs, max(0, Int(elapsed / glyph) + 1)) }
    static func typingEnd(_ signs: Int) -> TimeInterval { Double(signs - 1) * glyph }
    static func shrinkStart(_ signs: Int) -> TimeInterval { typingEnd(signs) + hold }
    static func end(_ signs: Int) -> TimeInterval { shrinkStart(signs) + shrink + star }
}
