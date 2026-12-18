import CryptoKit
import XCTest
@testable import MBoardCore

@available(macOS 12, *)
final class ReadingVoiceTests: XCTestCase {
    func testOnlyVerifiedRangesPublishAndBadDataLeavesInstalledVoiceIntact() throws {
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        try FileManager.default.createDirectory(at: root, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: root) }
        // A raw DEFLATE stream for {} surrounded by bytes the installer must skip.
        let data = Data([0xff, 0xab, 0xae, 0x05, 0, 0xff])
        let archive = root.appendingPathComponent("sample.zip")
        try data.write(to: archive)
        let hash = SHA256.hash(data: data).map { String(format: "%02x", $0) }.joined()
        func pack(_ size: Int) -> VoicePack {
            VoicePack(id: .shoon, bytes: Int64(data.count), sha256: hash,
                      files: [.init(name: "voice.json", offset: 1, compressed: 4, size: size)])
        }
        let valid = pack(2)
        let interrupted = valid.stagingFolder(in: root)
        try FileManager.default.createDirectory(at: interrupted, withIntermediateDirectories: true)
        try data.write(to: interrupted.appendingPathComponent("incomplete.bin"))
        try valid.install(archive: archive, in: root)
        XCTAssertFalse(FileManager.default.fileExists(atPath: interrupted.path))
        XCTAssertEqual(try FileManager.default.contentsOfDirectory(atPath: valid.folder(in: root).path), ["voice.json"])
        try FileManager.default.removeItem(at: valid.folder(in: root))
        XCTAssertThrowsError(try pack(3).install(archive: archive, in: root))
        XCTAssertFalse(valid.ready(in: root))
        try valid.install(archive: archive, in: root)
        XCTAssertTrue(valid.ready(in: root))
        try Data(repeating: 0, count: data.count).write(to: archive)
        XCTAssertThrowsError(try valid.install(archive: archive, in: root))
        XCTAssertEqual(try Data(contentsOf: valid.folder(in: root).appendingPathComponent("voice.json")), Data("{}".utf8))
    }

    func testMigratesOnlyCompletePacksAndPreservesBusyStaging() throws {
        let fm = FileManager.default
        let old = fm.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer { try? fm.removeItem(at: old) }
        let shared = old.appendingPathComponent("shared")
        let pack = VoicePack(id: .shoon, bytes: 1, sha256: "",
                             files: [.init(name: "voice.json", offset: 0, compressed: 1, size: 2)])
        try fm.createDirectory(at: pack.folder(in: old), withIntermediateDirectories: true)
        let metadata = pack.folder(in: old).appendingPathComponent("voice.json")
        try Data().write(to: metadata)
        try pack.migrate(from: old, to: shared)
        XCTAssertFalse(pack.ready(in: shared))
        try Data("{}".utf8).write(to: metadata)
        try pack.migrate(from: old, to: old)
        XCTAssertTrue(pack.ready(in: old))
        let unrelated = pack.folder(in: old).appendingPathComponent("other")
        try Data().write(to: unrelated)
        try pack.migrate(from: old, to: shared)
        XCTAssertFalse(pack.ready(in: shared))
        try fm.removeItem(at: unrelated)
        try pack.coordinated(in: shared) {
            try fm.createDirectory(at: pack.stagingFolder(in: shared), withIntermediateDirectories: true)
            pack.cleanStaging(in: shared)
            XCTAssertTrue(fm.fileExists(atPath: pack.stagingFolder(in: shared).path))
            XCTAssertThrowsError(try pack.migrate(from: old, to: shared))
        }
        XCTAssertTrue(pack.ready(in: old))
        try pack.migrate(from: old, to: shared)
        XCTAssertTrue(pack.ready(in: shared))
        XCTAssertFalse(pack.ready(in: old))
    }

    func testCatalogAndVerifiedInstallation() throws {
        let repo = URL(fileURLWithPath: #filePath).deletingLastPathComponent().deletingLastPathComponent()
        let library = repo.appendingPathComponent("android/app/src/main/assets/voices")
        let packs = try JSONDecoder().decode([VoicePack].self, from: Data(contentsOf: library.appendingPathComponent("catalog.json")))
        XCTAssertEqual(packs.map(\.id), Array(ReadingVoice.allCases.dropFirst()))
        let fm = FileManager.default
        let root = fm.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        try fm.createDirectory(at: root, withIntermediateDirectories: true)
        defer { try? fm.removeItem(at: root) }
        for voice in ReadingVoice.allCases {
            XCTAssertTrue(fm.fileExists(atPath: library.appendingPathComponent(voice.rawValue + ".m4a").path))
        }
        for pack in packs {
            XCTAssertEqual(Set(pack.files.map(\.name)), ["voice.json", "encoder.bin", "encoder.onnx", "decoder.bin", "decoder.onnx"])
            XCTAssertFalse(pack.ready(in: root))
            let archive = repo.appendingPathComponent("releases/voices-v1/" + pack.source.lastPathComponent)
            if ProcessInfo.processInfo.environment["MBOARD_TEST_RELEASE_PACKS"] == "1" {
                try pack.install(archive: archive, in: root)
                XCTAssertTrue(pack.ready(in: root))
                let metadata = pack.folder(in: root).appendingPathComponent("voice.json")
                XCTAssertNoThrow(try JSONSerialization.jsonObject(with: Data(contentsOf: metadata)))
                try fm.removeItem(at: metadata)
                XCTAssertFalse(pack.ready(in: root))
            }
        }
    }
}
