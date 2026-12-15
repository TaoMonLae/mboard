import Foundation

struct LetterKey {
    let text: String
    let alternatives: [String]
    var defaultIndex = 0
    // Keep the original Gboard rows nearest the key when adding more choices.
    var originalHoldGrid: (columns: Int, count: Int)?

    init(_ text: String, alternatives: [String] = [], defaultIndex: Int = 0) {
        self.text = text
        self.alternatives = alternatives
        self.defaultIndex = defaultIndex
    }

    static func label(for value: String) -> String {
        guard let first = value.unicodeScalars.first,
              CharacterSet.nonBaseCharacters.contains(first) else { return value }
        return "◌" + value
    }
}

enum EnglishFieldLayout {
    case text, email, url, social, numbers, decimal

    var letterPunctuation: (leading: String, trailing: LetterKey) {
        switch self {
        case .email: return ("@", KeyboardLayout.period)
        case .url: return ("/", KeyboardLayout.period)
        case .social: return ("@", LetterKey("#"))
        case .text, .numbers, .decimal: return (",", KeyboardLayout.period)
        }
    }

    var usesSentenceShortcuts: Bool {
        switch self {
        case .email, .url, .numbers, .decimal: return false
        case .text, .social: return true
        }
    }

    var startsOnSymbols: Bool { self == .numbers || self == .decimal }

    func firstSymbolPunctuation(locale: Locale) -> (leading: String, trailing: LetterKey) {
        let separator = self == .decimal ? (locale.decimalSeparator ?? ".") : "."
        return (separator == "," ? "." : ",", LetterKey(separator))
    }
}

enum KeyboardLayout {
    // Parallel rows follow the observed Android layout, including multi-scalar keys.
    static let base = [
        ["ဈ", "ဝ", "ဋ", "ုံ", "ော", "ဪ", "ရ", "ဂ", "ဟ", "၏"],
        ["ဆ", "တ", "န", "မ", "အ", "ပ", "က", "င", "သ", "စ"],
        ["ေ", "ျ", "ိ", "်", "ါ", "့", "ြ", "ု", "ူ", "း"],
        ["ဖ", "ထ", "ခ", "လ", "ဘ", "ည", "ာ", "ယ"]
    ]
    static let shifted = [
        ["၁", "၂", "၃", "၄", "၅", "၆", "၇", "၈", "၉", "၀"],
        ["ဍ", "ဏ္ဍ", "ဣ", "၎င်း", "ဤ", "၌", "ဥ", "၍", "ဿ", "ဏ"],
        ["ဗ", "ှ", "ီ", "္", "ွ", "ံ", "ဲ", "ဒ", "ဓ", "ဏ္ဌ"],
        ["ဇ", "ဌ", "ဃ", "ဠ", "ဎ", "ဉ", "ဦ", "ဧ"]
    ]
    // Non-numeric choices on the Gboard top row, in keyboard order.
    static let topHolds = [["ဍ္ဎ"], ["ကျပ်"], ["ဋ္ဌ"], ["င်္"], ["ေါ"], ["ဩ"], ["ၒ"], ["ၔ"], ["ၐ"], []]

    // iOS Burmese stack shortcuts, grouped on the corresponding Gboard key.
    // Append only choices that the existing menu doesn't already offer.
    private static let additionalBurmeseHolds: [String: [String]] = [
        "ဈ": ["ဍ္ဍ"], "ဋ": ["ဋ္ဋ"], "ဂ": ["ဂ္ဂ", "ဂ္ဃ"],
        "ဆ": ["ဍ္ဍ", "ဍ္ဎ"], "တ": ["တ္တ", "တ္ထ"],
        "န": ["န္တ", "န္ထ", "န္ဒ", "န္ဓ", "န္န"],
        "မ": ["မ္ပ", "မ္ဗ", "မ္ဘ", "မ္မ"], "ပ": ["ပ္ပ", "ပ္ဖ"],
        "က": ["က္က", "က္ခ"], "င": ["င်္"],
        "စ": ["စ္စ", "စ္ဆ", "ဏ္ဋ", "ဏ္ဍ", "ဏ္ဌ", "ဏ္ဎ", "ဏ္ဏ"],
        "ေ": ["ဗ္ဗ", "ဗ္ဘ"], "ု": ["ဒ္ဒ", "ဒ္ဓ"],
        "ဖ": ["ဇ္ဇ", "ဇ္ဈ"], "လ": ["လ္လ"], "ည": ["ဉ္စ", "ဉ္ဆ", "ဉ္ဇ", "ဉ္ဈ"]
    ]

    static let period = LetterKey(".", alternatives: ["&", "%", "+", "\"", "-", ":", "'", "@", ";", "/", "(", ")", "#", "!", ",", "?"], defaultIndex: 14)
    static let burmesePeriod: LetterKey = {
        // Extend left from the trailing key: period stays over the finger,
        // with comma immediately beside it and the less frequent choices farther away.
        var key = LetterKey("။", alternatives: [";", ":", "!", "?", ",", "."], defaultIndex: 5)
        key.originalHoldGrid = (6, 6)
        return key
    }()
    // English letter variants from the iOS 27.2 simulator's Keyboard-en.plist.
    // Keep the captured Gboard accents first on A and E.
    private static let englishAccents: [Character: String] = [
        "a": "æãåāàáâäǎăą", "c": "çćčċ", "d": "ďð", "e": "ēêëèéěẽėę",
        "g": "ğġ", "h": "ħ", "i": "ìíîïǐĩīıį", "k": "ķ", "l": "łļľ",
        "n": "ñńņň", "o": "òóôöǒœøõōő", "r": "ř", "s": "ßşșśš",
        "t": "țťþ", "u": "ùúûüǔũūűůų", "w": "ŵ", "y": "ýŷÿ", "z": "źžż"
    ]

    static func numberKeys(_ language: Language, punctuation: Bool) -> [LetterKey] {
        if punctuation { return "!@#$%^&*()".map { LetterKey(String($0)) } }
        if language == .burmese {
            return zip(shifted[0], "1234567890").map { myanmar, ascii in
                LetterKey(myanmar, alternatives: [String(ascii)])
            }
        }
        return "1234567890".map { LetterKey(String($0)) }
    }

    private static func englishKey(_ char: Character, shift: Bool) -> LetterKey {
        var choices = (englishAccents[char] ?? "").map(String.init)
        let index: Int
        switch char {
        case "a": index = choices.firstIndex(of: "à") ?? 0
        case "e": index = choices.firstIndex(of: "é") ?? 0
        default: index = 0
        }
        if shift {
            choices = choices.map {
                switch $0 {
                case "ß": return "ẞ"
                case "ı": return "İ"
                default: return $0.uppercased()
                }
            }
        }
        var key = LetterKey(shift ? char.uppercased() : String(char), alternatives: choices,
                            defaultIndex: index)
        if char == "a" { key.originalHoldGrid = (4, 8) }
        return key
    }

    private static let englishLowercase = englishRows(shift: false)
    private static let englishUppercase = englishRows(shift: true)

    private static func englishRows(shift: Bool) -> [[LetterKey]] {
        ["qwertyuiop", "asdfghjkl", "zxcvbnm"].map { row in
            row.map { englishKey($0, shift: shift) }
        }
    }

    static func letters(_ language: Language, shift: Bool, numberRow: Bool = false) -> [[LetterKey]] {
        if language == .english { return shift ? englishUppercase : englishLowercase }
        return base.enumerated().map { row, letters in
            letters.enumerated().map { col, letter in
                if shift {
                    // Dedicated digits free the top character row for its
                    // default hold results. A key without an alternate stays put.
                    if row == 0 && numberRow { return LetterKey(topHolds[col].first ?? letter) }
                    return LetterKey(shifted[row][col])
                }
                let existing = row == 0 ? topHolds[col] : [shifted[row][col]]
                let additions = additionalBurmeseHolds[letter] ?? []
                return LetterKey(letter, alternatives: existing + additions)
            }
        }
    }

    static func symbols(_ language: Language, second: Bool) -> [[LetterKey]] {
        var rows = second ? ["~`±•√π÷×§∆", "£¢€¥^°=≠…—", "%©®™✓[]"]
                          : [language == .burmese ? "၁၂၃၄၅၆၇၈၉၀" : "1234567890", "@#$_&-+()/", "*\"':;!?"]
        if !second { rows.insert("=%<>[]{}\\|", at: 2) }
        return rows.map { $0.map { LetterKey(String($0)) } }
    }
}
