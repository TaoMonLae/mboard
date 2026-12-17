import AVFoundation
import SwiftUI

struct SavedAudioView: View {
    static let title = "သိမ်းထားသောအသံများ"
    @Environment(\.dismiss) private var dismiss
    @Environment(\.calendar) private var calendar
    @ObservedObject private var library = SavedAudioLibrary.shared
    @StateObject private var speech = NoteSpeech()
    @State private var calendarStart: HistoryDatePicker.Start?
    @State private var deleting: [SavedAudio] = []
    @State private var managingVoices = false
    @State private var requested: UUID?
    @State private var shareWhenReady = false
    @State private var sharing: SavedAudio?

    var body: some View {
        let groups = Dictionary(grouping: library.items) { calendar.startOfDay(for: $0.created) }
        let days = groups.keys.sorted(by: >)
        NavigationStack {
            ScrollViewReader { scroll in
                ScrollView {
                    LazyVStack(alignment: .leading, spacing: 12) {
                        if library.items.isEmpty {
                            empty
                        }
                        ForEach(days, id: \.self) { date in
                            Text(date.formatted(date: .long, time: .omitted))
                                .font(.subheadline.weight(.semibold)).foregroundStyle(.secondary)
                                .padding(.top, 8).id(date)
                            ForEach(groups[date, default: []]) { item in
                                card(item)
                            }
                        }
                    }.padding().frame(maxWidth: 760).frame(maxWidth: .infinity)
                }
                .background(Color(uiColor: .systemGroupedBackground))
                .navigationTitle(Self.title)
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    SheetCloseItem(identifier: "closeSavedAudio") { dismiss() }
                    ToolbarItemGroup(placement: .navigationBarTrailing) {
                        if days.count >= HistoryDatePicker.minimumSavedDays, let newest = days.first {
                            Button { calendarStart = .init(day: newest) } label: {
                                Label("ရက်စွဲအလိုက် ရှာရန်", systemImage: "calendar")
                            }
                        }
                        Menu {
                            Button { managingVoices = true } label: {
                                Label("Manage Voices", systemImage: "speaker.wave.2")
                            }
                            Button(role: .destructive) { deleting = library.items } label: {
                                Label("Clear Saved Audio", systemImage: "trash")
                            }.disabled(library.items.isEmpty)
                        } label: { Label("More", systemImage: "ellipsis") }
                    }
                }
                .sheet(item: $calendarStart) { start in
                    HistoryDatePicker(dates: Set(days), calendar: calendar, initial: start.day) { day in
                        calendarStart = nil
                        scroll.scrollTo(day, anchor: .top)
                    }
                }
            }
        }
        .onAppear { library.refresh() }
        .onDisappear { speech.close() }
        .onReceive(NotificationCenter.default.publisher(for: .willStartKeyboardDictation)) { _ in speech.close() }
        .onReceive(NotificationCenter.default.publisher(for: UIApplication.willResignActiveNotification)) { _ in
            requested = nil
            speech.close()
        }
        .onChange(of: library.files) { files in
            if let requested, files[requested] != nil, let item = library.items.first(where: { $0.id == requested }) {
                perform(item, share: shareWhenReady)
            }
        }
        .onChange(of: library.failures) { errors in
            if let requested, errors[requested] != nil { self.requested = nil }
        }
        .sheet(item: $sharing) { item in
            if let url = library.files[item.id] { AudioShareSheet(file: url) }
        }
        .sheet(isPresented: $managingVoices) {
            NavigationStack {
                ReadingVoicesView().toolbar {
                    SheetCloseItem(identifier: "closeSavedVoices") { managingVoices = false }
                }
            }
        }
        .onChange(of: managingVoices) { if $0 { requested = nil; speech.close() } }
        .alert(deleting.count == 1 ? "Delete saved audio?" : "Clear saved audio?",
               isPresented: Binding(get: { !deleting.isEmpty }, set: { if !$0 { deleting = [] } }),
               presenting: deleting) { entries in
            Button("Delete", role: .destructive) {
                requested = nil
                speech.close()
                library.delete(entries)
            }
            Button("Cancel", role: .cancel) {}
        } message: { _ in Text("This permanently deletes the saved text and audio. Voice notes will stay.") }
        .alert(library.notice ?? "", isPresented: Binding(get: { library.notice != nil },
                                                          set: { if !$0 { library.notice = nil } })) {
            Button("OK") { library.notice = nil }
        }
    }

    private var empty: some View {
        VStack(spacing: 14) {
            Image(systemName: "waveform.circle").font(.system(size: 48)).foregroundStyle(.secondary)
            Text("No Saved Audio").font(.headline)
            Text("ကီးဘုတ် သို့မဟုတ် MSpeech Lite မှ အသံထွက်ဖတ်ရန် စာကို ဖွင့်ပြီး သိမ်းရန် ခလုတ်ကို နှိပ်ပါ။")
                .lineSpacing(6).foregroundStyle(.secondary)
            Label("Save Audio", systemImage: "arrow.down.to.line").font(.subheadline)
        }
        .multilineTextAlignment(.center).padding(.top, 64).padding(.horizontal, 16)
        .frame(maxWidth: .infinity)
    }

    private func perform(_ item: SavedAudio, share: Bool) {
        requested = nil
        speech.close()
        guard let url = library.files[item.id] else {
            shareWhenReady = share
            requested = item.id
            library.prepare(item.id)
            return
        }
        if share { sharing = item }
        else { speech.playFile(url, source: .savedAudio(item.id)) }
    }

    @ViewBuilder private func status(_ item: SavedAudio) -> some View {
        if library.failures[item.id] == nil {
            HStack(spacing: 6) {
                if let url = library.files[item.id] {
                    Image(systemName: "checkmark.circle.fill").foregroundStyle(.green).accessibilityHidden(true)
                    Text("Ready").accessibilityIdentifier("savedAudioReady")
                    SavedDuration(url: url).foregroundStyle(.secondary)
                } else if library.rendering == item.id {
                    ProgressView().controlSize(.small).tint(.accentColor).accessibilityHidden(true)
                    Text("Preparing…").accessibilityIdentifier("savedAudioPreparing")
                } else {
                    Image(systemName: "clock").foregroundStyle(.secondary).accessibilityHidden(true)
                    Text("Waiting").accessibilityIdentifier("savedAudioWaiting")
                }
            }
            .font(.footnote.weight(.medium))
            .frame(minHeight: 20)
        }
    }

    private func card(_ item: SavedAudio) -> some View {
        let active = speech.source == .savedAudio(item.id)
        let waiting = requested == item.id
        return VStack(alignment: .leading, spacing: 6) {
            SavedReadingText(text: item.text)
            HStack(spacing: 4) {
                VStack(alignment: .leading, spacing: 4) {
                    Text(item.voice.name + " · " + String(format: "%g×", item.speed))
                    Text(item.created, style: .time)
                }
                .font(.caption).foregroundStyle(.secondary)
                Spacer(minLength: 0)
                if !active || speech.original == nil {
                    TranscriptActionButton(symbol: waiting ? "xmark.circle" : "waveform.circle.fill",
                                           label: waiting ? "Cancel request" : "Play saved audio", highlighted: true) {
                        if waiting { requested = nil } else { perform(item, share: false) }
                    }.frame(width: 44, height: 44).accessibilityIdentifier("playSavedAudio")
                }
                CopyTranscriptButton(text: item.text, inReader: false)
                Menu {
                    Button { perform(item, share: true) } label: {
                        Label("Share Audio", systemImage: "square.and.arrow.up")
                    }
                    ShareLink(item: item.text) { Label("Share Text", systemImage: "text.quote") }
                    Button(role: .destructive) { deleting = [item] } label: {
                        Label("Delete", systemImage: "trash")
                    }
                } label: {
                    Image(systemName: "ellipsis").frame(width: 44, height: 44).contentShape(Rectangle())
                }
                .foregroundStyle(.secondary).accessibilityLabel("More").accessibilityIdentifier("savedAudioMenu")
            }
            status(item)
            if active, let original = speech.original {
                OriginalPlaybackControls(playback: original).environmentObject(speech)
            } else if active, let error = speech.playbackError {
                Text(error).font(.footnote)
            } else if let error = library.failures[item.id] {
                Label(error, systemImage: "exclamationmark.triangle").font(.footnote).foregroundStyle(.secondary)
                if item.voice != .htetMyat && item.voice.folder == nil {
                    Button("Manage Voices") { managingVoices = true }
                } else {
                    Button("Retry") { library.prepare(item.id) }
                }
            }
        }
        .padding(.horizontal, 16).padding(.top, 16).padding(.bottom, 10)
        .background(Color(uiColor: .secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 20))
    }
}

private struct SavedDuration: View {
    let url: URL
    @State private var value: String?

    var body: some View {
        Text(value ?? "").monospacedDigit().task(id: url) {
            if let duration = try? await AVURLAsset(url: url).load(.duration), !Task.isCancelled {
                value = "· " + SavedTranscript.elapsed(duration.seconds)
            }
        }
    }
}

private struct SavedReadingText: View {
    let text: String
    @State private var expanded = false
    var body: some View {
        Button { expanded.toggle() } label: {
            Text(verbatim: text).font(.title3).lineSpacing(8)
                .multilineTextAlignment(.leading).lineLimit(expanded ? nil : 5)
                .frame(maxWidth: .infinity, alignment: .leading)
        }.buttonStyle(.plain).accessibilityHint(expanded ? "Collapse" : "Expand")
    }
}

private struct AudioShareSheet: UIViewControllerRepresentable {
    let file: URL
    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: [file], applicationActivities: nil)
    }
    func updateUIViewController(_ controller: UIActivityViewController, context: Context) {}
}
