import Foundation

/// The Owl (owner, 3 Dec 2026, rc46): "keeping the owl always there and when the user clicks it when there are no
/// phrases it does nothing at all". Mirrors OwlButton.java.
enum OwlButton {
    enum Tap: Equatable { case open, close, nothing }
    static func shown(typingSurface: Bool) -> Bool { typingSurface }
    static func tap(phraseMode: Bool, hasPhrase: Bool, allowed: Bool = true) -> Tap {
        if phraseMode { return .close }
        return hasPhrase && allowed ? .open : .nothing
    }
}
