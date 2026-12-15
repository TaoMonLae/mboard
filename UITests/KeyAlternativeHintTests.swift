import CoreText
import UIKit
import XCTest

#if targetEnvironment(simulator)
@MainActor
final class KeyAlternativeHintTests: XCTestCase {
    func testBurmeseSlideTargetsReachAddedChoicesAndOriginalStacks() {
        let board = UIView(frame: CGRect(x: 0, y: 0, width: 402, height: 300))
        let popup = KeyPopup()
        let rows = KeyboardLayout.letters(.burmese, shift: false)
        for (row, col, expected) in [(0, 1, "၂"), (0, 7, "၈"), (1, 3, "မ္ဖ"), (1, 6, "က္လ")] {
            let letter = rows[row][col]
            let key = KeyButton(title: letter.text)
            key.frame = CGRect(x: 40 * col + 2, y: 42 + 46 * row, width: 36, height: 42)
            key.letter = letter
            board.addSubview(key)
            let start = CGPoint(x: key.frame.midX, y: key.frame.midY)
            popup.show(letter.alternatives, for: key, in: board, start: start)
            XCTAssertTrue(board.bounds.contains(popup.frame))
            if letter.text == "က" {
                popup.track(CGPoint(x: start.x + 54, y: start.y))
                XCTAssertEqual(popup.selectedAlternate, "က္က")
            }
            let target = popup.subviews.compactMap { $0 as? UILabel }.first { !$0.isHidden && $0.text == expected }
            guard let target else { return XCTFail("Missing \(expected)") }
            popup.track(target.convert(CGPoint(x: target.bounds.midX, y: target.bounds.midY), to: board))
            XCTAssertEqual(popup.selectedAlternate, expected)
            popup.dismiss()
        }
    }

    func testPendingAlternatesCancelWhenSourceMovesOrDisappears() async throws {
        let board = UIView(frame: CGRect(x: 0, y: 0, width: 400, height: 300))
        let key = KeyButton(title: "e")
        let letter = KeyboardLayout.letters(.english, shift: false)[0][2]
        key.letter = letter
        let original = CGRect(x: 100, y: 200, width: 35, height: 42)
        let popup = KeyPopup()

        for change in 0..<3 {
            board.frame.size.width = 400
            key.frame = original
            board.addSubview(key)
            popup.showAlternates(letter, for: key, in: board,
                                 start: CGPoint(x: original.midX, y: original.midY), expansionDelay: 0.04)
            switch change {
            case 0: board.frame.size.width = 300
            case 1: key.frame.origin.x += 10
            default: key.removeFromSuperview()
            }
            try await Task.sleep(nanoseconds: 150_000_000)
            XCTAssertNil(popup.superview)
            XCTAssertNil(popup.selectedAlternate)
        }

        // A layout change also cancels a menu that has already expanded.
        key.frame = original
        board.addSubview(key)
        let start = CGPoint(x: original.midX, y: original.midY)
        popup.showAlternates(letter, for: key, in: board, start: start, expansionDelay: 0.04)
        try await Task.sleep(nanoseconds: 150_000_000)
        key.frame.origin.y -= 20
        popup.track(start)
        XCTAssertNil(popup.selectedAlternate)
        XCTAssertNil(popup.superview)

        var transient: KeyButton? = KeyButton(title: "e")
        transient?.frame = original
        board.addSubview(transient!)
        popup.showAlternates(letter, for: transient!, in: board, start: start, expansionDelay: 0.04)
        transient?.removeFromSuperview()
        transient = nil
        try await Task.sleep(nanoseconds: 150_000_000)
        XCTAssertNil(popup.selectedAlternate)
        XCTAssertNil(popup.superview)
    }

    func testCharacterHoldShowsDefaultBeforeExpandingAndCancelsPendingExpansion() async throws {
        let board = UIView(frame: CGRect(x: 0, y: 0, width: 400, height: 300))
        let key = KeyButton(title: "e")
        let letter = KeyboardLayout.letters(.english, shift: false)[0][2]
        key.letter = letter
        key.frame = CGRect(x: 100, y: 200, width: 35, height: 42)
        board.addSubview(key)
        let start = CGPoint(x: key.frame.midX, y: key.frame.midY)
        let popup = KeyPopup()
        func visibleChoices() -> [String] {
            popup.subviews.compactMap { $0 as? UILabel }.filter { !$0.isHidden }.compactMap(\.text)
        }
        func tintedChoices() -> [String] {
            popup.subviews.compactMap { $0 as? UILabel }
                .filter { !$0.isHidden && $0.backgroundColor == KeyColors.alternateSelection }.compactMap(\.text)
        }
        for capturedGrid in [KeyboardLayout.letters(.english, shift: false)[1][0], KeyboardLayout.burmesePeriod] {
            key.letter = capturedGrid
            popup.showAlternates(capturedGrid, for: key, in: board, start: start, expansionDelay: 0.04)
            XCTAssertEqual(visibleChoices(), [LetterKey.label(for: capturedGrid.alternatives[capturedGrid.defaultIndex])])
            XCTAssertLessThanOrEqual(popup.bounds.width, 60, "The brief hold stays one keycap wide.")
            popup.dismiss()
        }
        key.letter = letter
        popup.showAlternates(letter, for: key, in: board, start: start, expansionDelay: 0.04)
        XCTAssertEqual(visibleChoices(), ["é"])
        XCTAssertTrue(tintedChoices().isEmpty)
        let surface = try XCTUnwrap(popup.backgroundColor)
        for style in [UIUserInterfaceStyle.light, .dark] {
            let traits = UITraitCollection(userInterfaceStyle: style)
            func gray(_ color: UIColor) -> CGFloat {
                var white: CGFloat = 0
                XCTAssertTrue(color.resolvedColor(with: traits).getWhite(&white, alpha: nil))
                return white
            }
            let difference = gray(surface) - gray(KeyColors.letter)
            XCTAssertGreaterThan(style == .dark ? difference : -difference, 0.08)
        }
        XCTAssertEqual(popup.selectedAlternate, "é")
        try await Task.sleep(nanoseconds: 150_000_000)
        XCTAssertEqual(visibleChoices(), letter.alternatives.map(LetterKey.label(for:)))
        XCTAssertEqual(tintedChoices(), ["é"])
        XCTAssertEqual(popup.selectedAlternate, "é")
        let other = try XCTUnwrap(popup.subviews.compactMap { $0 as? UILabel }.first { $0.text == "ê" })
        popup.track(popup.convert(CGPoint(x: other.frame.midX, y: other.frame.midY), to: board))
        XCTAssertEqual(popup.selectedAlternate, "ê")
        XCTAssertEqual(tintedChoices(), ["ê"])
        XCTAssertEqual(popup.backgroundColor, surface)
        popup.showAlternates(letter, for: key, in: board, start: start, expansionDelay: 0.04)
        popup.dismiss()
        popup.show(["e"], for: key, in: board)
        XCTAssertEqual(popup.backgroundColor, KeyColors.letter)
        try await Task.sleep(nanoseconds: 150_000_000)
        XCTAssertEqual(visibleChoices(), ["e"])
        XCTAssertNil(popup.selectedAlternate)
        popup.dismiss()

        let digit = KeyboardLayout.numberKeys(.burmese, punctuation: false)[1]
        key.letter = digit
        popup.showAlternates(digit, for: key, in: board, start: start, expansionDelay: 0.04)
        try await Task.sleep(nanoseconds: 150_000_000)
        XCTAssertEqual(visibleChoices(), ["2"])
        XCTAssertEqual(popup.selectedAlternate, "2")
        XCTAssertLessThanOrEqual(popup.bounds.width, 60)
        popup.dismiss()
    }

    /// Render labels separately on a padded, transparent surface. Checking the
    /// pixels catches fallback-glyph clipping that UILabel.frame cannot reveal.
    private func ink(of label: UILabel, in key: UIView, minimumAlpha: UInt8 = 0) throws -> CGRect {
        let labels = key.subviews.compactMap { $0 as? UILabel }
        let hidden = labels.map(\.isHidden)
        labels.forEach { $0.isHidden = $0 !== label }
        defer { for (label, state) in zip(labels, hidden) { label.isHidden = state } }
        let padding: CGFloat = 20, scale: CGFloat = 3
        let width = Int((key.bounds.width + padding * 2) * scale)
        let height = Int((key.bounds.height + padding * 2) * scale)
        let context = try XCTUnwrap(CGContext(data: nil, width: width, height: height, bitsPerComponent: 8,
                                             bytesPerRow: width * 4, space: CGColorSpaceCreateDeviceRGB(),
                                             bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue))
        context.translateBy(x: 0, y: CGFloat(height))
        context.scaleBy(x: scale, y: -scale)
        context.translateBy(x: padding, y: padding)
        key.layer.render(in: context)
        let bytes = try XCTUnwrap(context.data).assumingMemoryBound(to: UInt8.self)
        var minX = width, minY = height, maxX = -1, maxY = -1
        for y in 0..<height {
            // Muted, scaled hints have faint antialiased dotted-circle pixels,
            // especially at iPad's 2× backing scale. They still belong to the glyph.
            for x in 0..<width where bytes[(y * width + x) * 4 + 3] > minimumAlpha {
                minX = min(minX, x); maxX = max(maxX, x)
                minY = min(minY, y); maxY = max(maxY, y)
            }
        }
        XCTAssertGreaterThanOrEqual(maxX, minX, "Missing glyph: \(label.text ?? "")")
        return CGRect(x: CGFloat(minX) / scale - padding, y: CGFloat(minY) / scale - padding,
                      width: CGFloat(maxX - minX + 1) / scale, height: CGFloat(maxY - minY + 1) / scale)
    }

    func testBurmeseDigitSuggestionsRenderFullAscendersAndDescenders() throws {
        for size in [CGFloat(16), 17] {
            for title in ["၂", "၆", "၁၂+၆=၁၈", "၆-၄=၂", "2+၂=၄"] {
                let button = SuggestionButton(type: .system)
                button.frame = CGRect(x: 0, y: 0, width: 152, height: 48)
                button.visualInsets = UIEdgeInsets(top: 10, left: 0, bottom: 5, right: 0)
                button.showArithmetic(Completion(title: title, suffix: "", action: .equation),
                                      font: .systemFont(ofSize: size))
                let label = try XCTUnwrap(button.displayedLabel)
                button.layoutIfNeeded()
                let line = CTLineCreateWithAttributedString(NSAttributedString(string: title, attributes: [.font: label.font!]))
                let fullInk = CTLineGetBoundsWithOptions(line, .useGlyphPathBounds)
                let rendered = try ink(of: label, in: button)
                XCTAssertEqual(rendered.height, fullInk.height, accuracy: 1.3, "\(title), \(size) pt")
                XCTAssertTrue(button.bounds.inset(by: button.visualInsets).contains(rendered), title)
            }
        }
    }

    func testLongArithmeticPreviewsFitNarrowSlotsAndExpandWithMoreRoom() throws {
        let context = HostContext(document: UUID(), before: "၁၂၃၄၅၆၇၈၉၀-၀.၂၅=", after: nil, selection: nil)
        let calculation = try XCTUnwrap(ArithmeticSuggestion(at: context))
        for choice in calculation.completions {
            let button = SuggestionButton(type: .system)
            button.showArithmetic(choice, font: .systemFont(ofSize: 16))
            button.visualInsets = UIEdgeInsets(top: 10, left: 0, bottom: 5, right: 0)
            for width in [CGFloat(103), 500, 110] {
                button.frame = CGRect(x: 0, y: 0, width: width, height: 48)
                button.layoutIfNeeded()
                let label = try XCTUnwrap(button.displayedLabel)
                let title = try XCTUnwrap(label.text)
                if width == 500 { XCTAssertEqual(title, choice.title) }
                else if choice.action == .equation { XCTAssertTrue(title.hasSuffix("=…"), title) }
                else { XCTAssertTrue(title.hasPrefix("≈၁."), title) }
                let line = CTLineCreateWithAttributedString(NSAttributedString(string: title, attributes: [.font: label.font!]))
                let fullInk = CTLineGetBoundsWithOptions(line, .useGlyphPathBounds)
                let rendered = try ink(of: label, in: button)
                XCTAssertTrue(button.bounds.inset(by: button.visualInsets).contains(rendered), title)
                if fullInk.width <= width - 8 {
                    XCTAssertEqual(rendered.width, fullInk.width, accuracy: 1.5, title)
                    XCTAssertEqual(rendered.height, fullInk.height, accuracy: 1.5, title)
                }
            }
        }
    }

    func testAllDefaultHintsKeepTheirFullGlyphsInsideKeys() throws {
        let keys = KeyboardLayout.letters(.burmese, shift: false).flatMap { $0 }
            + KeyboardLayout.letters(.burmese, shift: true).flatMap { $0 }
            + KeyboardLayout.letters(.burmese, shift: true, numberRow: true).flatMap { $0 }
            + KeyboardLayout.letters(.english, shift: false).flatMap { $0 }
            + KeyboardLayout.letters(.english, shift: true).flatMap { $0 }
            + KeyboardLayout.numberKeys(.burmese, punctuation: false)
            + [KeyboardLayout.period, KeyboardLayout.burmesePeriod]
        for (width, height, scale, percent) in [(CGFloat(28), CGFloat(41), CGFloat(1), 100),
                                                 (39, 43, 1, 100), (70, 24, 1, 100), (95, 60, 1.3, 100),
                                                 (28, 41, 1, 150), (70, 24, 1, 150), (95, 60, 1.3, 150)] {
            for letter in keys where !letter.alternatives.isEmpty {
                let description = "\(letter.text), \(width) × \(height), scale \(scale)"
                let key = KeyButton(title: LetterKey.label(for: letter.text))
                key.frame = CGRect(x: 0, y: 0, width: width, height: height)
                key.overrideUserInterfaceStyle = .light
                key.surface = .transparent
                key.layer.borderWidth = 0
                key.layer.shadowOpacity = 0
                key.updateSizing(scale: scale, labelPercent: percent)
                key.setAlternativeHint(letter.alternatives[letter.defaultIndex])
                key.layoutIfNeeded()
                let labels = key.subviews.compactMap { $0 as? UILabel }
                XCTAssertEqual(labels.count, 2, description)
                let main = try ink(of: XCTUnwrap(labels.first), in: key)
                let hint = try ink(of: XCTUnwrap(labels.last), in: key)
                XCTAssertTrue(key.bounds.insetBy(dx: -0.5, dy: -0.5).contains(main), description)
                XCTAssertTrue(key.bounds.contains(hint), description)
                if main.intersects(hint) {
                    // Faint antialiasing fringes may meet without the visible
                    // characters overlapping. Use solid ink for that distinction.
                    let visibleMain = try ink(of: XCTUnwrap(labels.first), in: key, minimumAlpha: 32)
                    let visibleHint = try ink(of: XCTUnwrap(labels.last), in: key, minimumAlpha: 32)
                    XCTAssertFalse(visibleMain.intersects(visibleHint), description)
                }
                for (label, rendered) in zip(labels, [main, hint]) {
                    let line = CTLineCreateWithAttributedString(NSAttributedString(string: label.text ?? "",
                                                                                  attributes: [.font: label.font!]))
                    let fullInk = CTLineGetBoundsWithOptions(line, .useGlyphPathBounds)
                    // Keep the clipping lower bound strict. Native backing-scale
                    // rasterization plus this 3× export can add a faint outer halo.
                    XCTAssertGreaterThanOrEqual(rendered.width, fullInk.width * label.transform.a - 1.1, description)
                    XCTAssertLessThanOrEqual(rendered.width, fullInk.width * label.transform.a + 2, description)
                    XCTAssertGreaterThanOrEqual(rendered.height, fullInk.height * label.transform.d - 1.1, description)
                    XCTAssertLessThanOrEqual(rendered.height, fullInk.height * label.transform.d + 2, description)
                }
            }
        }
    }

    func testShiftedBurmesePrimaryGlyphsFitCompactKeys() throws {
        let letters = KeyboardLayout.letters(.burmese, shift: false).flatMap { $0 }
            + KeyboardLayout.letters(.burmese, shift: true, numberRow: true).flatMap { $0 }
        let samples = letters.map { (LetterKey.label(for: $0.text), false) }
            + [("?၁၂၃", true), ("ကခ", true), ("abc", true), ("?123", true), ("÷×", true)]
        for (title, modifier) in samples {
            let key = KeyButton(title: title, modifier: modifier)
            key.frame = CGRect(x: 0, y: 0, width: 70, height: 24)
            key.surface = .transparent
            key.layer.borderWidth = 0
            key.layer.shadowOpacity = 0
            key.layoutIfNeeded()
            let label = try XCTUnwrap(key.subviews.compactMap { $0 as? UILabel }.first)
            let rendered = try ink(of: label, in: key)
            XCTAssertTrue(key.bounds.insetBy(dx: -0.5, dy: -0.5).contains(rendered), title)
            let line = CTLineCreateWithAttributedString(NSAttributedString(string: label.text ?? "",
                                                                          attributes: [.font: label.font!]))
            let fullInk = CTLineGetBoundsWithOptions(line, .useGlyphPathBounds)
            XCTAssertGreaterThanOrEqual(rendered.height, fullInk.height * label.transform.d - 1.1, title)
            XCTAssertLessThanOrEqual(rendered.height, fullInk.height * label.transform.d + 2, title)
        }
    }

    func testBurmesePrimaryGlyphsFitPortraitAndTabletKeys() throws {
        let letters = KeyboardLayout.letters(.burmese, shift: false).flatMap { $0 }
            + KeyboardLayout.letters(.burmese, shift: true).flatMap { $0 }
            + KeyboardLayout.letters(.burmese, shift: true, numberRow: true).flatMap { $0 }
            + KeyboardLayout.numberKeys(.burmese, punctuation: false)
        for (width, height, scale, size) in [(CGFloat(28), CGFloat(41), CGFloat(1), 100),
                                               (39, 43, 1, 100), (95, 60, 1.3, 100),
                                               (28, 26, 1, 100), (95, 48, 1.3, 100), (30, 32, 1, 90),
                                               (28, 26, 1, 150), (95, 60, 1.3, 150), (28, 41, 1, 75)] {
            for letter in letters {
                let title = LetterKey.label(for: letter.text)
                let description = "\(title), \(width) × \(height), scale \(scale)"
                let key = KeyButton(title: title)
                key.frame = CGRect(x: 0, y: 0, width: width, height: height)
                key.updateSizing(scale: scale, labelPercent: size)
                key.surface = .transparent
                key.layer.borderWidth = 0
                key.layer.shadowOpacity = 0
                key.layoutIfNeeded()
                let label = try XCTUnwrap(key.subviews.compactMap { $0 as? UILabel }.first)
                let rendered = try ink(of: label, in: key)
                XCTAssertTrue(key.bounds.insetBy(dx: -0.5, dy: -0.5).contains(rendered), description)
                let line = CTLineCreateWithAttributedString(NSAttributedString(string: title, attributes: [.font: label.font!]))
                let fullInk = CTLineGetBoundsWithOptions(line, .useGlyphPathBounds)
                XCTAssertGreaterThanOrEqual(rendered.width, fullInk.width * label.transform.a - 1.1, description)
                XCTAssertLessThanOrEqual(rendered.width, fullInk.width * label.transform.a + 2, description)
                XCTAssertGreaterThanOrEqual(rendered.height, fullInk.height * label.transform.d - 1.1, description)
                XCTAssertLessThanOrEqual(rendered.height, fullInk.height * label.transform.d + 2, description)
            }
        }
    }

    private func pixels(of key: KeyButton) throws -> Data {
        key.setNeedsLayout()
        key.layoutIfNeeded()
        let format = UIGraphicsImageRendererFormat()
        format.scale = 2
        let image = UIGraphicsImageRenderer(bounds: key.bounds, format: format).image { key.layer.render(in: $0.cgContext) }
        return try XCTUnwrap(image.cgImage?.dataProvider?.data) as Data
    }

    func testTurningHintsOffRestoresRenderingAndAlternateActions() throws {
        for style in [UIUserInterfaceStyle.light, .dark] {
            for (title, value) in [("က", "ဥ"), ("ဪ", "ဩ"), ("၂", "2"), ("e", "é"), ("။", ".")] {
                let key = KeyButton(title: title)
                key.frame = CGRect(x: 0, y: 0, width: 39, height: 43)
                key.overrideUserInterfaceStyle = style
                key.accessibilityCustomActions = [UIAccessibilityCustomAction(name: value) { _ in true }]
                let original = try pixels(of: key)
                for _ in 0..<3 {
                    key.setAlternativeHint(value)
                    key.updateSizing(scale: 1.3)
                    _ = try pixels(of: key)
                    key.updateSizing(scale: 1)
                    XCTAssertEqual(key.accessibilityValue, "Hold for " + value)
                    XCTAssertEqual(key.accessibilityCustomActions?.map(\.name), [value])
                    XCTAssertNil(key.currentTitle, "Keep hints compatible with the label-based Button Shapes fix.")
                    for label in key.subviews.compactMap({ $0 as? UILabel }) {
                        XCTAssertFalse(label.isAccessibilityElement)
                        XCTAssertFalse(label.isUserInteractionEnabled)
                    }
                    key.setAlternativeHint(nil)
                    XCTAssertEqual(try pixels(of: key), original, "\(title), style \(style.rawValue)")
                    XCTAssertNil(key.accessibilityValue)
                    XCTAssertEqual(key.accessibilityCustomActions?.map(\.name), [value])
                }
            }
        }
    }
}
#endif
