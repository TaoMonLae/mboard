import CryptoKit
import XCTest

final class VoiceNotesTests: XCTestCase {
    func testSharedInformationAndContextualNavigation() {
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments = ["-lastMBoardTab", "keyboard"]
        app.launch()
        let keyboard = app.mboardTab("MBoard")
        XCTAssertLessThan(keyboard.frame.midX, app.mboardTab("MSpeech").frame.midX)
        XCTAssertTrue(keyboard.isSelected)
        for (title, settings) in [("MBoard", "openKeyboardPreferences"), ("MSpeech", "voiceNotesSettings")] {
            app.mboardTab(title).tap()
            let bar = app.navigationBars.firstMatch
            XCTAssertTrue(bar.waitForExistence(timeout: 5))
            XCTAssertFalse(bar.buttons["appInformation"].exists)
            let header = bar.descendants(matching: .any)["mboardHeader"].firstMatch
            XCTAssertTrue(header.waitForExistence(timeout: 5))
            XCTAssertEqual(header.label, title == "MSpeech" ? "MSpeech Lite" : title)
            XCTAssertGreaterThan(header.frame.width, 100, "The section name must remain visible beside the logo.")
            XCTAssertLessThan(header.frame.midX, bar.frame.midX)
            XCTAssertLessThan(header.frame.maxX, bar.buttons[settings].frame.minX)
            let toolbar = XCTAttachment(screenshot: bar.screenshot())
            toolbar.name = title + " toolbar"
            toolbar.lifetime = .keepAlways
            add(toolbar)
            XCTAssertGreaterThan(bar.buttons[settings].frame.midX, bar.frame.midX)
            if title == "MBoard" {
                let table = app.tables.firstMatch
                let info = table.cells["appInformation"]
                for _ in 0..<5 where !info.isHittable { table.swipeUp() }
                XCTAssertGreaterThan(info.frame.midY, table.cells["openThemes"].frame.midY)
                let links = XCTAttachment(screenshot: app.screenshot())
                links.name = "Themes and Help"
                links.lifetime = .keepAlways
                add(links)
                info.tap()
            } else {
                bar.buttons[settings].tap()
                app.buttons["appInformation"].tap()
            }
            XCTAssertTrue(app.navigationBars["Help & Info"].waitForExistence(timeout: 5))
            XCTAssertTrue(app.staticTexts["appVersion"].exists)
            XCTAssertTrue(app.buttons["toolbarTranslationGuide"].exists)
            let readingGuide = app.buttons["readAloudGuide"]
            XCTAssertLessThan(readingGuide.frame.midY, app.buttons["toolbarTranslationGuide"].frame.midY)
            if title == "MBoard" {
                readingGuide.tap()
                let guideBar = app.navigationBars["စာကို နားထောင်နည်း"]
                XCTAssertTrue(guideBar.waitForExistence(timeout: 5))
                XCTAssertTrue(app.staticTexts["ရေးထားသောစာကို နားထောင်ရန်"].exists)
                guideBar.buttons.firstMatch.tap()
            }
            let dictation = app.buttons["backTapGuide"]
            let translation = app.buttons["backTapTranslationGuide"]
            if #available(iOS 18, *), UIDevice.current.userInterfaceIdiom == .phone {
                XCTAssertEqual(dictation.label, "Back Tap အသုံးပြု၍ အသံဖြင့်စာရေးနည်း")
                XCTAssertEqual(translation.label, "Back Tap နှင့် ဘာသာပြန်စနစ်အသုံးပြုနည်း")
                if title == "MBoard" {
                    for (guide, shortcut, gesture, setup, usage) in [
                        (dictation, "Dictate with MBoard", "Double Tap", "အသံဖြင့် စာရေးရန် ပြင်ဆင်ပါ", "နှစ်ချက်တို့ပါ"),
                        (translation, "Translate with MBoard", "Triple Tap", "ဘာသာပြန်ရန် ပြင်ဆင်ပါ", "သုံးချက်တို့ပါ")
                    ] {
                        guide.tap()
                        let guideBar = app.navigationBars[shortcut]
                        XCTAssertTrue(guideBar.waitForExistence(timeout: 5))
                        XCTAssertFalse(app.descendants(matching: .any)["getMSpeech"].firstMatch.exists)
                        XCTAssertTrue(app.staticTexts["MSpeech Shortcut သုံးနေသူများအတွက်"].exists)
                        XCTAssertTrue(app.staticTexts[setup].isHittable)
                        let shot = XCTAttachment(screenshot: app.screenshot())
                        shot.name = shortcut + " setup"
                        shot.lifetime = .keepAlways
                        add(shot)
                        let path = NSPredicate(format: "label BEGINSWITH %@", "Shortcuts App → + → MBoard → \(shortcut)")
                        let setting = NSPredicate(format: "label CONTAINS %@", "Back Tap → \(gesture) တွင် \(shortcut)")
                        let assignment = app.staticTexts.matching(setting).firstMatch
                        for _ in 0..<3 where !assignment.isHittable { app.swipeUp() }
                        XCTAssertTrue(app.staticTexts.matching(path).firstMatch.exists)
                        XCTAssertTrue(assignment.isHittable)
                        let instruction = app.staticTexts.matching(NSPredicate(format: "label CONTAINS %@", usage)).firstMatch
                        for _ in 0..<3 where !instruction.isHittable { app.swipeUp() }
                        XCTAssertTrue(instruction.isHittable)
                        if gesture == "Triple Tap" {
                            XCTAssertTrue(instruction.label.contains("အစားထိုးပါ"))
                            XCTAssertTrue(instruction.label.contains("Undo"))
                        } else {
                            XCTAssertTrue(instruction.label.contains("နားထောင်နေသည်"))
                            XCTAssertFalse(app.staticTexts["ဘာသာပြန်ချက်ကို စစ်ဆေးပါ"].exists)
                        }
                        let result = XCTAttachment(screenshot: app.screenshot())
                        result.name = shortcut + " instructions"
                        result.lifetime = .keepAlways
                        add(result)
                        guideBar.buttons.firstMatch.tap()
                    }
                }
            } else if #available(iOS 18, *) {
                XCTAssertEqual(dictation.label, "Dictate with MBoard")
                XCTAssertEqual(translation.label, "Translate with MBoard")
            } else {
                XCTAssertFalse(dictation.exists)
                XCTAssertFalse(translation.exists)
            }
            XCTAssertTrue(app.buttons["openTypingTips"].exists)
            if title == "MSpeech" {
                let guides = XCTAttachment(screenshot: app.screenshot())
                guides.name = "Shared Info guides"
                guides.lifetime = .keepAlways
                add(guides)
                app.buttons["openTypingTips"].tap()
                XCTAssertTrue(app.tables["typingTips"].waitForExistence(timeout: 5))
                app.navigationBars["Typing Tips"].buttons.firstMatch.tap()
            }
            let credits = app.buttons["credits"]
            for _ in 0..<4 where !credits.isHittable { app.swipeUp() }
            XCTAssertTrue(credits.isHittable)
            app.buttons["closeInformation"].tap()
            XCTAssertTrue(header.waitForExistence(timeout: 5))
        }
        app.mboardTab("MBoard").tap()
        app.buttons["openKeyboardPreferences"].tap()
        let preferences = app.navigationBars["Keyboard Preferences"]
        XCTAssertTrue(preferences.waitForExistence(timeout: 5))
        XCTAssertFalse(preferences.buttons["BackButton"].exists)
        let sheet = XCTAttachment(screenshot: app.screenshot())
        sheet.name = "Keyboard Preferences sheet"
        sheet.lifetime = .keepAlways
        add(sheet)
        preferences.buttons["closeKeyboardPreferences"].tap()
        XCTAssertTrue(app.textViews["practice"].waitForExistence(timeout: 5))
    }

    #if DEBUG && targetEnvironment(simulator)
    func testMenuSavedAudioVoiceNavigation() throws {
        continueAfterFailure = false
        let app = try launchCalendarHistory(days: 0)
        let menu = app.buttons["voiceNotesSettings"]
        XCTAssertTrue(menu.waitForExistence(timeout: 8))
        menu.tap()
        XCTAssertTrue(app.buttons["openSavedAudio"].waitForExistence(timeout: 4))
        captureNote(app, "Speech menu")
        app.buttons["speechTranslation"].tap()
        let translation = app.navigationBars["Translation"]
        XCTAssertTrue(translation.waitForExistence(timeout: 5))
        translation.buttons.firstMatch.tap()
        app.buttons["openSavedAudio"].tap()
        app.buttons["savedAudioOptions"].tap()
        app.buttons["Manage Voices"].tap()
        XCTAssertTrue(app.buttons["select-htet-myat"].waitForExistence(timeout: 5))
        app.buttons["closeSavedVoices"].tap()
        XCTAssertTrue(menu.waitForExistence(timeout: 5))
        XCTAssertTrue(menu.isHittable)
    }
    #endif

    func testMenuExplainsMSpeechLite() {
        let app = XCUIApplication()
        app.launchArguments = ["-lastMBoardTab", "notes"]
        app.launch()
        let menu = app.buttons["voiceNotesSettings"]
        XCTAssertTrue(menu.waitForExistence(timeout: 10))
        XCTAssertEqual(menu.label, "Menu")
        menu.tap()
        XCTAssertFalse(app.buttons["speechModels"].exists)
        XCTAssertTrue(app.buttons["clearHistory"].exists)
        XCTAssertTrue(app.buttons["appInformation"].exists)
        XCTAssertTrue(app.buttons["closeSpeechMenu"].exists)
        app.buttons["aboutMSpeech"].tap()
        let bar = app.navigationBars["About MSpeech"]
        XCTAssertTrue(bar.waitForExistence(timeout: 5))
        bar.buttons.firstMatch.tap()
        XCTAssertTrue(app.buttons["closeSpeechMenu"].waitForExistence(timeout: 5))
        app.buttons["aboutMSpeech"].tap()
        XCTAssertTrue(app.navigationBars["About MSpeech"].waitForExistence(timeout: 5))
        XCTAssertTrue(app.staticTexts["aboutMSpeechText"].label.contains("ပိုမိုပြည့်စုံသည့်"))
        XCTAssertTrue(app.descendants(matching: .any)["getMSpeech"].firstMatch.isHittable)
        app.buttons["closeAboutMSpeech"].tap()
        XCTAssertTrue(menu.waitForExistence(timeout: 5))
    }

    func testBundledLicenseOpens() {
        let app = XCUIApplication()
        app.launchArguments = ["-lastMBoardTab", "notes"]
        app.launch()
        app.buttons["voiceNotesSettings"].tap()
        app.buttons["appInformation"].tap()
        let credits = app.buttons["credits"]
        for _ in 0..<4 where !credits.isHittable { app.swipeUp() }
        XCTAssertTrue(credits.isHittable)
        credits.tap()
        XCTAssertTrue(app.staticTexts["modelConversion"].waitForExistence(timeout: 5))
        app.buttons["MSpeech · MIT License"].tap()
        let document = app.textViews["document-MSpeech-LICENSE"]
        XCTAssertTrue(document.waitForExistence(timeout: 5))
        XCTAssertTrue((document.value as? String)?.contains("Permission is hereby granted") == true)
    }

    #if DEBUG && targetEnvironment(simulator)
    private func noteApp(_ entry: [String: Any], modelAvailable: Bool = false, failFirstSave: Bool = false) throws -> XCUIApplication {
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments = ["-lastMBoardTab", "notes"]
        app.launchEnvironment["MSPEECH_UI_TEST_TRANSCRIPTS"] = String(decoding:
            try JSONSerialization.data(withJSONObject: [entry]), as: UTF8.self)
        if !modelAvailable { app.launchEnvironment["MBOARD_TEST_NOTE_NO_MODEL"] = "1" }
        if failFirstSave { app.launchEnvironment["MBOARD_TEST_TRANSLATION_WRITE_FAILURE"] = "1" }
        app.launch()
        return app
    }

    private func queueSavedReading(_ source: String) throws -> (XCUIApplication, XCUIElement) {
        let app = try noteApp(["id": UUID().uuidString, "created": 1, "text": source])
        app.buttons["စာကို ကူးယူရန်"].tap()
        app.buttons["openReadAloud"].tap()
        XCTAssertFalse(app.buttons["saveAudio"].isEnabled)
        app.buttons["readerPaste"].tap()
        let save = app.buttons["saveAudio"]
        XCTAssertTrue(save.wait(for: \.isEnabled, toEqual: true, timeout: 5))
        save.tap()
        XCTAssertEqual(save.label, "Saved")
        XCTAssertFalse(app.buttons["readerStop"].exists)
        app.buttons["voiceNotesSettings"].tap()
        app.buttons["openSavedAudio"].tap()
        let card = app.otherElements.matching(identifier: "savedAudioCard").containing(.button, identifier: source).firstMatch
        XCTAssertTrue(card.waitForExistence(timeout: 5))
        card.buttons["playSavedAudio"].tap()
        XCTAssertTrue(card.staticTexts["savedAudioPreparing"].waitForExistence(timeout: 8))
        return (app, card)
    }

    func testCancellingQueuedPlaybackKeepsReading() throws {
        let (app, card) = try queueSavedReading("မင်္ဂလာပါ။ Save this reading without playing it. Hello world.")
        XCTAssertEqual(card.buttons["playSavedAudio"].label, "Cancel request")
        card.buttons["playSavedAudio"].tap()
        XCTAssertTrue(card.staticTexts["savedAudioReady"].waitForExistence(timeout: 45))
        XCTAssertFalse(card.buttons["pauseOriginal"].exists)
        card.buttons["playSavedAudio"].tap()
        XCTAssertTrue(card.buttons["pauseOriginal"].waitForExistence(timeout: 5))
        card.buttons["savedAudioMenu"].tap()
        app.buttons["Delete"].firstMatch.tap()
        app.alerts.buttons["Delete"].tap()
        app.buttons["closeSavedAudio"].tap()
        XCTAssertEqual(app.buttons["saveAudio"].label, "Save Audio")
    }

    func testSavedReadingInBothTabs() throws {
        let source = "မင်္ဂလာပါ။ This is a saved reading. Hello world."
        let (app, card) = try queueSavedReading(source)
        XCTAssertTrue(card.buttons["pauseOriginal"].waitForExistence(timeout: 45))
        card.buttons["pauseOriginal"].tap()
        XCTAssertEqual(card.staticTexts["savedAudioReady"].label, "Ready")
        let saved = XCTAttachment(screenshot: app.screenshot())
        saved.name = "Ready saved reading"
        saved.lifetime = .keepAlways
        add(saved)
        app.buttons["closeSavedAudio"].tap()
        XCTAssertEqual(app.textViews["readerText"].value as? String, source)
        app.mboardTab("MBoard").tap()
        let row = app.cells["openSavedAudio"]
        for _ in 0..<5 where !row.isHittable { app.tables.firstMatch.swipeUp() }
        row.tap()
        XCTAssertTrue(card.waitForExistence(timeout: 5))
        card.buttons["savedAudioMenu"].tap()
        XCTAssertTrue(app.buttons["Share Audio"].exists)
        app.buttons["Delete"].firstMatch.tap()
        app.alerts.buttons["Delete"].tap()
        app.buttons["closeSavedAudio"].tap()
        XCTAssertTrue(app.mboardTab("MBoard").isSelected)
    }

    func testMSpeechMenuManagesVoicesInBothModes() throws {
        let source = "မင်္ဂလာပါ။"
        let app = try noteApp(["id": UUID().uuidString, "created": 1, "text": source])
        func openAndCloseVoices() {
            app.buttons["voiceNotesSettings"].tap()
            app.buttons["manageReadingVoices"].tap()
            XCTAssertTrue(app.buttons["select-htet-myat"].waitForExistence(timeout: 5))
            app.buttons["closeReaderVoices"].tap()
        }
        openAndCloseVoices()
        app.buttons["စာကို ကူးယူရန်"].tap()
        app.buttons["openReadAloud"].tap()
        app.buttons["readerPaste"].tap()
        openAndCloseVoices()
        XCTAssertEqual(app.textViews["readerText"].value as? String, source)
    }

    func testReaderPicksUpBackgroundVoiceDownload() throws {
        try XCTSkipUnless(ProcessInfo.processInfo.environment["MBOARD_TEST_VOICE_DOWNLOAD"] == "1")
        let app = try noteApp(["id": UUID().uuidString, "created": 1, "text": "မင်္ဂလာပါ။"])
        app.buttons["openReadAloud"].tap()
        let picker = app.buttons["readerVoice"]
        XCTAssertTrue(picker.waitForExistence(timeout: 5))
        let before = try XCTUnwrap(picker.value as? String)
        let selection = picker.label
        func manage() {
            app.buttons["voiceNotesSettings"].tap()
            app.buttons["manageReadingVoices"].tap()
        }
        manage()
        let download = app.buttons["download-thazin"]
        try XCTSkipUnless(download.waitForExistence(timeout: 5), "Use a simulator without Thazin installed.")
        download.tap()
        app.buttons["closeReaderVoices"].tap()
        let refreshed = expectation(for: NSPredicate(format: "value != %@", before), evaluatedWith: picker)
        wait(for: [refreshed], timeout: 180)
        XCTAssertEqual(picker.label, selection)
        picker.tap()
        XCTAssertTrue(app.buttons["Thazin"].waitForExistence(timeout: 5))
        app.buttons["Manage Voices"].tap()
        app.buttons["Options for Thazin"].tap()
        app.buttons["Remove Voice"].tap()
        app.alerts.buttons["Remove"].tap()
        XCTAssertTrue(download.waitForExistence(timeout: 5))
        app.buttons["closeReaderVoices"].tap()
        XCTAssertEqual(picker.value as? String, before)
    }

    func testReaderVoiceManagementKeepsText() throws {
        let source = "မင်္ဂလာပါ။"
        let app = try noteApp(["id": UUID().uuidString, "created": 1, "text": source])
        app.buttons["စာကို ကူးယူရန်"].tap()
        app.buttons["openReadAloud"].tap()
        app.buttons["readerPaste"].tap()
        app.buttons["readerVoice"].tap()
        app.buttons["Manage Voices"].tap()
        let close = app.buttons["closeReaderVoices"]
        XCTAssertTrue(close.waitForExistence(timeout: 5))
        close.tap()
        XCTAssertEqual(app.textViews["readerText"].value as? String, source)
        XCTAssertFalse(app.buttons["readerStop"].exists)
    }

    func testReaderDismissesKeyboardWithoutDone() throws {
        let app = try noteApp(["id": UUID().uuidString, "created": 1, "text": "မင်္ဂလာပါ။"])
        app.buttons["openReadAloud"].tap()
        let editor = app.textViews["readerText"]
        // MBoard exposes its own toolbar instead of an XCUIElementTypeKeyboard.
        let keyboard = app.descendants(matching: .any).matching(NSPredicate(
            format: "elementType == %d OR identifier == 'hideKeyboard'", XCUIElement.ElementType.keyboard.rawValue
        )).firstMatch
        editor.tap()
        XCTAssertTrue(keyboard.waitForExistence(timeout: 5))
        XCTAssertFalse(app.buttons["Done"].exists)
        app.staticTexts["readerCount"].tap()
        XCTAssertTrue(keyboard.waitForNonExistence(timeout: 4))
        editor.tap()
        XCTAssertTrue(keyboard.waitForExistence(timeout: 5))
        editor.swipeDown()
        XCTAssertTrue(keyboard.waitForNonExistence(timeout: 4))
    }

    func testEditSelectedTranscriptAndReload() throws {
        let source = "မင်္ဂလာပါ။"
        let original = "နေကောင်းလား။"
        func key(_ text: String) -> String {
            "en/" + Data(SHA256.hash(data: Data(text.utf8))).base64EncodedString()
        }
        let app = try noteApp(["id": UUID().uuidString, "created": 1, "text": original,
                              "alternatives": [["model": ["repositoryID": "example/old"], "text": source]],
                              "translations": [key(source): "Hello.", key(original): "How are you?"]])
        let toggle = app.buttons["toggleTranslation"]
        toggle.tap()
        let translation = app.staticTexts["translationResult"]
        XCTAssertEqual(translation.label, "Hello.")
        let menu = app.buttons["transcriptActions"]
        menu.tap()
        app.buttons["Edit"].tap()
        let editor = app.textViews["editTranscript"]
        XCTAssertTrue(editor.waitForExistence(timeout: 5))
        XCTAssertEqual(editor.value as? String, source)
        let save = app.buttons["Save"]
        XCTAssertFalse(save.isEnabled)
        editor.typeText("1")
        let edited = try XCTUnwrap(editor.value as? String)
        XCTAssertTrue(edited.contains("1"))
        let shot = XCTAttachment(screenshot: app.screenshot())
        shot.name = "Editing a saved transcript"
        shot.lifetime = .keepAlways
        add(shot)
        app.buttons["Cancel"].tap()
        app.buttons["Keep Editing"].tap()
        XCTAssertEqual(editor.value as? String, edited)
        save.tap()
        XCTAssertTrue(editor.waitForNonExistence(timeout: 5))
        XCTAssertFalse(translation.exists)
        app.terminate()
        app.launchEnvironment["MSPEECH_UI_TEST_TRANSCRIPTS"] = "reload"
        app.launch()
        let transcript = app.staticTexts["transcript"]
        XCTAssertEqual(transcript.label, edited)
        toggle.tap()
        XCTAssertTrue(app.buttons["downloadTranslationModel"].waitForExistence(timeout: 4))
        app.buttons["transcriptModel"].tap()
        app.buttons["Freococo"].tap()
        XCTAssertEqual(transcript.label, original)
        XCTAssertEqual(translation.label, "How are you?")
    }

    func testEditOriginalPreservesSharedTranslation() throws {
        let source = "မင်္ဂလာပါ။"
        let digest = Data(SHA256.hash(data: Data(source.utf8))).base64EncodedString()
        let app = try noteApp(["id": UUID().uuidString, "created": 1, "text": source,
                               "alternatives": [["model": ["repositoryID": "example/old"], "text": source]],
                               "selectedModel": NSNull(), "translations": ["en/\(digest)": "Hello."]])
        let menu = app.buttons["transcriptActions"]
        menu.tap()
        app.buttons["Edit"].tap()
        let editor = app.textViews["editTranscript"]
        XCTAssertTrue(editor.waitForExistence(timeout: 5))
        editor.typeText("2")
        let edited = try XCTUnwrap(editor.value as? String)
        app.buttons["Save"].tap()
        XCTAssertTrue(editor.waitForNonExistence(timeout: 5))
        let transcript = app.staticTexts["transcript"]
        XCTAssertEqual(transcript.label, edited)
        app.buttons["transcriptModel"].tap()
        app.buttons["old"].tap()
        XCTAssertEqual(transcript.label, source)
        app.buttons["toggleTranslation"].tap()
        XCTAssertEqual(app.staticTexts["translationResult"].label, "Hello.")
    }

    func testDiscardTranscriptEdit() throws {
        let app = try noteApp(["id": UUID().uuidString, "created": 1, "text": "1"])
        app.buttons["transcriptActions"].tap()
        app.buttons["Edit"].tap()
        let editor = app.textViews["editTranscript"]
        XCTAssertTrue(editor.waitForExistence(timeout: 5))
        editor.typeText(XCUIKeyboardKey.delete.rawValue + " ")
        XCTAssertFalse(app.buttons["Save"].isEnabled)
        app.buttons["Cancel"].tap()
        app.buttons["Discard"].tap()
        XCTAssertTrue(editor.waitForNonExistence(timeout: 5))
        XCTAssertEqual(app.staticTexts["transcript"].label, "1")
    }

    func testRecorderDiscardRequiresConfirmationAndKeepsSavedNotes() throws {
        continueAfterFailure = false
        let app = try launchCalendarHistory(days: 1, liveDraft: "မင်္ဂလာပါ။", recorderError: "checkpoint")
        let menu = app.buttons["voiceNotesSettings"]
        XCTAssertTrue(menu.waitForExistence(timeout: 8))
        let damaged = app.buttons["Discard Unfinished Recording…"]
        for action in ["Cancel", "Discard"] {
            menu.tap()
            XCTAssertTrue(damaged.waitForExistence(timeout: 3))
            damaged.tap()
            let button = app.alerts.buttons[action]
            XCTAssertTrue(button.waitForExistence(timeout: 3))
            button.tap()
        }
        XCTAssertEqual(app.staticTexts["transcript"].firstMatch.label, "မှတ်တမ်း 0 · 0")
        app.buttons["record"].tap()
        XCTAssertTrue(app.staticTexts["liveTranscript"].waitForExistence(timeout: 4))
        app.buttons["record"].tap()
    }

    func testEmptyRecorderAndLandscapeStop() throws {
        continueAfterFailure = false
        let app = try launchCalendarHistory(days: 0, liveDraft: "မင်္ဂလာပါ")
        let record = app.buttons["record"]
        XCTAssertTrue(record.waitForExistence(timeout: 8))
        XCTAssertEqual(record.frame.width, 132, accuracy: 1)
        let continuous = app.buttons["continuousRecord"]
        let reader = app.buttons["openReadAloud"]
        XCTAssertEqual(continuous.frame.width, 52, accuracy: 1)
        XCTAssertEqual(reader.frame.width, continuous.frame.width, accuracy: 1)
        XCTAssertEqual(reader.frame.height, continuous.frame.height, accuracy: 1)
        XCTAssertEqual(reader.frame.midX, record.frame.midX, accuracy: 1)
        XCTAssertLessThan(reader.frame.maxY, record.frame.minY)
        XCTAssertEqual(continuous.frame.midX, record.frame.midX, accuracy: 1)
        XCTAssertLessThan(record.frame.maxY, continuous.frame.minY)
        XCTAssertEqual(record.frame.midX, app.windows.firstMatch.frame.midX, accuracy: 2)
        XCTAssertEqual(record.frame.midY, reader.frame.union(continuous.frame).midY, accuracy: 1)
        XCTAssertFalse(app.staticTexts["တို့ပြီး ပြောပါ"].exists)
        XCTAssertFalse(app.segmentedControls.firstMatch.exists)
        XCTAssertTrue(app.buttons["openReadAloud"].isHittable)
        let shot = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        shot.name = "Empty recorder"
        shot.lifetime = .keepAlways
        add(shot)

        record.tap()
        XCTAssertTrue(app.staticTexts["liveTranscript"].waitForExistence(timeout: 5))
        let original = XCUIDevice.shared.orientation
        addTeardownBlock { XCUIDevice.shared.orientation = original }
        XCUIDevice.shared.orientation = .landscapeLeft
        let landscape = NSPredicate { _, _ in app.frame.width > app.frame.height }
        expectation(for: landscape, evaluatedWith: app)
        waitForExpectations(timeout: 5)
        XCTAssertTrue(record.isHittable)
        XCTAssertEqual(record.frame.width, 96, accuracy: 1)
        XCTAssertTrue(app.windows.firstMatch.frame.contains(record.frame))
        let landscapeShot = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        landscapeShot.name = "Landscape stop"
        landscapeShot.lifetime = .keepAlways
        add(landscapeShot)
        record.tap()
        XCTAssertTrue(app.staticTexts["liveTranscript"].waitForNonExistence(timeout: 5))
        XCTAssertEqual(record.label, "တို့ပြီး ပြောပါ")
    }
    private func captureNote(_ app: XCUIApplication, _ name: String) {
        let shot = XCTAttachment(screenshot: app.screenshot())
        shot.name = name
        shot.lifetime = .keepAlways
        add(shot)
    }

    func testLongNoteEditingAndPlayback() throws {
        let text = "Opening paragraph.\n\n  \n" + String(repeating: "မင်္ဂလာပါ။ ", count: 550)
        let app = try noteApp(["id": UUID().uuidString, "text": text, "created": 90000, "duration": 210, "continuous": true])
        let expand = app.buttons["expandTranscript"]
        XCTAssertTrue(expand.waitForExistence(timeout: 6))
        XCTAssertTrue(app.staticTexts["transcript"].label.hasPrefix("Opening paragraph.\nမင်္ဂလာပါ။"))
        captureNote(app, "Long note excerpt")
        expand.tap()
        let line = app.staticTexts["longParagraph-0"]
        XCTAssertTrue(line.waitForExistence(timeout: 4))
        line.press(forDuration: 1)
        let edit = app.buttons["Edit paragraph"]
        XCTAssertTrue(edit.waitForExistence(timeout: 3))
        edit.tap()
        let editor = app.textViews["editTranscript"]
        XCTAssertTrue(editor.waitForExistence(timeout: 4))
        XCTAssertEqual(editor.value as? String, "Opening paragraph.")
        editor.typeText("1")
        let edited = try XCTUnwrap(editor.value as? String)
        app.buttons["Save"].tap()
        XCTAssertTrue(editor.waitForNonExistence(timeout: 4))
        XCTAssertEqual(line.label, edited)
        app.buttons["readNote"].firstMatch.tap()
        XCTAssertTrue(app.buttons["pauseNote"].firstMatch.waitForExistence(timeout: 6))
        app.buttons["stopNote"].firstMatch.tap()
        XCTAssertTrue(app.buttons["pauseNote"].firstMatch.waitForNonExistence(timeout: 3))
    }

    func testLongNoteLanguageSwitchAndSearch() throws {
        let text = "မင်္ဂလာပါ။\n\nစာကြည့်တိုက်"
        let digest = Data(SHA256.hash(data: Data(text.utf8))).base64EncodedString()
        let suffix = digest
        let app = try noteApp(["id": UUID().uuidString, "text": text, "created": 90000,
                              "duration": 91, "continuous": true,
                              "translations": ["en/\(suffix)": "Hello.\n\nLibrary",
                                               "fr/\(suffix)": "Bonjour.\n\nBibliothèque"]])
        let open = app.buttons["expandTranscript"]
        XCTAssertTrue(open.waitForExistence(timeout: 6))
        XCTAssertTrue(open.label.contains("Details"))
        XCTAssertFalse(app.buttons["toggleTranslation"].exists)
        XCTAssertFalse(app.buttons["readNote"].exists)
        let cardBottom = open.frame.maxY
        open.tap()
        let translate = app.buttons["toggleFullTranslation"]
        XCTAssertTrue(translate.waitForExistence(timeout: 5))
        captureNote(app, "Note details")
        translate.tap()
        let line = app.staticTexts["longParagraph-1"]
        XCTAssertTrue(app.buttons["readTranslation"].firstMatch.waitForExistence(timeout: 4))
        XCTAssertEqual(line.label, "Library")
        XCTAssertFalse(app.segmentedControls.firstMatch.exists)
        captureNote(app, "Translated note")
        let language = app.buttons["fullTranslationLanguage"]
        XCTAssertEqual(translate.label, "Return to original transcript")
        if #available(iOS 18, *) {
            language.tap()
            XCTAssertFalse(app.buttons["မြန်မာ (Original)"].exists)
            captureNote(app, "Note language menu")
            app.buttons["French · français"].tap()
            XCTAssertEqual(line.label, "Bibliothèque")
        }
        translate.tap()
        XCTAssertTrue(language.waitForNonExistence(timeout: 3))
        XCTAssertEqual(line.label, "စာကြည့်တိုက်")
        translate.tap()
        if #available(iOS 18, *) {
            XCTAssertEqual(line.label, "Bibliothèque")
            language.tap()
            app.buttons["English"].tap()
        }
        XCTAssertEqual(line.label, "Library")
        let search = app.textFields["noteSearchText"]
        XCTAssertFalse(search.exists)
        app.buttons["searchNote"].tap()
        XCTAssertTrue(search.waitForExistence(timeout: 4))
        search.typeText("Library")
        XCTAssertFalse(app.staticTexts["longParagraph-0"].exists)
        XCTAssertTrue(line.exists)
        captureNote(app, "Note search")
        app.buttons["closeNoteSearch"].tap()
        XCTAssertFalse(search.exists)
        XCTAssertTrue(app.staticTexts["longParagraph-0"].waitForExistence(timeout: 3))
        XCTAssertEqual(line.label, "Library")
        app.buttons["closeTranscript"].tap()
        XCTAssertTrue(open.waitForExistence(timeout: 4))
        XCTAssertFalse(app.staticTexts["translationResult"].exists)
        XCTAssertFalse(app.buttons["readTranslation"].exists)
        XCTAssertEqual(open.frame.maxY, cardBottom, accuracy: 1)
        open.tap()
        XCTAssertTrue(line.waitForExistence(timeout: 4))
        XCTAssertEqual(line.label, "စာကြည့်တိုက်")
        translate.tap()
        XCTAssertEqual(line.label, "Library")
    }

    func testFocusedRecorderScrollBackAndReturnToLive() throws {
        continueAfterFailure = false
        let app = try launchCalendarHistory(days: 7, liveDraft: String(repeating: "မနက်ဖြန် မနက် ကိုးနာရီမှာ တွေ့ကြမယ်။\n", count: 70))
        let continuous = app.buttons["continuousRecord"]
        XCTAssertTrue(continuous.waitForExistence(timeout: 8))
        continuous.tap()
        let scroll = app.scrollViews["liveScroll"]
        XCTAssertTrue(scroll.waitForExistence(timeout: 5))
        XCTAssertFalse(app.buttons["voiceNotesSettings"].exists)
        XCTAssertFalse(app.buttons["openReadAloud"].exists)
        XCTAssertFalse(app.buttons["historyCalendar"].exists)
        XCTAssertFalse(app.segmentedControls.firstMatch.exists)
        XCTAssertFalse(app.buttons["transcriptActions"].firstMatch.exists)
        let jump = app.buttons["returnToLive"]
        XCTAssertFalse(jump.exists)
        scroll.swipeDown()
        XCTAssertTrue(jump.waitForExistence(timeout: 4))
        XCTAssertTrue(app.buttons["pauseRecording"].isHittable)
        let shot = XCTAttachment(screenshot: app.screenshot())
        shot.name = "Review during continuous recording"
        shot.lifetime = .keepAlways
        add(shot)
        jump.tap()
        XCTAssertTrue(jump.waitForNonExistence(timeout: 3))
        XCTAssertEqual(app.buttons["record"].frame.midY, app.buttons["pauseRecording"].frame.midY, accuracy: 2)
        app.buttons["record"].tap()
        XCTAssertTrue(app.buttons["expandTranscript"].firstMatch.waitForExistence(timeout: 5))
        XCTAssertFalse(app.buttons["closeTranscript"].exists)
    }

    func testContinuousRecorderAndUnifiedHistory() throws {
        continueAfterFailure = false
        let text = "လာမယ့်လမှာ သင်တန်းဖွင့်ပါမယ်။\n\nရန်ကုန်မှာ စနေနေ့ မနက် ကိုးနာရီ စပါမယ်။"
        let app = try launchCalendarHistory(days: 1, liveDraft: text)
        let continuous = app.buttons["continuousRecord"]
        XCTAssertTrue(continuous.waitForExistence(timeout: 6))
        continuous.tap()
        let pause = app.buttons["pauseRecording"]
        XCTAssertTrue(pause.waitForExistence(timeout: 4))
        XCTAssertTrue(app.staticTexts["elapsedTime"].exists)
        XCTAssertFalse(app.descendants(matching: .any)["mboardHeader"].firstMatch.exists)
        let stop = app.buttons["record"]
        XCTAssertEqual(pause.frame.size, stop.frame.size)
        let checkpoint = app.staticTexts["checkpointStatus"]
        XCTAssertTrue(checkpoint.waitForExistence(timeout: 3))
        XCTAssertGreaterThan(checkpoint.frame.minY, stop.frame.maxY + 10)
        captureNote(app, "Continuous recording")
        pause.tap()
        XCTAssertEqual(pause.label, "ဆက်မှတ်ရန်")
        XCTAssertEqual(pause.frame.size, stop.frame.size)
        captureNote(app, "Paused recording")
        pause.tap()
        app.buttons["record"].tap()
        XCTAssertTrue(app.descendants(matching: .any)["noteSaved"].firstMatch.waitForExistence(timeout: 5))
        XCTAssertFalse(app.buttons["closeTranscript"].exists)
        XCTAssertFalse(app.buttons["transcriptModel"].exists)
        app.buttons["expandTranscript"].firstMatch.tap()
        let paragraph = app.staticTexts["longParagraph-1"]
        XCTAssertTrue(paragraph.waitForExistence(timeout: 5))
        XCTAssertEqual(paragraph.label, "ရန်ကုန်မှာ စနေနေ့ မနက် ကိုးနာရီ စပါမယ်။")
        XCTAssertTrue(app.buttons["readNote"].firstMatch.isHittable)
        captureNote(app, "Long note reader")
        app.buttons["copyFullTranscript"].tap()
        XCTAssertEqual(app.buttons["copyFullTranscript"].label, "Copied")
        app.buttons["closeTranscript"].tap()
        XCTAssertTrue(app.buttons["expandTranscript"].waitForExistence(timeout: 4))
        XCTAssertEqual(app.staticTexts["transcript"].firstMatch.label, text.replacingOccurrences(of: "\n\n", with: "\n"))
        captureNote(app, "Long note history")
        app.buttons["voiceNotesSettings"].tap()
        let filter = app.descendants(matching: .any)["filterContinuous"].firstMatch
        XCTAssertEqual(filter.label, "Continuous Notes Only")
        filter.tap()
        XCTAssertTrue(app.buttons["showAllNotes"].waitForExistence(timeout: 3))
        app.buttons["showAllNotes"].tap()
        app.buttons["expandTranscript"].firstMatch.tap()
        XCTAssertTrue(paragraph.waitForExistence(timeout: 3))
        app.buttons["closeTranscript"].tap()
        XCTAssertTrue(continuous.waitForExistence(timeout: 4))
        app.buttons["record"].tap()
        XCTAssertTrue(app.staticTexts["liveTranscript"].waitForExistence(timeout: 4))
        XCTAssertFalse(continuous.exists)
        XCTAssertFalse(pause.exists)
        app.buttons["record"].tap()
        XCTAssertTrue(continuous.waitForExistence(timeout: 4))
    }

    func testReaderSwipeBackToEmptyRecorder() throws {
        let app = try launchCalendarHistory(days: 0)
        let speaker = app.buttons["openReadAloud"]
        XCTAssertTrue(speaker.waitForExistence(timeout: 8))
        speaker.tap()
        XCTAssertTrue(app.textViews["readerText"].waitForExistence(timeout: 4))
        XCTAssertFalse(app.buttons["record"].exists)
        let edge = app.coordinate(withNormalizedOffset: CGVector(dx: 0.01, dy: 0.5))
        edge.press(forDuration: 0.1, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.85, dy: 0.5)))
        XCTAssertTrue(app.buttons["record"].waitForExistence(timeout: 4))
        XCTAssertTrue(speaker.isHittable)
    }

    func testReaderPlayAtLargeTextSize() {
        let app = XCUIApplication()
        app.launchArguments = ["-lastMBoardTab", "notes", "-UIPreferredContentSizeCategoryName", "UICTContentSizeCategoryAccessibilityXL"]
        app.launch()
        app.buttons["openReadAloud"].tap()
        let play = app.buttons["readerPlay"]
        XCTAssertTrue(play.waitForExistence(timeout: 4))
        for _ in 0..<3 where !play.isHittable { app.swipeUp() }
        XCTAssertEqual(play.label, "အသံထွက်ဖတ်ပါ")
        XCTAssertTrue(app.frame.contains(play.frame))
        let shot = XCTAttachment(screenshot: app.screenshot())
        shot.name = "MSpeech reader at large text size"
        shot.lifetime = .keepAlways
        add(shot)
    }

    func testReaderPastePauseUndoAndModeSwitch() throws {
        let source = "မင်္ဂလာပါ။ Hello world. Please read this message aloud."
        let app = try noteApp(["id": UUID().uuidString, "created": 1, "text": source])
        app.buttons["စာကို ကူးယူရန်"].tap()
        let reader = app.buttons["openReadAloud"]
        XCTAssertTrue(reader.isHittable)
        XCTAssertEqual(reader.label, "အသံထွက်ဖတ်ရန်")
        reader.tap()
        let play = app.buttons["readerPlay"]
        XCTAssertTrue(play.waitForExistence(timeout: 4))
        XCTAssertEqual(play.label, "အသံထွက်ဖတ်ပါ")
        XCTAssertGreaterThanOrEqual(play.frame.height, 44)
        XCTAssertFalse(play.isEnabled)
        XCTAssertFalse(app.keyboards.firstMatch.exists)
        app.buttons["readerPaste"].tap()
        let field = app.textViews["readerText"]
        // The editor already exists while the system Paste button loads its text.
        let pasted = expectation(for: NSPredicate(format: "value == %@", source), evaluatedWith: field)
        wait(for: [pasted], timeout: 5)
        let shot = XCTAttachment(screenshot: app.screenshot())
        shot.name = "MSpeech Lite reader"
        shot.lifetime = .keepAlways
        add(shot)
        play.tap()
        XCTAssertTrue(app.buttons["readerStop"].waitForExistence(timeout: 5))
        let preparing = XCTAttachment(screenshot: app.screenshot())
        preparing.name = "Reader preparing"
        preparing.lifetime = .keepAlways
        add(preparing)
        XCTAssertTrue(app.buttons.matching(NSPredicate(format: "label == 'Pause'")).firstMatch.waitForExistence(timeout: 40))
        XCTAssertTrue(app.staticTexts["အသံထွက်ဖတ်နေသည်"].exists)
        play.tap()
        XCTAssertEqual(play.label, "Resume")
        app.buttons["readerStop"].tap()
        let clear = app.buttons["readerClear"]
        clear.tap()
        XCTAssertFalse(play.isEnabled)
        clear.tap()
        XCTAssertEqual(field.value as? String, source)
        play.tap()
        app.navigationBars.buttons.element(boundBy: 0).tap()
        XCTAssertTrue(reader.waitForExistence(timeout: 4))
        XCTAssertEqual(app.staticTexts["transcript"].label, source)
        reader.tap()
        XCTAssertTrue(field.waitForExistence(timeout: 4))
        XCTAssertFalse(app.buttons["readerStop"].exists)
        XCTAssertEqual(field.value as? String, source)
    }

    func testNotePlaybackAndCachedTranslation() throws {
        let source = "မင်္ဂလာပါ။ ဒီနေ့ ရုံးမသွားဘူး။"
        let digest = Data(SHA256.hash(data: Data(source.utf8))).base64EncodedString()
        let app = try noteApp(["id": UUID().uuidString, "created": 1, "text": source,
                               "translations": ["en/\(digest)": "Hello. I won't go to work today."]])
        app.buttons["readNote"].tap()
        XCTAssertTrue(app.buttons["pauseNote"].waitForExistence(timeout: 5))
        let preparing = XCTAttachment(screenshot: app.screenshot())
        preparing.name = "Note preparing"
        preparing.lifetime = .keepAlways
        add(preparing)
        app.buttons["pauseNote"].tap()
        XCTAssertEqual(app.staticTexts["noteSpeechStatus"].label, "Paused")
        app.buttons["toggleTranslation"].tap()
        app.buttons["readTranslation"].tap()
        XCTAssertTrue(app.staticTexts.matching(NSPredicate(format: "label == 'အသံထွက်ဖတ်နေသည်'"))
            .firstMatch.waitForExistence(timeout: 40))
        app.buttons["toggleTranslation"].tap()
        XCTAssertTrue(app.buttons["stopNote"].waitForNonExistence(timeout: 3))
        XCTAssertEqual(app.staticTexts["transcript"].label, source)
    }

    private func requireNoteModel() throws {
        guard let group = ProcessInfo.processInfo.environment["MBOARD_DICTATION_TEST_GROUP"],
              TranslationModel(root: URL(fileURLWithPath: group)
                .appendingPathComponent("Library/Application Support/Translation/English")).installed else {
            throw XCTSkip("Requires a simulator with the shared English model installed.")
        }
    }

    func testTranslateFromExpandedNote() throws {
        try requireNoteModel()
        let source = Array(repeating: "ဒီနေ့ ရုံးမသွားဘူး။", count: 6).joined(separator: "\n")
        let expected = Array(repeating: "I won't go to work today.", count: 6).joined(separator: "\n")
        let app = try noteApp(["id": UUID().uuidString, "created": 1, "text": source], modelAvailable: true)
        let expand = app.buttons["expandTranscript"]
        XCTAssertTrue(expand.waitForExistence(timeout: 6))
        expand.tap()
        app.buttons["toggleFullTranslation"].tap()
        let translated = app.staticTexts["fullTranslation"]
        XCTAssertTrue(translated.waitForExistence(timeout: 20))
        XCTAssertEqual(translated.label, expected)
        app.buttons["closeTranscript"].tap()
        XCTAssertTrue(app.staticTexts["translationResult"].waitForExistence(timeout: 4))
        XCTAssertEqual(app.buttons["toggleTranslation"].label, "Hide English translation")
    }

    func testUnsavedTranslationCanBeCopiedAndRetriedInReader() throws {
        try requireNoteModel()
        let source = Array(repeating: "ဒီနေ့ ရုံးမသွားဘူး။", count: 6).joined(separator: "\n")
        let expected = Array(repeating: "I won't go to work today.", count: 6).joined(separator: "\n")
        let app = try noteApp(["id": UUID().uuidString, "created": 1, "text": source],
                              modelAvailable: true, failFirstSave: true)
        app.buttons["toggleTranslation"].tap()
        let retry = app.buttons["retrySaveTranslation"]
        XCTAssertTrue(retry.waitForExistence(timeout: 20))
        app.buttons["expandTranscript"].tap()
        XCTAssertTrue(app.staticTexts["fullTranslation"].waitForExistence(timeout: 5))
        XCTAssertEqual(app.staticTexts["fullTranslation"].label, expected)
        app.buttons["copyFullTranslation"].tap()
        XCTAssertEqual(app.buttons["copyFullTranslation"].label, "Copied")
        let readerRetry = app.buttons["retrySaveFullTranslation"]
        readerRetry.tap()
        XCTAssertTrue(readerRetry.waitForNonExistence(timeout: 3))
        app.buttons["closeTranscript"].tap()
        XCTAssertEqual(app.staticTexts["translationResult"].label, expected)
        XCTAssertFalse(retry.exists)
    }

    func testSavedNoteTranslationAndModelRemoval() throws {
        try requireNoteModel()
        let source = "ဒီနေ့ ရုံးမသွားဘူး။\n\nကိုအောင်ကို ဖုန်းဆက်ပေးပါလား။"
        let expected = "I won't go to work today.\n\nPlease call Ko Aung."
        let app = try noteApp(["id": UUID().uuidString, "created": 1, "text": "Original",
                               "alternatives": [["model": ["repositoryID": "example/old"], "text": source]]],
                              modelAvailable: true)
        let toggle = app.buttons["toggleTranslation"]
        XCTAssertTrue(toggle.waitForExistence(timeout: 6))
        toggle.tap()
        let result = app.staticTexts["translationResult"]
        XCTAssertTrue(result.waitForExistence(timeout: 20))
        XCTAssertEqual(result.label, expected)
        XCTAssertEqual(app.staticTexts["transcript"].label, source)
        let shot = XCTAttachment(screenshot: app.screenshot())
        shot.name = "Translated MSpeech Lite note"
        shot.lifetime = .keepAlways
        add(shot)
        app.buttons["copyTranslation"].tap()
        XCTAssertEqual(app.buttons["copyTranslation"].label, "Copied")
        toggle.tap()
        XCTAssertTrue(result.waitForNonExistence(timeout: 3))

        app.terminate()
        app.launchEnvironment["MSPEECH_UI_TEST_TRANSCRIPTS"] = "reload"
        app.launchEnvironment["MBOARD_TEST_NOTE_NO_MODEL"] = "1"
        app.launch()
        XCTAssertTrue(toggle.waitForExistence(timeout: 6))
        toggle.tap()
        XCTAssertTrue(result.waitForExistence(timeout: 3))
        XCTAssertEqual(result.label, expected)
        app.buttons["transcriptModel"].tap()
        app.buttons["Freococo"].tap()
        XCTAssertTrue(app.buttons["downloadTranslationModel"].waitForExistence(timeout: 3))
        XCTAssertFalse(result.exists)
        XCTAssertEqual(app.staticTexts["transcript"].label, "Original")
        app.buttons["transcriptModel"].tap()
        app.buttons["old"].tap()
        XCTAssertEqual(result.label, expected)
    }

    func testCancelledNotePackWaitsForRetry() throws {
        guard #available(iOS 18, *) else { throw XCTSkip("Apple Translation requires iOS 18") }
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments = ["-lastMBoardTab", "notes", "-notes.translation.lastSuccessfulTarget", "ja"]
        app.launchEnvironment["MSPEECH_UI_TEST_CANCEL_PACK"] = "1"
        app.launchEnvironment["MSPEECH_UI_TEST_TRANSCRIPTS"] = """
        [{"id":"\(UUID())","created":90000,"text":"မင်္ဂလာပါ","translations":{"en/aQH2BtbShUjHvywLvCsLC9Z/i+QmU9PP8y2irIy6PAs=":"Hello"}}]
        """
        app.launch()
        let toggle = app.buttons["toggleTranslation"]
        XCTAssertTrue(toggle.waitForExistence(timeout: 6))
        toggle.tap()
        let retry = app.buttons["retryTranslation"]
        XCTAssertTrue(retry.waitForExistence(timeout: 5))
        XCTAssertTrue(app.staticTexts["ဘာသာပြန်ခြင်း ဆက်မလုပ်ခဲ့ပါ"].exists)
        toggle.tap()
        XCTAssertTrue(retry.waitForNonExistence(timeout: 3))
        toggle.tap()
        XCTAssertTrue(retry.waitForExistence(timeout: 3))
        XCTAssertFalse(app.staticTexts["translationResult"].exists)
        retry.tap()
        let result = app.staticTexts["translationResult"]
        XCTAssertTrue(result.waitForExistence(timeout: 4))
        XCTAssertEqual(result.label, "こんにちは")
        XCTAssertEqual(app.staticTexts["transcript"].label, "မင်္ဂလာပါ")
    }

    func testTranslationOnlyOverflowAndCachedLanguagesInReader() throws {
        let source = "မင်္ဂလာပါ။"
        let digest = Data(SHA256.hash(data: Data(source.utf8))).base64EncodedString()
        let english = (1...9).map { "Line \($0)" }.joined(separator: "\n")
        let app = try noteApp(["id": UUID().uuidString, "created": 1, "text": source,
                               "translations": ["en/\(digest)": english, "ja/\(digest)": "こんにちは。"]])
        let toggle = app.buttons["toggleTranslation"]
        XCTAssertTrue(toggle.waitForExistence(timeout: 6))
        XCTAssertFalse(app.buttons["expandTranscript"].exists)
        toggle.tap()
        let expand = app.buttons["expandTranscript"]
        XCTAssertTrue(expand.waitForExistence(timeout: 4))
        expand.tap()
        let full = app.staticTexts["fullTranslation"]
        XCTAssertTrue(full.waitForExistence(timeout: 4))
        XCTAssertEqual(full.label, english)
        XCTAssertEqual(app.staticTexts["fullTranscript"].label, source)
        app.buttons["copyFullTranslation"].tap()
        XCTAssertEqual(app.buttons["copyFullTranslation"].label, "Copied")
        app.buttons["toggleFullTranslation"].tap()
        XCTAssertTrue(full.waitForNonExistence(timeout: 3))
        app.buttons["toggleFullTranslation"].tap()
        XCTAssertTrue(full.waitForExistence(timeout: 3))
        if #available(iOS 18, *) {
            app.buttons["fullTranslationLanguage"].tap()
            app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Japanese'")).firstMatch.tap()
            XCTAssertEqual(full.label, "こんにちは。")
        }
        app.buttons["closeTranscript"].tap()
        if #available(iOS 18, *) {
            XCTAssertTrue(expand.waitForNonExistence(timeout: 3))
            XCTAssertEqual(app.staticTexts["translationResult"].label, "こんにちは。")
            toggle.tap()
            toggle.tap()
            XCTAssertEqual(app.staticTexts["translationResult"].label, "こんにちは。")
        }
    }

    private func recordedNote(continuous: Bool) throws -> XCUIApplication {
        let sections: [[String: Any]] = [
            ["start": 0, "end": 2, "paragraph": true],
            ["start": 2, "end": 4.65, "paragraph": true]
        ]
        return try noteApp(["id": UUID().uuidString, "created": 1, "text": "First paragraph\n\nSecond paragraph",
                            "duration": 4.65, "continuous": continuous, "recording": ["sections": sections]])
    }

    func testOriginalPlaybackFromHistoryCard() throws {
        let app = try recordedNote(continuous: true)
        app.buttons["playOriginal"].tap()
        let pause = app.buttons["pauseOriginal"]
        XCTAssertTrue(pause.waitForExistence(timeout: 3))
        pause.tap()
        XCTAssertFalse(app.buttons["closeTranscript"].exists)
        captureNote(app, "Continuous note playback in history")
        app.buttons["stopOriginal"].tap()
        XCTAssertFalse(pause.exists)
    }

    func testOriginalPlaybackSearchAndEdit() throws {
        let app = try recordedNote(continuous: true)
        app.buttons["expandTranscript"].tap()
        XCTAssertTrue(app.buttons["editLongNote"].waitForExistence(timeout: 5))
        captureNote(app, "Recorded note details")
        XCTAssertFalse(app.buttons["readNote"].exists)
        let waveform = app.buttons["playFullOriginal"]
        XCTAssertTrue(waveform.wait(for: \.isHittable, toEqual: true, timeout: 4))
        waveform.tap()
        XCTAssertTrue(app.buttons["stopOriginal"].waitForExistence(timeout: 3))
        app.buttons["stopOriginal"].tap()
        app.buttons["searchNote"].tap()
        let field = app.textFields["noteSearchText"]
        field.tap()
        field.typeText("Second")
        let line = app.descendants(matching: .any)["longParagraph-1"].firstMatch
        line.tap()
        let pause = app.buttons["pauseOriginal"]
        XCTAssertTrue(pause.waitForExistence(timeout: 3))
        pause.tap()
        XCTAssertTrue(line.isSelected)
        captureNote(app, "Playback from search")
        app.buttons["closeNoteSearch"].tap()
        app.buttons["editLongNote"].tap()
        let play = app.buttons["Play Original"]
        XCTAssertTrue(play.waitForExistence(timeout: 4))
        XCTAssertGreaterThanOrEqual(play.frame.height, 43.99)
        XCTAssertTrue(play.isHittable)
        captureNote(app, "Editor Play Original")
        play.tap()
        XCTAssertTrue(pause.waitForExistence(timeout: 3))
        pause.tap()
        captureNote(app, "Editor playback")
        app.buttons["stopOriginal"].tap()
        XCTAssertTrue(play.waitForExistence(timeout: 3))
        app.buttons["Cancel"].tap()
        XCTAssertTrue(waveform.waitForExistence(timeout: 4))
        XCTAssertFalse(app.buttons["readNote"].exists)
        waveform.tap()
        XCTAssertTrue(pause.waitForExistence(timeout: 3))
        app.buttons["stopOriginal"].tap()
    }

    func testOriginalRecordingSettingsAndDeletion() throws {
        let app = try recordedNote(continuous: false)
        app.buttons["voiceNotesSettings"].tap()
        app.buttons["originalRecordings"].tap()
        XCTAssertTrue(app.descendants(matching: .any)["7 days"].firstMatch.waitForExistence(timeout: 4))
        app.descendants(matching: .any)["7 days"].firstMatch.tap()
        captureNote(app, "Recording retention")
        app.descendants(matching: .any)["Off"].firstMatch.tap()
        app.buttons["closeRecordings"].tap()
        app.buttons["playOriginal"].tap()
        let pause = app.buttons["pauseOriginal"]
        XCTAssertTrue(pause.waitForExistence(timeout: 3))
        pause.tap()
        captureNote(app, "Original note")
        app.buttons["transcriptActions"].tap()
        XCTAssertTrue(app.buttons["Delete Recording…"].waitForExistence(timeout: 3))
        XCTAssertTrue(app.buttons["Share Text"].exists)
        XCTAssertTrue(app.buttons["Delete Note…"].exists)
        let order = ["Edit", "Share Text", "Delete Recording…", "Delete Note…"]
        for (first, next) in zip(order, order.dropFirst()) {
            XCTAssertLessThan(app.buttons[first].frame.midY, app.buttons[next].frame.midY)
        }
        captureNote(app, "Note menu")
        XCTAssertFalse(app.buttons["Read Aloud"].exists)
        app.buttons["Delete Recording…"].tap()
        app.alerts.buttons["Delete Recording"].tap()
        XCTAssertTrue(app.buttons["readNote"].waitForExistence(timeout: 4))
        XCTAssertFalse(app.buttons["playOriginal"].exists)
        XCTAssertFalse(pause.exists)
        XCTAssertTrue(app.staticTexts["transcript"].label.contains("First paragraph"))
    }

    func testPreviousTranscriptChoiceRemainsReadable() {
        let app = XCUIApplication()
        app.launchArguments = ["-lastMBoardTab", "notes"]
        app.launchEnvironment["MSPEECH_UI_TEST_TRANSCRIPTS"] = """
        [{"id":"\(UUID())","created":1,"text":"Original","alternatives":[{"model":{"repositoryID":"example/old"},"text":"Saved choice"}],"selectedModel":{"repositoryID":"example/old"}}]
        """
        app.launch()
        let transcript = app.staticTexts["transcript"].firstMatch
        XCTAssertTrue(transcript.waitForExistence(timeout: 5))
        XCTAssertEqual(transcript.label, "Saved choice")
        app.buttons["transcriptModel"].tap()
        app.buttons["Freococo"].tap()
        XCTAssertEqual(transcript.label, "Original")
    }

    func testLongSelectedVersionExpandsAndShortOriginalFits() {
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments = ["-lastMBoardTab", "notes"]
        let text = Array(repeating: "မင်္ဂလာပါ။ ဒီနေ့ ရာသီဥတု သာယာပါတယ်။", count: 12).joined(separator: " ")
        app.launchEnvironment["MSPEECH_UI_TEST_TRANSCRIPTS"] = """
        [{"id":"\(UUID())","created":1,"text":"Original","alternatives":[{"model":{"repositoryID":"example/old"},"text":"\(text)"}],"selectedModel":{"repositoryID":"example/old"}}]
        """
        app.launch()
        let expand = app.buttons["expandTranscript"]
        XCTAssertTrue(expand.waitForExistence(timeout: 5))
        let preview = app.staticTexts["transcript"]
        let height = preview.frame.height
        expand.tap()
        let full = app.staticTexts["fullTranscript"]
        XCTAssertTrue(full.waitForExistence(timeout: 5))
        XCTAssertEqual(full.label, text)
        XCTAssertGreaterThan(full.frame.height, height)
        let reader = XCTAttachment(screenshot: app.screenshot())
        reader.name = "Full transcript"
        reader.lifetime = .keepAlways
        add(reader)
        let copy = app.buttons["copyFullTranscript"]
        XCTAssertLessThan(app.buttons["closeTranscript"].frame.maxX, copy.frame.minX)
        copy.tap()
        XCTAssertEqual(copy.label, "Copied")
        app.buttons["closeTranscript"].tap()
        XCTAssertTrue(expand.waitForExistence(timeout: 5))
        app.buttons["transcriptModel"].tap()
        app.buttons["Freococo"].tap()
        XCTAssertTrue(expand.waitForNonExistence(timeout: 5))
        XCTAssertEqual(preview.label, "Original")
    }

    // The debug simulator app stores this fixture in its own temporary directory.
    private func launchCalendarHistory(days: Int, largeText: Bool = false, liveDraft: String? = nil, recorderError: String? = nil) throws -> XCUIApplication {
        let calendar = Calendar(identifier: .gregorian)
        let newest = try XCTUnwrap(calendar.date(from: DateComponents(year: 2026, month: 3, day: 1, hour: 12)))
        var entries = [[String: Any]]()
        for offset in 0..<days {
            let day = try XCTUnwrap(calendar.date(byAdding: .day, value: -offset, to: newest))
            for row in 0..<(offset == 0 ? 1 : 8) {
                entries.append(["id": UUID().uuidString, "text": "မှတ်တမ်း \(offset) · \(row)",
                                "created": day.addingTimeInterval(Double(-row * 60)).timeIntervalSinceReferenceDate])
            }
        }
        let app = XCUIApplication()
        app.launchEnvironment["MBOARD_TEST_LIVE_DRAFT"] = liveDraft
        app.launchEnvironment["MBOARD_TEST_RECORDER_ERROR"] = recorderError
        app.launchEnvironment["MSPEECH_UI_TEST_TRANSCRIPTS"] = String(decoding: try JSONSerialization.data(withJSONObject: entries), as: UTF8.self)
        app.launchArguments = ["-lastMBoardTab", "notes"]
        if largeText {
            app.launchArguments += ["-UIPreferredContentSizeCategoryName", "UICTContentSizeCategoryAccessibilityXL"]
        }
        app.launch()
        return app
    }

    func testBrandHeadersAfterScrolling() throws {
        continueAfterFailure = false
        let app = try launchCalendarHistory(days: 7)
        var keyboardHeader: CGRect?
        for tab in ["MBoard", "MSpeech"] {
            app.mboardTab(tab).tap()
            let bar = app.navigationBars.firstMatch
            let header = bar.descendants(matching: .any)["mboardHeader"].firstMatch
            XCTAssertTrue(header.waitForExistence(timeout: 5))
            let initial = header.frame
            XCTAssertGreaterThan(initial.width, 100, "The brand name must fit beside its mark.")
            app.swipeUp()
            XCTAssertEqual(header.frame, initial)
            let shot = XCTAttachment(screenshot: app.screenshot())
            shot.name = "\(tab) scrolled header"
            shot.lifetime = .keepAlways
            add(shot)
            if let keyboardHeader {
                XCTAssertEqual(header.frame.minX, keyboardHeader.minX, accuracy: 1)
                XCTAssertEqual(header.frame.midY, keyboardHeader.midY, accuracy: 1)
                XCTAssertEqual(header.frame.height, keyboardHeader.height, accuracy: 1)
                XCTAssertLessThan(header.frame.maxX, bar.buttons["historyCalendar"].frame.minX)
            } else {
                keyboardHeader = initial
            }
        }
    }

    func testRecorderToastOverHistory() throws {
        continueAfterFailure = false
        let app = try launchCalendarHistory(days: 2, liveDraft: "စမ်းသပ်ချက်")
        let record = app.buttons["record"]
        XCTAssertTrue(record.waitForExistence(timeout: 8))
        let original = record.frame
        record.tap()
        XCTAssertTrue(app.staticTexts["liveTranscript"].waitForExistence(timeout: 5))
        record.tap()
        let toast = app.staticTexts["recorderNotice"]
        XCTAssertTrue(toast.waitForExistence(timeout: 2))
        XCTAssertTrue(toast.label.contains("စကားသံ မကြားရပါ"))
        XCTAssertGreaterThan(toast.frame.minY, app.navigationBars.firstMatch.frame.maxY)
        XCTAssertLessThan(toast.frame.maxY, app.frame.midY)
        XCTAssertEqual(record.frame, original)
        let shot = XCTAttachment(screenshot: app.screenshot())
        shot.name = "No speech over history"
        shot.lifetime = .keepAlways
        add(shot)
        XCTAssertTrue(toast.waitForNonExistence(timeout: 6))
        XCTAssertEqual(record.frame, original)
    }

    func testRecorderPermissionToast() throws {
        continueAfterFailure = false
        let app = try launchCalendarHistory(days: 0, recorderError: "permission")
        let record = app.buttons["record"]
        XCTAssertTrue(record.waitForExistence(timeout: 8))
        let original = record.frame
        record.tap()
        let settings = app.buttons["recorderSettings"]
        XCTAssertTrue(settings.waitForExistence(timeout: 3))
        XCTAssertLessThan(settings.frame.maxY, original.minY)
        XCTAssertEqual(record.frame, original)
        let shot = XCTAttachment(screenshot: app.screenshot())
        shot.name = "Microphone permission"
        shot.lifetime = .keepAlways
        add(shot)
        XCTAssertFalse(settings.waitForNonExistence(timeout: 5))
        app.buttons["dismissRecorderNotice"].tap()
        XCTAssertTrue(settings.waitForNonExistence(timeout: 2))
        XCTAssertEqual(record.frame, original)
    }

    func testRecorderPermissionAtAccessibilitySizeOpensSettings() throws {
        continueAfterFailure = false
        let app = try launchCalendarHistory(days: 1, largeText: true, recorderError: "permission")
        let record = app.buttons["record"]
        XCTAssertTrue(record.waitForExistence(timeout: 8))
        record.tap()
        let settings = app.buttons["recorderSettings"]
        XCTAssertTrue(settings.waitForExistence(timeout: 3))
        XCTAssertTrue(settings.isHittable)
        XCTAssertTrue(app.buttons["dismissRecorderNotice"].isHittable)
        let shot = XCTAttachment(screenshot: app.screenshot())
        shot.name = "Permission with large text"
        shot.lifetime = .keepAlways
        add(shot)
        settings.tap()
        XCTAssertTrue(XCUIApplication(bundleIdentifier: "com.apple.Preferences").wait(for: .runningForeground, timeout: 8))
        app.activate()
    }

    func testRecorderUnsavedNoteRecovery() throws {
        continueAfterFailure = false
        let app = try launchCalendarHistory(days: 1, recorderError: "unsaved")
        let record = app.buttons["record"]
        XCTAssertTrue(record.waitForExistence(timeout: 8))
        record.tap()
        let retry = app.buttons["retrySaveTranscript"]
        XCTAssertTrue(retry.waitForExistence(timeout: 4))
        XCTAssertFalse(record.isEnabled)
        XCTAssertLessThan(retry.frame.maxY, record.frame.minY)
        retry.tap()
        XCTAssertTrue(retry.waitForNonExistence(timeout: 3))
        XCTAssertTrue(record.isEnabled)
        XCTAssertEqual(app.staticTexts["transcript"].firstMatch.label, "မင်္ဂလာပါ။")
    }

    func testNoteSelectionUsesAvailableWidth() throws {
        continueAfterFailure = false
        let app = try launchCalendarHistory(days: 3)
        XCTAssertTrue(app.buttons["record"].waitForExistence(timeout: 8))
        let summaries = app.buttons.matching(identifier: "noteSummary")
        guard UIDevice.current.userInterfaceIdiom == .pad && app.frame.width >= 760 else {
            XCTAssertFalse(summaries.firstMatch.exists)
            XCTAssertGreaterThan(app.staticTexts.matching(identifier: "transcript").count, 1)
            return
        }
        let next = summaries.element(boundBy: 1)
        let detail = app.staticTexts["transcript"]
        XCTAssertTrue(next.waitForExistence(timeout: 3))
        XCTAssertLessThan(next.frame.maxX, detail.frame.minX)
        XCTAssertEqual(detail.label, "မှတ်တမ်း 0 · 0")
        next.tap()
        XCTAssertEqual(detail.label, "မှတ်တမ်း 1 · 0")
        XCTAssertTrue(next.isSelected)
        let shot = XCTAttachment(screenshot: app.screenshot())
        shot.name = "Tablet note selection"
        shot.lifetime = .keepAlways
        add(shot)
        app.buttons["transcriptActions"].tap()
        app.buttons["Edit"].tap()
        let field = app.textViews["editTranscript"]
        XCTAssertTrue(field.waitForExistence(timeout: 5))
        XCTAssertEqual(field.value as? String, "မှတ်တမ်း 1 · 0")
        app.buttons["Cancel"].tap()
        XCTAssertEqual(detail.label, "မှတ်တမ်း 1 · 0")
    }

    func testHistoryScrollsPastMicrophone() throws {
        continueAfterFailure = false
        let app = try launchCalendarHistory(days: 3)
        let record = app.buttons["record"]
        XCTAssertTrue(record.waitForExistence(timeout: 8))
        let position = record.frame
        let shot = XCTAttachment(screenshot: app.screenshot())
        shot.name = "01-floating-microphone"
        shot.lifetime = .keepAlways
        add(shot)

        let split = app.buttons.matching(identifier: "noteSummary").firstMatch.exists
        let last = split ? app.buttons.matching(NSPredicate(format: "identifier == 'noteSummary' AND label CONTAINS 'မှတ်တမ်း 2 · 7'")).firstMatch
            : app.staticTexts["မှတ်တမ်း 2 · 7"]
        for _ in 0..<8 {
            if last.isHittable && last.frame.maxY < position.minY { break }
            if split { app.buttons.matching(identifier: "noteSummary").firstMatch.swipeUp() }
            else { app.swipeUp() }
        }
        XCTAssertTrue(last.isHittable)
        XCTAssertLessThan(last.frame.maxY, position.minY)
        XCTAssertEqual(record.frame, position)
        XCTAssertTrue(record.isHittable)
    }

    func testCircularRecordingControlAndLiveDraft() throws {
        continueAfterFailure = false
        let text = "မင်္ဂလာပါ။ ဒီနေ့ ရာသီဥတု သာယာပါတယ်။"
        let app = try launchCalendarHistory(days: 1, liveDraft: text)
        let record = app.buttons["record"]
        XCTAssertTrue(record.waitForExistence(timeout: 8))
        let idle = record.frame
        XCTAssertEqual(idle.width, idle.height, accuracy: 1)
        XCTAssertEqual(record.label, "တို့ပြီး ပြောပါ")
        record.tap()
        let draft = app.staticTexts["liveTranscript"]
        XCTAssertTrue(draft.waitForExistence(timeout: 5))
        XCTAssertEqual(draft.label, text)
        XCTAssertFalse(app.buttons["openReadAloud"].exists)
        XCTAssertEqual(record.label, "အသံသွင်းခြင်း ရပ်ရန်")
        XCTAssertEqual(record.frame.size, idle.size)
        XCTAssertGreaterThanOrEqual(draft.frame.minY - app.navigationBars.firstMatch.frame.maxY, 20)
        let shot = XCTAttachment(screenshot: app.screenshot())
        shot.name = "Live draft and waveform"
        shot.lifetime = .keepAlways
        add(shot)
        record.tap()
        XCTAssertTrue(draft.waitForNonExistence(timeout: 5))
        XCTAssertEqual(record.label, "တို့ပြီး ပြောပါ")
    }

    func testSwitchingTabsStopsStandaloneRecording() throws {
        continueAfterFailure = false
        let app = try launchCalendarHistory(days: 1, liveDraft: "မင်္ဂလာပါ")
        let record = app.buttons["record"]
        record.tap()
        XCTAssertTrue(app.staticTexts["liveTranscript"].waitForExistence(timeout: 5))
        app.mboardTab("MBoard").tap()
        XCTAssertTrue(app.textViews["practice"].waitForExistence(timeout: 5))
        app.mboardTab("MSpeech").tap()
        XCTAssertTrue(record.waitForExistence(timeout: 5))
        XCTAssertEqual(record.label, "တို့ပြီး ပြောပါ")
        XCTAssertFalse(app.staticTexts["liveTranscript"].exists)
        XCTAssertEqual(app.staticTexts.matching(identifier: "transcript").count, 1)
        app.mboardTab("MBoard").tap()
    }

    func testHistoryRecordingControlAndSupportEmail() throws {
        continueAfterFailure = false
        let app = try launchCalendarHistory(days: 7)
        let record = app.buttons["record"]
        XCTAssertTrue(record.waitForExistence(timeout: 8))
        XCTAssertTrue(record.isHittable)
        XCTAssertGreaterThanOrEqual(record.frame.height, 44)
        XCTAssertEqual(record.frame.midX, app.windows.firstMatch.frame.midX, accuracy: 2)
        let tab = app.mboardTab("MSpeech")
        if tab.exists && tab.frame.midY > record.frame.midY {
            XCTAssertGreaterThanOrEqual(tab.frame.minY - record.frame.maxY, 18)
        }
        let bar = app.navigationBars.firstMatch
        let header = bar.descendants(matching: .any)["mboardHeader"].firstMatch
        XCTAssertLessThan(header.frame.maxX, bar.buttons["historyCalendar"].frame.minX)
        XCTAssertFalse(bar.buttons["openReadAloud"].exists)
        let reader = app.buttons["openReadAloud"]
        let continuous = app.buttons["continuousRecord"]
        XCTAssertLessThan(reader.frame.maxX, record.frame.minX)
        XCTAssertLessThan(record.frame.maxX, continuous.frame.minX)
        XCTAssertEqual(reader.frame.midY, record.frame.midY, accuracy: 1)
        let history = XCTAttachment(screenshot: app.screenshot())
        history.name = "Recording above tabs"
        history.lifetime = .keepAlways
        add(history)

        app.buttons["voiceNotesSettings"].tap()
        app.buttons["appInformation"].tap()
        let email = app.descendants(matching: .any)["supportEmail"].firstMatch
        let copy = app.buttons["copySupportEmail"]
        XCTAssertTrue(copy.waitForExistence(timeout: 5))
        XCTAssertEqual(email.label, "eimg@fairwayweb.com")
        XCTAssertEqual(copy.label, "Copy Email Address")
        XCTAssertLessThan(email.frame.height, 80)
        XCTAssertEqual(email.frame.midY, copy.frame.midY, accuracy: 3)
        XCTAssertLessThanOrEqual(email.frame.maxX, copy.frame.minX)
        let support = XCTAttachment(screenshot: app.screenshot())
        support.name = "Inline copy"
        support.lifetime = .keepAlways
        add(support)
        copy.tap()
        XCTAssertEqual(copy.label, "Email Address Copied")
        XCTAssertTrue(app.navigationBars["Help & Info"].exists)
        XCTAssertTrue(app.buttons.matching(NSPredicate(format: "label == 'Copy Email Address'"))
            .firstMatch.waitForExistence(timeout: 8))
    }

    func testHistoryRecordingControlAtAccessibilitySize() throws {
        continueAfterFailure = false
        let app = try launchCalendarHistory(days: 1, largeText: true)
        let record = app.buttons["record"]
        XCTAssertTrue(record.waitForExistence(timeout: 8))
        XCTAssertTrue(record.isHittable)
        XCTAssertTrue(app.windows.firstMatch.frame.contains(record.frame))
        let shot = XCTAttachment(screenshot: app.screenshot())
        shot.name = "Accessibility layout"
        shot.lifetime = .keepAlways
        add(shot)
        app.buttons["voiceNotesSettings"].tap()
        let info = app.buttons["appInformation"]
        for _ in 0..<5 where !info.exists || !info.isHittable { app.swipeUp() }
        XCTAssertTrue(info.isHittable)
        info.tap()
        let copy = app.buttons["copySupportEmail"]
        for _ in 0..<5 where !copy.isHittable { app.swipeUp() }
        XCTAssertTrue(copy.isHittable)
        let email = app.descendants(matching: .any)["supportEmail"].firstMatch
        XCTAssertTrue(email.isHittable)
        XCTAssertLessThan(email.frame.height, 200)
        XCTAssertLessThanOrEqual(email.frame.maxX, copy.frame.minX)
        let support = XCTAttachment(screenshot: app.screenshot())
        support.name = "Accessibility layout email"
        support.lifetime = .keepAlways
        add(support)
    }

    func testMenuClearHistoryRequiresConfirmation() throws {
        let app = try launchCalendarHistory(days: 1)
        let menu = app.buttons["voiceNotesSettings"]
        XCTAssertTrue(menu.waitForExistence(timeout: 10))
        menu.tap()
        XCTAssertTrue(app.buttons["clearHistory"].isEnabled)
        app.buttons["clearHistory"].tap()
        XCTAssertTrue(app.buttons["Cancel"].waitForExistence(timeout: 3))
        app.buttons["Cancel"].tap()
        menu.tap()
        XCTAssertTrue(app.buttons["clearHistory"].isEnabled)
        app.buttons["clearHistory"].tap()
        let confirm = app.buttons["Clear History"]
        XCTAssertTrue(confirm.waitForExistence(timeout: 3))
        confirm.tap()
        menu.tap()
        XCTAssertFalse(app.buttons["clearHistory"].isEnabled)
    }

    func testCalendarHiddenBeforeSevenDistinctDays() throws {
        let app = try launchCalendarHistory(days: 6)
        XCTAssertTrue(app.buttons["record"].waitForExistence(timeout: 10))
        XCTAssertFalse(app.buttons["historyCalendar"].exists)
    }

    func testCalendarAtAccessibilitySizeRestoresRecorderOnClose() throws {
        continueAfterFailure = false
        let app = try launchCalendarHistory(days: 7, largeText: true)
        let record = app.buttons["record"]
        XCTAssertTrue(record.waitForExistence(timeout: 8))
        let original = record.frame
        XCTAssertFalse(app.buttons.matching(identifier: "noteSummary").firstMatch.exists)
        app.buttons["historyCalendar"].tap()
        let close = app.buttons["closeHistoryCalendar"]
        XCTAssertTrue(close.waitForExistence(timeout: 5))
        XCTAssertEqual(close.label, "ပိတ်ရန်")
        if UIDevice.current.userInterfaceIdiom == .phone {
            XCTAssertLessThan(close.frame.midY, app.frame.height * 0.25)
        }
        app.buttons["previousHistoryMonth"].tap()
        let days = app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH 'calendarDay-'"))
        XCTAssertEqual(days.count, 6)
        XCTAssertGreaterThan(days.firstMatch.frame.width, 200)
        let shot = XCTAttachment(screenshot: app.screenshot())
        shot.name = "Calendar at accessibility size"
        shot.lifetime = .keepAlways
        add(shot)
        close.tap()
        XCTAssertTrue(record.waitForExistence(timeout: 5))
        XCTAssertTrue(record.isHittable)
        XCTAssertEqual(record.frame, original)

        app.buttons["historyCalendar"].tap()
        app.buttons["previousHistoryMonth"].tap()
        let target = days.firstMatch
        let dayID = target.identifier.replacingOccurrences(of: "calendarDay-", with: "historyDay-")
        target.tap()
        XCTAssertTrue(app.descendants(matching: .any)[dayID].waitForExistence(timeout: 5))
        XCTAssertTrue(record.isHittable)
    }

    func testJumpToSavedDay() throws {
        let app = try launchCalendarHistory(days: 7)
        let button = app.buttons["historyCalendar"]
        XCTAssertTrue(button.waitForExistence(timeout: 10))
        button.tap()
        let sheet = app.navigationBars["ရက်စွဲ ရွေးရန်"]
        XCTAssertTrue(sheet.waitForExistence(timeout: 4))
        for weekday in ["နွေ", "လာ", "ဂါ", "ဟူး", "ကြာ", "သော", "နေ"] {
            XCTAssertTrue(app.staticTexts[weekday].isHittable)
        }
        let previous = app.buttons["previousHistoryMonth"]
        XCTAssertTrue(previous.isEnabled)
        previous.tap()
        let available = app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH 'calendarDay-' AND enabled == true"))
        XCTAssertEqual(available.count, 6)
        let selected = available.element(boundBy: available.count / 2)
        let id = selected.identifier
        let screenshot = XCTAttachment(screenshot: app.screenshot())
        screenshot.name = "Burmese calendar"
        screenshot.lifetime = .keepAlways
        add(screenshot)
        selected.tap()
        let header = app.descendants(matching: .any)[id.replacingOccurrences(of: "calendarDay-", with: "historyDay-")]
        let reached = NSPredicate(format: "hittable == true")
        expectation(for: reached, evaluatedWith: header)
        waitForExpectations(timeout: 5)
        XCTAssertTrue(app.buttons["record"].isHittable)
        let pinnedDate = XCTAttachment(screenshot: app.screenshot())
        pinnedDate.name = "Pinned transcript date"
        pinnedDate.lifetime = .keepAlways
        add(pinnedDate)
        button.tap()
        XCTAssertTrue(app.buttons[id].isHittable, "Calendar should reopen on the visible month.")
    }
    #endif

    #if DEBUG && targetEnvironment(simulator)
    func testBundledRecognizerSavesSpeech() throws {
        try XCTSkipUnless(ProcessInfo.processInfo.environment["MBOARD_TEST_NOTE"] == "1")
        let app = XCUIApplication()
        app.launchArguments = ["-lastMBoardTab", "notes"]
        app.launchEnvironment["MBOARD_TEST_NOTE"] = "1"
        app.launchEnvironment["MSPEECH_UI_TEST_TRANSCRIPTS"] = "[]"
        app.launch()
        app.buttons["record"].tap()
        let transcript = app.staticTexts["transcript"].firstMatch
        XCTAssertTrue(transcript.waitForExistence(timeout: 15))
        XCTAssertTrue(transcript.label.hasPrefix("စစ်ကောင်စီ"))
        app.mboardTab("MBoard").tap()
        XCTAssertTrue(app.textViews["practice"].exists)
        app.mboardTab("MSpeech").tap()
        XCTAssertTrue(transcript.waitForExistence(timeout: 5))
        app.mboardTab("MBoard").tap()
    }
    #endif
}
