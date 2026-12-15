import Combine
import SwiftUI
import AppKit
import UniformTypeIdentifiers

private let ink = Color(red: 0.12, green: 0.12, blue: 0.21)
private let quiet = Color(red: 0.38, green: 0.40, blue: 0.49)
private let violet = Color(red: 0.34, green: 0.26, blue: 0.85)
private let mist = Color(red: 0.94, green: 0.93, blue: 1)
private let line = Color(red: 0.89, green: 0.89, blue: 0.93)
private let paper = Color(red: 0.969, green: 0.970, blue: 0.987)

private func seconds(_ value: Double) -> String { String(format: "%.2f s", value) }

private extension View {
    func card() -> some View {
        background(Color.white, in: RoundedRectangle(cornerRadius: 16))
            .overlay(RoundedRectangle(cornerRadius: 16).stroke(line, lineWidth: 1))
            .shadow(color: ink.opacity(0.035), radius: 4, y: 2)
    }
}

struct Workspace: View {
    @ObservedObject var studio: Studio
    @State private var info = false
    private let clock = Timer.publish(every: 0.05, on: .main, in: .common).autoconnect()
    var body: some View {
        VStack(spacing: 16) {
            header
            HStack(alignment: .top, spacing: 16) {
                editor.frame(minWidth: 306, idealWidth: 345, maxWidth: 410)
                comparison.frame(minWidth: 620, maxWidth: .infinity)
            }
            player
        }
        .padding(.horizontal, 22).padding(.top, 5).padding(.bottom, 20)
        .frame(minWidth: 1000, minHeight: 720)
        .foregroundStyle(ink).background(paper.ignoresSafeArea()).tint(violet)
        .preferredColorScheme(.light)
        .onReceive(clock) { _ in studio.tick() }
        .onReceive(NotificationCenter.default.publisher(for: NSApplication.willTerminateNotification)) { _ in studio.cleanup() }
        .alert("Voice Lab", isPresented: Binding(get: { studio.message != nil }, set: { _ in studio.message = nil })) {
            Button("OK") { studio.message = nil }
        } message: { Text(studio.message ?? "") }
    }

    private var header: some View {
        HStack(spacing: 12) {
            Image(systemName: "waveform").font(.system(size: 21, weight: .semibold))
                .foregroundStyle(.white).frame(width: 39, height: 39)
                .background(violet.gradient, in: RoundedRectangle(cornerRadius: 11))
            Text("MBoard Voice Lab").font(.system(size: 23, weight: .bold, design: .rounded))
            Spacer()
            Picker("Comparison", selection: Binding(get: { studio.naraMode }, set: { studio.switchView(lab: $0) })) {
                Text("All voices").tag(false)
                Text("Nara Lab").tag(true)
            }.labelsHidden().pickerStyle(.segmented).frame(width: 218).disabled(studio.busy)
            Spacer()
            Label("On this Mac", systemImage: "lock.fill")
                .font(.system(size: 12, weight: .medium)).foregroundStyle(quiet)
                .help("Text and audio stay on this Mac. Custom clips are removed on quit.")
            Button { info.toggle() } label: {
                Image(systemName: "info.circle").font(.system(size: 17)).foregroundStyle(quiet)
            }.buttonStyle(.plain).help("About the models and measurements")
                .popover(isPresented: $info, arrowEdge: .bottom) {
                    VStack(alignment: .leading, spacing: 12) {
                        Text("How to compare").font(.headline)
                        Text("Play any clip, switch with the arrows, or compare the checked voices in order. Generate runs one worker at a time. The starting clips were made locally from the example.")
                        Text("Audio is the clip length. Synthesis measures the model after loading. Total includes startup, loading and writing the WAV.")
                        Text("Peak RSS is the worker’s peak resident memory on this Mac. It may exclude GPU allocations. Phone keyboard memory requires separate testing.")
                        Text("The Pack column shows uncompressed files for one voice. Both windowed modes release the encoder before loading the decoder. The two menus below the table compare any pair of profiles.")
                        Text("MMS and F5 Myanmar weights are for noncommercial evaluation here. English, dates and numbers may be skipped or mispronounced. VoxCPM2 is experimental.")
                    }.frame(width: 320, alignment: .leading).padding(20).fixedSize(horizontal: false, vertical: true)
                }
        }
    }

    private var editor: some View {
        VStack(alignment: .leading, spacing: 15) {
            HStack {
                Text("Passage").font(.system(size: 17, weight: .semibold))
                Spacer()
                Menu("Examples") {
                    Button("Everyday conversation") { studio.text = studio.sample }
                    Button("Names and numbers") { studio.text = "ကိုမင်းမင်းရေ၊ ဒီနေ့ ညနေ ၅ နာရီမှာ ဆူးလေဘုရားရှေ့ တွေ့ကြမယ်။ ကားခက ၂၅၀၀ ကျပ်ပါ။" }
                    Button("Mixed English") { studio.text = "မင်္ဂလာပါ။ ဒီနေ့ မနက် Zoom meeting ပြီးရင် ဖုန်းဆက်ပေးပါ။ ကျေးဇူးတင်ပါတယ်။" }
                    Button("Longer paragraph") { studio.text = "မနက်စောစော လမ်းလျှောက်ထွက်တော့ မိုးဖွဲဖွဲလေး ရွာနေတယ်။ လမ်းထောင့်က လက်ဖက်ရည်ဆိုင်မှာ ခဏဝင်ထိုင်ရင်း သူငယ်ချင်းဟောင်းတစ်ယောက်နဲ့ ပြန်ဆုံခဲ့တယ်။ အရင်က အကြောင်းတွေ ပြန်ပြောရင်း အချိန်ကုန်လို့ ကုန်မှန်းတောင် မသိလိုက်ဘူး။" }
                }.fixedSize().disabled(studio.busy)
            }
            VStack(alignment: .leading, spacing: 8) {
                TextEditor(text: $studio.text).font(.system(size: 18)).lineSpacing(6)
                    .scrollContentBackground(.hidden).disabled(studio.busy)
                    .frame(minHeight: 124, maxHeight: .infinity)
                    .overlay(alignment: .topLeading) {
                        if studio.text.isEmpty {
                            Text("Type or paste Burmese text…").foregroundStyle(quiet).padding(.leading, 5).allowsHitTesting(false)
                        }
                    }
                HStack {
                    Text("\(studio.count) / 600").monospacedDigit()
                        .foregroundStyle(studio.count > 600 ? Color.red : quiet)
                    Spacer()
                    Button("Clear") { studio.text = "" }.buttonStyle(.link).disabled(studio.busy || studio.text.isEmpty)
                }.font(.system(size: 12)).padding(.horizontal, 5)
            }.padding(11).background(paper, in: RoundedRectangle(cornerRadius: 10))
                .overlay(RoundedRectangle(cornerRadius: 10).stroke(line))
            if !studio.valid {
                Text(studio.count > 600 ? "Shorten the passage to 600 Unicode characters." : "Include some Burmese text to generate audio.")
                    .foregroundStyle(quiet).font(.callout)
            }
            if studio.naraMode {
                HStack {
                    Text("Nara Mini").font(.headline)
                    Spacer()
                    Picker("Speaker", selection: Binding(get: { studio.speaker }, set: { studio.switchView(lab: true, voice: $0) })) {
                        ForEach(Voice.speakers) { voice in Text(voice.name).tag(voice.id) }
                    }.labelsHidden().frame(width: 142).disabled(studio.busy)
                }
                Text("Windowed uses Mixed 4/8. INT4 Windowed uses the smaller 4-bit pack. Both split the audio into overlapping sections. Listen for changes in tone and audible joins.")
                    .font(.system(size: 12)).lineSpacing(2).foregroundStyle(quiet).fixedSize(horizontal: false, vertical: true)
            } else {
                HStack {
                    Text("Freococo · Brisk").font(.headline)
                    Spacer()
                    Text("\(studio.reduction)% shorter").font(.system(size: 12, weight: .semibold))
                        .monospacedDigit().foregroundStyle(violet)
                }
                Slider(value: Binding(get: { Double(studio.reduction) }, set: {
                    studio.reduction = Int($0)
                    studio.selected.insert("brisk")
                }), in: 5...35, step: 5).disabled(studio.busy).accessibilityLabel("Shorten predicted durations")
                Text("Adjusts how long the voice holds each sound during synthesis. Playback stays at normal speed.")
                    .font(.system(size: 12)).lineSpacing(2).foregroundStyle(quiet).fixedSize(horizontal: false, vertical: true)
            }
            Divider()
            Button {
                if studio.busy { studio.cancel() }
                else { studio.generate(studio.checked) }
            } label: {
                Label(studio.busy ? (studio.cancelling ? "Stopping…" : "Stop generation") :
                        "Generate selected (\(studio.selected.count))",
                      systemImage: studio.busy ? "stop.fill" : "waveform")
                    .font(.system(size: 14, weight: .semibold)).frame(maxWidth: .infinity).frame(height: 42)
                    .foregroundStyle(.white)
                    .background(studio.busy ? ink : violet, in: RoundedRectangle(cornerRadius: 10))
            }.buttonStyle(.plain).keyboardShortcut(.return, modifiers: .command)
                .disabled(studio.cancelling || (!studio.busy && (!studio.valid || studio.selected.isEmpty)))
                .opacity(!studio.busy && (!studio.valid || studio.selected.isEmpty) ? 0.45 : 1)
        }.padding(19).card()
    }

    private var comparison: some View {
        VStack(spacing: 0) {
            HStack {
                Text(studio.naraMode ? "Voice packs" : "Voices").font(.system(size: 17, weight: .semibold))
                Text("\(studio.ready.count) of \(studio.voices.count) ready").font(.callout).foregroundStyle(quiet)
                Spacer()
                Button {
                    if studio.sequencing { studio.stop() } else { studio.compare() }
                } label: {
                    Label(studio.sequencing ? "Stop comparison" : "Play selected",
                          systemImage: studio.sequencing ? "stop.fill" : "play.fill")
                }
                .buttonStyle(.bordered).controlSize(.small)
                .disabled(!studio.sequencing && (studio.checked.isEmpty || studio.checked.contains { studio.clips[$0.id] == nil }))
                .help("Listen to the checked voices in order")
                Divider().frame(height: 15).padding(.horizontal, 4)
                Button("All") { studio.selected = Set(studio.voices.map(\.id)) }
                Button("None") { studio.selected = [] }
            }.buttonStyle(.link).disabled(studio.busy).padding(.horizontal, 19).frame(height: 52)
            HStack(spacing: 8) {
                Text(studio.naraMode ? "PROFILE" : "VOICE").padding(.leading, 32)
                Spacer()
                if studio.naraMode {
                    Text("PACK").frame(width: 72, alignment: .trailing).help("Model files and voice metadata on disk")
                }
                Text("AUDIO").frame(width: 63, alignment: .trailing)
                Text("SYNTHESIS").frame(width: 76, alignment: .trailing)
                Text("TOTAL").frame(width: 66, alignment: .trailing)
                Text("PEAK RSS").frame(width: 81, alignment: .trailing)
                Color.clear.frame(width: 65)
            }.font(.system(size: 10, weight: .semibold)).tracking(0.5)
                .foregroundStyle(quiet).padding(.horizontal, 18).frame(height: 29).background(paper)
            ForEach(studio.voices) { voice in
                Rectangle().fill(line.opacity(0.75)).frame(height: 1)
                row(voice)
            }
            if studio.naraMode { NaraSummary(studio: studio) }
        }.clipShape(RoundedRectangle(cornerRadius: 16)).card()
    }

    private func row(_ voice: Voice) -> some View {
        let id = voice.id
        let playing = studio.current?.id == id && studio.isPlaying
        let active = studio.active == id
        let queued = studio.queue.contains { $0.id == id }
        let clip = studio.clips[id]
        return HStack(spacing: 8) {
            Toggle(voice.name, isOn: Binding(get: { studio.selected.contains(id) }, set: {
                if $0 { studio.selected.insert(id) } else { studio.selected.remove(id) }
            })).labelsHidden().toggleStyle(.checkbox).disabled(studio.busy).frame(width: 23)
                .accessibilityLabel(voice.name + " " + voice.detail)
            VStack(alignment: .leading, spacing: 2) {
                Text(voice.name).font(.system(size: 14, weight: .semibold))
                Text(voice.detail).font(.system(size: 11.5)).foregroundStyle(quiet)
            }.lineLimit(1)
            Spacer(minLength: 0)
            if studio.naraMode {
                Text(studio.packBytes[id].map { String(format: "%.1f MiB", Double($0) / 1048576) } ?? "Missing")
                    .frame(width: 72, alignment: .trailing)
            }
            HStack(spacing: 8) {
                if active || queued {
                    HStack {
                        if active { ProgressView().controlSize(.small) }
                        Text(active ? "Generating…" : "Queued").foregroundStyle(quiet)
                    }.frame(width: 310, alignment: .trailing)
                } else if let error = studio.failures[id] {
                    Label("Retry", systemImage: "exclamationmark.circle").foregroundStyle(.orange).help(error).frame(width: 310, alignment: .trailing)
                } else if let clip {
                    Text(seconds(clip.duration)).frame(width: 63, alignment: .trailing)
                    Text(seconds(clip.stats.synthesis)).frame(width: 76, alignment: .trailing)
                    Text(seconds(clip.stats.elapsed ?? 0)).frame(width: 66, alignment: .trailing)
                    Text("\(Int((Double(clip.stats.peak) / 1048576).rounded())) MiB")
                        .frame(width: 81, alignment: .trailing)
                } else {
                    Text("Ready to generate").foregroundStyle(quiet).frame(width: 310, alignment: .trailing)
                }
            }.lineLimit(1)
            HStack(spacing: 6) {
                Button {
                    if clip != nil { studio.play(voice) }
                    else { studio.generate([voice], playWhenReady: true) }
                } label: {
                    Image(systemName: clip == nil ? "waveform.badge.plus" : playing ? "pause.fill" : "play.fill")
                        .font(.system(size: 13, weight: .bold)).foregroundStyle(playing ? .white : violet)
                        .frame(width: 31, height: 31).background(playing ? violet : mist, in: Circle())
                }.disabled(clip == nil && (studio.busy || !studio.valid))
                    .help(clip == nil ? "Generate and play" : playing ? "Pause" : "Play \(voice.name)")
                Menu {
                    Button("Generate this voice") { studio.generate([voice]) }.disabled(studio.busy || !studio.valid)
                    Button("Save WAV…") { studio.export(voice) }.disabled(clip == nil)
                } label: {
                    Image(systemName: "ellipsis").font(.system(size: 14, weight: .bold)).frame(width: 23, height: 28)
                }.menuStyle(.borderlessButton).menuIndicator(.hidden).frame(width: 23).help("Voice options")
            }.buttonStyle(.plain).frame(width: 65, alignment: .trailing)
        }.font(.system(size: 12.5).monospacedDigit()).padding(.horizontal, 18)
            .frame(minHeight: studio.naraMode ? 44 : 47, maxHeight: .infinity)
            .background(studio.current?.id == id ? mist.opacity(0.56) : Color.clear)
    }

    private var player: some View {
        HStack(spacing: 16) {
            HStack(spacing: 14) {
                Button { studio.step(-1) } label: { Image(systemName: "backward.end.fill") }.help("Previous voice")
                Button {
                    if let voice = studio.current ?? studio.ready.first { studio.play(voice) }
                } label: {
                    Image(systemName: studio.isPlaying ? "pause.fill" : "play.fill")
                        .foregroundStyle(.white).frame(width: 40, height: 40).background(violet, in: Circle())
                }.help(studio.isPlaying ? "Pause" : "Play")
                Button { studio.step(1) } label: { Image(systemName: "forward.end.fill") }.help("Next voice")
            }.buttonStyle(.plain).disabled(studio.ready.isEmpty).font(.system(size: 15))
            VStack(alignment: .leading, spacing: 3) {
                Text(studio.current?.name ?? "Listen & compare").font(.headline)
                Text(studio.naraMode ? (Voice.speakers.first { $0.id == studio.speaker }?.name ?? "Nara Mini") :
                     (studio.current?.detail ?? (studio.ready.isEmpty ? "Generate a voice first" : "Choose a play button")))
                    .font(.system(size: 12)).foregroundStyle(quiet)
            }.frame(width: 145, alignment: .leading)
            GeometryReader { proxy in
                Canvas { context, size in
                    let bars = studio.bars
                    if bars.isEmpty {
                        context.fill(Path(roundedRect: CGRect(x: 0, y: size.height/2 - 2, width: size.width, height: 4),
                                          cornerRadius: 2), with: .color(line))
                    } else {
                        let step = size.width / CGFloat(bars.count)
                        for (index, value) in bars.enumerated() {
                            let x = CGFloat(index) * step, height = max(3, value * size.height)
                            let bar = CGRect(x: x, y: (size.height - height)/2, width: max(1, step * 0.68), height: height)
                            let played = x < size.width * studio.position / max(0.1, studio.duration)
                            context.fill(Path(roundedRect: bar, cornerRadius: 1), with: .color(played ? violet : violet.opacity(0.25)))
                        }
                    }
                }.contentShape(Rectangle()).gesture(DragGesture(minimumDistance: 0).onChanged {
                    studio.seek($0.location.x / proxy.size.width)
                })
            }.frame(height: 42)
            Text(String(format: "%.1f / %.1f s", studio.position, studio.duration))
                .monospacedDigit().font(.callout).foregroundStyle(quiet).frame(minWidth: 83)
            Button {
                if let voice = studio.current { studio.export(voice) }
            } label: { Label("Save WAV", systemImage: "square.and.arrow.down") }
                .disabled(studio.current == nil).controlSize(.large)
        }.padding(.horizontal, 22).frame(height: 76).card()
    }
}

#if !VOICE_LAB_TEST
@main struct VoiceLab: App {
    @StateObject private var studio = Studio()
    var body: some Scene {
        Window("MBoard Voice Lab", id: "studio") {
            Workspace(studio: studio)
        }.windowStyle(.hiddenTitleBar).defaultSize(width: 1130, height: 780)
            .windowResizability(.contentMinSize)
    }
}
#endif

private struct NaraSummary: View {
    @ObservedObject var studio: Studio
    @State private var index = 7
    @State private var baseline = 6

    var body: some View {
        let other = studio.voices[index]
        let original = studio.voices[baseline].id
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                Picker("Compare", selection: $index) {
                    ForEach(studio.voices.indices, id: \.self) { i in
                        Text(studio.voices[i].name).tag(i)
                    }
                }.labelsHidden().fixedSize()
                Text("vs.").font(.headline)
                Picker("Baseline", selection: $baseline) {
                    ForEach(studio.voices.indices, id: \.self) { i in
                        Text(studio.voices[i].name).tag(i)
                    }
                }.labelsHidden().fixedSize()
                Spacer()
                Text("On this Mac").font(.callout).foregroundStyle(quiet)
            }
            HStack(spacing: 24) {
                metric("Pack size", studio.packBytes[original].map(Double.init), studio.packBytes[other.id].map(Double.init))
                metric("Peak memory", studio.clips[original].map { Double($0.stats.peak) },
                       studio.clips[other.id].map { Double($0.stats.peak) })
                metric("Total time", studio.clips[original]?.stats.elapsed, studio.clips[other.id]?.stats.elapsed)
            }
        }
        .padding(.horizontal, 20).frame(height: 106).background(paper)
        .overlay(alignment: .top) { Divider() }
        .onChange(of: studio.current?.id) { _, id in
            if let i = studio.voices.firstIndex(where: { $0.id == id }), i != baseline { index = i }
        }
    }

    private func metric(_ label: String, _ base: Double?, _ new: Double?) -> some View {
        let ratio = base.flatMap { start in new.map { $0 / max(start, 0.00001) } }
        let delta = Int(((ratio ?? 1) * 100).rounded()) - 100
        let tint = delta <= 0 ? violet : Color(red: 0.68, green: 0.35, blue: 0.12)
        return VStack(alignment: .leading, spacing: 7) {
            HStack {
                Text(label).font(.system(size: 12, weight: .medium)).foregroundStyle(quiet)
                Spacer()
                Text(ratio == nil ? "—" : (delta > 0 ? "+" : "") + "\(delta)%")
                    .font(.system(size: 15, weight: .bold, design: .rounded)).foregroundStyle(tint)
            }
            GeometryReader { proxy in
                let limit = max(1, ratio ?? 1)
                VStack(alignment: .leading, spacing: 4) {
                    Capsule().fill(quiet.opacity(0.27)).frame(width: proxy.size.width / limit, height: 5)
                    Capsule().fill(tint).frame(width: proxy.size.width * (ratio ?? 0) / limit, height: 5)
                }
            }.frame(height: 14)
        }.help("Gray shows the baseline on the right. Generate both clips to compare memory and time.")
    }
}
