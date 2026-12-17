import XCTest
import UIKit

@MainActor
final class HandwritingTests: XCTestCase {
    private final class Reader: HandwritingReader {
        var available = true
        var counts = [Int]()
        var pending = [([String]?) -> Void]()
        func read(_ lines: [[InkSample]], size: CGSize, completion: @escaping ([String]?) -> Void) {
            counts.append(lines.count)
            pending.append(completion)
        }
    }

    private func draw(_ pad: HandwritingPad) async throws {
        pad.begin(InkSample(point: CGPoint(x: 16, y: 20), milliseconds: 100))
        pad.append(InkSample(point: CGPoint(x: 50, y: 35), milliseconds: 130))
        pad.end()
        try await Task.sleep(nanoseconds: 480_000_000)
    }

    private func buttons(_ panel: HandwritingPanel) -> [UIButton] {
        panel.subviews.compactMap { $0 as? UIStackView }.flatMap(\.arrangedSubviews).compactMap { $0 as? UIButton }
    }

    func testTabletActionsReflowWithoutReplacingThePad() throws {
        guard UIDevice.current.userInterfaceIdiom == .pad else { throw XCTSkip("iPad only") }
        let globe = UIButton()
        globe.accessibilityIdentifier = "inkGlobe"
        let panel = HandwritingPanel(globe: globe, current: { true }, edit: { _ in }, close: {})
        panel.start(Reader())
        let pad = try XCTUnwrap(panel.subviews.compactMap { $0 as? HandwritingPad }.first)
        let actions = try XCTUnwrap(globe.superview as? UIStackView)
        for (width, height, side) in [(680, 320, true), (679, 320, false), (900, 240, false), (900, 320, true)] {
            panel.frame = CGRect(x: 0, y: 0, width: width, height: height)
            panel.layoutIfNeeded()
            XCTAssertEqual(actions.axis, side ? .vertical : .horizontal)
            if side {
                XCTAssertLessThan(pad.frame.maxX, actions.frame.minX)
                XCTAssertEqual(actions.frame.height, pad.frame.height)
            } else {
                XCTAssertLessThan(pad.frame.maxY, actions.frame.minY)
            }
            XCTAssertGreaterThanOrEqual(globe.frame.height, 44)
            if pad.lines.isEmpty {
                pad.begin(InkSample(point: CGPoint(x: 10, y: 10), milliseconds: 100))
                pad.end()
            }
            XCTAssertEqual(pad.lines.count, 1)
        }
        panel.retire()
    }

    func testNarrowingPadKeepsInkAndFurtherTouchesInOneCoordinateSpace() {
        let pad = HandwritingPad(frame: CGRect(x: 0, y: 0, width: 800, height: 240))
        pad.begin(InkSample(point: CGPoint(x: 120, y: 100), milliseconds: 0))
        pad.append(InkSample(point: CGPoint(x: 720, y: 180), milliseconds: 50))
        pad.end()
        pad.frame.size = CGSize(width: 360, height: 160)
        pad.layoutIfNeeded()
        XCTAssertEqual(pad.writingArea, CGSize(width: 720, height: 320))
        pad.begin(InkSample(point: CGPoint(x: 60, y: 50), milliseconds: 150))
        pad.end()
        XCTAssertEqual(pad.lines.last?.first?.point, pad.lines.first?.first?.point)
        pad.clear()
        XCTAssertEqual(pad.writingArea, pad.bounds.size)
    }

    func testMissingPackKeepsBackAndGlobeAvailable() throws {
        let globe = UIButton()
        globe.accessibilityIdentifier = "inkGlobe"
        var closed = false
        let panel = HandwritingPanel(globe: globe, current: { true }, edit: { _ in XCTFail("edit without model") },
                                     close: { closed = true })
        panel.start(nil)
        let pad = try XCTUnwrap(panel.subviews.compactMap { $0 as? HandwritingPad }.first)
        XCTAssertFalse(pad.isUserInteractionEnabled)
        XCTAssertTrue(pad.hint.text?.contains("MBoard → လက်ရေး") == true)
        XCTAssertEqual(buttons(panel).filter { !$0.isHidden }, [globe])
        panel.leading.sendActions(for: .touchUpInside)
        XCTAssertTrue(closed)
    }

    func testTitleStaysSteadyAcrossStrokesUntilSuggestionsArrive() async throws {
        let reader = Reader()
        let panel = HandwritingPanel(globe: nil, current: { true }, edit: { _ in XCTFail() }, close: {})
        defer { panel.retire() }
        panel.start(reader)
        let pad = try XCTUnwrap(panel.subviews.compactMap { $0 as? HandwritingPad }.first)
        let title = try XCTUnwrap(panel.heading.text)
        for i in 0..<3 {
            pad.begin(InkSample(point: CGPoint(x: 10 + i * 5, y: 15), milliseconds: i * 100))
            XCTAssertEqual(panel.heading.text, title)
            pad.end()
            XCTAssertEqual(panel.heading.text, title)
        }
        try await Task.sleep(nanoseconds: 480_000_000)
        XCTAssertEqual(reader.counts, [3])
        XCTAssertEqual(panel.heading.text, title)
        XCTAssertFalse(panel.heading.isHidden)
        try XCTUnwrap(reader.pending.first)(["က"])
        XCTAssertTrue(panel.heading.isHidden)
        pad.begin(InkSample(point: CGPoint(x: 30, y: 15), milliseconds: 800))
        XCTAssertFalse(panel.heading.isHidden)
        XCTAssertEqual(panel.heading.text, title)
        XCTAssertFalse(buttons(panel).contains { $0.currentTitle == "က" })
    }

    func testOnlyLatestDrawingCanCommitOnce() async throws {
        let reader = Reader()
        var edits = [String?]()
        let panel = HandwritingPanel(globe: nil, current: { true }, edit: { edits.append($0) }, close: {})
        panel.frame = CGRect(x: 0, y: 0, width: 320, height: 180)
        panel.layoutIfNeeded()
        panel.start(reader)
        let pad = try XCTUnwrap(panel.subviews.compactMap { $0 as? HandwritingPad }.first)
        XCTAssertGreaterThan(pad.bounds.height, 60)
        try await draw(pad)
        try await draw(pad)
        XCTAssertEqual(reader.counts, [1])
        try XCTUnwrap(reader.pending.first)(["old"])
        XCTAssertEqual(reader.counts, [1, 2])
        XCTAssertTrue(panel.subviews.contains(panel.heading))
        XCTAssertFalse(panel.heading.isHidden)
        try XCTUnwrap(reader.pending.last)([" ", "က", "က", "ခ", "ဂ", "extra"])
        let choices = buttons(panel).filter { $0.accessibilityIdentifier?.hasPrefix("inkChoice.") == true }
        XCTAssertEqual(choices.compactMap(\.currentTitle), ["ခ", "က", "ဂ"])
        XCTAssertTrue(edits.isEmpty)
        let choice = try XCTUnwrap(choices.first { $0.currentTitle == "က" })
        choice.sendActions(for: .touchUpInside)
        choice.sendActions(for: .touchUpInside)
        XCTAssertEqual(edits, ["က"])
        XCTAssertTrue(pad.lines.isEmpty)
    }

    func testRevocationAndRetirementDiscardChoicesAndStrokes() async throws {
        let reader = Reader()
        var active = true
        let panel = HandwritingPanel(globe: nil, current: { active }, edit: { _ in XCTFail("stale edit") },
                                     close: { XCTFail("stale dismissal") })
        panel.start(reader)
        let pad = try XCTUnwrap(panel.subviews.compactMap { $0 as? HandwritingPad }.first)
        try await draw(pad)
        try XCTUnwrap(reader.pending.first)(["Test"])
        let choice = try XCTUnwrap(buttons(panel).first { $0.currentTitle == "Test" })
        active = false
        choice.sendActions(for: .touchUpInside)
        active = true
        reader.available = false
        choice.sendActions(for: .touchUpInside)
        XCTAssertTrue(pad.lines.isEmpty)
        XCTAssertFalse(pad.isUserInteractionEnabled)
        panel.retire()
        panel.leading.sendActions(for: .touchUpInside)
        choice.sendActions(for: .touchUpInside)
    }

    func testBackspacePrefersInkAndDismissalIgnoresPendingRead() async throws {
        let reader = Reader()
        var edits = [String?]()
        let panel = HandwritingPanel(globe: nil, current: { true }, edit: { edits.append($0) }, close: {})
        panel.start(reader)
        let pad = try XCTUnwrap(panel.subviews.compactMap { $0 as? HandwritingPad }.first)
        let delete = try XCTUnwrap(buttons(panel).first { $0.accessibilityLabel == "Backspace" })
        try await draw(pad)
        delete.sendActions(for: .touchUpInside)
        XCTAssertTrue(edits.isEmpty)
        XCTAssertTrue(pad.lines.isEmpty)
        delete.sendActions(for: .touchUpInside)
        XCTAssertEqual(edits, [nil])
        panel.retire()
        try XCTUnwrap(reader.pending.first)(["က"])
        XCTAssertFalse(panel.heading.isHidden)
        XCTAssertFalse(buttons(panel).contains { $0.currentTitle == "က" })
    }
}
