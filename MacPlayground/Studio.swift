import AppKit
import AVFoundation
import SwiftUI

struct Voice: Identifiable {
    let id: String
    let name: String
    let detail: String
    var native: Bool { id == "normal" || id == "brisk" }
    var heavy: Bool { id == "f5" || id == "vox" }
    static let all = [
        Voice(id: "normal", name: "Freococo", detail: "MBoard · Original"),
        Voice(id: "brisk", name: "Freococo", detail: "MBoard · Brisk"),
        Voice(id: "shoon", name: "Shoon", detail: "Nara Mini · Female"),
        Voice(id: "thazin", name: "Thazin", detail: "Nara Mini · Female"),
        Voice(id: "ko-banyar", name: "Ko Banyar", detail: "Nara Mini · Male"),
        Voice(id: "htet-myat", name: "Htet Myat", detail: "Nara Mini · Male"),
        Voice(id: "mms", name: "MMS", detail: "Meta · Burmese"),
        Voice(id: "f5", name: "F5 Myanmar", detail: "Freococo · v2"),
        Voice(id: "vox", name: "VoxCPM2", detail: "MLX · 4-bit")
    ]

    static let speakers = all.filter { $0.detail.hasPrefix("Nara Mini") }

    static func profiles(_ id: String) -> [Voice] {
        [
            Voice(id: id, name: "Original", detail: "Publisher export"),
            Voice(id: id + "-mapped", name: "External", detail: "Same weights"),
            Voice(id: id + "-int8", name: "8-bit", detail: "Large weights"),
            Voice(id: id + "-mixed", name: "Mixed 4/8", detail: "4-bit + 8-bit"),
            Voice(id: id + "-int4", name: "4-bit", detail: "Large weights"),
            Voice(id: id + "-short", name: "Short phrases", detail: "Mixed · Text split"),
            Voice(id: id + "-window", name: "Windowed", detail: "Mixed · Audio split"),
            Voice(id: id + "-window4", name: "INT4 Windowed", detail: "4-bit · Audio split")
        ]
    }
}

struct Stats: Decodable {
    let synthesis: Double
    let peak: Int
    var elapsed: Double?
    let text: String?
    let scale: Double?
}

struct Clip {
    let url: URL
    let stats: Stats
    let duration: Double
    init(url: URL, stats: Stats) throws {
        self.url = url
        self.stats = stats
        duration = try AVAudioPlayer(contentsOf: url).duration
    }

    func waveform() -> [CGFloat] {
        guard let file = try? AVAudioFile(forReading: url),
              let buffer = AVAudioPCMBuffer(pcmFormat: file.processingFormat, frameCapacity: 4096) else { return [] }
        var bars = Array(repeating: CGFloat.zero, count: 180)
        while file.framePosition < file.length {
            let start = Int(file.framePosition)
            guard (try? file.read(into: buffer)) != nil, buffer.frameLength > 0,
                  let data = buffer.floatChannelData?[0] else { break }
            for i in 0..<Int(buffer.frameLength) {
                let j = (start + i) * bars.count / Int(file.length)
                bars[j] = max(bars[j], CGFloat(abs(data[i])))
            }
        }
        return bars.map { sqrt($0) }
    }
}

@MainActor final class Studio: ObservableObject {
    let root: URL
    let temp = FileManager.default.temporaryDirectory.appendingPathComponent("VoiceLab-" + UUID().uuidString)
    let sample: String
    @Published var text: String { didSet { if oldValue != text { reset() } } }
    @Published var reduction = 20 {
        didSet {
            if oldValue != reduction {
                discard("brisk")
                restoreSample(Voice.all[1])
            }
        }
    }
    @Published var selected = Set(Voice.all.filter { !$0.heavy }.map(\.id))
    @Published private(set) var naraMode = false
    @Published private(set) var speaker = "thazin"
    private var standardSelection = Set<String>()
    private var labSelection = Set([4, 6, 7])
    private(set) var packBytes: [String: Int] = [:]
    var voices: [Voice] { naraMode ? Voice.profiles(speaker) : Voice.all }
    @Published var clips: [String: Clip] = [:]
    @Published var failures: [String: String] = [:]
    @Published var active: String?
    @Published var queue: [Voice] = []
    @Published var cancelling = false
    @Published var current: Voice?
    @Published var position: Double = 0
    @Published var isPlaying = false
    @Published private(set) var sequencing = false
    private var upcoming: [Voice] = []
    @Published var bars: [CGFloat] = []
    @Published var message: String?
    private var process: Process?
    private var player: AVAudioPlayer?
    private var autoplay = false

    init(root: URL = Bundle.main.bundleURL.deletingLastPathComponent()) {
        self.root = root
        sample = ((try? String(contentsOf: root.appendingPathComponent("Sample.txt"), encoding: .utf8)) ?? "")
            .trimmingCharacters(in: .whitespacesAndNewlines)
        text = sample
        for voice in Voice.speakers {
            for row in Voice.profiles(voice.id) {
                let pack: String
                switch row.id {
                case voice.id: pack = "models/nara/onnx/" + voice.id
                case voice.id + "-short", voice.id + "-window": pack = "packs/" + voice.id + "-mixed"
                case voice.id + "-window4": pack = "packs/" + voice.id + "-int4"
                default: pack = "packs/" + row.id
                }
                let folder = root.appendingPathComponent(".build/" + pack)
                let files = try? FileManager.default.contentsOfDirectory(at: folder, includingPropertiesForKeys: [.fileSizeKey])
                packBytes[row.id] = files?.filter { ["onnx", "json", "bin"].contains($0.pathExtension) }
                    .compactMap { try? $0.resourceValues(forKeys: [.fileSizeKey]).fileSize }.reduce(0, +)
            }
        }
        if CommandLine.arguments.contains("--nara") {
            switchView(lab: true)
            return
        }
        voices.forEach(restoreSample)
        if let voice = ready.first { cue(voice) }
    }

    func switchView(lab: Bool, voice: String? = nil) {
        guard !busy else { return }
        stop()
        if naraMode { labSelection = Set(voices.indices.filter { selected.contains(voices[$0].id) }) }
        else { standardSelection = selected }
        naraMode = lab
        if let voice { speaker = voice }
        selected = lab ? Set(voices.indices.filter(labSelection.contains).map { voices[$0].id }) : standardSelection
        for item in voices where clips[item.id] == nil { restoreSample(item) }
        if let item = ready.first { cue(item) }
    }

    var passage: String { text.trimmingCharacters(in: .whitespacesAndNewlines) }
    var count: Int { passage.unicodeScalars.count }
    var valid: Bool {
        count <= 600 && passage.unicodeScalars.contains { (0x1000...0x102a).contains($0.value) || $0.value == 0x103f }
    }
    var busy: Bool { active != nil }
    var ready: [Voice] { voices.filter { clips[$0.id] != nil } }
    var checked: [Voice] { voices.filter { selected.contains($0.id) } }
    var duration: Double { player?.duration ?? 0 }
    private func scale(_ id: String) -> Double { id == "brisk" ? Double(100 - reduction) / 100 : 1 }

    private func restoreSample(_ voice: Voice) {
        let base = root.appendingPathComponent(".build/samples/" + voice.id)
        guard passage == sample, let data = try? Data(contentsOf: base.appendingPathExtension("json")),
              let stats = try? JSONDecoder().decode(Stats.self, from: data),
              stats.text == passage, stats.scale == scale(voice.id) else { return }
        clips[voice.id] = try? Clip(url: base.appendingPathExtension("wav"), stats: stats)
    }

    private func discard(_ id: String) {
        if current?.id == id { stop() }
        if let clip = clips.removeValue(forKey: id), clip.url.deletingLastPathComponent().path == temp.path {
            try? FileManager.default.removeItem(at: clip.url)
        }
        failures[id] = nil
    }

    private func reset() {
        if busy { cancel() }
        for id in Array(clips.keys) { discard(id) }
        failures.removeAll()
        voices.forEach(restoreSample)
        if let voice = ready.first { cue(voice) }
    }

    func generate(_ voices: [Voice], playWhenReady: Bool = false) {
        guard !busy && valid && !voices.isEmpty else { return }
        if sequencing { stop() }
        autoplay = playWhenReady
        queue = voices
        advance()
    }

    private func advance() {
        guard !queue.isEmpty else { return }
        let voice = queue.removeFirst()
        let key = voice.id
        active = key
        failures[key] = nil
        let url = temp.appendingPathComponent(UUID().uuidString + ".wav")
        let task = Process()
        task.currentDirectoryURL = root
        if voice.native {
            let pack = root.deletingLastPathComponent().appendingPathComponent("android/app/src/main/assets/speech/Burmese.mbt")
            task.executableURL = root.appendingPathComponent(".build/voice")
            task.arguments = [pack.path, url.path, String(scale(key))]
        } else {
            task.executableURL = root.appendingPathComponent(key == "vox" ? ".build/mlx/bin/python" : ".build/py/bin/python")
            task.arguments = ["-I", "worker.py", key, url.path]
        }
        let input = Pipe(), output = Pipe()
        task.standardInput = input
        task.standardOutput = output
        task.standardError = FileHandle.nullDevice
        let start = ProcessInfo.processInfo.systemUptime
        task.terminationHandler = { [weak self] task in
            let data = output.fileHandleForReading.readDataToEndOfFile()
            DispatchQueue.main.async {
                guard let self, self.process === task else { return }
                defer {
                    self.process = nil
                    self.active = nil
                    self.cancelling = false
                    self.advance()
                }
                if !self.cancelling && task.terminationStatus == 0,
                   var stats = try? JSONDecoder().decode(Stats.self, from: data) {
                    stats.elapsed = ProcessInfo.processInfo.systemUptime - start
                    if let clip = try? Clip(url: url, stats: stats), clip.duration > 0 {
                        self.discard(key)
                        self.clips[key] = clip
                        if self.autoplay { self.play(voice) }
                        else if self.current == nil { self.cue(voice) }
                        return
                    }
                }
                try? FileManager.default.removeItem(at: url)
                if !self.cancelling {
                    self.failures[key] = "Generation failed. Try a shorter passage or check the model with samples.py."
                }
            }
        }
        do {
            try FileManager.default.createDirectory(at: temp, withIntermediateDirectories: true, attributes: [.posixPermissions: 0o700])
            // The maximum UTF-8 passage fits in a pipe even before the worker starts.
            try input.fileHandleForWriting.write(contentsOf: Data(passage.utf8))
            try input.fileHandleForWriting.close()
            process = task
            try task.run()
        } catch {
            failures[key] = error.localizedDescription
            process = nil
            active = nil
            advance()
        }
    }

    func cancel() {
        queue = []
        if let process, process.isRunning {
            cancelling = true
            process.terminate()
        } else if active != nil { cancelling = true }
    }

    func stop() {
        sequencing = false
        upcoming.removeAll()
        player?.stop()
        player = nil
        current = nil
        position = 0
        isPlaying = false
        bars = []
    }

    func play(_ voice: Voice) {
        if current?.id != voice.id {
            stop()
            cue(voice)
        }
        guard let player else { return }
        if player.isPlaying { player.pause() }
        else if !player.play() {
            stop()
            message = "Check your audio output and try again."
            return
        }
        isPlaying = player.isPlaying
    }

    func compare() {
        stop()
        upcoming = checked.filter { clips[$0.id] != nil }
        playNext()
    }

    private func playNext() {
        sequencing = !upcoming.isEmpty
        guard sequencing else { return }
        let voice = upcoming.removeFirst()
        cue(voice)
        if current?.id == voice.id { play(voice) }
        else { stop() }
    }

    private func cue(_ voice: Voice) {
        guard let clip = clips[voice.id] else { return }
        do {
            let audio = try AVAudioPlayer(contentsOf: clip.url)
            #if VOICE_LAB_TEST
            audio.volume = 0
            #endif
            player = audio
            current = voice
            position = 0
            isPlaying = false
            bars = clip.waveform()
        } catch { message = error.localizedDescription }
    }

    func tick() {
        guard isPlaying, let player else { return }
        isPlaying = player.isPlaying
        if !isPlaying {
            player.currentTime = 0
            position = 0
            if sequencing { playNext() }
        } else { position = player.currentTime }
    }

    func step(_ offset: Int) {
        let voices = ready
        guard !voices.isEmpty else { return }
        let index = voices.firstIndex { $0.id == current?.id } ?? -offset
        let target = voices[(index + offset + voices.count) % voices.count]
        stop()
        play(target)
    }

    func seek(_ fraction: CGFloat) {
        position = min(0.999, max(0, fraction)) * duration
        player?.currentTime = position
    }

    func export(_ voice: Voice) {
        guard let clip = clips[voice.id] else { return }
        let panel = NSSavePanel()
        panel.allowedContentTypes = [.wav]
        panel.nameFieldStringValue = "MBoard-\(voice.id).wav"
        guard panel.runModal() == .OK, let dest = panel.url else { return }
        do { try Data(contentsOf: clip.url).write(to: dest, options: .atomic) }
        catch { message = error.localizedDescription }
    }

    func cleanup() {
        cancel()
        process = nil
        stop()
        try? FileManager.default.removeItem(at: temp)
    }
}
