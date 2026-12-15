import SwiftUI
import AppKit

@main struct TestLab {
    @MainActor static func main() async throws {
        let app = NSApplication.shared
        app.setActivationPolicy(.accessory)
        let studio = Studio(root: URL(fileURLWithPath: FileManager.default.currentDirectoryPath))
        defer { studio.cleanup() }
        let expected = Set(CommandLine.arguments.dropFirst())
        precondition(!studio.sample.isEmpty && !studio.busy && studio.valid)
        precondition(expected.isSubset(of: Set(studio.clips.keys)))
        let view = NSHostingView(rootView: Workspace(studio: studio))
        let frame = NSRect(x: 0, y: 0, width: 1130, height: 780)
        let window = NSWindow(contentRect: frame, styleMask: [.borderless], backing: .buffered, defer: false)
        window.contentView = view
        window.setContentSize(frame.size)
        window.display()
        try await Task.sleep(for: .milliseconds(300))
        view.layoutSubtreeIfNeeded()
        if let image = view.bitmapImageRepForCachingDisplay(in: view.bounds) {
            view.cacheDisplay(in: view.bounds, to: image)
            try image.representation(using: .png, properties: [:])?.write(to: studio.root.appendingPathComponent(".build/preview.png"))
        }
        for voice in studio.ready {
            studio.play(voice)
            try await Task.sleep(for: .milliseconds(200))
            studio.tick()
            precondition(studio.position > 0 && studio.bars.count == 180 && studio.isPlaying, voice.id)
            studio.seek(0.5)
            studio.play(voice)
            precondition(!studio.isPlaying && studio.position > 0)
        }
        studio.step(1)
        precondition(studio.current?.id == "normal")
        studio.selected = ["normal", "brisk"]
        studio.compare()
        for key in ["normal", "brisk"] {
            precondition(studio.current?.id == key && studio.sequencing)
            studio.seek(0.999)
            try await Task.sleep(for: .milliseconds(350))
            studio.tick()
        }
        precondition(!studio.sequencing && !studio.isPlaying)
        studio.switchView(lab: true)
        try await Task.sleep(for: .milliseconds(250))
        view.layoutSubtreeIfNeeded()
        if let image = view.bitmapImageRepForCachingDisplay(in: view.bounds) {
            view.cacheDisplay(in: view.bounds, to: image)
            try image.representation(using: .png, properties: [:])?.write(to: studio.root.appendingPathComponent(".build/nara.png"))
        }
        for voice in Voice.speakers {
            studio.switchView(lab: true, voice: voice.id)
            precondition(studio.ready.count == 8, voice.id)
            precondition(studio.checked.map(\.id) == ["-int4", "-window", "-window4"].map { voice.id + $0 })
            let sizes = studio.voices.compactMap { studio.packBytes[$0.id] }
            precondition(sizes.count == 8 && sizes[2] < sizes[0] / 2 && sizes[4] < sizes[3])
            precondition(sizes[5] == sizes[3] && sizes[6] == sizes[3] && sizes[7] == sizes[4])
            precondition(studio.clips[voice.id + "-mixed"]!.duration == studio.clips[voice.id + "-window"]!.duration)
            precondition(studio.clips[voice.id + "-int4"]!.duration == studio.clips[voice.id + "-window4"]!.duration)
            for item in studio.ready {
                studio.play(item)
                try await Task.sleep(for: .milliseconds(175))
                studio.tick()
                precondition(studio.isPlaying && studio.position > 0 && studio.bars.count == 180, item.id)
            }
        }
        studio.switchView(lab: false)
        precondition(studio.checked.map(\.id) == ["normal", "brisk"] && !studio.isPlaying)
        studio.reduction = 25
        precondition(studio.clips["brisk"] == nil && studio.clips["normal"] != nil)
        studio.text = "123"
        precondition(!studio.valid && studio.clips.isEmpty && !studio.isPlaying)
        studio.text = String(repeating: "က", count: 601)
        precondition(!studio.valid)
        studio.text = "မင်္ဂလာပါ။ နေကောင်းလား။"
        let subset = Array(Voice.all.prefix(3))
        studio.generate(subset)
        precondition(studio.active == "normal" && studio.queue.count == 2)
        while studio.busy { try await Task.sleep(for: .milliseconds(100)) }
        precondition(studio.clips.count == 3 && studio.failures.isEmpty, "\(studio.failures)")
        precondition(studio.clips["brisk"]!.duration < studio.clips["normal"]!.duration)
        studio.generate(subset)
        studio.cancel()
        while studio.busy { try await Task.sleep(for: .milliseconds(100)) }
        precondition(studio.queue.isEmpty && studio.failures.isEmpty)
        studio.switchView(lab: true, voice: "thazin")
        precondition(studio.ready.isEmpty)
        studio.generate(studio.checked)
        while studio.busy { try await Task.sleep(for: .milliseconds(100)) }
        precondition(studio.ready.count == 3 && studio.failures.isEmpty)
        precondition(studio.clips["thazin-int4"]!.duration == studio.clips["thazin-window4"]!.duration)
        studio.switchView(lab: true, voice: "shoon")
        precondition(studio.ready.count == 1 && studio.ready[0].id == "shoon")
        studio.switchView(lab: false)
        studio.reduction = 20
        studio.text = studio.sample
        precondition(expected.isSubset(of: Set(studio.clips.keys)))
        studio.cleanup()
        precondition(!FileManager.default.fileExists(atPath: studio.temp.path))
        print("Passed playback, seek, input validation, duration, generation, cancellation and cleanup")
    }
}
