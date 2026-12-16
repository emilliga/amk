import UIKit
import SwiftUI
import StoreKit

@main final class AppDelegate: UIResponder, UIApplicationDelegate {}

final class AMKWindowSceneDelegate: UIResponder, UIWindowSceneDelegate {
    var window: UIWindow?
    func scene(_ scene: UIScene, willConnectTo session: UISceneSession, options: UIScene.ConnectionOptions) {
        guard let windowScene = scene as? UIWindowScene else { return }
        let window = UIWindow(windowScene: windowScene)
        window.rootViewController = UINavigationController(rootViewController: WelcomeController())
        self.window = window
        window.makeKeyAndVisible()
    }

    func sceneDidBecomeActive(_ scene: UIScene) {
        AMKPlus.listenForTransactions()
        TranslationTrial.assignIfNeeded()
        askForRatingIfDue(scene)
    }

    /// Rate AMK: Apple's own rating prompt, in the app only, once RatePrompt says real use has happened.
    private func askForRatingIfDue(_ scene: UIScene) {
        #if !targetEnvironment(simulator)
        let shared = UserDefaults(suiteName: AMKPreferences.appGroup)
        let now = Date().timeIntervalSince1970
        RatePrompt.record(success: false, in: shared, now: now)
        guard RatePrompt.due(RatePrompt.load(shared), now: now), let windowScene = scene as? UIWindowScene else { return }
        Task { @MainActor in
            // Let the screen settle first; never over the welcome steps' first seconds.
            try? await Task.sleep(for: .seconds(2))
            guard windowScene.activationState == .foregroundActive else { return }
            RatePrompt.save(RatePrompt.asked(RatePrompt.load(shared), now: now), shared)
            AppStore.requestReview(in: windowScene)
        }
        #endif
    }
}

@MainActor private enum TranslationTrial {
    private static var assigning = false

    /// Stores the StoreKit proofs and opens an AMK Plus session. Until the gateway offers sessions,
    /// it falls back to the permanent trial code used by builds up to 49.
    static func assignIfNeeded() {
        #if !targetEnvironment(simulator)
        let preferences = AMKPreferences()
        guard !assigning, OnlinePhraseTranslation.endpoint != nil else { return }
        assigning = true
        Task {
            defer { assigning = false }
            // Retry briefly if the phone opens the app before connectivity returns.
            for attempt in 0..<3 {
                if attempt > 0 { try? await Task.sleep(for: .seconds(3 * attempt)) }
                do {
                    let download = try await AppTransaction.shared
                    guard case .verified = download else { return }
                    CloudSession.saveProofs(appTransaction: download.jwsRepresentation, transaction: await AMKPlus.currentTransaction())
                    if (try? await CloudSession.refresh()) != nil { return }
                    guard !OnlinePhraseTranslation.validCode(preferences.onlinePhraseTrialCode) else { return }
                    preferences.onlinePhraseTrialCode = try await OnlinePhraseTranslation.requestTrial(download.jwsRepresentation)
                    return
                } catch OnlinePhraseTranslation.Failure.invalidCode {
                    return
                } catch {
                    // The next foreground activation can retry without user input.
                }
            }
        }
        #endif
    }
}

/// StoreKit 2 for the single AMK Plus subscription. Entitlement truth lives on the gateway; the app only
/// forwards Apple-signed transactions to it.
@MainActor enum AMKPlus {
    private static var listener: Task<Void, Never>?

    static func listenForTransactions() {
        guard listener == nil else { return }
        listener = Task {
            for await update in Transaction.updates {
                guard case let .verified(transaction) = update else { continue }
                await transaction.finish()
                if CloudSession.paidProductIDs.contains(transaction.productID) { await resync() }
            }
        }
    }

    /// The latest verified, unrevoked AMK Plus transaction JWS, if any.
    static func currentTransaction() async -> String? {
        for await entitlement in Transaction.currentEntitlements {
            if case let .verified(transaction) = entitlement, CloudSession.paidProductIDs.contains(transaction.productID),
               transaction.revocationDate == nil {
                return entitlement.jwsRepresentation
            }
        }
        return nil
    }

    /// Re-reads StoreKit and refreshes the gateway session so the keyboard picks up the new tier.
    @discardableResult static func resync() async -> CloudSession.Status? {
        guard let download = try? await AppTransaction.shared, case .verified = download else { return nil }
        CloudSession.saveProofs(appTransaction: download.jwsRepresentation, transaction: await currentTransaction())
        return try? await CloudSession.refresh()
    }
}

/// The AMK Plus screen, in the keyboard's own colours. Plans come from StoreKit (prices are never hard-coded);
/// a purchase goes through the StoreKit sheet, then its signed transaction goes to the gateway, which raises the
/// monthly allowance (free 30 → AMK Plus 1,500, or 1,500 per Family member). The keyboard never shows prices.
final class PlusController: UIViewController {
    private enum Plan { case individual, family }
    private let stack = UIStackView()
    private let status = UILabel()
    private let cta = UIButton(type: .system)
    private var products: [Plan: Product] = [:]
    private var introLines: [Plan: String] = [:]
    private var selected: Plan = .individual
    private var planCards: [Plan: UIButton] = [:]
    private var colors: [UIColor] = [.systemBackground, .label, .secondarySystemBackground]
    private var foreground: UIColor { KeyboardAppearance.readableForeground(colors[1], on: colors[0]) }
    private var cardForeground: UIColor { KeyboardAppearance.readableForeground(colors[1], on: colors[2]) }

    override func viewDidLoad() {
        super.viewDidLoad()
        title = "AMK Plus"
        let preferences = AMKPreferences(); preferences.reload()
        colors = preferences.activePalette().colors.map(KeyboardAppearance.color)
        view.backgroundColor = colors[0]
        stack.axis = .vertical; stack.spacing = 16; stack.translatesAutoresizingMaskIntoConstraints = false

        let heading = UILabel(); heading.text = "AMK Plus"; heading.font = .amk(30, weight: .bold)
        let subtitle = UILabel(); subtitle.numberOfLines = 0; subtitle.font = .amk(17)
        subtitle.text = DeviceText.text("More cloud translations, for you or your whole family.")
        status.numberOfLines = 0; status.font = .amk(16, weight: .bold); status.accessibilityIdentifier = "amk-plus-status"
        [heading, subtitle].forEach(stack.addArrangedSubview)
        stack.addArrangedSubview(card([status]))

        let benefitsTitle = UILabel(); benefitsTitle.text = DeviceText.text("What you get"); benefitsTitle.font = .amk(22, weight: .bold)
        stack.addArrangedSubview(benefitsTitle)
        for (symbol, text) in [
            ("text.bubble", "1,500 cloud phrase translations a month"),
            ("person.3", "Family: you and up to 5 people, 1,500 each"),
            ("wifi.slash", "Offline dictionaries and on-device translation stay free"),
            ("checkmark.seal", "Only successful translations count"),
        ] {
            stack.addArrangedSubview(benefit(symbol, DeviceText.text(text)))
        }

        let plansTitle = UILabel(); plansTitle.text = DeviceText.text("Choose a plan"); plansTitle.font = .amk(22, weight: .bold)
        stack.addArrangedSubview(plansTitle)
        for plan in [Plan.individual, .family] {
            let button = UIButton(type: .system)
            button.contentHorizontalAlignment = .leading; button.titleLabel?.numberOfLines = 0
            button.layer.cornerRadius = 12; button.layer.borderWidth = 2
            button.contentEdgeInsets = UIEdgeInsets(top: 14, left: 16, bottom: 14, right: 16)
            button.accessibilityIdentifier = plan == .individual ? "amk-plus-plan-individual" : "amk-plus-plan-family"
            button.addAction(UIAction { [weak self] _ in self?.selected = plan; self?.render() }, for: .touchUpInside)
            planCards[plan] = button; stack.addArrangedSubview(button)
        }

        cta.titleLabel?.font = .amk(18, weight: .bold); cta.layer.cornerRadius = 12
        cta.backgroundColor = KeyboardAppearance.logoBackground; cta.setTitleColor(.white, for: .normal)
        cta.heightAnchor.constraint(greaterThanOrEqualToConstant: 52).isActive = true
        cta.accessibilityIdentifier = "amk-plus-subscribe"
        cta.addAction(UIAction { [weak self] _ in self?.purchase() }, for: .touchUpInside)
        stack.addArrangedSubview(cta)

        for (label, identifier, action) in [
            ("Restore purchases", "amk-plus-restore", #selector(restore)),
            ("Redeem code", "amk-plus-redeem", #selector(redeem)),
            ("Manage subscription", "amk-plus-manage", #selector(manage)),
            ("Terms of use", "amk-plus-terms", #selector(terms)),
            ("Privacy policy", "amk-plus-privacy", #selector(privacy)),
        ] {
            let button = UIButton(type: .system); button.setTitle(DeviceText.text(label), for: .normal)
            button.accessibilityIdentifier = identifier; button.contentHorizontalAlignment = .center
            button.heightAnchor.constraint(greaterThanOrEqualToConstant: 44).isActive = true
            button.addTarget(self, action: action, for: .touchUpInside); stack.addArrangedSubview(button)
        }
        let disclosure = UILabel(); disclosure.numberOfLines = 0; disclosure.font = .amk(13)
        disclosure.text = DeviceText.text("Payment is charged to your Apple Account. The subscription renews automatically every month at the price shown unless cancelled at least 24 hours before the end of the current period. Manage or cancel it in your Apple Account settings. AMK Plus Family is shared through Apple Family Sharing.")
        let attribution = UILabel(); attribution.numberOfLines = 0; attribution.font = .amk(13)
        attribution.text = DeviceText.text("Cloud translation by Google Translate. Machine translation can be wrong.")
        stack.addArrangedSubview(disclosure); stack.addArrangedSubview(attribution)

        let scroll = UIScrollView(); scroll.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(scroll); scroll.addSubview(stack)
        NSLayoutConstraint.activate([
            scroll.leadingAnchor.constraint(equalTo: view.leadingAnchor), scroll.trailingAnchor.constraint(equalTo: view.trailingAnchor),
            scroll.topAnchor.constraint(equalTo: view.safeAreaLayoutGuide.topAnchor), scroll.bottomAnchor.constraint(equalTo: view.bottomAnchor),
            stack.leadingAnchor.constraint(equalTo: scroll.contentLayoutGuide.leadingAnchor, constant: 24),
            stack.trailingAnchor.constraint(equalTo: scroll.contentLayoutGuide.trailingAnchor, constant: -24),
            stack.topAnchor.constraint(equalTo: scroll.contentLayoutGuide.topAnchor, constant: 24),
            stack.bottomAnchor.constraint(equalTo: scroll.contentLayoutGuide.bottomAnchor, constant: -24),
            stack.widthAnchor.constraint(equalTo: scroll.frameLayoutGuide.widthAnchor, constant: -48),
        ])
        KeyboardAppearance.styleEmbedded(stack, foreground: foreground)
        render()
        Task { await load(); await AMKPlus.resync(); render() }
    }

    private func card(_ views: [UIView]) -> UIView {
        let box = UIStackView(arrangedSubviews: views); box.axis = .vertical; box.spacing = 6
        box.isLayoutMarginsRelativeArrangement = true; box.layoutMargins = UIEdgeInsets(top: 14, left: 16, bottom: 14, right: 16)
        box.backgroundColor = colors[2]; box.layer.cornerRadius = 12
        return box
    }

    private func benefit(_ symbol: String, _ text: String) -> UIView {
        let icon = UIImageView(image: UIImage(systemName: symbol)); icon.tintColor = foreground
        icon.setContentHuggingPriority(.required, for: .horizontal); icon.widthAnchor.constraint(equalToConstant: 26).isActive = true
        icon.contentMode = .scaleAspectFit
        let label = UILabel(); label.text = text; label.numberOfLines = 0; label.font = .amk(16)
        let row = UIStackView(arrangedSubviews: [icon, label]); row.spacing = 12; row.alignment = .center
        return row
    }

    /// Status, plan cards and the one call to action, from the gateway's tier and StoreKit's localised prices.
    private func render() {
        let preferences = AMKPreferences(); preferences.reload()
        let tier = preferences.cloudTier
        status.text = CloudSession.planStatus(tier: tier, remaining: preferences.cloudRemaining,
                                              reset: CloudSession.resetLabel(preferences.cloudResetOn), localize: DeviceText.text)
        status.textColor = cardForeground
        for (plan, button) in planCards {
            let name = plan == .individual ? "AMK Plus" : "AMK Plus Family"
            let detail = plan == .individual ? DeviceText.text("1,500 cloud translations a month")
                : DeviceText.text("You + 5 people, 1,500 each")
            let price = products[plan].map { String(format: DeviceText.text("%@ a month"), $0.displayPrice) } ?? DeviceText.text("Loading…")
            var lines = [name + " · " + price, detail]
            if let intro = introLines[plan] { lines.append(intro) }
            button.setTitle(lines.joined(separator: "\n"), for: .normal)
            let chosen = plan == selected
            button.backgroundColor = colors[2]
            button.setTitleColor(cardForeground, for: .normal)
            button.layer.borderColor = (chosen ? KeyboardAppearance.logoBackground : colors[2]).cgColor
            button.accessibilityTraits = chosen ? [.button, .selected] : .button
        }
        let paid = tier != "free"
        cta.setTitleColor(.white, for: .normal); cta.backgroundColor = KeyboardAppearance.logoBackground
        cta.isHidden = paid
        cta.isEnabled = products[selected] != nil
        cta.setTitle(selected == .individual ? DeviceText.text("Continue with AMK Plus") : DeviceText.text("Continue with AMK Plus Family"), for: .normal)
        planCards.values.forEach { $0.isHidden = paid }
    }

    private func load() async {
        guard let loaded = try? await Product.products(for: [CloudSession.plusProductID, CloudSession.familyProductID]) else { return }
        for product in loaded {
            let plan: Plan = product.id == CloudSession.familyProductID ? .family : .individual
            products[plan] = product
            if let intro = product.subscription?.introductoryOffer, await product.subscription?.isEligibleForIntroOffer == true {
                introLines[plan] = String(format: DeviceText.text("%@ for the first month, then %@ a month."), intro.displayPrice, product.displayPrice)
            }
        }
        render()
    }

    /// StoreKit purchase sheet → verified transaction → finish → full gateway session with the transaction, which
    /// records the entitlement server-side and returns the new tier and allowance.
    private func purchase() {
        guard let product = products[selected] else { return }
        cta.isEnabled = false
        Task {
            defer { render() }
            var options: Set<Product.PurchaseOption> = []
            if let account = UUID(uuidString: AMKPreferences().cloudAccountToken) { options.insert(.appAccountToken(account)) }
            guard case let .success(result)? = try? await product.purchase(options: options),
                  case let .verified(transaction) = result else { return }
            await transaction.finish()
            await AMKPlus.resync()
        }
    }

    @objc private func restore() { Task { try? await AppStore.sync(); await AMKPlus.resync(); render() } }

    @objc private func redeem() {
        guard let scene = view.window?.windowScene else { return }
        Task { try? await AppStore.presentOfferCodeRedeemSheet(in: scene) }
    }

    @objc private func manage() {
        guard let scene = view.window?.windowScene else { return }
        Task { try? await AppStore.showManageSubscriptions(in: scene); await AMKPlus.resync(); render() }
    }

    @objc private func terms() {
        // Apple's standard licence agreement until AMK's own terms are published (see docs/legal-checklist.md).
        if let url = URL(string: "https://www.apple.com/legal/internet-services/itunes/dev/stdeula/") { UIApplication.shared.open(url) }
    }

    @objc private func privacy() {
        if let url = URL(string: "https://emilliga.github.io/amk-language-packs/privacy.html") { UIApplication.shared.open(url) }
    }
}

final class WelcomeController: UIViewController {
    private var menuActions: [UIButton] = []
    private var textOnlyActions = Set<UIButton>()
    private weak var plusButton: UIButton?
    /// P6 item 10: "AMK Plus active" once the gateway reports Plus or Family.
    private func updatePlusTitle() {
        let preferences = AMKPreferences(); preferences.reload()
        plusButton?.setTitle(DeviceText.text(CloudSession.menuLabel(tier: preferences.cloudTier)), for: .normal)
        // Owner decision (28 Nov 2026): only at the free monthly limit, or with a purchase.
        plusButton?.isHidden = !CloudSession.plusVisible(preferences)
    }
    override func viewWillAppear(_ animated: Bool) {
        super.viewWillAppear(animated); refreshAppearance(); updatePlusTitle()
        if let scroll = view.subviews.first as? UIScrollView { scroll.setContentOffset(.zero, animated: false) }
    }
    @objc private func appearanceDidChange(_ notification: Notification) {
        DispatchQueue.main.async { [weak self] in self?.refreshAppearance() }
    }
    private func refreshAppearance() {
        children.compactMap { $0 as? KeyboardColorController }.forEach { $0.refreshSavedColors() }
    }
    private func applyPalette(_ colors: [UIColor], excluding editor: UIView) {
        let surface: UIColor = colors[0]
        let foreground = KeyboardAppearance.readableForeground(colors[1], on: surface)
        let keyForeground = KeyboardAppearance.readableForeground(colors[1], on: colors[2])
        view.backgroundColor = surface
        KeyboardAppearance.styleEmbedded(view, foreground: foreground, excluding: editor)
        for button in menuActions {
            if button.accessibilityIdentifier == "amk-done" {
                button.backgroundColor = KeyboardAppearance.logoBackground
                button.layer.borderColor = UIColor.clear.cgColor
                button.setTitleColor(.white, for: .normal)
            } else if textOnlyActions.contains(button) {
                button.backgroundColor = surface
                button.layer.borderWidth = 0
            } else {
                button.backgroundColor = colors[2]
                button.setTitleColor(keyForeground, for: .normal)
                button.tintColor = keyForeground
                button.layer.borderColor = keyForeground.withAlphaComponent(0.35).cgColor
            }
        }
        let bar = UINavigationBarAppearance()
        bar.configureWithOpaqueBackground(); bar.backgroundColor = surface
        bar.titleTextAttributes = [.foregroundColor: foreground]
        navigationController?.navigationBar.tintColor = foreground
        navigationItem.standardAppearance = bar; navigationItem.scrollEdgeAppearance = bar
    }
    override func viewDidLoad() {
        super.viewDidLoad(); title = "AMK"; view.backgroundColor = .systemBackground
        NotificationCenter.default.addObserver(self, selector: #selector(appearanceDidChange(_:)), name: UIApplication.didBecomeActiveNotification, object: nil)
        NotificationCenter.default.addObserver(self, selector: #selector(appearanceDidChange(_:)), name: .NSCalendarDayChanged, object: nil)
        let stack = UIStackView(); stack.axis = .vertical; stack.spacing = 20; stack.translatesAutoresizingMaskIntoConstraints = false
        let logo = UIImageView(image: UIImage(named: "AppLogo")); logo.contentMode = .scaleAspectFit
        let logoHolder = UIView()
        logoHolder.heightAnchor.constraint(equalToConstant: 140).isActive = true
        let backing = UIView(); backing.translatesAutoresizingMaskIntoConstraints = false
        backing.layer.shadowColor = UIColor.black.cgColor; backing.layer.shadowOpacity = 0.18
        backing.layer.shadowRadius = 5; backing.layer.shadowOffset = CGSize(width: 0, height: 2)
        logoHolder.addSubview(backing)
        logo.translatesAutoresizingMaskIntoConstraints = false
        logo.layer.cornerRadius = 12; logo.layer.cornerCurve = .continuous; logo.clipsToBounds = true
        backing.addSubview(logo)
        let ratio = logo.image.map { $0.size.width / max(1, $0.size.height) } ?? 1
        let fullHeight = backing.heightAnchor.constraint(equalTo: logoHolder.heightAnchor); fullHeight.priority = .defaultHigh
        NSLayoutConstraint.activate([backing.centerXAnchor.constraint(equalTo: logoHolder.centerXAnchor), backing.centerYAnchor.constraint(equalTo: logoHolder.centerYAnchor), backing.widthAnchor.constraint(lessThanOrEqualTo: logoHolder.widthAnchor), backing.heightAnchor.constraint(lessThanOrEqualTo: logoHolder.heightAnchor), backing.widthAnchor.constraint(equalTo: backing.heightAnchor, multiplier: ratio), fullHeight, logo.topAnchor.constraint(equalTo: backing.topAnchor), logo.bottomAnchor.constraint(equalTo: backing.bottomAnchor), logo.leadingAnchor.constraint(equalTo: backing.leadingAnchor), logo.trailingAnchor.constraint(equalTo: backing.trailingAnchor)])
        stack.addArrangedSubview(logoHolder)
        let title = UILabel(); title.text = DeviceText.text("Your languages.\nOne keyboard."); title.font = .amk(28, weight: .bold); title.numberOfLines = 0; stack.addArrangedSubview(title)
        let name = UILabel(); name.text = "𓂀 Adaptive Multilingual Keyboard"; name.font = .amk(16); name.numberOfLines = 0; stack.addArrangedSubview(name)
        // Owner, 12 Dec 2026: "Update AMK" between the subtitle and Enable, only when the App Store has a newer version
        // (AppStoreUpdate); white on AMK green like the menu's Done button, as on Android (AppUpdate.DONE_BACKGROUND).
        let update = UIButton(type: .system)
        update.setTitle(DeviceText.text(AppStoreUpdate.label), for: .normal)
        update.accessibilityIdentifier = "amk-update"
        update.titleLabel?.font = .amk(17, weight: .bold)
        update.setTitleColor(.white, for: .normal)
        update.backgroundColor = UIColor(red: 0x02 / 255.0, green: 0x61 / 255.0, blue: 0x62 / 255.0, alpha: 1)
        update.layer.cornerRadius = 12; update.layer.cornerCurve = .continuous
        update.heightAnchor.constraint(greaterThanOrEqualToConstant: 48).isActive = true
        update.isHidden = true
        stack.addArrangedSubview(update)
        AppStoreUpdate.check { [weak update] page in
            guard let update else { return }
            update.addAction(UIAction { _ in UIApplication.shared.open(page) }, for: .touchUpInside)
            update.isHidden = false
        }
        let settings = UIButton(type: .system)
        settings.setTitle(DeviceText.text("Open keyboard settings"), for: .normal)
        settings.accessibilityIdentifier = "open-keyboard-settings"
        settings.titleLabel?.font = .amk(17, weight: .bold)
        settings.contentHorizontalAlignment = .center
        settings.heightAnchor.constraint(greaterThanOrEqualToConstant: 48).isActive = true
        settings.addAction(UIAction { _ in
            guard let url = URL(string: UIApplication.openSettingsURLString) else { return }
            UIApplication.shared.open(url)
        }, for: .touchUpInside)
        stack.addArrangedSubview(settings)
        let help = UILabel(); help.numberOfLines = 0
        help.text = DeviceText.text("Enable AMK in iPhone Settings → General → Keyboard → Keyboards → Add New Keyboard.")
        stack.addArrangedSubview(help)
        for (heading, child) in [("Languages", KeyboardSettingsController(embedded: true, showAccessNote: true) as UIViewController), ("Customize keyboard", KeyboardColorController(embedded: true) as UIViewController)] {
            let label = UILabel(); label.text = DeviceText.text(heading); label.font = .amk(22, weight: .bold)
            stack.addArrangedSubview(label)
            if let colors = child as? KeyboardColorController {
                colors.previewChanged = { [weak self] editor, palette in self?.applyPalette(palette, excluding: editor) }
            }
            addChild(child); stack.addArrangedSubview(child.view); child.didMove(toParent: self)
        }
        // Only automated extension tests need a host text field; no Try button ships.
        if ProcessInfo.processInfo.arguments.contains("--keyboard-test") {
            navigationItem.rightBarButtonItem = UIBarButtonItem(title: "Test input", style: .plain, target: self, action: #selector(showTestInput))
        }
        let favorites = UIButton(type: .system)
        favorites.setTitle(DeviceText.text("Favorites"), for: .normal); favorites.setImage(KeyboardAppearance.roundedStar(filled: false, size: 18), for: .normal)
        favorites.accessibilityIdentifier = "amk-open-favorites"; favorites.contentHorizontalAlignment = .leading
        favorites.heightAnchor.constraint(greaterThanOrEqualToConstant: 48).isActive = true
        favorites.addAction(UIAction { [weak self] _ in self?.navigationController?.pushViewController(FavoritesController(style: .insetGrouped), animated: true) }, for: .touchUpInside)
        stack.addArrangedSubview(favorites)
        let plus = UIButton(type: .system)
        // The app's one entry to the premium screen, directly under Done, styled like the other main buttons.
        plusButton = plus
        updatePlusTitle()
        plus.accessibilityIdentifier = "amk-open-plus"
        plus.heightAnchor.constraint(greaterThanOrEqualToConstant: 48).isActive = true
        plus.addAction(UIAction { [weak self] _ in self?.navigationController?.pushViewController(PlusController(), animated: true) }, for: .touchUpInside)
        let details = UIStackView(); details.axis = .vertical; details.spacing = 20; details.isHidden = true
        // Owner, 1 Dec 2026: iPhone's Full Access warning, answered with exactly what is sent and when.
        let warningTitle = UILabel(); warningTitle.numberOfLines = 0; warningTitle.font = .preferredFont(forTextStyle: .headline)
        warningTitle.text = DeviceText.text(Self.fullAccessWarningTitle); warningTitle.accessibilityIdentifier = "amk-full-access-note"
        let warning = UILabel(); warning.numberOfLines = 0; warning.text = DeviceText.text(Self.fullAccessWarningNote)
        // Owner, 3 Dec 2026: an arrow after the warning; the paragraph starts hidden and a tap shows or hides it.
        let warningState = Disclosure()
        let warningArrow = UIButton(type: .system); warningArrow.accessibilityIdentifier = "amk-warning-arrow"
        warningArrow.titleLabel?.font = .amk(22)
        warningArrow.widthAnchor.constraint(greaterThanOrEqualToConstant: 44).isActive = true
        warningArrow.heightAnchor.constraint(greaterThanOrEqualToConstant: 44).isActive = true
        warningArrow.setContentHuggingPriority(.required, for: .horizontal)
        let showWarning = { [weak warning, weak warningArrow] in
            warning?.isHidden = !warningState.expanded
            warningArrow?.setTitle(warningState.arrow, for: .normal)
            warningArrow?.accessibilityLabel = DeviceText.text(warningState.action)
            warningArrow?.accessibilityValue = DeviceText.text(warningState.state)
        }
        showWarning()
        warningArrow.addAction(UIAction { _ in
            warningState.toggle(); showWarning()
            UIAccessibility.post(notification: .layoutChanged, argument: nil)
        }, for: .touchUpInside)
        let warningRow = UIStackView(arrangedSubviews: [warningTitle, warningArrow]); warningRow.axis = .horizontal; warningRow.alignment = .center; warningRow.spacing = 8
        // Owner, 4 Dec 2026: on the main screen right under the enable steps, like Android, not inside "Privacy and offline use".
        if let at = stack.arrangedSubviews.firstIndex(of: help) { stack.insertArrangedSubview(warning, at: at + 1); stack.insertArrangedSubview(warningRow, at: at + 1) }
        let note = UILabel(); note.numberOfLines = 0
        note.text = DeviceText.text("Apple uses its system keyboard in secure fields. Apps may disable third-party keyboards.")
        details.addArrangedSubview(note)
        let offline = UIButton(type: .system)
        offline.contentHorizontalAlignment = .leading
        offline.setTitle(DeviceText.text("Privacy and offline use"), for: .normal)
        offline.addAction(UIAction { [weak details, weak offline] _ in
            guard let details else { return }; details.isHidden.toggle()
            offline?.accessibilityValue = details.isHidden ? "Collapsed" : "Expanded"
        }, for: .touchUpInside)
        let done = UIButton(type: .system); done.setTitle(DeviceText.text("Done"), for: .normal)
        done.accessibilityIdentifier = "amk-done"; done.tag = 702; done.setTitleColor(.white, for: .normal); done.layer.cornerRadius = 12; done.contentHorizontalAlignment = .center
        done.titleLabel?.font = .amk(18, weight: .bold)
        done.heightAnchor.constraint(greaterThanOrEqualToConstant: 52).isActive = true
        done.addAction(UIAction { [weak self] _ in
            let completion = CompletionController(); completion.modalPresentationStyle = .fullScreen
            guard let self else { return }
            if UserDefaults.standard.bool(forKey: "keyboard-tutorial-completed") {
                self.present(completion, animated: true)
            } else {
                let tutorial = KeyboardTutorialController()
                tutorial.modalPresentationStyle = .fullScreen
                tutorial.finished = { [weak self, weak tutorial] in
                    UserDefaults.standard.set(true, forKey: "keyboard-tutorial-completed")
                    tutorial?.dismiss(animated: false) { self?.present(completion, animated: false) }
                }
                self.present(tutorial, animated: true)
            }
        }, for: .touchUpInside)
        stack.addArrangedSubview(done)
        stack.addArrangedSubview(plus)
        let tutorial = UIButton(type: .system); tutorial.setTitle(DeviceText.text("Replay tutorial"), for: .normal)
        tutorial.addAction(UIAction { [weak self] _ in let controller = KeyboardTutorialController(); controller.modalPresentationStyle = .fullScreen; self?.present(controller, animated: true) }, for: .touchUpInside)
        stack.addArrangedSubview(tutorial)
        stack.addArrangedSubview(offline); stack.addArrangedSubview(details)
        for button in [tutorial, offline] {
            button.contentHorizontalAlignment = .leading
            button.titleLabel?.font = .amk(16)
            button.heightAnchor.constraint(greaterThanOrEqualToConstant: 44).isActive = true
        }
        menuActions += [settings, favorites, plus, done, tutorial, offline]
        textOnlyActions.formUnion([tutorial, offline])
        for button in menuActions {
            button.contentHorizontalAlignment = .center
            button.layer.cornerRadius = 10; button.layer.borderWidth = 1
            button.heightAnchor.constraint(greaterThanOrEqualToConstant: 44).isActive = true
        }
        for (label, action) in [("Privacy information", #selector(showPrivacy)), ("Delete my data", #selector(confirmDeleteData)), ("Dictionary sources and licenses", #selector(showCredits)), ("Improvements", #selector(showImprovements))] {
            let button = UIButton(type: .custom)
            button.setTitle(DeviceText.text(label), for: .normal)
            button.titleLabel?.font = .amk(16)
            button.addTarget(self, action: action, for: .touchUpInside)
            button.heightAnchor.constraint(greaterThanOrEqualToConstant: 44).isActive = true
            button.layer.cornerRadius = 10
            menuActions.append(button); textOnlyActions.insert(button); stack.addArrangedSubview(button)
        }
        let scroll = UIScrollView(); scroll.translatesAutoresizingMaskIntoConstraints = false; view.addSubview(scroll); scroll.addSubview(stack)
        NSLayoutConstraint.activate([
            scroll.leadingAnchor.constraint(equalTo: view.leadingAnchor), scroll.trailingAnchor.constraint(equalTo: view.trailingAnchor),
            scroll.topAnchor.constraint(equalTo: view.safeAreaLayoutGuide.topAnchor), scroll.bottomAnchor.constraint(equalTo: view.bottomAnchor),
            stack.leadingAnchor.constraint(equalTo: scroll.contentLayoutGuide.leadingAnchor, constant: 24), stack.trailingAnchor.constraint(equalTo: scroll.contentLayoutGuide.trailingAnchor, constant: -24),
            stack.topAnchor.constraint(equalTo: scroll.contentLayoutGuide.topAnchor, constant: 24), stack.bottomAnchor.constraint(equalTo: scroll.contentLayoutGuide.bottomAnchor, constant: -24),
            stack.widthAnchor.constraint(equalTo: scroll.frameLayoutGuide.widthAnchor, constant: -48)
        ])
    }
    @objc private func showTestInput() { navigationController?.pushViewController(KeyboardTestController(), animated: false) }
    @objc private func showImprovements() {
        let alert = UIAlertController(title: DeviceText.text("Help us improve AMK"), message: nil, preferredStyle: .alert)
        alert.addAction(UIAlertAction(title: DeviceText.text("Cancel"), style: .cancel))
        alert.addAction(UIAlertAction(title: DeviceText.text("Email your suggestion to") + " AMK", style: .default) { [weak self] _ in
            var url = URLComponents()
            url.scheme = "mailto"; url.path = "dealbaemilio@gmail.com"
            url.queryItems = [URLQueryItem(name: "subject", value: "AMK iOS")]
            guard let address = url.url else { return }
            UIApplication.shared.open(address) { opened in
                guard !opened, let self else { return }
                let contact = UIAlertController(title: DeviceText.text("Improvements"), message: "dealbaemilio@gmail.com", preferredStyle: .alert)
                contact.addAction(UIAlertAction(title: DeviceText.text("Copy"), style: .default) { _ in UIPasteboard.general.string = "dealbaemilio@gmail.com" })
                contact.addAction(UIAlertAction(title: DeviceText.text("Done"), style: .cancel))
                self.present(contact, animated: true)
            }
        })
        present(alert, animated: true)
    }
    /// Owner request (28 Nov 2026): deletes AMK's settings and word lists on this iPhone and the cloud translation session.
    @objc private func confirmDeleteData() {
        let alert = UIAlertController(title: DeviceText.text("Delete my data"),
                                      message: DeviceText.text("Delete all AMK data on this device? Your own and learned words, favorites, settings and the cloud translation sign-in are removed. This can't be undone."),
                                      preferredStyle: .alert)
        alert.addAction(UIAlertAction(title: DeviceText.text("Cancel"), style: .cancel))
        alert.addAction(UIAlertAction(title: DeviceText.text("Delete"), style: .destructive) { [weak self] _ in
            AMKPreferences().deleteAllData()
            for account in ["session-token", "refresh-credential", "plus-transaction"] { CloudSession.write(account, nil) }
            let done = UIAlertController(title: nil, message: DeviceText.text("Your AMK data was deleted."), preferredStyle: .alert)
            done.addAction(UIAlertAction(title: DeviceText.text("Close"), style: .default))
            self?.refreshAppearance(); self?.updatePlusTitle()
            self?.present(done, animated: true)
        })
        present(alert, animated: true)
    }
    static let fullAccessWarningTitle = "Your phone shows a warning but don't worry"
    static let fullAccessWarningNote = "AMK works out suggestions on this iPhone and keeps no typing history. It sends text in only two cases. With online translation turned on, a phrase you ask the Owl to translate, and dictionary notes the iPhone can't translate itself, go to Google Cloud Translation through AMK's server. When you open a word's details, that one word can be looked up on Kaikki.org (Wiktionary). Nothing is sent from password, private, web address or email fields. Both need Full Access, as do dictionary downloads. Saved words and reports stay on this iPhone. Privacy information has the details."
    @objc private func showPrivacy() {
        let controller = UIViewController(); controller.view.backgroundColor = .systemBackground; controller.title = DeviceText.text("Privacy policy")
        let text = UITextView(frame: controller.view.bounds); text.autoresizingMask = [.flexibleWidth, .flexibleHeight]; text.isEditable = false
        let summary = DeviceText.text(Self.fullAccessWarningTitle) + "\n\n" + DeviceText.text(Self.fullAccessWarningNote) + "\n\n"
        if let url = Bundle.main.url(forResource: "privacy-policy", withExtension: "txt") { text.text = summary + ((try? String(contentsOf: url, encoding: .utf8)) ?? "") }
        controller.view.addSubview(text); navigationController?.pushViewController(controller, animated: true)
    }
    @objc private func showCredits() {
        let controller = UIViewController(); controller.view.backgroundColor = .systemBackground; controller.title = DeviceText.text("Dictionary credits")
        let text = UITextView(frame: controller.view.bounds); text.autoresizingMask = [.flexibleWidth, .flexibleHeight]; text.isEditable = false
        var notice = "Online word lookup: Kaikki.org individual headword entries, Wiktionary/Wiktextract, CC BY-SA 4.0. When the English Wiktionary entry has no etymology, the word's own Wiktionary edition on Kaikki.org is asked instead, and the origin names that edition. Search on Wiktionary copies the word's Wiktionary link for Safari. Wiktionary editions used: English (en.wiktionary.org), Czech (cs), Dutch (nl), French (fr), German (de), Italian (it), Polish (pl), Portuguese (pt), Russian (ru), Spanish (es) and Turkish (tr) .wiktionary.org, all CC BY-SA 4.0. In word cards the source is behind the small info mark. Online Owl phrase translation is powered by Google Translate (https://cloud.google.com/translate). Some word and dictionary translations on iOS 26+ use installed Apple Translation models.\n\nWiktionary contributors via Kaikki/Wiktextract: word senses and origins, CC BY-SA 4.0. FrequencyWords / OpenSubtitles: ranking vocabulary, CC BY-SA 4.0. Unicode Emoji 15.1 data and descriptions: Unicode License v3; device fonts supply glyphs. FreeDict notices are historical only; no FreeDict data are used in this library.\n\n"
        if let urls = Bundle.main.urls(forResourcesWithExtension: nil, subdirectory: "licenses") {
            for url in urls.sorted(by: { $0.lastPathComponent < $1.lastPathComponent }) { notice += "\n\(url.lastPathComponent)\n" + ((try? String(contentsOf: url, encoding: .utf8)) ?? "") }
        }
        text.dataDetectorTypes = .link
        text.text = notice; controller.view.addSubview(text); navigationController?.pushViewController(controller, animated: true)
    }
}

/// Setup-only ending; it never terminates the app or disables the keyboard.
final class CompletionController: UIViewController {
    override var preferredStatusBarStyle: UIStatusBarStyle { .lightContent }
    override func loadView() {
        let completion = CompletionView(languages: [AMKCore.defaultLanguage(Locale.preferredLanguages.first ?? "en")])
        completion.finished = { [weak self] in
            guard let self else { return }
            self.dismiss(animated: false)
        }
        view = completion
    }
}
