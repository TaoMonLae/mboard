import XCTest
@testable import MBoardCore

final class KeyboardToolsTests: XCTestCase {
    func testPresetsAndBounds() {
        var choices = KeyboardPreferences.Choices()
        choices.keyboardHeight = .taller
        choices.keycapFontSize = .smaller
        XCTAssertEqual(KeyboardScale.current(choices, file: nil), KeyboardScale(height: 120, burmese: 90, english: 100))
        XCTAssertEqual(KeyboardScale(height: 0, burmese: 1, english: 999).bounded,
                       KeyboardScale(height: 75, burmese: 80, english: 150))
    }

    func testCustomHeightReservesEmojiAndHostSpace() {
        for language in [Language.burmese, .english] {
            for numbers in [false, true] {
                func size(_ percent: Int) -> CGFloat {
                    KeyboardSizing(isPad: false, width: 390, availableHeight: 844, compact: false,
                                   language: language, numberRow: numbers, heightPercent: percent).typingHeight
                }
                XCTAssertLessThan(size(75), size(100))
                XCTAssertLessThan(size(120), size(150))
                XCTAssertLessThanOrEqual(size(150) + 10 + 140 - 33, 844 * 0.70)
                XCTAssertEqual(size(500), size(150))
            }
        }
    }

    func testSavedTextRoundTripsAndRejectsInvalidOrStaleChanges() throws {
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer { try? FileManager.default.removeItem(at: root) }
        let store = SavedTextStore(root: root)
        let first = SavedText(title: "Reply", text: "  မင်္ဂလာပါ\nhello 👋🏽  ")
        let pinned = SavedText(text: "Other", pinned: true)
        XCTAssertEqual(try store.load(), [])
        try store.save([first, pinned], replacing: [])
        XCTAssertEqual(try store.load(), [pinned, first])
        XCTAssertThrowsError(try store.save([first], replacing: []))
        XCTAssertThrowsError(try store.save([first, first], replacing: [pinned, first]))
        XCTAssertFalse(SavedText(text: " \n").valid)
        XCTAssertFalse(SavedText(text: String(repeating: "a", count: 4097)).valid)
        XCTAssertEqual(try store.load().last?.text.utf8.map { $0 }, first.text.utf8.map { $0 })
        try store.save([], replacing: [pinned, first])
        XCTAssertTrue(try store.load().isEmpty)
    }
}
