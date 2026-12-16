import SwiftUI

/// A single renderer for the entire tab, including sheets. Never attach the
/// WebKit page to a recyclable history row or store speech in a transcript.
@MainActor
final class NoteSpeech: ObservableObject {
    enum Source: Equatable {
        case reader
        case note(UUID)
        case translation(UUID, String)
    }

    let host = UIView()
    let voice: ReadAloud
    @Published private(set) var source: Source?

    init() {
        voice = ReadAloud(host: host)
    }

    func play(_ text: String, from source: Source) {
        guard RecordingSession.shared.phase == .ready, !KeyboardDictation.shared.active,
              !KeyboardDictation.shared.starting else { return }
        if self.source == source && voice.active {
            voice.togglePause()
            return
        }
        if self.source != source { close() }
        self.source = source
        voice.start(text, savedNote: source != .reader, current: { [weak self] in
            self?.source == source && RecordingSession.shared.phase == .ready
        }, prepare: {})
    }

    func close() {
        guard source != nil else { return }
        voice.close()
        source = nil
    }

    func stopNote(_ id: UUID) {
        if source == .note(id) { close() }
        else { stopTranslation(id) }
    }

    func stopTranslation(_ id: UUID) {
        if case let .translation(note, _) = source, note == id { close() }
    }
}

struct NoteSpeechHost: UIViewRepresentable {
    let speech: NoteSpeech
    func makeUIView(context: Context) -> UIView { speech.host }
    func updateUIView(_ uiView: UIView, context: Context) {}
}

struct NoteSpeaker: View {
    @EnvironmentObject private var speech: NoteSpeech
    let source: NoteSpeech.Source
    let text: String
    private var translation: Bool {
        if case .translation = source { return true }
        return false
    }

    var body: some View {
        TranscriptActionButton(symbol: "speaker.wave.2.fill",
                               label: translation ? "Read translation aloud" : "Read note aloud",
                               highlighted: false) {
            speech.play(text, from: source)
        }
        .frame(width: 44, height: 44)
        .accessibilityIdentifier(translation ? "readTranslation" : "readNote")
    }
}

private struct PlaybackSpeed: View {
    @ObservedObject var voice: ReadAloud

    var body: some View {
        Picker("Playback speed", selection: $voice.rate) {
            Text("0.8×").tag(Float(0.8))
            Text("1×").tag(Float(1))
            Text("1.2×").tag(Float(1.2))
        }
        .pickerStyle(.segmented)
        .frame(maxWidth: 178)
        .accessibilityIdentifier("noteSpeed")
    }
}

struct NotePlayback: View {
    @EnvironmentObject private var speech: NoteSpeech
    let source: NoteSpeech.Source

    var body: some View {
        if speech.source == source {
            NotePlaybackControls(voice: speech.voice)
        }
    }
}

private struct NotePlaybackControls: View {
    @ObservedObject var voice: ReadAloud

    var body: some View {
        if voice.isPreparing {
            SpeechPreparationLabel()
                .font(.subheadline)
                .padding(.horizontal, 12)
                .background(Color.accentColor.opacity(0.10), in: Capsule())
                .accessibilityIdentifier("noteSpeechStatus")
        } else if !voice.status.isEmpty {
            Text([voice.status, voice.sectionProgress].compactMap { $0 }.joined(separator: " · ")).font(.footnote).foregroundStyle(.secondary)
                .padding(.vertical, 6)
                .frame(minHeight: 40)
                .accessibilityIdentifier("noteSpeechStatus")
        }
        if voice.active {
            HStack(spacing: 4) {
                PlaybackSpeed(voice: voice)
                Spacer(minLength: 0)
                Button { voice.togglePause() } label: {
                    Label(voice.paused ? "Resume" : "Pause", systemImage: voice.paused ? "play.fill" : "pause.fill")
                        .labelStyle(.iconOnly).frame(width: 44, height: 44)
                }.accessibilityIdentifier("pauseNote")
                Button { voice.stop() } label: {
                    Label("Stop", systemImage: "stop.fill").labelStyle(.iconOnly).frame(width: 44, height: 44)
                }.accessibilityIdentifier("stopNote")
            }.buttonStyle(.borderless)
        }
    }
}

struct ReaderDraft {
    var text = ""
    var undo: String?
    var notice = ""

    mutating func clear() {
        undo = text
        text = ""
        notice = ""
    }
}

struct TextReader: View {
    @Binding var draft: ReaderDraft
    @ObservedObject var voice: ReadAloud
    @Binding var managingVoices: Bool
    @EnvironmentObject private var speech: NoteSpeech
    @FocusState private var editing: Bool
    @State private var selected = ReadingVoice.selected
    @State private var installed = ReadingVoice.installed

    private func refreshVoices() {
        installed = ReadingVoice.installed
        selected = ReadingVoice.selected
    }

    private var voiceMenu: some View {
        Menu {
            ForEach(installed) { choice in
                Button {
                    speech.close()
                    if !choice.select() { draft.notice = "Couldn’t select this voice." }
                    refreshVoices()
                } label: {
                    if choice == selected { Label(choice.name, systemImage: "checkmark") }
                    else { Text(choice.name) }
                }
            }
            Divider()
            Button("Manage Voices") {
                editing = false
                speech.close()
                managingVoices = true
            }
        } label: {
            HStack(spacing: 5) {
                Label(selected.name, systemImage: "waveform")
                Image(systemName: "chevron.down").font(.caption)
            }.font(.subheadline.weight(.medium)).frame(minHeight: 44)
        }
        .accessibilityLabel("Voice, " + selected.name)
        .accessibilityValue(installed.count == 1 ? "1 installed voice" : "\(installed.count) installed voices")
        .accessibilityIdentifier("readerVoice")
        .onAppear(perform: refreshVoices)
        .onReceive(NotificationCenter.default.publisher(for: UIApplication.didBecomeActiveNotification)) { _ in
            refreshVoices()
        }
        .onReceive(NotificationCenter.default.publisher(for: VoiceDownloads.installed)) { _ in
            refreshVoices()
        }
        .onChange(of: editing) { focused in
            if !focused { refreshVoices() }
        }
        .onChange(of: managingVoices) { showing in
            if showing { editing = false }
            else { refreshVoices() }
        }
    }

    @Environment(\.verticalSizeClass) private var vertical
    @Environment(\.dynamicTypeSize) private var type

    var body: some View {
        let count = TranslationDraft.writtenCount(draft.text)
        let warning = count == nil ? ReadAloud.limitMessage : draft.notice
        ViewThatFits(in: .vertical) {
            content(count: count, warning: warning)
            ScrollView { content(count: count, warning: warning) }
        }
        .scrollDismissesKeyboard(.immediately)
        .padding(.horizontal, 16).padding(.vertical, 12)
        .frame(maxWidth: 640, maxHeight: .infinity)
        .background {
            Color.clear.contentShape(Rectangle()).onTapGesture { editing = false }
        }
    }

    private func content(count: Int?, warning: String) -> some View {
        VStack(spacing: 12) {
            VStack(spacing: 0) {
                TextEditor(text: Binding(get: { draft.text }, set: { value in
                    guard value != draft.text else { return }
                    speech.close()
                    draft = ReaderDraft(text: value)
                }))
                .font(.body).lineSpacing(7)
                .scrollContentBackground(.hidden)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .focused($editing)
                .accessibilityLabel("Text to read aloud").accessibilityIdentifier("readerText")
                .overlay(alignment: .topLeading) {
                    if draft.text.isEmpty {
                        Text("ဖတ်ပြစေလိုသော စာကို ရိုက်ထည့်ပါ သို့မဟုတ် ကူးထည့်ပါ။")
                            .font(.body).foregroundStyle(.secondary).lineSpacing(7)
                            .padding(.horizontal, 5).padding(.top, 8).allowsHitTesting(false)
                    }
                }
                .frame(minHeight: vertical == .compact ? 76 : 120, maxHeight: .infinity)
                Divider()
                HStack {
                    if let count {
                        Text(verbatim: count.formatted() + " / 2,000")
                            .foregroundStyle(.secondary).monospacedDigit()
                            .accessibilityIdentifier("readerCount")
                    }
                    Spacer()
                    Button(draft.undo == nil ? "Clear" : "Undo") {
                        speech.close()
                        if let undo = draft.undo { draft = ReaderDraft(text: undo) }
                        else { draft.clear() }
                    }
                    .disabled(draft.text.isEmpty && draft.undo == nil)
                    .frame(minWidth: 44, minHeight: 44)
                    .accessibilityIdentifier("readerClear")
                }.font(.subheadline)
                .contentShape(Rectangle()).onTapGesture { editing = false }
            }
            .padding(.horizontal, 16).padding(.top, 10)
            .background(Color(uiColor: .secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 20))
            if voice.status == ReadAloud.reading {
                Text(voice.status).font(.subheadline).foregroundStyle(.secondary)
                    .padding(.vertical, 6)
            } else if !warning.isEmpty || (!voice.active && !voice.status.isEmpty) {
                Text(warning.isEmpty ? voice.status : warning)
                    .font(.footnote).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
                    .accessibilityIdentifier("readerNotice")
            }
            let layout = type.isAccessibilitySize ? AnyLayout(VStackLayout()) : AnyLayout(HStackLayout())
            layout {
                voiceMenu
                if !type.isAccessibilitySize { Spacer(minLength: 0) }
                PlaybackSpeed(voice: voice)
            }.padding(.horizontal, 2)
            HStack {
                Button {
                    editing = false
                    draft.notice = ""
                    speech.play(draft.text, from: .reader)
                } label: {
                    if voice.isPreparing {
                        SpeechPreparationLabel(color: .white).frame(maxWidth: .infinity)
                    } else {
                        HStack(spacing: 8) {
                            Image(systemName: voice.active && !voice.paused ? "pause.fill" : "play.fill")
                                .accessibilityHidden(true)
                            Text(voice.active ? (voice.paused ? "Resume" : "Pause") : "အသံထွက်ဖတ်ပါ")
                                .multilineTextAlignment(.center)
                                .lineLimit(nil)
                                .fixedSize(horizontal: false, vertical: true)
                        }
                        .padding(.vertical, 4)
                        .frame(maxWidth: .infinity)
                    }
                }
                .buttonStyle(.borderedProminent)
                .accessibilityHint(voice.isPreparing ? "Pause" : "")
                .disabled(count == nil || draft.text.allSatisfy(\.isWhitespace) || draft.text.utf8.contains(0))
                .accessibilityIdentifier("readerPlay")
                if voice.active {
                    Button { speech.close() } label: {
                        Label("Stop", systemImage: "stop.fill").labelStyle(.iconOnly)
                    }.buttonStyle(.bordered).accessibilityIdentifier("readerStop")
                }
            }
            .buttonBorderShape(.capsule).controlSize(.large).font(.headline)
        }
    }
}
