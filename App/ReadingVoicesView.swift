import AVFoundation
import SwiftUI

struct ReadingVoicesView: View {
    static let title = "အသံထွက်ဖတ်ပြခြင်း"
    static let source = URL(string: "https://huggingface.co/YeeNyunn/nara-mini-v1")!
    static let release = URL(string: VoicePack.release + "tag/" + VoicePack.revision)!
    @ObservedObject private var downloads = VoiceDownloads.shared
    @StateObject private var sample = VoiceSample()
    @State private var selected = ReadingVoice.selected
    @State private var removing: ReadingVoice?
    @State private var error: String?
    @Environment(\.scenePhase) private var phase

    var body: some View {
        List {
            Section {
                VStack(alignment: .leading, spacing: 5) {
                    Text("Nara Mini v1").font(.headline)
                    Link("YeeNyunn/nara-mini-v1 ↗", destination: Self.source)
                        .accessibilityHint("Opens the original model on Hugging Face")
                    Text("Optimized by MBoard").foregroundStyle(.secondary)
                }.font(.subheadline).padding(.vertical, 4)
            }
            Section {
                ForEach(ReadingVoice.allCases) { voice in
                    row(voice)
                }
            } footer: {
                Text("အသံနမူနာကို နားထောင်ရန် ▶ ကို နှိပ်ပါ။ အသံရွေးရန် ဒေါင်းလုဒ်လုပ်ပြီးသော အသံအမည်ကို နှိပ်ပါ။")
                    .lineSpacing(4)
            }
            if let message = error ?? sample.error {
                Text(message).foregroundStyle(.secondary)
            }
            Section {
                Link("Voice downloads · GitHub ↗", destination: Self.release)
                NavigationLink("Credits and Licenses") { CreditsView() }
            } footer: {
                Text("Previews and reading work offline. Optional voices download from GitHub.")
            }
        }
        .navigationTitle(Self.title).navigationBarTitleDisplayMode(.inline)
        .onAppear { selected = .selected }
        .onDisappear { sample.stop() }
        .onChange(of: phase) { if $0 != .active { sample.stop() } else { selected = .selected } }
        .alert("Remove \(removing?.name ?? "")?", isPresented: Binding(
            get: { removing != nil }, set: { if !$0 { removing = nil } }), presenting: removing) { voice in
            Button("Remove", role: .destructive) { remove(voice) }
            Button("Cancel", role: .cancel) {}
        } message: { voice in
            Text(selected == voice ? "Htet Myat will be selected. You can download this voice again." :
                    "You can download this voice again.")
        }
    }

    private func remove(_ voice: ReadingVoice) {
        guard voice != .htetMyat, let folder = voice.folder else { return }
        do {
            try FileManager.default.removeItem(at: folder)
            if KeyboardPreferences.readingVoiceID == voice.rawValue { ReadingVoice.htetMyat.select() }
            selected = .selected
            error = nil
            removing = nil
        } catch { self.error = "Couldn’t remove this voice. Try again." }
    }

    private func row(_ voice: ReadingVoice) -> some View {
        let pack = voice.pack
        let ready = voice == .htetMyat || voice.folder != nil
        let playing = sample.current == voice
        let state = downloads.states[voice]
        return VStack(alignment: .leading, spacing: 8) {
            ViewThatFits(in: .horizontal) {
                HStack(spacing: 8) {
                    details(voice, ready, playing).fixedSize(horizontal: true, vertical: false)
                    Spacer(minLength: 0)
                    action(voice, pack, ready, state).fixedSize()
                }
                VStack(alignment: .leading) {
                    details(voice, ready, playing)
                    action(voice, pack, ready, state)
                }
            }
            if !ready, let pack, let state {
                switch state {
                case .checking: ProgressView("Checking voice…")
                case .failed: Text("Download failed. Check your connection and free space.").font(.footnote)
                case .downloading(let bytes), .paused(let bytes):
                    let percent = min(1, Double(bytes) / Double(pack.bytes))
                    ProgressView(value: percent)
                    Text("\(mb(bytes)) of \(mb(pack.bytes)) · \(Int(percent * 100))%")
                        .font(.footnote.monospacedDigit()).foregroundStyle(.secondary)
                    HStack(spacing: 20) {
                        Button(state == .paused(bytes) ? "Resume" : "Pause") { downloads.toggle(voice) }
                        Button("Cancel Download", role: .destructive) { downloads.cancel(voice) }
                    }.font(.subheadline).frame(minHeight: 44)
                }
            }
        }.buttonStyle(.borderless).padding(.vertical, 5)
    }

    private func details(_ voice: ReadingVoice, _ ready: Bool, _ playing: Bool) -> some View {
        HStack(spacing: 8) {
            Button { sample.toggle(voice) } label: {
                Image(systemName: playing ? "stop.circle.fill" : "play.circle.fill")
                    .font(.title).frame(width: 44, height: 44)
            }.accessibilityLabel((playing ? "Stop " : "Preview ") + voice.name)
                .accessibilityIdentifier("preview-" + voice.id)
            let label = VStack(alignment: .leading, spacing: 3) {
                Text(voice.name).font(.headline).foregroundStyle(.primary)
                Text(voice.gender).font(.subheadline).foregroundStyle(.secondary)
                if let pack = voice.pack {
                    Text(mb(ready ? Int64(pack.files.reduce(0) { $0 + $1.size }) : pack.bytes))
                        .font(.caption).foregroundStyle(.secondary)
                }
            }.frame(minHeight: 44, alignment: .leading).contentShape(Rectangle())
            if ready {
                Button {
                    if voice.select() { selected = voice; error = nil }
                    else { error = "Couldn’t select this voice. Try again." }
                } label: { label }
                .buttonStyle(.plain)
                .accessibilityIdentifier("select-" + voice.id)
                .accessibilityAddTraits(voice == selected ? .isSelected : [])
            } else {
                label
            }
        }
    }

    @ViewBuilder private func action(_ voice: ReadingVoice, _ pack: VoicePack?, _ ready: Bool,
                                     _ state: VoiceDownloads.State?) -> some View {
        if ready {
            HStack(spacing: 6) {
                if selected == voice { Image(systemName: "checkmark").foregroundStyle(Color.accentColor) }
                if voice == .htetMyat {
                    Text("Included").font(.subheadline).foregroundStyle(.secondary)
                } else {
                    Menu {
                        Button("Remove Voice", role: .destructive) { removing = voice }
                    } label: { Image(systemName: "ellipsis").frame(width: 44, height: 44) }
                    .accessibilityLabel("Options for " + voice.name)
                }
            }
        } else if let pack, state == nil || state == .failed {
            Button(state == .failed ? "Retry" : "Download") { downloads.start(pack) }
                .buttonStyle(.bordered).buttonBorderShape(.capsule).controlSize(.large)
                .disabled(downloads.restoring)
                .accessibilityIdentifier("download-" + voice.id)
        }
    }

    private func mb(_ bytes: Int64) -> String {
        bytes.formatted(.byteCount(style: .decimal, allowedUnits: [.mb]))
    }
}

@MainActor private final class VoiceSample: NSObject, ObservableObject, AVAudioPlayerDelegate {
    @Published private(set) var current: ReadingVoice?
    @Published private(set) var error: String?
    private var player: AVAudioPlayer?

    func toggle(_ voice: ReadingVoice) {
        let previous = current
        stop()
        guard previous != voice else { return }
        error = nil
        do {
            guard let url = Bundle.main.url(forResource: voice.id, withExtension: "m4a", subdirectory: "voices")
                else { throw URLError(.fileDoesNotExist) }
            let clip = try AVAudioPlayer(contentsOf: url)
            clip.delegate = self
            try AVAudioSession.sharedInstance().setCategory(.playback, mode: .spokenAudio)
            player = clip
            guard clip.play() else { throw URLError(.cannotDecodeContentData) }
            current = voice
        } catch { stop(); self.error = "Couldn’t play the sample." }
    }
    func stop() {
        guard let player else { return }
        player.stop()
        self.player = nil
        current = nil
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
    }
    nonisolated func audioPlayerDidFinishPlaying(_ player: AVAudioPlayer, successfully flag: Bool) {
        Task { @MainActor in if self.player === player { stop() } }
    }
}
