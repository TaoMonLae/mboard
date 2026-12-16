import AVFoundation
import XCTest
import notify
@testable import MBoard

private extension SpeechCapture {
    /// Feed mono fixtures through the same PCM buffer entry point as the microphone taps.
    func append(_ samples: UnsafePointer<Float>, count: Int) -> Bool {
        let format = AVAudioFormat(standardFormatWithSampleRate: rate, channels: 1)!
        let buffer = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: AVAudioFrameCount(count))!
        buffer.frameLength = buffer.frameCapacity
        buffer.floatChannelData![0].update(from: samples, count: count)
        return append(buffer)
    }
}

final class ShortcutTests: XCTestCase {
    @MainActor func testTranslationActionRequestsKeyboardPreview() async throws {
        guard #available(iOS 18, *) else { throw XCTSkip("Requires App Shortcuts") }
        let bridge = try XCTUnwrap(TranslationBridge.shared)
        try XCTSkipIf(bridge.pending() != nil, "Finish any active translation first.")
        let action = Task { try await TranslateWithMBoard().perform() }
        defer { action.cancel() }
        for _ in 0..<50 where bridge.pending() == nil {
            try await Task.sleep(for: .milliseconds(20))
        }
        let request = try XCTUnwrap(bridge.pending())
        XCTAssertTrue(request.allowsLongDrafts)
        XCTAssertEqual(request.translateInKeyboard, true)
        XCTAssertTrue(bridge.startReading(request))
        try bridge.acknowledge(request)
        _ = try await action.value
        XCTAssertFalse(bridge.exists(request))
    }

    @MainActor func testShortcutRequiresKeyboardAtInvocation() async throws {
        guard #available(iOS 18, *) else { throw XCTSkip("Requires the recording shortcut") }
        let bridge = DictationBridge(directory: FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString))
        let keyboard = KeyboardDictation(bridge: bridge)
        defer { bridge.clear() }
        let invoked = Date()
        var readySince = invoked.addingTimeInterval(-1)
        var token: Int32 = 0
        XCTAssertEqual(notify_register_dispatch(DictationBridge.shortcutChecks, &token, .main) { _ in
            bridge.confirmShortcut(readySince: readySince)
        }, UInt32(NOTIFY_STATUS_OK))
        let confirmed = try await bridge.keyboardWasReady(at: invoked)
        XCTAssertTrue(confirmed)
        // The cursor appears after the press. Neither this reply nor the previous one can start audio.
        readySince = invoked.addingTimeInterval(1)
        let late = try await keyboard.startFromShortcut(invoked: invoked)
        XCTAssertFalse(late)
        notify_cancel(token)
        let hidden = try await keyboard.startFromShortcut()
        XCTAssertFalse(hidden)
        XCTAssertFalse(keyboard.active)
        XCTAssertNil(bridge.state())
    }

    @MainActor func testCancelledShortcutReleasesReservationWithoutStartingAudio() async throws {
        guard #available(iOS 18, *) else { throw XCTSkip("Requires the recording shortcut") }
        let bridge = DictationBridge(directory: FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString))
        let keyboard = KeyboardDictation(bridge: bridge)
        defer { keyboard.end(); bridge.clear() }
        var observer: Int32 = 0
        var request: Task<Bool, Error>?
        XCTAssertEqual(notify_register_dispatch(DictationBridge.shortcutChecks, &observer, .main) { _ in
            bridge.confirmShortcut(readySince: .distantPast, reservingMicrophone: true)
            request?.cancel()
        }, UInt32(NOTIFY_STATUS_OK))
        defer { notify_cancel(observer) }
        let task = Task { try await keyboard.startFromShortcut() }
        request = task
        do {
            _ = try await task.value
            XCTFail("A cancelled shortcut must not start audio.")
        } catch is CancellationError {
            XCTAssertFalse(keyboard.active)
            XCTAssertNil(bridge.shortcutReservation())
        }
    }

    @MainActor func testNewSessionRemovesAnExpiredUnclaimedResult() throws {
        let directory = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer { try? FileManager.default.removeItem(at: directory) }
        let bridge = DictationBridge(directory: directory)
        let id = UUID()
        try bridge.prepare()
        try bridge.save("မြန်မာစာ", for: id)
        var retained = DictationBridge.State(session: UUID(), phrase: id, phase: .finished,
                                             preview: "", expires: Date().addingTimeInterval(60),
                                             microphoneReleased: true)
        try bridge.publish(retained)
        let keyboard = KeyboardDictation(bridge: bridge)
        // Model a resume after expiry, before the scheduled cleanup has run.
        retained.expires = .distantPast
        try bridge.publish(retained)
        keyboard.beginSession()
        defer { keyboard.end() }
        XCTAssertEqual(bridge.state()?.phase, .ready)
        XCTAssertFalse(bridge.hasResult(id))
    }

    @MainActor func testSilentShortcutWaitsForSpeechUntilToggledOff() async throws {
        guard #available(iOS 18, *) else { throw XCTSkip("Requires the recording shortcut") }
        let bridge = DictationBridge(directory: FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString))
        let keyboard = KeyboardDictation(bridge: bridge)
        try bridge.prepare()
        keyboard.beginSession()
        defer { keyboard.end() }
        let capture = SpeechCapture(rate: 16_000, waitsForSpeech: true)
        keyboard.listen(capture, id: UUID(), externalStart: Date())
        let silence = [Float](repeating: 0, count: 16_000)
        for _ in 0..<25 { XCTAssertFalse(capture.append(silence, count: silence.count)) }
        XCTAssertEqual(bridge.state()?.phase, .listening)
        try await keyboard.startFromShortcut()
        XCTAssertFalse(keyboard.active)
        XCTAssertNil(bridge.state())
    }

    @MainActor func testShortcutStartPreservesAnUninsertedResult() async throws {
        guard #available(iOS 18, *) else { throw XCTSkip("Requires the recording shortcut") }
        let bridge = DictationBridge(directory: FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString))
        let keyboard = KeyboardDictation(bridge: bridge)
        try bridge.prepare()
        defer { bridge.clear() }
        let phrase = UUID()
        try bridge.save("မြန်မာစာ", for: phrase)
        try bridge.publish(.init(session: UUID(), phrase: phrase, phase: .finished, preview: "",
                                 expires: Date().addingTimeInterval(60), microphoneReleased: true))
        var observer: Int32 = 0
        XCTAssertEqual(notify_register_dispatch(DictationBridge.shortcutChecks, &observer, .main) { _ in
            bridge.confirmShortcut(readySince: .distantPast, reservingMicrophone: true)
        }, UInt32(NOTIFY_STATUS_OK))
        defer { notify_cancel(observer) }
        do {
            try await keyboard.startFromShortcut()
            XCTFail("Starting another session should wait for the pending phrase.")
        } catch let problem as SpeechProblem {
            XCTAssertTrue(problem.message.contains("စာထည့်ရန်"))
        }
        XCTAssertFalse(keyboard.active)
        XCTAssertEqual(bridge.state()?.phrase, phrase)
        XCTAssertEqual(bridge.take(phrase), "မြန်မာစာ")
    }

    #if targetEnvironment(simulator)
    @MainActor func testShortcutCompletionAndContinuousRecognition() async throws {
        guard #available(iOS 18, *) else { throw XCTSkip("Requires the recording shortcut") }
        let directory = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer { try? FileManager.default.removeItem(at: directory) }
        let bridge = DictationBridge(directory: directory)
        let keyboard = KeyboardDictation(bridge: bridge)
        guard let fixture = ProcessInfo.processInfo.environment["MBOARD_SHORTCUT_AUDIO"] else {
            throw XCTSkip("Supply the Freococo example audio path for offline inference.")
        }
        let audio = try AVAudioFile(forReading: URL(fileURLWithPath: fixture))
        let pcm = try XCTUnwrap(AVAudioPCMBuffer(pcmFormat: audio.processingFormat, frameCapacity: UInt32(audio.length)))
        try audio.read(into: pcm)
        enum Finish { case shortcut, pause }
        for finish in [Finish.shortcut, .pause] {
            try bridge.prepare()
            keyboard.beginSession()
            let id = UUID()
            let start = Date()
            let phrase = SpeechCapture(rate: audio.processingFormat.sampleRate, waitsForSpeech: true)
            keyboard.listen(phrase, id: id, externalStart: start)
            _ = phrase.append(try XCTUnwrap(pcm.floatChannelData?[0]), count: Int(pcm.frameLength))
            switch finish {
            case .pause:
                let silence = [Float](repeating: 0, count: Int(phrase.rate * 2))
                XCTAssertTrue(phrase.append(silence, count: silence.count))
                keyboard.finishPhrase()
                let insertionDeadline = ContinuousClock.now.advanced(by: .seconds(15))
                while bridge.state()?.phase != .finished && ContinuousClock.now < insertionDeadline {
                    try await Task.sleep(nanoseconds: 20_000_000)
                }
                XCTAssertTrue(keyboard.active)
                XCTAssertNil(bridge.state()?.microphoneReleased)
                var token: Int32 = 0
                XCTAssertEqual(notify_register_dispatch(DictationBridge.shortcutChecks, &token, .main) { _ in
                    bridge.confirmShortcut(readySince: .distantPast)
                }, UInt32(NOTIFY_STATUS_OK))
                defer { notify_cancel(token) }
                XCTAssertTrue(try XCTUnwrap(bridge.take(id)).hasPrefix("စစ်ကောင်စီ"))
                let resumeDeadline = ContinuousClock.now.advanced(by: .seconds(4))
                while keyboard.capture == nil && ContinuousClock.now < resumeDeadline {
                    try await Task.sleep(nanoseconds: 20_000_000)
                }
                let next = try XCTUnwrap(keyboard.capture)
                let nextID = try XCTUnwrap(bridge.state()?.phrase)
                XCTAssertNotEqual(id, nextID)
                XCTAssertTrue(next.waitsForSpeech)
                _ = next.append(try XCTUnwrap(pcm.floatChannelData?[0]), count: Int(pcm.frameLength))
                keyboard.finishPhrase()
                // Stop during recognition of the second phrase and retain its text exactly once.
                try await keyboard.startFromShortcut()
                let stopDeadline = ContinuousClock.now.advanced(by: .seconds(15))
                while keyboard.active && ContinuousClock.now < stopDeadline {
                    try await Task.sleep(nanoseconds: 20_000_000)
                }
                XCTAssertFalse(keyboard.active)
                XCTAssertEqual(bridge.state()?.shortcutCompleted, true)
                XCTAssertTrue(try XCTUnwrap(bridge.take(nextID)).hasPrefix("စစ်ကောင်စီ"))
                XCTAssertNil(bridge.take(nextID))
                continue
            case .shortcut:
                try await keyboard.startFromShortcut()
                XCTAssertFalse(keyboard.active, "The stop intent must finish saving the final words before returning.")
            }
            let deadline = ContinuousClock.now.advanced(by: .seconds(10))
            while keyboard.active && ContinuousClock.now < deadline {
                try await Task.sleep(nanoseconds: 20_000_000)
            }
            XCTAssertFalse(keyboard.active)
            let result = try XCTUnwrap(bridge.state())
            XCTAssertEqual(result.phase, .finished)
            XCTAssertEqual(result.microphoneReleased, true)
            XCTAssertEqual(result.shortcutCompleted, true)
            XCTAssertEqual(result.externalStart, start)
            XCTAssertTrue(try XCTUnwrap(bridge.take(id)).hasPrefix("စစ်ကောင်စီ"))
            XCTAssertNil(bridge.state())
        }
    }
    #endif
}
