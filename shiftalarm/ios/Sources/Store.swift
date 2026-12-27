import SwiftUI

struct Day: Codable {
    var kind: Kind
    var code: String?
    var shape: String?
}

struct Saved: Codable {
    var days: [String: Day] = [:]          // key "yyyy-MM-dd"
    var times: [Int: Int] = [:]            // Kind.rawValue : minutes after midnight
    var interval = 10                      // minutes, 0 = single alarm
    var awake: String? = nil
    var language: String? = nil            // "en", "ru" or nil for the phone's
    var soundFile: String? = nil           // file in Library/Sounds
    var soundName: String? = nil
    var learned: [String: String] = [:]    // shape : code
}

@MainActor
final class Store: ObservableObject {
    static let shared = Store()

    @Published var data: Saved {
        didSet {
            if let encoded = try? JSONEncoder().encode(data) {
                UserDefaults.standard.set(encoded, forKey: "data")
            }
        }
    }

    private init() {
        if let raw = UserDefaults.standard.data(forKey: "data"),
           let decoded = try? JSONDecoder().decode(Saved.self, from: raw) {
            data = decoded
        } else {
            data = Saved()
        }
    }

    nonisolated static let calendar = Calendar(identifier: .gregorian)

    nonisolated static func key(_ date: Date) -> String {
        let c = calendar.dateComponents([.year, .month, .day], from: date)
        return String(format: "%04d-%02d-%02d", c.year ?? 0, c.month ?? 0, c.day ?? 0)
    }

    nonisolated static func date(_ key: String) -> Date? {
        let p = key.split(separator: "-").compactMap { Int($0) }
        if p.count != 3 { return nil }
        return calendar.date(from: DateComponents(year: p[0], month: p[1], day: p[2]))
    }

    nonisolated static func monthStart(_ date: Date) -> Date {
        calendar.date(from: calendar.dateComponents([.year, .month], from: date)) ?? date
    }

    nonisolated static func monthLength(_ date: Date) -> Int {
        calendar.range(of: .day, in: .month, for: date)?.count ?? 30
    }

    var russian: Bool {
        (data.language ?? Locale.preferredLanguages.first ?? "en").hasPrefix("ru")
    }

    var locale: Locale { Locale(identifier: russian ? "ru_RU" : "en_US") }

    /// The text in the chosen language.
    func t(_ english: String, _ russianText: String) -> String {
        russian ? russianText : english
    }

    func label(_ kind: Kind) -> String {
        switch kind {
        case .off: return t("Day off", "Выходной")
        case .green: return t("Green shift", "Зелёная смена")
        case .orange: return t("Orange shift", "Оранжевая смена")
        case .blue: return t("Blue shift", "Синяя смена")
        case .day: return t("Day shift", "Дневная смена")
        case .night: return t("Night shift", "Ночная смена")
        }
    }

    func format(_ date: Date, _ pattern: String) -> String {
        let f = DateFormatter()
        f.locale = locale
        f.dateFormat = pattern
        return f.string(from: date)
    }

    nonisolated static func clock(_ minutes: Int) -> String {
        String(format: "%02d:%02d", minutes / 60, minutes % 60)
    }
}

extension Color {
    init(hex: UInt32) {
        self.init(.sRGB, red: Double((hex >> 16) & 255) / 255,
                  green: Double((hex >> 8) & 255) / 255, blue: Double(hex & 255) / 255, opacity: 1)
    }

    static let appBackground = Color(hex: 0x121316)
    static let surface = Color(hex: 0x1E2025)
    static let raised = Color(hex: 0x2B2E35)
    static let accentBlue = Color(hex: 0xA8C7FA)
    static let onAccent = Color(hex: 0x0A305F)
}

extension Kind {
    /// The letter shown on the calendar for the Д/Н schedule.
    var letter: String? {
        switch self {
        case .day: return "Д"
        case .night: return "Н"
        default: return nil
        }
    }

    var color: Color {
        switch self {
        case .off: return .surface
        case .green: return Color(hex: 0x92D050)
        case .orange: return Color(hex: 0xFFC000)
        case .blue: return Color(hex: 0x8EA9DB)
        case .day: return Color(hex: 0xFFE082)
        case .night: return Color(hex: 0x8496B0)
        }
    }
}
