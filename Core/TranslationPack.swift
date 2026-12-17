import Foundation

/// Download format only. MBoard, MSpeech and the keyboard share the same on-disk BF16 layout.
@available(macOS 12, *)
enum TranslationPack {
    static let version = "translation-v1"
    static let base = URL(string: "https://github.com/eimg/mboard/releases/download/\(version)/")!
    static let assets: [(name: String, bytes: Int64, sha256: String)] = [
        TranslationModel.assets[0],
        ("model.q10", 263_849_316, "0fb4ac32c2680bc08840cc84836e59ef2035a5e0713dcbe1f32bf189250e4952")
    ]
    static let size = assets.reduce(Int64(0)) { $0 + $1.bytes }
    static let expandedHash = "7bf0e46888a7ee4c229d0333147cf5f9948243d95f41c014a02a7f4ebe94b277"

    // Called off the main actor, after both downloads have passed their SHA-256 checks.
    // Pause or an interrupted install can retry from the verified cache.
    static func install(from cache: URL, into model: TranslationModel) async throws {
        guard !model.installed else { return }
        try Task.checkCancellation()
        let fm = FileManager.default
        let stage = cache.appendingPathComponent("install", isDirectory: true)
        if fm.fileExists(atPath: stage.path) { try fm.removeItem(at: stage) }
        try fm.createDirectory(at: stage, withIntermediateDirectories: false)
        defer { try? fm.removeItem(at: stage) }
        let token = assets[0]
        let tokenizer = stage.appendingPathComponent(token.name)
        try fm.copyItem(at: cache.appendingPathComponent(token.name), to: tokenizer)
        try TranslationTransfer.verify(tokenizer, bytes: token.bytes, sha256: token.sha256)
        let weights = TranslationModel.assets[1]
        let file = stage.appendingPathComponent(weights.name)
        try expand(cache.appendingPathComponent(assets[1].name), to: file, bytes: weights.bytes)
        try TranslationTransfer.verify(file, bytes: weights.bytes, sha256: expandedHash)
        try Task.checkCancellation()
        try Data().write(to: stage.appendingPathComponent("ready"), options: .atomic)
        try model.publish(from: stage)
    }

    /// MBQ1 records carry a signed big-endian length. Negative values copy literal
    /// bytes. A positive value counts weights addressed by a 1,024-entry BF16 table.
    static func expand(_ packed: URL, to file: URL, bytes: Int64) throws {
        let invalid = URLError(.cannotDecodeContentData)
        let input = try FileHandle(forReadingFrom: packed)
        defer { try? input.close() }
        func read(_ count: Int) throws -> Data {
            guard let data = try input.read(upToCount: count), data.count == count else { throw invalid }
            return data
        }
        guard try read(4) == Data("MBQ1".utf8) else { throw invalid }
        try Data().write(to: file, options: .withoutOverwriting)
        let output = try FileHandle(forWritingTo: file)
        defer { try? output.close() }
        var remaining = bytes
        while remaining > 0 {
            try Task.checkCancellation()
            let count = try read(4).withUnsafeBytes { Int($0.loadUnaligned(as: Int32.self).bigEndian) }
            if count < 0 {
                guard -count <= min(remaining, 65536) else { throw invalid }
                try output.write(contentsOf: read(-count))
                remaining -= Int64(-count)
                continue
            }
            guard count > 0, count % 8 == 0, count <= remaining / 2 else { throw invalid }
            let table = try read(2048)
            var groups = count / 8
            while groups > 0 {
                try Task.checkCancellation()
                let batch = min(groups, 16384)
                let block = try read(batch * 10)
                var decoded = Data(count: batch * 16)
                decoded.withUnsafeMutableBytes { (out: UnsafeMutableRawBufferPointer) in
                    table.withUnsafeBytes { (lut: UnsafeRawBufferPointer) in
                        block.withUnsafeBytes { (src: UnsafeRawBufferPointer) in
                            // Eight low bytes followed by the two upper bits of each index, LSB first.
                            for i in 0..<batch {
                                let start = 10 * i
                                var high = Int(src[start + 8]) | Int(src[start + 9]) << 8
                                for j in 0..<8 {
                                    let index = Int(src[start + j]) | (high & 3) << 8
                                    let dest = 16 * i + 2 * j
                                    out[dest] = lut[2 * index]
                                    out[dest + 1] = lut[2 * index + 1]
                                    high >>= 2
                                }
                            }
                        }
                    }
                }
                try output.write(contentsOf: decoded)
                groups -= batch
            }
            remaining -= Int64(count * 2)
        }
        guard try input.read(upToCount: 1)?.isEmpty != false else { throw invalid }
        try output.synchronize()
    }
}
