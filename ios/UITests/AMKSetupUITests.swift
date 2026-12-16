import XCTest
import UIKit

final class AMKSetupUITests: XCTestCase {
    /// The field's text, trimmed, once it equals `expected` or after `timeout` (polls; no fixed sleep).
    private func settledText(_ input: XCUIElement, _ expected: String, timeout: TimeInterval) -> String? {
        let trimmed = { (input.value as? String)?.trimmingCharacters(in: .whitespacesAndNewlines) }
        let deadline = Date().addingTimeInterval(timeout)
        while trimmed() != expected && Date() < deadline { RunLoop.current.run(until: Date().addingTimeInterval(0.1)) }
        return trimmed()
    }
    /// True once `element`'s accessibility label equals `label` (polls up to `timeout`).
    private func waitForLabel(_ element: XCUIElement, _ label: String, timeout: TimeInterval = 5) -> Bool {
        let expectation = XCTNSPredicateExpectation(predicate: NSPredicate(format: "exists == true AND label == %@", label), object: element)
        return XCTWaiter.wait(for: [expectation], timeout: timeout) == .completed
    }
    /// True once `element`'s accessibility value equals `value` (polls up to `timeout`).
    private func waitForValue(_ element: XCUIElement, _ value: String, timeout: TimeInterval = 5) -> Bool {
        let expectation = XCTNSPredicateExpectation(predicate: NSPredicate(format: "value == %@", value), object: element)
        return XCTWaiter.wait(for: [expectation], timeout: timeout) == .completed
    }
    /// Tap a translation chip until the field shows `expected`. A chip belongs to the document context it was built
    /// for and ignores taps once the host's context has moved on (accepting a suggestion updates the proxy a moment
    /// later and the row is rebuilt then). Build 86 tapped the stale row: "Hello" stayed. Retap only while unchanged.
    private func pickTranslation(_ chip: XCUIElement, in input: XCUIElement, from original: String, expect expected: String) -> String? {
        for _ in 0..<4 {
            XCTAssertTrue(chip.waitForExistence(timeout: 10)); chip.tap()
            let now = settledText(input, expected, timeout: 3)
            if now != original { return now }
        }
        return settledText(input, expected, timeout: 0)
    }
    // Sample the rendered title, including any system scroll-edge effect.
    // Accessibility labels are still present when the system blurs visible text.
    private func assertReadableStripTitle(_ button: XCUIElement) throws {
        let screenshot = button.screenshot()
        let attachment = XCTAttachment(screenshot: screenshot)
        attachment.name = "AMK rendered suggestion title"
        attachment.lifetime = .keepAlways
        add(attachment)

        let image = try XCTUnwrap(screenshot.image.cgImage)
        let bounds = CGRect(x: 0, y: 0, width: CGFloat(image.width), height: CGFloat(image.height))
        let titleBounds = CGRect(x: bounds.width * 0.12, y: bounds.height * 0.10,
                                 width: bounds.width * 0.76, height: bounds.height * 0.45).integral
        let title = try XCTUnwrap(image.cropping(to: titleBounds))
        let gray = try XCTUnwrap(CGColorSpace(name: CGColorSpace.linearGray))
        var pixels = [UInt8](repeating: 0, count: title.width * title.height)
        try pixels.withUnsafeMutableBytes { bytes in
            let context = try XCTUnwrap(CGContext(data: bytes.baseAddress,
                width: title.width, height: title.height, bitsPerComponent: 8,
                bytesPerRow: title.width, space: gray, bitmapInfo: CGImageAlphaInfo.none.rawValue))
            context.draw(title, in: CGRect(origin: .zero, size: titleBounds.size))
        }
        pixels.sort()
        // The median is the flat button surface. Require visible text strokes in
        // at least 1% of the crop, allowing either dark or light lettering.
        let background = Double(pixels[pixels.count / 2]) / 255 + 0.05
        let dark = Double(pixels[pixels.count / 100]) / 255 + 0.05
        let light = Double(pixels[pixels.count - 1 - pixels.count / 100]) / 255 + 0.05
        XCTAssertGreaterThanOrEqual(max(background / dark, light / background), 3.0,
                                    "The rendered suggestion title must remain legible on its surface")
    }

    func testAMKExtensionCanBeSelectedAndTypeWithoutFullAccess() throws {
        continueAfterFailure = false
        let app = XCUIApplication(); app.launchArguments = ["--keyboard-test"]; app.launch()
        let settings = XCUIApplication(bundleIdentifier: "com.apple.Preferences")
        settings.launch()
        let general = settings.staticTexts["General"]
        for _ in 0..<4 { if general.waitForExistence(timeout: 2) { break }; settings.swipeUp() }
        XCTAssertTrue(general.exists, settings.debugDescription); general.tap()
        let keyboard = settings.staticTexts["Keyboard"]
        if !keyboard.exists { settings.swipeUp() }
        XCTAssertTrue(keyboard.waitForExistence(timeout: 10), settings.debugDescription); keyboard.tap()
        let keyboards = settings.buttons["KEYBOARDS"]
        XCTAssertTrue(keyboards.waitForExistence(timeout: 10), settings.debugDescription); keyboards.tap()
        let addKeyboard = settings.buttons["AddNewKeyboard"]
        XCTAssertTrue(addKeyboard.waitForExistence(timeout: 10), settings.debugDescription); addKeyboard.tap()
        let amk = settings.staticTexts["AMK"].firstMatch
        XCTAssertTrue(amk.waitForExistence(timeout: 10), settings.debugDescription); amk.tap()

        app.terminate()
        app.launch()
        let open = app.buttons["Test input"]
        XCTAssertTrue(open.waitForExistence(timeout: 10)); open.tap()
        let input = app.textViews["keyboard-test-input"]
        if !input.waitForExistence(timeout: 5), open.isHittable { open.tap() }
        XCTAssertTrue(input.waitForExistence(timeout: 10), app.debugDescription); input.tap()
        let amkH = app.buttons["amk-key-h"]
        // Cycle the system globe: a broad "AMK" query also matches the
        // containing app's navigation Back button, not the keyboard picker.
        for _ in 0..<4 {
            // Fresh simulators show Apple's slide-to-type introduction over
            // the keyboard; dismiss it before attempting the system globe.
            let typingTip = app.staticTexts["Speed up your typing by sliding your finger across the letters to compose a word."]
            if typingTip.exists { app.buttons["Continue"].tap() }
            if amkH.waitForExistence(timeout: 5) { break }
            let globe = app.buttons["Next keyboard"]
            XCTAssertTrue(globe.waitForExistence(timeout: 5), app.debugDescription)
            globe.tap()
        }
        let selected = XCTAttachment(screenshot: app.screenshot())
        selected.name = "Keyboard after system globe selection"
        selected.lifetime = .keepAlways; add(selected)
        XCTAssertTrue(amkH.waitForExistence(timeout: 15),
                      "AMK extension keys must appear; the Apple keyboard is not sufficient. " + app.debugDescription)
        let space = app.buttons["amk-key-space"], comma = app.buttons["amk-key-,"], enter = app.buttons["amk-key-↵"]
        XCTAssertEqual(space.label, "Space")
        XCTAssertGreaterThan(space.frame.width, input.frame.width * 0.43)
        XCTAssertLessThan(space.frame.maxX, enter.frame.minX)
        XCTAssertFalse(comma.exists)
        XCTAssertLessThanOrEqual(enter.frame.maxY - space.frame.maxY, 1)
        XCTAssertGreaterThan(enter.frame.width, app.buttons["amk-key-☺"].frame.width)
        XCTAssertGreaterThan(app.buttons["amk-key-⌫"].frame.width, app.buttons["amk-key-m"].frame.width)
        XCTAssertFalse(app.buttons["amk-key-."].exists)
        let e = app.buttons["amk-key-e"]
        let origin = e.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5))
        // E variants start with base e, é; drag to the second slot above the key.
        origin.press(forDuration: 0.7, thenDragTo: origin.withOffset(CGVector(dx: -38, dy: -30)))
        XCTAssertEqual((input.value as? String)?.lowercased(), "é", "Slide from E to its accent and release must insert exactly one accented letter")
        app.buttons["amk-key-⌫"].tap()
        let gap = app.buttons["amk-key-h"].coordinate(withNormalizedOffset: CGVector(dx: 1, dy: 0.5)).withOffset(CGVector(dx: 1, dy: 0))
        gap.tap()
        XCTAssertEqual((input.value as? String)?.lowercased(), "h", "A tap just outside H must reach the nearest key")
        app.buttons["amk-key-⌫"].tap()
        space.tap(); space.tap()
        XCTAssertEqual(input.value as? String, "  ", "Each space touch must insert exactly once")
        app.buttons["amk-key-⌫"].tap(); app.buttons["amk-key-⌫"].tap()
        for letter in ["i", "space", "t", "e", "s", "t", "space", "a", "g", "a", "i", "n"] {
            app.buttons["amk-key-" + letter].tap()
        }
        XCTAssertEqual((input.value as? String)?.lowercased(), "i test again", "Typing across spaces must preserve every word boundary")
        for _ in "i test again" { app.buttons["amk-key-⌫"].tap() }
        app.buttons["amk-key-n"].tap()
        let no = app.buttons["amk-suggestion-no"]
        XCTAssertTrue(no.waitForExistence(timeout: 5), "A single n must offer a common word, without waiting for downloads")
        XCTAssertFalse(app.buttons["amk-suggestion-nichts zu danken"].exists)
        app.buttons["amk-key-⌫"].tap()
        XCTAssertLessThanOrEqual(input.frame.maxX - app.buttons["amk-setup"].frame.maxX, 12)
        app.buttons["amk-setup"].tap()
        let setupDone = app.buttons["amk-setup-done"]
        XCTAssertTrue(setupDone.waitForExistence(timeout: 5))
        XCTAssertTrue(app.segmentedControls["amk-setup-sections"].buttons["Appearance"].isSelected)
        app.segmentedControls["amk-setup-sections"].buttons["Languages"].tap()
        let setupScroll = app.scrollViews["amk-setup-content"]
        // Setup sorts by language name. Follow the visible list while scrolling down.
        for code in ["fr", "de", "es"] {
            let toggle = app.switches["language-" + code]
            // A partially clipped switch can be hittable while its centre is
            // outside the scroll viewport. Bring the whole control into view.
            // With 19 languages a swipe can fling past a row: drag a bounded
            // distance, towards the row, without momentum.
            for _ in 0..<24 {
                if toggle.isHittable && setupScroll.frame.insetBy(dx: 0, dy: 8).contains(toggle.frame) { break }
                let down = toggle.frame.midY > setupScroll.frame.midY
                let from = setupScroll.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: down ? 0.7 : 0.3))
                let to = setupScroll.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: down ? 0.35 : 0.65))
                from.press(forDuration: 0.05, thenDragTo: to, withVelocity: .slow, thenHoldForDuration: 0.3)
            }
            XCTAssertTrue(toggle.isHittable && setupScroll.frame.contains(toggle.frame), "The \(code) switch must be fully reachable in Setup")
            let enabled = XCTNSPredicateExpectation(predicate: NSPredicate(format: "value == %@", "1"), object: toggle)
            if toggle.value as? String != "1" {
                let frame = toggle.frame
                let origin = setupScroll.frame.origin
                setupScroll.coordinate(withNormalizedOffset: .zero)
                    .withOffset(CGVector(dx: frame.midX - origin.x, dy: frame.midY - origin.y)).tap()
            }
            if XCTWaiter.wait(for: [enabled], timeout: 2) != .completed {
                // A swipe on the switch also exercises its native on gesture.
                toggle.swipeRight(velocity: .slow)
            }
            let confirmed = XCTNSPredicateExpectation(predicate: NSPredicate(format: "value == %@", "1"), object: toggle)
            XCTAssertEqual(XCTWaiter.wait(for: [confirmed], timeout: 5), .completed, "Enabling \(code) must update its switch: " + app.debugDescription)
        }
        XCTAssertTrue(setupDone.isHittable, "Back to keyboard must stay visible after scrolling")
        setupDone.tap()
        amkH.tap(); app.buttons["amk-key-e"].tap(); app.buttons["amk-key-l"].tap()
        XCTAssertEqual((input.value as? String)?.lowercased(), "hel")
        XCTAssertTrue(app.buttons["amk-suggestion-hello"].waitForExistence(timeout: 15), "Bundled suggestions must appear without downloads or Full Access")
        let firstSuggestion = app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH %@", "amk-suggestion-")).firstMatch
        XCTAssertTrue(firstSuggestion.isHittable)
        try assertReadableStripTitle(firstSuggestion)
        app.buttons["amk-suggestion-hello"].tap()
        XCTAssertTrue(app.buttons["amk-original-word"].waitForExistence(timeout: 10), "Accepting a suggestion must show the completed word")
        try assertReadableStripTitle(app.buttons["amk-original-word"])
        let spanish = app.buttons["amk-translation-es"]
        let french = app.buttons["amk-translation-fr"]
        let hasSpanish = spanish.waitForExistence(timeout: 10)
        if !hasSpanish { print("Translation row diagnostic:\n" + app.debugDescription) }
        XCTAssertTrue(hasSpanish); XCTAssertTrue(spanish.isEnabled)
        XCTAssertEqual((spanish.value as? String)?.lowercased(), "hola")
        XCTAssertTrue(french.exists); XCTAssertTrue(french.isEnabled)
        XCTAssertEqual((french.value as? String)?.lowercased(), "bonjour")
        let translations = XCTAttachment(screenshot: app.screenshot())
        translations.name = "AMK English Spanish French translations"; translations.lifetime = .keepAlways; add(translations)
        XCTAssertEqual(pickTranslation(spanish, in: input, from: "Hello", expect: "Hola"), "Hola")
        // The prior row remains visible while the dictionary worker prepares Hola.
        // Its old French action deliberately rejects the changed document context.
        let holaRow = XCTNSPredicateExpectation(predicate: NSPredicate(format: "label BEGINSWITH[c] %@", "Hola,"),
                                                object: app.buttons["amk-original-word"])
        XCTAssertEqual(XCTWaiter.wait(for: [holaRow], timeout: 15), .completed)
        XCTAssertEqual(pickTranslation(french, in: input, from: "Hola", expect: "Bonjour"), "Bonjour")
        app.buttons["amk-original-word"].tap()
        XCTAssertTrue(app.textViews["amk-meaning-0"].waitForExistence(timeout: 5), "Word tap must open meanings rather than leave a loading label")
        XCTAssertTrue(app.textViews["amk-word-origin"].exists)
        XCTAssertTrue(app.staticTexts["amk-detail-word"].exists)
        let star = app.buttons["amk-favorite-star"]
        XCTAssertTrue(star.exists)
        let prior = star.value as? String
        star.tap(); XCTAssertNotEqual(star.value as? String, prior)
        let toggle = app.buttons["amk-details-toggle"]
        XCTAssertTrue(toggle.exists)
        for _ in 0..<4 { toggle.tap(); XCTAssertTrue(app.textViews["amk-word-origin"].exists, "Repeated corner toggles must retain paired details") }
        let detail = XCTAttachment(screenshot: app.screenshot())
        detail.name = "AMK word etymology and favorite star"; detail.lifetime = .keepAlways; add(detail)
        star.tap(); XCTAssertEqual(star.value as? String, prior)
        XCTAssertFalse(app.staticTexts["Loading suggestions…"].exists)
        XCTAssertFalse(app.buttons["amk-details-done"].exists)
        star.coordinate(withNormalizedOffset: CGVector(dx: 0, dy: 0.5)).withOffset(CGVector(dx: -5, dy: 0)).tap()
        XCTAssertTrue(star.exists, "The star's 8-point margin must keep details open")
        app.staticTexts["amk-detail-word"].tap()
        XCTAssertTrue(app.buttons["amk-key-h"].waitForExistence(timeout: 5))
        XCTAssertFalse(star.exists)
        XCTAssertFalse(app.buttons["Undo"].exists)
        // rc49 (owner): no lion beside the owl on iOS; meanings open from the word itself.
        XCTAssertFalse(app.buttons["amk-meanings"].exists)
        // rc46 (owner): "keeping the owl always there and when the user clicks it when there are no phrases it does
        // nothing at all". A single word is not a phrase, so a tap on the Owl must not open phrase translation.
        let owl = app.buttons["amk-phrase-toggle"]
        XCTAssertTrue(owl.waitForExistence(timeout: 5), "The Owl is always shown on the typing keyboard")
        let singleWord = input.value as? String
        owl.tap()
        XCTAssertFalse(app.buttons["amk-phrase-source"].waitForExistence(timeout: 2), "A single word should not offer phrase translation")
        XCTAssertEqual(input.value as? String, singleWord, "A tap on the Owl with no phrase does nothing at all")
        app.buttons["amk-key-s"].tap()
        // The Owl no longer appears when a phrase becomes available (it is always there), so existence can't be the
        // wait: tap until phrase translation opens, in case the keyboard is still refreshing after the keystroke.
        let phraseSource = app.buttons["amk-phrase-source"]
        for _ in 0..<5 where !phraseSource.exists {
            owl.tap()
            if phraseSource.waitForExistence(timeout: 2) { break }
        }
        XCTAssertTrue(phraseSource.waitForExistence(timeout: 5))
        phraseSource.tap()
        let frenchSource = app.buttons["French"]
        XCTAssertTrue(frenchSource.waitForExistence(timeout: 5))
        frenchSource.tap()
        // Owner, rc42: the Owl's bar shows abbreviations ("FR"); VoiceOver reads the full name, which is what XCTest
        // sees as the source button's value (KeyboardViewController: from.accessibilityValue = languageDisplayName).
        XCTAssertTrue(waitForValue(phraseSource, "French"), String(describing: phraseSource.value))
        XCTAssertFalse(app.buttons["amk-phrase-fr"].exists)
        XCTAssertTrue(app.buttons["amk-phrase-es"].exists)
        XCTAssertTrue(app.buttons["amk-phrase-en"].exists)
        XCTAssertTrue(app.buttons["amk-phrase-de"].exists, "Owl should show the fourth selected language")
        XCTAssertFalse(app.buttons["amk-phrase-hu"].exists, "An unselected language should not appear as a phrase target")
        let draftBeforeTarget = input.value as? String
        app.buttons["amk-phrase-es"].tap()
        let phraseStatus = app.staticTexts["amk-phrase-status"]
        XCTAssertTrue(phraseStatus.waitForExistence(timeout: 5), "An unmatched phrase must report the offline state in the keyboard")
        XCTAssertTrue(["Allow Full Access to translate online.", "Online translation is unavailable in this build."].contains(phraseStatus.label),
                      phraseStatus.label)
        XCTAssertEqual(input.value as? String, draftBeforeTarget)
        XCTAssertTrue(amkH.isHittable, "AMK must keep its typing keys after a phrase target tap")
        app.buttons["amk-phrase-toggle"].tap()

        app.buttons["amk-key-⌫"].tap()
        XCTAssertTrue(app.buttons["amk-original-word"].waitForExistence(timeout: 5))
        // The word chip's second line is the source code ("FR", AMKPreferences.sourceName); wait for the rebuilt row.
        let frenchRow = XCTNSPredicateExpectation(predicate: NSPredicate(format: "label CONTAINS %@", "FR"), object: app.buttons["amk-original-word"])
        XCTAssertEqual(XCTWaiter.wait(for: [frenchRow], timeout: 5), .completed, app.buttons["amk-original-word"].label)
        for _ in 0..<(input.value as? String ?? "").count { app.buttons["amk-key-⌫"].tap() }
        for letter in ["g", "r", "a", "c", "i", "a", "s", "space"] { app.buttons["amk-key-" + letter].tap() }
        XCTAssertEqual((input.value as? String)?.trimmingCharacters(in: .whitespacesAndNewlines).lowercased(), "gracias")
        let expectedTranslations = [("en", "thank you"), ("fr", "merci")].map { code, value in
            XCTNSPredicateExpectation(predicate: NSPredicate(format: "value ==[c] %@", value),
                                      object: app.buttons["amk-translation-" + code])
        }
        XCTAssertEqual(XCTWaiter.wait(for: expectedTranslations, timeout: 15), .completed)
        let thanks = XCTAttachment(screenshot: app.screenshot()); thanks.name = "AMK gracias conversational translations"; thanks.lifetime = .keepAlways; add(thanks)
        for _ in 0..<(input.value as? String ?? "").count { app.buttons["amk-key-⌫"].tap() }
        for character in "me encanta la vida contigo " {
            app.buttons["amk-key-" + (character == " " ? "space" : String(character))].tap()
        }
        let contigo = XCTNSPredicateExpectation(predicate: NSPredicate(format: "value == %@", "with you"), object: app.buttons["amk-translation-en"])
        XCTAssertEqual(XCTWaiter.wait(for: [contigo], timeout: 8), .completed)
        let originalPhrase = (input.value as? String)?.trimmingCharacters(in: .whitespacesAndNewlines)
        // rc44 (owner): one arrow beside the eye, "amk-restore-word", undoes each step like Ctrl+Z (translations included).
        // Owner, 15 Dec 2026: it never erases words, so with nothing to undo it hides. The old "amk-restore-phrase" button
        // stays hidden.
        let restorePhrase = app.buttons["amk-restore-word"]
        XCTAssertFalse(app.buttons["amk-restore-phrase"].exists)
        XCTAssertFalse(restorePhrase.exists && restorePhrase.isHittable, "With nothing to undo, the arrow hides (it never erases words)")
        for _ in 0..<5 where !app.buttons["amk-phrase-en"].exists {
            owl.tap()
            if app.buttons["amk-phrase-en"].waitForExistence(timeout: 2) { break }
        }
        app.buttons["amk-phrase-en"].tap()
        XCTAssertEqual(settledText(input, "I love life with you", timeout: 5), "I love life with you")
        XCTAssertTrue(waitForLabel(restorePhrase, "Restore original phrase"))
        XCTAssertTrue(waitForValue(phraseSource, "English"))
        XCTAssertFalse(app.staticTexts["amk-online-phrase-result"].exists)
        XCTAssertTrue(app.buttons["amk-phrase-fr"].exists)
        XCTAssertFalse(app.buttons["amk-online-phrase-insert"].exists)
        XCTAssertLessThan(phraseSource.frame.minX, app.buttons["amk-phrase-es"].frame.minX)
        restorePhrase.tap()
        XCTAssertEqual(settledText(input, originalPhrase ?? "", timeout: 5), originalPhrase)
        XCTAssertFalse(restorePhrase.exists && restorePhrase.isHittable, "Once the translation is undone, nothing is left to undo")
        XCTAssertTrue(app.buttons["amk-phrase-en"].waitForExistence(timeout: 5)); app.buttons["amk-phrase-en"].tap()
        XCTAssertEqual(settledText(input, "I love life with you", timeout: 5), "I love life with you")
        app.buttons["amk-phrase-es"].tap()
        XCTAssertTrue(waitForValue(phraseSource, "Spanish"))
        XCTAssertTrue(app.buttons["amk-phrase-en"].exists)
        XCTAssertTrue(app.buttons["amk-phrase-fr"].exists)
        XCTAssertTrue(app.buttons["amk-phrase-de"].exists)
        XCTAssertFalse(app.buttons["amk-phrase-es"].exists)
        // rc44: each translation is its own undo step, so back in Spanish the arrow offers to restore the English.
        XCTAssertTrue(waitForLabel(restorePhrase, "Restore original phrase"))
        // P6 item 4: the number pad key appears only after 123, right after ABC, and the space bar makes room.
        XCTAssertFalse(app.buttons["amk-key-number-pad"].exists, "Letters layer has no number pad key")
        let letterSpaceWidth = app.buttons["amk-key-space"].frame.width
        app.buttons["amk-key-123"].tap()
        let keypad = app.buttons["amk-key-number-pad"]
        XCTAssertTrue(keypad.exists)
        let symbolsABC = app.buttons["amk-key-ABC"].frame, symbolsEmoji = app.buttons["amk-key-☺"].frame
        XCTAssertLessThan(symbolsABC.maxX, keypad.frame.minX)
        XCTAssertLessThan(keypad.frame.maxX, symbolsEmoji.minX)
        XCTAssertEqual(keypad.frame.midY, symbolsABC.midY, accuracy: 2)
        XCTAssertEqual(keypad.frame.width, symbolsABC.width, accuracy: 1)
        XCTAssertGreaterThanOrEqual(keypad.frame.height, 43.5, "Touch target stays about 44 pt tall")
        XCTAssertLessThan(app.buttons["amk-key-space"].frame.width, letterSpaceWidth)
        XCTAssertGreaterThan(app.buttons["amk-key-space"].frame.width, letterSpaceWidth * 0.6)
        XCTAssertTrue(app.buttons["amk-key-0"].exists, "The digit row keeps 0")
        keypad.tap()
        let eraseWidth = app.buttons["amk-key-⌫"].frame.width
        XCTAssertGreaterThan(eraseWidth, 0)
        XCTAssertEqual(eraseWidth, app.buttons["amk-key--"].frame.width, accuracy: 1)
        XCTAssertEqual(eraseWidth, app.buttons["amk-key-."].frame.width, accuracy: 1)
        let eight = app.buttons["amk-key-8"].frame
        let zero = app.buttons["amk-key-0"].frame
        let keypadComma = app.buttons["amk-key-,"].frame
        let keypadEnter = app.buttons["amk-key-↵"].frame
        XCTAssertEqual(zero.midX, eight.midX, accuracy: 1)
        XCTAssertEqual(zero.width, eight.width, accuracy: 1)
        XCTAssertEqual(keypadComma.midY, keypadEnter.midY, accuracy: 1)
        XCTAssertGreaterThan(keypadEnter.minX, keypadComma.maxX)
        XCTAssertLessThan(keypadEnter.minX - keypadComma.maxX, zero.width / 4)
        XCTAssertLessThan(keypadEnter.width, zero.width)
        app.buttons["amk-key-1"].tap()
        app.buttons["amk-key-0"].tap()
        XCTAssertTrue((input.value as? String)?.hasSuffix("10") == true)
        app.buttons["amk-key-123"].tap()
        XCTAssertTrue(keypad.exists)
        app.buttons["amk-key-1"].tap()
        XCTAssertTrue(app.buttons["amk-key-2"].exists, "Digits stay on 123")
        app.buttons["amk-key-."].tap()
        XCTAssertTrue(app.buttons["amk-key-h"].exists, "Punctuation returns to ABC")
        app.buttons["amk-key-☺"].tap()
        XCTAssertTrue(app.buttons["emoji-category-0"].waitForExistence(timeout: 5))
        // P6 item 5: AMK must stay the active keyboard after the emoji tap, within its memory budget.
        let grid = app.collectionViews["amk-emoji-grid"]
        let footprint = NSPredicate(format: "value BEGINSWITH 'footprint'")
        expectation(for: footprint, evaluatedWith: grid); waitForExpectations(timeout: 5)
        let summary = try XCTUnwrap(grid.value as? String)
        let footprintNote = XCTAttachment(string: summary); footprintNote.name = "AMK emoji footprint"; footprintNote.lifetime = .keepAlways; add(footprintNote)
        let added = try XCTUnwrap(summary.components(separatedBy: "+").last.flatMap { Double($0.replacingOccurrences(of: " MB", with: "")) })
        XCTAssertLessThan(added, 12, summary) // MemoryFootprint.emojiOpenBudgetMegabytes
        sleep(2)
        XCTAssertTrue(grid.exists && app.buttons["emoji-category-0"].exists, "AMK closed after opening emoji")
        XCTAssertFalse(app.buttons["amk-key-space"].exists)
        XCTAssertFalse(app.buttons["amk-key-↵"].exists)
        XCTAssertEqual(app.buttons["emoji-category-1"].label, "Faces")
        let abc = app.buttons["ABC"], categories = app.buttons["emoji-category-0"]
        XCTAssertLessThan(abc.frame.maxX, categories.frame.minX)
        XCTAssertEqual(abc.frame.midY, categories.frame.midY, accuracy: 2)
        app.buttons["emoji-category-1"].tap()
        let face = app.cells["amk-emoji-😀"].firstMatch
        XCTAssertTrue(face.waitForExistence(timeout: 5)); face.tap()
        app.buttons["ABC"].tap()
        app.buttons["amk-key-☺"].tap()
        XCTAssertTrue(app.buttons["emoji-category-0"].waitForExistence(timeout: 5))
        XCTAssertEqual(app.collectionViews["amk-emoji-grid"].cells.element(boundBy: 0).identifier, "amk-emoji-😀")
        let messageBeforeSearch = input.value as? String
        app.buttons["amk-emoji-search"].tap()
        for letter in ["r", "e", "d", "space", "h", "e", "a", "r", "t"] { app.buttons["amk-key-" + letter].tap() }
        XCTAssertEqual(app.buttons["amk-emoji-search"].value as? String, "red heart")
        XCTAssertEqual(input.value as? String, messageBeforeSearch, "Search text must stay inside AMK")
        app.buttons["amk-key-⌫"].tap()
        XCTAssertEqual(app.buttons["amk-emoji-search"].value as? String, "red hear")
        app.buttons["amk-key-t"].tap()
        let heart = app.cells["amk-emoji-❤️"].firstMatch
        for _ in 0..<8 { if heart.isHittable { break }; app.collectionViews["amk-emoji-grid"].swipeUp() }
        XCTAssertTrue(heart.isHittable); heart.tap()
        XCTAssertEqual(input.value as? String, (messageBeforeSearch ?? "") + "❤️")
        app.buttons["Cancel"].tap()
        app.buttons["ABC"].tap()
        app.buttons["amk-setup"].tap()
        app.segmentedControls["amk-setup-sections"].buttons["Appearance"].tap()
        let layouts = app.segmentedControls["keyboard-layouts"]
        XCTAssertTrue(layouts.exists)
        layouts.buttons["AZERTY"].tap()
        app.buttons["amk-setup-done"].tap()
        XCTAssertLessThan(app.buttons["amk-key-a"].frame.minY, app.buttons["amk-key-q"].frame.minY)
        app.buttons["amk-setup"].tap()
        app.segmentedControls["amk-setup-sections"].buttons["Appearance"].tap()
        app.segmentedControls["keyboard-layouts"].buttons["QWERTY"].tap()
        let slider = app.sliders["color-channel-0"]
        XCTAssertTrue(slider.waitForExistence(timeout: 5)); XCTAssertTrue(slider.isHittable)
        XCTAssertTrue(app.otherElements["keyboard-color-surface"].isHittable)
        XCTAssertTrue(app.buttons["amk-setup-done"].isHittable)
        let setup = XCTAttachment(screenshot: app.screenshot())
        setup.name = "AMK improved keyboard Setup appearance"; setup.lifetime = .keepAlways; add(setup)
        app.segmentedControls["amk-setup-sections"].buttons["Favorites"].tap()
        XCTAssertTrue(app.buttons["Your words"].exists)
        app.buttons["amk-setup-done"].tap()
        XCTAssertTrue(amkH.waitForExistence(timeout: 5))
        // Dismiss and reconnect the extension repeatedly while refresh work may
        // be queued. It must return as AMK and accept input after each transition.
        for _ in 0..<3 {
            app.navigationBars.buttons.firstMatch.tap()
            XCTAssertTrue(open.waitForExistence(timeout: 10)); open.tap()
            XCTAssertTrue(input.waitForExistence(timeout: 10)); input.tap()
            XCTAssertTrue(amkH.waitForExistence(timeout: 10), "AMK must survive re-entry")
            amkH.tap()
            XCTAssertTrue((input.value as? String)?.lowercased().hasSuffix("h") == true)
        }
        let screenshot = XCTAttachment(screenshot: app.screenshot())
        screenshot.name = "AMK actual keyboard extension"; screenshot.lifetime = .keepAlways; add(screenshot)
    }

    func testTypingTestPresentsAKeyboard() {
        continueAfterFailure = false
        let app = XCUIApplication(); app.launchArguments = ["--keyboard-test"]; app.launch()
        let open = app.buttons["Test input"]
        XCTAssertTrue(open.waitForExistence(timeout: 10)); open.tap()
        let input = app.textViews["keyboard-test-input"]
        XCTAssertTrue(input.waitForExistence(timeout: 5))
        // Exercise the normal user gesture instead of relying on automatic focus.
        input.tap()
        // The preceding installed-extension test leaves AMK selected.
        // Custom UIInputViews need not expose Apple's XCUI keyboard trait.
        if app.buttons["amk-key-h"].waitForExistence(timeout: 5) {
            for letter in ["h", "e", "l", "l", "o"] {
                app.buttons["amk-key-" + letter].tap()
            }
        } else {
            XCTAssertTrue(app.keyboards.firstMatch.waitForExistence(timeout: 10), app.debugDescription)
            input.typeText("Hello")
        }
        XCTAssertEqual(input.value as? String, "Hello")
    }
    func testSetupControlsAndColourEditorAreVisible() throws {
        continueAfterFailure = false
        let app = XCUIApplication(); app.launch()
        XCTAssertTrue(app.buttons["open-keyboard-settings"].waitForExistence(timeout: 10))
        let menu = XCTAttachment(screenshot: app.screenshot())
        menu.name = "AMK main menu with Egyptian eye"; menu.lifetime = .keepAlways; add(menu)
        XCTAssertFalse(app.buttons["Try your keyboard"].exists)
        XCTAssertFalse(app.buttons["Test input"].exists)
        let favorites = app.buttons["amk-open-favorites"]
        for _ in 0..<12 { if favorites.isHittable { break }; app.swipeUp() }
        XCTAssertTrue(favorites.isHittable, "Favorites must be reachable at the end of the menu")
        XCTAssertLessThan(favorites.frame.minY, app.buttons["Privacy and offline use"].frame.minY)
        favorites.tap()
        XCTAssertTrue(app.tables["amk-favorites-list"].waitForExistence(timeout: 5))
        app.navigationBars.buttons["AMK"].tap()
        for _ in 0..<12 { if app.buttons["open-keyboard-settings"].isHittable { break }; app.swipeDown() }
        // All 19 keyboard languages (AMKCore.availableLanguages), Hindi included since 3fc34da.
        XCTAssertEqual(app.switches.matching(NSPredicate(format: "identifier BEGINSWITH %@", "language-")).count, 19)
        XCTAssertTrue(app.switches["language-hi"].exists)
        let red = app.sliders["color-channel-0"]
        for _ in 0..<8 { if red.isHittable && app.frame.insetBy(dx: 0, dy: 90).contains(red.frame) { break }; app.swipeUp(velocity: .slow) }
        XCTAssertTrue(red.isHittable)
        XCTAssertTrue(app.buttons["color-0"].exists)
        XCTAssertTrue(app.buttons["color-1"].exists)
        XCTAssertTrue(app.buttons["color-2"].exists)
        let preview = app.otherElements["keyboard-color-surface"]
        XCTAssertTrue(preview.isHittable, "The RGB surface must remain visible while editing colour")
        let original = try XCTUnwrap(preview.value as? String)
        let surfaceRed = try XCTUnwrap(UInt8(String(original.prefix(2)), radix: 16))
        // Move well away from the current thumb, regardless of the saved palette.
        red.adjust(toNormalizedSliderPosition: surfaceRed < 128 ? 0.85 : 0.15)
        XCTAssertNotEqual(preview.value as? String, original)
        XCTAssertTrue(preview.isHittable)
        XCTAssertEqual(app.navigationBars.count, 1, "Colour selection must not present a new window")
        let screenshot = XCTAttachment(screenshot: app.screenshot()); screenshot.name = "AMK inline live colour preview"; screenshot.lifetime = .keepAlways; add(screenshot)
        app.buttons["Cancel"].tap()
        XCTAssertEqual(preview.value as? String, original)
        let brightness = app.sliders["color-brightness"]
        for _ in 0..<8 { if brightness.isHittable && app.frame.insetBy(dx: 0, dy: 90).contains(brightness.frame) { break }; app.swipeUp(velocity: .slow) }
        XCTAssertTrue(brightness.isHittable)
        func channels(_ value: String?) -> [Double] {
            let hex = (value ?? "").split(separator: "/").first.map(String.init) ?? "000000"
            let rgb = UInt32(hex, radix: 16) ?? 0
            return [16,8,0].map { Double((rgb >> $0) & 255) }
        }
        // Forest starts near 26% brightness. Establish a bright baseline so
        // 35% is a clear decrease regardless of the selected default palette.
        brightness.adjust(toNormalizedSliderPosition: 0.9)
        let bright = try XCTUnwrap(preview.value as? String)
        let base = channels(bright)
        XCTAssertGreaterThan(base[0], 90)
        brightness.adjust(toNormalizedSliderPosition: 0.35)
        XCTAssertNotEqual(preview.value as? String, bright)
        let dimmed = channels(preview.value as? String)
        XCTAssertGreaterThan(dimmed[0], 0)
        XCTAssertLessThan(dimmed[0], base[0])
        XCTAssertEqual(dimmed[1] / dimmed[0], base[1] / base[0], accuracy: 0.02)
        XCTAssertEqual(dimmed[2] / dimmed[0], base[2] / base[0], accuracy: 0.02)
        brightness.adjust(toNormalizedSliderPosition: 0)
        // Build 85: adjust(toNormalizedSliderPosition: 0) stopped near 17% (preview 2B2C24). Finish the way a person
        // reaches the end: hold the thumb and drag it past the track's left end; UISlider clamps to its minimum.
        if channels(preview.value as? String) != [0,0,0] {
            let percent = Double((brightness.value as? String ?? "").filter { $0.isNumber || $0 == "." }) ?? 50
            brightness.coordinate(withNormalizedOffset: CGVector(dx: min(1, max(0, percent / 100)), dy: 0.5))
                .press(forDuration: 0.3, thenDragTo: brightness.coordinate(withNormalizedOffset: CGVector(dx: -0.4, dy: 0.5)))
        }
        XCTAssertEqual(channels(preview.value as? String), [0,0,0])
        brightness.adjust(toNormalizedSliderPosition: 0.6)
        let restored = channels(preview.value as? String)
        XCTAssertGreaterThan(restored[0], 0)
        XCTAssertEqual(restored[1] / restored[0], base[1] / base[0], accuracy: 0.02)
        XCTAssertEqual(restored[2] / restored[0], base[2] / base[0], accuracy: 0.02)
        let lightness = XCTAttachment(screenshot: app.screenshot()); lightness.name = "AMK linked RGB brightness"; lightness.lifetime = .keepAlways; add(lightness)
        app.buttons["Cancel"].tap()
        XCTAssertEqual(preview.value as? String, original)
        for _ in 0..<8 { if red.isHittable && app.frame.insetBy(dx: 0, dy: 90).contains(red.frame) { break }; app.swipeDown(velocity: .slow) }
        red.adjust(toNormalizedSliderPosition: 0.65)
        let saved = preview.value as? String
        app.buttons["Save"].tap()
        let applyColors = app.buttons["Apply colors"]
        XCTAssertTrue(applyColors.waitForExistence(timeout: 5))
        applyColors.tap()
        XCTAssertFalse(app.alerts["Saved Themes"].exists)
        XCTAssertEqual(preview.value as? String, saved)
        app.buttons["Save"].tap()
        let saveAs = app.buttons["Save as"]
        XCTAssertTrue(saveAs.waitForExistence(timeout: 5))
        saveAs.tap()
        let naming = app.alerts["Saved Themes"]
        XCTAssertTrue(naming.waitForExistence(timeout: 5))
        let name = naming.textFields.firstMatch
        name.tap()
        name.typeText("Test palette")
        naming.buttons["Save"].tap()
        XCTAssertTrue(naming.waitForNonExistence(timeout: 5))
        app.terminate(); app.launch()
        for _ in 0..<8 { if app.sliders["color-channel-0"].isHittable { break }; app.swipeUp() }
        XCTAssertEqual(app.otherElements["keyboard-color-surface"].value as? String, saved)

        let paletteMenu = app.buttons["Saved Themes"]
        for _ in 0..<8 { if paletteMenu.isHittable { break }; app.swipeUp(velocity: .slow) }
        paletteMenu.tap()
        let porcelain = app.buttons["Porcelain"]
        XCTAssertTrue(porcelain.waitForExistence(timeout: 5))
        porcelain.tap()
        XCTAssertEqual(preview.value as? String, "FFFFFF/19283A/E8EFF7")
        XCTAssertFalse(app.alerts["Saved Themes"].exists)

        paletteMenu.tap()
        let manage = app.buttons["Manage saved themes"]
        XCTAssertTrue(manage.waitForExistence(timeout: 5)); manage.tap()
        let custom = app.buttons["Test palette"]
        XCTAssertTrue(custom.waitForExistence(timeout: 5)); custom.tap()
        let edit = app.buttons["Edit"]
        XCTAssertTrue(edit.waitForExistence(timeout: 5)); edit.tap()
        XCTAssertEqual(preview.value as? String, saved)
        for _ in 0..<8 { if red.isHittable && app.frame.insetBy(dx: 0, dy: 70).contains(red.frame) { break }; app.swipeDown(velocity: .slow) }
        red.adjust(toNormalizedSliderPosition: 0.40)
        let edited = preview.value as? String
        XCTAssertNotEqual(edited, saved)
        let saveEdit = app.buttons["Save"]
        for _ in 0..<8 { if saveEdit.isHittable { break }; app.swipeUp(velocity: .slow) }
        saveEdit.tap()
        XCTAssertEqual(paletteMenu.value as? String, "Test palette")
        XCTAssertEqual(preview.value as? String, edited)
        XCTAssertTrue(app.switches["keyboard-daily-theme"].exists)
    }
}
