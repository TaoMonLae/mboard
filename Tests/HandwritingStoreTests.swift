import Foundation
import XCTest
@testable import MBoardCore

final class HandwritingStoreTests: XCTestCase {
    func testAppOwnsPackAndKeyboardCanOnlyOpenPublishedRevision() throws {
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer { try? FileManager.default.removeItem(at: root) }
        let group = root.appendingPathComponent("Group")
        let app = HandwritingStore(group: group, support: root.appendingPathComponent("App"), bundleID: "org.test")
        let kb = HandwritingStore(group: group, support: root.appendingPathComponent("Keyboard"), bundleID: "org.test.kb")
        let sdk = "com.google.mlkit.vision.digitalinkrecognition"
        let cache = app.support.appendingPathComponent(sdk + "/Download")
        let client = kb.support.appendingPathComponent(sdk + "/Download")
        let suffix = ".com.google.mlkit.mdd.cellular.\(sdk).my.000123"
        let files = FileManager.default
        try app.prepareApp()
        try app.prepareApp()
        XCTAssertThrowsError(try app.publish())
        for name in ["FileData", "FileGroupMetadata"] {
            try files.createDirectory(at: cache.appendingPathComponent(name), withIntermediateDirectories: true)
        }
        let metadata = cache.appendingPathComponent("FileGroupMetadata/" + app.bundleID + suffix)
        try Data([7]).write(to: metadata)
        XCTAssertThrowsError(try app.publish())
        try Data([8]).write(to: cache.appendingPathComponent("FileData/sample"))
        XCTAssertThrowsError(try kb.prepareKeyboard(appID: app.bundleID))
        try app.publish()
        XCTAssertThrowsError(try kb.prepareKeyboard(appID: "org.other"))
        let token = try kb.prepareKeyboard(appID: app.bundleID)
        try app.publish()
        XCTAssertEqual(token, try kb.prepareKeyboard(appID: app.bundleID))
        XCTAssertEqual(try Data(contentsOf: client.appendingPathComponent("FileGroupMetadata/" + kb.bundleID + suffix)), Data([7]))
        XCTAssertEqual(try Data(contentsOf: client.appendingPathComponent("FileData/sample")), Data([8]))
        try app.revoke()
        XCTAssertNil(kb.token)
        XCTAssertThrowsError(try kb.prepareKeyboard(appID: app.bundleID))
        try app.publish()
        XCTAssertNotEqual(token, try kb.prepareKeyboard(appID: app.bundleID))

        // A new download may have a different SDK timestamp. Redirect the
        // keyboard and remove only the obsolete link, leaving other files alone.
        try app.revoke()
        let dir = client.appendingPathComponent("FileGroupMetadata")
        let unrelated = dir.appendingPathComponent("other")
        try Data([42]).write(to: unrelated)
        let updated = suffix.replacingOccurrences(of: "000123", with: "000456")
        try files.removeItem(at: metadata)
        try Data([9]).write(to: cache.appendingPathComponent("FileGroupMetadata/" + app.bundleID + updated))
        try app.publish()
        _ = try kb.prepareKeyboard(appID: app.bundleID)
        XCTAssertEqual(try Data(contentsOf: dir.appendingPathComponent(kb.bundleID + updated)), Data([9]))
        XCTAssertFalse(try files.contentsOfDirectory(atPath: dir.path).contains(kb.bundleID + suffix))
        XCTAssertEqual(try Data(contentsOf: unrelated), Data([42]))
    }

    func testPreservesExistingSDKDirectory() throws {
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer { try? FileManager.default.removeItem(at: root) }
        let app = HandwritingStore(group: root.appendingPathComponent("Group"), support: root, bundleID: "org.test")
        let dir = root.appendingPathComponent("com.google.mlkit.vision.digitalinkrecognition")
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let sentinel = dir.appendingPathComponent("sample")
        try Data([1]).write(to: sentinel)
        XCTAssertThrowsError(try app.prepareApp())
        XCTAssertEqual(try Data(contentsOf: sentinel), Data([1]))
    }
}
