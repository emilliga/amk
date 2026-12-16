import Foundation

/// Owner, 3 Dec 2026: "Your phone shows a warning but don't worry" gets an arrow; the paragraph under it starts hidden,
/// a tap shows it and another hides it. Mirrors Disclosure.java.
final class Disclosure {
    private(set) var expanded = false
    func toggle() { expanded.toggle() }
    /// Owner, 4 Dec 2026: points to the side while the text is hidden, down once it is open.
    var arrow: String { expanded ? "▾" : "▸" }
    /// Announced state (localized in ui-localizations.json).
    var state: String { expanded ? "Expanded" : "Collapsed" }
    /// What a tap does (the arrow's accessibility label).
    var action: String { expanded ? "Hide details" : "Show details" }
}
