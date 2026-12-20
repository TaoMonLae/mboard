import Foundation

/// Sizes the typing surface without using its own height as an input. The host
/// can relayout a keyboard repeatedly while negotiating its requested height.
struct KeyboardSizing {
    static let topInset: CGFloat = 10
    static let toolbarHeight: CGFloat = 33
    static let toolbarSpacing: CGFloat = 5
    static let columnSpacing: CGFloat = 5
    static let rowSpacing: CGFloat = 6

    static let compactEmojiSearchResultsHeight: CGFloat = 92
    static let emojiSearchResultsHeight: CGFloat = 140

    struct LetterRows {
        let count: CGFloat // Rows above Space, including digits when enabled.
        let gap: CGFloat
        let bottomBonus: CGFloat

        init(_ language: Language, numberRow: Bool) {
            count = (language == .english ? 3 : 4) + (numberRow ? 1 : 0)
            gap = count == 3 ? 9 : KeyboardSizing.rowSpacing
            bottomBonus = language == .burmese ? 2 : 0
        }

        // Share the cost of a taller bottom row over the rows above it.
        func letterHeight(in height: CGFloat) -> CGFloat {
            (height - count * gap) / (count + 1) - bottomBonus / count
        }
    }

    let typingHeight: CGFloat
    let letterKeyHeight: CGFloat
    let keyScale: CGFloat
    let verticalThemeInset: CGFloat
    let translationGrowth: CGFloat

    init(isPad: Bool, width: CGFloat, availableHeight: CGFloat, compact: Bool,
         language: Language, numberRow: Bool, heightStyle: KeyboardHeight = .default,
         heightPercent: Int? = nil, theme: KeyboardTheme = .system) {
        let base: CGFloat = compact ? 199 : 275
        // Size the host using the denser Burmese layout for both languages.
        // This keeps the top edge fixed even with custom heights and limited space.
        let rows: CGFloat = numberRow ? 6 : 5
        let nonKeyHeight = Self.toolbarHeight + Self.toolbarSpacing + 4
        let fixedHeight = nonKeyHeight + (rows - 1) * Self.rowSpacing
        let baseHeight = base + (numberRow ? (compact ? 24 : 47) : 0)
        let fullGrowth: CGFloat = numberRow ? 120 : 100
        // Leave room for the host and populated emoji search. Reserving search
        // space up front keeps typing keys the same size when search opens.
        let searchGrowth = Self.emojiSearchResultsHeight - Self.toolbarHeight
        let spareHeight = max(0, availableHeight * 0.55 - Self.topInset - baseHeight - searchGrowth)
        let growth = isPad && !compact
            ? min(1, max(0, (width - 600) / 400), spareHeight / fullGrowth) : 0
        let standardHeight = baseHeight + fullGrowth * growth
        // Grow only the keycaps, leaving the toolbar, gaps and label scale alone.
        // Reserve search space before growing so opening results never shrinks keys.
        let percent = min(150, max(75, heightPercent ?? (heightStyle == .taller ? 120 : 100)))
        let extra = max(0, standardHeight - fixedHeight) * CGFloat(percent - 100) / 100
        let heightLimit = availableHeight * (isPad ? 0.55 : 0.70)
        let room = max(0, heightLimit - Self.topInset - searchGrowth - standardHeight)
        let minimumHeight = min(standardHeight, fixedHeight + 22 * rows)
        typingHeight = max(minimumHeight, standardHeight + min(extra, compact ? 0 : room))
        // Only spend spare height on color around the keys, even when emoji results open.
        let searchPanel: CGFloat = compact ? Self.compactEmojiSearchResultsHeight : Self.emojiSearchResultsHeight
        let spare = max(0, heightLimit - Self.topInset - typingHeight - (searchPanel - Self.toolbarHeight))
        verticalThemeInset = min(theme.extraVerticalInset, floor(spare / 2))
        letterKeyHeight = LetterRows(language, numberRow: numberRow).letterHeight(in: typingHeight - nonKeyHeight)
        keyScale = 1 + 0.3 * growth

        // Respect the typing preferences even if a short window caps Taller.
        let reviewHeight: CGFloat = 345
        let extraReadingSpace = reviewHeight - (Self.topInset + typingHeight + 2 * verticalThemeInset)
        let canExpand = percent <= 100 && !numberRow && !compact && availableHeight > width
        translationGrowth = canExpand && reviewHeight <= heightLimit && extraReadingSpace >= 30 ? extraReadingSpace : 0
    }
}

enum Language: String {
    case burmese = "my", english = "en"
    var title: String { self == .burmese ? "မြန်မာ" : "English" }
}
