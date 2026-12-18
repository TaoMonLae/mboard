import Foundation
import XCTest
@testable import MBoardCore

@available(macOS 12, *)
final class TranslationPackTests: XCTestCase {
    private func scratch() throws -> URL {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        addTeardownBlock { try? FileManager.default.removeItem(at: dir) }
        return dir
    }

    func testLiteralAndAllTenIndexBits() throws {
        let dir = try scratch()
        let source = dir.appendingPathComponent("model.q10")
        let dest = dir.appendingPathComponent("model.safetensors")
        var data = Data("MBQ1".utf8)
        data.append(contentsOf: [255,255,255,254, 17,19, 0,0,0,8])
        for i in 0..<1024 { data.append(contentsOf: [UInt8(i % 256), UInt8(i / 256)]) }
        data.append(contentsOf: [0,1,2,3,4,5,6,255, 0xe4,0xe4])
        try data.write(to: source)
        try TranslationPack.expand(source, to: dest, bytes: 18)
        XCTAssertEqual(try Data(contentsOf: dest), Data([17,19,0,0,1,1,2,2,3,3,4,0,5,1,6,2,255,3]))
        for bad in [Data(data.dropLast()), data + Data([0]), Data("MBQ1".utf8) + Data([0,0,0,9])] {
            try bad.write(to: source)
            XCTAssertThrowsError(try TranslationPack.expand(source, to: dir.appendingPathComponent(UUID().uuidString), bytes: 18))
        }
    }

    func testExistingModelNeedsNoDownloadOrReplacement() async throws {
        let dir = try scratch()
        let model = TranslationModel(root: dir)
        try FileManager.default.createDirectory(at: model.directory, withIntermediateDirectories: true)
        for asset in TranslationModel.assets {
            let file = model.directory.appendingPathComponent(asset.name)
            try Data().write(to: file)
            let handle = try FileHandle(forWritingTo: file)
            try handle.truncate(atOffset: UInt64(asset.bytes))
            try handle.close()
        }
        let marker = model.directory.appendingPathComponent("ready")
        try Data([42]).write(to: marker)
        try await TranslationPack.install(from: dir.appendingPathComponent("missing"), into: model)
        XCTAssertTrue(model.installed)
        XCTAssertEqual(try Data(contentsOf: marker), Data([42]))
    }

    func testInvalidStagedTokenizerNeverPublishesOrLosesDownload() async throws {
        let dir = try scratch()
        let model = TranslationModel(root: dir.appendingPathComponent("shared"))
        let token = TranslationPack.assets[0]
        let cached = dir.appendingPathComponent(token.name)
        try Data(count: Int(token.bytes)).write(to: cached)
        do {
            try await TranslationPack.install(from: dir, into: model)
            XCTFail("Expected tokenizer verification to fail")
        } catch let error as URLError {
            XCTAssertEqual(error.code, .cannotDecodeContentData)
        }
        XCTAssertFalse(model.installed)
        XCTAssertFalse(FileManager.default.fileExists(atPath: dir.appendingPathComponent("install").path))
        XCTAssertEqual(TranslationTransfer.size(cached), token.bytes)
    }

    func testReleaseInstall() async throws {
        try XCTSkipUnless(ProcessInfo.processInfo.environment["MBOARD_TEST_RELEASE_PACKS"] == "1",
                          "Opt in to installing the full translation pack")
        let dir = try scratch()
        let assets = URL(fileURLWithPath: #filePath).deletingLastPathComponent().deletingLastPathComponent()
            .appendingPathComponent("releases/translation-v1")
        let cache = dir.appendingPathComponent("cache")
        try FileManager.default.createDirectory(at: cache, withIntermediateDirectories: true)
        for asset in TranslationPack.assets {
            let file = cache.appendingPathComponent(asset.name)
            try FileManager.default.copyItem(at: assets.appendingPathComponent(asset.name), to: file)
            try TranslationTransfer.verify(file, bytes: asset.bytes, sha256: asset.sha256)
        }
        let model = TranslationModel(root: dir.appendingPathComponent("shared"))
        try await TranslationPack.install(from: cache, into: model)
        XCTAssertTrue(model.installed)
        XCTAssertEqual(Set(try FileManager.default.contentsOfDirectory(atPath: model.directory.path)),
                       ["tokenizer.model", "model.safetensors", "ready"])
        XCTAssertFalse(FileManager.default.fileExists(atPath: cache.appendingPathComponent("install").path))
    }
}
