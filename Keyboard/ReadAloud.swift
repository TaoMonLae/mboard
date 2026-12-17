import AVFoundation
import Darwin
import os
import SwiftUI

import UniformTypeIdentifiers
import WebKit
import notify

/// Keep scripts bundled. Only allow verified voice data from the shared folder. Stream weights to WebContent
/// without building a model-sized Data object in the extension.
@MainActor private final class VoiceAssets: NSObject, WKURLSchemeHandler {
    private let folder: URL?
    init(folder: URL?) { self.folder = folder }
    private var loads = [ObjectIdentifier: Task<Void, Never>]()

    #if MSPEECH_LITE
    private let resources = Bundle.keyboardResources
    #else
    private let resources = Bundle.main
    #endif

    func webView(_ webView: WKWebView, start task: WKURLSchemeTask) {
        let key = ObjectIdentifier(task)
        loads[key] = Task {
            defer { loads[key] = nil }
            // WebKit may cancel before the first main-actor turn. Sending even
            // the response headers to a stopped scheme task raises an exception.
            guard !Task.isCancelled else { return }
            guard let url = task.request.url, url.host == "local",
                  let root = resources.url(forResource: "nara", withExtension: nil),
                  ["/index.html", "/frontend.js", "/render.js", "/pack/ort.wasm.min.js",
                   "/pack/ort-wasm-simd-threaded.mjs", "/pack/ort-wasm-simd-threaded.wasm",
                   "/pack/english.js", "/pack/rules.json", "/pack/voice.json", "/pack/encoder.onnx", "/pack/encoder.bin",
                   "/pack/decoder.onnx", "/pack/decoder.bin"].contains(url.path) else {
                task.didFailWithError(URLError(.fileDoesNotExist))
                return
            }
            let mime = ["html": "text/html; charset=utf-8", "js": "text/javascript; charset=utf-8",
                        "wasm": "application/wasm", "json": "application/json"][url.pathExtension] ?? "application/octet-stream"
            do {
                let resource: URL
                if let folder, ["/pack/voice.json", "/pack/encoder.onnx", "/pack/encoder.bin",
                                "/pack/decoder.onnx", "/pack/decoder.bin"].contains(url.path) {
                    resource = folder.appendingPathComponent(url.lastPathComponent)
                } else {
                    resource = root.appendingPathComponent(String(url.path.dropFirst()))
                }
                let file = try FileHandle(forReadingFrom: resource)
                defer { try? file.close() }
                task.didReceive(HTTPURLResponse(url: url, statusCode: 200, httpVersion: nil,
                    headerFields: ["Content-Type": mime, "Access-Control-Allow-Origin": "*", "Cache-Control": "no-store"])!)
                while !Task.isCancelled {
                    guard let chunk = try file.read(upToCount: 128 * 1024) else {
                        task.didFinish()
                        return
                    }
                    task.didReceive(chunk)
                    // Give WebKit time to drain the IPC queue. Yield alone can
                    // enqueue many megabytes before the renderer takes a turn.
                    try await Task.sleep(nanoseconds: 1_000_000)
                }
            } catch {
                if !Task.isCancelled { task.didFailWithError(error) }
            }
        }
    }

    func webView(_ webView: WKWebView, stop task: WKURLSchemeTask) {
        loads.removeValue(forKey: ObjectIdentifier(task))?.cancel()
    }
}

@MainActor final class SpeechRenderer: NSObject, WKNavigationDelegate {
    enum Failure: Error { case generation }
    private let page: WKWebView
    private var ready = false
    private(set) var failed = false

    init(in host: UIView, folder: URL?) {
        let configuration = WKWebViewConfiguration()
        configuration.websiteDataStore = .nonPersistent()
        configuration.setURLSchemeHandler(VoiceAssets(folder: folder), forURLScheme: "mboard-voice")
        page = WKWebView(frame: CGRect(x: 0, y: 0, width: 1, height: 1), configuration: configuration)
        super.init()
        page.navigationDelegate = self
        page.isUserInteractionEnabled = false
        page.accessibilityElementsHidden = true
        page.alpha = 0.01
        host.insertSubview(page, at: 0)
        page.load(URLRequest(url: URL(string: "mboard-voice://local/index.html")!))
    }

    func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
        ready = true
        webView.evaluateJavaScript("void warmSpeech().catch(() => {})", completionHandler: nil)
    }
    func webViewWebContentProcessDidTerminate(_ webView: WKWebView) { failed = true }
    func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) { failed = true }
    func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) { failed = true }

    struct Window {
        let pcm: Data
        let phraseEnd: Bool
        let sentenceEnd: Bool
        let renderSeconds: Double
    }

    func next(_ text: String?) async throws -> Window? {
        // A cold WebContent process can take more than five seconds just to
        // start navigating. Continue as soon as it loads, or fail on a deadline.
        let deadline = ContinuousClock.now.advanced(by: .seconds(15))
        while !ready && !failed && ContinuousClock.now < deadline {
            try await Task.sleep(nanoseconds: 20_000_000)
        }
        try Task.checkCancellation()
        guard ready, !failed else { throw Failure.generation }
        var arguments: [String: Any] = [:]
        if let text { arguments["text"] = text }
        let result = try await page.callAsyncJavaScript("return await nextSpeech(typeof text === 'string' ? text : null)",
                                                        arguments: arguments, in: nil, contentWorld: .page)
        if result is NSNull { return nil }
        guard let packet = result as? [String: Any], let encoded = packet["pcm"] as? String,
              let phraseEnd = packet["phraseEnd"] as? Bool,
              let sentenceEnd = packet["sentenceEnd"] as? Bool,
              let milliseconds = packet["milliseconds"] as? Double,
              let data = Data(base64Encoded: encoded), !data.isEmpty,
              data.count <= 110_000, data.count.isMultiple(of: 2) else { throw Failure.generation }
        return Window(pcm: data, phraseEnd: phraseEnd, sentenceEnd: sentenceEnd, renderSeconds: milliseconds / 1000)
    }

    func discardText() {
        if ready && !failed { page.evaluateJavaScript("stopSpeech()", completionHandler: nil) }
    }

    func close() {
        guard page.navigationDelegate != nil else { return }
        page.navigationDelegate = nil
        page.stopLoading()
        page.loadHTMLString("", baseURL: nil)
        page.removeFromSuperview()
    }
}

/// Only hand completed sentences to the player. A partial next sentence counts
/// toward the head start but stays here until its final window arrives.
private struct SpeechReserve {
    private var pcm = Data()
    var isEmpty: Bool { pcm.isEmpty }
    var conversionBytes: Int { SpeechMemory.conversion(pcmBytes: pcm.count) }
    private var readyBytes = 0
    private var renderedSeconds = 0.0
    private var audioSeconds = 0.0

    var hasSentence: Bool { readyBytes > 0 }

    mutating func append(_ window: SpeechRenderer.Window) {
        pcm.append(window.pcm)
        let duration = Double(window.pcm.count) / 48_000
        audioSeconds += duration
        renderedSeconds += window.renderSeconds
        // Prefer a phrase boundary on long runs without sentence punctuation.
        // Keep a hard limit even if one model phrase is exceptionally long.
        let pending = pcm.count - readyBytes
        if window.sentenceEnd || (window.phraseEnd && pending >= 12 * 48_000) || pending >= 20 * 48_000 {
            readyBytes = pcm.count
        }
    }

    func ready(rate: Float, playing: Bool) -> Bool {
        guard hasSentence else { return false }
        if playing { return true }

        // Aim to cover two more decoder calls at the observed inference speed.
        let cost = renderedSeconds / audioSeconds * Double(rate)
        let target = min(8.5, max(3.2, 4.4 * cost + 0.8))
        return Double(pcm.count) / 48_000 >= target
    }

    mutating func take(finished: Bool) -> Data {
        let count = finished ? pcm.count : readyBytes
        readyBytes = 0
        let audio = pcm.prefix(count)
        pcm = Data(pcm.dropFirst(count))
        return audio
    }
}

/// Output only. Schedule contiguous 24 kHz mono buffers on one playback timeline.
/// Keep at most two converted buffers on the player while rendering the next.
@MainActor private final class SpeechOutput {
    private let engine = AVAudioEngine()
    private let source = AVAudioPlayerNode()
    private let pitch = AVAudioUnitTimePitch()
    private let format = AVAudioFormat(standardFormatWithSampleRate: 24000, channels: 1)!
    private(set) var queued = 0
    var rate: Float {
        get { pitch.rate }
        set { pitch.rate = newValue }
    }

    init(rate: Float) throws {
        engine.attach(source)
        engine.attach(pitch)
        engine.connect(source, to: pitch, format: format)
        engine.connect(pitch, to: engine.mainMixerNode, format: format)
        pitch.rate = rate
        try engine.start()
    }

    func enqueue(_ data: Data, paused: Bool) throws {
        let frames = AVAudioFrameCount(data.count / 2)
        guard let buffer = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: frames),
              let samples = buffer.floatChannelData?[0], engine.isRunning else {
            throw SpeechRenderer.Failure.generation
        }
        buffer.frameLength = frames
        data.withUnsafeBytes { bytes in
            for i in 0..<Int(frames) {
                samples[i] = Float(bytes.loadUnaligned(fromByteOffset: i*2, as: Int16.self)) / 32768
            }
        }
        queued += 1
        source.scheduleBuffer(buffer, completionCallbackType: .dataPlayedBack) { [weak self] _ in
            Task { @MainActor in self?.queued -= 1 }
        }
        if !paused && !source.isPlaying { source.play() }
    }

    func setPaused(_ value: Bool) {
        if value { source.pause() }
        else if queued > 0 && engine.isRunning { source.play() }
    }

    func stop() {
        source.stop()
        engine.stop()
    }
}

@MainActor final class ReadAloud: ObservableObject {
    @Published private(set) var selected = ReadingVoice.selected
    let choices = ReadingVoice.installed

    func choose(_ choice: ReadingVoice, text: String, current: @escaping () -> Bool, prepare: @escaping () async -> Void) {
        guard selected != choice else { return }
        guard choice.select() else { stop("Couldn’t select this voice."); return }
        close()
        selected = choice
        preview(text, current: current, prepare: prepare)
    }

    @Published private(set) var status = ""
    @Published private(set) var active = false
    @Published private(set) var paused = false
    @Published private(set) var sectionProgress: String?
    @Published var rate: Float = 1 {
        didSet { output?.rate = rate }
    }
    private weak var host: UIView?
    private var renderer: SpeechRenderer?
    private var output: SpeechOutput?
    private var setup: Task<Void, Never>?
    private var idle: Task<Void, Never>?
    private let idleTimeout: Duration
    private var task: Task<Void, Never>?
    private var previewText: String?
    private var playGate: CheckedContinuation<Void, Never>?
    var previewReady: Bool { playGate != nil }
    private var ownsSession = false
    private var interruption: NSObjectProtocol?
    private var route: NSObjectProtocol?
    private var initialOutputs = Set<String>()

    init(host: UIView, idleTimeout: Duration = .seconds(45)) {
        self.host = host
        self.idleTimeout = idleTimeout
    }

    static let limitMessage = "စာလုံးရေ ၂၀၀၀ သို့မဟုတ် 32 KiB ထက် မကျော်ရပါ။"
    static let preparing = "ခဏစောင့်ပါ..."
    static let reading = "အသံထွက်ဖတ်နေသည်"
    var isPreparing: Bool { active && !paused && status == Self.preparing }
    private static let memoryMessage = "Low keyboard memory. Try again."
    private var available: Int? {
        #if targetEnvironment(simulator)
        return nil
        #else
        return Int(os_proc_available_memory())
        #endif
    }

    // Let scheduled buffers finish under pressure before deciding whether
    // another allocation is safe. Never abandon a partial sentence to play it.
    private func makeRoom(for bytes: Int) async throws -> Bool {
        while true {
            try Task.checkCancellation()
            switch SpeechMemory.decision(available: available, needed: bytes, queued: output?.queued ?? 0) {
            case .proceed: return true
            case .drain: try await Task.sleep(nanoseconds: 50_000_000)
            case .stop:
                malloc_zone_pressure_relief(nil, 0)
                if SpeechMemory.decision(available: available, needed: bytes, queued: 0) == .proceed { return true }
                #if MSPEECH_LITE
                close("Low memory. Try again.")
                #else
                close(Self.memoryMessage)
                #endif
                return false
            }
        }
    }

    private func releaseWhenIdle() {
        idle?.cancel()
        guard !active, renderer != nil else { return }
        idle = Task { [weak self, idleTimeout] in
            try? await Task.sleep(for: idleTimeout)
            guard !Task.isCancelled, let self, !active else { return }
            close(status)
        }
    }

    func prewarm(prepare: @escaping () async -> Void) {
        guard setup == nil else { return }
        setup = Task { [weak self] in
            guard !Task.isCancelled else { return }
            await prepare()
            guard !Task.isCancelled, let self, let host else { return }
            guard (try? await makeRoom(for: SpeechMemory.renderer)) == true else { return }
            renderer = SpeechRenderer(in: host, folder: selected.folder)
            releaseWhenIdle()
        }
    }

    // Keep the same WebKit stream and Int16 reserve through the Play tap.
    // No audio session or player is needed to render the first sentence.
    func preview(_ text: String, current: @escaping () -> Bool, prepare: @escaping () async -> Void) {
        // A memory warning during the draft scan must not immediately trigger
        // another automatic load when the panel appears. Play can still retry.
        guard current(), !active, status.isEmpty else { return }
        if previewText == text { return }
        if previewText != nil { stop() }
        prewarm(prepare: prepare)
        guard text.contains(where: { !$0.isWhitespace }), !TranslationDraft.oversized(text) else { return }
        releaseWhenIdle()
        previewText = text
        render([text], current: current)
    }

    func start(_ text: String, savedNote: Bool = false, current: @escaping () -> Bool, prepare: @escaping () async -> Void) {
        guard current(), !active else { return }
        let choice = ReadingVoice.selected
        // WebKit can be reclaimed while the first sentence is waiting for Play.
        // A partial reserve is only usable with its original live stream.
        if choice != selected || renderer?.failed == true { close(); selected = choice }
        if let previewText, previewText != text { stop() }
        let parts: [String]
        if TranslationDraft.oversized(text) {
            guard savedNote, let sections = try? TranslationDraft.sections(text, limit: 1500),
                  !sections.isEmpty else { status = Self.limitMessage; return }
            parts = sections
        } else { parts = [text] }
        idle?.cancel()
        active = true
        status = Self.preparing
        observeAudioChanges()
        if previewText != nil {
            resumePreview()
            return
        }
        prewarm(prepare: prepare)
        render(parts, current: current)
    }

    private func resumePreview() {
        previewText = nil
        playGate?.resume()
        playGate = nil
    }

    private func render(_ parts: [String], current: @escaping () -> Bool) {
        task = Task { [weak self] in
            await self?.setup?.value
            guard let self, !Task.isCancelled else { return }
            guard current(), let renderer else { close(); return }
            do {
                var index = 0
                var input: String? = parts[0]
                var reserve = SpeechReserve()
                while true {
                    while paused {
                        try await Task.sleep(nanoseconds: 20_000_000)
                    }
                    guard try await makeRoom(for: SpeechMemory.window) else { return }
                    if parts.count > 1 && input != nil {
                        sectionProgress = "\(index + 1) / \(parts.count)"
                    }
                    let window = try await renderer.next(input)
                    try Task.checkCancellation()
                    guard current() else { close(); return }
                    if let window {
                        input = nil
                        reserve.append(window)
                    } else if index + 1 < parts.count {
                        index += 1
                        input = parts[index]
                        continue
                    } else if reserve.isEmpty {
                        if input != nil { stop(active ? "Enter Burmese or English text." : ""); return }
                        break
                    }
                    if !active {
                        // Keep the timeout armed during silent synthesis too.
                        // A stalled WebKit request may never return a sentence.
                        releaseWhenIdle()
                        guard reserve.hasSentence || window == nil else { continue }
                        await withCheckedContinuation { self.playGate = $0 }
                        try Task.checkCancellation()
                        guard active, current() else { close(); return }
                    }
                    if window != nil {
                        let playing = (output?.queued ?? 0) > 0
                        if !playing && !paused { status = Self.preparing }
                        guard reserve.ready(rate: rate, playing: playing) else { continue }
                    }
                    while (output?.queued ?? 0) >= 2 {
                        try await Task.sleep(nanoseconds: 20_000_000)
                    }
                    let conversion = reserve.conversionBytes
                    guard try await makeRoom(for: conversion + (ownsSession ? 0 : SpeechMemory.engine)) else { return }
                    guard current() else { close(); return }
                    if !ownsSession {
                        try await beginSession()
                        try Task.checkCancellation()
                        guard current() else { close(); return }
                        output = try SpeechOutput(rate: rate)
                        guard try await makeRoom(for: conversion) else { return }
                    }
                    try output?.enqueue(reserve.take(finished: window == nil), paused: paused)
                    if !paused { status = Self.reading }
                    if window == nil { break }
                }
                while (output?.queued ?? 0) > 0 {
                    try await Task.sleep(nanoseconds: 20_000_000)
                }
                try Task.checkCancellation()
                stop()
            } catch {
                guard !Task.isCancelled else { return }
                close(active ? "Couldn’t play speech. Try again." : "")
            }
        }
    }

    private func beginSession() async throws {
        let session = AVAudioSession.sharedInstance()
        try session.setCategory(.playback, mode: .spokenAudio, options: [.mixWithOthers])
        #if compiler(>=6.4)
        if #available(iOS 27, *) {
            // Stop can arrive while activation is in flight. Submit deactivation
            // from Stop in tap order, never from a late activation callback.
            ownsSession = true
            guard try await session.activate(options: []) else { throw SpeechRenderer.Failure.generation }
        } else {
            try session.setActive(true)
            ownsSession = true
        }
        #else
        try session.setActive(true)
        ownsSession = true
        #endif
        // An inactive session may have missed the route change notification.
        let outputs = Set(session.currentRoute.outputs.map(\.uid))
        guard initialOutputs.isEmpty || initialOutputs.isSubset(of: outputs) else {
            throw SpeechRenderer.Failure.generation
        }
    }

    // The user can disconnect headphones during the initial render, before
    // we activate the playback session. Never let that read start on speaker.
    private func observeAudioChanges() {
        let session = AVAudioSession.sharedInstance()
        initialOutputs = Set(session.currentRoute.outputs.map(\.uid))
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

    func togglePause() {
        guard active else { return }
        paused.toggle()
        output?.setPaused(paused)
        status = paused ? "Paused" : ((output?.queued ?? 0) == 0 ? Self.preparing : Self.reading)
    }

    func close(_ message: String = "") {
        idle?.cancel()
        idle = nil
        setup?.cancel()
        setup = nil
        renderer?.close()
        renderer = nil
        stop(message)
    }

    func stop(_ message: String = "") {
        sectionProgress = nil
        task?.cancel()
        task = nil
        resumePreview()
        renderer?.discardText()
        output?.stop()
        output = nil
        if let interruption { NotificationCenter.default.removeObserver(interruption) }
        if let route { NotificationCenter.default.removeObserver(route) }
        interruption = nil
        route = nil
        initialOutputs.removeAll()
        if ownsSession { endSession() }
        active = false
        paused = false
        status = message
        releaseWhenIdle()
    }

    private func endSession() {
        ownsSession = false
        let session = AVAudioSession.sharedInstance()
        #if compiler(>=6.4)
        if #available(iOS 27, *) {
            session.deactivate(options: [.notifyOthersOnDeactivation]) { _, _ in }
            return
        }
        #endif
        try? session.setActive(false, options: .notifyOthersOnDeactivation)
    }
}

/// Keep progress separate from the text so VoiceOver reads the message once.
struct SpeechPreparationLabel: View {
    var color: Color = .accentColor

    var body: some View {
        HStack(spacing: 8) {
            ProgressView().controlSize(.small).tint(color).accessibilityHidden(true)
            Text(ReadAloud.preparing).fontWeight(.semibold)
        }
        .foregroundStyle(color)
        .padding(.vertical, 6)
    }
}

struct SpeechIconStyle: ButtonStyle {
    static let diameter: CGFloat = 44
    var primary = false
    @Environment(\.isEnabled) private var enabled

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .labelStyle(.iconOnly)
            .font(.system(size: 18, weight: .semibold))
            .foregroundStyle(primary ? .white : Color.accentColor)
            .frame(width: Self.diameter, height: Self.diameter)
            .background(primary ? Color.accentColor : Color(uiColor: .tertiarySystemFill), in: Circle())
            .contentShape(Rectangle())
            .opacity(enabled ? (configuration.isPressed ? 0.6 : 1) : 0.4)
    }
}

struct SaveAudioButton: View {
    let text: String
    let voice: ReadingVoice
    let speed: Float
    var writable = true
    var current: () -> Bool = { true }
    @Binding var error: String?
    @State private var saved: SavedAudio?

    var body: some View {
        let done = saved?.voice == voice && saved?.speed == speed && saved?.text.utf8.elementsEqual(text.utf8) == true
        Button {
            guard current(), !done else { return }
            guard writable else {
                error = "Save Audio requires Allow Full Access."
                return
            }
            let item = SavedAudio(text: text, voice: voice, speed: speed)
            do {
                try SavedAudioStore().save(item)
                saved = item
                error = nil
                UIAccessibility.post(notification: .announcement, argument: "Saved to Saved Audio")
                #if MSPEECH_LITE
                SavedAudioLibrary.shared.refresh()
                #else
                notify_post(SavedAudioStore.changes)
                #endif
            } catch {
                self.error = "Couldn’t save audio. Try again."
            }
        } label: {
            Label(done ? "Saved" : "Save Audio", systemImage: done ? "checkmark" : "arrow.down.to.line")
                .font(.system(size: 20, weight: .semibold))
        }
        .buttonStyle(SpeechIconStyle())
        .accessibilityIdentifier("saveAudio")
        .accessibilityHint(done ? "" : "Save the text, voice and speed. MBoard prepares the audio later.")
        .disabled(text.allSatisfy(\.isWhitespace) || text.utf8.contains(0) || TranslationDraft.oversized(text))
        #if MSPEECH_LITE
        .onReceive(NotificationCenter.default.publisher(for: SavedAudioLibrary.deleted)) { event in
            if let saved, let removed = event.object as? Set<UUID>, removed.contains(saved.id) { self.saved = nil }
        }
        #endif
        .onChange(of: text) { _ in saved = nil; error = nil }
        .onChange(of: voice) { _ in saved = nil; error = nil }
        .onChange(of: speed) { _ in saved = nil; error = nil }
    }
}

#if !MSPEECH_LITE
struct SpeechPanel: View {
    @ScaledMetric(relativeTo: .subheadline) private var compactSize: CGFloat = 14
    @State private var pasteRequest = PreviewPaste()
    @State var text: String
    @ObservedObject var voice: ReadAloud
    let fullAccess: Bool
    let current: () -> Bool
    let prepare: () async -> Void

    @ViewBuilder private func heading(_ idle: String) -> some View {
        if voice.isPreparing {
            SpeechPreparationLabel()
        } else {
            Text(voice.active ? voice.status : idle)
                .padding(.vertical, voice.active ? 6 : 0)
        }
    }

    var body: some View {
        let count = TranslationDraft.writtenCount(text) ?? 0
        let compact = count > 48 || text.split(whereSeparator: \.isNewline).count >= 3
        VStack(spacing: 0) {
            VStack(spacing: 1) {
                if voice.choices.count > 1 {
                    Menu {
                        ForEach(voice.choices) { choice in
                            Button {
                                if current() { voice.choose(choice, text: text, current: current, prepare: prepare) }
                            } label: {
                                if choice == voice.selected { Label(choice.name, systemImage: "checkmark") }
                                else { Text(choice.name) }
                            }
                        }
                    } label: {
                        HStack(spacing: 4) {
                            heading(voice.selected.name)
                            Image(systemName: "chevron.down").font(.caption)
                        }.font(.headline).lineLimit(1).minimumScaleFactor(0.7)
                    }.accessibilityLabel("Voice, " + voice.selected.name)
                        .accessibilityValue(voice.status)
                        .accessibilityIdentifier("speechVoice")
                } else {
                    heading("Read Aloud")
                        .font(.headline).lineLimit(1).minimumScaleFactor(0.75)
                }
                Text(verbatim: String(count.formatted()) + " / 2,000")
                    .font(.caption.monospacedDigit()).foregroundStyle(.secondary)
                    .accessibilityIdentifier("speechCount")
            }
            .padding(.horizontal, 80)
            .frame(maxWidth: .infinity, minHeight: TranslationButton.headerButtonSize)
            .overlay(alignment: .trailing) {
                paste.padding(.trailing, TranslationButton.headerSideInset)
            }
            ScrollView {
                VStack(alignment: .leading, spacing: 8) {
                    if !voice.active && !voice.status.isEmpty {
                        Text(voice.status).font(.subheadline).foregroundStyle(.secondary)
                            .accessibilityIdentifier("speechNotice")
                    }
                    if !text.isEmpty {
                        Text(verbatim: text)
                            .font(compact ? .system(size: compactSize) : .body)
                            .lineSpacing(compact ? 3 : 5)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.top, 6).padding(.bottom, 18)
            }
            .id(!voice.active && !voice.status.isEmpty ? voice.status : text)
            .mask(LinearGradient(stops: [.init(color: .black, location: 0.91),
                                         .init(color: .clear, location: 1)], startPoint: .top, endPoint: .bottom))
            .overlay {
                if text.isEmpty && voice.status.isEmpty {
                    Text("အသံထွက်ဖတ်ရန် စာကူးထည့်ပါ။")
                        .font(.subheadline).foregroundStyle(.secondary)
                        .multilineTextAlignment(.center).lineSpacing(6).padding(.vertical, 6)
                }
            }
            .padding(.horizontal, 20).padding(.vertical, 10)
            SpeechControls(text: text, voice: voice, current: current, prepare: prepare, writable: fullAccess)
        }
        .onAppear { voice.preview(text, current: current, prepare: prepare) }
        .padding(.top, TranslationButton.headerTopInset).padding(.bottom, 10)
    }

    private var paste: some View {
        Group {
            if fullAccess {
                PasteButton(supportedContentTypes: [.plainText]) { providers in
                    guard current() else { return }
                    pasteRequest.load(providers) { value in
                        guard current() else { return }
                        guard let value, !value.utf8.contains(0), value.contains(where: { !$0.isWhitespace }) else {
                            voice.stop("No readable text to paste")
                            return
                        }
                        guard !TranslationDraft.oversized(value) else {
                            voice.stop(ReadAloud.limitMessage)
                            return
                        }
                        voice.stop()
                        text = value
                        voice.preview(value, current: current, prepare: prepare)
                    }
                }
                .onDisappear { pasteRequest.cancel() }
            } else {
                Button { voice.stop("Paste requires Allow Full Access.") } label: {
                    Label("Paste", systemImage: "doc.on.clipboard")
                }.buttonStyle(.bordered)
            }
        }
        .buttonBorderShape(.capsule).labelStyle(.iconOnly).controlSize(.large)
        .accessibilityLabel("Paste").accessibilityIdentifier("speechPaste")
    }
}

struct SpeechControls: View {
    let text: String
    var playTitle = "Read Aloud"
    @ObservedObject var voice: ReadAloud
    let current: () -> Bool
    let prepare: () async -> Void

    var writable = true
    @State private var saveError: String?

    var body: some View {
        if let saveError {
            Text(saveError).font(.footnote).foregroundStyle(.secondary).accessibilityIdentifier("saveAudioError")
                .task {
                    try? await Task.sleep(for: .seconds(4))
                    if !Task.isCancelled { self.saveError = nil }
                }
        }
        GeometryReader { area in
            let row = Metrics(width: area.size.width)
            HStack(spacing: row.gap) {
                Picker("Playback speed", selection: $voice.rate) {
                    ForEach([Float(0.8), 1, 1.2], id: \.self) { speed in
                        Text(String(format: "%g×", speed)).tag(speed)
                    }
                }
                .pickerStyle(.segmented)
                .controlSize(row.speedWidth < 165 ? .regular : .large)
                .frame(width: row.speedWidth)
                .accessibilityIdentifier("speechSpeed")
                Spacer(minLength: 0)
                if voice.active {
                    Button { voice.togglePause() } label: {
                        Label(voice.paused ? "Resume" : "Pause", systemImage: voice.paused ? "play.fill" : "pause.fill")
                    }.buttonStyle(SpeechIconStyle(primary: true)).accessibilityIdentifier("speechPause")
                    Button { voice.stop() } label: {
                        Label("Stop", systemImage: "stop.fill")
                    }.buttonStyle(SpeechIconStyle()).accessibilityIdentifier("speechStop")
                } else {
                    Button { voice.start(text, current: current, prepare: prepare) } label: {
                        Label(playTitle, systemImage: "play.fill")
                    }.buttonStyle(SpeechIconStyle(primary: true)).accessibilityIdentifier("speechPlay")
                        .disabled(text.allSatisfy(\.isWhitespace))
                }
                SaveAudioButton(text: text, voice: voice.selected, speed: voice.rate, writable: writable,
                                current: current, error: $saveError)
            }
            .padding(.horizontal, row.inset)
            .frame(maxHeight: .infinity)
        }
        .frame(maxWidth: UIDevice.current.userInterfaceIdiom == .pad ? 512 : .infinity)
        .frame(height: 48)
        .onDisappear { voice.close() }
    }

    // Reserve Stop's space even before Play so speed and Save stay put.
    struct Metrics {
        let gap, inset, speedWidth: CGFloat

        init(width: CGFloat) {
            gap = min(12, max(4, ((width - 280) / 8).rounded(.down)))
            inset = max(8, gap)
            speedWidth = min(178, max(0, width - 2 * inset - 4 * gap - 3 * SpeechIconStyle.diameter))
        }
    }
}
#endif
