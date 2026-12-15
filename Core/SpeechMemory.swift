/// Estimates are in bytes of additional keyboard footprint. WebContent has
/// its own process. Available memory can still change after each check.
enum SpeechMemory {
    private static let mib = 1 << 20
    static let reserve = 8 * mib
    static let renderer = 2 * mib
    // Base64 bridge, decoded PCM, and potential growth of the sentence buffer.
    static let window = 2 * mib
    static let engine = 2 * mib

    static func conversion(pcmBytes: Int) -> Int {
        // Float32 playback + a possible copy of the remaining Int16 audio.
        2 * pcmBytes + mib
    }

    enum Decision { case proceed, drain, stop }

    static func decision(available: Int?, needed: Int, queued: Int) -> Decision {
        if let available, available < reserve + needed {
            return queued > 0 ? .drain : .stop
        }
        return .proceed
    }
}
