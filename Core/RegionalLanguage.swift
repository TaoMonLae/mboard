import Foundation

/// Opt-in Myanmar-script keyboards. Burmese still owns the default layout.
enum RegionalLanguage: String, CaseIterable, Sendable {
    case shan = "shn", mon = "mnw", karen = "ksw"
    case easternPwo = "kjp", westernPwo = "pwo"

    var hasDictionary: Bool { self != .easternPwo && self != .westernPwo }
    var fourRows: Bool { self == .mon || self == .easternPwo }

    var title: String {
        switch self {
        case .shan: return "တႆး"
        case .mon: return "မန်"
        case .karen: return "ကညီ"
        case .easternPwo: return "အရှေ့ပိုး"
        case .westernPwo: return "အနောက်ပိုး"
        }
    }

    var name: String {
        switch self {
        case .shan: return "Shan"
        case .mon: return "Mon"
        case .karen: return "S’gaw Karen"
        case .easternPwo: return "Eastern Pwo Karen"
        case .westernPwo: return "Western Pwo Karen"
        }
    }

    var preference: String {
        switch self {
        case .shan: return "ရှမ်း · တႆး"
        case .mon: return "မွန် · မန်"
        case .karen: return "စကောကရင် · ကညီ"
        case .easternPwo: return "အရှေ့ပိုးကရင် · ဖၠုံ"
        case .westernPwo: return "အနောက်ပိုးကရင် · ဖျိၩ့"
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
                "ဍ ဝ ၜ ံ ဲ ဒ ရ ဂ ဟ ္",
                "ဆ တ န မ အ ပ က ၚ သ စ",
                "ေ ျ ိ ် ါ ဴ ြ ု ူ း",
                "ဖ ထ ခ လ ဘ ည ာ ယ"
            ], shift: [
                "ဎ ွ ၝ ့ ဵ ဓ ရ ဃ ဨ ္ၚ",
                "ၛ ဝ ဣ ၟ ဳ ၠ ဥ င ဿ ဏ",
                "ဗ ှ ီ ္ ါ ံ ဲ ဒ ူ ဂ",
                "ဇ ဌ ခ ဠ ၜ ဉ ၞ ဋ"
            ], extra: [
                "ၜ": "ဉ",
                "္": "္တ ္က",
                "တ": "တ္တ တ္ထ",
                "အ": "ဤ ဧ ဩ ဪ",
                "ပ": "ပ္ပ",
                "က": "ဦ က္က က္ခ",
                "ၚ": "ၚ် ၚ်္",
                "စ": "ဈ",
                "ေ": "ော ေါ ေဲ",
                "ိ": "ို",
                "်": "က် ၚ် န် မ် တ် ပ်",
                "ါ": "ွ",
                "ု": "ုံ",
                "ဖ": "င",
                "ခ": "ၚ် ၚ်္"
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
        // Eastern Pwo Karen Unicode Team positions adapted to ten columns. See PwoKeyboards.txt.
        case .easternPwo:
            return Map(base: [
                "ဍ ဝ ဏ ရ ၜ ဟ ္ ႋ ၯ ၰ",
                "ဆ တ န မ အ ပ က င သ စ",
                "ေ ျ ိ ် ါ ့ ြ ု ူ း",
                "ဖ ထ ခ လ ဘ ည ာ ယ"
            ], shift: [
                "ဎ ဠ ဋ ရ ္ၜ ဟ ္တ ႋ ၮ ၰ",
                "ဈ တ ၞ ၟ အ ါဲ ဥ ၚ ဴ စ",
                "ဗ ှ ီ ္ ွ ံ ဲ ဒ ဓ ဂ",
                "ဇ ဌ ဃ ၠ ယှ ဉ ာ ယ"
            ], extra: [
                "္": "္က ္ၚ ္စ ္ဍ",
                "ေ": "ော ေါ ေဲ",
                "ိ": "ို",
                "ု": "ုံ"
            ])
        // Western Pwo keeps the mobile consonant rows and puts compound tones on holds.
        case .westernPwo:
            return Map(base: [
                "ဆ တ န မ အ ပ က င ၥ စ",
                "ၪ ၩ ီ ၫ ါ ့ ဲ ု ဒ ၧ",
                "ဖ ထ ခ လ ဘ ယ ၭ"
            ], shift: [
                "ၡ ဝ န မ အ ပ က ဧ ဟ ဏ",
                "ျ ှ ိ ၠ ွ ံ ြ ူ ဂ း",
                "ဇ ၦ ဎ ၨ ၬ ရ ည"
            ], extra: [
                "ၪ": "ၪ့",
                "ၩ": "ၩ့",
                "ၫ": "ၫ့"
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
        case 0x1000...0x102A, 0x103F, 0x105A...0x105D, 0x1061, 0x1065...0x1066, 0x106E...0x1070,
             0x1075...0x1081,
             0xA9E0...0xA9E4, 0xAA60...0xAA6F: return true
        default: return false
        }
    }

    static func isLetterOrMark(_ scalar: Unicode.Scalar) -> Bool {
        isBase(scalar) || (0x102B...0x103E).contains(scalar.value) ||
            (0x105E...0x106D).contains(scalar.value) || (0x1082...0x108B).contains(scalar.value)
    }

    // Keep a pretyped vowel with its base, including a stack typed after it.
    // All other combinations preserve literal language-specific mark sequences.
    private var prebase: String.UnicodeScalarView { (self == .shan ? "ေႄ" : "ေ").unicodeScalars }

    // ော, ေါ and ေဲ each travel as a unit, whether tapped or picked from a hold.
    private func vowelLength(_ text: String.UnicodeScalarView) -> Int {
        guard let last = text.last else { return 0 }
        if prebase.contains(last) { return 1 }
        if self == .easternPwo || self == .mon,
           "ာါဲ".unicodeScalars.contains(last), text.dropLast().last == "ေ" { return 2 }
        return 0
    }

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
        if scalars.dropLast(vowelLength(scalars)).last == "္" { return false }
        return !waitsForBase(text)
    }

    func append(_ key: String, to text: String) -> String {
        var result = text
        for scalar in key.unicodeScalars {
            let base = Self.isBase(scalar)
            let medial = "ျြွှၞၟၠႂ".unicodeScalars.contains(scalar)
            let length = vowelLength(result.unicodeScalars)
            // Keep a pretyped vowel after the whole Mon kinzi, whether typed
            // one mark at a time or with the ၚ်္ shortcut.
            if self == .mon, scalar == "္", result.unicodeScalars.last == "်",
               result.unicodeScalars.starts(with: "ၚေ".unicodeScalars),
               vowelLength(String(result.unicodeScalars.dropLast()).unicodeScalars) == result.unicodeScalars.count - 2 {
                result = "ၚ်္" + String(result.unicodeScalars.dropFirst().dropLast())
            } else if base && waitsForBase(result) {
                result = String(scalar) + result
            } else if length > 0,
                      medial || scalar == "္" || (base && result.unicodeScalars.dropLast(length).last == "္") {
                let start = result.unicodeScalars.index(result.endIndex, offsetBy: -length)
                result.unicodeScalars.insert(scalar, at: start)
            } else {
                result.unicodeScalars.append(scalar)
            }
        }
        return result
    }
}
