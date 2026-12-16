import AVFoundation
import OSLog
import UIKit

final class KeyboardViewController: UIInputViewController {
    private let preferences = AMKPreferences()
    // Owner, 10 Dec 2026: the keyboard was killed at 78.8 MB (limit 77 MB) when Duolingo reopened it: each
    // opening built its own dictionary and typo word lists on top of the last one's. The process keeps one
    // of each, used only on one serial worker shared by every opening.
    private static let sharedDictionary = OfflineDictionary()
    private static let sharedWorker = DispatchQueue(label: "amk.offline.dictionary")
    private var dictionary: OfflineDictionary { Self.sharedDictionary }
    /// The language a definition is written in, among candidates, from the installed packs (MeaningText.relabel).
    private var labelDetector: (String, [String]) -> String? { { [dictionary] text, candidates in dictionary.detectLanguage(LanguageDetector.phrase(text), enabled: candidates) } }
    private var worker: DispatchQueue { Self.sharedWorker }
    private let downloads = DispatchQueue(label: "amk.language.downloads")
    private var generation = 0
    /// The word the suggestion bar was drawn for (KeyboardStrip.stale).
    private var stripWord: String?
    private var pendingLookup: BlockOperation?
    private var queuedRefresh: DispatchWorkItem?
    private var lookupContext: LookupContext?
    private weak var meaningsButton: UIButton?
    private weak var phraseButton: UIButton?
    private typealias LookupContext = PhraseEditing.Context
    private var accepted = ""
    /// P6 item 13: Cyrillic letters are showing (Russian with a Latin-script language; Russian alone is always Cyrillic).
    private var alphabet = 0
    private var alphabets: [String] { KeyboardAppearance.alphabets(preferences.languages) }
    private var currentAlphabet: String { let a = alphabets; return a[((alphabet % a.count) + a.count) % a.count] }
    private var nextAlphabet: String { let a = alphabets; return a[(((alphabet + 1) % a.count) + a.count) % a.count] }
    /// P6 item 24: the pinyin or zhuyin being composed, shown in the field as marked text.
    private var chineseBuffer = ""
    private var chineseCandidates: [ChineseInput.Candidate] = [], chineseCandidatesFor = ""
    /// The word undo puts a Chinese pick back as composing pinyin or zhuyin.
    private var chineseUndo = false
    /// Hindi and Sanskrit (owner, 1 Dec 2026): the InScript letters, whose Shift layer is another set of letters.
    private var devanagariAlphabet: Bool { currentAlphabet == "devanagari" }
    /// Thai (owner, 12 Dec 2026): Kedmanee, whose Shift layer is another set of letters, as on Devanagari.
    private func thaiKey(_ value: String) -> Bool { currentAlphabet == "thai" && ThaiText.key(value) }
    /// Korean (owner, 15 Dec 2026): jamo keys compose syllables (HangulInput); Shift gives the tense consonants.
    private func hangulKey(_ value: String) -> Bool { currentAlphabet == "hangul" && HangulInput.key(value) }
    /// The text that should end the field while a Korean syllable is being typed: backspace then removes its last jamo
    /// (값 → 갑 → 가 → ㄱ). Any other key, or a cursor that moved, ends it.
    private var hangulTail: String?
    /// Bengali (owner, 15 Dec 2026): InScript letters whose Shift layer is another set of letters, as on Devanagari.
    private func bengaliKey(_ value: String) -> Bool { currentAlphabet == "bengali" && Bengali.key(value) }
    /// What a letter key shows and types: Shift capitalizes, or on the Devanagari letters picks the Shift layer.
    private func shownKey(_ value: String) -> String {
        guard shift else { return value }
        return devanagariAlphabet && Devanagari.key(value) ? Devanagari.shifted(value) : thaiKey(value) ? ThaiText.shifted(value) : hangulKey(value) ? HangulInput.shifted(value) : bengaliKey(value) ? Bengali.shifted(value) : value.uppercased(with: typingLocale)
    }
    /// Pinyin, zhuyin, and Japanese kana or romaji (owner, rc43) compose in chineseBuffer and convert from the strip.
    private var japaneseAlphabet: Bool { KeyboardAppearance.japanese(currentAlphabet) }
    private var chineseAlphabet: Bool { KeyboardAppearance.composing(currentAlphabet) && editor == nil && !emojiSearching && textDocumentProxy.isSecureTextEntry != true }
    private func resetChinese() { chineseBuffer = ""; chineseCandidates = []; chineseCandidatesFor = "" }
    /// P6 item 6: counts unknown typed words; loaded from preferences when the keyboard appears.
    private var learner: WordLearner?
    private var preferredWord = "", preferredLanguage: String?
    private var detectedSource: String?
    private var shift = false, caps = false, symbols = false
    private var numberPad = false
    private var manualShift: Bool?
    // Feature maps for this controller: docs/agent-workflow/feature-maps/ (word-details.md for the details panel, owl-translation.md, numbers-layer.md).
    private var emojiMode = false, emojiCategory = 0, showingDetails = false
    private weak var detailStar: UIButton?
    private var detailsTap: KeyboardDetailsTap?
    private var emojiSearching = false, emojiQuery = ""
    private weak var emojiPicker: EmojiPicker?
    private weak var emojiSearchButton: UIButton?
    private var phraseMode = false
    private var phraseSpan: PhraseEditing.Span?
    private var phraseDetection: (text: String, language: String?)?
    private var scanningPhrase = false
    private var phraseRequest: UUID? {
        didSet {
            if phraseRequest == nil {
                phraseTask?.cancel()
                phraseTask = nil
                if oldValue != nil { clearOwlStage() }
            }
        }
    }
    private var phraseTask: Task<Void, Never>?
    private weak var phraseBadge: UIView?
    private weak var phraseMark: UIView?
    private weak var restorePhraseButton: UIButton?
    /// Read aloud (owner, 28 Nov 2026): the speaker beside the owl reads the last translation in its language.
    private weak var speakPhraseButton: UIButton?
    private var phraseSpokenLanguage: String?
    private lazy var speech = AVSpeechSynthesizer()
    private struct PhraseUndo {
        let original: String
        let translation: String
        let context: LookupContext
        let document: UUID?
        let wholeField: Bool
    }
    private var phraseUndo: PhraseUndo?
    /// Owner, rc44: the arrow goes back many steps, newest first (UndoHistory, at most 20).
    private enum UndoStep { case phrase(PhraseUndo), word(EditingState, composing: Bool) }
    private var undoHistory = UndoHistory<UndoStep>()
    private var phraseResult: (context: LookupContext, language: String, online: Bool)?
    // Only the active Owl phrase. Returning to a previously shown language needs no new request.
    private var phraseVariants: [String: (text: String, online: Bool)] = [:]
    private var phraseSourceOverride: (context: LookupContext, language: String)?
    private static var inspectedOwlMarker = false
    private let phraseLog = Logger(subsystem: "amk.keyboard", category: "owl")
    private let emojiLog = Logger(subsystem: "amk.keyboard", category: "emoji")
    private var phraseMarker: URL? {
        guard let directory = try? FileManager.default.url(for: .applicationSupportDirectory, in: .userDomainMask,
                                                            appropriateFor: nil, create: true) else { return nil }
        return directory.appendingPathComponent("amk-owl-operation")
    }
    private var inspectedWord = "", inspectedCode = ""
    private var inspectedMeanings: [OfflineDictionary.Meaning] = []
    private var meaningsOnly = false, showingSynonyms = false
    private var onlineTask: Task<Void, Never>?
    private var onlineNotes: [String: OnlineWordNotes.Notes] = [:]
    private var machineWords: [String: String] = [:]
    private var machinePending = Set<String>()
    private var wordOrigins: [String: [OfflineDictionary.Origin]] = [:]
    private var wordNames: [String: [OfflineDictionary.Origin]] = [:]
    private func originKey(_ code: String, _ word: String) -> String { code + ":" + AMKCore.fold(word) }
    private var wordReadings: [String: String] = [:]
    private func wordLabel(_ code: String, _ word: String) -> String {
        guard let reading = wordReadings[originKey(code, word)], reading.lowercased() != word.lowercased() else { return word }
        return word + " / " + reading
    }
    private var queuedPacks = Set<String>()
    private var packStates: [String: String] = [:]
    private var packLabels: [String: UILabel] = [:]
    private var bootstrapped = false
    private var keyboardVisible = false
    override func viewDidAppear(_ animated: Bool) {
        super.viewDidAppear(animated)
        keyboardVisible = true
        preferences.reload()
        learner = preferences.learnWords ? WordLearner.parse(preferences.wordCounts) : nil
        if editor == nil && !showingDetails { buildKeyboard() }
        if hasFullAccess && !bootstrapped {
            bootstrapped = true
            // Large offline copies run separately from interactive dictionary queries.
            downloads.async { try? LanguagePacks.cacheForOffline() }
            for code in preferences.languages where LanguagePacks.shouldAutoDownload(code) { downloadPack(code) }
        }
    }
    private func downloadPack(_ code: String) {
        guard hasFullAccess else { return }
        guard !queuedPacks.contains(code) else { return }
        queuedPacks.insert(code); packStates[code] = "Queued"
        downloads.async { [weak self] in
            do {
                try LanguagePacks.download(code, wanted: { [weak self] in self?.preferences.languages.contains(code) == true }) { [weak self] state in
                    DispatchQueue.main.async { [weak self] in self?.packStates[code] = state; self?.packLabels[code]?.text = AMKCore.languageName(code) + " · " + state }
                }
            } catch { DispatchQueue.main.async { [weak self] in self?.packStates[code] = "Download failed · tap Retry: " + error.localizedDescription } }
            DispatchQueue.main.async { [weak self] in
                guard let self else { return }; self.queuedPacks.remove(code)
                if !self.showingDetails { self.refresh() }
            }
        }
    }
    private var accentPopover: UIStackView?
    private var accentButtons: [UIButton] = []
    private var accentSelection: Int?
    private var keyPreview: UILabel?
    private var letterKeys: [(UIButton, String)] = []
    private var keyRowViews: [UIView] = []
    private var shiftKey: UIButton?, undoButton: UIButton?
    private var editMemory = EditingState()
    private var automaticSpaceBefore = "", automaticSpaceAfter = ""
    private var retainedSense: String?, senseBefore = "", senseAfter = ""
    private var undoExpiry: DispatchWorkItem?
    private var conversation: ConversationLexicon { ConversationLexicon.load() }
    private var strip = UIStackView(), stack = UIStackView()
    private var height: NSLayoutConstraint?
    private var deleteDelay: DispatchWorkItem?, deleteTimer: Timer?
    private var deleting = false
    private var deleteTicks = 0
    private var document: UUID?
    private var meaningWord = "", meaningIndex = 0
    private var paletteNameCommit: ((String?) -> Void)?
    private var paletteNameCancel: (() -> Void)?
    private var editor: [String]?, editorIndex = 0, editorButtons: [UIButton] = []

    private var compact: Bool { traitCollection.verticalSizeClass == .compact }
    /// Owner, rc49: the Google badge shows only while a Google result is on screen (updateAttribution).
    private var stripUsesGoogle = false
    /// Whether the text around the cursor is a phrase the Owl can translate (refresh sets it).
    private var owlHasPhrase = false
    private var typingHeight: CGFloat { compact ? 198 : 290 } // rc49: nothing added for the badge
    private var colors: [UIColor] = []
    private var background: UIColor { colors[0] }
    private var symbolColor: UIColor { colors[1] }
    private var keyColor: UIColor { colors[2] }
    /// Hieroglyph icon colour: the key colour, or the letters when keys blend into the background.
    private var iconColor: UIColor { KeyboardAppearance.iconColor(key: keyColor, background: background, letters: stripColor) }
    private var stripColor: UIColor { KeyboardAppearance.readableForeground(symbolColor, on: background) }
    private var documentContext: LookupContext {
        LookupContext(before: textDocumentProxy.documentContextBeforeInput ?? "",
                      after: textDocumentProxy.documentContextAfterInput ?? "",
                      selection: textDocumentProxy.selectedText ?? "")
    }

    override func loadView() {
        let keyboard = KeyboardTouchSurface(frame: CGRect(x: 0, y: 0, width: 0, height: 330), inputViewStyle: .default)
        keyboard.allowsSelfSizing = true
        keyboard.layer.cornerRadius = 16
        keyboard.layer.cornerCurve = .continuous
        keyboard.layer.maskedCorners = [.layerMinXMinYCorner, .layerMaxXMinYCorner]
        keyboard.clipsToBounds = true
        view = keyboard
        keyboard.accessibilityIdentifier = "amk-keyboard"
    }
    override func viewDidLoad() {
        super.viewDidLoad()
        if !Self.inspectedOwlMarker {
            Self.inspectedOwlMarker = true
            if let marker = phraseMarker, let stage = try? String(contentsOf: marker, encoding: .utf8) {
                phraseLog.warning("Previous keyboard process left an Owl operation incomplete at \(stage, privacy: .public)")
                try? FileManager.default.removeItem(at: marker)
            }
        }
        // The host may not have supplied a document identifier at view load.
        document = KeyboardDocumentIdentity.read(from: textDocumentProxy)
        height = view.heightAnchor.constraint(equalToConstant: 330)
        height?.priority = .defaultHigh; height?.isActive = true
        let edge = UIScreenEdgePanGestureRecognizer(target: self, action: #selector(returnFromEdge(_:))); edge.edges = .left
        view.addGestureRecognizer(edge)
        NotificationCenter.default.addObserver(self, selector: #selector(refreshDailyTheme(_:)), name: .NSCalendarDayChanged, object: nil)
        buildKeyboard()
    }
    @objc private func refreshDailyTheme(_ notification: Notification) {
        DispatchQueue.main.async { [weak self] in
            guard let self, self.viewIfLoaded?.window != nil, self.preferences.dailyTheme else { return }
            if let appearance = self.children.compactMap({ $0 as? KeyboardColorController }).first {
                appearance.refreshSavedColors()
            } else if self.editor == nil && !self.showingDetails {
                self.buildKeyboard()
            }
        }
    }
    @objc private func returnFromEdge(_ gesture: UIScreenEdgePanGestureRecognizer) {
        if gesture.state == .ended && showingDetails && gesture.translation(in: view).x > 55 {
            editor = nil; paletteNameCommit = nil; paletteNameCancel = nil; buildKeyboard()
        }
    }
    override func viewWillDisappear(_ animated: Bool) {
        keyboardVisible = false; resetChinese()
        finishLearning()
        queuedRefresh?.cancel(); queuedRefresh = nil; lookupContext = nil
        undoExpiry?.cancel(); undoExpiry = nil
        phraseMode = false; clearPhraseState(); onlineTask?.cancel()
        hideAccents(); hideKeyPreview(); stopDelete(); pendingLookup?.cancel(); generation += 1
        // 15 Dec 2026: a hidden keyboard keeps its process; drop the typo word lists, caches and SQLite pages so the
        // next opening, often in another app, starts well under the 77 MB limit. They reload on demand.
        let store = dictionary
        worker.async { store.releaseMemory() }
        super.viewWillDisappear(animated)
    }
    override func didReceiveMemoryWarning() {
        super.didReceiveMemoryWarning()
        let mode = emojiMode ? "emoji" : phraseMode ? "owl" : "typing"
        phraseLog.warning("Keyboard memory warning in \(mode, privacy: .public)")
        pendingLookup?.cancel()
        generation += 1
        clearPhraseState()
        onlineNotes.removeAll()
        wordOrigins.removeAll(); wordNames.removeAll()
        machineWords.removeAll()
        machinePending.removeAll()
        let store = dictionary
        worker.async { store.releaseMemory() }
    }
    override func textDidChange(_ textInput: UITextInput?) {
        guard keyboardVisible, !scanningPhrase else { return }
        if let current = KeyboardDocumentIdentity.read(from: textDocumentProxy), document != current {
            stopDelete(); accepted = ""; preferredWord = ""; preferredLanguage = nil
            manualShift = nil; caps = false; clearEditing();
            document = current; lookupContext = nil; phraseMode = false; clearPhraseState(); resetChinese(); telexKeys = ""
            finishLearning()
            if numberPad { numberPad = false; rebuildTypingRows() }
        }
        if editor == nil && !deleting { scheduleRefresh() }
    }
    override func selectionDidChange(_ textInput: UITextInput?) {
        guard keyboardVisible, !scanningPhrase, phraseMode || phraseUndo != nil else { return }
        scheduleRefresh()
    }
    override func traitCollectionDidChange(_ previousTraitCollection: UITraitCollection?) {
        super.traitCollectionDidChange(previousTraitCollection)
        if isViewLoaded, editor == nil, !showingDetails,
           let previousTraitCollection, previousTraitCollection.verticalSizeClass != traitCollection.verticalSizeClass {
            buildKeyboard()
        }
    }
    private func resetLayout() {
        queuedRefresh?.cancel(); queuedRefresh = nil; lookupContext = nil
        keyRowViews.removeAll()
        let palette = preferences.activePalette()
        colors = palette.colors.map(KeyboardAppearance.color)
        view.accessibilityValue = palette.id + "/" + palette.colors.joined(separator: "/")
        phraseRequest = nil
        machinePending.removeAll()
        if let detailsTap, let owner = detailsTap.view { owner.removeGestureRecognizer(detailsTap) }
        if let detailsTap { view.removeGestureRecognizer(detailsTap) }; detailsTap = nil; detailStar = nil; view.accessibilityCustomActions = nil
        hideAccents(); hideKeyPreview();stopDelete(); (view as? KeyboardTouchSurface)?.keys = []; pendingLookup?.cancel(); generation += 1; letterKeys = []; shiftKey = nil; undoButton = nil
        for child in children { child.willMove(toParent: nil); child.view.removeFromSuperview(); child.removeFromParent() }
        stack.removeFromSuperview(); view.backgroundColor = background
        stack = UIStackView(); stack.axis = .vertical; stack.spacing = 4; stack.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(stack)
        NSLayoutConstraint.activate([
            stack.leadingAnchor.constraint(equalTo: view.safeAreaLayoutGuide.leadingAnchor, constant: 7),
            stack.trailingAnchor.constraint(equalTo: view.safeAreaLayoutGuide.trailingAnchor, constant: -7),
            stack.topAnchor.constraint(equalTo: view.topAnchor, constant: 4),
            stack.bottomAnchor.constraint(equalTo: view.bottomAnchor, constant: -4)
        ])
    }
    private func buildKeyboard() {
        onlineTask?.cancel(); showingDetails = false; inspectedWord = ""; resetLayout(); height?.constant = emojiMode ? (compact ? 206 : 282) : typingHeight
        strip = UIStackView(); strip.axis = .horizontal; strip.distribution = .fillEqually
        strip.heightAnchor.constraint(equalToConstant: compact ? 34 : 40).isActive = true
        let toolbar = UIStackView(); toolbar.spacing = 6; toolbar.alignment = .center
        let meanings = glyph("lion") { [weak self] in
            guard let self else { return }; let word = self.meaningWord
            if !word.isEmpty { self.showOrigin(self.inspectedMeanings.first?.source ?? self.detectedSource ?? self.preferences.languages.first ?? "en", word, onlyMeanings: true, meanings: self.inspectedMeanings) }
        }
        meanings.accessibilityIdentifier = "amk-meanings"; meanings.isHidden = true
        meaningsButton = meanings
        let owl = glyph("owl") { [weak self] in
            guard let self else { return }
            // Owner, rc46: with no phrase, a tap "does nothing at all" (OwlButton.tap).
            if OwlButton.tap(phraseMode: self.phraseMode, hasPhrase: self.owlHasPhrase) == .nothing { return }
            self.phraseMode.toggle()
            self.phraseSpan = nil
            self.phraseDetection = nil
            self.phraseResult = nil
            self.phraseVariants.removeAll()
            self.phraseSourceOverride = nil
            if !self.phraseMode { self.phraseRequest = nil }
            self.refresh()
        }
        owl.accessibilityIdentifier = "amk-phrase-toggle"; owl.isHidden = !OwlButton.shown(typingSurface: true)
        // Owner, 4 Dec 2026: the owl as close to the edge as the eye, which is right-aligned in its button; mirror it.
        owl.contentHorizontalAlignment = .left
        phraseButton = owl
        // Owner, 1 Dec 2026: the speaker sits next to the Owl only, and reads all the text in the field in its
        // detected language ("The speaker icon should say all the text writen in the text box"), or the translation.
        let speak = speakerButton { [weak self] in
            guard let self else { return }
            if let undo = self.phraseUndo { self.speak(undo.translation, language: self.phraseSpokenLanguage); return }
            let text = SpeechText.clean(self.fieldText), enabled = self.preferences.languages
            guard !text.isEmpty else { return }
            let language = self.identifiedLanguage(text).flatMap { enabled.contains($0) ? $0 : nil } ?? self.detectedSource ?? enabled.first
            self.speak(text, language: language)
        }
        speak.accessibilityIdentifier = "amk-speak-phrase"
        speak.isHidden = true
        speakPhraseButton = speak
        // Owner, 4 Dec 2026: no lion beside the owl, as on Android; meanings open from the word itself.
        for control in [owl] {
            let slot = UIView(); slot.addSubview(control); control.translatesAutoresizingMaskIntoConstraints = false
            slot.widthAnchor.constraint(equalToConstant: 40).isActive = true
            NSLayoutConstraint.activate([control.leadingAnchor.constraint(equalTo: slot.leadingAnchor), control.trailingAnchor.constraint(equalTo: slot.trailingAnchor), control.topAnchor.constraint(equalTo: slot.topAnchor), control.bottomAnchor.constraint(equalTo: slot.bottomAnchor)])
            toolbar.addArrangedSubview(slot)
            if control === owl { toolbar.addArrangedSubview(speak) }
        }
        let attributionSlot = UIView()
        var red: CGFloat = 0, green: CGFloat = 0, blue: CGFloat = 0, alpha: CGFloat = 0
        background.getRed(&red, green: &green, blue: &blue, alpha: &alpha)
        let darkSurface = 0.2126 * red + 0.7152 * green + 0.0722 * blue < 0.5
        let badge = UIImageView(image: UIImage(named: darkSurface ? "google_translate_white" : "google_translate_color")?.withRenderingMode(.alwaysTemplate))
        badge.tintColor = stripColor // Owner, rc49: "with the color of the letters on our keyboard"
        badge.translatesAutoresizingMaskIntoConstraints = false
        badge.contentMode = .scaleAspectFit
        // The official badge is transparent; let the selected keyboard surface show through.
        badge.backgroundColor = .clear
        // Owner, 1 Dec 2026: "all the way to the top left … AMK - Powered by … in the same color as our hieroglyphs.
        // Without making the keyboard area larger". An overlay on the strip's top-left corner, outside the stacks, so
        // it never changes the keyboard's height. "AMK" takes the hieroglyph colour; Google's badge stays its own,
        // unaltered and beside the results (cloud.google.com/translate/attribution: Google marks can't be recoloured).
        phraseMark?.removeFromSuperview()
        // Owner, 4 Dec 2026 (rc49): small, at the top centre of the symbol bar, only while a Google result is shown,
        // an overlay that never makes the keyboard taller (AttributionLayout.java).
        let mark = badge; mark.isUserInteractionEnabled = false; mark.isHidden = true
        mark.isAccessibilityElement = true
        mark.accessibilityLabel = "Powered by Google Translate"
        mark.accessibilityIdentifier = "amk-phrase-attribution"
        NSLayoutConstraint.activate([
            badge.widthAnchor.constraint(equalToConstant: 96),
            badge.heightAnchor.constraint(equalToConstant: compact ? 7 : 9)
        ])
        phraseBadge = mark; phraseMark = mark
        toolbar.addArrangedSubview(attributionSlot)
        let restore = button("Restore original phrase", key: false) { [weak self] in self?.restoreOriginalPhrase() }
        restore.setTitle(nil, for: .normal)
        restore.setImage(UIImage(systemName: "arrow.uturn.backward", withConfiguration: UIImage.SymbolConfiguration(pointSize: 15, weight: .semibold)), for: .normal)
        restore.tintColor = symbolColor
        restore.accessibilityLabel = DeviceText.text("Restore original phrase")
        restore.accessibilityIdentifier = "amk-restore-phrase"
        restore.widthAnchor.constraint(equalToConstant: 36).isActive = true
        restore.isHidden = true
        restorePhraseButton = restore
        toolbar.addArrangedSubview(restore)
        // Owner, 28 Nov 2026: the same arrow after a word picked from the strip restores the typed word (editMemory).
        // Owner, 1 Dec 2026: beside the eye. After a pick it restores the typed word; while a word is being typed it erases it.
        let restoreWord = button("Restore original word", key: false) { [weak self] in
            guard let self else { return }
            // Owner, rc44: like Ctrl+Z, each tap undoes the newest step; the one before it becomes the next.
            self.undoLatest()
        }
        restoreWord.setTitle(nil, for: .normal)
        restoreWord.setImage(UIImage(systemName: "arrow.uturn.backward", withConfiguration: UIImage.SymbolConfiguration(pointSize: 15, weight: .semibold)), for: .normal)
        restoreWord.tintColor = symbolColor
        restoreWord.accessibilityLabel = DeviceText.text("Restore original word"); restoreWord.accessibilityIdentifier = "amk-restore-word"
        restoreWord.widthAnchor.constraint(equalToConstant: 36).isActive = true
        restoreWord.isHidden = undoHistory.isEmpty
        undoButton = restoreWord
        toolbar.addArrangedSubview(restoreWord)
        let setup = button("Setup", key: false) { [weak self] in self?.showSettings(section: 1) }
        setup.setTitle(nil, for: .normal)
        setup.setImage(KeyboardAppearance.eye(), for: .normal)
        setup.tintColor = iconColor
        setup.contentHorizontalAlignment = .right
        setup.imageEdgeInsets = UIEdgeInsets(top: 0, left: 0, bottom: 0, right: 2)
        setup.accessibilityLabel = DeviceText.text("Setup")
        setup.accessibilityIdentifier = "amk-setup"
        setup.widthAnchor.constraint(equalToConstant: 44).isActive = true; toolbar.addArrangedSubview(setup)
        toolbar.heightAnchor.constraint(equalToConstant: compact ? 24 : 28).isActive = true
        if !emojiMode {
            // Rows as AttributionLayout.ROWS: the symbol bar on top, then the suggestions, then the keys (addKeyRows).
            stack.addArrangedSubview(toolbar)
            toolbar.addSubview(mark)
            NSLayoutConstraint.activate([
                mark.centerXAnchor.constraint(equalTo: toolbar.centerXAnchor),
                mark.topAnchor.constraint(equalTo: toolbar.topAnchor)
            ])
            stack.addArrangedSubview(strip)
        }
        addKeyRows(); refresh()
    }
    private func button(_ title: String, key: Bool = true, event: UIControl.Event = .touchUpInside, action: @escaping () -> Void) -> UIButton {
        let b: UIButton = key && title != "◎" ? KeyboardKey(type: .custom) : UIButton(type: .custom); b.setTitle(title == "space" ? "" : DeviceText.text(title), for: .normal); b.titleLabel?.numberOfLines = 2; b.titleLabel?.textAlignment = .center
        if title == "space" { b.accessibilityLabel = "Space" }
        b.titleLabel?.adjustsFontSizeToFitWidth = true; b.titleLabel?.minimumScaleFactor = 0.55; b.titleLabel?.font = .systemFont(ofSize: key ? (compact ? 17 : 20) : 13); b.setTitleColor(key ? symbolColor : stripColor, for: .normal)
        b.backgroundColor = key ? keyColor : background; b.layer.cornerRadius = 8
        if key && title == "☺" {
            b.setTitle(nil, for: .normal); b.setImage(KeyboardAppearance.emojiFace, for: .normal); b.tintColor = symbolColor
            b.accessibilityLabel = DeviceText.text("Emoji")
        } else if key && title == "↵" {
            b.setTitle(nil, for: .normal); b.setImage(KeyboardAppearance.returnArrow, for: .normal); b.tintColor = symbolColor
            b.accessibilityLabel = DeviceText.text("Enter")
        } else if key, let symbol = ["⇧":"shift.fill", "⌫":"delete.left"][title] {
            b.setTitle("", for: .normal); b.setImage(UIImage(systemName: symbol, withConfiguration: UIImage.SymbolConfiguration(pointSize: title == "⌫" ? 22 : 18, weight: .medium)), for: .normal); b.tintColor = symbolColor
        }
        b.addAction(UIAction { _ in action() }, for: event); return b
    }
    private var typingLocale: Locale { Locale(identifier: preferences.languages == ["tr"] ? "tr" : "en_US_POSIX") }
    private func addKeyRows() {
        if emojiMode && editor == nil {
            addEmojiRows()
            if !emojiSearching { return }
        }
        let numeric = editor == nil && !emojiSearching && [.numberPad, .decimalPad, .asciiCapableNumberPad].contains(textDocumentProxy.keyboardType ?? .default)
        let keypad = numeric || (numberPad && editor == nil && !emojiSearching)
        var rows: [[String]]
        if keypad {
            let controls = (numeric ? [] : ["123"]) + (needsInputModeSwitchKey ? ["◎"] : [])
            rows = [["1","2","3","⌫"],["4","5","6","-"],["7","8","9","."], controls + ["0",",","↵"]]
        } else if symbols {
            rows = KeyboardAppearance.symbolRows
            if editor != nil || emojiSearching { rows[rows.count - 1].removeAll { $0 == "number-pad" } }
        } else {
            let languages = preferences.languages, script = KeyboardAppearance.scriptKey(languages)
            rows = KeyboardAppearance.letterRows(preferences.letterLayout, alphabet: currentAlphabet, scriptKey: script && editor == nil)
            if currentAlphabet == "latin" && KeyboardAppearance.apostropheKey(preferences.languages) { rows = KeyboardAppearance.withApostrophe(rows) }
        }
        if emojiSearching { rows[rows.count - 1] = [symbols ? "ABC" : "123", "space"] }
        if !keypad && needsInputModeSwitchKey { rows[rows.count - 1].insert("◎", at: 1) }
        let letterLayout = !keypad && !symbols
        let enabled = preferences.languages
        let locale = typingLocale
        for (rowIndex, values) in rows.enumerated() {
            let row = UIStackView(); row.spacing = compact ? 4 : 6; row.distribution = .fill
            row.heightAnchor.constraint(equalToConstant: compact ? 28 : 44).isActive = true
            for value in values {
                let shown = value == KeyboardAppearance.scriptKeyValue ? KeyboardAppearance.alphabetLabel(nextAlphabet)
                    : !symbols && value.count == 1 ? shownKey(value) : value
                let b = button(shown, event: ["space", "↵", ","].contains(value) ? .touchDown : .touchUpInside) { [weak self] in if value != "⌫" && value != "◎" { self?.key(value) } }
                if ["123", "ABC", ","].contains(value) { b.titleLabel?.font = .systemFont(ofSize: 14) }
                b.accessibilityIdentifier = "amk-key-" + value
                if value == KeyboardAppearance.scriptKeyValue { b.accessibilityLabel = DeviceText.text(KeyboardAppearance.alphabetName(nextAlphabet)) }
                if value == "number-pad" {
                    b.setTitle(nil, for: .normal)
                    b.accessibilityLabel = "Number keypad"
                    b.backgroundColor = background
                    let grid = UIStackView()
                    grid.axis = .vertical
                    grid.distribution = .fillEqually
                    grid.spacing = 2
                    grid.isUserInteractionEnabled = false
                    grid.translatesAutoresizingMaskIntoConstraints = false
                    for _ in 0..<2 {
                        let tiles = UIStackView()
                        tiles.distribution = .fillEqually
                        tiles.spacing = 2
                        for _ in 0..<2 {
                            let tile = UIView()
                            tile.backgroundColor = keyColor
                            tile.layer.cornerRadius = 3
                            tiles.addArrangedSubview(tile)
                        }
                        grid.addArrangedSubview(tiles)
                    }
                    b.addSubview(grid)
                    NSLayoutConstraint.activate([
                        grid.leadingAnchor.constraint(equalTo: b.leadingAnchor),
                        grid.trailingAnchor.constraint(equalTo: b.trailingAnchor),
                        grid.topAnchor.constraint(equalTo: b.topAnchor),
                        grid.bottomAnchor.constraint(equalTo: b.bottomAnchor)
                    ])
                }
                if value == "⇧" { shiftKey = b; b.accessibilityLabel = "Shift" }
                if value == "⌫" {
                    b.accessibilityLabel = "Backspace"
                    b.addAction(UIAction { [weak self] _ in self?.startDelete() }, for: .touchDown)
                    b.addAction(UIAction { [weak self] _ in
                        guard let self else { return }; if !self.deleting { self.erase() }; self.stopDelete(); self.scheduleRefresh()
                    }, for: .touchUpInside)
                    b.addAction(UIAction { [weak self] _ in self?.stopDelete() }, for: [.touchCancel, .touchUpOutside, .touchDragExit])
                } else if value == "◎" {
                    b.accessibilityLabel = "Next keyboard"
                    b.addTarget(self, action: #selector(handleInputModeList(from:with:)), for: .allTouchEvents)
                } else if value == "⇧" || !AMKCore.accents(value, enabled: enabled).isEmpty
                            || japaneseAlphabet && !symbols && !JapaneseInput.variants(value).isEmpty
                            || devanagariAlphabet && Devanagari.key(value) && !(Devanagari.variants(value, sanskrit: enabled.contains("sa")) + Devanagari.variants(Devanagari.shifted(value), sanskrit: enabled.contains("sa"))).isEmpty
                            || thaiKey(value) && !(ThaiText.variants(value) + ThaiText.variants(ThaiText.shifted(value))).isEmpty
                            || bengaliKey(value) && !(Bengali.variants(value) + Bengali.variants(Bengali.shifted(value))).isEmpty {
                    let hold = UILongPressGestureRecognizer(target: self, action: #selector(holdKey(_:))); hold.minimumPressDuration = 0.3; hold.delaysTouchesBegan = false; b.addGestureRecognizer(hold)
                }
                if currentAlphabet == "kana" && !symbols && JapaneseInput.flickKey(value) {
                    // Owner, rc43: the 12-key pad's flick; a tap types the key's kana through the button's action.
                    let pan = UIPanGestureRecognizer(target: self, action: #selector(flickKana(_:))); pan.cancelsTouchesInView = true; b.addGestureRecognizer(pan)
                    b.accessibilityHint = "Flick for more kana"
                }
                if value.count == 1 && (value.first.map(AMKCore.isLetter) == true || thaiKey(value)) {
                    letterKeys.append((b, value))
                    b.addAction(UIAction { [weak self, weak b] _ in if let b { self?.showKeyPreview(b, value: b.currentTitle ?? value) } }, for: .touchDown)
                    b.addAction(UIAction { [weak self] _ in self?.hideKeyPreview() }, for: [.touchUpInside,.touchCancel,.touchUpOutside,.touchDragExit])
                }
                b.setContentCompressionResistancePriority(.defaultLow, for: .horizontal); row.addArrangedSubview(b)
                // A tap in a key-row gutter must never switch input modes.
                if value != "◎" { (view as? KeyboardTouchSurface)?.keys.append(b) }
            }
            let container = KeyboardAppearance.keyRow(row, values: values, rowIndex: rowIndex, letterLayout: letterLayout, keypad: keypad, pitch: letterLayout ? KeyboardAppearance.pitch(rows) : 10)
            stack.addArrangedSubview(container); keyRowViews.append(container)
            if !compact && !emojiSearching && editor == nil && !showingDetails && rowIndex < 3 {
                stack.setCustomSpacing(10, after: container)
            }
        }
        updateKeyCase()
    }
    private func updateKeyCase() {
        let locale = typingLocale
        for (button, value) in letterKeys { button.setTitle(devanagariAlphabet && Devanagari.key(value) || thaiKey(value) || hangulKey(value) || bengaliKey(value) ? shownKey(value) : shift ? value.uppercased(with: locale) : value, for: .normal) }
        shiftKey?.accessibilityValue = caps ? "Caps Lock" : shift ? "On" : "Off"
        shiftKey?.setImage(UIImage(systemName: caps ? "capslock.fill" : shift ? "shift.fill" : "shift",
                                  withConfiguration: UIImage.SymbolConfiguration(pointSize: 18, weight: .medium)), for: .normal)
        shiftKey?.tintColor = symbolColor
    }
    private func hideKeyPreview() { keyPreview?.removeFromSuperview(); keyPreview = nil }
    private func showKeyPreview(_ key: UIButton, value: String) {
        hideKeyPreview(); let frame = key.convert(key.bounds, to: view), width = max(48, frame.width + 12)
        let label = UILabel(frame: CGRect(x: max(0, min(frame.midX - width / 2, view.bounds.width - width)), y: max(0, frame.minY - 58), width: width, height: 64))
        label.text = value; label.textAlignment = .center; label.font = .systemFont(ofSize: 32); label.textColor = symbolColor; label.backgroundColor = keyColor; label.layer.cornerRadius = 10; label.layer.masksToBounds = true; label.isUserInteractionEnabled = false
        view.addSubview(label); keyPreview = label
    }
    private func setPhraseControlsHidden(_ hidden: Bool) {
        restorePhraseButton?.isHidden = true // the arrow beside the eye undoes translations too (UndoHistory)
        updateWordArrow(restore: editMemory.remaining > 0)
        updateSpeaker(); updateAttribution()
    }
    /// Owner, 4 Dec 2026 (rc49): "powered by Google" only "when we use their services, not all the time":
    /// a machine-translated word on the strip, or a phrase the Owl translated online that can still be restored.
    private func updateAttribution() {
        let phraseOnline = phraseUndo != nil && phraseResult?.online == true
        phraseBadge?.isHidden = showingDetails || emojiMode || !(stripUsesGoogle || phraseOnline)
    }
    private func updateSpeaker() {
        let translation = phraseUndo != nil
        speakPhraseButton?.isHidden = !SpeechText.showSpeaker(translation: translation, field: fieldText)
        speakPhraseButton?.accessibilityLabel = DeviceText.text(translation ? "Read the translation aloud" : "Read the text aloud")
    }
    /// All the text in the field, as far as the keyboard can read it (owner, 1 Dec 2026).
    private var fieldText: String {
        SpeechText.field(textDocumentProxy.documentContextBeforeInput, textDocumentProxy.selectedText, textDocumentProxy.documentContextAfterInput)
    }
    private func speakerButton(action: @escaping () -> Void) -> UIButton {
        let control = button("", key: false, action: action)
        control.setImage(UIImage(systemName: "speaker.wave.2.fill", withConfiguration: UIImage.SymbolConfiguration(pointSize: 15, weight: .semibold)), for: .normal)
        control.tintColor = iconColor
        control.widthAnchor.constraint(equalToConstant: 36).isActive = true
        return control
    }
    /// Reads text aloud with the system voice for its language; says so on the strip when none is installed.
    private func speak(_ value: String, language code: String?) {
        let text = SpeechText.clean(value)
        guard !text.isEmpty else { return }
        guard let voice = AVSpeechSynthesisVoice(language: SpeechText.localeTag(code)) else {
            showHint(DeviceText.text("No voice installed for this language")); return
        }
        let utterance = AVSpeechUtterance(string: text); utterance.voice = voice
        // Owner, 4 Dec 2026: "no words are said". Without a playback session the voice follows the ring/silent
        // switch and stays mute; ducking keeps other audio quieter instead of stopping it.
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .spokenAudio, options: [.duckOthers])
        try? AVAudioSession.sharedInstance().setActive(true)
        if speech.isSpeaking { speech.stopSpeaking(at: .immediate) }
        speech.speak(utterance)
    }
    private func glyph(_ name: String, mirrored: Bool = false, action: @escaping () -> Void) -> UIButton {
        let control = button("", key: false, action: action)
        let image = KeyboardAppearance.hieroglyph(name)
        control.setImage(mirrored ? image?.withHorizontallyFlippedOrientation() : image, for: .normal); control.tintColor = iconColor
        control.accessibilityLabel = DeviceText.text(["lion":"Meanings", "feathers":"Synonyms", "pyramid":"Etymology", "owl":"Tap the owl to translate the whole phrase"][name] ?? name)
        let width = control.widthAnchor.constraint(equalToConstant: 40); width.priority = .defaultHigh; width.isActive = true
        control.heightAnchor.constraint(greaterThanOrEqualToConstant: 24).isActive = true
        return control
    }
    private func showMeaningChoices(_ meanings: [OfflineDictionary.Meaning], word: String, code: String, onlyMeanings: Bool = false, synonyms: Bool = false) {
        onlineTask?.cancel()
        if preferences.vibration && inspectedWord != word { UIImpactFeedbackGenerator(style: .heavy).impactOccurred() }
        inspectedWord = word; inspectedCode = code; inspectedMeanings = meanings; meaningsOnly = onlyMeanings; showingSynonyms = synonyms
        showingDetails = true; resetLayout(); height?.constant = compact ? 300 : 430
        let key = originKey(code, word), notes = onlineNotes[key] ?? OnlineWordNotes.Notes()
        // Owner, 1 Dec 2026: paragraphs naming a never_target slur are dropped from every origin before display.
        let origins = (wordOrigins[key] ?? DeviceText.bundledOrigin(code, word).map { [OfflineDictionary.Origin(word: word, text: $0, sourceWord: word)] } ?? [])
            .compactMap { item -> OfflineDictionary.Origin? in
                let text = SensitiveTerms.clean(item.text)
                return text.isEmpty ? nil : OfflineDictionary.Origin(word: item.word, text: text, sourceWord: item.sourceWord, edition: item.edition)
            }
        let originText = origins.isEmpty ? notes.origins.map(SensitiveTerms.clean).filter { !$0.isEmpty }.joined(separator: "\n\n") : origins.map(\.text).joined(separator: "\n\n")
        // P6 item 9: a saved favorite keeps the same definitions the panel shows.
        let savedDefinitions = MeaningText.choose(meanings.map { MeaningText.labels($0, detector: labelDetector) }, device: DictionaryLocalization.displayLanguage, source: code,
                                                  words: [word] + meanings.flatMap { $0.words.values.flatMap { $0 } }).texts
        let entry = FavoriteWord(word: word, language: code, origin: originText, meanings: meanings.isEmpty ? notes.definitions : savedDefinitions)
        let scroll = UIScrollView(), body = UIStackView(); scroll.showsVerticalScrollIndicator = false
        body.axis = .vertical; body.spacing = 6; body.translatesAutoresizingMaskIntoConstraints = false; scroll.addSubview(body)
        NSLayoutConstraint.activate([body.leadingAnchor.constraint(equalTo: scroll.contentLayoutGuide.leadingAnchor), body.trailingAnchor.constraint(equalTo: scroll.contentLayoutGuide.trailingAnchor), body.topAnchor.constraint(equalTo: scroll.contentLayoutGuide.topAnchor), body.bottomAnchor.constraint(equalTo: scroll.contentLayoutGuide.bottomAnchor), body.widthAnchor.constraint(equalTo: scroll.frameLayoutGuide.widthAnchor)])
        let heading = UIStackView(); heading.alignment = .center
        let toggle = { [weak self] in
            guard let self else { return }; self.showMeaningChoices(self.inspectedMeanings, word: self.inspectedWord, code: self.inspectedCode, onlyMeanings: self.meaningsOnly, synonyms: !self.showingSynonyms)
        }
        let leading = glyph(synonyms ? "feathers" : "lion", action: toggle); leading.accessibilityIdentifier = "amk-details-leading"
        let corner = glyph(synonyms ? "lion" : "feathers", mirrored: synonyms, action: toggle); corner.accessibilityIdentifier = "amk-details-toggle"
        // Read the word aloud in its own language (owner, 28 Nov 2026), in the hieroglyphs' colour.
        // Owner, 1 Dec 2026: no speaker in the meanings panel; the one beside the Owl reads the word.
        heading.addArrangedSubview(leading); heading.addArrangedSubview(detailHeading(entry, includeStar: onlyMeanings)); heading.addArrangedSubview(corner); body.addArrangedSubview(heading)
        var seen = Set<String>()
        // P6 item 9: definitions in the phone's language, else English, else the word's own; never translations.
        let device = DictionaryLocalization.displayLanguage
        let words = [word] + meanings.flatMap { $0.words.values.flatMap { $0 } }
        let shown = meanings.isEmpty ? MeaningText.Shown(language: "en", texts: notes.definitions, items: [])
            : MeaningText.choose(meanings.map { MeaningText.labels($0, detector: labelDetector) }, device: device, source: code, words: words)
        let definitions = shown.texts
        if synonyms {
            let local = meanings.flatMap { $0.words[code] ?? [] }.filter { AMKCore.fold($0) != AMKCore.fold(word) }
            let text = Array(Set(local + notes.synonyms)).sorted().joined(separator: ", ")
            body.addArrangedSubview(detailText(text, code: code))
        } else {
            let attribution = KeyboardAppearance.googleAttribution(on: background)
            attribution.isHidden = true; body.addArrangedSubview(attribution)
            var choices: [(UITextView, String)] = []
            var languageNote: UILabel?
            if !shown.isEmpty && shown.language != device {
                // Say which language the definitions are in when it is not the phone's.
                let name = Locale(identifier: device).localizedString(forLanguageCode: shown.language) ?? shown.language
                let note = UILabel(); note.text = DeviceText.text("Definitions in") + " " + name
                note.font = .amk(11, limit: 1.5); note.textColor = stripColor; note.accessibilityIdentifier = "amk-meanings-language"
                body.addArrangedSubview(note); languageNote = note
            }
            if shown.isEmpty { body.addArrangedSubview(detailText(DeviceText.text("No dictionary definition available"), code: device)) }
            for (index, definition) in definitions.enumerated() where seen.insert(AMKCore.fold(definition)).inserted {
                let choice = detailText(WordDetailsPresentation.meaning(definition), code: shown.language, minimumHeight: 44)
                choice.accessibilityIdentifier = "amk-meaning-" + String(index)
                choice.isScrollEnabled = false
                choices.append((choice, definition)); body.addArrangedSubview(choice)
            }
            // Definitions are translated into the phone's language from the language they are written in (owner, 13 Dec
            // 2026: French and German definitions were translated as if English; until now iOS left them untranslated).
            let definitionLanguage = shown.language
            if definitionLanguage != DictionaryLocalization.displayLanguage { DictionaryLocalization.render(choices.map { $0.1 }, source: definitionLanguage, in: self, visibleIn: body) { values in
                attribution.isHidden = !choices.contains { DictionaryLocalization.usesGoogle(original: $0.1, language: DictionaryLocalization.displayLanguage) }
                // Owner, 11 Dec 2026 (Pixel): "Definiciones en inglés" stayed above definitions already translated into
                // the phone's language. Once they are translated, the note no longer applies.
                if zip(values, choices).contains(where: { $0.0 != $0.1.1 }) { languageNote?.isHidden = true }
                for (index, pair) in choices.enumerated() {
                    pair.0.text = WordDetailsPresentation.meaning(values[index])
                    pair.0.gestureRecognizers?.first(where: { $0 is UILongPressGestureRecognizer && $0.name != nil })?.name = values[index].hasSuffix(pair.1) ? definitionLanguage : DictionaryLocalization.displayLanguage
                }
            } }
        }
        strip = UIStackView(); strip.heightAnchor.constraint(equalToConstant: compact ? 34 : 40).isActive = true; stack.addArrangedSubview(strip)
        showTranslations(meanings, original: word, fallback: code)
        stack.addArrangedSubview(scroll)
        if onlyMeanings { addKeyRows() }
        else {
            let heading = UIStackView(); heading.alignment = .center
            heading.addArrangedSubview(glyph("pyramid") { [weak self] in self?.showHint(DeviceText.text("Etymology")) })
            let title = UILabel(); title.text = word; title.font = .boldSystemFont(ofSize: 18); title.textColor = stripColor; heading.addArrangedSubview(title)
            heading.addArrangedSubview(favoriteStar(entry))
            stack.addArrangedSubview(heading)
            let attribution = KeyboardAppearance.googleAttribution(on: background)
            attribution.isHidden = true; stack.addArrangedSubview(attribution)
            // Native-edition origins are written in the word's own language: shown as written, never translated as English.
            let nativeOrigin = origins.isEmpty && notes.originSource != nil
            // v7 name origins ("Rosa", "Madrid"): their own section under a kind heading, after the word's origins.
            let names = wordNames[key] ?? []
            let nameTexts = names.flatMap { [DeviceText.text(OriginEditions.kindLabel($0.kind)) + " · " + $0.word, $0.text] }
            let shownText = ([originText].filter { !$0.isEmpty } + nameTexts).joined(separator: "\n\n")
            let leadEdition = origins.first?.edition
            let origin = detailText(shownText.isEmpty ? DeviceText.text("No etymology available for this word.") : shownText,
                                    code: originText.isEmpty ? DeviceText.language : nativeOrigin ? code : OriginEditions.english(leadEdition) ? "en" : leadEdition ?? "en")
            origin.accessibilityIdentifier = "amk-word-origin"; stack.addArrangedSubview(origin)
            // Last resort (owner, 28 Nov 2026). A keyboard extension cannot open a browser, so the button copies the
            // word's Wiktionary link (Full Access) and says where to paste it. Never in private fields.
            if shownText.isEmpty, hasFullAccess, EgressPolicy.fieldAllowed(textDocumentProxy), let link = WordSources.wiktionaryURL(code: code, word: word) {
                let search = button("Search on Wiktionary", key: false) { [weak self] in
                    UIPasteboard.general.string = link
                    self?.showHint(DeviceText.text("Wiktionary link copied. Paste it into Safari."))
                }
                search.accessibilityIdentifier = "amk-search-wiktionary"; search.accessibilityValue = link
                stack.addArrangedSubview(search)
            }
            scroll.heightAnchor.constraint(equalTo: origin.heightAnchor).isActive = true
            origin.setContentCompressionResistancePriority(.defaultLow, for: .vertical)
            // Only English text is translated: native-edition origins (v7) and headings are shown as written.
            let wordTexts = originText.isEmpty ? [] : origins.isEmpty ? [originText] : origins.map(\.text)
            let texts = wordTexts + nameTexts
            var localized: [Int: String] = [:]
            for (index, item) in origins.enumerated() {
                localized[index] = OriginEditions.english(item.edition) ? DictionaryLocalization.localizedOrigin(item.sourceWord, code: code)[0] : item.text
            }
            if nativeOrigin { for index in wordTexts.indices { localized[index] = wordTexts[index] } }
            for (number, name) in names.enumerated() {
                let heading = wordTexts.count + 2 * number
                localized[heading] = nameTexts[2 * number]
                if !OriginEditions.english(name.edition) { localized[heading + 1] = name.text }
            }
            if !texts.isEmpty && texts.indices.contains(where: { localized[$0] != texts[$0] }) {
                DictionaryLocalization.render(texts, localized: localized, in: self, visibleIn: origin) { [weak origin] values in
                    attribution.isHidden = !texts.indices.contains { localized[$0] == nil && DictionaryLocalization.usesGoogle(original: texts[$0], language: DictionaryLocalization.displayLanguage) }
                    origin?.text = values.joined(separator: "\n\n")
                    let english = zip(values, texts).contains { $0.0.hasSuffix($0.1) }
                    origin?.gestureRecognizers?.first(where: { $0 is UILongPressGestureRecognizer && $0.name != nil })?.name = english ? "en" : DictionaryLocalization.displayLanguage
                }
            }
        }
        let tap = KeyboardDetailsTap(target: self, action: #selector(closeDetails)); tap.delegate = tap; tap.protectedView = detailStar
        tap.dismissalStrip = strip
        view.addGestureRecognizer(tap); detailsTap = tap
        view.accessibilityCustomActions = [UIAccessibilityCustomAction(name: DeviceText.text("Back to keyboard"), target: self, selector: #selector(closeDetails))]
        // Owner, 8 Dec 2026: no "Online notes from Kaikki.org (Wiktionary…)" line in meanings and synonyms either.
        // The CC BY-SA credit for Kaikki.org and every Wiktionary edition stays in "Dictionary sources and licenses".
        // D1: Kaikki notes (on for everyone) never from password, email or web-address fields; only the opened word.
        guard hasFullAccess, EgressPolicy.fieldAllowed(textDocumentProxy),
              onlineNotes[key] == nil, (origins.isEmpty || definitions.isEmpty || notes.synonyms.isEmpty) else { return }
        onlineTask = Task { [weak self] in
            let loaded = await OnlineWordNotes.lookup(code: code, word: word)
            guard !Task.isCancelled, let self, self.showingDetails, self.inspectedWord == word, self.inspectedCode == code else { return }
            if self.onlineNotes.count >= 64 { self.onlineNotes.removeAll() }; self.onlineNotes[key] = loaded
            self.showMeaningChoices(meanings, word: word, code: code, onlyMeanings: self.meaningsOnly, synonyms: self.showingSynonyms)
        }
    }
    private func detailText(_ text: String, code: String, minimumHeight: CGFloat = 64) -> UITextView {
        let paragraph = UITextView(); paragraph.text = text; paragraph.backgroundColor = .clear; paragraph.textColor = stripColor
        paragraph.font = .amk(15, limit: 1.5); paragraph.isEditable = false; paragraph.isSelectable = false
        paragraph.showsVerticalScrollIndicator = false
        paragraph.heightAnchor.constraint(greaterThanOrEqualToConstant: minimumHeight).isActive = true
        paragraph.tag = KeyboardDetailsTap.inspectableTextTag
        let hold = UILongPressGestureRecognizer(target: self, action: #selector(detailWordHeld(_:)))
        hold.minimumPressDuration = 0.45
        hold.name = code; paragraph.addGestureRecognizer(hold)
        return paragraph
    }
    @objc private func detailWordHeld(_ gesture: UILongPressGestureRecognizer) {
        guard gesture.state == .began, let text = gesture.view as? UITextView else { return }
        let point = gesture.location(in: text)
        let offsets: [CGPoint] = [.zero, CGPoint(x: -7, y: 0), CGPoint(x: 7, y: 0), CGPoint(x: 0, y: -6), CGPoint(x: 0, y: 6)]
        for offset in offsets {
            let sample = CGPoint(x: point.x + offset.x, y: point.y + offset.y)
            guard let range = text.characterRange(at: sample),
                  text.selectionRects(for: range).contains(where: { $0.rect.insetBy(dx: -7, dy: -6).contains(point) }),
                  let word = WordDetailsPresentation.word(at: text.offset(from: text.beginningOfDocument, to: range.start), in: text.text ?? "") else { continue }
            explore(word, code: gesture.name ?? inspectedCode)
            return
        }
    }
    private func explore(_ word: String, code: String) {
        guard showingDetails else { return }
        showOrigin(code, word)
    }
    @objc private func closeDetails() -> Bool { buildKeyboard(); return true }
    private func addEmojiRows() {
        let picker = EmojiPicker(foreground: stripColor) { [weak self] emoji in
            guard let self else { return }; self.clearEditing(); self.accepted = ""; self.textDocumentProxy.insertText(emoji)
        }
        emojiPicker = picker
        let searchRow = UIStackView(); searchRow.spacing = 6
        let search = button(emojiQuery.isEmpty ? "Search emoji" : emojiQuery, key: false) { [weak self] in
            self?.emojiSearching = true; self?.symbols = false; self?.buildKeyboard()
        }
        search.accessibilityIdentifier = "amk-emoji-search"; search.accessibilityValue = emojiQuery
        search.layer.cornerRadius = 10; search.backgroundColor = keyColor.withAlphaComponent(0.3)
        emojiSearchButton = search; searchRow.addArrangedSubview(search)
        if emojiSearching {
            searchRow.addArrangedSubview(button("Cancel", key: false) { [weak self] in
                self?.emojiSearching = false; self?.emojiQuery = ""; self?.symbols = false; self?.buildKeyboard()
            })
            searchRow.addArrangedSubview(button("Done", key: false) { [weak self] in
                self?.emojiSearching = false; self?.buildKeyboard()
            })
            height?.constant = compact ? 262 : 390
        }
        searchRow.heightAnchor.constraint(equalToConstant: 32).isActive = true; stack.addArrangedSubview(searchRow)
        if emojiSearching {
            picker.heightAnchor.constraint(equalToConstant: compact ? 90 : 154).isActive = true
            stack.addArrangedSubview(picker); picker.search(emojiQuery); return
        }
        let tabs = UIScrollView(); tabs.showsHorizontalScrollIndicator = false
        let shortcuts = UIStackView(); shortcuts.spacing = 4; shortcuts.translatesAutoresizingMaskIntoConstraints = false
        tabs.addSubview(shortcuts)
        NSLayoutConstraint.activate([
            shortcuts.leadingAnchor.constraint(equalTo: tabs.contentLayoutGuide.leadingAnchor),
            shortcuts.trailingAnchor.constraint(equalTo: tabs.contentLayoutGuide.trailingAnchor),
            shortcuts.topAnchor.constraint(equalTo: tabs.contentLayoutGuide.topAnchor),
            shortcuts.bottomAnchor.constraint(equalTo: tabs.contentLayoutGuide.bottomAnchor),
            shortcuts.heightAnchor.constraint(equalTo: tabs.frameLayoutGuide.heightAnchor)
        ])
        let selectCategory: (Int) -> Void = { [weak self, weak shortcuts, weak tabs] index in
            guard let self, let shortcuts, let tabs, self.emojiCategory != index else { return }
            self.emojiCategory = index
            for (position, tab) in shortcuts.arrangedSubviews.enumerated() {
                tab.backgroundColor = position == index ? self.keyColor : self.background
                (tab as? UIButton)?.isSelected = position == index
            }
            if shortcuts.arrangedSubviews.indices.contains(index) {
                let selected = shortcuts.arrangedSubviews[index]
                tabs.scrollRectToVisible(selected.convert(selected.bounds, to: tabs), animated: true)
            }
        }
        picker.onCategoryChange = selectCategory
        for (index, title) in (["Recently used"] + EmojiCatalog.names).enumerated() {
            let shortcut = button(title, key: false) { [weak self, weak picker] in
                guard let self else { return }
                selectCategory(index)
                picker?.show(category: index)
                self.emojiQuery = ""
                self.emojiSearchButton?.setTitle(DeviceText.text("Search emoji"), for: .normal)
                self.emojiSearchButton?.accessibilityValue = ""
            }
            shortcut.contentEdgeInsets = UIEdgeInsets(top: 0, left: 10, bottom: 0, right: 10)
            if index == 0 {
                shortcut.setTitle(nil, for: .normal); shortcut.setImage(KeyboardAppearance.recentClock(), for: .normal)
                shortcut.tintColor = symbolColor; shortcut.accessibilityLabel = DeviceText.text(title)
                shortcut.widthAnchor.constraint(equalToConstant: 44).isActive = true
            }
            shortcut.titleLabel?.numberOfLines = 1
            shortcut.backgroundColor = emojiCategory == index ? keyColor : background
            shortcut.isSelected = emojiCategory == index
            shortcut.accessibilityIdentifier = "emoji-category-" + String(index)
            shortcuts.addArrangedSubview(shortcut)
        }
        if emojiCategory != 0 {
            let category = emojiCategory
            DispatchQueue.main.async { [weak picker] in
                selectCategory(category)
                picker?.show(category: category)
            }
        }
        picker.heightAnchor.constraint(equalToConstant: compact ? 126 : 194).isActive = true; stack.addArrangedSubview(picker)
        if !emojiQuery.isEmpty { picker.search(emojiQuery) }
        let row = UIStackView(); row.spacing = 4
        let abc = button("ABC") { [weak self] in self?.emojiMode = false; self?.emojiSearching = false; self?.emojiQuery = ""; self?.symbols = false; self?.buildKeyboard() }
        abc.titleLabel?.font = .systemFont(ofSize: 13, weight: .regular)
        abc.widthAnchor.constraint(equalToConstant: 44).isActive = true
        row.addArrangedSubview(abc); row.addArrangedSubview(tabs)
        let erase = button("⌫") {}; erase.accessibilityLabel = "Backspace"
        erase.widthAnchor.constraint(equalToConstant: 44).isActive = true
        erase.setImage(UIImage(systemName: "delete.left", withConfiguration: UIImage.SymbolConfiguration(pointSize: 17, weight: .regular)), for: .normal)
        erase.addAction(UIAction { [weak self] _ in self?.startDelete() }, for: .touchDown)
        erase.addAction(UIAction { [weak self] _ in guard let self else { return }; if !self.deleting { self.erase() }; self.stopDelete(); self.scheduleRefresh() }, for: .touchUpInside)
        erase.addAction(UIAction { [weak self] _ in self?.stopDelete() }, for: [.touchCancel,.touchUpOutside,.touchDragExit]); row.addArrangedSubview(erase)
        if needsInputModeSwitchKey { let next = button("◎") {}; next.addTarget(self, action: #selector(handleInputModeList(from:with:)), for: .allTouchEvents); next.widthAnchor.constraint(equalToConstant: 38).isActive = true; row.insertArrangedSubview(next, at: 1) }
        row.heightAnchor.constraint(equalToConstant: compact ? 28 : 36).isActive = true; stack.addArrangedSubview(row)
    }
    private func hideAccents() {
        accentPopover?.removeFromSuperview(); accentPopover = nil; accentButtons = []; accentSelection = nil
    }
    /// The kana pad's flick: left, up, right or down types い, う, え or お of the key's row, previewed while moving.
    @objc private func flickKana(_ gesture: UIPanGestureRecognizer) {
        guard let key = gesture.view as? UIButton, let identifier = key.accessibilityIdentifier else { return }
        let value = String(identifier.dropFirst("amk-key-".count)), move = gesture.translation(in: key)
        let direction = JapaneseInput.direction(dx: move.x, dy: move.y, threshold: 18)
        switch gesture.state {
        case .began, .changed: showKeyPreview(key, value: JapaneseInput.flick(value, direction))
        case .ended: hideKeyPreview(); self.key(JapaneseInput.flick(value, direction))
        default: hideKeyPreview()
        }
    }
    @objc private func holdKey(_ gesture: UILongPressGestureRecognizer) {
        guard let key = gesture.view as? UIButton, let identifier = key.accessibilityIdentifier else { return }
        let value = String(identifier.dropFirst("amk-key-".count))
        if value == "⇧" {
            if gesture.state == .began { hideKeyPreview(); caps.toggle(); manualShift = caps; shift = caps; updateKeyCase() }
            return
        }
        switch gesture.state {
        case .began:
            hideKeyPreview(); hideAccents()
            // Devanagari: nukta forms, conjuncts, digits, ॐ and Sanskrit marks, for whichever layer is showing.
            let base = devanagariAlphabet && Devanagari.key(value) || thaiKey(value) || bengaliKey(value) ? shownKey(value) : value
            // Japanese (rc43): a kana key's row, or the full-width punctuation 、。「」ー.
            let japaneseHold = japaneseAlphabet && !symbols ? JapaneseInput.variants(value) : []
            let variants = !japaneseHold.isEmpty ? japaneseHold : devanagariAlphabet && Devanagari.key(value) ? [base] + Devanagari.variants(base, sanskrit: preferences.languages.contains("sa"))
                : thaiKey(value) ? [base] + ThaiText.variants(base)
                : bengaliKey(value) ? [base] + Bengali.variants(base)
                : [value] + AMKCore.accents(value, enabled: preferences.languages)
            let frame = key.convert(key.bounds, to: view)
            let width = min(view.bounds.width - 8, CGFloat(variants.count) * 38)
            guard width > 0 else { return }
            let popover = UIStackView(frame: CGRect(x: max(4, min(frame.midX - width / 2, view.bounds.width - width - 4)), y: max(2, frame.minY - 55), width: width, height: 52))
            popover.distribution = .fillEqually; popover.spacing = 2; popover.backgroundColor = keyColor
            popover.layer.cornerRadius = 10; popover.layer.shadowOpacity = 0.25; popover.layer.shadowRadius = 4
            popover.accessibilityIdentifier = "amk-accent-popover"
            for variant in variants {
                let text = shift ? variant.uppercased(with: typingLocale) : variant
                let option = button(text) { [weak self] in self?.hideAccents(); self?.insert(text) }
                option.accessibilityIdentifier = "amk-accent-" + variant
                accentButtons.append(option); popover.addArrangedSubview(option)
            }
            view.addSubview(popover); accentPopover = popover
            // Start on the base letter; slide towards the desired accent and release.
            accentSelection = 0; accentButtons.first?.backgroundColor = .systemTeal
        case .changed:
            guard let popover = accentPopover, popover.bounds.width > 0, !accentButtons.isEmpty else { return }
            let point = gesture.location(in: popover)
            accentSelection = point.y >= -30 && point.y <= popover.bounds.height + 60 ? max(0, min(accentButtons.count - 1, Int(point.x / (popover.bounds.width / CGFloat(accentButtons.count))))) : nil
            for (index, option) in accentButtons.enumerated() { option.backgroundColor = index == accentSelection ? .systemTeal : keyColor }
        case .ended:
            let text = accentSelection.flatMap { accentButtons.indices.contains($0) ? accentButtons[$0].currentTitle : nil }
            hideAccents(); if let text { insert(text) }
        case .cancelled, .failed: hideAccents()
        default: break
        }
    }
    private func key(_ value: String) {
        if preferences.vibration { UIImpactFeedbackGenerator(style: .light).impactOccurred() }
        if emojiSearching && value == "ABC" { symbols = false; buildKeyboard(); return }
        if chineseKey(value) { return }
        if telexKey(value) { return }
        if value != "⇧" { hangulTail = nil }
        switch value {
        case "⇧": shift.toggle(); caps = false; manualShift = shift; updateKeyCase()
        case "number-pad": numberPad = true; rebuildTypingRows()
        // Owner, 11 Dec 2026: every alphabet starts a sentence the same way; refresh() works Shift out for the new layout.
        case KeyboardAppearance.scriptKeyValue: if !telexKeys.isEmpty { finishTelex() }; alphabet += 1; manualShift = nil; rebuildTypingRows(); refresh()
        case "123": numberPad = false; symbols = true; rebuildTypingRows()
        case "ABC":
            symbols = false
            if emojiMode { emojiMode = false; emojiSearching = false; emojiQuery = ""; rebuildCurrent() }
            else { rebuildTypingRows() }
        case "☺":
            let before = MemoryFootprint.megabytes()
            emojiMode = true; emojiCategory = 0; emojiSearching = false; emojiQuery = ""; rebuildCurrent()
            // After the first grid layout pass, record what opening emoji cost.
            DispatchQueue.main.async { [weak self] in
                guard let self, let picker = self.emojiPicker else { return }
                picker.layoutIfNeeded()
                if let summary = picker.recordFootprint(since: before) { self.emojiLog.info("emoji opened: \(summary, privacy: .public)") }
            }
        case "↵":
            if editor != nil { if editorIndex + 1 < (editor?.count ?? 0) { editorIndex += 1; updateEditorButtons() } else { saveEditor() } }
            else { insert("\n") }
        default:
            // The kana pad without composing (a secure field): 小゛゜ does nothing, 、。?! is a comma.
            if value == JapaneseInput.modify { return }
            if value == JapaneseInput.punctuationKey { insert("、"); return }
            if devanagariAlphabet && !symbols && !numberPad && Devanagari.key(value) {
                // A vowel sign with no consonant before it becomes the independent vowel (ा → आ).
                let edit = Devanagari.compose(before: textDocumentProxy.documentContextBeforeInput ?? "", shownKey(value))
                for _ in 0..<edit.delete { textDocumentProxy.deleteBackward() }
                insert(edit.text); return
            }
            if bengaliKey(value) && !symbols && !numberPad {
                // A vowel sign with no consonant before it becomes the independent vowel (া → আ); য় ড় ঢ় type letter + nukta.
                let edit = Bengali.compose(before: textDocumentProxy.documentContextBeforeInput ?? "", shownKey(value))
                for _ in 0..<edit.delete { textDocumentProxy.deleteBackward() }
                insert(edit.text); return
            }
            if hangulKey(value) && !symbols && !numberPad {
                // A jamo joins the syllable before the cursor (가 + ㄱ → 각, 각 + ㅏ → 가가).
                let before = textDocumentProxy.documentContextBeforeInput ?? ""
                let edit = HangulInput.compose(before: before, shownKey(value))
                for _ in 0..<edit.delete { textDocumentProxy.deleteBackward() }
                insert(edit.text); hangulTail = String((String(before.dropLast(edit.delete)) + edit.text).suffix(8)); return
            }
            var text = value == "space" ? " " : shift && !symbols ? (thaiKey(value) ? ThaiText.shifted(value) : value.uppercased(with: typingLocale)) : value
            if text == "j" && KeyboardAppearance.dutchCapitalJ(before: textDocumentProxy.documentContextBeforeInput ?? "", enabled: preferences.languages) { text = "J" }
            if caps { text = KeyboardAppearance.greekCapsLock(text) }
            // Greek: σ ending a word becomes ς when a space or punctuation follows.
            if (text == " " || ".,!?;:".contains(text)) && text.count == 1 && preferences.languages.contains("el"),
               KeyboardAppearance.finalSigma(before: textDocumentProxy.documentContextBeforeInput ?? "") {
                textDocumentProxy.deleteBackward(); textDocumentProxy.insertText("ς")
            }
            insert(text)
            // Owner, 15 Dec 2026: the numbers and symbols layer stays open after a symbol; ABC returns to the letters.
        }
    }
    /// Owner, 13 Dec 2026 ("Telex"): the keys of the Vietnamese word being composed, shown as Telex.compose of them.
    private var telexKeys = ""
    private var telexAlphabet: Bool { currentAlphabet == "telex" && !symbols && !numberPad }
    /// A Telex letter or backspace composes the word in marked text; anything else ends it. Mirrors AdaptiveIme.telexKey.
    private func telexKey(_ value: String) -> Bool {
        guard telexAlphabet else { if !telexKeys.isEmpty { finishTelex() }; return false }
        if value == "⌫" {
            guard !telexKeys.isEmpty else { return false }
            telexKeys.removeLast()
            if telexKeys.isEmpty { mark(""); textDocumentProxy.unmarkText() } else { mark(Telex.compose(telexKeys)) }
            scheduleRefresh(); return true
        }
        if value.count == 1, let c = value.unicodeScalars.first, c.isASCII, CharacterSet.letters.contains(c) {
            clearEditing(); undoHistory.clear(); phraseUndo = nil; setPhraseControlsHidden(true)
            telexKeys += shift ? value.uppercased(with: typingLocale) : value
            mark(Telex.compose(telexKeys))
            manualShift = nil; scheduleRefresh(); return true
        }
        if !telexKeys.isEmpty { finishTelex() }
        return false
    }
    private func finishTelex() { textDocumentProxy.unmarkText(); telexKeys = "" }
    /// P6 item 24: letters (pinyin) or zhuyin symbols and tone keys compose; space picks the first candidate,
    /// return keeps the typed letters, punctuation becomes full width. Mirrors AdaptiveIme.chineseKey.
    private func chineseKey(_ value: String) -> Bool {
        guard chineseAlphabet else { return false }
        if japaneseAlphabet { return japaneseKey(value) }
        let zhuyin = currentAlphabet == "zhuyin", letters = !symbols && !numberPad
        let compose = zhuyin ? letters && ChineseInput.zhuyinKey(value)
            : (letters && value.count == 1 && value >= "a" && value <= "z") || (value == "'" && !chineseBuffer.isEmpty)
        if compose { clearEditing(); setChineseBuffer(chineseBuffer + value); return true }
        let mark = ChineseInput.punctuation(value, quoteOpen: chineseQuoteOpens(value))
        if chineseBuffer.isEmpty {
            guard let mark else { return false }
            clearEditing(); textDocumentProxy.insertText(mark); manualShift = nil; scheduleRefresh(); return true
        }
        switch value {
        case "⇧", "123", "ABC", "number-pad": return false
        case "↵": clearEditing(); commitChinese(nil); refresh(); return true
        case "space": withFirstChinese { [weak self] in self?.pickChinese($0) }; return true
        default:
            // Anything else ends the composition with the first candidate, then types as usual.
            clearEditing(); commitChinese(chineseCandidatesFor == chineseBuffer ? chineseCandidates.first : nil)
            if let mark { textDocumentProxy.insertText(mark); refresh(); return true }
            return false
        }
    }
    /// Owner, rc43: Japanese. Romaji letters or flicked kana compose (JapaneseInput); 小゛゜ voices or shrinks the last
    /// kana; space converts with the first candidate; return keeps the kana; punctuation is full width. Mirrors AdaptiveIme.japaneseKey.
    private func japaneseKey(_ value: String) -> Bool {
        let letters = !symbols && !numberPad, kana = currentAlphabet == "kana"
        var add: String?
        if letters && !kana && value.count == 1 && ((value >= "a" && value <= "z") || (value == "'" && !chineseBuffer.isEmpty)) { add = value }
        else if JapaneseInput.kana(value) && (kana || !chineseBuffer.isEmpty || value == "ー") { add = value }
        else if value == "-" && !chineseBuffer.isEmpty { add = "ー" }
        if let add { clearEditing(); setChineseBuffer(JapaneseInput.type(chineseBuffer, add)); return true }
        if value == JapaneseInput.modify { if !chineseBuffer.isEmpty { setChineseBuffer(JapaneseInput.modify(chineseBuffer)) }; return true }
        let mark = JapaneseInput.punctuation(value)
        if chineseBuffer.isEmpty {
            guard let mark else { return false }
            clearEditing(); textDocumentProxy.insertText(mark); manualShift = nil; scheduleRefresh(); return true
        }
        switch value {
        case "⇧", "123", "ABC", "number-pad": return false
        case "↵": clearEditing(); chineseBuffer = JapaneseInput.finish(chineseBuffer); commitChinese(nil); refresh(); return true
        case "space": withFirstChinese { [weak self] in self?.pickChinese($0) }; return true
        default:
            clearEditing(); commitChinese(chineseCandidatesFor == chineseBuffer ? chineseCandidates.first : nil)
            if let mark { textDocumentProxy.insertText(mark); refresh(); return true }
            return false
        }
    }
    private func chineseQuoteOpens(_ value: String) -> Bool {
        let before = textDocumentProxy.documentContextBeforeInput ?? ""
        return value == "'" ? ChineseInput.quoteOpens(before, open: "‘", close: "’") : ChineseInput.quoteOpens(before, open: "“", close: "”")
    }
    private func mark(_ text: String) { textDocumentProxy.setMarkedText(text, selectedRange: NSRange(location: (text as NSString).length, length: 0)) }
    private func setChineseBuffer(_ text: String) {
        chineseBuffer = text
        mark(text); if text.isEmpty { textDocumentProxy.unmarkText() }
        refresh()
    }
    /// Commits a candidate and the rest of the buffer as typed, or the whole buffer when there is no candidate.
    private func commitChinese(_ c: ChineseInput.Candidate?) {
        let text = c.map { $0.text + ChineseInput.remainder(chineseBuffer, picked: $0) } ?? chineseBuffer
        resetChinese(); mark(text); textDocumentProxy.unmarkText()
    }
    /// assets/chinese-pairs.tsv, read on the worker the first time Chinese is typed (one per process, like the dictionary).
    private static let chinesePairs = ChinesePairs.bundled()
    /// The Hanzi before the composing pinyin, or nil: it ranks the candidates (ChinesePairs). Main thread.
    private func chineseContext(_ buffer: String) -> UInt32? {
        let before = textDocumentProxy.documentContextBeforeInput ?? ""
        return ChinesePairs.previous(before.hasSuffix(buffer) ? String(before.dropLast(buffer.count)) : before)
    }
    private static func findChinese(_ store: OfflineDictionary, _ buffer: String, zhuyin: Bool, japanese: Bool = false, code: String, previous: UInt32? = nil) -> [ChineseInput.Candidate] {
        try? store.open()
        // Japanese: the kana themselves are candidates even before the pack is downloaded.
        if japanese { return JapaneseInput.candidates(buffer, readings: store.japaneseReadings(code), limit: 40, kanaKeys: store.japaneseKanaKeys(code)) }
        let readings = store.chineseReadings(code)
        let pairs = chinesePairs
        return zhuyin ? ChineseInput.zhuyinCandidates(buffer, readings: readings, limit: 40, previous: previous, pairs: pairs) : ChineseInput.candidates(buffer, readings: readings, limit: 40, previous: previous, pairs: pairs)
    }
    /// Space can arrive before the worker has ranked the buffer: wait for it rather than commit raw letters.
    private func withFirstChinese(_ action: @escaping (ChineseInput.Candidate?) -> Void) {
        if chineseCandidatesFor == chineseBuffer { action(chineseCandidates.first); return }
        let buffer = chineseBuffer, zhuyin = currentAlphabet == "zhuyin", japanese = japaneseAlphabet, code = KeyboardAppearance.chineseCode(currentAlphabet, enabled: preferences.languages), store = dictionary
        let previous = japanese ? nil : chineseContext(buffer)
        worker.async {
            let found = Self.findChinese(store, buffer, zhuyin: zhuyin, japanese: japanese, code: code, previous: previous)
            DispatchQueue.main.async { [weak self] in
                guard let self, buffer == self.chineseBuffer else { return }
                self.chineseCandidates = found; self.chineseCandidatesFor = buffer; action(found.first)
            }
        }
    }
    /// Picks a candidate: its characters are committed and the syllables it did not use stay composing.
    private func pickChinese(_ c: ChineseInput.Candidate?) {
        guard let c else { commitChinese(nil); refresh(); return }
        let buffer = chineseBuffer, rest = ChineseInput.remainder(buffer, picked: c)
        let before = textDocumentProxy.documentContextBeforeInput ?? "", after = textDocumentProxy.documentContextAfterInput ?? ""
        let context = before.hasSuffix(buffer) ? String(before.dropLast(buffer.count)) : before
        clearEditing()
        mark(c.text); textDocumentProxy.unmarkText()
        chineseBuffer = rest
        if !rest.isEmpty { mark(rest) }
        else {
            editMemory.remember(context: context, after: after, inserted: c.text, original: String(buffer.prefix(c.consumed))); chineseUndo = true; undoHistory.push(.word(editMemory, composing: true)); phraseUndo = nil; setPhraseControlsHidden(true)
            // Owner, 1 Dec 2026: a picked Chinese word shows its translations, even inside a longer run of Hanzi.
            accepted = c.text; preferredWord = c.text; preferredLanguage = KeyboardAppearance.chineseCode(currentAlphabet, enabled: preferences.languages)
        }
        refresh()
    }
    private func renderChinese(_ ticket: Int) {
        let buffer = chineseBuffer, zhuyin = currentAlphabet == "zhuyin", japanese = japaneseAlphabet, code = KeyboardAppearance.chineseCode(currentAlphabet, enabled: preferences.languages), store = dictionary
        let previous = japanese ? nil : chineseContext(buffer)
        meaningsButton?.isHidden = true; owlHasPhrase = false
        worker.async {
            let found = Self.findChinese(store, buffer, zhuyin: zhuyin, japanese: japanese, code: code, previous: previous)
            DispatchQueue.main.async { [weak self] in
                guard let self, ticket == self.generation, buffer == self.chineseBuffer else { return }
                self.chineseCandidates = found; self.chineseCandidatesFor = buffer
                self.showHint("")
                guard !found.isEmpty else { return }
                let row = self.makeStripRow()
                for c in found {
                    let b = self.button(japanese ? c.text : ChineseInput.label(c, zhuyin: zhuyin), key: false) { [weak self] in self?.pickChinese(c) }
                    b.titleLabel?.font = .systemFont(ofSize: 15); b.titleLabel?.numberOfLines = 1
                    b.accessibilityIdentifier = "amk-chinese-" + c.text; b.accessibilityLabel = c.text
                    b.widthAnchor.constraint(greaterThanOrEqualToConstant: 64).isActive = true
                    row.addArrangedSubview(b)
                }
            }
        }
    }
    private func insert(_ text: String) {
        if emojiSearching {
            if emojiQuery.count < 80 { emojiQuery += text.lowercased(); updateEmojiSearch() }; return
        }
        if editor == nil {
            phraseRequest = nil
            undoHistory.clear(); phraseUndo = nil; setPhraseControlsHidden(true) // typing ends the undo history (rc44)
            if !automaticSpaceBefore.isEmpty && (text == " " || SuggestionEditing.closingPunctuation(text)) {
                let before = textDocumentProxy.documentContextBeforeInput ?? "", after = textDocumentProxy.documentContextAfterInput ?? ""
                if !automaticSpaceBefore.isEmpty, before.hasSuffix(automaticSpaceBefore), after == automaticSpaceAfter, (textDocumentProxy.selectedText ?? "").isEmpty {
                    if text == " " { automaticSpaceBefore = ""; return }
                    if SuggestionEditing.closingPunctuation(text) { textDocumentProxy.deleteBackward() }
                }
            }
            clearEditing()
        }
        if editor != nil {
            if editor![editorIndex].count + text.count <= (paletteNameCommit == nil ? 80 : 40) { editor![editorIndex] += text; updateEditorButtons() }
        } else {
            if text.contains(where: AMKCore.isLetter) { accepted = "" }
            learnBeforeInsert(text)
            manualShift = nil; textDocumentProxy.insertText(text)
            if shift && !caps && text.contains(where: AMKCore.isLetter) { shift = false; updateKeyCase() }
            scheduleRefresh()
        }
        if editor != nil, shift && !caps { shift = false; updateKeyCase() }
    }
    private func erase() {
        if emojiSearching { if !emojiQuery.isEmpty { emojiQuery.removeLast(); updateEmojiSearch() }; return }
        if editor != nil { if !editor![editorIndex].isEmpty { editor![editorIndex].removeLast(); updateEditorButtons() } }
        else {
            if !chineseBuffer.isEmpty && chineseAlphabet { setChineseBuffer(String(chineseBuffer.dropLast())); return }
            if !telexKeys.isEmpty && telexKey("⌫") { return }
            undoHistory.clear(); phraseUndo = nil; setPhraseControlsHidden(true) // deleting ends the undo history (rc44)
            let before = textDocumentProxy.documentContextBeforeInput ?? ""
            if let tail = hangulTail, !tail.isEmpty, before.hasSuffix(tail), (textDocumentProxy.selectedText ?? "").isEmpty,
               currentAlphabet == "hangul", let edit = HangulInput.backspace(before: before) {
                clearEditing(); accepted = ""; manualShift = nil; textDocumentProxy.deleteBackward()
                if !edit.text.isEmpty { textDocumentProxy.insertText(edit.text) }
                hangulTail = edit.text.isEmpty ? nil : String((String(before.dropLast()) + edit.text).suffix(8))
                if !deleting { scheduleRefresh() }
                learner?.deleted(beforeNow: String(before.dropLast()) + edit.text); return
            }
            hangulTail = nil
            clearEditing(); accepted = ""; manualShift = nil; textDocumentProxy.deleteBackward(); if !deleting { scheduleRefresh() }
            learner?.deleted(beforeNow: String(before.dropLast()))
        }
    }
    private func updateEmojiSearch() {
        emojiSearchButton?.setTitle(emojiQuery.isEmpty ? DeviceText.text("Search emoji") : emojiQuery, for: .normal)
        emojiSearchButton?.accessibilityValue = emojiQuery; emojiPicker?.search(emojiQuery)
    }
    private func startDelete() {
        stopDelete(); deleting = true; deleteTicks = 0; erase()
        let work = DispatchWorkItem { [weak self] in
            guard let self, self.deleting else { return }
            let timer = Timer(timeInterval: 0.035, repeats: true) { [weak self] _ in
                guard let self, self.deleting else { return }
                self.deleteTicks += 1
                if self.deleteTicks <= 42 || self.editor != nil || self.emojiSearching { self.erase() }
                if self.deleteTicks > 42 && self.deleteTicks.isMultiple(of: max(5, 8 - self.deleteTicks / 100)) { self.eraseWord() }
            }
            self.deleteTimer = timer; RunLoop.main.add(timer, forMode: .common)
        }
        deleteDelay = work; DispatchQueue.main.asyncAfter(deadline: .now() + 0.22, execute: work)
    }
    private func eraseWord() {
        let text = textDocumentProxy.documentContextBeforeInput ?? ""
        guard !text.isEmpty, (textDocumentProxy.selectedText ?? "").isEmpty else { erase(); return }
        let count = WordDetailsPresentation.deleteWordCount(text)
        clearEditing(); accepted = ""; manualShift = nil
        for _ in 0..<count { textDocumentProxy.deleteBackward() }
        learner?.deleted(beforeNow: String(text.dropLast(count)))
    }
    /// P6 item 6: feed keys typed into a plain text field to the word learner. Suggestions,
    /// corrections and translations insert text without passing here, so they never count.
    private func learnBeforeInsert(_ text: String) {
        guard let learner, EgressPolicy.fieldAllowed(textDocumentProxy), (textDocumentProxy.selectedText ?? "").isEmpty else { return }
        let before = textDocumentProxy.documentContextBeforeInput ?? ""
        let done: String?
        if text.count == 1, let c = text.first, AMKCore.isLetter(c) { done = learner.letter(text, before: before) }
        else if WordLearner.isSeparator(text) { done = learner.separator(before: before) }
        else if text.count == 1, let c = text.first, WordLearner.joiner(c), !WordLearner.trailingWord(before).isEmpty { done = learner.letter(text, before: before) }
        else { done = learner.other(before: before) }
        countLearned(done)
    }
    private func finishLearning() {
        guard let learner else { return }
        countLearned(learner.confirm()); learner.reset()
    }
    /// The dictionary lives on `worker`; the count is applied back on the main queue.
    private func countLearned(_ word: String?) {
        guard let word, learner != nil else { return }
        let store = dictionary, personal = preferences.contains(word)
        worker.async { [weak self] in
            let known = personal || store.containsAny(word)
            DispatchQueue.main.async {
                guard let self, let learner = self.learner else { return }
                if let learned = learner.count(word, known: known) { self.preferences.addLearnedWord(learned) }
                if learner.dirty { self.preferences.wordCounts = learner.serialize() }
            }
        }
    }
    private func stopDelete() { deleting = false; deleteDelay?.cancel(); deleteDelay = nil; deleteTimer?.invalidate(); deleteTimer = nil }
    private func rebuildCurrent() { if editor == nil { buildKeyboard() } else { buildEditor() } }
    private func rebuildTypingRows() {
        guard editor == nil, !showingDetails, !emojiMode else { rebuildCurrent(); return }
        hideAccents(); hideKeyPreview(); stopDelete()
        for row in keyRowViews { stack.removeArrangedSubview(row); row.removeFromSuperview() }
        keyRowViews.removeAll(); letterKeys.removeAll(); shiftKey = nil
        (view as? KeyboardTouchSurface)?.keys = []
        addKeyRows()
    }
    private func scheduleRefresh() {
        guard keyboardVisible, accentPopover == nil, editor == nil, !showingDetails, !emojiMode else { return }
        pendingLookup?.cancel()
        if queuedRefresh != nil { return }
        let work = DispatchWorkItem { [weak self] in
            guard let self, self.keyboardVisible else { return }
            self.queuedRefresh = nil
            if self.documentContext != self.lookupContext { self.refresh() }
        }
        queuedRefresh = work
        DispatchQueue.main.asyncAfter(deadline: .now() + .milliseconds(24), execute: work)
    }

    private func refresh() {
        queuedRefresh?.cancel(); queuedRefresh = nil
        guard keyboardVisible, !emojiMode, accentPopover == nil, editor == nil, !showingDetails else { return }
        updateUndo()
        if activePhraseUndo(in: documentContext) == nil { phraseUndo = nil }
        setPhraseControlsHidden(phraseUndo == nil)
        pendingLookup?.cancel(); generation += 1; let ticket = generation
        if !chineseBuffer.isEmpty && chineseAlphabet { renderChinese(ticket); return }
        let proxy = textDocumentProxy
        let current = documentContext
        // A caret at the beginning may have text available only on its right.
        guard !current.before.isEmpty || !current.after.isEmpty || !current.selection.isEmpty || !proxy.hasText else {
            meaningsButton?.isHidden = true; owlHasPhrase = false
            showHint(""); return
        }
        let identity = KeyboardDocumentIdentity.read(from: proxy)
        let before = current.before, selected = current.selection, after = current.after
        if lookupContext != current { phraseRequest = nil; phraseSpan = nil }
        lookupContext = current
        if phraseResult?.context != current { phraseResult = nil; phraseVariants.removeAll() }
        if phraseSourceOverride?.context != current { phraseSourceOverride = nil }
        let nearby = selected.isEmpty ? before + after : selected
        let words = nearby.split { !AMKCore.isLetter($0) && $0 != "'" && $0 != "’" }
            .filter { $0.contains(where: AMKCore.isLetter) }
        let hasPhrase = phraseResult != nil || PhraseEditing.phraseLike(words.map(String.init))
            || (!words.isEmpty && (phraseMode || !selected.isEmpty || nearby.first?.isWhitespace == true
                || nearby.contains(where: { ".!?。！？\n".contains($0) })))
        // Owner, rc46: "keeping the owl always there"; a tap with no phrase does nothing.
        phraseButton?.isHidden = !OwlButton.shown(typingSurface: true); owlHasPhrase = hasPhrase
        if !hasPhrase { phraseMode = false; phraseRequest = nil; phraseSpan = nil; phraseDetection = nil }
        if phraseMode {
            meaningsButton?.isHidden = true
            let span = phraseSpan ?? PhraseEditing.visibleSpan(from: current, limit: OnlinePhraseTranslation.maximumLength)
            if let span {
                showPhraseTargets(span, context: current, status: phraseRequest == nil ? nil : "Translating…")
            } else {
                showHint(DeviceText.text("Select the text you want to translate."))
            }
            return
        }
        let type = textDocumentProxy.keyboardType ?? .default
        // Devanagari, Thai, Korean and Bengali have no capitals: Shift is the second layer, never turned on at a sentence start.
        let sentenceCase = preferences.autoCapitals && !KeyboardAppearance.secondLayerShift(currentAlphabet) && ![UIKeyboardType.emailAddress, .URL, .numberPad, .decimalPad, .phonePad, .asciiCapableNumberPad].contains(type)
        // Pinyin is typed in lower case; zhuyin has no case.
        let nextShift = !KeyboardAppearance.composing(currentAlphabet) && (caps || (manualShift ?? (sentenceCase && AMKCore.sentenceStart(before))))
        if !deleting && nextShift != shift { shift = nextShift; updateKeyCase() }
        // Hanzi have no spaces: the word is the Chinese word just picked; otherwise the worker finds the longest
        // known word ending the run (the dictionary is only read on its worker).
        let run = AMKCore.prefix(before)
        let picked = !accepted.isEmpty && HanText.hasHan(accepted) && run.hasSuffix(accepted) ? accepted : nil
        let prefix = picked ?? run
        let adjacent = AMKCore.wordAtCursor(before: before, after: after)
        let editingWord = after.first.map(AMKCore.isLetter) ?? false
        let enabled = preferences.languages
        let conversationalPhrase = prefix.isEmpty && before.contains(where: \.isWhitespace)
            ? ConversationLexicon.completedPhraseFromCore(before: before, enabled: enabled) : ""
        let target = selected.isEmpty ? (editingWord ? adjacent : !conversationalPhrase.isEmpty ? conversationalPhrase : prefix.isEmpty ? AMKCore.lastWord(before) : prefix) : selected.trimmingCharacters(in: .whitespacesAndNewlines)
        let complete = editingWord || !selected.isEmpty || prefix.isEmpty || (!accepted.isEmpty && prefix == accepted)
        let translate = preferences.translations && complete && !target.isEmpty
        let personal = preferences.personal
        let layout = preferences.letterLayout
        let personalWord = personal.contains { language in language.words.contains { AMKCore.fold($0.word) == AMKCore.fold(prefix) } }
        let preferred = target == preferredWord ? preferredLanguage : nil
        let custom = preferences.customMeaning(target), alreadySaved = preferences.contains(target)
        if !before.hasSuffix(automaticSpaceBefore) || after != automaticSpaceAfter { automaticSpaceBefore = "" }
        let lockedSense = before.hasSuffix(senseBefore) && after == senseAfter ? retainedSense : nil
        if lockedSense == nil { retainedSense = nil }
        let previousWord = meaningWord
        meaningWord = target
        if target != previousWord { meaningIndex = 0; detectedSource = nil; updateSpeaker() }
        if !translate || target != previousWord { meaningsButton?.isHidden = true }
        if translate && (target != previousWord || strip.arrangedSubviews.isEmpty) {
            let fallback = conversation.starterMeanings(target, enabled: enabled, preferred: preferred).map { sense, source in
                OfflineDictionary.Meaning(id: sense.id, source: source, english: sense.definition ?? sense.concept, words: sense.terms, languages: [source])
            }
            if !fallback.isEmpty { showTranslations(fallback, original: target, fallback: preferred, allowMachine: false) }
        }
        if prefix.isEmpty && target.isEmpty { showHint(""); updateSpeaker(); return }
        // Owner, 11 Dec 2026: typing the next word, the bar still showed the previous word's translations until the new
        // lookup finished. A bar drawn for another word is cleared at once; one the new word continues stays.
        if KeyboardStrip.stale(shownFor: stripWord, now: translate ? target : prefix) { showHint(""); stripWord = nil }
        let store = dictionary
        let operation = BlockOperation(); pendingLookup = operation
        operation.addExecutionBlock { [weak self, weak operation] in
            guard let operation, !operation.isCancelled else { return }
            // The next keystroke cancels this lookup; the long stages then stop at once.
            store.stop = { [weak operation] in operation?.isCancelled ?? true }
            defer { store.stop = { false } }
            let lexicon = ConversationLexicon.load()
            try? store.open()
            guard !operation.isCancelled else { return }
            // P6 items 2 and 3: rank the sentence's language first; offer fixes for unrecognised words (never applied automatically).
            let detected = translate ? nil : store.detectLanguage(before, enabled: enabled)
            guard !operation.isCancelled else { return }
            let suggested = translate ? [] : store.suggestions(before, enabled: enabled, detected: detected)
            guard !operation.isCancelled else { return }
            let databaseCandidates = suggested + (translate ? [] : store.corrections(before, enabled: enabled, personalWord: personalWord, layout: layout, detected: detected))
            guard !operation.isCancelled else { return }
            let candidates = databaseCandidates + (translate ? [] : lexicon.starterSuggestions(before: before, enabled: enabled))
            let foldedPrefix = AMKCore.fold(prefix)
            let customCandidates = personal.flatMap { language in
                language.words.filter { !foldedPrefix.isEmpty && AMKCore.fold($0.word).hasPrefix(foldedPrefix) }.map { AMKCore.Candidate(word: AMKCore.caseLike($0.word, prefix), language: language.id, score: 2_000_000_000 - $0.word.count, personal: true) }
            }
            // Phrases appear only after the user has entered a matching multiword prefix.
            let phraseCandidates = before.contains(where: \.isWhitespace) ? lexicon.suggestions(before: before, enabled: enabled) : []
            var top = AMKCore.top(candidates + customCandidates + (translate ? [] : AMKCore.contractions(prefix, enabled: enabled)), prefix: prefix, limit: 40)
            for candidate in phraseCandidates where !top.contains(where: { $0.word == candidate.word }) { top.append(candidate) }
            let word = picked != nil || !HanText.hasHan(target) ? target : HanText.lastWord(target) { store.containsAny($0) }
            var meanings = translate ? store.translations(word, preferred: preferred, enabled: enabled, personal: custom?.1, before: before, after: after, retained: lockedSense) : []
            guard !operation.isCancelled else { return }
            if translate && meanings.isEmpty && custom == nil {
                meanings = lexicon.starterMeanings(word, enabled: enabled, preferred: preferred).map { sense, source in
                    OfflineDictionary.Meaning(id: sense.id, source: source, english: sense.definition ?? sense.concept, words: sense.terms, languages: [source])
                }
            }
            let unknown = (translate || top.isEmpty) && !word.isEmpty && store.available && !alreadySaved && !store.containsAny(word)
            let source = preferred ?? meanings.first?.source ?? ((translate || unknown) ? store.languageOf(word, enabled: enabled) : nil)
            guard !operation.isCancelled else { return }
            var readings: [String: String] = [:]
            if let source { let reading = store.reading(source, word); if !reading.isEmpty { readings[source + ":" + AMKCore.fold(word)] = reading } }
            for candidate in top where !candidate.reading.isEmpty { readings[candidate.language + ":" + AMKCore.fold(candidate.word)] = candidate.reading }
            for meaning in meanings { for (code, words) in meaning.words { for word in words { let reading = store.reading(code, word); if !reading.isEmpty { readings[code + ":" + AMKCore.fold(word)] = reading } } } }
            DispatchQueue.main.async { [weak self] in
                guard let self, !operation.isCancelled, ticket == self.generation, self.documentContext == current,
                      KeyboardDocumentIdentity.read(from: self.textDocumentProxy) == identity,
                      self.editor == nil, !self.showingDetails else { return }
                self.wordReadings = readings; self.detectedSource = source; self.updateSpeaker()
                if unknown && (translate || top.isEmpty) && meanings.isEmpty {
                    self.showTranslations([], original: word, fallback: source ?? enabled.first)
                } else if translate { self.showTranslations(meanings, original: word, fallback: source) }
                else { self.showSuggestions(top, prefix: prefix, context: current, identity: identity) }
            }
        }
        worker.async { operation.start() }
    }
    private func showHint(_ text: String) {
        strip.arrangedSubviews.forEach { $0.removeFromSuperview() }
        if !text.isEmpty { let label = UILabel(); label.text = text; label.textColor = stripColor; label.textAlignment = .center; label.numberOfLines = 0; label.font = .amk(12, limit: 1.5); strip.addArrangedSubview(label) }
    }
    private func markOrigin(_ b: UIButton, code: String, word: String) {
        if !word.isEmpty {
            let hold = UILongPressGestureRecognizer(target: self, action: #selector(originHeld(_:)))
            hold.name = code + "\n" + word; b.addGestureRecognizer(hold)
        }
    }
    @objc private func originHeld(_ gesture: UILongPressGestureRecognizer) {
        guard gesture.state == .began, let key = gesture.name, let split = key.firstIndex(of: "\n") else { return }
        let code = String(key[..<split]), word = String(key[key.index(after: split)...]); showOrigin(code, word)
    }
    private func detailHeading(_ entry: FavoriteWord, includeStar: Bool) -> UIView {
        let row = UIStackView(); row.alignment = .center; row.spacing = 8
        let word = UILabel(); word.text = entry.word; word.font = .boldSystemFont(ofSize: 18); word.textColor = stripColor; word.numberOfLines = 0
        word.accessibilityIdentifier = "amk-detail-word"; row.addArrangedSubview(word)
        if includeStar { row.addArrangedSubview(favoriteStar(entry)) }
        return row
    }
    private func favoriteStar(_ entry: FavoriteWord) -> UIButton {
        let star = button("", key: false) {}
        let savedPreferences = preferences, color = keyColor
        func update(_ star: UIButton) {
            let saved = savedPreferences.isFavorite(entry.word, language: entry.language)
            star.setImage(KeyboardAppearance.roundedStar(filled: saved), for: .normal)
            star.tintColor = color; star.accessibilityLabel = DeviceText.text(saved ? "Remove from favorites" : "Save to favorites")
            star.accessibilityValue = saved ? "Saved" : "Not saved"
        }
        update(star)
        star.accessibilityIdentifier = "amk-favorite-star"
        star.widthAnchor.constraint(equalToConstant: 48).isActive = true; star.heightAnchor.constraint(equalToConstant: 44).isActive = true
        star.addAction(UIAction { [weak star] _ in
            savedPreferences.toggleFavorite(entry); if let star { update(star) }
        }, for: .touchUpInside)
        detailStar = star
        return star
    }
    /// Pivoted chips shown since the keyboard loaded, per "source>target" pair. Local only (D1).
    private var pivotCounts: [String: Int] = [:]
    private let pivotLog = Logger(subsystem: "amk.keyboard", category: "pivot")
    private func countPivot(_ source: String, _ target: String) {
        pivotCounts[source + ">" + target, default: 0] += 1
        let summary = pivotCounts.sorted { $0.key < $1.key }.map { "\($0.key)=\($0.value)" }.joined(separator: " ")
        pivotLog.debug("via English: \(summary, privacy: .public)") // language codes and counts only, no words
    }
    /// English-pivot words are shown like direct ones, with no "via English" label (P6 item 8).
    private func labelWord(_ button: UIButton, code: String, word: String) {
        let foreground = stripColor
        let title = NSMutableAttributedString(string: wordLabel(code, word), attributes: [.font: UIFont.amk(15, weight: .semibold, limit: 1.5), .foregroundColor: foreground])
        title.append(NSAttributedString(string: "\n" + preferences.sourceName(code), attributes: [.font: UIFont.amk(11, limit: 1.5), .foregroundColor: foreground]))
        button.titleLabel?.adjustsFontSizeToFitWidth = false
        button.titleLabel?.lineBreakMode = .byTruncatingTail
        button.setAttributedTitle(title, for: .normal)
        button.accessibilityLabel = wordLabel(code, word) + ", " + preferences.sourceName(code)
    }
    private func showOrigin(_ code: String, _ word: String, onlyMeanings: Bool = false, meanings existing: [OfflineDictionary.Meaning]? = nil) {
        queuedRefresh?.cancel(); pendingLookup?.cancel(); generation += 1; let ticket = generation
        let enabled = preferences.languages, context = documentContext
        worker.async { [weak self] in
            guard let self else { return }; try? self.dictionary.open()
            let meanings = existing ?? self.dictionary.translations(word, preferred: code, enabled: enabled, personal: nil)
            let origins = self.dictionary.origins(code, word)
            // v7 name origins, kept in their own cache so they never mix with the word's origins.
            let names = OriginEditions.showNames(word, commonOrigins: !origins.isEmpty) ? self.dictionary.nameOrigins(code, word) : []
            DispatchQueue.main.async { [weak self] in
                guard let self, self.generation == ticket, self.documentContext == context, self.editor == nil else { return }
                self.wordOrigins.removeAll(keepingCapacity: true); self.wordOrigins[self.originKey(code, word)] = origins
                self.wordNames.removeAll(keepingCapacity: true); self.wordNames[self.originKey(code, word)] = names
                self.showMeaningChoices(meanings, word: word, code: code, onlyMeanings: onlyMeanings)
            }
        }
    }
    private func makeStripRow() -> UIStackView {
        stripUsesGoogle = false; updateAttribution()
        let scroll = UIScrollView()
        scroll.showsHorizontalScrollIndicator = false
        scroll.contentInsetAdjustmentBehavior = .never
        scroll.backgroundColor = background
        if #available(iOS 26.0, *) {
            // This short strip has no overlapping toolbar. Keep every label sharp up to the edges.
            for edge in [scroll.topEdgeEffect, scroll.bottomEdgeEffect, scroll.leftEdgeEffect, scroll.rightEdgeEffect] {
                edge.isHidden = true
            }
        }
        let row = UIStackView()
        row.translatesAutoresizingMaskIntoConstraints = false
        scroll.addSubview(row)
        NSLayoutConstraint.activate([
            row.leadingAnchor.constraint(equalTo: scroll.contentLayoutGuide.leadingAnchor),
            row.trailingAnchor.constraint(equalTo: scroll.contentLayoutGuide.trailingAnchor),
            row.topAnchor.constraint(equalTo: scroll.contentLayoutGuide.topAnchor),
            row.bottomAnchor.constraint(equalTo: scroll.contentLayoutGuide.bottomAnchor),
            row.heightAnchor.constraint(equalTo: scroll.frameLayoutGuide.heightAnchor)
        ])
        strip.addArrangedSubview(scroll)
        return row
    }
    private func showSuggestions(_ candidates: [AMKCore.Candidate], prefix: String, context: LookupContext, identity: UUID?) {
        showHint("")
        stripWord = prefix
        guard !candidates.isEmpty else { return }
        let row = makeStripRow()
        for candidate in candidates {
            let b = button(wordLabel(candidate.language, candidate.word), key: false) { [weak self] in
                guard let self, self.documentContext == context,
                      KeyboardDocumentIdentity.read(from: self.textDocumentProxy) == identity else { return }
                self.acceptSuggestion(candidate, prefix: prefix)
            }
            labelWord(b, code: candidate.language, word: candidate.word)
            b.accessibilityIdentifier = "amk-suggestion-" + candidate.word.lowercased(); b.widthAnchor.constraint(equalToConstant: max(110, view.bounds.width / 3)).isActive = true; markOrigin(b, code: candidate.language, word: candidate.word); row.addArrangedSubview(b)
        }
    }
    private func showTranslations(_ meanings: [OfflineDictionary.Meaning], original: String, fallback: String?, allowMachine: Bool = true) {
        stripWord = original
        let context = documentContext
        let identity = KeyboardDocumentIdentity.read(from: textDocumentProxy)
        inspectedMeanings = meanings
        meaningsButton?.isHidden = meanings.isEmpty
        showHint(""); let meaning = meanings.isEmpty ? nil : meanings[meaningIndex % meanings.count]
        let source = meaning?.source ?? fallback ?? ""
        let row = makeStripRow()
        let first = button(wordLabel(source, original), key: false) { [weak self] in
            guard let self else { return }
            // Tapping the word whose panel is open closes it; a different word switches the panel.
            if self.showingDetails, self.inspectedCode == source, AMKCore.fold(self.inspectedWord) == AMKCore.fold(original) { _ = self.closeDetails(); return }
            self.showOrigin(source, original, meanings: meanings.isEmpty ? nil : meanings)
        }
        labelWord(first, code: source, word: original)
        first.accessibilityIdentifier = "amk-original-word"; markOrigin(first, code: source, word: original); first.widthAnchor.constraint(equalToConstant: max(100, min(150, view.bounds.width / 3))).isActive = true; row.addArrangedSubview(first)
        if conversation.requiresContext(source, original) {
            let note = UILabel(); note.text = DeviceText.text("This word needs sentence context"); note.textColor = stripColor; note.numberOfLines = 0; note.widthAnchor.constraint(equalToConstant: 220).isActive = true; row.addArrangedSubview(note); return
        }
        for code in preferences.languages where code != source {
            let cacheKey = source + ":" + original + ":" + code
            let value = meaning?.words[code]?.first ?? machineWords[cacheKey]
            let choose: (String) -> Void = { [weak self] equivalent in
                guard let self, self.documentContext == context,
                      KeyboardDocumentIdentity.read(from: self.textDocumentProxy) == identity else { return }
                self.chooseTranslation(original, value: equivalent, code: code, sense: meaning?.id)
            }
            let b = button(wordLabel(code, value ?? "—"), key: false) { if let value { choose(value) } }
            labelWord(b, code: code, word: value ?? "—")
            // The English channel stays observable to developers, never shown: a local per-pair count in the debug log.
            if value != nil && meaning?.words[code]?.first == value && meaning?.viaEnglish.contains(code) == true { countPivot(meaning?.source ?? "?", code) }
            if let value { markOrigin(b, code: code, word: value) }
            if value != nil && meaning?.words[code]?.first == nil { stripUsesGoogle = true; updateAttribution() }
            b.accessibilityIdentifier = "amk-translation-" + code; b.accessibilityValue = value
            if let value {
                var actions = (meaning?.words[code] ?? []).map { equivalent in
                    UIAction(title: equivalent) { _ in choose(equivalent) }
                }
                actions.append(UIAction(title: DeviceText.text("Meanings and etymology")) { [weak self] _ in self?.showOrigin(code, value) })
                b.menu = UIMenu(children: actions)
            }
            let canRequest = allowMachine && !showingDetails && value == nil && !source.isEmpty
            if canRequest {
                b.addAction(UIAction { [weak self, weak b] _ in
                    guard let self, let b, self.documentContext == context,
                          KeyboardDocumentIdentity.read(from: self.textDocumentProxy) == identity,
                          self.machinePending.insert(cacheKey).inserted else { return }
                    b.isEnabled = false
                    KeyboardTranslation.request(original, source: source, target: code) { [weak self, weak b] translated in
                        guard let self else { return }
                        self.machinePending.remove(cacheKey)
                        b?.isEnabled = true
                        guard self.documentContext == context, KeyboardDocumentIdentity.read(from: self.textDocumentProxy) == identity,
                              self.meaningWord == original, !self.showingDetails, !self.phraseMode else { return }
                        // Owner, 3 Dec 2026: an unchanged echo of the word is no translation.
                        guard let translated = MachineTranslation.usable(original: original, input: original, result: translated) else {
                            b?.accessibilityValue = DeviceText.text("Translation unavailable")
                            if source == "sa" || code == "sa" { self.showHint(DeviceText.text(Devanagari.onDeviceMessage)) }
                            return
                        }
                        if self.machineWords.count >= 64 { self.machineWords.removeAll() }
                        self.machineWords[cacheKey] = translated
                        self.showTranslations(meanings, original: original, fallback: fallback)
                    }
                }, for: .touchUpInside)
            }
            b.isEnabled = value != nil || canRequest; b.widthAnchor.constraint(equalToConstant: max(100, min(150, view.bounds.width / 3))).isActive = true; row.addArrangedSubview(b)
        }
    }
    private func chooseTranslation(_ original: String, value: String, code: String, sense: String?) {
        if showingDetails { explore(value, code: code); return }
        replace(original, with: value, language: code, sense: sense)
    }
    @discardableResult
    private func replace(_ original: String, with value: String, language: String, sense: String? = nil) -> Bool {
        guard let before = textDocumentProxy.documentContextBeforeInput,
              let edit = AMKCore.replacement(before: before, selected: textDocumentProxy.selectedText ?? "", after: textDocumentProxy.documentContextAfterInput ?? "", expected: original, value: caps ? value.uppercased(with: Locale(identifier: language == "tr" ? "tr" : "en_US_POSIX")) : value, sentenceCase: preferences.autoCapitals && ![UIKeyboardType.emailAddress, .URL].contains(textDocumentProxy.keyboardType ?? .default), preserveCase: false, language: language) else { refresh(); return false }
        let following = String((textDocumentProxy.documentContextAfterInput ?? "").dropFirst(edit.deleteAfter))
        let context = edit.selection ? before : String(before.dropLast(edit.deleteCharacters))
        let replaced = edit.selection ? (textDocumentProxy.selectedText ?? "") : String(before.suffix(edit.deleteCharacters)) + String((textDocumentProxy.documentContextAfterInput ?? "").prefix(edit.deleteAfter))
        let ownedSpace = !automaticSpaceBefore.isEmpty && before.hasSuffix(automaticSpaceBefore) && following == automaticSpaceAfter
        clearEditing()
        if !edit.selection {
            if edit.deleteAfter > 0 { textDocumentProxy.adjustTextPosition(byCharacterOffset: edit.deleteAfter) }
            for _ in 0..<(edit.deleteCharacters + edit.deleteAfter) { textDocumentProxy.deleteBackward() }
        }
        manualShift = nil; textDocumentProxy.insertText(edit.text); accepted = AMKCore.lastWord(edit.text); preferredWord = accepted; preferredLanguage = language
        editMemory.remember(context: context, after: following, inserted: edit.text, original: replaced); undoHistory.push(.word(editMemory, composing: false)); RatePrompt.record(success: true); phraseUndo = nil; setPhraseControlsHidden(true)
        rememberSense(sense)
        if ownedSpace && edit.text.hasSuffix(" ") { automaticSpaceBefore = String((context + edit.text).suffix(128)); automaticSpaceAfter = following }
        refresh()
        return true
    }
    private func acceptSuggestion(_ candidate: AMKCore.Candidate, prefix: String) {
        guard let before = textDocumentProxy.documentContextBeforeInput else { return }
        let after = textDocumentProxy.documentContextAfterInput ?? ""
        let expected = candidate.reading.isEmpty && candidate.word.contains(" ") ? conversation.phrasePrefix(before: before, word: candidate.word) : prefix
        let type = textDocumentProxy.keyboardType ?? .default
        let prose = ![UIKeyboardType.emailAddress, .URL, .numberPad, .decimalPad, .phonePad, .asciiCapableNumberPad].contains(type) && !candidate.language.hasPrefix("zh") && !candidate.language.hasPrefix("ja")
        let context = String(before.dropLast(expected.count))
        let word = preferences.autoCapitals && prose && AMKCore.sentenceStart(context) ? AMKCore.caseLike(candidate.word, "A", language: candidate.language) : candidate.word
        guard let plan = SuggestionEditing.plan(before: before, selected: textDocumentProxy.selectedText ?? "", after: after, expected: expected, word: word, prose: prose) else { refresh(); return }
        clearEditing()
        // Move over one existing space before replacing the prefix and separator.
        if plan.consumeSpace { textDocumentProxy.adjustTextPosition(byCharacterOffset: 1) }
        for _ in 0..<(plan.deleteBefore + (plan.consumeSpace ? 1 : 0)) { textDocumentProxy.deleteBackward() }
        textDocumentProxy.insertText(plan.text)
        let following = plan.consumeSpace ? String(after.dropFirst()) : after
        editMemory.remember(context: context, after: following, inserted: plan.text, original: expected + (plan.consumeSpace ? " " : "")); undoHistory.push(.word(editMemory, composing: false)); RatePrompt.record(success: true); phraseUndo = nil; setPhraseControlsHidden(true)
        if plan.automaticSpace { automaticSpaceBefore = String((context + plan.text).suffix(128)); automaticSpaceAfter = following }
        manualShift = nil; accepted = word; preferredWord = word; preferredLanguage = candidate.language; refresh()
    }
    private func clearEditing() {
        editMemory.clear(); chineseUndo = false; undoExpiry?.cancel(); undoExpiry = nil
        automaticSpaceBefore = ""; automaticSpaceAfter = ""
        retainedSense = nil; senseBefore = ""; senseAfter = ""; updateWordArrow(restore: false)
    }
    private func rememberSense(_ id: String?) {
        retainedSense = id; senseBefore = textDocumentProxy.documentContextBeforeInput ?? ""; senseAfter = textDocumentProxy.documentContextAfterInput ?? ""
    }
    /// The arrow shows while there is a step to undo (UndoHistory); `restore` is kept for older call sites.
    /// Owner, 15 Dec 2026: "the arrow back should just be a ctrl+z sometimes it just erases everything". It only undoes
    /// the keyboard's own steps; it never erases words (the rc45 word-by-word erasing is gone). iOS gives keyboards no
    /// access to the app's own undo, so with nothing to undo the arrow hides.
    private func updateWordArrow(restore: Bool) {
        undoButton?.isHidden = undoHistory.isEmpty
        if case .phrase = undoHistory.peek { undoButton?.accessibilityLabel = DeviceText.text("Restore original phrase") }
        else { undoButton?.accessibilityLabel = DeviceText.text("Restore original word") }
    }
    /// The history lasts while the text around the cursor is exactly what the newest step left (UndoHistory).
    private func updateUndo() {
        let before = textDocumentProxy.documentContextBeforeInput ?? "", after = textDocumentProxy.documentContextAfterInput ?? "", selected = textDocumentProxy.selectedText ?? ""
        let context = documentContext
        undoHistory.check { step in
            switch step {
            case .phrase(let undo): return self.validPhrase(undo, in: context)
            case .word(let memory, _): return memory.matches(before: before, after: after, selected: selected)
            }
        }
        updateWordArrow(restore: false)
    }
    /// Owner, rc44: like Ctrl+Z, each tap undoes the newest step; the one before it becomes the next.
    private func undoLatest() {
        guard let step = undoHistory.pop() else { updateWordArrow(restore: false); return }
        switch step {
        case .phrase(let undo): restorePhrase(undo)
        case .word(let memory, let composing): undoEdit(memory, composing: composing)
        }
        updateWordArrow(restore: false)
    }
    private func undoEdit(_ memory: EditingState, composing: Bool) {
        guard memory.matches(before: textDocumentProxy.documentContextBeforeInput ?? "", after: textDocumentProxy.documentContextAfterInput ?? "", selected: textDocumentProxy.selectedText ?? "") else { undoHistory.clear(); clearEditing(); return }
        let original = memory.restore, count = memory.deleteCount, chinese = composing && chineseAlphabet
        for _ in 0..<count { textDocumentProxy.deleteBackward() }
        // A Chinese pick comes back as composing pinyin or zhuyin, with its candidates on the strip.
        if chinese { chineseBuffer = original; mark(original) } else { textDocumentProxy.insertText(original) }
        clearEditing(); accepted = ""; preferredWord = ""; preferredLanguage = nil; manualShift = nil; refresh()
    }
    private func showSettings(section: Int = 0, personalWords: Bool = false, appearanceDraft: [String] = [], editingPaletteID: String? = nil) {
        editor = nil; paletteNameCommit = nil; paletteNameCancel = nil; showingDetails = true; resetLayout(); height?.constant = compact ? 350 : 500
        view.backgroundColor = background
        let header = UIStackView(); header.alignment = .center; header.spacing = 12
        let title = UILabel(); title.text = "AMK · " + DeviceText.text("Setup"); title.font = .boldSystemFont(ofSize: 19); title.textColor = stripColor
        header.addArrangedSubview(title)
        let back = UIButton(type: .system); back.setTitle(DeviceText.text("Back to keyboard"), for: .normal)
        back.setImage(KeyboardAppearance.hieroglyph("back"), for: .normal); back.tintColor = iconColor
        back.accessibilityIdentifier = "amk-setup-done"; back.titleLabel?.font = .boldSystemFont(ofSize: 15)
        back.addAction(UIAction { [weak self] _ in
            if personalWords { self?.showSettings(section: 2) }
            else { self?.preferences.reload(); self?.buildKeyboard() }
        }, for: .touchUpInside)
        header.addArrangedSubview(back); header.heightAnchor.constraint(greaterThanOrEqualToConstant: 44).isActive = true
        stack.addArrangedSubview(header)
        let sections = UISegmentedControl(items: ["Languages", "Appearance", "Favorites"].map(DeviceText.text))
        sections.accessibilityIdentifier = "amk-setup-sections"; sections.selectedSegmentIndex = section < 3 ? section : UISegmentedControl.noSegment
        sections.addAction(UIAction { [weak self, weak sections] _ in
            guard let index = sections?.selectedSegmentIndex, index >= 0 else { return }; self?.showSettings(section: index)
        }, for: .valueChanged)
        stack.addArrangedSubview(sections)
        // AMK Plus sits directly under the three sections, in the same control style. Section 3 is status only:
        // no prices, no alerts (extensions can't present them) and no attempt to open the containing app.
        let plusSection = UISegmentedControl(items: ["AMK Plus"])
        plusSection.accessibilityIdentifier = "amk-setup-plus"
        plusSection.selectedSegmentIndex = section == 3 ? 0 : UISegmentedControl.noSegment
        plusSection.addAction(UIAction { [weak self] _ in self?.showSettings(section: 3) }, for: .valueChanged)
        // Owner decision (28 Nov 2026): the row shows only once this month's free cloud phrases are used up, or with a purchase.
        if CloudSession.plusVisible(preferences) { stack.addArrangedSubview(plusSection) }
        let scroll = UIScrollView(), body = UIStackView(); scroll.accessibilityIdentifier = "amk-setup-content"
        body.axis = .vertical; body.spacing = section == 2 ? 4 : 12; body.translatesAutoresizingMaskIntoConstraints = false; scroll.addSubview(body); stack.addArrangedSubview(scroll)
        NSLayoutConstraint.activate([
            body.leadingAnchor.constraint(equalTo: scroll.contentLayoutGuide.leadingAnchor, constant: 12), body.trailingAnchor.constraint(equalTo: scroll.contentLayoutGuide.trailingAnchor, constant: -12),
            body.topAnchor.constraint(equalTo: scroll.contentLayoutGuide.topAnchor, constant: 12), body.bottomAnchor.constraint(equalTo: scroll.contentLayoutGuide.bottomAnchor, constant: -12),
            body.widthAnchor.constraint(equalTo: scroll.frameLayoutGuide.widthAnchor, constant: -24)
        ])
        if section < 2 {
            let child: UIViewController = section == 0 ? KeyboardSettingsController(embedded: true)
                : KeyboardColorController(embedded: true, compact: true, draft: appearanceDraft, editingPaletteID: editingPaletteID)
            if let colors = child as? KeyboardColorController {
                colors.previewChanged = { [weak self] editor, palette in
                    guard let self else { return }
                    self.view.backgroundColor = palette[0]
                    let foreground = KeyboardAppearance.readableForeground(palette[1], on: palette[0])
                    KeyboardAppearance.styleEmbedded(self.stack, foreground: foreground, excluding: editor)
                }
                colors.editPaletteName = { [weak self] name, draft, editingID, commit in
                    guard let self else { return }
                    self.paletteNameCommit = commit
                    self.paletteNameCancel = { [weak self] in self?.showSettings(section: 1, appearanceDraft: draft, editingPaletteID: editingID) }
                    self.editor = [name]; self.editorIndex = 0; self.buildEditor()
                }
            }
            addChild(child); body.addArrangedSubview(child.view); child.didMove(toParent: self)
        } else if section == 3 {
            preferences.reload()
            let lines = CloudSession.keyboardStatus(
                tier: preferences.cloudTier, remaining: preferences.cloudRemaining,
                reset: CloudSession.resetLabel(preferences.cloudResetOn),
                allowsOnline: preferences.allowsOnlineTranslation && hasFullAccess, localize: DeviceText.text)
            for (index, line) in lines.enumerated() {
                let label = UILabel(); label.text = line; label.numberOfLines = 0
                label.font = index == 0 ? .amk(16, weight: .bold, limit: 1.5) : .amk(15, limit: 1.5)
                label.accessibilityIdentifier = "amk-plus-status-\(index)"
                body.addArrangedSubview(label)
            }
        } else if !personalWords {
            // Owner, 28 Nov 2026: "Your words" inside Favorites opens the user's own words.
            let add = button("Your words", key: false) { [weak self] in self?.showSettings(section: 2, personalWords: true) }
            add.heightAnchor.constraint(greaterThanOrEqualToConstant: 44).isActive = true; body.addArrangedSubview(add)
            for favorite in preferences.favorites {
                let item = button(favorite.word + " · " + favorite.language.uppercased(), key: false) { [weak self] in self?.showOrigin(favorite.language, favorite.word) }
                item.heightAnchor.constraint(greaterThanOrEqualToConstant: 40).isActive = true; body.addArrangedSubview(item)
            }
        } else {
            back.setTitle(DeviceText.text("Favorites"), for: .normal)
            let add = button("+ " + DeviceText.text("Add new word"), key: false) { [weak self] in self?.openEditor(word: "") }
            add.heightAnchor.constraint(greaterThanOrEqualToConstant: 44).isActive = true; body.addArrangedSubview(add)
            for word in preferences.personalWords {
                let row = UIStackView(); row.alignment = .center; row.spacing = 12
                let label = UILabel(); label.text = (word.english.isEmpty ? word.word : word.word + " · " + word.english) + (word.learned == true ? " · " + DeviceText.text("learned") : "")
                label.numberOfLines = 0; row.addArrangedSubview(label)
                let remove = UIButton(type: .system); remove.setTitle(DeviceText.text("Delete"), for: .normal)
                remove.accessibilityLabel = DeviceText.text("Delete") + " " + word.word
                remove.addAction(UIAction { [weak self] _ in
                    self?.preferences.removePersonalWord(word.word)
                    self?.showSettings(section: 2, personalWords: true)
                }, for: .touchUpInside)
                row.addArrangedSubview(remove); body.addArrangedSubview(row)
            }
        }
        if section != 1 {
            KeyboardAppearance.styleEmbedded(stack, foreground: KeyboardAppearance.readableForeground(stripColor, on: background))
        }
    }
    private func readPhraseSpan(_ context: LookupContext, identity: UUID?, limit: Int = OnlinePhraseTranslation.maximumLength) -> PhraseEditing.Span? {
        guard documentContext == context, KeyboardDocumentIdentity.read(from: textDocumentProxy) == identity else { return nil }
        scanningPhrase = true
        defer { scanningPhrase = false }
        return PhraseEditing.readSpan(from: context, limit: limit) { offset in
            guard KeyboardDocumentIdentity.read(from: textDocumentProxy) == identity else { return nil }
            if offset != 0 { textDocumentProxy.adjustTextPosition(byCharacterOffset: offset) }
            guard KeyboardDocumentIdentity.read(from: textDocumentProxy) == identity else { return nil }
            return documentContext
        }
    }
    private func detectedPhraseLanguage(_ phrase: String) -> String? {
        if let phraseDetection, phraseDetection.text == phrase { return phraseDetection.language }
        let language = identifiedLanguage(phrase)
        phraseDetection = (phrase, language)
        return language
    }
    /// Owner, 1 Dec 2026: Chinese phrases didn't translate. The recognizer says "zh-Hans"/"zh-Hant", which became
    /// "zh" (no AMK language), so the Owl took the phrase for the keyboard's language. The recognizer's script is
    /// kept; Hanzi it doesn't name go to the Chinese (or, with kana, Japanese) language that is on.
    private func identifiedLanguage(_ text: String) -> String? {
        let enabled = preferences.languages
        let recognized = KeyboardTranslation.sourceLanguage(of: text).flatMap { identifier in
            HanText.recognized(identifier, enabled: enabled, available: AMKCore.availableLanguages)
        }
        return HanText.hasHan(text) && !(recognized.map { $0.hasPrefix("zh") || $0.hasPrefix("ja") } ?? false)
            ? HanText.language(text, enabled: enabled) { _, _ in nil } ?? recognized : recognized
    }
    private func showPhraseTargets(_ span: PhraseEditing.Span, context: LookupContext, status: String? = nil) {
        let phrase = span.text
        showHint("")
        let enabled = preferences.languages
        let reviewed = ConversationLexicon.reviewedPhraseFromCore(phrase)
        let override = phraseSourceOverride.flatMap { $0.context == context ? $0.language : nil }
        let previous = phraseResult.flatMap { $0.context == context ? $0.language : nil }
        let identifiedSource = override ?? previous ?? reviewed?.source
            ?? detectedPhraseLanguage(phrase)
        // Owner, 1 Dec 2026: with two languages on, an unsure detection takes the phrase as the keyboard's language.
        let direct = OwlTargets.direct(enabled, detected: identifiedSource, keyboard: DeviceText.language)
        let source = identifiedSource.flatMap { enabled.contains($0) ? $0 : nil } ?? direct?.source ?? enabled.first ?? "en"
        if phraseVariants[source]?.text != phrase { phraseVariants = [source: (phrase, false)] }
        let sortedLanguages = AMKCore.languagesByDisplayName(enabled)
        let targets = OwlTargets.order(sortedLanguages, source: source, uses: OwlTargets.parse(UserDefaults.standard.string(forKey: "owl-target-uses")))
        let scrolls = OwlTargets.scrolls(targets.count)
        var autoControl: UIButton?
        let message = status ?? (targets.isEmpty ? "Enable another language in AMK." : nil)
        let identity = KeyboardDocumentIdentity.read(from: textDocumentProxy)

        let from = UIButton(type: .system)
        from.setTitle(OwlTargets.label(source), for: .normal)
        from.titleLabel?.font = .boldSystemFont(ofSize: 17)
        from.tintColor = stripColor
        from.accessibilityIdentifier = "amk-phrase-source"
        from.accessibilityLabel = DeviceText.text("Source language")
        from.accessibilityValue = AMKCore.languageDisplayName(source)
        from.showsMenuAsPrimaryAction = true
        from.menu = UIMenu(children: sortedLanguages.map { code in
            let name = AMKCore.languageDisplayName(code)
            return UIAction(title: name, state: code == source ? .on : .off) { [weak self] _ in
                guard let self, self.phraseMode, self.phraseRequest == nil, self.documentContext == context,
                      KeyboardDocumentIdentity.read(from: self.textDocumentProxy) == identity else { return }
                self.phraseSourceOverride = (context, code)
                self.phraseVariants = [code: (phrase, false)]
                self.showPhraseTargets(span, context: context)
            }
        })
        from.isEnabled = phraseRequest == nil
        let languages = UIStackView(arrangedSubviews: [from])
        languages.distribution = scrolls ? .fill : .fillEqually
        if scrolls { from.widthAnchor.constraint(equalToConstant: 56).isActive = true }
        languages.heightAnchor.constraint(equalToConstant: compact ? 22 : 26).isActive = true
        for code in targets {
            let retained = phraseVariants[code]
            let localTranslation = retained?.text ?? (reviewed?.source == source ? reviewed?.terms[code] : nil)
            let control = button(code.uppercased(), key: false) { [weak self] in
                guard let self, self.phraseMode, self.phraseRequest == nil, self.documentContext == context,
                      KeyboardDocumentIdentity.read(from: self.textDocumentProxy) == identity else { return }
                let onlineCode = localTranslation == nil ? self.onlinePhraseCode(for: span, context: context, sanskrit: source == "sa" || code == "sa") : nil
                guard localTranslation != nil || onlineCode != nil else { return }
                UserDefaults.standard.set(OwlTargets.used(UserDefaults.standard.string(forKey: "owl-target-uses"), code: code), forKey: "owl-target-uses")
                guard let full = self.readPhraseSpan(context, identity: identity) else {
                    self.showHint(DeviceText.text("Select the text you want to translate.")); return
                }
                self.phraseSpan = full
                guard full == span else {
                    // A truncated window can identify the wrong source or match a shorter reviewed phrase.
                    self.showPhraseTargets(full, context: context)
                    return
                }
                if let localTranslation {
                    self.replacePhrase(span, with: localTranslation, target: code, context: context, identity: identity, online: retained?.online ?? false)
                } else if let onlineCode {
                    self.requestOnlinePhrase(span, source: source, target: code, context: context,
                                            identity: identity, code: onlineCode)
                }
            }
            // Owner, 1 Dec 2026: abbreviations only (简/繁 for Chinese), readable at 20 languages; VoiceOver reads the name.
            control.setTitle(OwlTargets.label(code), for: .normal)
            control.titleLabel?.numberOfLines = 1; control.titleLabel?.textAlignment = .center
            control.titleLabel?.font = .systemFont(ofSize: 15)
            if scrolls { control.widthAnchor.constraint(equalToConstant: 60).isActive = true }
            if direct?.target == code, direct?.source == source { autoControl = control }
            control.accessibilityIdentifier = "amk-phrase-" + code
            let language = AMKCore.languageName(code)
            control.accessibilityLabel = localTranslation == nil ? DeviceText.text("Translate with Google") + " · " + language : language
            control.isEnabled = phraseRequest == nil
            languages.addArrangedSubview(control)
        }
        let panel = UIStackView(); panel.axis = .vertical
        if scrolls {
            let scroller = UIScrollView(); scroller.showsHorizontalScrollIndicator = false
            languages.translatesAutoresizingMaskIntoConstraints = false; scroller.addSubview(languages)
            NSLayoutConstraint.activate([
                languages.leadingAnchor.constraint(equalTo: scroller.contentLayoutGuide.leadingAnchor),
                languages.trailingAnchor.constraint(equalTo: scroller.contentLayoutGuide.trailingAnchor),
                languages.topAnchor.constraint(equalTo: scroller.contentLayoutGuide.topAnchor),
                languages.bottomAnchor.constraint(equalTo: scroller.contentLayoutGuide.bottomAnchor),
                languages.heightAnchor.constraint(equalTo: scroller.frameLayoutGuide.heightAnchor),
                scroller.heightAnchor.constraint(equalToConstant: compact ? 22 : 26)
            ])
            panel.addArrangedSubview(scroller)
        } else {
            panel.addArrangedSubview(languages)
        }
        if let message {
            let label = UILabel()
            label.accessibilityIdentifier = "amk-phrase-status"
            label.text = DeviceText.text(message); label.textColor = stripColor
            label.font = .systemFont(ofSize: compact ? 10 : 11); label.adjustsFontSizeToFitWidth = true; label.minimumScaleFactor = 0.7
            // Two lines so the limit message (reset date, offline note, AMK Plus) isn't cut off; the strip's height is unchanged.
            label.numberOfLines = 2; label.lineBreakMode = .byTruncatingTail
            panel.addArrangedSubview(label)
        } else {
            panel.addArrangedSubview(UIView())
        }
        strip.addArrangedSubview(panel)
        // With two languages on, the Owl translates straight away, once per phrase.
        if let autoControl, message == nil, phraseRequest == nil, autoTranslated != context {
            autoTranslated = context
            DispatchQueue.main.async { autoControl.sendActions(for: .touchUpInside) }
        }
    }
    private var autoTranslated: LookupContext?
    private func onlinePhraseCode(for span: PhraseEditing.Span, context: LookupContext, sanskrit: Bool = false) -> String? {
        let message: String
        if OnlinePhraseTranslation.endpoint == nil {
            message = "Online translation is unavailable in this build."
        } else if !hasFullAccess {
            message = "Allow Full Access to translate online."
        } else if !EgressPolicy.fieldAllowed(textDocumentProxy) {
            // D1: never from password, email, web-address, number or personal-data fields.
            message = "Online translation is off in this field."
        } else {
            preferences.reload()
            let code = preferences.onlinePhraseCode
            if !preferences.allowsOnlineTranslation {
                // On-device translation has no Sanskrit (owner, 1 Dec 2026): say so by name.
                message = sanskrit ? Devanagari.onDeviceMessage : "Allow online translation in AMK."
            } else if OnlinePhraseTranslation.hasCredential(code) {
                return code
            } else {
                message = "Open AMK to set up online translation."
            }
        }
        showPhraseTargets(span, context: context, status: message)
        return nil
    }
    private func requestOnlinePhrase(_ span: PhraseEditing.Span, source: String, target: String, context: LookupContext, identity: UUID?, code: String) {
        let request = UUID()
        phraseRequest = request
        recordOwlStage("requesting translation", source: source, target: target)
        showPhraseTargets(span, context: context, status: "Translating…")
        phraseTask = Task { [weak self] in
            let result: Result<String, Error>
            do { result = .success(try await OnlinePhraseTranslation.translate(span.text, source: source, target: target, code: code)) }
            catch { result = .failure(error) }
            guard let self, !Task.isCancelled, self.phraseRequest == request else { return }
            self.phraseRequest = nil
            guard self.phraseMode, self.documentContext == context,
                  KeyboardDocumentIdentity.read(from: self.textDocumentProxy) == identity else { self.refresh(); return }
            switch result {
            case let .success(translation):
                if span != PhraseEditing.visibleSpan(from: context, limit: OnlinePhraseTranslation.maximumLength),
                   self.readPhraseSpan(context, identity: identity) != span {
                    self.phraseSpan = nil
                    self.showHint(DeviceText.text("Select the text you want to translate."))
                    return
                }
                self.replacePhrase(span, with: translation, target: target, context: context, identity: identity, online: true)
            case let .failure(error):
                let message: String
                switch error as? OnlinePhraseTranslation.Failure {
                case .invalidCode?:
                    self.preferences.invalidateTrialCode(code)
                    message = "Open AMK to set up online translation."
                case .tooLong?: message = "Select a shorter phrase."
                case .rateLimited?: message = "Translation limit reached. Try again later."
                case let .monthlyLimit(reset)?:
                    let day = DateFormatter()
                    day.timeZone = TimeZone(secondsFromGMT: 0)
                    day.setLocalizedDateFormatFromTemplate("MMMd")
                    self.preferences.reload()
                    // Reset date, offline still works, where to get AMK Plus. No prices in the keyboard.
                    message = CloudSession.limitMessage(tier: self.preferences.cloudTier, reset: day.string(from: reset), localize: DeviceText.text)
                default: message = "Online translation unavailable. Tap to retry."
                }
                self.showPhraseTargets(span, context: context, status: message)
            }
        }
    }

    private func recordOwlStage(_ stage: String, source: String? = nil, target: String) {
        let event = [stage, source, target].compactMap { $0 }.joined(separator: " ")
        phraseLog.info("Owl operation: \(event, privacy: .public)")
        if let marker = phraseMarker { try? Data(event.utf8).write(to: marker, options: .atomic) }
    }

    private func clearOwlStage() {
        if let marker = phraseMarker { try? FileManager.default.removeItem(at: marker) }
    }

    private func replacePhrase(_ span: PhraseEditing.Span, with translation: String, target: String,
                               context: LookupContext, identity: UUID?, online: Bool = false) {
        guard documentContext == context, KeyboardDocumentIdentity.read(from: textDocumentProxy) == identity else { return }
        let wholeField = context.selection.isEmpty && !span.partial
        // rc44: each translation is its own undo step, restoring the text just before it.
        let originalDraft = span.text
        // A sentence inside a long note keeps the spaces or line break that followed it.
        let trailing = span.partial ? String(span.text.reversed().prefix(while: \.isWhitespace).reversed()) : ""
        let inserted = trailing.isEmpty || translation.last?.isWhitespace == true ? translation : translation + trailing
        recordOwlStage("replacing draft", target: target)
        defer { clearOwlStage() }
        if !span.afterCursor.isEmpty {
            scanningPhrase = true
            defer { scanningPhrase = false }
            let offset = span.afterCursor.utf16.count
            textDocumentProxy.adjustTextPosition(byCharacterOffset: offset)
            let end = documentContext
            guard KeyboardDocumentIdentity.read(from: textDocumentProxy) == identity else { return }
            guard end.after.isEmpty || span.partial, end.selection.isEmpty, !end.before.isEmpty,
                  span.text.hasSuffix(end.before) || end.before.hasSuffix(span.text) else {
                if end != context { textDocumentProxy.adjustTextPosition(byCharacterOffset: -offset) }
                return
            }
        }
        clearEditing()
        if wholeField || span.partial { for _ in span.text { textDocumentProxy.deleteBackward() } }
        textDocumentProxy.insertText(inserted)
        phraseSpan = nil
        phraseSourceOverride = nil
        phraseVariants[target] = (translation, online)
        phraseSpokenLanguage = target
        let updatedContext = documentContext
        phraseResult = (updatedContext, target, online)
        phraseUndo = originalDraft == inserted ? nil : PhraseUndo(
            original: originalDraft, translation: inserted, context: updatedContext,
            document: KeyboardDocumentIdentity.read(from: textDocumentProxy), wholeField: wholeField
        )
        if let phraseUndo { undoHistory.push(.phrase(phraseUndo)) }
        RatePrompt.record(success: true)
        accepted = ""; refresh()
    }

    private func activePhraseUndo(in context: LookupContext) -> PhraseUndo? {
        guard let phraseUndo, validPhrase(phraseUndo, in: context) else { return nil }
        return phraseUndo
    }
    private func validPhrase(_ phraseUndo: PhraseUndo, in context: LookupContext) -> Bool {
        guard phraseUndo.context == context, context.selection.isEmpty,
              !context.before.isEmpty,
              context.before.hasSuffix(phraseUndo.translation)
                || (phraseUndo.wholeField && phraseUndo.translation.hasSuffix(context.before)),
              KeyboardDocumentIdentity.read(from: textDocumentProxy) == phraseUndo.document else { return false }
        return true
    }

    private func restoreOriginalPhrase() {
        guard let undo = activePhraseUndo(in: documentContext) else { refresh(); return }
        restorePhrase(undo)
    }
    private func restorePhrase(_ undo: PhraseUndo) {
        guard validPhrase(undo, in: documentContext) else { undoHistory.clear(); refresh(); return }
        if undo.wholeField {
            let limit = max(OnlinePhraseTranslation.maximumLength, undo.translation.unicodeScalars.count)
            guard let span = readPhraseSpan(undo.context, identity: undo.document, limit: limit),
                  span.text == undo.translation, span.afterCursor.isEmpty else { refresh(); return }
        }
        clearPhraseState()
        clearEditing()
        for _ in undo.translation { textDocumentProxy.deleteBackward() }
        textDocumentProxy.insertText(undo.original)
        accepted = ""; preferredWord = ""; preferredLanguage = nil; manualShift = nil
        refresh()
    }

    private func clearPhraseState() {
        phraseRequest = nil
        phraseSpan = nil
        phraseDetection = nil
        phraseUndo = nil
        phraseResult = nil
        phraseVariants.removeAll()
        phraseSourceOverride = nil
        setPhraseControlsHidden(true)
    }

    private func openEditor(word: String) {
        editor = [word, ""]; editorIndex = 0; buildEditor()
    }
    private func buildEditor() {
        let namingPalette = paletteNameCommit != nil
        resetLayout(); height?.constant = namingPalette ? typingHeight : (compact ? 330 : 450); editorButtons = []
        strip = UIStackView(); strip.heightAnchor.constraint(equalToConstant: 1).isActive = true
        for index in (editor ?? []).indices {
            let b = button("", key: false) { [weak self] in self?.editorIndex = index; self?.updateEditorButtons() }
            if namingPalette {
                b.titleLabel?.font = .systemFont(ofSize: KeyboardColorController.paletteNameFontSize)
                b.titleLabel?.numberOfLines = 1
                b.titleLabel?.adjustsFontSizeToFitWidth = false
                b.titleLabel?.lineBreakMode = .byTruncatingTail
                b.accessibilityIdentifier = "amk-palette-name"
            }
            b.heightAnchor.constraint(equalToConstant: namingPalette && compact ? 28 : 34).isActive = true
            editorButtons.append(b); stack.addArrangedSubview(b)
        }
        let actions = UIStackView()
        let save = button("Save", key: false) { [weak self] in self?.saveEditor() }
        let cancel = button("Cancel", key: false) { [weak self] in self?.cancelEditor() }
        actions.distribution = .fillEqually; actions.spacing = 8
        for control in [save, cancel] { control.backgroundColor = keyColor; actions.addArrangedSubview(control) }
        actions.heightAnchor.constraint(equalToConstant: namingPalette && compact ? 30 : 36).isActive = true
        stack.addArrangedSubview(actions)
        addKeyRows()
        if !namingPalette || !compact { stack.addArrangedSubview(UIView()) }
        updateEditorButtons()
    }
    private func updateEditorButtons() {
        guard let editor else { return }
        let titles = paletteNameCommit == nil ? ["Word: ", "English meaning (optional): "] : ["Name"]
        for (index, b) in editorButtons.enumerated() {
            b.setTitle((editorIndex == index ? "› " : "") + DeviceText.text(titles[index]) + " " + editor[index], for: .normal)
        }
    }
    private func cancelEditor() {
        if let paletteNameCancel { paletteNameCancel() }
        else { showSettings(section: 2, personalWords: true) }
    }
    private func saveEditor() {
        guard let editor else { return }
        let values = editor.map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
        guard let first = values.first, !first.isEmpty else { return }
        if let commit = paletteNameCommit {
            commit(first); preferences.reload(); showSettings(section: 1)
        } else {
            preferences.savePersonalWord(word: first, english: values[1])
            showSettings(section: 2, personalWords: true)
        }
    }
}
