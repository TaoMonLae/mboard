import XCTest
@testable import MBoardCore

final class SavedAudioTests: XCTestCase {
    func testIndependentSavesAndDeletion() throws {
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer { try? FileManager.default.removeItem(at: root) }
        let store = SavedAudioStore(root: root)
        XCTAssertEqual(try store.load(), [])
        let first = SavedAudio(text: "  မင်္ဂလာပါ။\nHello!", voice: .shoon, speed: 1.2)
        try store.save(first)
        let second = SavedAudio(text: first.text, voice: .htetMyat, speed: 0.8)
        try store.save(second)
        XCTAssertThrowsError(try store.save(first))
        let items = try store.load()
        XCTAssertEqual(items.count, 2)
        XCTAssertTrue(items.contains(first))
        XCTAssertTrue(items.contains(second))
        XCTAssertEqual(items.map(\.created), [first.created, second.created].sorted(by: >))
        let audio = try store.folder(first.id).appendingPathComponent(SavedAudioStore.audioName)
        try Data([1, 2]).write(to: audio)
        try store.delete(first.id)
        XCTAssertFalse(FileManager.default.fileExists(atPath: audio.path))
        XCTAssertEqual(try store.load(), [second])
        let third = SavedAudio(text: "New", voice: .thazin, speed: 1)
        try store.save(third)
        let cached = Dictionary(uniqueKeysWithValues: items.map { ($0.id, $0) })
        XCTAssertEqual(try store.load(reusing: cached), try store.load())
    }

    func testRejectInvalidAndIncompleteItems() throws {
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer { try? FileManager.default.removeItem(at: root) }
        let store = SavedAudioStore(root: root)
        for text in ["  \n", "broken\0text", String(repeating: "x", count: 2001)] {
            XCTAssertThrowsError(try store.save(SavedAudio(text: text, voice: .shoon, speed: 1)))
        }
        XCTAssertThrowsError(try store.save(SavedAudio(text: "Hello", voice: .shoon, speed: 0)))
        try FileManager.default.createDirectory(at: store.folder(UUID()), withIntermediateDirectories: true)
        XCTAssertEqual(try store.load(), [])
    }
}
