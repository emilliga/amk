import UIKit

/// Offline demonstration; its sample text never reaches the user's document.
/// Owner, 1 Dec 2026: the same script as Android's tutorial (TutorialTimeline), with the signature phrase
/// "Every word opens a new world", the word "world", and the Owl's language bar in its named design.
final class KeyboardTutorialController: UIViewController {
    private let caption = UILabel(), message = UILabel(), definition = UILabel(), origin = UILabel()
    private let timeline = UISlider(), replay = UIButton(type: .system), continueButton = UIButton(type: .system)
    private let demo = UIStackView(), keys = UIStackView()
    private let legend = UIStackView(), suggestions = UILabel()
    private let targets = UIStackView()
    private var targetChips: [String: UILabel] = [:]
    private let duration = TimeInterval(TutorialTimeline.end) / 1000
    private let owl = UIImageView(image: KeyboardAppearance.hieroglyph("owl"))
    private let touch = UIView()
    private let toolbar = UIStackView()
    private let detailGlyph = UIImageView()
    private var keyLabels: [(String, UILabel)] = []
    private var keyBackground = UIColor.white, demoBackground = UIColor.white
    private var timer: Timer?, started: TimeInterval = 0, position: TimeInterval = 0
    /// The tutorial translates into the user's first language other than English, as on Android.
    private let target: String = AMKPreferences().languages.first { $0 != "en" } ?? "es"
    var finished: (() -> Void)?
    private func localized(_ value: String, _ code: String) -> String { (DeviceText.strings[code] as? [String: String])?[value] ?? value }
    override func viewDidLoad() {
        super.viewDidLoad(); view.backgroundColor = KeyboardAppearance.logoBackground
        let scroll = UIScrollView(); scroll.translatesAutoresizingMaskIntoConstraints = false; view.addSubview(scroll)
        let stack = UIStackView(); stack.axis = .vertical; stack.spacing = 10; stack.translatesAutoresizingMaskIntoConstraints = false; scroll.addSubview(stack)
        NSLayoutConstraint.activate([scroll.leadingAnchor.constraint(equalTo: view.safeAreaLayoutGuide.leadingAnchor), scroll.trailingAnchor.constraint(equalTo: view.safeAreaLayoutGuide.trailingAnchor), scroll.topAnchor.constraint(equalTo: view.safeAreaLayoutGuide.topAnchor), scroll.bottomAnchor.constraint(equalTo: view.safeAreaLayoutGuide.bottomAnchor), stack.leadingAnchor.constraint(equalTo: scroll.contentLayoutGuide.leadingAnchor, constant: 14), stack.trailingAnchor.constraint(equalTo: scroll.contentLayoutGuide.trailingAnchor, constant: -14), stack.topAnchor.constraint(equalTo: scroll.contentLayoutGuide.topAnchor, constant: 10), stack.bottomAnchor.constraint(equalTo: scroll.contentLayoutGuide.bottomAnchor, constant: -10), stack.widthAnchor.constraint(equalTo: scroll.frameLayoutGuide.widthAnchor, constant: -28)])
        let fillHeight = stack.heightAnchor.constraint(greaterThanOrEqualTo: scroll.frameLayoutGuide.heightAnchor, constant: -20); fillHeight.priority = .defaultHigh; fillHeight.isActive = true
        legend.axis = .vertical; legend.spacing = 3
        for (glyph, action) in [("owl", "Translate phrase"), ("lion", "Meanings"), ("feathers", "Synonyms"), ("pyramid", "Etymology"), ("eye", "Setup"), ("emoji", "Emoji")] {
            let icon = UIImageView(image: glyph == "emoji" ? KeyboardAppearance.emojiFace : KeyboardAppearance.hieroglyph(glyph))
            icon.tintColor = .white; icon.contentMode = .scaleAspectFit
            icon.widthAnchor.constraint(equalToConstant: 30).isActive = true
            let label = UILabel(); label.text = "= " + DeviceText.text(action)
            label.textColor = .white; label.font = .amk(15); label.numberOfLines = 0
            let entry = UIStackView(arrangedSubviews: [icon, label]); entry.spacing = 7
            legend.addArrangedSubview(entry)
        }
        stack.addArrangedSubview(legend)
        caption.font = .amk(20, weight: .bold); caption.textColor = .white; caption.numberOfLines = 0; caption.accessibilityIdentifier = "tutorial-caption"; stack.addArrangedSubview(caption)
        let above = UIView(), below = UIView()
        stack.addArrangedSubview(above)
        message.font = .amk(23); message.numberOfLines = 0; message.backgroundColor = .white; message.textColor = KeyboardAppearance.color("182834"); message.heightAnchor.constraint(equalToConstant: 72).isActive = true
        message.accessibilityIdentifier = "tutorial-message"; stack.addArrangedSubview(message)
        let preferences = AMKPreferences()
        let colors = preferences.themeColors.map(KeyboardAppearance.color)
        keyBackground = colors[2]; demoBackground = colors[0]
        demo.axis = .vertical; demo.spacing = 4; demo.backgroundColor = colors[0]; demo.layer.cornerRadius = 14
        demo.isLayoutMarginsRelativeArrangement = true
        demo.layoutMargins = UIEdgeInsets(top: 4, left: 7, bottom: 4, right: 7)
        let detail = UIStackView(arrangedSubviews: [detailGlyph, definition]); detail.spacing = 6; detail.alignment = .top
        detailGlyph.tintColor = colors[2]; detailGlyph.contentMode = .scaleAspectFit
        detailGlyph.widthAnchor.constraint(equalToConstant: 32).isActive = true
        for label in [definition, origin] { label.textColor = colors[1]; label.numberOfLines = 0; label.font = .amk(16) }
        let eye = UIImageView(image: KeyboardAppearance.eye())
        eye.tintColor = colors[2]; owl.tintColor = colors[2]
        for icon in [owl, eye] {
            icon.contentMode = .scaleAspectFit
            icon.widthAnchor.constraint(equalToConstant: 40).isActive = true
        }
        suggestions.textColor = colors[1]; suggestions.textAlignment = .center; suggestions.font = .amk(15); suggestions.numberOfLines = 2
        suggestions.adjustsFontSizeToFitWidth = true; suggestions.minimumScaleFactor = 0.7; suggestions.accessibilityIdentifier = "tutorial-suggestions"
        // The Owl's language bar, as in the keyboard: abbreviations (简/繁 for Chinese), the phrase's own first and dimmed.
        targets.distribution = .fillEqually; targets.spacing = 2; targets.accessibilityIdentifier = "tutorial-targets"
        let bar = [("en", true)] + OwlTargets.order(Array(Set([target] + preferences.languages)).sorted { a, b in a == target ? true : b == target ? false : a < b }, source: "en", uses: [:]).prefix(OwlTargets.fits).map { ($0, false) }
        for (code, source) in bar {
            let chip = UILabel(); chip.numberOfLines = 1; chip.textAlignment = .center; chip.font = .amk(15)
            chip.textColor = colors[1]; chip.alpha = source ? 0.55 : 1
            chip.text = OwlTargets.label(code); chip.accessibilityLabel = AMKCore.languageDisplayName(code)
            targets.addArrangedSubview(chip); targetChips[code] = chip
        }
        for view in [suggestions, targets] as [UIView] {
            let height = view.heightAnchor.constraint(equalToConstant: 40); height.priority = .defaultHigh; height.isActive = true
            demo.addArrangedSubview(view)
        }
        for item in [owl, UIView(), eye] { toolbar.addArrangedSubview(item) }
        toolbar.alignment = .center; toolbar.spacing = 6
        let toolbarHeight = toolbar.heightAnchor.constraint(equalToConstant: 28); toolbarHeight.priority = .defaultHigh; toolbarHeight.isActive = true
        demo.addArrangedSubview(toolbar)
        demo.addArrangedSubview(detail); demo.addArrangedSubview(origin)
        keyLabels = addRows(KeyboardAppearance.letterRows(preferences.keyboardLayout), to: keys, colors: colors, letterLayout: true)
        demo.addArrangedSubview(keys)
        stack.addArrangedSubview(demo); stack.addArrangedSubview(below)
        above.heightAnchor.constraint(equalTo: below.heightAnchor).isActive = true
        touch.frame.size = CGSize(width: 24, height: 24)
        touch.layer.cornerRadius = 12; touch.layer.borderWidth = 2
        touch.layer.borderColor = UIColor.white.cgColor
        touch.backgroundColor = KeyboardAppearance.color("007E86").withAlphaComponent(0.65)
        touch.isUserInteractionEnabled = false; touch.isAccessibilityElement = false
        view.addSubview(touch)
        timeline.maximumValue = Float(duration); timeline.accessibilityLabel = DeviceText.text("Tutorial position"); timeline.accessibilityIdentifier = "tutorial-position"
        timeline.addAction(UIAction { [weak self] _ in guard let self else { return }; self.position = Double(self.timeline.value); self.started = ProcessInfo.processInfo.systemUptime - self.position; self.render() }, for: .valueChanged); stack.addArrangedSubview(timeline)
        replay.setTitle(DeviceText.text("Replay"), for: .normal); replay.addAction(UIAction { [weak self] _ in self?.position = 0; self?.started = ProcessInfo.processInfo.systemUptime; self?.render() }, for: .touchUpInside)
        continueButton.addAction(UIAction { [weak self] _ in if let finished = self?.finished { finished() } else { self?.dismiss(animated: true) } }, for: .touchUpInside)
        let actions = UIStackView(arrangedSubviews: [replay,continueButton]); actions.distribution = .fillEqually; stack.addArrangedSubview(actions)
        for button in [replay,continueButton] { button.setTitleColor(.white, for: .normal); button.heightAnchor.constraint(equalToConstant: 44).isActive = true }
        render()
    }
    override func viewDidAppear(_ animated: Bool) {
        super.viewDidAppear(animated); started = ProcessInfo.processInfo.systemUptime - position
        let timer = Timer(timeInterval: UIAccessibility.isReduceMotionEnabled ? 0.35 : 0.032, repeats: true) { [weak self] _ in
            guard let self, self.view.window != nil else { return }; self.position = min(self.duration, ProcessInfo.processInfo.systemUptime - self.started); self.render()
        }; self.timer = timer; RunLoop.main.add(timer, forMode: .common)
    }
    override func viewWillDisappear(_ animated: Bool) { timer?.invalidate(); timer = nil; super.viewWillDisappear(animated) }
    private func addRows(_ rows: [[String]], to board: UIStackView, colors: [UIColor], letterLayout: Bool) -> [(String, UILabel)] {
        var labels: [(String, UILabel)] = []
        board.axis = .vertical; board.spacing = 4
        for (index, values) in rows.enumerated() {
            let row = UIStackView(); row.spacing = 6
            for value in values {
                let label = UILabel()
                label.text = value == "space" ? "" : value; label.textAlignment = .center
                label.font = .systemFont(ofSize: value == "123" || value == "ABC" ? 14 : 20)
                label.adjustsFontSizeToFitWidth = true; label.textColor = colors[1]; label.backgroundColor = colors[2]
                label.layer.cornerRadius = 8; label.clipsToBounds = true
                label.setContentCompressionResistancePriority(.defaultLow, for: .horizontal)
                let systemSymbol = ["⇧": "shift.fill", "⌫": "delete.left"][value]
                let image = ["☺": KeyboardAppearance.emojiFace, "↵": KeyboardAppearance.returnArrow][value]
                    ?? systemSymbol.flatMap { UIImage(systemName: $0) }
                if let image {
                    label.text = nil
                    let icon = UIImageView(image: image)
                    icon.tintColor = colors[1]; icon.translatesAutoresizingMaskIntoConstraints = false
                    label.addSubview(icon)
                    NSLayoutConstraint.activate([icon.centerXAnchor.constraint(equalTo: label.centerXAnchor), icon.centerYAnchor.constraint(equalTo: label.centerYAnchor)])
                }
                row.addArrangedSubview(label); labels.append((value, label))
            }
            row.heightAnchor.constraint(equalToConstant: 44).isActive = true
            board.addArrangedSubview(KeyboardAppearance.keyRow(row, values: values, rowIndex: index, letterLayout: letterLayout))
        }
        return labels
    }

    /// One frame of the shared script (TutorialTimeline), drawn with this screen's views.
    private func render() {
        let t = TutorialTimeline.t(Int(position * 1000)), phrase = TutorialTimeline.phrase, word = TutorialTimeline.word
        let english = Locale.current.localizedString(forLanguageCode: "en") ?? "English"
        let targetName = Locale.current.localizedString(forLanguageCode: target) ?? target.uppercased()
        let translation = localized(phrase, target), translatedWord = localized(word, target)
        caption.text = DeviceText.text(TutorialTimeline.caption(t))
        let shown = TutorialTimeline.shown(t, translation: translation)
        message.text = shown
        let standard = TutorialTimeline.standard(t), details = TutorialTimeline.details(t), exploring = TutorialTimeline.exploring(t)
        let meanings = TutorialTimeline.meanings(t), owlBar = TutorialTimeline.owlBar(t)
        demo.backgroundColor = standard ? KeyboardAppearance.color("D4D8DC") : demoBackground
        toolbar.isHidden = standard
        // The strip: the same candidates, in the same order, as Android's tutorial.
        targets.isHidden = !owlBar; suggestions.isHidden = owlBar
        let lastWord = { (text: String) in String(text.split(separator: " ").last ?? "") }
        if t >= 30000 { suggestions.text = word + " · EN      " + translatedWord + " · " + target.uppercased() }
        else if TutorialTimeline.translated(t) { suggestions.text = lastWord(translation) + "\n" + targetName }
        else if t >= 5800 && t < 15000 { suggestions.text = (exploring ? "etymology" : word) + " · " + english + "      " + localized(exploring ? "etymology" : "world", target) + " · " + target.uppercased() }
        else if TutorialTimeline.typed(t) > 0 && !shown.isEmpty {
            let prefix = AMKCore.prefix(shown).lowercased()
            let next = phrase.split(separator: " ").map(String.init).last { !prefix.isEmpty && $0.lowercased().hasPrefix(prefix) } ?? word
            suggestions.text = next + " · " + english + "      " + DeviceText.text("world") + "      " + word
        } else { suggestions.text = "" }
        // The word's details, then the lion/feathers meanings panel.
        let panel = details || meanings
        definition.superview?.isHidden = !panel; origin.isHidden = !details
        detailGlyph.image = KeyboardAppearance.hieroglyph(meanings && TutorialTimeline.synonyms(t) ? "feathers" : "lion")
        if details {
            definition.text = (exploring ? "etymology" : word) + "\n" + DeviceText.text(exploring ? "The origin and history of a word." : "The earth and all its people.")
            origin.text = "△ " + (exploring ? "etymology" : word) + "\n" + DeviceText.text(exploring ? "From Greek etymon (true sense) and logos (word or study), through Latin etymologia." : "From Old English weorold: human life and the age of people.")
                + "\n" + (exploring ? "Greek → Latin → English" : "etymology: Proto-Germanic → Old English → world")
        } else if meanings {
            definition.text = word + "\n" + DeviceText.text(TutorialTimeline.synonyms(t) ? "earth · globe" : "- The earth and all its people.")
        }
        keys.isHidden = details
        // Touches at Android's moments: keys while typing, the strip, the word, the Owl, the target, the lion.
        let pressed = TutorialTimeline.pressed(t)
        let touched: UIView?
        switch t {
        case 1000..<1600: touched = keyLabels.first { $0.0 == "123" }?.1
        case 5200..<5800, 6800..<7500: touched = suggestions
        case 10500..<12000: touched = origin
        case 21800..<22900: touched = owl
        case 26100..<26800: touched = targetChips[target]
        case 35000..<36000: touched = detailGlyph
        default: touched = pressed.isEmpty ? nil : keyLabels.first { $0.0 == pressed }?.1
        }
        for (_, label) in keyLabels { label.backgroundColor = label === touched ? keyBackground.withAlphaComponent(0.6) : keyBackground }
        touch.isHidden = touched == nil || UIAccessibility.isReduceMotionEnabled && !pressed.isEmpty
        if let touched {
            view.layoutIfNeeded()
            let x = touched === suggestions ? touched.bounds.width * 0.2 : touched.bounds.midX
            touch.center = touched.convert(CGPoint(x: x, y: touched.bounds.midY), to: view)
        }
        timeline.value = Float(position)
        continueButton.setTitle(DeviceText.text(position >= duration ? "Continue" : "Skip"), for: .normal)
    }
}
