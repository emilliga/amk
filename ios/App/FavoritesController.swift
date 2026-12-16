import UIKit

/// Owner, 8 Dec 2026: "Your words" and Favorites should look like the main menu: the active theme's background,
/// rounded rows in the button colour with readable letters, and a matching title bar.
enum MenuTheme {
    struct Colors { let surface: UIColor, foreground: UIColor, row: UIColor, rowText: UIColor }
    static func current(_ preferences: AMKPreferences) -> Colors {
        preferences.reload()
        let c = preferences.activePalette().colors.map(KeyboardAppearance.color)
        let surface = c.first ?? .systemBackground, letters = c.count > 1 ? c[1] : .label, keys = c.count > 2 ? c[2] : surface
        return Colors(surface: surface, foreground: KeyboardAppearance.readableForeground(letters, on: surface),
                      row: keys, rowText: KeyboardAppearance.readableForeground(letters, on: keys))
    }
    static func apply(_ colors: Colors, to controller: UIViewController) {
        controller.view.backgroundColor = colors.surface
        let bar = UINavigationBarAppearance(); bar.configureWithOpaqueBackground(); bar.backgroundColor = colors.surface
        bar.titleTextAttributes = [.foregroundColor: colors.foreground]; bar.largeTitleTextAttributes = [.foregroundColor: colors.foreground]
        controller.navigationItem.standardAppearance = bar; controller.navigationItem.scrollEdgeAppearance = bar
        controller.navigationController?.navigationBar.tintColor = colors.foreground
        if let table = (controller as? UITableViewController)?.tableView {
            table.backgroundColor = colors.surface; table.separatorColor = colors.rowText.withAlphaComponent(0.25)
        }
    }
    static func style(_ cell: UITableViewCell, _ colors: Colors) {
        cell.backgroundColor = colors.row; cell.tintColor = colors.rowText
        cell.textLabel?.textColor = colors.rowText; cell.detailTextLabel?.textColor = colors.rowText.withAlphaComponent(0.8)
        cell.imageView?.tintColor = colors.rowText
    }
}

final class FavoritesController: UITableViewController {
    private let preferences = AMKPreferences()
    private var words: [FavoriteWord] = []
    private lazy var theme = MenuTheme.current(preferences)
    override func viewDidLoad() {
        super.viewDidLoad(); title = DeviceText.text("Favorite words")
        tableView.accessibilityIdentifier = "amk-favorites-list"
        NotificationCenter.default.addObserver(self, selector: #selector(reload), name: UIApplication.didBecomeActiveNotification, object: nil)
    }
    override func viewWillAppear(_ animated: Bool) { super.viewWillAppear(animated); reload() }
    @objc private func reload() {
        theme = MenuTheme.current(preferences); MenuTheme.apply(theme, to: self)
        preferences.reload(); words = preferences.favorites
        tableView.rowHeight = UITableView.automaticDimension
        tableView.estimatedRowHeight = 44
        tableView.reloadData()
    }
    override func tableView(_ tableView: UITableView, numberOfRowsInSection section: Int) -> Int { words.count + 1 }
    override func tableView(_ tableView: UITableView, cellForRowAt indexPath: IndexPath) -> UITableViewCell {
        let cell = UITableViewCell(style: .default, reuseIdentifier: nil)
        if indexPath.row == 0 {
            cell.textLabel?.text = DeviceText.text("Your words") // owner, 28 Nov 2026
            cell.textLabel?.font = .preferredFont(forTextStyle: .headline)
            cell.accessibilityTraits.insert(.button)
        } else {
            let word = words[indexPath.row - 1]
            cell.textLabel?.text = word.word + " · " + AMKCore.languageName(word.language)
            cell.textLabel?.font = .preferredFont(forTextStyle: .body)
        }
        cell.textLabel?.adjustsFontForContentSizeCategory = true
        cell.textLabel?.numberOfLines = 0
        cell.accessoryType = .disclosureIndicator; MenuTheme.style(cell, theme); return cell
    }
    override func tableView(_ tableView: UITableView, didSelectRowAt indexPath: IndexPath) {
        tableView.deselectRow(at: indexPath, animated: true)
        if indexPath.row == 0 { navigationController?.pushViewController(PersonalWordsController(style: .insetGrouped), animated: true) }
        else { navigationController?.pushViewController(FavoriteDetailController(entry: words[indexPath.row - 1]), animated: true) }
    }
}

final class PersonalWordsController: UITableViewController {
    private let preferences = AMKPreferences()
    private var words: [PersonalWord] = []
    private lazy var theme = MenuTheme.current(preferences)

    override func viewDidLoad() {
        super.viewDidLoad()
        title = DeviceText.text("Your words")
        MenuTheme.apply(theme, to: self)
        tableView.tableHeaderView = learningHeader()
        reload()
    }

    /// P6 item 6: "Learn new words automatically (after 3 uses)"; off by default since 15 Dec 2026 (owner).
    private func learningHeader() -> UIView {
        let label = UILabel()
        label.text = DeviceText.text("Learn new words automatically (after 3 uses)")
        label.numberOfLines = 0; label.font = .preferredFont(forTextStyle: .body); label.adjustsFontForContentSizeCategory = true
        label.textColor = theme.foreground
        let toggle = UISwitch(); toggle.onTintColor = theme.row
        toggle.isOn = preferences.learnWords
        toggle.accessibilityIdentifier = "amk-learn-words"
        toggle.addAction(UIAction { [weak self] action in
            guard let self, let toggle = action.sender as? UISwitch else { return }
            self.preferences.reload(); self.preferences.learnWords = toggle.isOn
        }, for: .valueChanged)
        let row = UIStackView(arrangedSubviews: [label, toggle])
        row.alignment = .center; row.spacing = 12
        row.isLayoutMarginsRelativeArrangement = true
        row.layoutMargins = UIEdgeInsets(top: 12, left: 20, bottom: 12, right: 20)
        row.frame = CGRect(x: 0, y: 0, width: 320, height: 72)
        return row
    }

    private func reload() {
        preferences.reload()
        words = preferences.personalWords
        tableView.reloadData()
    }

    override func tableView(_ tableView: UITableView, numberOfRowsInSection section: Int) -> Int { words.count + 1 }

    override func tableView(_ tableView: UITableView, cellForRowAt indexPath: IndexPath) -> UITableViewCell {
        let cell = UITableViewCell(style: .subtitle, reuseIdentifier: nil)
        if indexPath.row == 0 {
            cell.textLabel?.text = DeviceText.text("Add new word")
            cell.imageView?.image = UIImage(systemName: "plus")
            cell.accessibilityTraits.insert(.button)
        } else {
            let item = words[indexPath.row - 1]
            cell.textLabel?.text = item.word
            cell.detailTextLabel?.text = item.learned == true
                ? [item.english, DeviceText.text("learned")].filter { !$0.isEmpty }.joined(separator: " · ")
                : item.english
            cell.selectionStyle = .none
        }
        MenuTheme.style(cell, theme)
        return cell
    }

    override func tableView(_ tableView: UITableView, canEditRowAt indexPath: IndexPath) -> Bool { indexPath.row > 0 }
    override func tableView(_ tableView: UITableView, commit editingStyle: UITableViewCell.EditingStyle, forRowAt indexPath: IndexPath) {
        guard editingStyle == .delete, indexPath.row > 0 else { return }
        preferences.removePersonalWord(words[indexPath.row - 1].word)
        reload()
    }

    override func tableView(_ tableView: UITableView, didSelectRowAt indexPath: IndexPath) {
        tableView.deselectRow(at: indexPath, animated: true)
        guard indexPath.row == 0 else { return }
        let alert = UIAlertController(title: DeviceText.text("Add new word"), message: nil, preferredStyle: .alert)
        for name in ["Word: ", "English meaning (optional): "] {
            alert.addTextField {
                $0.placeholder = DeviceText.text(name).trimmingCharacters(in: CharacterSet(charactersIn: ": "))
            }
        }
        alert.addAction(UIAlertAction(title: DeviceText.text("Cancel"), style: .cancel))
        let save = UIAlertAction(title: DeviceText.text("Save"), style: .default) { [weak self, weak alert] _ in
            guard let self, let fields = alert?.textFields else { return }
            let values = fields.map { ($0.text ?? "").trimmingCharacters(in: .whitespacesAndNewlines) }
            self.preferences.reload()
            self.preferences.savePersonalWord(word: values[0], english: values[1])
            self.reload()
        }
        save.isEnabled = false
        for field in alert.textFields ?? [] {
            field.addAction(UIAction { [weak alert, weak save] _ in
                guard let fields = alert?.textFields, fields.count == 2 else { return }
                let values = fields.map { ($0.text ?? "").trimmingCharacters(in: .whitespacesAndNewlines) }
                save?.isEnabled = (1...80).contains(values[0].count) && values[1].count <= 80
            }, for: .editingChanged)
        }
        alert.addAction(save)
        present(alert, animated: true)
    }
}

final class FavoriteDetailController: UIViewController {
    private let entry: FavoriteWord
    private let preferences = AMKPreferences()
    private let star = UIButton(type: .system)
    init(entry: FavoriteWord) { self.entry = entry; super.init(nibName: nil, bundle: nil) }
    required init?(coder: NSCoder) { fatalError("init(coder:) has not been implemented") }
    override func viewDidLoad() {
        super.viewDidLoad()
        let theme = MenuTheme.current(preferences); MenuTheme.apply(theme, to: self)
        let heading = UIStackView(); heading.alignment = .center; heading.spacing = 12
        let word = UILabel(); word.text = entry.word; word.font = .preferredFont(forTextStyle: .title2); word.adjustsFontForContentSizeCategory = true; word.numberOfLines = 0
        word.textColor = theme.foreground
        word.accessibilityIdentifier = "amk-detail-word"; heading.addArrangedSubview(word)
        star.accessibilityIdentifier = "amk-favorite-star"; updateStar()
        star.addAction(UIAction { [weak self] _ in
            guard let self else { return }; self.preferences.toggleFavorite(self.entry); self.updateStar()
        }, for: .touchUpInside)
        star.widthAnchor.constraint(equalToConstant: 48).isActive = true; star.heightAnchor.constraint(greaterThanOrEqualToConstant: 44).isActive = true; heading.addArrangedSubview(star)
        let text = UITextView(); text.isEditable = false; text.font = .preferredFont(forTextStyle: .body); text.adjustsFontForContentSizeCategory = true
        text.backgroundColor = .clear; text.textColor = theme.foreground; star.tintColor = theme.foreground
        text.accessibilityIdentifier = "amk-word-origin"
        let attribution = KeyboardAppearance.googleAttribution(on: theme.surface)
        attribution.isHidden = true
        // Favorites saved before 1 Dec 2026 may hold text the panels now filter.
        let originals = ([entry.origin] + entry.meanings).map(SensitiveTerms.clean)
        let localized = DictionaryLocalization.localizedOrigin(entry.word, code: entry.language)
        DictionaryLocalization.render(originals, localized: localized, in: self, visibleIn: text) { [weak text] values in
            text?.text = values.filter { !$0.isEmpty }.joined(separator: "\n\n")
            attribution.isHidden = !originals.indices.contains { localized[$0] == nil && DictionaryLocalization.usesGoogle(original: originals[$0], language: DictionaryLocalization.displayLanguage) }
        }
        let stack = UIStackView(arrangedSubviews: [heading, attribution, text]); stack.axis = .vertical; stack.spacing = 12; stack.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(stack)
        NSLayoutConstraint.activate([stack.leadingAnchor.constraint(equalTo: view.safeAreaLayoutGuide.leadingAnchor, constant: 20), stack.trailingAnchor.constraint(equalTo: view.safeAreaLayoutGuide.trailingAnchor, constant: -20), stack.topAnchor.constraint(equalTo: view.safeAreaLayoutGuide.topAnchor, constant: 16), stack.bottomAnchor.constraint(equalTo: view.safeAreaLayoutGuide.bottomAnchor, constant: -16)])
    }
    private func updateStar() {
        let saved = preferences.isFavorite(entry.word, language: entry.language)
        star.setImage(KeyboardAppearance.roundedStar(filled: saved), for: .normal)
        star.accessibilityLabel = DeviceText.text(saved ? "Remove from favorites" : "Save to favorites")
        star.accessibilityValue = saved ? "Saved" : "Not saved"
    }
}
