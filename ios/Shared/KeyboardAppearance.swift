import UIKit
import CoreText

enum KeyboardAppearance {
    static let logoBackground = color("026162")
    private static let glyphImages: [String: UIImage] = {
        guard let url = Bundle.main.url(forResource: "NotoSansEgyptianHieroglyphs-Regular", withExtension: "ttf"),
              let provider = CGDataProvider(url: url as CFURL),
              let graphicsFont = CGFont(provider) else { return [:] }
        let font = CTFontCreateWithGraphicsFont(graphicsFont, 24, nil, nil)
        let characters = ["eye": "𓂀", "owl": "𓅓", "lion": "𓃭", "feathers": "𓇌"]
        return characters.mapValues { character in
            let line = CTLineCreateWithAttributedString(NSAttributedString(string: character, attributes: [
                NSAttributedString.Key(kCTFontAttributeName as String): font,
                NSAttributedString.Key(kCTForegroundColorAttributeName as String): UIColor.black.cgColor
            ]) as CFAttributedString)
            let bounds = CTLineGetBoundsWithOptions(line, .useGlyphPathBounds)
            return UIGraphicsImageRenderer(size: CGSize(width: 32, height: 24)).image { renderer in
                let context = renderer.cgContext
                context.translateBy(x: 16, y: 12)
                context.scaleBy(x: character == "𓂀" ? 1 : -1, y: -1)
                let scale = min(29 / max(1, bounds.width), 23 / max(1, bounds.height))
                context.scaleBy(x: scale, y: scale)
                context.setTextDrawingMode(.fillStroke)
                context.setStrokeColor(UIColor.black.cgColor)
                context.setLineWidth(0.65 / scale)
                context.setLineJoin(.round)
                context.textPosition = CGPoint(x: -bounds.midX, y: -bounds.midY)
                CTLineDraw(line, context)
            }.withRenderingMode(.alwaysTemplate)
        }
    }()

    static func hieroglyph(_ name: String) -> UIImage? {
        if name == "pyramid" {
            return UIGraphicsImageRenderer(size: CGSize(width: 30, height: 24)).image { _ in
                let path = UIBezierPath()
                path.lineWidth = 1.5; path.lineJoinStyle = .round
                path.move(to: CGPoint(x: 3, y: 21)); path.addLine(to: CGPoint(x: 15, y: 2))
                path.addLine(to: CGPoint(x: 27, y: 21)); path.close()
                path.move(to: CGPoint(x: 15, y: 2)); path.addLine(to: CGPoint(x: 17, y: 21))
                path.move(to: CGPoint(x: 8, y: 13)); path.addLine(to: CGPoint(x: 22, y: 13))
                UIColor.black.setStroke(); path.stroke()
            }.withRenderingMode(.alwaysTemplate)
        }
        return glyphImages[name]
    }

    static let emojiFace = UIGraphicsImageRenderer(size: CGSize(width: 22, height: 22)).image { _ in
        UIColor.black.setStroke(); UIColor.black.setFill()
        let face = UIBezierPath(ovalIn: CGRect(x: 2, y: 2, width: 18, height: 18))
        face.lineWidth = 1.5; face.stroke()
        for x in [CGFloat(7.8), CGFloat(14.2)] {
            UIBezierPath(ovalIn: CGRect(x: x - 1.1, y: 6.8, width: 2.2, height: 2.2)).fill()
        }
        let smile = UIBezierPath()
        smile.move(to: CGPoint(x: 8.3, y: 12.7))
        smile.addCurve(to: CGPoint(x: 13.7, y: 12.7), controlPoint1: CGPoint(x: 8.5, y: 15.6), controlPoint2: CGPoint(x: 13.5, y: 15.6))
        smile.lineWidth = 1.5; smile.lineCapStyle = .round; smile.stroke()
    }.withRenderingMode(.alwaysTemplate)

    static let returnArrow = UIGraphicsImageRenderer(size: CGSize(width: 24, height: 24)).image { _ in
        UIColor.black.setStroke()
        let arrow = UIBezierPath()
        arrow.lineWidth = 2.8
        arrow.lineCapStyle = .round
        arrow.lineJoinStyle = .round
        arrow.move(to: CGPoint(x: 21, y: 4))
        arrow.addLine(to: CGPoint(x: 21, y: 14))
        arrow.addLine(to: CGPoint(x: 3, y: 14))
        arrow.move(to: CGPoint(x: 9, y: 8))
        arrow.addLine(to: CGPoint(x: 3, y: 14))
        arrow.addLine(to: CGPoint(x: 9, y: 20))
        arrow.stroke()
    }.withRenderingMode(.alwaysTemplate)

    static func recentClock() -> UIImage {
        UIGraphicsImageRenderer(size: CGSize(width: 24, height: 24)).image { _ in
            UIColor.black.setStroke()
            let outline = UIBezierPath(ovalIn: CGRect(x: 3, y: 3, width: 18, height: 18))
            outline.lineWidth = 1.8; outline.stroke()
            let hands = UIBezierPath()
            hands.move(to: CGPoint(x: 7, y: 12))
            hands.addLine(to: CGPoint(x: 12, y: 12))
            hands.addLine(to: CGPoint(x: 12, y: 5.7))
            hands.lineWidth = 1.8; hands.lineJoinStyle = .round; hands.lineCapStyle = .round; hands.stroke()
        }.withRenderingMode(.alwaysTemplate)
    }
    static func eye() -> UIImage? { hieroglyph("eye") }

    static func googleAttribution(on surface: UIColor) -> UIImageView {
        var red: CGFloat = 0, green: CGFloat = 0, blue: CGFloat = 0, alpha: CGFloat = 0
        surface.resolvedColor(with: .current).getRed(&red, green: &green, blue: &blue, alpha: &alpha)
        let dark = 0.2126 * red + 0.7152 * green + 0.0722 * blue < 0.5
        let badge = UIImageView(image: UIImage(named: dark ? "google_translate_white" : "google_translate_color"))
        badge.contentMode = .scaleAspectFit; badge.backgroundColor = .clear
        badge.isAccessibilityElement = true; badge.accessibilityLabel = "Powered by Google Translate"
        badge.heightAnchor.constraint(equalToConstant: 14).isActive = true
        return badge
    }

    // P6 item 4: the number pad key appears only on this layer, right after ABC; the space bar makes room.
    static let symbolRows = [["1","2","3","4","5","6","7","8","9","0"],["@","#","€","%","&","*","(",")","'","\""],["+","-","_","=","/",":",";",".","!","?","⌫"],["ABC","number-pad","☺","space",",","↵"]]

    static func letterRows(_ layout: String, cyrillic: Bool = false, scriptKey: Bool = false) -> [[String]] {
        letterRows(layout, alphabet: cyrillic ? "cyrillic" : "latin", scriptKey: scriptKey)
    }
    /// Mirrors KeyboardLayout.alphabets: the alphabets the enabled languages need, in switch order.
    static func alphabets(_ enabled: [String]) -> [String] {
        var out: [String] = []
        let latin = enabled.contains(where: { $0 != "ru" && $0 != "uk" && $0 != "el" && $0 != "ar" && $0 != "ur" && $0 != "ko" && $0 != "bn" && $0 != "th" && !$0.hasPrefix("zh-") && !Devanagari.indic($0) && !JapaneseInput.japanese($0) })
        let japanese = enabled.contains(where: JapaneseInput.japanese)
        let indic = enabled.contains(where: Devanagari.indic)
        if latin { out.append("latin") }
        // Vietnamese (owner, 13 Dec 2026): Telex composes on the Latin letters (Telex).
        if enabled.contains("vi") { out.append("telex") }
        // Hindi and Sanskrit (owner, 1 Dec 2026): InScript Devanagari letters; romanized input stays on the Latin letters.
        if indic { out.append("devanagari") }
        if enabled.contains("ru") { out.append("cyrillic") }
        if enabled.contains("uk") { out.append("ukrainian") }
        if enabled.contains("el") { out.append("greek") }
        // Arabic (owner, 13 Dec 2026): the standard Arabic phone layout.
        if enabled.contains("ar") { out.append("arabic") }
        if enabled.contains("ur") { out.append("urdu") }
        // Korean (owner, 15 Dec 2026): 2-beolsik jamo composed into syllables (HangulInput).
        if enabled.contains("ko") { out.append("hangul") }
        // Bengali (owner, 15 Dec 2026): InScript in Bengali script, Shift the second set of letters (Bengali).
        if enabled.contains("bn") { out.append("bengali") }
        // Thai (owner, 12 Dec 2026): Kedmanee in four rows, Shift the second layer (ThaiText).
        if enabled.contains("th") { out.append("thai") }
        // P6 item 24: pinyin composes Chinese on the Latin letters; zhuyin (Traditional) on the Taiwanese layout.
        if enabled.contains("zh-Hans") || enabled.contains("zh-Hant") { out.append("pinyin") }
        if enabled.contains("zh-Hant") { out.append("zhuyin") }
        // Japanese (owner, rc43): the 12-key flick kana pad, then QWERTY romaji; both compose kana (JapaneseInput).
        if japanese { out.append("kana"); out.append("romaji") }
        if (indic || enabled.contains("bn") || enabled.contains("ar") || enabled.contains("ur") || enabled.contains("th")) && !latin { out.append("latin") }
        return out.isEmpty ? ["latin"] : out
    }
    static func alphabetLabel(_ alphabet: String) -> String { ["cyrillic": "АБ", "bengali": "অআ", "hangul": "한글", "urdu": "اردو", "ukrainian": "ЇЄ", "greek": "ΑΒ", "pinyin": "拼", "zhuyin": "注", "devanagari": "अआ", "kana": "あ", "romaji": "aあ", "telex": "Việt", "arabic": "أب", "thai": "กข"][alphabet] ?? "AB" }
    static func alphabetName(_ alphabet: String) -> String { ["cyrillic": "Cyrillic letters", "bengali": "Bengali letters", "hangul": "Korean letters", "urdu": "Urdu letters", "ukrainian": "Ukrainian letters", "greek": "Greek letters", "pinyin": "Pinyin", "zhuyin": "Zhuyin", "devanagari": "Devanagari letters", "kana": "Japanese kana", "romaji": "Japanese romaji", "telex": "Vietnamese Telex", "arabic": "Arabic letters", "thai": "Thai letters"][alphabet] ?? "Latin letters" }
    /// Alphabets whose Shift is a second set of letters, not capitals: never turned on at a sentence start (Pixel, 16 Dec 2026:
    /// Korean and Bengali opened on their Shift layer). Mirrors KeyboardLayout.secondLayerShift.
    static func secondLayerShift(_ alphabet: String) -> Bool { ["devanagari", "thai", "hangul", "bengali"].contains(alphabet) }
    static func chinese(_ alphabet: String) -> Bool { alphabet == "pinyin" || alphabet == "zhuyin" }
    static func japanese(_ alphabet: String) -> Bool { alphabet == "kana" || alphabet == "romaji" }
    /// Alphabets that compose in a buffer and convert from the strip: pinyin, zhuyin, kana and romaji.
    static func composing(_ alphabet: String) -> Bool { chinese(alphabet) || japanese(alphabet) }
    /// The pack a Chinese alphabet looks up: zhuyin is Traditional; pinyin prefers Simplified.
    static func chineseCode(_ alphabet: String, enabled: [String]) -> String {
        if japanese(alphabet) { return JapaneseInput.packCode(enabled) }
        if alphabet == "zhuyin" { return enabled.contains("zh-Hant") ? "zh-Hant" : "zh-Hans" }
        return enabled.contains("zh-Hans") ? "zh-Hans" : "zh-Hant"
    }
    /// σ ending a Greek word becomes ς when a space or punctuation follows.
    static func finalSigma(before: String) -> Bool {
        guard before.hasSuffix("σ"), let previous = before.dropLast().last else { return false }
        return previous.unicodeScalars.allSatisfy { (0x0370...0x03FF).contains($0.value) || (0x1F00...0x1FFF).contains($0.value) } && AMKCore.isLetter(previous)
    }
    /// Greek in caps lock is written without tonos; dialytika stays.
    static func greekCapsLock(_ text: String) -> String {
        let map: [Character: Character] = ["Ά": "Α", "Έ": "Ε", "Ή": "Η", "Ί": "Ι", "Ό": "Ο", "Ύ": "Υ", "Ώ": "Ω", "ά": "Α", "έ": "Ε", "ή": "Η", "ί": "Ι", "ό": "Ο", "ύ": "Υ", "ώ": "Ω", "ΐ": "Ϊ", "ΰ": "Ϋ"]
        return String(text.map { map[$0] ?? $0 })
    }
    static func letterRows(_ layout: String, alphabet: String, scriptKey: Bool) -> [[String]] {
        var bottom = scriptKey ? ["123", scriptKeyValue, "☺", "space", "↵"] : ["123", "☺", "space", "↵"]
        // The Devanagari and Bengali letters end sentences with the danda, beside the space bar (hold for ॥ and .).
        if alphabet == "devanagari" || alphabet == "bengali" { bottom.insert(Devanagari.danda, at: bottom.count - 1) }
        if alphabet == "kana" { return JapaneseInput.flickRows + [bottom] }
        if alphabet == "zhuyin" {
            // Four letter rows and no shift.
            let z = ChineseInput.zhuyinRows.map { Array($0).map(String.init) }
            return [z[0], z[1], z[2], z[3] + ["⌫"], bottom]
        }
        if alphabet == "thai" {
            // Four letter rows; Shift and delete frame the last one.
            let t = ThaiText.rows.map { $0.unicodeScalars.map(String.init) }
            return [t[0], t[1], t[2], ["⇧"] + t[3] + ["⌫"], bottom]
        }
        let letters = alphabet == "cyrillic" ? AMKPreferences.cyrillicRows : alphabet == "ukrainian" ? AMKPreferences.ukrainianRows : alphabet == "greek" ? AMKPreferences.greekRows : alphabet == "arabic" ? AMKPreferences.arabicRows : alphabet == "urdu" ? AMKPreferences.urduRows : alphabet == "hangul" ? HangulInput.rows.map { Array($0).map(String.init) } : alphabet == "bengali" ? Bengali.rows.map { $0.unicodeScalars.map(String.init) }
            : alphabet == "devanagari" ? Devanagari.rows.map { $0.unicodeScalars.map(String.init) } : AMKPreferences.letterRows(layout)
        return [letters[0], letters[1], ["⇧"] + letters[2] + ["⌫"], bottom]
    }
    /// P6 item 13: switches between the Latin layout and Cyrillic when Russian and a Latin-script language are both on.
    static let scriptKeyValue = "script"
    /// Yucatec Maya and K'iche' (owner, 13 Dec 2026) write the glottal stop with an apostrophe: with either on, the Latin
    /// letters get an apostrophe key before delete. Mirrors KeyboardLayout.withApostrophe.
    static func apostropheKey(_ enabled: [String]) -> Bool { ["yua", "quc", "qu", "gn"].contains(where: enabled.contains) }
    static func withApostrophe(_ rows: [[String]]) -> [[String]] {
        var out = rows; let last = rows.count - 2
        out[last].insert("'", at: out[last].firstIndex(of: "⌫") ?? out[last].count)
        return out
    }
    static func scriptKey(_ enabled: [String]) -> Bool { alphabets(enabled).count > 1 }
    static func cyrillicOnly(_ enabled: [String]) -> Bool { alphabets(enabled) == ["cyrillic"] }
    /// The label names the alphabet the key switches to.
    static func scriptLabel(cyrillic: Bool) -> String { cyrillic ? "AB" : "АБ" }
    /// Dutch: "IJ" is one letter, so j typed right after a word-initial capital I is capital too ("IJsland").
    static func dutchCapitalJ(before: String, enabled: [String]) -> Bool {
        guard enabled.contains("nl"), before.hasSuffix("I") else { return false }
        let previous = before.dropLast().last
        return previous.map { !AMKCore.isLetter($0) } ?? true
    }

    /// Owner, 16 Dec 2026 (a user's screenshot: shift and delete squeezed on the Russian letters): on the row framed by
    /// ⇧ and ⌫, a letter is one column of the widest letter row (the pitch, at least 10) and ⇧ and ⌫ share the rest,
    /// never less than 1.35 letters each. Mirrors KeyboardLayout.sideKeyWeight on Android.
    static let minSideKey: CGFloat = 1.35
    static func sideKeyWeight(letters: Int, pitch: Int) -> CGFloat { max(minSideKey, CGFloat(pitch - letters) / 2) }
    /// Columns of the widest letter row without ⇧ (the bottom row excluded), at least 10.
    static func pitch(_ rows: [[String]]) -> Int { rows.dropLast().filter { !$0.contains("⇧") }.map(\.count).reduce(10, max) }
    /// A key's weight in its row: ⇧ and ⌫ of the shift row follow sideKeyWeight.
    static func keyWeight(_ value: String, in row: [String], pitch: Int) -> CGFloat {
        if (value == "⇧" || value == "⌫") && row.count > 2 && row.first == "⇧" { return sideKeyWeight(letters: row.count - 2, pitch: pitch) }
        return keyWeight(value, in: row)
    }

    static func keyRow(_ row: UIStackView, values: [String], rowIndex: Int, letterLayout: Bool, keypad: Bool = false, pitch: Int = 10) -> UIView {
        let centered = letterLayout && rowIndex == 1 && values.count < pitch
        let container = UIView()
        row.translatesAutoresizingMaskIntoConstraints = false
        container.addSubview(row)
        NSLayoutConstraint.activate([
            row.topAnchor.constraint(equalTo: container.topAnchor),
            row.bottomAnchor.constraint(equalTo: container.bottomAnchor),
            row.centerXAnchor.constraint(equalTo: container.centerXAnchor)
        ])
        if centered {
            let pitchFraction = CGFloat(values.count) / CGFloat(pitch)
            row.widthAnchor.constraint(equalTo: container.widthAnchor, multiplier: pitchFraction,
                                       constant: -(1 - pitchFraction) * row.spacing).isActive = true
        } else {
            row.widthAnchor.constraint(equalTo: container.widthAnchor).isActive = true
        }
        if keypad && rowIndex == 3 {
            // Keep the same four columns even when the host requests a globe key.
            let keys = row.arrangedSubviews
            for key in keys { row.removeArrangedSubview(key); key.removeFromSuperview() }
            let controls = UIStackView(arrangedSubviews: Array(keys.dropLast(3)))
            controls.distribution = .fillEqually
            controls.spacing = row.spacing
            let enterSlot = UIView()
            let enter = keys[keys.count - 1]
            enter.translatesAutoresizingMaskIntoConstraints = false
            enterSlot.addSubview(enter)
            NSLayoutConstraint.activate([
                enter.topAnchor.constraint(equalTo: enterSlot.topAnchor),
                enter.bottomAnchor.constraint(equalTo: enterSlot.bottomAnchor),
                enter.centerXAnchor.constraint(equalTo: enterSlot.centerXAnchor),
                enter.widthAnchor.constraint(equalTo: enterSlot.widthAnchor, multiplier: 0.86)
            ])
            row.addArrangedSubview(controls)
            row.addArrangedSubview(keys[keys.count - 3])
            row.addArrangedSubview(keys[keys.count - 2])
            row.addArrangedSubview(enterSlot)
            row.distribution = .fillEqually
            return container
        }
        if let first = row.arrangedSubviews.first {
            do {
                let weights = values.map { keypad ? 1 : letterLayout ? keyWeight($0, in: values, pitch: pitch) : keyWeight($0, in: values) }
                for index in 1..<values.count {
                    row.arrangedSubviews[index].widthAnchor.constraint(equalTo: first.widthAnchor, multiplier: weights[index] / weights[0]).isActive = true
                }
            }
        }
        return container
    }

    static func keyWeight(_ value: String, in row: [String]) -> CGFloat {
        // The space bar gives up the number pad key's width on the symbols layer.
        if value == "space" && row.contains("number-pad") { return keyWeight("space", in: []) - keyWeight("number-pad", in: []) }
        if value == "space" && row.contains(scriptKeyValue) { return keyWeight("space", in: []) - keyWeight(scriptKeyValue, in: []) }
        switch value {
        case "space": return 5.8
        case "↵": return 2.8
        case "123", "ABC", "☺", "◎", "number-pad", scriptKeyValue: return 1.3
        case "⌫", "⇧": return 1.35
        default: return 1
        }
    }

    static func roundedStar(filled: Bool, size: CGFloat = 26) -> UIImage {
        UIGraphicsImageRenderer(size: CGSize(width: size, height: size)).image { context in
            context.cgContext.scaleBy(x: size / 26, y: size / 26)
            let points: [CGPoint] = (0..<10).map { index in
                let angle = -CGFloat.pi / 2 + CGFloat(index) * .pi / 5
                let radius: CGFloat = index.isMultiple(of: 2) ? 10 : 5
                return CGPoint(x: 13 + cos(angle) * radius, y: 13 + sin(angle) * radius)
            }
            func towards(_ a: CGPoint, _ b: CGPoint) -> CGPoint {
                let length = hypot(b.x - a.x, b.y - a.y)
                return CGPoint(x: a.x + (b.x - a.x) / length * 1.2, y: a.y + (b.y - a.y) / length * 1.2)
            }
            let p = UIBezierPath(); p.lineWidth = 1.7; p.lineJoinStyle = .round
            p.move(to: towards(points[0], points[9]))
            for i in 0..<10 {
                let entry = towards(points[i], points[(i + 9) % 10])
                let exit = towards(points[i], points[(i + 1) % 10])
                p.addLine(to: entry); p.addQuadCurve(to: exit, controlPoint: points[i])
            }
            p.close(); UIColor.black.setStroke(); UIColor.black.setFill()
            if filled { p.fill() }; p.stroke()
        }.withRenderingMode(.alwaysTemplate)
    }

    /// Embedded setup inherits the keyboard surface instead of an opaque
    /// system (black in dark mode) page. Keep native switch/slider behavior.
    static func styleEmbedded(_ view: UIView, foreground: UIColor, excluding excluded: UIView? = nil) {
        guard view !== excluded else { return }
        view.tintColor = foreground
        if let label = view as? UILabel { label.textColor = foreground }
        if let button = view as? UIButton, button.tag != 702 { button.setTitleColor(foreground, for: .normal) }
        if let toggle = view as? UISwitch { toggle.onTintColor = foreground.withAlphaComponent(0.60) }
        if let segments = view as? UISegmentedControl {
            segments.setTitleTextAttributes([.foregroundColor: foreground], for: .normal)
            segments.setTitleTextAttributes([.foregroundColor: foreground], for: .selected)
            segments.selectedSegmentTintColor = foreground.withAlphaComponent(0.22)
        }
        for child in view.subviews { styleEmbedded(child, foreground: foreground, excluding: excluded) }
    }
    /// Hieroglyph icons use the key colour when it stands out from the background (3:1), else the
    /// letter colour; mirrors PaletteContrast.iconColor (Monaco's two dark blues would hide them).
    static func iconColor(key: UIColor, background: UIColor, letters: UIColor) -> UIColor {
        func luminance(_ color: UIColor) -> CGFloat {
            var red: CGFloat = 0, green: CGFloat = 0, blue: CGFloat = 0, alpha: CGFloat = 0
            color.getRed(&red, green: &green, blue: &blue, alpha: &alpha)
            func linear(_ channel: CGFloat) -> CGFloat { channel <= 0.04045 ? channel / 12.92 : CGFloat(pow(Double((channel + 0.055) / 1.055), 2.4)) }
            return 0.2126 * linear(red) + 0.7152 * linear(green) + 0.0722 * linear(blue)
        }
        let a = luminance(key), b = luminance(background)
        return (max(a, b) + 0.05) / (min(a, b) + 0.05) >= 3 ? key : letters
    }
    static func readableForeground(_ preferred: UIColor, on surface: UIColor) -> UIColor {
        func luminance(_ color: UIColor) -> CGFloat {
            var red: CGFloat = 0, green: CGFloat = 0, blue: CGFloat = 0, alpha: CGFloat = 0
            color.getRed(&red, green: &green, blue: &blue, alpha: &alpha)
            func linear(_ channel: CGFloat) -> CGFloat {
                channel <= 0.04045 ? channel / 12.92 : CGFloat(pow(Double((channel + 0.055) / 1.055), 2.4))
            }
            return 0.2126 * linear(red) + 0.7152 * linear(green) + 0.0722 * linear(blue)
        }
        let background = luminance(surface), text = luminance(preferred)
        let contrast = (max(background, text) + 0.05) / (min(background, text) + 0.05)
        if contrast >= 4.5 { return preferred }
        return background >= 0.179 ? .black : .white
    }
    static func color(_ hex: String) -> UIColor {
        let value = UInt32(hex, radix: 16) ?? 0
        return UIColor(red: CGFloat((value >> 16) & 255) / 255, green: CGFloat((value >> 8) & 255) / 255, blue: CGFloat(value & 255) / 255, alpha: 1)
    }
    static func hex(_ color: UIColor) -> String {
        var r: CGFloat = 0, g: CGFloat = 0, b: CGFloat = 0, a: CGFloat = 0
        color.getRed(&r, green: &g, blue: &b, alpha: &a)
        return String(format: "%02X%02X%02X", Int((r * 255).rounded()), Int((g * 255).rounded()), Int((b * 255).rounded()))
    }
}

/// Shares the color editor between the app and the keyboard's settings.
final class KeyboardColorController: UIViewController {
    static let paletteNameFontSize: CGFloat = 16
    private let preferences = AMKPreferences()
    private let embedded: Bool
    private let compactEditor: Bool
    private var shownPalette: AMKPreferences.NamedPalette?
    var editPaletteName: ((String, [String], String?, @escaping (String?) -> Void) -> Void)?
    var previewChanged: ((UIView, [UIColor]) -> Void)?
    private var draft: [String]
    private var editingPaletteID: String?
    private var target = 0
    private let palettesButton = UIButton(type: .system)
    private let saveButton = UIButton(type: .system)
    private let dailyTheme = UISwitch()
    private let previewKeys = UIStackView()
    private var previewLetters: [UILabel] = []
    private var controls: [Int: UIButton] = [:]
    private var actionButtons: [UIButton] = []
    private var sliders: [UISlider] = []
    private var values: [UILabel] = []
    private let brightness = UISlider(), brightnessValue = UILabel()
    private var brightnessReference: [Int: String] = [:]
    /// Targets whose colour the brightness slider itself produced. A new touch on the slider keeps their reference:
    /// a dim result has lost most of its hue to rounding (Codemagic build 89: 2B2C24 came back grey).
    private var brightnessDerived = Set<Int>()
    private let confirmation = UILabel()
    init(embedded: Bool = false, compact: Bool = false, draft: [String] = [], editingPaletteID: String? = nil) {
        self.embedded = embedded
        self.compactEditor = compact
        self.draft = draft
        self.editingPaletteID = editingPaletteID
        super.init(nibName: nil, bundle: nil)
    }
    required init?(coder: NSCoder) { fatalError("init(coder:) has not been implemented") }
    override func viewDidLoad() {
        super.viewDidLoad(); view.backgroundColor = embedded ? .clear : .systemBackground; title = DeviceText.text("Customize keyboard")
        preferences.reload()
        let activePalette = preferences.activePalette()
        shownPalette = activePalette
        if draft.isEmpty { draft = activePalette.colors }
        let stack = UIStackView(); stack.axis = .vertical; stack.spacing = compactEditor ? 6 : 10; stack.translatesAutoresizingMaskIntoConstraints = false
        if embedded {
            view.addSubview(stack)
            NSLayoutConstraint.activate([stack.leadingAnchor.constraint(equalTo: view.leadingAnchor), stack.trailingAnchor.constraint(equalTo: view.trailingAnchor), stack.topAnchor.constraint(equalTo: view.topAnchor), stack.bottomAnchor.constraint(equalTo: view.bottomAnchor)])
        } else {
            let scroll = UIScrollView(); scroll.translatesAutoresizingMaskIntoConstraints = false; view.addSubview(scroll); scroll.addSubview(stack)
            NSLayoutConstraint.activate([
                scroll.leadingAnchor.constraint(equalTo: view.leadingAnchor), scroll.trailingAnchor.constraint(equalTo: view.trailingAnchor), scroll.topAnchor.constraint(equalTo: view.safeAreaLayoutGuide.topAnchor), scroll.bottomAnchor.constraint(equalTo: view.safeAreaLayoutGuide.bottomAnchor),
                stack.leadingAnchor.constraint(equalTo: scroll.contentLayoutGuide.leadingAnchor, constant: 16), stack.trailingAnchor.constraint(equalTo: scroll.contentLayoutGuide.trailingAnchor, constant: -16), stack.topAnchor.constraint(equalTo: scroll.contentLayoutGuide.topAnchor, constant: 16), stack.bottomAnchor.constraint(equalTo: scroll.contentLayoutGuide.bottomAnchor, constant: -16), stack.widthAnchor.constraint(equalTo: scroll.frameLayoutGuide.widthAnchor, constant: -32)
            ])
        }
        let layouts = UISegmentedControl(items: AMKPreferences.keyboardLayouts)
        layouts.accessibilityIdentifier = "keyboard-layouts"
        layouts.selectedSegmentIndex = AMKPreferences.keyboardLayouts.firstIndex(of: preferences.keyboardLayout) ?? 0
        layouts.addAction(UIAction { [weak self, weak layouts] _ in
            guard let self, let layouts, layouts.selectedSegmentIndex >= 0 else { return }
            self.preferences.keyboardLayout = AMKPreferences.keyboardLayouts[layouts.selectedSegmentIndex]
            self.rebuildPreviewKeys(); self.updatePreview()
        }, for: .valueChanged)
        stack.addArrangedSubview(layouts)
        let targets = UIStackView(); targets.distribution = .fillEqually; targets.spacing = 4
        for (index, name) in [(0, "Background"), (2, "Buttons"), (1, "Letters")] {
            let button = UIButton(type: .custom); button.setTitle(DeviceText.text(name), for: .normal); button.accessibilityIdentifier = "color-" + String(index); button.tag = 702
            button.titleLabel?.adjustsFontSizeToFitWidth = true; button.heightAnchor.constraint(greaterThanOrEqualToConstant: compactEditor ? 36 : 44).isActive = true
            button.addAction(UIAction { [weak self] _ in self?.target = index; self?.loadSliders(); self?.updatePreview() }, for: .touchUpInside)
            controls[index] = button; targets.addArrangedSubview(button)
        }
        stack.addArrangedSubview(targets)
        for (index, name) in ["Red", "Green", "Blue"].enumerated() {
            let row = UIStackView(); row.alignment = .center; row.spacing = 8
            let label = UILabel(); label.text = DeviceText.text(name); label.font = .systemFont(ofSize: 13); label.widthAnchor.constraint(equalToConstant: 52).isActive = true
            let slider = UISlider(); slider.minimumValue = 0; slider.maximumValue = 255; slider.accessibilityLabel = DeviceText.text(name); slider.accessibilityIdentifier = "color-channel-" + String(index)
            slider.addAction(UIAction { [weak self] _ in
                guard let self else { return }; self.draft[self.target] = self.sliders.map { String(format: "%02X", Int($0.value.rounded())) }.joined()
                self.brightnessReference[self.target] = self.draft[self.target]; self.brightnessDerived.remove(self.target)
                self.confirmation.text = nil; self.updatePreview()
            }, for: .valueChanged)
            let value = UILabel(); value.font = .monospacedDigitSystemFont(ofSize: 13, weight: .regular); value.widthAnchor.constraint(equalToConstant: 30).isActive = true
            sliders.append(slider); values.append(value); row.addArrangedSubview(label); row.addArrangedSubview(slider); row.addArrangedSubview(value); row.heightAnchor.constraint(equalToConstant: compactEditor ? 32 : 36).isActive = true; stack.addArrangedSubview(row)
        }
        let brightnessRow = UIStackView(); brightnessRow.alignment = .center; brightnessRow.spacing = 8
        let brightnessLabel = UILabel(); brightnessLabel.text = DeviceText.text("Brightness"); brightnessLabel.font = .systemFont(ofSize: 13)
        brightnessLabel.adjustsFontSizeToFitWidth = true; brightnessLabel.minimumScaleFactor = 0.7
        brightnessLabel.widthAnchor.constraint(equalToConstant: 52).isActive = true
        brightness.minimumValue = 0; brightness.maximumValue = 255
        brightness.accessibilityLabel = DeviceText.text("Brightness"); brightness.accessibilityIdentifier = "color-brightness"
        brightness.addAction(UIAction { [weak self] _ in
            guard let self else { return }
            if !self.brightnessDerived.contains(self.target), RGBBrightness.level(self.draft[self.target]) > 0 { self.brightnessReference[self.target] = self.draft[self.target] }
        }, for: .touchDown)
        brightness.addAction(UIAction { [weak self] _ in
            guard let self else { return }
            let reference = self.brightnessReference[self.target] ?? self.draft[self.target]
            self.draft[self.target] = RGBBrightness.adjusting(reference, to: Double(self.brightness.value)); self.brightnessDerived.insert(self.target)
            self.loadSliders(updateReference: false); self.confirmation.text = nil; self.updatePreview()
        }, for: .valueChanged)
        brightnessValue.font = .monospacedDigitSystemFont(ofSize: 13, weight: .regular)
        brightnessValue.widthAnchor.constraint(equalToConstant: 30).isActive = true
        brightnessRow.addArrangedSubview(brightnessLabel); brightnessRow.addArrangedSubview(brightness); brightnessRow.addArrangedSubview(brightnessValue)
        brightnessRow.heightAnchor.constraint(equalToConstant: compactEditor ? 32 : 36).isActive = true; stack.addArrangedSubview(brightnessRow)
        let actions = UIStackView(); actions.distribution = .fillEqually; actions.spacing = 8
        let cancel = UIButton(type: .system)
        cancel.setTitle(DeviceText.text("Cancel"), for: .normal)
        cancel.addAction(UIAction { [weak self] _ in self?.resetDraft() }, for: .touchUpInside)
        saveButton.setTitle(DeviceText.text("Save"), for: .normal)
        saveButton.addAction(UIAction { [weak self] _ in self?.savePaletteEdits() }, for: .touchUpInside)
        for button in [cancel, saveButton] {
            button.heightAnchor.constraint(greaterThanOrEqualToConstant: compactEditor ? 36 : 44).isActive = true
            actions.addArrangedSubview(button); actionButtons.append(button)
        }
        stack.addArrangedSubview(actions); confirmation.font = .systemFont(ofSize: 13); stack.addArrangedSubview(confirmation)
        palettesButton.setTitle(DeviceText.text("Saved Themes"), for: .normal); palettesButton.showsMenuAsPrimaryAction = true
        palettesButton.heightAnchor.constraint(greaterThanOrEqualToConstant: 44).isActive = true
        if let index = stack.arrangedSubviews.firstIndex(where: { $0 === actions }) { stack.insertArrangedSubview(palettesButton, at: index) }
        actionButtons.append(palettesButton)
        previewKeys.axis = .vertical; previewKeys.spacing = 4
        rebuildPreviewKeys()
        stack.insertArrangedSubview(previewKeys, at: 1)
        let vibration = UISwitch(); vibration.isOn = preferences.vibration; vibration.accessibilityIdentifier = "keyboard-vibration"
        vibration.addAction(UIAction { [weak self, weak vibration] _ in self?.preferences.vibration = vibration?.isOn == true; if vibration?.isOn == true { UIImpactFeedbackGenerator(style: .medium).impactOccurred() } }, for: .valueChanged)
        let label = UILabel(); label.text = DeviceText.text("Vibrate on keypress")
        let feedback = UIStackView(arrangedSubviews: [label, vibration]); feedback.alignment = .center; stack.addArrangedSubview(feedback)
        dailyTheme.isOn = preferences.dailyTheme
        dailyTheme.accessibilityIdentifier = "keyboard-daily-theme"
        dailyTheme.accessibilityLabel = DeviceText.text("Change theme daily")
        dailyTheme.addAction(UIAction { [weak self] _ in
            guard let self else { return }
            self.preferences.dailyTheme = self.dailyTheme.isOn
            self.resetDraft()
        }, for: .valueChanged)
        let dailyLabel = UILabel(); dailyLabel.text = DeviceText.text("Change theme daily"); dailyLabel.numberOfLines = 0
        let daily = UIStackView(arrangedSubviews: [dailyLabel, dailyTheme]); daily.alignment = .center
        stack.addArrangedSubview(daily)
        loadSliders(); updatePalettes(); updatePreview()
    }
    override func viewWillAppear(_ animated: Bool) { super.viewWillAppear(animated); refreshSavedColors() }
    func refreshSavedColors() {
        guard isViewLoaded else { return }
        preferences.reload()
        let active = preferences.activePalette()
        if editingPaletteID == nil, let shownPalette, draft == shownPalette.colors, draft != active.colors {
            draft = active.colors
            brightnessReference.removeAll(); brightnessDerived.removeAll()
            loadSliders()
        }
        shownPalette = active
        dailyTheme.setOn(preferences.dailyTheme, animated: false)
        updatePalettes()
        updatePreview()
    }
    private func resetDraft(saved: Bool = false) {
        preferences.reload()
        let active = preferences.activePalette()
        shownPalette = active
        editingPaletteID = nil
        draft = active.colors
        brightnessReference.removeAll(); brightnessDerived.removeAll()
        loadSliders()
        updatePalettes()
        updatePreview()
        confirmation.text = saved ? DeviceText.text("Saved") : nil
    }
    private func applyDraft() {
        preferences.reload()
        if draft != preferences.themeColors {
            preferences.customColors = draft
            preferences.theme = "custom"
        }
        resetDraft(saved: true)
    }
    private func editPalette(_ id: String) {
        preferences.reload()
        guard let palette = preferences.namedPalettes.first(where: { $0.id == id }) else { return }
        editingPaletteID = id
        draft = palette.colors
        brightnessReference.removeAll(); brightnessDerived.removeAll()
        loadSliders()
        updatePalettes()
        updatePreview()
        confirmation.text = nil
    }
    private func savePaletteEdits() {
        guard let id = editingPaletteID else { return }
        preferences.reload()
        var palettes = preferences.namedPalettes
        guard let index = palettes.firstIndex(where: { $0.id == id }) else { resetDraft(); return }
        palettes[index].colors = draft
        preferences.namedPalettes = palettes
        preferences.theme = id
        resetDraft(saved: true)
    }
    private func updatePalettes() {
        let palettes = preferences.namedPalettes
        let activeID = shownPalette?.id
        let selections = palettes.map { palette in
            UIAction(title: palette.name, image: paletteSwatch(palette.colors), state: activeID == palette.id ? .on : .off) { [weak self] _ in
                guard let self else { return }
                self.preferences.reload()
                guard self.preferences.namedPalettes.contains(where: { $0.id == palette.id }) else { return }
                self.preferences.theme = palette.id
                self.resetDraft()
            }
        }
        let management = palettes.map { palette in
            UIMenu(title: palette.name, children: [
                UIAction(title: DeviceText.text("Edit")) { [weak self] _ in self?.editPalette(palette.id) },
                UIAction(title: DeviceText.text("Rename")) { [weak self] _ in self?.namePalette(palette) },
                UIMenu(title: DeviceText.text("Delete"), children: [
                    UIAction(title: DeviceText.text("Delete") + " “" + palette.name + "”", attributes: .destructive) { [weak self] _ in
                        guard let self else { return }
                        self.preferences.reload()
                        let active = self.preferences.theme == palette.id
                        self.preferences.namedPalettes.removeAll { $0.id == palette.id }
                        if active { self.preferences.theme = self.preferences.namedPalettes.first(where: { $0.id == "porcelain" })?.id ?? self.preferences.namedPalettes.first?.id ?? "porcelain" }
                        self.resetDraft()
                    }
                ])
            ])
        }
        var actions: [UIMenuElement] = []
        if !management.isEmpty { actions.append(UIMenu(title: DeviceText.text("Manage saved themes"), children: management)) }
        actions.append(UIMenu(title: "", options: .displayInline, children: selections))
        actions.append(UIAction(title: DeviceText.text("Save as")) { [weak self] _ in self?.namePalette(nil) })
        let selected = palettes.first { $0.id == (editingPaletteID ?? activeID) }
        palettesButton.setTitle(selected?.name ?? DeviceText.text("Saved Themes"), for: .normal)
        palettesButton.titleLabel?.font = .systemFont(ofSize: Self.paletteNameFontSize, weight: selected == nil ? .regular : .bold)
        palettesButton.accessibilityLabel = DeviceText.text("Saved Themes")
        palettesButton.accessibilityValue = selected?.name
        palettesButton.menu = UIMenu(children: actions)
        saveButton.showsMenuAsPrimaryAction = editingPaletteID == nil
        saveButton.menu = editingPaletteID == nil ? UIMenu(children: [
            UIAction(title: DeviceText.text("Apply colors")) { [weak self] _ in self?.applyDraft() },
            UIAction(title: DeviceText.text("Save as")) { [weak self] _ in self?.namePalette(nil) }
        ]) : nil
    }
    private func paletteSwatch(_ colors: [String]) -> UIImage {
        UIGraphicsImageRenderer(size: CGSize(width: 42, height: 24)).image { context in
            for (i, color) in colors.enumerated() { KeyboardAppearance.color(color).setFill(); context.fill(CGRect(x: CGFloat(i * 14), y: 0, width: 14, height: 24)) }
        }.withRenderingMode(.alwaysOriginal)
    }
    private func namePalette(_ palette: AMKPreferences.NamedPalette?) {
        let preferences = self.preferences
        let colors = palette?.colors ?? draft
        let commit: (String?) -> Void = { [weak self] input in
            guard let name = input?.trimmingCharacters(in: .whitespacesAndNewlines), !name.isEmpty else { return }
            preferences.reload()
            var values = preferences.namedPalettes
            if let palette {
                guard let index = values.firstIndex(where: { $0.id == palette.id }) else { return }
                values[index].name = String(name.prefix(40))
                preferences.namedPalettes = values
                self?.refreshSavedColors()
                self?.confirmation.text = DeviceText.text("Saved")
            } else {
                let value = AMKPreferences.NamedPalette(id: UUID().uuidString, name: String(name.prefix(40)), colors: colors)
                values.insert(value, at: 0); preferences.namedPalettes = values
                preferences.theme = value.id
                self?.resetDraft(saved: true)
            }
        }
        if let editPaletteName { editPaletteName(palette?.name ?? "", draft, editingPaletteID, commit); return }
        #if AMK_KEYBOARD_EXTENSION
        // UIKit aborts a keyboard extension that presents an alert (1.0.1 (46) crash reports).
        // The keyboard always sets editPaletteName and names palettes in its own inline editor.
        assertionFailure("Keyboard palette naming needs editPaletteName")
        #else
        let alert = UIAlertController(title: DeviceText.text(palette == nil ? "Saved Themes" : "Rename"), message: nil, preferredStyle: .alert)
        alert.addTextField { $0.text = palette?.name; $0.placeholder = DeviceText.text("Name"); $0.font = .systemFont(ofSize: Self.paletteNameFontSize) }
        alert.addAction(UIAlertAction(title: DeviceText.text("Cancel"), style: .cancel))
        alert.addAction(UIAlertAction(title: DeviceText.text("Save"), style: .default) { [weak alert] _ in
            commit(alert?.textFields?.first?.text)
        })
        present(alert, animated: true)
        #endif
    }
    private func loadSliders(updateReference: Bool = true) {
        if updateReference {
            brightnessReference[target] = RGBBrightness.level(draft[target]) > 0 ? draft[target] : nil
            brightnessDerived.removeAll()
        }
        let color = UInt32(draft[target], radix: 16) ?? 0
        for (index, shift) in [16, 8, 0].enumerated() { sliders[index].value = Float((color >> shift) & 255) }
    }
    private func rebuildPreviewKeys() {
        previewKeys.arrangedSubviews.forEach { $0.removeFromSuperview() }
        previewLetters.removeAll()
        for letters in AMKPreferences.letterRows(preferences.keyboardLayout) {
            let row = UIStackView(); row.distribution = .fillEqually; row.spacing = 4
            for letter in letters {
                let key = UILabel()
                key.text = letter; key.textAlignment = .center
                key.layer.cornerRadius = 8; key.clipsToBounds = true
                row.addArrangedSubview(key); previewLetters.append(key)
            }
            row.heightAnchor.constraint(equalToConstant: compactEditor ? 24 : 34).isActive = true
            previewKeys.addArrangedSubview(row)
        }
    }
    private func updatePreview() {
        let palette = draft.map(KeyboardAppearance.color)
        let surface = palette[0], letters = palette[1], keys = palette[2]
        view.backgroundColor = surface; view.accessibilityIdentifier = "keyboard-color-surface"
        view.accessibilityValue = draft.joined(separator: "/")
        KeyboardAppearance.styleEmbedded(view, foreground: KeyboardAppearance.readableForeground(letters, on: surface))
        let actionForeground = KeyboardAppearance.readableForeground(letters, on: keys)
        for button in actionButtons {
            button.setTitleColor(actionForeground, for: .normal)
            button.backgroundColor = keys
            button.layer.cornerRadius = 10
        }
        for (index, button) in controls {
            button.setTitleColor(actionForeground, for: .normal)
            button.backgroundColor = keys; button.layer.cornerRadius = 12
            button.accessibilityTraits = index == target ? [.button, .selected] : [.button]
            button.accessibilityValue = (index == target ? "Selected · #" : "#") + draft[index]
            button.titleLabel?.font = .systemFont(ofSize: 14, weight: index == target ? .bold : .regular)
        }
        for key in previewLetters { key.textColor = letters; key.backgroundColor = keys }
        for slider in sliders + [brightness] {
            slider.minimumTrackTintColor = letters
            slider.thumbTintColor = .white
        }
        for (index, slider) in sliders.enumerated() { values[index].text = String(Int(slider.value.rounded())) }
        brightness.value = Float(RGBBrightness.level(draft[target])); brightnessValue.text = String(Int(brightness.value.rounded()))
        previewChanged?(view, palette)
    }
}

/// Read-aloud rules, mirroring SpeechPolicy.java: a BCP 47 voice tag per language and the text to read.
enum SpeechText {
    /// As on Android (TextToSpeech's input limit): the speaker reads the whole field (owner, 1 Dec 2026).
    static let maxLength = 4000
    /// The whole field as the keyboard can read it: before the cursor, the selection, after it.
    static func field(_ before: String?, _ selected: String?, _ after: String?) -> String { (before ?? "") + (selected ?? "") + (after ?? "") }
    /// The speaker shows while the field has text to read or a translation can be restored.
    static func showSpeaker(translation: Bool, field: String) -> Bool { translation || !clean(field).isEmpty }
    static func localeTag(_ code: String?) -> String {
        guard let code, !code.isEmpty else { return "en-US" }
        switch code {
        case "pt": return "pt-BR"
        case "zh-Hant": return "zh-TW"
        case "zh-Hans": return "zh-CN"
        case "ja", "ja-Hira", "ja-Kana": return "ja-JP"
        default: return code
        }
    }
    static func clean(_ value: String) -> String {
        let text = value.split(whereSeparator: { $0.isWhitespace }).joined(separator: " ")
        return String(text.prefix(maxLength))
    }
}

/// Larger Text (9 Dec 2026 accessibility audit): AMK's design sizes follow the phone's text size setting
/// (Dynamic Type), capped at `limit` times the design size so screens and the keyboard's panels keep their layout.
/// The keys and the suggestion strip keep fixed sizes, as the system keyboard does.
extension UIFont {
    static func amk(_ size: CGFloat, weight: UIFont.Weight = .regular, limit: CGFloat = 1.8) -> UIFont {
        UIFontMetrics.default.scaledFont(for: .systemFont(ofSize: size, weight: weight), maximumPointSize: size * limit)
    }
}
