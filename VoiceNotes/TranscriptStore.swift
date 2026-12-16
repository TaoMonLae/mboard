import Foundation

// Retain previously saved versions and the user's choice when editing older history.
struct SpeechModel: Codable, Hashable {
    let repositoryID: String
    static let raj = Self(repositoryID: "aungzaythant/Raj-0.6B")
    var name: String {
        repositoryID == "YeeNyunn/nara-sar" ? "Nara SAR" : String(repositoryID.split(separator: "/").last ?? "")
    }
}

struct ModelTranscript: Codable, Equatable {
    let model: SpeechModel
    let text: String
}

struct SavedTranscript: Identifiable, Codable, Equatable {
    let id: UUID
    let created: Date
    var text: String
    var alternatives: [ModelTranscript] = []
    var selectedModel: SpeechModel?
    var translations: [String: String] = [:]
    var duration: TimeInterval?
    var continuous = false
    var recording: OriginalRecording?
    var isLongNote: Bool { continuous || (duration ?? 0) > 20 }

    static func elapsed(_ duration: TimeInterval) -> String {
        guard duration >= 0, duration < Double(Int.max) else { return "–" }
        let seconds = Int(duration)
        if seconds >= 3600 { return String(format: "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60) }
        return String(format: "%02d:%02d", seconds / 60, seconds % 60)
    }

    var displayedText: String { selectedAlternative?.text ?? text }
    func containsVersion(_ source: String) -> Bool {
        text.utf8.elementsEqual(source.utf8) || alternatives.contains { $0.text.utf8.elementsEqual(source.utf8) }
    }

    var selectedAlternative: ModelTranscript? {
        alternatives.first { $0.model == selectedModel }
    }
}

// Older builds stored an optional alternate. Keep the text the user selected when
// decoding those entries. The optional Raj text belongs to the same phrase.
extension SavedTranscript {
    private enum LegacyKeys: String, CodingKey { case mixedText, usesEnglishMix, refinedText, refinedModel }

    init(from decoder: Decoder) throws {
        let fields = try decoder.container(keyedBy: CodingKeys.self)
        let legacy = try decoder.container(keyedBy: LegacyKeys.self)
        let original = try fields.decode(String.self, forKey: .text)
        let selected = try legacy.decodeIfPresent(Bool.self, forKey: .usesEnglishMix) == true
        let alternate = selected ? try legacy.decodeIfPresent(String.self, forKey: .mixedText) : nil
        var alternatives = try fields.decodeIfPresent([ModelTranscript].self, forKey: .alternatives) ?? []
        if alternatives.isEmpty, let text = try legacy.decodeIfPresent(String.self, forKey: .refinedText) {
            let model = try legacy.decodeIfPresent(SpeechModel.self, forKey: .refinedModel) ?? .raj
            alternatives = [ModelTranscript(model: model, text: text)]
        }
        // Before selections were saved, opening history displayed the newest alternative.
        let selection = fields.contains(.selectedModel)
            ? try fields.decodeIfPresent(SpeechModel.self, forKey: .selectedModel)
            : alternatives.last?.model
        self.init(id: try fields.decode(UUID.self, forKey: .id),
                  created: try fields.decode(Date.self, forKey: .created),
                  text: alternate ?? original, alternatives: alternatives, selectedModel: selection,
                  translations: try fields.decodeIfPresent([String: String].self, forKey: .translations) ?? [:],
                  duration: try fields.decodeIfPresent(Double.self, forKey: .duration),
                  continuous: try fields.decodeIfPresent(Bool.self, forKey: .continuous) ?? false,
                  // A malformed attachment must not block the whole history. In particular,
                  // never turn an unreadable expiration date into unlimited retention.
                  recording: try? fields.decodeIfPresent(OriginalRecording.self, forKey: .recording))
    }

    private enum CodingKeys: String, CodingKey { case id, created, text, alternatives, selectedModel, translations, duration, continuous, recording }
    func encode(to encoder: Encoder) throws {
        var fields = encoder.container(keyedBy: CodingKeys.self)
        try fields.encode(id, forKey: .id)
        try fields.encode(created, forKey: .created)
        try fields.encode(text, forKey: .text)
        try fields.encodeIfPresent(duration, forKey: .duration)
        try fields.encodeIfPresent(recording, forKey: .recording)
        if continuous { try fields.encode(true, forKey: .continuous) }
        if !translations.isEmpty { try fields.encode(translations, forKey: .translations) }
        if !alternatives.isEmpty {
            try fields.encode(alternatives, forKey: .alternatives)
            // An explicit null records the choice of the original Freococo transcript.
            try fields.encode(selectedModel, forKey: .selectedModel)
        }
    }
}

struct TranscriptDay: Identifiable {
    let date: Date
    let entries: [SavedTranscript]
    var id: Date { date }

    static func grouped(_ entries: some Sequence<SavedTranscript>, calendar: Calendar) -> [TranscriptDay] {
        let days = Dictionary(grouping: entries) { calendar.startOfDay(for: $0.created) }
        return days.keys.sorted(by: >).map { date in
            TranscriptDay(date: date, entries: days[date, default: []].sorted { $0.created > $1.created })
        }
    }
}

struct TranscriptStore {
    let file: URL

    init(directory: URL = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]) {
        file = directory.appendingPathComponent("transcripts.json")
    }

    func load() throws -> [SavedTranscript] {
        do { return try JSONDecoder().decode([SavedTranscript].self, from: Data(contentsOf: file)) }
        catch let error as CocoaError where error.code == .fileReadNoSuchFile { return [] }
    }

    func save(_ entries: [SavedTranscript]) throws {
        try FileManager.default.createDirectory(at: file.deletingLastPathComponent(), withIntermediateDirectories: true)
        try JSONEncoder().encode(entries).write(to: file, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])
    }
}
