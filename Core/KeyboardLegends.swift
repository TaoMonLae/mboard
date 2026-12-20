import Foundation

struct LetterKey {
    let text: String
    let alternatives: [String]
    var defaultIndex = 0
    var singleRowHold = false
    // The smiley is an action, so keep its slide shortcut out of double-tap alternates.
    var emojiSlide: String? { text == "ꩻ" ? "၊" : nil }
    // Keep the original Gboard rows nearest the key when adding more choices.
    var originalHoldGrid: (columns: Int, count: Int)?

    init(_ text: String, alternatives: [String] = [], defaultIndex: Int = 0) {
        self.text = text
        self.alternatives = alternatives
        self.defaultIndex = defaultIndex
    }

    static func label(for value: String) -> String {
        if value == "ရ်္" { return value + "◌" }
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
    static let topHolds = [["ဍ္ဎ"], ["ွ", "ကျပ်"], ["ဋ္ဌ"], ["ုံး"], ["ေါ"], ["ဩ"], ["ၒ"], ["ၔ"], ["ၐ"], []]

    // With Number Row enabled, Shift preserves the currency and kinzi shortcuts.
    static let topShift = ["ဍ္ဎ", "ကျပ်", "ဋ္ဌ", "င်္", "ေါ", "ဩ", "ၒ", "ၔ", "ၐ", "၏"]

    // Slide choices follow the default alternate. Keep the order in sync with Android Layouts.
    private static let additionalBurmeseHolds: [String: [String]] = [
        "ဈ": ["ဍ္ဍ"],
        "ဋ": ["ဋ္ဋ"],
        "ုံ": ["ိံ"],
        "ော": ["ော်", "ေါ်", "ော့", "ေါ့"],
        "ရ": ["ၓ", "ၖ", "ၗ", "ရ်္", "ၑ"],
        "ဂ": ["ဂ္ဂ", "ဂ္ဃ"],
        "ဟ": ["ဟ္မ", "ဟ္ဝ"],
        "ဆ": ["ဍ္ဍ", "ဍ္ဎ"],
        "တ": ["တ္တ", "တ္ထ"],
        "န": ["န္တ", "န္တွ", "န္ထ", "န္ဒ", "န္ဓ", "န္န"],
        "မ": ["မ္ပ", "မ္ဖ", "မ္ဗ", "မ္ဘ", "မ္မ"],
        "ပ": ["ပ္ပ", "ပ္ဖ"],
        "က": ["က္က", "က္ခ", "က္လ"],
        "င": ["င်္", "င်္က", "င်္ခ", "င်္ဂ", "င်္ဃ"],
        "သ": ["သ္တ", "သ္န", "သ္မ"],
        "စ": ["စ္စ", "စ္ဆ", "ဏ္ဋ", "ဏ္ဌ", "ဏ္ဍ", "ဏ္ဏ"],
        "ေ": ["ဗ္ဗ", "ဗ္ဘ"],
        "ျ": ["ျွ", "ျှ", "ွှ"],
        "ိ": ["ို", "ို့", "ိုး", "ိုင်", "ိုက်", "ိံ"],
        "်": ["က်", "င်", "စ်", "ည်", "တ်", "န်", "ပ်", "မ်", "ယ်"],
        "ါ": ["ါ်", "ဲ့"],
        "့": ["င့်", "ည့်", "န့်", "မ့်"],
        "ြ": ["ြွ", "ြှ", "ြီ", "ြီး"],
        "ု": ["ဒ္ဒ", "ဒ္ဓ", "ဒ္မ"],
        "ူ": ["ူး", "ူ့"],
        "း": ["င်း", "ည်း", "ဉ်း", "န်း", "မ်း"],
        "ဖ": ["ဇ္ဇ", "ဇ္ဈ"],
        "လ": ["လ္လ", "က္လ", "ၔ", "ၕ", "ၘ", "ၙ"],
        "ည": ["ဉ္စ", "ဉ္ဆ", "ဉ္ဇ", "ဉ္ဈ"],
        "ယ": ["ၐ"]
    ]

    // Filter only the slide choices. Shift and brief holds keep their existing positions.
    private static let everydayBurmeseHolds = additionalBurmeseHolds.mapValues { values in
        values.filter { !paliSanskritOnly.contains($0) }
    }
    private static let paliSanskritOnly: Set<String> = [
        "ဍ္ဍ", "ဍ္ဎ", "ဋ္ဋ", "ိံ", "ဟ္ဝ", "န္တွ", "န္ထ", "မ္ဖ", "က္လ", "သ္တ", "သ္န", "သ္မ",
        "ဏ္ဋ", "ဒ္မ", "ဉ္ဆ", "ဉ္ဈ", "ၓ", "ၖ", "ၗ", "ရ်္", "ၑ", "ၔ", "ၕ", "ၘ", "ၙ", "ၐ"
    ]

    static let period = LetterKey(".", alternatives: ["&", "%", "+", "\"", "-", ":", "'", "@", ";", "/", "(", ")", "#", "!", ",", "?"], defaultIndex: 14)
    static let burmesePeriod: LetterKey = {
        // Extend left from the trailing key: period stays over the finger,
        // with comma immediately beside it and the less frequent choices farther away.
        var key = LetterKey("။", alternatives: [";", ":", "!", "?", ",", "."], defaultIndex: 5)
        key.originalHoldGrid = (6, 6)
        return key
    }()
    // The lower-right cell is the default. Dotted circles are supplied only by label(for:).
    private static let paOTone = LetterKey("ႏ", alternatives: [";", ":", "!", "?", ",", ".", "၊", "။"],
                                          defaultIndex: 7)

    static func burmesePunctuation(shift: Bool, paO: Bool) -> (leading: String, trailing: LetterKey) {
        paO && !shift ? ("ꩻ", paOTone) : ("၊", burmesePeriod)
    }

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

    static func letters(_ language: Language, shift: Bool, numberRow: Bool = false,
                        paliSanskrit: Bool = false) -> [[LetterKey]] {
        if language == .english { return shift ? englishUppercase : englishLowercase }
        let holds = paliSanskrit ? additionalBurmeseHolds : everydayBurmeseHolds
        return base.enumerated().map { row, letters in
            letters.enumerated().map { col, letter in
                if shift {
                    if row == 0 && numberRow { return LetterKey(topShift[col]) }
                    return LetterKey(shifted[row][col])
                }
                let existing = row == 0 ? topHolds[col] : [shifted[row][col]]
                var choices = existing + (holds[letter] ?? [])
                if row == 0 && !numberRow { choices.append(shifted[0][col]) }
                var key = LetterKey(letter, alternatives: choices)
                key.singleRowHold = row == 0
                // A fourth column shifts the original stacks left at the right edge.
                // Keep their horizontal gestures and put the extra choice above.
                if letter == "က" { key.originalHoldGrid = (3, 3) }
                return key
            }
        }
    }

    static func symbols(_ language: Language, second: Bool) -> [[LetterKey]] {
        var rows = second ? ["~`±•√π÷×§∆", "£¢€¥^°=≠…—", "%©®™✓\\|"]
                          : [language == .burmese ? "၁၂၃၄၅၆၇၈၉၀" : "1234567890", "@#$_&-+()/", "*\"':;!?"]
        if !second { rows.insert("=%<>[]{}", at: 2) }
        return rows.map { $0.map { LetterKey(String($0)) } }
    }

    // Delete completes the last row in the keyboard view.
    static func numpad(myanmar: Bool) -> [[LetterKey]] {
        let digits = myanmar ? shifted[0] : "1234567890".map { String($0) }
        let zero = digits[9]
        return [
            [LetterKey("+")] + digits[0...2].map { LetterKey($0) } +
                [LetterKey("ကျပ်", alternatives: ["Ks", "MMK", "$", "฿"])],
            [LetterKey("-")] + digits[3...5].map { LetterKey($0) } + [LetterKey(",")],
            [LetterKey("×")] + digits[6...8].map { LetterKey($0) } + [LetterKey("=")],
            [LetterKey("÷"), LetterKey(zero + zero, alternatives: [zero + zero + zero]),
             LetterKey(zero), LetterKey(".")]
        ]
    }
}
