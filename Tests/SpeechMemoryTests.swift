import XCTest
@testable import MBoardCore

final class SpeechMemoryTests: XCTestCase {
    func testQueueDrainsBeforeRefusingPlayback() {
        let needed = SpeechMemory.conversion(pcmBytes: 22 * 48_000)
        let threshold = SpeechMemory.reserve + needed
        XCTAssertGreaterThanOrEqual(needed, 22 * 96_000)
        XCTAssertEqual(SpeechMemory.decision(available: threshold, needed: needed, queued: 1), .proceed)
        XCTAssertEqual(SpeechMemory.decision(available: threshold - 1, needed: needed, queued: 1), .drain)
        XCTAssertEqual(SpeechMemory.decision(available: threshold - 1, needed: needed, queued: 0), .stop)
    }

    func testStartupBudgetAndSimulator() {
        for stage in [SpeechMemory.renderer, SpeechMemory.window, SpeechMemory.engine] {
            XCTAssertEqual(SpeechMemory.decision(available: SpeechMemory.reserve, needed: stage, queued: 0), .stop)
            XCTAssertEqual(SpeechMemory.decision(available: nil, needed: stage, queued: 0), .proceed)
        }
    }
}
