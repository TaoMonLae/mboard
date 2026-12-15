import Compression
import CryptoKit
import Foundation

@available(macOS 12, *)
extension VoicePack {
    // The app serializes installs per voice. Reuse the same private staging
    // path so a termination during extraction cannot strand a model on disk.
    func stagingFolder(in root: URL) -> URL {
        root.appendingPathComponent("." + id.rawValue + ".installing", isDirectory: true)
    }

    /// Called off the main thread. Authenticate before decompression and publish
    /// all five files together. No scripts or paths from the archive are used.
    func install(archive: URL, in root: URL) throws {
        let input = try FileHandle(forReadingFrom: archive)
        defer { try? input.close() }
        let invalid = URLError(.cannotDecodeContentData)
        guard try input.seekToEnd() == UInt64(bytes) else { throw invalid }
        try input.seek(toOffset: 0)
        var digest = SHA256()
        while let data = try input.read(upToCount: 131072), !data.isEmpty {
            try Task.checkCancellation()
            digest.update(data: data)
        }
        guard digest.finalize().map({ String(format: "%02x", $0) }).joined() == sha256 else { throw invalid }

        let fm = FileManager.default
        var staging = stagingFolder(in: root)
        if fm.fileExists(atPath: staging.path) { try fm.removeItem(at: staging) }
        try fm.createDirectory(at: staging, withIntermediateDirectories: true)
        defer { try? fm.removeItem(at: staging) }
        var flags = URLResourceValues()
        flags.isExcludedFromBackup = true
        try staging.setResourceValues(flags)
        for part in files {
            try input.seek(toOffset: UInt64(part.offset))
            let path = staging.appendingPathComponent(part.name)
            guard fm.createFile(atPath: path.path, contents: nil) else { throw URLError(.cannotCreateFile) }
            let file = try FileHandle(forWritingTo: path)
            defer { try? file.close() }
            var size = 0
            let filter = try OutputFilter(.decompress, using: .zlib) { data in
                guard let data else { return }
                size += data.count
                guard size <= part.size else { throw invalid }
                try file.write(contentsOf: data)
            }
            var remaining = part.compressed
            while remaining > 0 {
                try Task.checkCancellation()
                guard let block = try input.read(upToCount: min(remaining, 131072)), !block.isEmpty else { throw invalid }
                remaining -= block.count
                try filter.write(block)
            }
            try filter.finalize()
            guard size == part.size else { throw invalid }
            try file.synchronize()
        }
        try Task.checkCancellation()
        if ready(in: root) { return }
        let destination = folder(in: root)
        if fm.fileExists(atPath: destination.path) { try fm.removeItem(at: destination) }
        try fm.moveItem(at: staging, to: destination)
    }
}
