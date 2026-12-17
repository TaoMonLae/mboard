import Foundation

/// Immutable input to the app's renderer. The keyboard never has to wait for synthesis.
struct SavedAudio: Codable, Identifiable, Equatable {
    let id: UUID
    let created: Date
    let text: String
    let voice: ReadingVoice
    let speed: Float

    init(text: String, voice: ReadingVoice, speed: Float) {
        id = UUID()
        created = Date()
        self.text = text
        self.voice = voice
        self.speed = speed
    }

    var valid: Bool {
        [Float(0.8), 1, 1.2].contains(speed) && !TranslationDraft.oversized(text)
            && !text.utf8.contains(0) && !text.allSatisfy(\.isWhitespace)
    }
}

/// Each save has its own folder. Atomic publication avoids a cross-process
/// read/modify/write of the library and keeps keyboard work independent of its size.
struct SavedAudioStore {
    static let changes = "com.eimg.mboard.savedAudio.v1"
    static let audioName = "Reading.m4a"
    enum Failure: Error { case unavailable, invalid }
    var root = KeyboardPreferences.sharedContainer?.appendingPathComponent("SavedAudio", isDirectory: true)

    func folder(_ id: UUID) throws -> URL {
        guard let root else { throw Failure.unavailable }
        return root.appendingPathComponent(id.uuidString, isDirectory: true)
    }

    func save(_ item: SavedAudio) throws {
        guard item.valid else { throw Failure.invalid }
        guard var root else { throw Failure.unavailable }
        let manager = FileManager.default
        try manager.createDirectory(at: root, withIntermediateDirectories: true)
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try root.setResourceValues(values)
        let folder = try folder(item.id)
        #if os(iOS)
        try manager.createDirectory(at: folder, withIntermediateDirectories: false,
                                    attributes: [.protectionKey: FileProtectionType.complete])
        #else
        try manager.createDirectory(at: folder, withIntermediateDirectories: false)
        #endif
        do {
            let data = try JSONEncoder().encode(item)
            let file = folder.appendingPathComponent("reading.json")
            #if os(iOS)
            try data.write(to: file, options: [.atomic, .completeFileProtection])
            #else
            try data.write(to: file, options: .atomic)
            #endif
        } catch {
            try? manager.removeItem(at: folder)
            throw error
        }
    }

    func load(reusing previous: [UUID: SavedAudio] = [:]) throws -> [SavedAudio] {
        guard let root else { throw Failure.unavailable }
        let folders: [URL]
        do {
            folders = try FileManager.default.contentsOfDirectory(at: root, includingPropertiesForKeys: nil)
        } catch CocoaError.fileReadNoSuchFile { return [] }
        return try folders.compactMap { folder -> SavedAudio? in
            try Task.checkCancellation()
            guard let id = UUID(uuidString: folder.lastPathComponent),
                  id.uuidString == folder.lastPathComponent else { return nil }
            // Reading requests are immutable. Editing or resaving creates a new ID.
            if let existing = previous[id] { return existing }
            let data: Data
            do { data = try Data(contentsOf: folder.appendingPathComponent("reading.json")) }
            catch CocoaError.fileReadNoSuchFile { return nil } // Still being written or just deleted.
            guard let item = try? JSONDecoder().decode(SavedAudio.self, from: data),
                  item.id == id, item.valid else { return nil }
            return item
        }.sorted {
            if $0.created == $1.created { return $0.id.uuidString < $1.id.uuidString }
            return $0.created > $1.created
        }
    }

    func delete(_ id: UUID) throws {
        try FileManager.default.removeItem(at: folder(id))
    }
}
