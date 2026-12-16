import ActivityKit
import AppIntents
import AVFoundation

@available(iOS 18, *)
struct DictateWithMBoard: AudioRecordingIntent, LiveActivityIntent {
    static var title: LocalizedStringResource = "Dictate with MBoard"
    static var description = IntentDescription("Start or stop continuous Burmese dictation for the active MBoard keyboard.")
    static var authenticationPolicy: IntentAuthenticationPolicy = .requiresLocalDeviceAuthentication

    @MainActor func perform() async throws -> some IntentResult {
        let invoked = Date()
        let keyboard = KeyboardDictation.shared
        guard RecordingSession.shared.phase == .ready, !keyboard.starting else {
            throw SpeechProblem("Finish the current recording first.")
        }
        if try await !keyboard.startFromShortcut(invoked: invoked) {
            let hint = ActivityContent(state: VoiceAttributes.ContentState(listening: false, switchToMBoard: true),
                                       staleDate: Date().addingTimeInterval(2))
            guard let activity = try? Activity.request(attributes: VoiceAttributes(), content: hint, style: .transient) else {
                throw SpeechProblem("Switch to MBoard first")
            }
            try? await Task.sleep(nanoseconds: 2_000_000_000)
            await activity.end(nil, dismissalPolicy: .immediate)
        }
        return .result()
    }
}

@available(iOS 18, *)
struct TranslateWithMBoard: AppIntent {
    static var title: LocalizedStringResource = "Translate with MBoard"
    static var description = IntentDescription("Translate the Burmese draft in the active field and review it in MBoard. Leave the cursor at the end without selecting text.")
    static var authenticationPolicy: IntentAuthenticationPolicy = .requiresLocalDeviceAuthentication
    @MainActor private static var inProgress = false

    @MainActor func perform() async throws -> some IntentResult {
        let invoked = Date()
        try Self.requireIdleKeyboard()
        guard !Self.inProgress else { throw SpeechProblem("A translation is already in progress.") }
        guard let bridge = TranslationBridge.shared else { throw SpeechProblem("The MBoard shared container is unavailable.") }
        Self.inProgress = true
        defer { Self.inProgress = false }
        let request = try bridge.begin(at: invoked, includesWholeField: true, supportsLongDrafts: true,
                                       translateInKeyboard: true)
        defer { bridge.finish(request) }
        while Date().timeIntervalSince(invoked) < 4 {
            try Task.checkCancellation()
            if bridge.wasReceived(request) { return .result() }
            guard bridge.exists(request) else { break }
            try await Task.sleep(for: .milliseconds(50))
        }
        throw SpeechProblem("Enable Allow Full Access and run the shortcut with MBoard open at the end of your draft.")
    }

    @MainActor private static func requireIdleKeyboard() throws {
        guard !KeyboardDictation.shared.active, !KeyboardDictation.shared.starting else {
            throw SpeechProblem("Stop Dictate with MBoard before translating.")
        }
    }
}

@available(iOS 18, *)
struct MBoardShortcuts: AppShortcutsProvider {
    static var appShortcuts: [AppShortcut] {
        AppShortcut(intent: DictateWithMBoard(), phrases: ["Dictate using \(.applicationName)"],
                    shortTitle: "Dictate with MBoard", systemImageName: "mic.fill")
        AppShortcut(intent: TranslateWithMBoard(), phrases: ["Translate using \(.applicationName)"],
                    shortTitle: "Translate with MBoard", systemImageName: "character.book.closed")
    }
}
