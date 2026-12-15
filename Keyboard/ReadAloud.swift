import AVFoundation
import SwiftUI

/// One bounded inference at a time, including across keyboard controller changes.
private actor SpeechRenderer {
    static let shared = SpeechRenderer()
    enum Failure: Error { case memory, generation }

    func next(_ text: String, from start: Int) throws -> (Data, Int) {
        try Task.checkCancellation()
        var offset = start
        var low = ObjCBool(false)
        guard let data = BurmeseVoice.render(text, offset: &offset, stopped: { Task.isCancelled }, memory: &low) else {
            throw low.boolValue ? Failure.memory : Failure.generation
        }
        return (data, offset)
    }
}

@MainActor final class ReadAloud: ObservableObject {
    @Published private(set) var status = ""
    @Published private(set) var active = false
    @Published private(set) var paused = false
    @Published var rate: Float = 1 {
        didSet { player?.rate = rate }
    }
    private var player: AVAudioPlayer?
    private var task: Task<Void, Never>?
    private var ownsSession = false
    private var interruption: NSObjectProtocol?
    private var route: NSObjectProtocol?

    func start(_ text: String, current: @escaping () -> Bool, prepare: @escaping () async -> Void) {
        guard current(), !active else { return }
        guard TranslationTypography.containsMyanmar(text) else { status = "မြန်မာစာကိုသာ အသံထွက်ဖတ်နိုင်ပါသည်။"; return }
        guard !TranslationDraft.oversized(text) else { status = "စာလုံးရေ ၂၀၀၀ အထိသာရပါသည်"; return }
        active = true
        status = "Preparing voice…"
        task = Task { [weak self] in
            await prepare()
            guard let self, !Task.isCancelled else { return }
            guard current() else { stop(); return }
            do {
                var offset = 0
                while offset < text.utf16.count {
                    let (wav, end) = try await SpeechRenderer.shared.next(text, from: offset)
                    try Task.checkCancellation()
                    if wav.isEmpty {
                        if offset == 0 { stop("မြန်မာစာကိုသာ အသံထွက်ဖတ်နိုင်ပါသည်။"); return }
                        break
                    }
                    try await waitForPlayer()
                    guard current() else { stop(); return }
                    if !ownsSession { try beginSession() }
                    let audio = try AVAudioPlayer(data: wav, fileTypeHint: AVFileType.wav.rawValue)
                    audio.enableRate = true
                    audio.rate = rate
                    guard audio.play() else { throw SpeechRenderer.Failure.generation }
                    player = audio
                    status = "Reading aloud"
                    offset = end
                }
                try await waitForPlayer()
                stop()
            } catch {
                guard !Task.isCancelled else { return }
                if case SpeechRenderer.Failure.memory = error { stop("Low keyboard memory. Try again.") }
                else { stop("Couldn’t play speech. Try again.") }
            }
        }
    }

    private func beginSession() throws {
        let session = AVAudioSession.sharedInstance()
        try session.setCategory(.playback, mode: .spokenAudio, options: [.mixWithOthers])
        try session.setActive(true)
        ownsSession = true
        let center = NotificationCenter.default
        interruption = center.addObserver(forName: AVAudioSession.interruptionNotification,
                                          object: session, queue: .main) { [weak self] _ in
            MainActor.assumeIsolated { self?.stop() }
        }
        route = center.addObserver(forName: AVAudioSession.routeChangeNotification,
                                   object: session, queue: .main) { [weak self] note in
            if note.userInfo?[AVAudioSessionRouteChangeReasonKey] as? UInt == AVAudioSession.RouteChangeReason.oldDeviceUnavailable.rawValue {
                MainActor.assumeIsolated { self?.stop() }
            }
        }
    }

    private func waitForPlayer() async throws {
        while paused || player?.isPlaying == true { try await Task.sleep(nanoseconds: 40_000_000) }
        try Task.checkCancellation()
        player = nil
    }

    func togglePause() {
        if paused {
            if let player, player.currentTime > 0, !player.play() { stop("Couldn’t resume speech."); return }
        } else { player?.pause() }
        paused.toggle()
        status = paused ? "Paused" : "Reading aloud"
    }

    func stop(_ message: String = "") {
        task?.cancel()
        task = nil
        player?.stop()
        player = nil
        if let interruption { NotificationCenter.default.removeObserver(interruption) }
        if let route { NotificationCenter.default.removeObserver(route) }
        interruption = nil
        route = nil
        if ownsSession { try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation) }
        ownsSession = false
        active = false
        paused = false
        status = message
    }
}

struct SpeechPanel: View {
    let text: String
    @ObservedObject var voice: ReadAloud
    let current: () -> Bool
    let prepare: () async -> Void

    var body: some View {
        VStack(spacing: 6) {
            Text(voice.status.isEmpty ? "Read Aloud" : voice.status)
                .font(.headline).minimumScaleFactor(0.7).lineLimit(2)
                .padding(.horizontal, TranslationButton.titleInset)
                .frame(height: TranslationButton.headerButtonSize)
            ScrollView {
                Text(verbatim: text).lineSpacing(6)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.horizontal, 16).padding(.vertical, 6)
            }
            SpeechControls(text: text, voice: voice, current: current, prepare: prepare)
        }
        .padding(.top, TranslationButton.headerTopInset).padding(.bottom, 8)
    }
}

struct SpeechControls: View {
    let text: String
    @ObservedObject var voice: ReadAloud
    let current: () -> Bool
    let prepare: () async -> Void

    var body: some View {
        HStack(spacing: 12) {
            Menu {
                ForEach([Float(0.8), 1, 1.2], id: \.self) { speed in
                    Button(String(format: "%g×", speed)) { voice.rate = speed }
                }
            } label: { Text(String(format: "%g×", voice.rate)).frame(minWidth: 52, minHeight: 44) }
            if voice.active {
                Button { voice.togglePause() } label: {
                    Label(voice.paused ? "Resume" : "Pause", systemImage: voice.paused ? "play.fill" : "pause.fill")
                }.buttonStyle(.borderedProminent).accessibilityIdentifier("speechPause")
                Button("Stop") { voice.stop() }.buttonStyle(.bordered).accessibilityIdentifier("speechStop")
            } else {
                Button { voice.start(text, current: current, prepare: prepare) } label: {
                    Label("Read Aloud", systemImage: "speaker.wave.2.fill")
                }.buttonStyle(.borderedProminent).accessibilityIdentifier("speechPlay")
            }
        }
        .buttonBorderShape(.capsule).controlSize(.large).font(.subheadline)
        .onDisappear { voice.stop() }
    }
}
