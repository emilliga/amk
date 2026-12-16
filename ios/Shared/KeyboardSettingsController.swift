import UIKit

/// Expanded language controls shared by the main menu and the keyboard setup.
final class KeyboardSettingsController: UIViewController {
    private let embedded: Bool
    private let showAccessNote: Bool
    init(embedded: Bool = false, showAccessNote: Bool = false) { self.embedded = embedded; self.showAccessNote = showAccessNote; super.init(nibName: nil, bundle: nil) }
    required init?(coder: NSCoder) { fatalError("init(coder:) has not been implemented") }
    private let preferences = AMKPreferences()
    private let queue = DispatchQueue(label: "amk.app.dictionary.downloads")
    private var pending = Set<String>()
    private var canDownload: Bool { (parent as? UIInputViewController)?.hasFullAccess ?? true }
    private let accessRequired = "Allow Full Access in iPhone Settings to download here."
    private var statuses: [String: UILabel] = [:]
    private var languageRows: [String: UIView] = [:]
    private var sectionLabels: [UILabel] = []
    private var onAtOpen: [String] = []
    private var searching = false
    private let searchField = UISearchTextField(), searchButton = UIButton(type: .system), moreButton = UIButton(type: .system), searchResult = UILabel()
    private let moreState = Disclosure()
    private var hiddenCount = 0
    private weak var headingLabel: UILabel?, helpLabel: UILabel?
    private func setSearching(_ open: Bool) {
        searching = open; headingLabel?.isHidden = open; searchField.isHidden = !open; helpLabel?.isHidden = open
        searchButton.setImage(UIImage(systemName: open ? "xmark" : "magnifyingglass"), for: .normal)
        searchButton.accessibilityLabel = DeviceText.text(open ? "Close search" : "Search languages")
        if open { searchField.becomeFirstResponder() } else { searchField.text = ""; searchField.resignFirstResponder() }
        filterLanguages()
    }
    private func filterLanguages() {
        let query = searchField.text ?? ""; var found = 0
        for (code, row) in languageRows {
            let shown = searching ? LanguageMenu.matches(query, shownName: AMKCore.languageDisplayName(code), englishName: AMKCore.languageName(code), code: code) : LanguageMenu.listed(code, onAtOpen: onAtOpen, expanded: moreState.expanded)
            row.isHidden = !shown; if shown { found += 1 }
        }
        sectionLabels.forEach { $0.isHidden = searching }
        moreButton.isHidden = searching || hiddenCount == 0
        let moreTitle = moreState.expanded ? DeviceText.text("Show fewer languages") : String(format: DeviceText.text("Show %d more languages"), hiddenCount)
        moreButton.setTitle(moreState.arrow + "  " + moreTitle, for: .normal); moreButton.accessibilityLabel = moreTitle; moreButton.accessibilityValue = DeviceText.text(moreState.state)
        searchResult.isHidden = !searching || query.trimmingCharacters(in: .whitespaces).isEmpty
        searchResult.text = found == 0 ? DeviceText.text("No language matches") : found == 1 ? DeviceText.text("1 found") : String(format: DeviceText.text("%d found"), found)
    }
    override func viewDidLoad() {
        super.viewDidLoad(); title = DeviceText.text("Languages"); view.backgroundColor = embedded ? .clear : .systemBackground
        let scroll = UIScrollView(); scroll.translatesAutoresizingMaskIntoConstraints = false
        let body = UIStackView(); body.axis = .vertical; body.spacing = 14; body.translatesAutoresizingMaskIntoConstraints = false
        if embedded {
            view.addSubview(body)
            NSLayoutConstraint.activate([
                body.leadingAnchor.constraint(equalTo: view.leadingAnchor), body.trailingAnchor.constraint(equalTo: view.trailingAnchor),
                body.topAnchor.constraint(equalTo: view.topAnchor), body.bottomAnchor.constraint(equalTo: view.bottomAnchor)
            ])
        } else {
            view.addSubview(scroll); scroll.addSubview(body)
            NSLayoutConstraint.activate([
                scroll.leadingAnchor.constraint(equalTo: view.leadingAnchor), scroll.trailingAnchor.constraint(equalTo: view.trailingAnchor), scroll.topAnchor.constraint(equalTo: view.safeAreaLayoutGuide.topAnchor), scroll.bottomAnchor.constraint(equalTo: view.bottomAnchor),
                body.leadingAnchor.constraint(equalTo: scroll.contentLayoutGuide.leadingAnchor, constant: 20), body.trailingAnchor.constraint(equalTo: scroll.contentLayoutGuide.trailingAnchor, constant: -20), body.topAnchor.constraint(equalTo: scroll.contentLayoutGuide.topAnchor, constant: 20), body.bottomAnchor.constraint(equalTo: scroll.contentLayoutGuide.bottomAnchor, constant: -20), body.widthAnchor.constraint(equalTo: scroll.frameLayoutGuide.widthAnchor, constant: -40)
            ])
        }
        // Owner, 16 Dec 2026: the selected languages, the 9 most learned under "Languages", then an arrow for the rest; the
        // search icon still finds any (LanguageMenu). The order is fixed while the screen is open.
        let header = UIStackView(); header.alignment = .center; header.spacing = 8
        let heading = UILabel(); heading.text = DeviceText.text("Your languages"); heading.font = .systemFont(ofSize: 20, weight: .semibold)
        searchField.placeholder = DeviceText.text("Search languages"); searchField.isHidden = true; searchField.autocorrectionType = .no; searchField.accessibilityIdentifier = "language-search"
        searchField.addAction(UIAction { [weak self] _ in self?.filterLanguages() }, for: .editingChanged)
        searchButton.setImage(UIImage(systemName: "magnifyingglass"), for: .normal); searchButton.accessibilityLabel = DeviceText.text("Search languages"); searchButton.accessibilityIdentifier = "language-search-button"
        searchButton.addAction(UIAction { [weak self] _ in self?.setSearching(!(self?.searching ?? false)) }, for: .touchUpInside)
        searchButton.widthAnchor.constraint(equalToConstant: 44).isActive = true; searchButton.heightAnchor.constraint(equalToConstant: 44).isActive = true
        headingLabel = heading
        header.addArrangedSubview(heading); header.addArrangedSubview(searchField); header.addArrangedSubview(searchButton); body.addArrangedSubview(header)
        let help = UILabel(); help.numberOfLines = 0; help.text = DeviceText.text("Check a language to download its dictionary. Uncheck it to remove the download. Installed dictionaries work offline."); body.addArrangedSubview(help); helpLabel = help
        searchResult.font = .systemFont(ofSize: 13); searchResult.textColor = .secondaryLabel; searchResult.isHidden = true; body.addArrangedSubview(searchResult)
        onAtOpen = preferences.languages
        var lastSection: String?
        for code in LanguageMenu.order(AMKCore.languagesByDisplayName(AMKCore.availableLanguages.filter(LanguagePacks.offered)), on: onAtOpen) {
            if !LanguageMenu.listed(code, onAtOpen: onAtOpen) && moreButton.superview == nil { body.addArrangedSubview(moreButton) }
            if LanguageMenu.listed(code, onAtOpen: onAtOpen) {
                let section = LanguageMenu.section(code, onAtOpen: onAtOpen)
                if section != lastSection {
                    let label = UILabel(); label.text = DeviceText.text(section); label.font = .systemFont(ofSize: 13); label.textColor = .secondaryLabel
                    body.addArrangedSubview(label); sectionLabels.append(label); lastSection = section
                }
            }
            let row = UIStackView(); row.alignment = .center; row.spacing = 12
            let labels = UIStackView(); labels.axis = .vertical
            let title = UILabel(); title.text = AMKCore.languageDisplayName(code); labels.addArrangedSubview(title)
            let status = UILabel(); status.accessibilityIdentifier = "language-status-" + code; status.font = .systemFont(ofSize: 12); status.textColor = .secondaryLabel; status.numberOfLines = 0; statuses[code] = status; labels.addArrangedSubview(status)
            let toggle = UISwitch(); toggle.isOn = preferences.languages.contains(code); toggle.accessibilityLabel = title.text; toggle.accessibilityIdentifier = "language-" + code
            toggle.addAction(UIAction { [weak self, weak toggle] _ in
                guard let self, let toggle else { return }; var selected = self.preferences.languages
                if !toggle.isOn && selected.count == 1 { toggle.setOn(true, animated: true); return }
                if toggle.isOn { selected.append(code) } else { selected.removeAll { $0 == code } }
                self.preferences.languages = AMKCore.availableLanguages.filter { selected.contains($0) }
                if toggle.isOn { self.download(code) } else { self.remove(code) }
            }, for: .valueChanged)
            row.addArrangedSubview(labels); row.addArrangedSubview(toggle); row.heightAnchor.constraint(greaterThanOrEqualToConstant: 52).isActive = true; body.addArrangedSubview(row); languageRows[code] = row
            update(code)
        }
        hiddenCount = languageRows.keys.filter { !LanguageMenu.listed($0, onAtOpen: onAtOpen) }.count
        moreButton.contentHorizontalAlignment = .leading; moreButton.accessibilityIdentifier = "language-more"
        moreButton.addAction(UIAction { [weak self] _ in self?.moreState.toggle(); self?.filterLanguages() }, for: .touchUpInside)
        filterLanguages()
        if showAccessNote {
            let access = UILabel(); access.numberOfLines = 0; access.font = .systemFont(ofSize: 13); access.textColor = .secondaryLabel
            access.text = DeviceText.text("Enable Allow Full Access for AMK in iPhone Settings to share downloads and colours with the keyboard.")
            body.addArrangedSubview(access)
            let online = UILabel(); online.numberOfLines = 0; online.font = .systemFont(ofSize: 13); online.textColor = .secondaryLabel
            online.text = DeviceText.text("With online translation turned on, a phrase you ask the Owl to translate, and dictionary notes the iPhone can't translate itself, go to Google Cloud Translation through AMK's server. No sign-in or code is needed.")
            let onlineLabel = UILabel()
            onlineLabel.text = DeviceText.text("Allow online translation")
            onlineLabel.numberOfLines = 0
            let onlineToggle = UISwitch()
            onlineToggle.isOn = preferences.allowsOnlineTranslation
            onlineToggle.accessibilityLabel = onlineLabel.text
            onlineToggle.accessibilityIdentifier = "amk-allow-online-translation"
            onlineToggle.addAction(UIAction { [weak self, weak onlineToggle] _ in
                guard let onlineToggle else { return }
                self?.preferences.allowsOnlineTranslation = onlineToggle.isOn
            }, for: .valueChanged)
            let onlineRow = UIStackView(arrangedSubviews: [onlineLabel, onlineToggle])
            onlineRow.alignment = .center
            onlineRow.spacing = 12
            body.insertArrangedSubview(online, at: 0)
            body.insertArrangedSubview(onlineRow, at: 1)
            // Online word notes are on for everyone (owner, 25 Nov 2026): no switch.
            preferences.dropRetiredOnlineNotesSetting()
        }
        if !canDownload {
            let access = UILabel(); access.numberOfLines = 0; access.text = DeviceText.text(accessRequired)
            body.insertArrangedSubview(access, at: 0)
        }
        for code in preferences.languages { download(code) }
    }
    private func update(_ code: String, _ state: String? = nil) {
        if state == nil, LanguagePacks.keyboardOnly(code) { statuses[code]?.text = DeviceText.text(LanguagePacks.keyboardOnlyStatus); return }
        statuses[code]?.text = state ?? (LanguagePacks.installed(code) ? DeviceText.text("Ready offline") : LanguagePacks.outdated(code) ? DeviceText.text("Updating dictionary…") : LanguagePacks.size(code))
    }
    private func download(_ code: String) {
        if LanguagePacks.keyboardOnly(code) { update(code); return }
        guard !pending.contains(code), !LanguagePacks.installed(code) else { return }
        guard canDownload else { update(code, DeviceText.text(accessRequired)); return }
        pending.insert(code); update(code, DeviceText.text("Queued"))
        queue.async { [self] in
            do {
                try LanguagePacks.download(code, wanted: { self.preferences.languages.contains(code) }) { state in DispatchQueue.main.async { self.update(code, state) } }
                DispatchQueue.main.async { self.pending.remove(code); self.update(code) }
            } catch { DispatchQueue.main.async { self.pending.remove(code); self.update(code, self.preferences.languages.contains(code) ? DeviceText.text("Download failed. Uncheck and check to retry.") : DeviceText.text("Removed")) } }
        }
    }
    private func remove(_ code: String) {
        guard canDownload, !LanguagePacks.keyboardOnly(code) else { update(code); return }
        update(code, DeviceText.text("Removing"))
        queue.async { [self] in
            guard !preferences.languages.contains(code) else { return }
            do { try LanguagePacks.remove(code); DispatchQueue.main.async { self.update(code, DeviceText.text("Removed")) } }
            catch { DispatchQueue.main.async { self.update(code, error.localizedDescription) } }
        }
    }
}

final class KeyboardTestController: UIViewController {
    private let text = UITextView()
    override func viewDidLoad() {
        super.viewDidLoad(); title = DeviceText.text("Try your keyboard"); view.backgroundColor = .systemBackground
        text.font = .systemFont(ofSize: 22); text.accessibilityIdentifier = "keyboard-test-input"; text.translatesAutoresizingMaskIntoConstraints = false; view.addSubview(text)
        NSLayoutConstraint.activate([text.leadingAnchor.constraint(equalTo: view.leadingAnchor, constant: 16), text.trailingAnchor.constraint(equalTo: view.trailingAnchor, constant: -16), text.topAnchor.constraint(equalTo: view.safeAreaLayoutGuide.topAnchor), text.bottomAnchor.constraint(equalTo: view.keyboardLayoutGuide.topAnchor)])
        // No input accessory: iOS renders an unthemed grey bar above the extension for it.
    }
    override func viewDidAppear(_ animated: Bool) { super.viewDidAppear(animated); text.becomeFirstResponder() }
}
