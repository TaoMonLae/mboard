import Foundation

/// Opt-in Myanmar-script keyboards. Burmese still owns the default layout.
enum RegionalLanguage: String, CaseIterable, Sendable {
    case shan = "shn", mon = "mnw", karen = "ksw"

    var title: String {
        switch self {
        case .shan: return "တႆး"
        case .mon: return "မန်"
        case .karen: return "ကညီ"
        }
    }

    var name: String {
        switch self {
        case .shan: return "Shan"
        case .mon: return "Mon"
        case .karen: return "S’gaw Karen"
        }
    }

    var preference: String {
        switch self {
        case .shan: return "ရှမ်း · တႆး"
        case .mon: return "မွန် · မန်"
        case .karen: return "စကောကရင် · ကညီ"
        }
    }

    private struct Map {
        let base: [String]
        let shift: [String]
        let extra: [String: String]
    }

    private var keys: Map {
        switch self {
        case .shan:
            return Map(base: [
                "ၸ တ ၼ မ ဢ ပ ၵ င ဝ ႁ",
                "ေ ႄ ိ ် ွ ႉ ႇ ု ူ ႈ",
                "ၽ ထ ၶ လ ယ ၺ ၢ"
            ], shift: [
                "ꩡ ၻ ꧣ ႞ ြ ၿ ၷ ရ သ ႀ",
                "ဵ ႅ ီ ႂ် ႂ ့ ႆ ံ ႊ း",
                "ꧤ ꩪ ꧠ ꩮ ျ ၾ ႃ"
            ], extra: [
                "ၸ": "ၹ",
                "ၺ": "႟",
                "်": "င် တ် ၼ် ပ် မ် ၵ်",
                "ိ": "ိူ",
                "ု": "ုင်",
                "ၢ": "ၢင် ၢႆ",
                "ႄ": "ႄႇ"
            ])
        case .mon:
            return Map(base: [
                "က ခ စ ဆ ဌ ဍ ဏ တ ထ ပ",
                "ဖ သ ၜ ဠ အ ဣ ဥ ဨ ံ ်",
                "ှ ွ ၠ ြ ာ ါ ိ ီ း ္",
                "ျ ၞ ၟ ဴ ဳ ု ေ ဲ"
            ], shift: [
                "မ ၚ ဇ ၛ ဎ ဒ ဓ ရ ၝ လ",
                "ဂ ယ န ဗ ဟ ည ဃ ဘ ဵ ့",
                "ှ ွ ၠ ြ ာ ါ ိ ီ း ္",
                "ျ ၞ ၟ ဴ ဳ ူ ေ ဲ"
            ], extra: [
                "က": "က္က က္ခ",
                "ခ": "ၚ် ၚ်္",
                "စ": "ဈ",
                "ဌ": "ဋ",
                "တ": "တ္တ တ္ထ",
                "ပ": "ပ္ပ",
                "ဖ": "င",
                "ွ": "ဝ",
                "သ": "ဿ",
                "ၜ": "ဉ",
                "အ": "ဤ ဧ ဩ ဪ",
                "ဥ": "ဦ",
                "ေ": "ော ေါ ေဲ",
                "ိ": "ို",
                "ု": "ုံ",
                "်": "က် ၚ် န် မ် တ် ပ်",
                "္": "္ၚ ္တ ္က"
            ])
        case .karen:
            return Map(base: [
                "ပ န ယ မ က ါ ၢ ီ လဲၣ် ဧါ",
                "တ ခ ဆ လ ိ ု ူ ဲ မ့ၢ် လီၤ",
                "အ ဂ ၢ် ၣ် ၤ း စ"
            ], shift: [
                "ဒ် ဃ င ၡ ည ဒ ဖ မ် မး ်",
                "ဟ ရ ဧ ာ် ံ ့ ျ ှ ၣ ာ",
                "ဘ သ ထ ဝ ၠ ွ ြ"
            ], extra: [
                "တ": "တၢ်",
                "ပ": "ပှၤ",
                "က": "ကညီ",
                "အ": "အိၣ်",
                "လ": "လၢ",
                "န": "န့ၣ်",
                "မ": "မ့ၢ်",
                "ၢ": "ၢ်",
                "ဂ": "ဂ့ၤ",
                "စ": "စံး",
                "ခ": "ခါ"
            ])
        }
    }

    var digits: String { self == .shan ? "႑႒႓႔႕႖႗႘႙႐" : "၁၂၃၄၅၆၇၈၉၀" }

    func rows(shift: Bool, numberRow: Bool) -> [[LetterKey]] {
        let map = keys
        let numbers = digits.map(String.init)
        // Spaces followed by combining signs are part of the same Swift Character.
        func split(_ row: String) -> [String] {
            row.unicodeScalars.split(separator: " ").map(String.init)
        }
        return map.base.enumerated().map { row, line in
            let upper = split(map.shift[row])
            return split(line).enumerated().map { col, key in
                let alternate = upper[col]
                if shift { return LetterKey(alternate) }
                var choices = key == alternate ? [] : [alternate]
                choices += map.extra[key].map(split) ?? []
                if row == 0 && !numberRow { choices.append(numbers[col]) }
                var letter = LetterKey(key, alternatives: choices)
                letter.singleRowHold = row == 0
                return letter
            }
        }
    }

    static func isBase(_ scalar: Unicode.Scalar) -> Bool {
        switch scalar.value {
        case 0x1000...0x102A, 0x103F, 0x105A...0x105D, 0x1061, 0x1075...0x1081,
             0xA9E0...0xA9E4, 0xAA60...0xAA6F: return true
        default: return false
        }
    }

    static func isLetterOrMark(_ scalar: Unicode.Scalar) -> Bool {
        isBase(scalar) || (0x102B...0x103E).contains(scalar.value) ||
            (0x105E...0x1064).contains(scalar.value) || (0x1082...0x108A).contains(scalar.value)
    }

    // Keep a pretyped vowel with its base, including a stack typed after it.
    // All other combinations preserve literal language-specific mark sequences.
    private var prebase: String.UnicodeScalarView { (self == .shan ? "ေႄ" : "ေ").unicodeScalars }

    // A tone, asat or virama can extend text committed by a suggestion or host.
    // Only an explicitly pretyped vowel or medial ra belongs on the next base.
    private func waitsForBase(_ text: String) -> Bool {
        guard let first = text.unicodeScalars.first, first == "ြ" || prebase.contains(first) else { return false }
        return !text.unicodeScalars.contains(where: Self.isBase)
    }

    func boundary(_ text: String, _ key: String) -> Bool {
        let scalars = text.unicodeScalars
        guard !scalars.isEmpty else { return false }
        if scalars.count >= 64 { return true }
        guard let first = key.unicodeScalars.first, Self.isBase(first) else { return false }
        if scalars.last == "္" || (scalars.last.map(prebase.contains) == true && scalars.dropLast().last == "္") {
            return false
        }
        return !waitsForBase(text)
    }

    func append(_ key: String, to text: String) -> String {
        var result = text
        for scalar in key.unicodeScalars {
            let base = Self.isBase(scalar)
            let medial = "ျြွှၞၟၠႂ".unicodeScalars.contains(scalar)
            if base && waitsForBase(result) {
                result = String(scalar) + result
            } else if let vowel = result.unicodeScalars.last, prebase.contains(vowel),
                      medial || scalar == "္" || (base && result.unicodeScalars.dropLast().last == "္") {
                result.unicodeScalars.removeLast()
                result.unicodeScalars.append(scalar)
                result.unicodeScalars.append(vowel)
            } else {
                result.unicodeScalars.append(scalar)
            }
        }
        return result
    }
}
