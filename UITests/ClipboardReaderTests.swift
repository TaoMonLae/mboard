import XCTest

final class ClipboardReaderTests: XCTestCase {
    func testBurmesePassKeepsBlankLinesAndDoesNotChangeDraftDirection() async throws {
        guard let group = ProcessInfo.processInfo.environment["MBOARD_DICTATION_TEST_GROUP"] else {
            throw XCTSkip("Requires the simulator translation pack.")
        }
        let model = TranslationModel(root: URL(fileURLWithPath: group)
            .appendingPathComponent("Library/Application Support/Translation/English"))
        try XCTSkipUnless(model.installed, "Requires the simulator translation pack.")
        let translator = OfflineTranslator.shared
        let result = try await translator.translate("I will be there in ten minutes.\n\nPlease wait for me.",
                                                    directory: model.directory, target: .burmese)
        let paragraphs = result.components(separatedBy: "\n\n")
        XCTAssertEqual(paragraphs.count, 2)
        XCTAssertTrue(paragraphs.allSatisfy(TranslationTypography.containsMyanmar))
        let english = try await translator.translate("ဒီနေ့ ရုံးမသွားဘူး။", directory: model.directory)
        XCTAssertEqual(english, "I won't go to work today.")
    }

    #if targetEnvironment(simulator)
    @MainActor func testReadablePasteboardDeliversTextWithoutSecondAction() async throws {
        UIPasteboard.general.string = "Copied once"
        let read = ClipboardRead { true }
        read.start()
        for _ in 0..<50 where read.pending { try await Task.sleep(for: .milliseconds(50)) }
        XCTAssertEqual(read.phase, .text("Copied once"))
    }

    @MainActor func testPasteFallbackRechecksClipboardAfterPermissionAndWhileVisible() {
        let clipboard = UIPasteboard.general
        clipboard.string = "Copied text"
        var active = false
        let read = ClipboardRead { active }
        read.receive(nil)
        clipboard.items = []
        active = true
        read.resume()
        guard case .message = read.phase else { return XCTFail("Clipboard emptied during permission") }

        clipboard.string = "Restricted text"
        read.receive(nil)
        XCTAssertEqual(read.phase, .needsPaste)
        clipboard.image = UIImage(systemName: "star")
        read.refreshPasteAvailability()
        guard case .message = read.phase else { return XCTFail("Image must hide Paste") }

        clipboard.string = "Restricted text"
        read.receive(nil)
        XCTAssertEqual(read.phase, .needsPaste)
        read.pasted([])
        guard case .message = read.phase else { return XCTFail("Empty Paste must not loop") }
    }
    #endif

    @MainActor func testPasteDeliveredDuringPermissionSheetResumesOnce() {
        var active = false
        let read = ClipboardRead { active }
        read.receive("A copied message")
        XCTAssertTrue(read.pending)
        active = true
        read.resume()
        XCTAssertEqual(read.phase, .text("A copied message"))
        XCTAssertFalse(read.pending)
        read.resume()
        XCTAssertEqual(read.phase, .text("A copied message"))
    }

    @MainActor func testEmptyAndBlankPasteOfferInstructions() {
        let read = ClipboardRead { true }
        read.receive("")
        guard case .message = read.phase else { return XCTFail("Empty clipboard should only explain Copy") }
        read.receive("  ")
        guard case .message(let hint) = read.phase else { return XCTFail("Expected copy instructions") }
        XCTAssertTrue(hint.contains("Copy"))
        read.receive("Allowed")
        XCTAssertEqual(read.phase, .text("Allowed"))
    }

    @MainActor func testReaderKeepsOriginalLayoutAndBalancesDivider() throws {
        let frame = CGRect(x: 0, y: 0, width: 382, height: 216)
        for source in ["Please wait for me.", "ผมอยู่ที่ Gate 3 ครับ", "I will be there in ten minutes. Please wait for me by the entrance."] {
            let loading = TranslationResultScroll(frame: frame, readerOriginal: source)
            loading.showActivity()
            loading.result = "ဘာသာပြန်နေသည်…"
            let result = TranslationResultScroll(frame: frame, readerOriginal: source)
            result.result = "စောင့်ပါဦး"
            var sourceFrames = [CGRect]()
            for scroll in [loading, result] {
                scroll.layoutIfNeeded()
                let original = try XCTUnwrap(scroll.subviews.first { $0.accessibilityIdentifier == "readerOriginal" } as? UILabel)
                let rule = try XCTUnwrap(scroll.subviews.first { $0.accessibilityIdentifier == "readerDivider" })
                XCTAssertEqual(original.textAlignment, .natural)
                XCTAssertEqual(original.frame.minX, rule.frame.minX)
                XCTAssertEqual(original.frame.width, rule.frame.width)
                XCTAssertGreaterThan(rule.frame.minY - scroll.label.frame.maxY, original.frame.minY - rule.frame.maxY)
                sourceFrames.append(original.frame)
            }
            let spinner = try XCTUnwrap(loading.subviews.compactMap { $0 as? UIActivityIndicatorView }.first)
            XCTAssertEqual(loading.label.textAlignment, .center)
            XCTAssertEqual(spinner.frame.union(loading.label.frame).midX, loading.bounds.midX, accuracy: 0.5)
            XCTAssertEqual(spinner.frame.midY, loading.label.frame.midY, accuracy: 0.5)
            XCTAssertEqual(loading.label.frame.minX - spinner.frame.maxX, 8, accuracy: 0.5)
            XCTAssertEqual(sourceFrames[0], sourceFrames[1])
            XCTAssertEqual(sourceFrames[1].minX, result.label.frame.minX)
            XCTAssertEqual(result.label.textAlignment, .natural)

            let image = UIGraphicsImageRenderer(size: CGSize(width: frame.width, height: 2 * frame.height)).image { context in
                for scroll in [loading, result] {
                    scroll.backgroundColor = .systemGray6
                    scroll.layer.render(in: context.cgContext)
                    context.cgContext.translateBy(x: 0, y: frame.height)
                }
            }
            let attachment = XCTAttachment(image: image)
            attachment.name = "Loading and translated reader"
            attachment.lifetime = .keepAlways
            add(attachment)
        }
        let draft = TranslationResultScroll(frame: frame)
        draft.result = "Short"
        draft.layoutIfNeeded()
        XCTAssertEqual(draft.label.textAlignment, .center)
    }

    @MainActor func testOriginalCountsTowardReaderExpansion() throws {
        let scroll = TranslationResultScroll(frame: CGRect(x: 0, y: 0, width: 350, height: 160),
                                             readerOriginal: String(repeating: "A longer original text. ", count: 30))
        var expansions = 0
        scroll.requestExpansion = { expansions += 1; return true }
        scroll.result = "မင်္ဂလာပါ"
        scroll.layoutIfNeeded()
        XCTAssertEqual(expansions, 1)
        XCTAssertEqual(scroll.label.font.pointSize, UIFont.preferredFont(forTextStyle: .subheadline).pointSize)
        let style = try XCTUnwrap(scroll.label.attributedText?.attribute(.paragraphStyle, at: 0, effectiveRange: nil) as? NSParagraphStyle)
        XCTAssertGreaterThan(style.minimumLineHeight, scroll.label.font.lineHeight)
        XCTAssertGreaterThan(style.lineSpacing, 0)
        let original = try XCTUnwrap(scroll.subviews.first { $0.accessibilityIdentifier == "readerOriginal" })
        XCTAssertGreaterThan(original.frame.minY, scroll.label.frame.maxY)
        XCTAssertLessThanOrEqual(original.frame.maxY, scroll.contentSize.height)
    }

    func testDetectsMessageLanguageIndependentlyOfReplyTarget() {
        XCTAssertEqual(CopiedTextLanguage.detect("ผมอยู่ที่ Gate 3 ครับ", hint: .english), .thai)
        XCTAssertEqual(CopiedTextLanguage.detect("I will be there in ten minutes.", hint: .thai), .english)
        XCTAssertEqual(CopiedTextLanguage.detect("မင်္ဂလာပါ", hint: .thai), CopiedTextLanguage.burmese)
        XCTAssertNil(CopiedTextLanguage.detect("123 👍", hint: .thai))
    }
}

#if targetEnvironment(simulator)
extension TypingTests {
    @MainActor func testEmptyDraftTranslationPrompt() {
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments += ["-lastMBoardTab", "keyboard"]
        app.launch()
        let field = app.textViews["practice"]
        field.tap()
        selectKeyboard("Burmese", in: app)
        let empty = field.value as? String
        app.buttons["toolbarTranslate"].tap()
        let shortcut = app.buttons["readCopiedText"]
        XCTAssertTrue(shortcut.waitForExistence(timeout: 3))
        XCTAssertEqual(shortcut.label, "Copy ကူးထားသည့်စာကို မြန်မာလို ဖတ်မည်")
        XCTAssertGreaterThanOrEqual(shortcut.frame.height, 44)
        XCTAssertLessThanOrEqual(shortcut.frame.width, app.frame.width - 36)
        let prompt = app.staticTexts["ဘာသာပြန်ရန် စာရေးပါ။"]
        let divider = app.staticTexts["(သို့မဟုတ်)"]
        XCTAssertGreaterThan(divider.frame.minY, prompt.frame.maxY)
        XCTAssertGreaterThanOrEqual(shortcut.frame.minY, divider.frame.maxY - 1)
        let emptyDraft = XCTAttachment(screenshot: app.screenshot())
        emptyDraft.name = "Empty draft"
        emptyDraft.lifetime = .keepAlways
        add(emptyDraft)
        XCTAssertFalse(app.buttons["pasteForReader"].exists)
        app.buttons["cancelTranslation"].tap()
        XCTAssertEqual(field.value as? String, empty)
    }

    @MainActor func testReadCopiedTextWithEmptyFieldAndDraft() throws {
        _ = try translationTestGroup()
        continueAfterFailure = false
        let app = XCUIApplication()
        try enableDictationAccess(in: app)
        app.launch()
        let field = app.textViews["practice"]
        field.tap()
        selectKeyboard("Burmese", in: app)
        let button = app.buttons["toolbarTranslate"]
        XCTAssertEqual(button.label, "Translate")
        let empty = field.value as? String
        let typingBottom = app.buttons["Space"].frame.maxY
        let source = Array(repeating: "I will be there in ten minutes.\n\nPlease wait for me.", count: 3).joined(separator: "\n")
        let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        let allow = springboard.buttons["Allow Paste"].firstMatch
        let paste = app.buttons["pasteForReader"]
        func finishPaste() {
            if allow.waitForExistence(timeout: 2) {
                allow.tap()
                // Permission itself must finish this request without another tap.
            } else if paste.exists {
                let fallback = XCTAttachment(screenshot: app.screenshot())
                fallback.name = "System paste fallback"
                fallback.lifetime = .keepAlways
                add(fallback)
                paste.tap()
            }
        }
        UIPasteboard.general.items = []
        menuChoice("Read in Burmese", in: app).tap()
        let copyFirst = app.staticTexts["မြန်မာလို ဖတ်လိုသည့်စာကို အရင် Copy ကူးပါ။"]
        XCTAssertTrue(copyFirst.waitForExistence(timeout: 4))
        XCTAssertFalse(paste.exists)
        let instruction = XCTAttachment(screenshot: app.screenshot())
        instruction.name = "Copy first"
        instruction.lifetime = .keepAlways
        add(instruction)
        app.buttons["cancelTranslation"].tap()

        UIPasteboard.general.string = source
        button.press(forDuration: 0.7)
        if paste.waitForExistence(timeout: 2) {
            XCTAssertTrue(paste.isEnabled)
            UIPasteboard.general.items = []
            XCTAssertTrue(copyFirst.waitForExistence(timeout: 4))
            XCTAssertFalse(paste.exists)
        } else {
            finishPaste()
        }
        app.buttons["cancelTranslation"].tap()

        UIPasteboard.general.string = source
        button.tap()
        let shortcut = app.buttons["readCopiedText"]
        XCTAssertTrue(shortcut.waitForExistence(timeout: 3))
        XCTAssertEqual(shortcut.label, "Copy ကူးထားသည့်စာကို မြန်မာလို ဖတ်မည်")
        XCTAssertFalse(allow.exists)
        XCTAssertFalse(paste.exists)
        let close = app.buttons["cancelTranslation"]
        let initialTop = close.frame.minY
        shortcut.tap()
        finishPaste()
        let preview = app.staticTexts["translationPreview"]
        XCTAssertTrue(preview.waitForExistence(timeout: 18), app.debugDescription)
        XCTAssertTrue(TranslationTypography.containsMyanmar(preview.label))
        XCTAssertTrue(preview.label.contains("\n\n"))
        XCTAssertEqual(app.staticTexts["readerOriginal"].label, source)
        XCTAssertFalse(app.buttons["replaceTranslation"].exists)
        XCTAssertFalse(app.buttons["appendTranslation"].exists)
        let screenshot = XCTAttachment(screenshot: app.screenshot())
        screenshot.lifetime = .keepAlways
        add(screenshot)
        let expandedTop = close.frame.minY
        if app.frame.height > app.frame.width, app.frame.height >= 640, typingBottom - initialTop + TranslationButton.headerTopInset <= 310 {
            XCTAssertLessThan(expandedTop, initialTop)
        }
        let scroll = app.scrollViews.containing(.staticText, identifier: "translationPreview").firstMatch
        let start = preview.frame.minY
        scrollTranslation(scroll)
        XCTAssertLessThan(preview.frame.minY, start)
        XCTAssertEqual(close.frame.minY, expandedTop, accuracy: 1)
        let copy = app.buttons["copyTranslation"]
        copy.tap()
        XCTAssertEqual(copy.label, "Translation copied")
        app.buttons["cancelTranslation"].tap()
        XCTAssertEqual(field.value as? String, empty)
        UIPasteboard.general.string = "ผมอยู่ที่ Gate 3 ครับ"
        let reader = menuChoice("Read in Burmese", in: app)
        XCTAssertTrue(reader.label.contains("Translate copied text"), reader.label)
        reader.tap()
        finishPaste()
        let language = app.buttons["readerLanguage"]
        XCTAssertTrue(language.waitForExistence(timeout: 5))
        XCTAssertTrue(language.label.contains("Thai"), language.label)
        XCTAssertFalse(language.label.contains("→"))
        language.tap()
        app.buttons["English"].firstMatch.tap()
        XCTAssertTrue(language.label.contains("English"))
        app.buttons["cancelTranslation"].tap()
        XCTAssertEqual(field.value as? String, empty)
        app.buttons["key.က"].tap()
        XCTAssertEqual(button.label, "Translate")
        let draft = field.value as? String
        UIPasteboard.general.string = "မင်္ဂလာပါ"
        button.press(forDuration: 0.7)
        finishPaste()
        XCTAssertTrue(preview.waitForExistence(timeout: 5), app.debugDescription)
        XCTAssertEqual(preview.label, "မင်္ဂလာပါ")
        app.buttons["cancelTranslation"].tap()
        XCTAssertEqual(field.value as? String, draft)
        app.buttons["Delete"].firstMatch.tap()
        XCTAssertEqual(button.label, "Translate")
    }
}
#endif
