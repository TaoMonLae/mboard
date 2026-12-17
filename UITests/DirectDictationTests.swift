import UIKit
import XCTest
import os
import Translation
import struct SwiftUI.Binding

@MainActor
private final class DictationCaptureFixture: DictationAudioCapture {
    var onStarted: ((Double) -> Void)?
    var onAudio: ((Data, Float) -> Void)?
    var onInterrupted: ((String) -> Void)?
    var onFailed: ((String) -> Void)?
    var stopped = true
    func attach(to hostView: UIView) {}
    func detach() { stop() }
    func start(in hostView: UIView) { stopped = false; onStarted?(48_000) }
    func stop() { stopped = true }
    func speech() { onAudio?(Array(repeating: Int16(2_000), count: 16_000).withUnsafeBytes { Data($0) }, 0.06) }
}

final class DirectDictationTests: XCTestCase {
    @MainActor func testMemoryRecoveryDetachesIdleWebKitAndPreservesActiveCapture() async {
        let capture = WebAudioCapture()
        var unloads = 0
        let voice = LocalDictation(capture: capture, microphoneAllowed: { true }, unload: { unloads += 1 })
        let host = UIView()
        voice.reattachIfCapturing(in: host)
        XCTAssertFalse(capture.isAttached)
        capture.attach(to: host)
        XCTAssertTrue(capture.isAttached)
        await voice.releaseIfIdle()
        XCTAssertFalse(capture.isAttached)
        XCTAssertEqual(unloads, 1)
        voice.start(in: host, phrase: UUID())
        defer { voice.tearDown() }
        let nextHost = UIView()
        voice.reattachIfCapturing(in: nextHost)
        XCTAssertTrue(host.subviews.isEmpty)
        await voice.releaseIfIdle()
        XCTAssertTrue(capture.isAttached)
        XCTAssertNotEqual(voice.phase, .idle)
        XCTAssertEqual(unloads, 1)
    }

    @MainActor func testSessionRetainsCompletionWithoutAKeyboardController() async {
        let capture = DictationCaptureFixture()
        let voice = LocalDictation(capture: capture, microphoneAllowed: { true },
                                  transcribe: { _, _ in ["စာ"] }, unload: {})
        let session = DirectDictationSession(voice: voice)
        let context = HostContext(document: UUID(), before: "", after: "", selection: nil)
        let id = session.result.begin(at: context)
        let finished = expectation(description: "session completed without a view callback")
        session.onChange = { if voice.phase == .idle { finished.fulfill() } }
        voice.start(in: UIView(), phrase: id)
        capture.speech()
        session.result.observe(context, eligible: false)
        voice.finish()
        await fulfillment(of: [finished], timeout: 3)
        await voice.releaseIfIdle()
        XCTAssertNil(session.result.take(id, at: context, eligible: true, automatically: true))
        XCTAssertEqual(session.result.take(id, at: context, eligible: true), "စာ")
    }

    @MainActor func testCaptureFinishesWithItsPhraseIdentityAndReleasesTheMicrophone() async {
        let capture = DictationCaptureFixture()
        let dictation = LocalDictation(capture: capture, microphoneAllowed: { true },
            transcribe: { utterance, _ in
                XCTAssertEqual(utterance.mono.count, 16_000)
                XCTAssertEqual(utterance.sampleRate, 16_000)
                return ["မြန်မာ", "စာ"]
            }, unload: {})
        let phrase = UUID()
        let finished = expectation(description: "phrase recognized")
        dictation.onText = { id, text in
            XCTAssertEqual(id, phrase)
            XCTAssertEqual(text, "မြန်မာစာ")
            finished.fulfill()
        }
        dictation.start(in: UIView(), phrase: phrase)
        XCTAssertEqual(dictation.phase, .recording)
        capture.speech()
        dictation.finish()
        XCTAssertTrue(capture.stopped)
        await fulfillment(of: [finished], timeout: 3)
        XCTAssertEqual(dictation.phase, .idle)
    }

    @MainActor func testInterruptionAndPermissionFailureReleaseCapture() {
        let capture = DictationCaptureFixture()
        var failures = 0
        let dictation = LocalDictation(capture: capture, microphoneAllowed: { true },
                                      transcribe: { _, _ in XCTFail("No inference after interruption"); return [] }, unload: {})
        dictation.onFailure = { _, _ in failures += 1 }
        dictation.start(in: UIView(), phrase: UUID())
        capture.onInterrupted?("track-ended")
        XCTAssertTrue(capture.stopped)
        XCTAssertEqual(dictation.phase, .idle)
        XCTAssertEqual(failures, 1)
        let denied = LocalDictation(capture: capture, microphoneAllowed: { false }, unload: {})
        denied.onFailure = { _, _ in failures += 1 }
        denied.start(in: UIView(), phrase: UUID())
        XCTAssertTrue(capture.stopped)
        XCTAssertEqual(denied.phase, .idle)
        XCTAssertEqual(failures, 2)
    }

    @MainActor func testCanceledInferenceCannotDeliverIntoANewerPhrase() async {
        let capture = DictationCaptureFixture()
        let started = expectation(description: "first inference started")
        let finished = expectation(description: "new phrase delivered")
        let stale = expectation(description: "old phrase must not be delivered")
        stale.isInverted = true
        var release: CheckedContinuation<[String], Never>?
        var calls = 0
        let dictation = LocalDictation(capture: capture, microphoneAllowed: { true }, transcribe: { _, _ in
            calls += 1
            if calls == 1 {
                return await withCheckedContinuation { continuation in
                    release = continuation
                    started.fulfill()
                }
            }
            return ["new"]
        }, unload: {})
        let old = UUID(), new = UUID()
        dictation.onText = { id, text in
            if id == old { stale.fulfill() }
            else { XCTAssertEqual(id, new); XCTAssertEqual(text, "new"); finished.fulfill() }
        }
        dictation.start(in: UIView(), phrase: old)
        capture.speech()
        dictation.finish()
        await fulfillment(of: [started], timeout: 3)
        dictation.cancel()
        dictation.start(in: UIView(), phrase: new)
        capture.speech()
        dictation.finish()
        release?.resume(returning: ["old"])
        await fulfillment(of: [finished, stale], timeout: 0.5)
        XCTAssertEqual(dictation.phase, .idle)
    }

    @MainActor func testWebKitMessagesRejectOldRecordingTokensAndMalformedAudio() {
        let capture = WebAudioCapture()
        defer { capture.detach() }
        var audioCount = 0, interruptions = 0
        capture.onAudio = { data, _ in XCTAssertEqual(data, Data([1, 0])); audioCount += 1 }
        capture.onInterrupted = { _ in interruptions += 1 }
        capture.start(in: UIView())
        capture.handleMessage(["type": "audio", "token": 1, "data": "invalid!"])
        capture.handleMessage(["type": "audio", "token": 1, "data": Data([1, 0]).base64EncodedString()])
        capture.stop()
        capture.start(in: UIView())
        capture.handleMessage(["type": "interrupted", "token": 1])
        capture.handleMessage(["type": "audio", "token": 1, "data": Data([1, 0]).base64EncodedString()])
        capture.handleMessage(["type": "interrupted", "token": 2])
        XCTAssertEqual(audioCount, 1)
        XCTAssertEqual(interruptions, 1)
    }

    func testQuantizedModelLoadsAndUnloadsAcrossShortAndMaximumLengthInputs() async throws {
        let transcriber = Transcriber(bundle: Bundle(for: Self.self))
        // The keyboard caps phrases at 15 seconds and MSpeech Lite allows 20.
        for seconds in [1, 15, 20, 1] {
            do {
                _ = try await transcriber.syllables(in: Utterance(mono: Array(repeating: 0, count: seconds * 16_000),
                                                                 sampleRate: 16_000))
                XCTFail("Silence should not produce a transcript")
            } catch let problem as SpeechProblem {
                // Distinguish successful inference with blank output from missing assets or invalid input.
                XCTAssertEqual(problem.message, "စကားသံ မကြားရပါ။ ပြန်ပြောကြည့်ပါ။")
            }
        }
    }
}

final class DirectTranslationTests: XCTestCase {
    @MainActor private func descendants(_ view: UIView) -> [UIView] {
        [view] + view.subviews.flatMap { descendants($0) }
    }

    func testQuickPasteWindowExpiresAndDismissalSurvivesReopening() {
        let suite = "QuickPaste-" + UUID().uuidString
        let defaults = UserDefaults(suiteName: suite)!
        defer { defaults.removePersistentDomain(forName: suite) }
        var offer = QuickPasteWindow(defaults: defaults)
        let now = Date()
        offer.observe(2, now: now)
        XCTAssertEqual(offer.remaining(for: 2, at: now), 60)
        offer.observe(2, now: now.addingTimeInterval(50))
        XCTAssertEqual(offer.remaining(for: 2, at: now.addingTimeInterval(60)), 0)
        offer.observe(3, now: now)
        offer.dismiss(3)
        offer.observe(3, now: now)
        XCTAssertEqual(offer.remaining(for: 3, at: now), 0)
        offer.observe(4, now: now)
        offer.dismiss(3) // An outgoing host's timer must not dismiss the new copy.
        XCTAssertEqual(offer.remaining(for: 3, at: now), 0)
        let other = QuickPasteWindow(defaults: defaults)
        other.enabled = false
        XCTAssertEqual(offer.remaining(for: 4, at: now), 0)
        other.enabled = true
        XCTAssertEqual(offer.remaining(for: 4, at: now), 60)
    }

    @MainActor func testQuickPasteDiscardsRetiredProvidersAndDoesNotRepeat() async throws {
        var results = [String]()
        let text = NSItemProvider(object: "sample" as NSString)
        func target() -> QuickPasteTarget {
            QuickPasteTarget(count: 5, document: UUID()) {
                { results.append($0 ?? "invalid") }
            }
        }
        let stale = target()
        stale.requestPaste([text])
        stale.retire()
        let current = target()
        current.suspended = true
        current.requestPaste([text])
        current.requestPaste([text])
        try await Task.sleep(nanoseconds: 50_000_000)
        XCTAssertTrue(results.isEmpty)
        current.suspended = false
        for _ in 0..<100 where results.isEmpty { try await Task.sleep(nanoseconds: 10_000_000) }
        XCTAssertEqual(results, ["sample"])
    }

    @MainActor func testSavedTextEmptyMessageCentersWrappedBurmese() throws {
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer { try? FileManager.default.removeItem(at: root) }
        let panel = SavedTextPanel(store: SavedTextStore(root: root), writable: true, current: { true },
                                   insert: { _ in }, close: {})
        let label = try XCTUnwrap(descendants(panel).first { $0.accessibilityIdentifier == "savedTextEmpty" } as? UILabel)
        let scroll = try XCTUnwrap(label.superview as? UIScrollView)
        let readOnly = SavedTextPanel(store: SavedTextStore(root: root), writable: false, current: { true },
                                      insert: { _ in }, close: {})
        let guidance = try XCTUnwrap(descendants(readOnly).first { $0.accessibilityIdentifier == "savedTextEmpty" } as? UILabel)
        XCTAssertFalse(try XCTUnwrap(guidance.text).contains("Paste"))
        for (width, height) in [(320, 285), (390, 345), (820, 345), (375, 176)] {
            panel.frame = CGRect(x: 0, y: 0, width: width, height: height)
            panel.layoutIfNeeded()
            let text = try XCTUnwrap(label.attributedText)
            let style = try XCTUnwrap(text.attribute(.paragraphStyle, at: 0, effectiveRange: nil) as? NSParagraphStyle)
            let message = text.string.components(separatedBy: .whitespacesAndNewlines).joined(separator: " ")
            XCTAssertEqual(message, "စာတိုများကို မှတ်သားထားရန်အတွက် Paste လုပ်ပါ၊ သို့မဟုတ် MBoard App → Settings → Saved Text တွင် စီမံပါ။")
            XCTAssertEqual(style.alignment, .center)
            XCTAssertGreaterThanOrEqual(style.minimumLineHeight, label.font.pointSize * 1.7)
            XCTAssertGreaterThanOrEqual(style.lineSpacing, label.font.pointSize * 0.25)
            let frame = label.convert(label.bounds, to: panel)
            XCTAssertEqual(frame.midX, panel.bounds.midX, accuracy: 1)
            XCTAssertGreaterThanOrEqual(frame.minX, 34)
            XCTAssertLessThanOrEqual(frame.width, 340)
            XCTAssertEqual(label.frame.midY, scroll.contentSize.height / 2, accuracy: 1)
            XCTAssertGreaterThanOrEqual(label.bounds.height, label.sizeThatFits(
                CGSize(width: frame.width, height: .greatestFiniteMagnitude)).height)
            XCTAssertGreaterThanOrEqual(scroll.contentSize.height, label.frame.maxY + 9)
            captureSavedText(panel, name: "Empty Saved Text \(width)")
        }
    }

    @MainActor func testSavedTextPasteRequiresReviewAndExplicitSave() async throws {
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer { try? FileManager.default.removeItem(at: root) }
        let store = SavedTextStore(root: root)
        let panel = SavedTextPanel(store: store, writable: true, current: { true },
                                   insert: { _ in XCTFail("Pasting to review must not type into the host") }, close: {})
        let text = "  မြန်မာနိုင်ငံ\nသင်္ကြန်ပွဲတော်  "
        for save in [false, true] {
            panel.paste(itemProviders: [NSItemProvider(object: text as NSString)])
            for _ in 0..<100 where panel.heading.text != "Preview" {
                try await Task.sleep(nanoseconds: 10_000_000)
            }
            let views = descendants(panel)
            let preview = try XCTUnwrap(views.first { $0.accessibilityIdentifier == "savedTextPreview" } as? UILabel)
            XCTAssertEqual(preview.text, text)
            XCTAssertTrue(try store.load().isEmpty)
            if save {
                let button = try XCTUnwrap(views.first { $0.accessibilityIdentifier == "Save" } as? UIButton)
                button.sendActions(for: .touchUpInside)
            } else {
                panel.leading.sendActions(for: .touchUpInside)
            }
            XCTAssertEqual(panel.heading.text, "Saved Text")
            XCTAssertEqual(try store.load().map(\.text), save ? [text] : [])
        }
    }

    @MainActor func testSavedTextIgnoresPendingPasteAfterAnotherAction() async throws {
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer { try? FileManager.default.removeItem(at: root) }
        let store = SavedTextStore(root: root)
        try store.save([SavedText(text: "Reply")], replacing: [])
        var inserted = [String]()
        let panel = SavedTextPanel(store: store, writable: true, current: { true },
                                   insert: { inserted.append($0) }, close: {})
        panel.frame = CGRect(x: 0, y: 0, width: 375, height: 345)
        panel.layoutIfNeeded()
        let card = try XCTUnwrap(descendants(panel).compactMap { $0 as? UIButton }.first { $0.accessibilityLabel == "Reply" })
        for tap in [true, false] {
            let stale = XCTNSPredicateExpectation(predicate: NSPredicate(format: "text == 'Preview'"), object: panel.heading)
            stale.isInverted = true
            panel.paste(itemProviders: [NSItemProvider(object: "Old paste" as NSString)])
            if tap { card.sendActions(for: .touchUpInside) }
            else { panel.paste(itemProviders: []) }
            await fulfillment(of: [stale], timeout: 0.5)
            XCTAssertEqual(panel.heading.text, "Saved Text")
        }
        XCTAssertEqual(inserted, ["Reply"])
        XCTAssertEqual(try store.load().map(\.text), ["Reply"])
    }

    @MainActor func testSavedTextReusesRowsAndReturnsToPreviewedItem() throws {
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer { try? FileManager.default.removeItem(at: root) }
        let store = SavedTextStore(root: root)
        let items = (0..<SavedTextStore.limit).map { index in
            let prefix = "Reply \(index) "
            let text = prefix + String(repeating: "က", count: 4096 - prefix.utf16.count)
            return SavedText(title: "Title \(index)", text: text, pinned: index == 0)
        }
        try store.save(items, replacing: [])
        var inserted = [String]()
        let panel = SavedTextPanel(store: store, writable: false, current: { true },
                                   insert: { inserted.append($0) }, close: {})
        let columns = UIDevice.current.userInterfaceIdiom == .pad ? 2 : 1
        panel.frame = CGRect(x: 0, y: 0, width: columns == 2 ? 800 : 375, height: 345)
        panel.layoutIfNeeded()
        let table = try XCTUnwrap(descendants(panel).compactMap { $0 as? UITableView }.first)
        var cells = Set<UITableViewCell>()
        let rowCount = items.count / columns
        for row in stride(from: 0, to: rowCount, by: 3) {
            table.scrollToRow(at: IndexPath(row: row, section: 0), at: .top, animated: false)
            table.layoutIfNeeded()
            for cell in table.visibleCells { cells.insert(cell) }
        }
        XCTAssertLessThan(cells.count, rowCount / 2)
        let path = IndexPath(row: rowCount - 1, section: 0)
        table.scrollToRow(at: path, at: .middle, animated: false)
        table.layoutIfNeeded()
        let last = try XCTUnwrap(items.last)
        let cell = try XCTUnwrap(table.cellForRow(at: path))
        let button = try XCTUnwrap(descendants(cell).compactMap { $0 as? UIButton }.first {
            $0.accessibilityLabel == last.title + ", " + String(last.text.prefix(96))
        })
        let offset = table.contentOffset.y
        let preview = try XCTUnwrap(button.accessibilityCustomActions?.first)
        XCTAssertEqual(preview.actionHandler?(preview), true)
        let label = try XCTUnwrap(descendants(panel).first { $0.accessibilityIdentifier == "savedTextPreview" } as? UILabel)
        XCTAssertEqual(label.text, last.text)
        panel.leading.sendActions(for: .touchUpInside)
        panel.layoutIfNeeded()
        XCTAssertTrue(table.cellForRow(at: path) === cell)
        XCTAssertEqual(table.contentOffset.y, offset, accuracy: 1)
        button.sendActions(for: .touchUpInside)
        XCTAssertEqual(inserted, [last.text])

        // A concurrent app edit must still invalidate the displayed card.
        var updated = items
        updated[items.count - 1].text = "Changed"
        try store.save(updated, replacing: items)
        button.sendActions(for: .touchUpInside)
        XCTAssertEqual(inserted, [last.text])
    }

    @MainActor func testSavedTextRowsAndTitlePreview() throws {
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer { try? FileManager.default.removeItem(at: root) }
        let store = SavedTextStore(root: root)
        let title = "မြန်မာ့ရိုးရာ အတာသင်္ကြန်ပွဲတော်အတွက် မိတ်ဆွေများထံ ဖိတ်ကြားလွှာ"
        let preview = "မင်္ဂလာပါ။ မြန်မာ့ရိုးရာသင်္ကြန်ပွဲတော်သို့ လာရောက်ပါရန် ဖိတ်ကြားအပ်ပါတယ်။"
        let original = "  \n" + preview + "  "
        try store.save([SavedText(title: title, text: original, pinned: true),
                        SavedText(text: "hello@example.com"), SavedText(text: "ကျေးဇူးတင်ပါတယ်။")], replacing: [])
        var inserted: String?
        let panel = SavedTextPanel(store: store, writable: false, current: { true }, insert: { inserted = $0 }, close: {})
        let pad = UIDevice.current.userInterfaceIdiom == .pad
        panel.frame = CGRect(x: 0, y: 0, width: pad ? 800 : 375, height: 345)
        panel.layoutIfNeeded()
        let buttons = descendants(panel).compactMap { $0 as? UIButton }
        let first = try XCTUnwrap(buttons.first { $0.accessibilityLabel == "Pinned, " + title + ", " + preview })
        let second = try XCTUnwrap(buttons.first { $0.accessibilityLabel == "hello@example.com" })
        let last = try XCTUnwrap(buttons.first { $0.accessibilityLabel == "ကျေးဇူးတင်ပါတယ်။" })
        let a = first.convert(first.bounds, to: panel)
        let b = second.convert(second.bounds, to: panel)
        let c = last.convert(last.bounds, to: panel)
        XCTAssertEqual(a.width, pad ? 378 : 339, accuracy: 1)
        XCTAssertEqual(c.width, a.width, accuracy: 1)
        XCTAssertLessThan(c.height, a.height)
        if pad {
            XCTAssertEqual(b.minY, a.minY, accuracy: 1)
            XCTAssertGreaterThan(b.minX, a.maxX)
        } else {
            XCTAssertEqual(b.minX, a.minX, accuracy: 1)
            XCTAssertGreaterThan(b.minY, a.maxY)
        }
        XCTAssertGreaterThan(c.minY, b.maxY)
        let labels = descendants(first).compactMap { $0 as? UILabel }
        let heading = try XCTUnwrap(labels.first { $0.text == title })
        let body = try XCTUnwrap(labels.first { $0.text == preview })
        for label in [heading, body] {
            XCTAssertEqual(label.numberOfLines, 1)
            XCTAssertGreaterThanOrEqual(label.bounds.height, label.font.pointSize * 1.7 - 1)
            XCTAssertTrue(first.bounds.contains(label.convert(label.bounds, to: first)))
        }
        XCTAssertGreaterThan(body.convert(body.bounds, to: first).minY, heading.convert(heading.bounds, to: first).maxY)
        captureSavedText(panel, name: "Saved Text title and preview")
        first.sendActions(for: .touchUpInside)
        XCTAssertEqual(inserted, original)
    }

    @MainActor func testTabletSavedTextReflowsOnWindowResize() throws {
        guard UIDevice.current.userInterfaceIdiom == .pad else { throw XCTSkip("iPad only") }
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer { try? FileManager.default.removeItem(at: root) }
        let store = SavedTextStore(root: root)
        let items = [SavedText(title: "Home address", text: "Yangon, Myanmar", pinned: true),
                     SavedText(text: "မနက်ဖြန် တွေ့ကြမယ်နော်။ ကျေးဇူးတင်ပါတယ်။"),
                     SavedText(title: "Website", text: "https://example.com")]
        try store.save(items, replacing: [])
        let panel = SavedTextPanel(store: store, writable: true, current: { true }, insert: { _ in }, close: {})
        for width in [956, 460, 680, 390] {
            panel.frame = CGRect(x: 0, y: 0, width: width, height: 385)
            panel.layoutIfNeeded()
            let table = try XCTUnwrap(descendants(panel).compactMap { $0 as? UITableView }.first)
            table.layoutIfNeeded()
            let columns = width >= 680 ? 2 : 1
            XCTAssertEqual(table.numberOfRows(inSection: 0), columns == 2 ? 3 : 4)
            let last = try XCTUnwrap(descendants(table).first { $0.accessibilityLabel == "Website, https://example.com" })
            XCTAssertEqual(last.bounds.width, (table.bounds.width - CGFloat(columns - 1) * 8) / CGFloat(columns), accuracy: 1)
            captureSavedText(panel, name: "Saved Text at \(width)")
        }
    }

    @MainActor func testSavedTextCardsAllowTwoFullBurmeseLines() throws {
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer { try? FileManager.default.removeItem(at: root) }
        let store = SavedTextStore(root: root)
        let stacked = "မြန်မာနိုင်ငံ\nသင်္ကြန်ပွဲတော်"
        try store.save([SavedText(text: stacked, pinned: true), SavedText(text: "Hello"),
                        SavedText(text: "ကမ္ဘာ့အလယ်မှာ")], replacing: [])
        let panel = SavedTextPanel(store: store, writable: false, current: { true }, insert: { _ in }, close: {})
        panel.frame = CGRect(x: 0, y: 0, width: 375, height: 345)
        panel.layoutIfNeeded()
        let label = try XCTUnwrap(descendants(panel).compactMap { $0 as? UILabel }.first { $0.text == stacked })
        let text = try XCTUnwrap(label.attributedText)
        let style = try XCTUnwrap(text.attribute(.paragraphStyle, at: 0, effectiveRange: nil) as? NSParagraphStyle)
        let font = try XCTUnwrap(text.attribute(.font, at: 0, effectiveRange: nil) as? UIFont)
        XCTAssertGreaterThanOrEqual(style.minimumLineHeight, font.pointSize * 1.7)
        XCTAssertGreaterThanOrEqual(label.bounds.height, 2 * style.minimumLineHeight + style.lineSpacing - 1)
        let card = try XCTUnwrap(descendants(panel).compactMap { $0 as? UIButton }.first { label.isDescendant(of: $0) })
        XCTAssertEqual(card.convert(card.bounds, to: panel).minY - panel.leading.frame.maxY, 14, accuracy: 1)
        let hint = try XCTUnwrap(descendants(panel).first { $0.accessibilityIdentifier == "savedTextHint" } as? UILabel)
        let hintText = try XCTUnwrap(hint.attributedText)
        XCTAssertEqual(hintText.string, "ထည့်ရန် တို့ပါ။ ကြည့်ရန် ဖိထားပါ။\nပြင်ရန် MBoard App Settings ကို ကြည့်ပါ။")
        let paragraph = try XCTUnwrap(hintText.attribute(.paragraphStyle, at: 0, effectiveRange: nil) as? NSParagraphStyle)
        let hintFont = try XCTUnwrap(hintText.attribute(.font, at: 0, effectiveRange: nil) as? UIFont)
        XCTAssertGreaterThanOrEqual(paragraph.minimumLineHeight, hintFont.pointSize * 1.7)
        XCTAssertGreaterThanOrEqual(hint.bounds.height, 2 * paragraph.minimumLineHeight + paragraph.lineSpacing - 1)
        XCTAssertLessThanOrEqual(hint.convert(hint.bounds, to: panel).maxY, panel.bounds.height - 8)
        XCTAssertNil(panel.backgroundColor)
        captureSavedText(panel, name: "Burmese saved cards")
    }

    @MainActor private func captureSavedText(_ panel: SavedTextPanel, name: String) {
        let image = UIGraphicsImageRenderer(bounds: panel.bounds).image { context in
            UIColor.systemGray5.setFill()
            context.fill(panel.bounds)
            panel.layer.render(in: context.cgContext)
        }
        let capture = XCTAttachment(image: image)
        capture.name = name
        capture.lifetime = .keepAlways
        add(capture)
    }

    @MainActor func testNativeTranslationButtonAndBurmeseNoticeHeight() throws {
        for (style, title) in [(TranslationButton.Style.review(.replace), "အစားထိုးပါ"), (.review(.append), "အောက်မှာထည့်ပါ"),
                               (.primary, "Try Again"), (.primary, "Set Up in MBoard"), (.primary, "Download")] {
            let button = TranslationButton.make(title, identifier: "action", style: style)
            // UIKit applies the minimum tap height when the stack lays out its buttons.
            let row = UIStackView(arrangedSubviews: [button])
            row.frame.size = row.systemLayoutSizeFitting(UIView.layoutFittingCompressedSize)
            row.layoutIfNeeded()
            XCTAssertGreaterThanOrEqual(button.bounds.height, 44, title)
            if case .review = style {
                XCTAssertEqual(button.configuration?.buttonSize, .medium)
                XCTAssertEqual(button.configuration?.background.backgroundInsets, .zero)
                XCTAssertEqual(button.bounds.height, 44, accuracy: 0.5, title)
            } else {
                XCTAssertEqual(button.configuration?.buttonSize, .small)
            }
            let expected: UIButton.Configuration
            if #available(iOS 26, *), case .review = style {
                expected = .glass()
            } else {
                expected = .gray()
            }
            XCTAssertEqual(button.configuration?.baseBackgroundColor, expected.baseBackgroundColor, title)
            XCTAssertEqual(button.configuration?.baseForegroundColor, style == .review(.replace) ? .systemRed : .systemBlue, title)
            if !TranslationTypography.containsMyanmar(title) {
                let label = try XCTUnwrap(button.titleLabel)
                XCTAssertEqual(label.center.y, button.bounds.midY, accuracy: 1, title)
                XCTAssertEqual(label.center.x, button.bounds.midX, accuracy: 1, title)
            }
            XCTAssertEqual(button.configuration?.attributedTitle.map { String($0.characters) }, title)
        }
        let notice = SuggestionButton(type: .system)
        notice.frame = CGRect(x: 0, y: 0, width: 245, height: KeyboardSizing.toolbarHeight)
        notice.usesFullTitleHeight = true
        notice.titleLabel?.font = .preferredFont(forTextStyle: .footnote)
        notice.setTitle("အောက်တွင်ထည့်သွင်းလိုက်ပါပြီ", for: .normal)
        notice.layoutIfNeeded()
        let label = try XCTUnwrap(notice.titleLabel)
        XCTAssertEqual(label.bounds.height, notice.bounds.height, accuracy: 1)
        XCTAssertEqual(label.center.y, notice.bounds.midY, accuracy: 1)
    }

    @MainActor func testDraftComparisonAdaptsToWindowWidth() throws {
        let source = String(repeating: "မြန်မာစာ ရေးကြည့်ပါ။ ", count: 60)
        let panel = TranslationReviewPanel(canReplace: true, original: source)
        panel.preview.result = "Try writing in Burmese."
        for width: CGFloat in [956, 679, 680, 390] {
            panel.frame = CGRect(x: 0, y: 0, width: width, height: 310)
            panel.layoutIfNeeded()
            let wide = UIDevice.current.userInterfaceIdiom == .pad && width >= 680
            XCTAssertEqual(panel.originalPreview?.isHidden == false, wide)
            XCTAssertEqual(panel.preview.result, "Try writing in Burmese.")
            if wide {
                let original = try XCTUnwrap(panel.originalPreview)
                XCTAssertEqual(original.result, source)
                XCTAssertGreaterThan(original.contentSize.height, original.bounds.height)
                XCTAssertEqual(panel.preview.bounds.width, original.bounds.width, accuracy: 1)
                XCTAssertLessThan(original.frame.maxX, panel.preview.frame.minX)
            } else {
                XCTAssertGreaterThan(panel.preview.bounds.width, width - 50)
            }
        }
    }

    @MainActor func testTranslationCloseUsesNativeControlAboveThePreview() throws {
        let panel = TranslationReviewPanel(canReplace: true)
        panel.frame = CGRect(x: 0, y: 0, width: 320, height: 200)
        var closed = false
        TranslationButton.installClose(in: panel.header) { _ in closed = true }
        panel.layoutIfNeeded()
        let close = try XCTUnwrap(panel.header.subviews.first { $0.accessibilityIdentifier == "cancelTranslation" } as? UIButton)
        XCTAssertEqual(close.buttonType, .close)
        XCTAssertEqual(close.frame, CGRect(x: 16, y: 12, width: 44, height: 44))
        XCTAssertLessThanOrEqual(close.frame.maxY, panel.preview.frame.minY + panel.preview.contentInset.top)
        close.sendActions(for: .touchUpInside)
        XCTAssertTrue(closed)
    }

    @MainActor func testTranslationPanelKeepsBothActionsAndBurmeseSpacing() throws {
        for canReplace in [false, true] {
            let panel = TranslationReviewPanel(canReplace: canReplace)
            panel.frame = CGRect(x: 0, y: 0, width: 320, height: 226)
            let paragraph = "ကျောင်းသို့ သွားကြည့်ကြရအောင်။\n\nအောက်တွင်ထည့်သွင်းလိုက်ပါပြီ"
            panel.preview.result = [paragraph, paragraph].joined(separator: "\n")
            panel.layoutIfNeeded()
            let footer = try XCTUnwrap(panel.arrangedSubviews.last as? UIStackView)
            let actions = try XCTUnwrap(descendants(footer).compactMap { $0 as? UIStackView }.first {
                $0.arrangedSubviews.first?.accessibilityIdentifier == "replaceTranslation"
            })
            let replace = try XCTUnwrap(actions.arrangedSubviews.first as? UIButton)
            let append = try XCTUnwrap(actions.arrangedSubviews[1] as? UIButton)
            let copy = try XCTUnwrap(panel.header.subviews.first { $0.accessibilityIdentifier == "copyTranslation" } as? UIButton)
            XCTAssertEqual(actions.arrangedSubviews.count, 2)
            XCTAssertEqual(replace.configuration?.baseForegroundColor, .systemRed)
            XCTAssertEqual(append.configuration?.baseForegroundColor, .systemBlue)
            XCTAssertEqual(copy.accessibilityLabel, "Copy translation")
            XCTAssertNotNil(copy.configuration?.image)
            XCTAssertNil(copy.configuration?.title)
            XCTAssertEqual(copy.bounds.width, 44)
            XCTAssertGreaterThanOrEqual(copy.bounds.height, 44)
            XCTAssertEqual(copy.frame.maxX, panel.bounds.width - 16)
            XCTAssertLessThanOrEqual(copy.frame.maxY, panel.preview.frame.minY + panel.preview.contentInset.top)
            for button in [replace, append] {
                let title = try XCTUnwrap(button.titleLabel)
                let line = CTLineCreateWithAttributedString(try XCTUnwrap(title.attributedText))
                let ink = CTLineGetBoundsWithOptions(line, .useGlyphPathBounds)
                let baseline = title.center.y + (title.font.ascender + title.font.descender) / 2
                XCTAssertEqual(baseline - ink.midY, button.bounds.midY, accuracy: 1)
                XCTAssertEqual(title.textAlignment, .center)
                XCTAssertGreaterThanOrEqual(title.bounds.height, ink.height)
                XCTAssertGreaterThanOrEqual(title.bounds.width, ink.width)
            }
            XCTAssertEqual(replace.isEnabled, canReplace)
            XCTAssertTrue(append.isEnabled)
            XCTAssertGreaterThanOrEqual(append.frame.width, replace.frame.width)
            let preview = panel.preview
            XCTAssertEqual(preview.frame.height, 106, accuracy: 0.5)
            XCTAssertEqual(preview.frame.minY, copy.frame.maxY + 6, accuracy: 0.5)
            XCTAssertEqual(preview.frame.maxY, footer.frame.minY - 6, accuracy: 0.5)
            XCTAssertTrue(preview.clipsToBounds)
            XCTAssertEqual(preview.label.frame.minY, 10, accuracy: 0.5)
            let overflow = preview.contentSize.height - preview.bounds.height
            XCTAssertGreaterThan(overflow, 0)
            let readingFrame = preview.frame
            for offset in [0, overflow / 2, overflow] {
                preview.contentOffset.y = offset
                preview.layoutIfNeeded()
                XCTAssertEqual(preview.frame, readingFrame)
                if #available(iOS 26, *) {
                    XCTAssertTrue(preview.topEdgeEffect.isHidden)
                    XCTAssertTrue(preview.bottomEdgeEffect.isHidden)
                }
            }
            XCTAssertEqual(preview.label.frame.maxY, preview.bounds.maxY - 10, accuracy: 0.5)
            XCTAssertEqual(preview.label.convert(preview.label.bounds, to: panel).minX, 26, accuracy: 1)
            let label = panel.preview.label
            let style = try XCTUnwrap(label.attributedText?.attribute(.paragraphStyle, at: 0, effectiveRange: nil) as? NSParagraphStyle)
            XCTAssertEqual(style.alignment, .natural)
            XCTAssertGreaterThanOrEqual(style.minimumLineHeight, label.font.pointSize * 1.7)
            XCTAssertGreaterThan(style.lineSpacing, 0)
            panel.preview.result = "One line"
            panel.frame.size.width = 402
            panel.layoutIfNeeded()
            XCTAssertEqual(replace.frame.width, append.frame.width, accuracy: 1)
            XCTAssertEqual(label.textAlignment, .center)
            if #available(iOS 26, *) {
                XCTAssertTrue(preview.topEdgeEffect.isHidden)
                XCTAssertTrue(preview.bottomEdgeEffect.isHidden)
            }
            XCTAssertEqual(preview.contentOffset.y, -preview.contentInset.top, accuracy: 1)
            XCTAssertEqual(label.convert(label.bounds, to: panel).midY,
                           (TranslationButton.contentTop + footer.frame.minY - panel.spacing) / 2, accuracy: 1)

            if UIDevice.current.userInterfaceIdiom == .pad {
                panel.frame.size.width = 760
                panel.layoutIfNeeded()
                XCTAssertEqual(actions.bounds.width, 480, accuracy: 1)
                XCTAssertEqual(actions.convert(actions.bounds, to: panel).midX, panel.bounds.midX, accuracy: 1)
                XCTAssertLessThanOrEqual(label.frame.width, 704)
            }

            // Exercise the largest supported titles without relying on a
            // detached view inheriting the simulator's content size category.
            panel.frame.size.width = 320
            for button in [replace, append] {
                button.configurationUpdateHandler = nil
                var title = try XCTUnwrap(button.configuration?.attributedTitle)
                title.font = UIFont.systemFont(ofSize: 19, weight: .medium)
                button.configuration?.attributedTitle = title
            }
            panel.layoutIfNeeded()
            XCTAssertGreaterThan(append.frame.width, replace.frame.width)
            for button in [replace, append] {
                let title = try XCTUnwrap(button.titleLabel)
                let line = CTLineCreateWithAttributedString(try XCTUnwrap(title.attributedText))
                let width = CGFloat(CTLineGetTypographicBounds(line, nil, nil, nil))
                XCTAssertGreaterThanOrEqual(title.bounds.width, width * 0.7)
            }
        }
    }

    @MainActor func testExpansionRequiresMoreThanOneExtraRenderedLine() {
        let scroll = TranslationResultScroll(frame: CGRect(x: 0, y: 0, width: 320, height: 160))
        var requests = 0
        scroll.requestExpansion = { requests += 1; return true }
        scroll.result = "Short"
        scroll.layoutIfNeeded()
        XCTAssertEqual(requests, 0)
        let sample = UILabel()
        sample.numberOfLines = 0
        sample.font = .preferredFont(forTextStyle: .subheadline)
        sample.text = "One\nTwo\nThree"
        scroll.frame.size.height = 20 + ceil(sample.sizeThatFits(scroll.bounds.size).height)
        scroll.result = "One\nTwo\nThree\nFour"
        scroll.layoutIfNeeded()
        XCTAssertGreaterThan(scroll.contentSize.height, scroll.bounds.height)
        XCTAssertEqual(requests, 0)
        scroll.result = "One\nTwo\nThree\nFour\nFive"
        scroll.layoutIfNeeded()
        XCTAssertEqual(requests, 1)
        scroll.contentOffset.y = 12
        scroll.layoutIfNeeded()
        XCTAssertEqual(requests, 1)
    }

    @MainActor func testPreviewMeasuresRenderedTextAndReflows() {
        let scroll = TranslationResultScroll(frame: CGRect(x: 0, y: 0, width: 360, height: 150))
        let body = UIFont.preferredFont(forTextStyle: .body)
        let small = UIFont.preferredFont(forTextStyle: .subheadline)
        // Equal character counts can have very different rendered widths.
        scroll.result = String(repeating: "i", count: 150)
        scroll.layoutIfNeeded()
        XCTAssertEqual(scroll.label.font.pointSize, body.pointSize)
        XCTAssertEqual(scroll.label.center.y, scroll.bounds.midY, accuracy: 1)
        scroll.result = String(repeating: "W", count: 150)
        scroll.layoutIfNeeded()
        XCTAssertEqual(scroll.label.font.pointSize, small.pointSize)
        XCTAssertEqual(scroll.label.frame.minY, 10, accuracy: 0.5)
        XCTAssertEqual(scroll.contentSize.height - scroll.label.frame.maxY, 10, accuracy: 0.5)
        scroll.frame.size.height = 600
        scroll.layoutIfNeeded()
        XCTAssertEqual(scroll.label.font.pointSize, body.pointSize)
        scroll.result = "ကျောင်း"
        scroll.layoutIfNeeded()
        XCTAssertEqual(scroll.label.center.y, scroll.bounds.midY, accuracy: 1)
    }

    @MainActor
    func testColdLanguagePackStatusBeforeDownloadPrompt() async throws {
        guard #available(iOS 18, *) else { throw XCTSkip("Apple Translation requires iOS 18.") }
        typealias Status = LanguageAvailability.Status
        for (initial, confirmed, requested) in [(Status.supported, Status.installed, false),
                                               (.supported, .supported, false),
                                               (.installed, .installed, false),
                                               (.unsupported, .unsupported, false),
                                               (.supported, .supported, true)] {
            var checks = 0
            let status = try await DirectTranslationView.packStatus(downloadRequested: requested) {
                checks += 1
                return checks == 1 ? initial : confirmed
            }
            XCTAssertEqual(status, confirmed)
            XCTAssertEqual(checks, initial == .supported && !requested ? 2 : 1)
        }
    }

    @MainActor func testAppleTranslationWaitWarnsThenExpiresOnlyForAnIdleStage() async {
        var state: AppleTranslationWait? = AppleTranslationWait()
        let binding = Binding(get: { state }, set: { state = $0 })
        var delays = [Duration]()
        var expired = 0
        await AppleTranslationWait.observe(binding, source: "စာ", current: { true }, sleep: { delay in
            XCTAssertEqual(state?.isSlow, !delays.isEmpty)
            delays.append(delay)
        }, expired: { expired += 1 })
        XCTAssertEqual(delays, [.seconds(6), .seconds(9)])
        XCTAssertEqual(expired, 1)
        XCTAssertNil(state)
        XCTAssertEqual(AppleTranslationWait.timeout(for: String(repeating: "a", count: 240)), .seconds(15))
        XCTAssertEqual(AppleTranslationWait.timeout(for: String(repeating: "a", count: 241)), .seconds(45))
        XCTAssertEqual(AppleTranslationWait.timeout(for: "first\nsecond"), .seconds(45))
    }

    @MainActor func testAppleTranslationWaitIgnoresProgressDismissalAndPackInstallation() async {
        var state: AppleTranslationWait?
        let binding = Binding(get: { state }, set: { state = $0 })
        for step in [1, 2] {
            for action in ["next line", "install", "changed field"] {
                state = AppleTranslationWait()
                var active = true
                var sleeps = 0
                await AppleTranslationWait.observe(binding, source: "စာ", current: { active }, sleep: { _ in
                    sleeps += 1
                    guard sleeps == step else { return }
                    switch action {
                    case "next line": state = AppleTranslationWait()
                    case "install": state = nil
                    default: active = false
                    }
                }, expired: { XCTFail("Stale timer fired after \(action)") })
                XCTAssertEqual(sleeps, step)
                if action == "next line" { XCTAssertEqual(state?.isSlow, false) }
            }
        }
        state = nil
        await AppleTranslationWait.observe(binding, source: "စာ", current: { true },
                                           sleep: { _ in XCTFail("No timer during pack installation") },
                                           expired: { XCTFail("No expiry during pack installation") })
    }

    func testSwitchingTargetOnlyRestartsFailedEnglishPass() {
        var pass = EnglishPass()
        pass.retryIfFailed()
        XCTAssertEqual(pass.attempt, 0)
        pass.failure = "Low memory"
        pass.retryIfFailed()
        XCTAssertNil(pass.failure)
        XCTAssertEqual(pass.attempt, 1)
        pass.text = "Hello"
        pass.retryIfFailed()
        XCTAssertEqual(pass.attempt, 1)
        XCTAssertEqual(pass.text, "Hello")
    }

    private func stagedModel() throws -> (directory: URL, source: URL) {
        guard let directory = ProcessInfo.processInfo.environment["MBOARD_TEST_TRANSLATION_DIRECTORY"] else {
            throw XCTSkip("Set MBOARD_TEST_TRANSLATION_DIRECTORY to the verified model and reference set.")
        }
        let fm = FileManager.default
        let src = URL(fileURLWithPath: directory)
        let staging = fm.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        try fm.createDirectory(at: staging, withIntermediateDirectories: true)
        addTeardownBlock { try? fm.removeItem(at: staging) }
        for asset in TranslationModel.assets {
            try fm.copyItem(at: src.appendingPathComponent(asset.name), to: staging.appendingPathComponent(asset.name))
        }
        try Data().write(to: staging.appendingPathComponent("ready"))
        return (staging, src)
    }

    @MainActor func testOneLetterMemoryRecoveryRetriesOnceAndChecksDraft() async throws {
        let directory = try stagedModel().directory
        let mib = 1024 * 1024
        let memory = OSAllocatedUnfairLock(initialState: [Int]())
        let translator = OfflineTranslator(headroom: {
            memory.withLock { values in values.isEmpty ? 26 * mib : values.removeFirst() }
        })
        // The first two low readings include allocator relief. Exercise both
        // a blocked load and an interrupted inference, then the same letter.
        for budget in [[19, 19], [26, 8, 8]] {
            memory.withLock { $0 = budget.map { $0 * mib } }
            var releases = 0
            let result = try await EnglishPass.translate("က", directory: directory, using: translator,
                current: { true }, releaseMemory: { releases += 1 })
            XCTAssertFalse(result.isEmpty)
            XCTAssertEqual(releases, 1)
        }
        var releases = 0
        memory.withLock { $0 = Array(repeating: 19 * mib, count: 4) }
        do {
            _ = try await EnglishPass.translate("က", directory: directory, using: translator,
                current: { true }, releaseMemory: { releases += 1 })
            XCTFail("Persistent pressure must stop after one retry")
        } catch OfflineTranslator.Failure.memory {}
        XCTAssertEqual(releases, 1)
        XCTAssertTrue(memory.withLock { $0.isEmpty })

        memory.withLock { $0 = [19 * mib, 19 * mib, 26 * mib] }
        var current = true
        do {
            _ = try await EnglishPass.translate("က", directory: directory, using: translator,
                current: { current }, releaseMemory: { current = false })
            XCTFail("The draft changed during cleanup")
        } catch is CancellationError {}
        XCTAssertEqual(memory.withLock { $0 }, [26 * mib])
        do {
            _ = try await EnglishPass.translate("က", directory: directory.appendingPathComponent("absent"),
                using: translator, current: { true }, releaseMemory: { XCTFail("Only memory failures can retry") })
            XCTFail("A missing model must request setup")
        } catch OfflineTranslator.Failure.missingModel {}
    }

    func testOfflineTranslationsAndInputLimit() async throws {
        let (staging, src) = try stagedModel()
        struct Example: Decodable { let source, english: String }
        let lines = try String(contentsOf: src.appendingPathComponent("reference.jsonl"), encoding: .utf8).split(separator: "\n")
        XCTAssertGreaterThanOrEqual(lines.count, 10)
        for line in lines {
            let example = try JSONDecoder().decode(Example.self, from: Data(line.utf8))
            let result = try await OfflineTranslator.shared.translate(example.source, directory: staging)
            XCTAssertEqual(result, example.english)
        }
        // The previous 36 MiB preflight rejected this short second request.
        // Force both load-time and mid-pass failures, then retry on the same actor.
        let example = try JSONDecoder().decode(Example.self, from: Data(lines[0].utf8))
        let mib = 1024 * 1024
        let memory = OSAllocatedUnfairLock(initialState: [Int]())
        let translator = OfflineTranslator(headroom: {
            memory.withLock { values in values.isEmpty ? 26 * mib : values.removeFirst() }
        })
        for budget in [[0, 0], [26 * mib, 8 * mib, 8 * mib]] {
            memory.withLock { $0 = budget }
            do {
                _ = try await translator.translate(example.source, directory: staging)
                XCTFail("Insufficient headroom must stop the English pass")
            } catch OfflineTranslator.Failure.memory {}
            let recovered = try await translator.translate(example.source, directory: staging)
            XCTAssertEqual(recovered, example.english)
        }
        memory.withLock { $0 = [18 * mib, 26 * mib] }
        let afterRelief = try await translator.translate(example.source, directory: staging)
        XCTAssertEqual(afterRelief, example.english)
        let native = try EnglishTranslator(directory: staging.path)
        let dense = String(repeating: "က🪷", count: 100)
        XCTAssertFalse(native.fitsInput(dense))
        let parts = try TranslationDraft.parts(dense, fits: native.fitsInput)
        XCTAssertGreaterThan(parts.count, 1)
        XCTAssertEqual(parts.map(\.text).joined(), dense)
        XCTAssertTrue(parts.allSatisfy { native.fitsInput($0.text) })
        do {
            _ = try native.translate(dense, cancelled: { _ in false })
            XCTFail("A token-heavy input must be rejected before decoding")
        } catch { XCTAssertTrue(error.localizedDescription.contains("shorter")) }
    }

    func testPackCancellationDoesNotBecomeAnInstallationFailure() {
        XCTAssertTrue(TranslationLanguages.wasCancelled(CancellationError()))
        XCTAssertTrue(TranslationLanguages.wasCancelled(URLError(.cancelled)))
        XCTAssertTrue(TranslationLanguages.wasCancelled(CocoaError(.userCancelled)))
        XCTAssertFalse(TranslationLanguages.wasCancelled(URLError(.notConnectedToInternet)))
        if #available(iOS 26, *) {
            XCTAssertTrue(TranslationLanguages.wasCancelled(TranslationError.alreadyCancelled))
        }
    }

    func testLanguageMenuAndDefault() throws {
        let suite = UUID().uuidString
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suite))
        defer { defaults.removePersistentDomain(forName: suite) }
        XCTAssertEqual(TranslationTarget.preferred(in: defaults), .english)
        defaults.set("", forKey: TranslationTarget.lastUsedKey)
        XCTAssertEqual(TranslationTarget.preferred(in: defaults), .english)
        defaults.set("th", forKey: TranslationTarget.lastUsedKey)
        if #available(iOS 18, *) {
            XCTAssertEqual(TranslationTarget.preferred(in: defaults), .thai)
        } else {
            XCTAssertEqual(TranslationTarget.preferred(in: defaults), .english)
        }
        let languages = TranslationLanguages(supported: [.japanese, .thai, .chinese, .korean])
        XCTAssertEqual(languages.choices(for: .chinese).quick, [.english, .japanese, .thai, .korean])
        XCTAssertEqual(languages.choices(for: .chinese).more, [.chinese])
    }
}
