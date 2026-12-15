// AppKit build step for the Voice Lab waveform icon.
import AppKit

let folder = URL(fileURLWithPath: ".build/Lab.iconset", isDirectory: true)
try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
for size in [16, 32, 128, 256, 512] {
    for factor in 1...2 {
        let px = size * factor
        let image = NSBitmapImageRep(bitmapDataPlanes: nil, pixelsWide: px, pixelsHigh: px,
                                     bitsPerSample: 8, samplesPerPixel: 4, hasAlpha: true, isPlanar: false,
                                     colorSpaceName: .deviceRGB, bytesPerRow: 0, bitsPerPixel: 0)!
        NSGraphicsContext.saveGraphicsState()
        NSGraphicsContext.current = NSGraphicsContext(bitmapImageRep: image)
        let scale = CGFloat(px) / 1024
        NSGraphicsContext.current!.cgContext.scaleBy(x: scale, y: scale)
        let tile = NSBezierPath(roundedRect: NSRect(x: 84, y: 84, width: 856, height: 856),
                                xRadius: 192, yRadius: 192)
        NSGradient(starting: NSColor(srgbRed: 0.54, green: 0.46, blue: 1, alpha: 1),
                   ending: NSColor(srgbRed: 0.28, green: 0.18, blue: 0.81, alpha: 1))!
            .draw(in: tile, angle: -75)
        NSColor.white.setFill()
        for (i, height) in [132, 304, 520, 244, 408, 200, 108].enumerated() {
            NSBezierPath(roundedRect: NSRect(x: 214 + 90 * i, y: 512 - height / 2, width: 56, height: height),
                         xRadius: 28, yRadius: 28).fill()
        }
        NSGraphicsContext.restoreGraphicsState()
        let label = "icon_\(size)x\(size)" + (factor == 2 ? "@2x" : "") + ".png"
        try image.representation(using: .png, properties: [:])!.write(to: folder.appendingPathComponent(label))
    }
}
