import UIKit

/// Route only the key-row gutters; suggestion scrolling and settings keep their own hit tests.
final class KeyboardTouchSurface: UIInputView {
    var keys: [UIButton] = []
    override func hitTest(_ point: CGPoint, with event: UIEvent?) -> UIView? {
        let hit = super.hitTest(point, with: event)
        guard bounds.contains(point), !keys.isEmpty else { return hit }
        if let control = hit as? UIButton, !keys.contains(control) { return hit }
        if let control = hit?.superview as? UIButton, !keys.contains(control) { return hit }
        let active = keys.filter { !$0.isHidden && $0.isEnabled && $0.window != nil }
        let frames = active.map { $0.convert($0.bounds, to: self) }
        guard let first = frames.first else { return hit }
        let region = frames.dropFirst().reduce(first) { $0.union($1) }.insetBy(dx: -4, dy: -2)
        guard region.contains(point) else { return hit }
        guard let index = Self.nearest(point, frames: frames) else { return hit }
        return active[index]
    }
    static func nearest(_ point: CGPoint, frames: [CGRect]) -> Int? {
        frames.indices.min { a, b in
            func distance(_ rect: CGRect) -> CGFloat {
                let x = max(rect.minX - point.x, 0, point.x - rect.maxX)
                let y = max(rect.minY - point.y, 0, point.y - rect.maxY)
                return x*x + y*y
            }
            return distance(frames[a]) < distance(frames[b])
        }
    }
}

final class KeyboardKey: UIButton {
    override func point(inside point: CGPoint, with event: UIEvent?) -> Bool {
        bounds.insetBy(dx: -4, dy: -3).contains(point)
    }
}

/// A tap closes details; a drag remains a scroll. Controls keep their actions.
final class KeyboardDetailsTap: UITapGestureRecognizer, UIGestureRecognizerDelegate {
    static let inspectableTextTag = 810
    weak var protectedView: UIView?
    weak var dismissalStrip: UIView?
    /// Whether a point in a text view lands on its text (with a small margin), rather than on empty space.
    static func touchesText(_ text: UITextView, at point: CGPoint) -> Bool {
        guard !text.text.isEmpty, let range = text.characterRange(at: point) else { return false }
        return text.selectionRects(for: range).contains { $0.rect.insetBy(dx: -6, dy: -4).contains(point) }
    }
    static func isProtected(_ point: CGPoint, starFrame: CGRect) -> Bool {
        starFrame.insetBy(dx: -8, dy: -8).contains(point)
    }
    func gestureRecognizer(_ gestureRecognizer: UIGestureRecognizer, shouldReceive touch: UITouch) -> Bool {
        guard let view else { return false }
        if let star = protectedView,
           Self.isProtected(touch.location(in: view), starFrame: star.convert(star.bounds, to: view)) { return false }
        var touched = touch.view
        while let current = touched, current !== view {
            if let strip = dismissalStrip, current === strip || current.isDescendant(of: strip) { return true }
            if current is UIControl { return false }
            // Owner, 4 Dec 2026: a tap on the blank part of the meanings or etymology text goes back too;
            // only a tap on the words themselves stays (a long press there explores the word).
            if current.tag == Self.inspectableTextTag {
                guard let text = current as? UITextView else { return false }
                return !Self.touchesText(text, at: touch.location(in: text))
            }
            touched = current.superview
        }
        return true
    }
}
