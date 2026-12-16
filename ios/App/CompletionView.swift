import UIKit

/// Mirrors Android's setup ending; completion dismisses this screen only.
final class CompletionView: UIView {
    var finished: (() -> Void)?
    private var timer: Timer?
    private var started = ProcessInfo.processInfo.systemUptime, paused: TimeInterval?
    private var closing = false, ended = false
    private let reducedMotion = UIAccessibility.isReduceMotionEnabled
    private let motto = "Every word opens a world. Unlock your best self."
    private let signs = ["𓋹","𓇳","𓆣","𓂀"]
    private let logo = UIImage(named: "AppLogo")
    private var phrases: [String] = [], headings: [String] = []
    init(languages: [String]) {
        super.init(frame: .zero)
        backgroundColor = KeyboardAppearance.logoBackground
        for code in languages {
            let pack = DeviceText.strings[code] as? [String: String] ?? [:]
            phrases.append(pack[motto] ?? motto); headings.append(pack["You're all set!"] ?? "You're all set!")
        }
        if phrases.isEmpty { phrases = [motto]; headings = ["You're all set!"] }
        isAccessibilityElement = true
        accessibilityLabel = zip(headings, phrases).map { $0 + " " + $1 }.joined(separator: " ")
        accessibilityHint = DeviceText.text("Tap anywhere to finish")
        addGestureRecognizer(UITapGestureRecognizer(target: self, action: #selector(skip)))
        NotificationCenter.default.addObserver(self, selector: #selector(pause), name: UIApplication.willResignActiveNotification, object: nil)
        NotificationCenter.default.addObserver(self, selector: #selector(resume), name: UIApplication.didBecomeActiveNotification, object: nil)
    }
    required init?(coder: NSCoder) { fatalError("init(coder:) is unavailable") }
    deinit { timer?.invalidate(); NotificationCenter.default.removeObserver(self) }
    override func didMoveToWindow() {
        super.didMoveToWindow()
        if window == nil { pause() } else { resume() }
    }
    @objc private func pause() {
        if paused == nil { paused = ProcessInfo.processInfo.systemUptime }
        timer?.invalidate(); timer = nil
    }
    @objc private func resume() {
        guard window != nil, !ended else { return }
        if let paused { started += ProcessInfo.processInfo.systemUptime - paused; self.paused = nil }
        timer?.invalidate()
        let timer = Timer(timeInterval: reducedMotion ? 0.25 : 1/30, repeats: true) { [weak self] _ in self?.setNeedsDisplay() }
        self.timer = timer; RunLoop.main.add(timer, forMode: .common)
    }
    @objc private func skip() { finish() }
    override func accessibilityActivate() -> Bool { skip(); return true }
    private func close() {
        guard !closing, !ended else { return }
        closing = true; started = ProcessInfo.processInfo.systemUptime; accessibilityLabel = DeviceText.text("Done")
        if reducedMotion { finish() } else { setNeedsDisplay() }
    }
    private func finish() { guard !ended else { return }; ended = true; pause(); finished?() }
    override func draw(_ rect: CGRect) {
        guard !ended else { return }
        let area = bounds.inset(by: safeAreaInsets), width = area.width, height = area.height
        guard width > 0, height > 0 else { return }
        let elapsed = (paused ?? ProcessInfo.processInfo.systemUptime) - started
        let size = min(width * 0.48, 210)
        func drawLogo(_ center: CGPoint, _ side: CGFloat) {
            logo?.draw(in: CGRect(x: area.minX + center.x-side/2, y: area.minY + center.y-side/2, width: side, height: side))
        }
        func text(_ value: String, y: CGFloat, font: UIFont, visible: Int? = nil) {
            let paragraph = NSMutableParagraphStyle(); paragraph.alignment = .center
            let attributed = NSMutableAttributedString(string: value, attributes: [.font:font,.foregroundColor:UIColor.white,.paragraphStyle:paragraph])
            if let visible, visible < value.count {
                let prefix = String(value.prefix(max(0, visible)))
                attributed.addAttribute(.foregroundColor, value: UIColor.clear, range: NSRange(location: prefix.utf16.count, length: value.utf16.count-prefix.utf16.count))
            }
            let box = CGRect(x: area.minX+24, y: area.minY+y, width: width-48, height: height-y)
            attributed.draw(with: box, options: [.usesLineFragmentOrigin,.usesFontLeading], context: nil)
        }
        if !closing {
            var remaining = elapsed
            for (index, phrase) in phrases.enumerated() {
                let duration = 0.350 + Double(phrase.unicodeScalars.count)*0.038 + 2.8
                if remaining < duration {
                    text(headings[index], y: height*0.19, font: .boldSystemFont(ofSize: 30))
                    text(phrase, y: height*0.34, font: .italicSystemFont(ofSize: 21), visible: reducedMotion ? phrase.count : max(0,Int((remaining-0.350)/0.038)))
                    drawLogo(CGPoint(x:width/2,y:height*0.67),size); return
                }
                remaining -= duration
            }
            DispatchQueue.main.async { [weak self] in self?.close() }; return
        }
        let shrinkStart = CompletionTiming.shrinkStart(signs.count)
        if elapsed < shrinkStart {
            // As on Android: the first sign at once, the full line laid out from the start (later signs clear),
            // so the typed line never shifts while it grows.
            let count = CompletionTiming.visibleSigns(elapsed, signs: signs.count), line = signs.joined(separator: " ")
            let shown = signs.prefix(count).joined(separator: " ").count
            text(line, y: height*0.16, font: UIFont(name: "NotoSansEgyptianHieroglyphs-Regular", size: 38) ?? .systemFont(ofSize: 38), visible: shown)
            drawLogo(CGPoint(x:width/2,y:height/2),size)
        } else if elapsed < shrinkStart+CompletionTiming.shrink {
            let t = CGFloat((elapsed-shrinkStart)/CompletionTiming.shrink), scale = (1-t)*(1-t)*(1+2*t)
            drawLogo(CGPoint(x:width/2,y:height/2),size*scale)
        } else if elapsed < CompletionTiming.end(signs.count) {
            let t = CGFloat((elapsed-shrinkStart-CompletionTiming.shrink)/CompletionTiming.star), radius = sin(t * .pi)*22
            UIColor.white.withAlphaComponent(sin(t * .pi)).setFill()
            let center = CGPoint(x:area.midX,y:area.midY), star = UIBezierPath()
            let points: [(CGFloat,CGFloat)] = [(0,-1),(0.18,-0.18),(1,0),(0.18,0.18),(0,1),(-0.18,0.18),(-1,0),(-0.18,-0.18)]
            for (index,point) in points.enumerated() { let p = CGPoint(x:center.x+point.0*radius,y:center.y+point.1*radius); if index == 0 { star.move(to:p) } else { star.addLine(to:p) } }; star.close(); star.fill()
        } else { DispatchQueue.main.async { [weak self] in self?.finish() } }
    }
}
