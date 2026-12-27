import ActivityKit
import AlarmKit
import AppIntents
import SwiftUI
import UserNotifications

struct ShiftMetadata: AlarmMetadata {}

/// Pressing Stop on an alarm also tops up the alarms that are waiting.
struct StopShiftIntent: LiveActivityIntent {
    static var title: LocalizedStringResource = "Stop"

    func perform() async throws -> some IntentResult {
        await Scheduler.shared.reschedule()
        return .result()
    }
}

struct AwakeIntent: LiveActivityIntent {
    static var title: LocalizedStringResource = "I'm awake"

    @Parameter(title: "alarmID")
    var alarmID: String

    init() { alarmID = "" }
    init(alarmID: UUID) { self.alarmID = alarmID.uuidString }

    func perform() async throws -> some IntentResult {
        if let id = UUID(uuidString: alarmID) {
            try? AlarmManager.shared.stop(id: id)
        }
        await Scheduler.shared.awake()
        return .result()
    }
}

/// Keeps the system alarms in step with the calendar.
@MainActor
final class Scheduler: ObservableObject {
    static let shared = Scheduler()

    /// iOS limits how many alarms an app may hold; Apple does not say how many.
    private let limit = 60
    /// The nearest shift days get the whole series, later ones only the first alarm,
    /// so alarms keep ringing for weeks even if the app is not opened.
    private let fullDays = 3
    private var running: Task<Void, Never>?

    @Published var blocked = false
    @Published var coveredUntil: Date?

    private var store: Store { Store.shared }

    /// The alarm times of a day, in order.
    func times(_ date: Date) -> [Date] {
        guard let day = store.data.days[Store.key(date)], day.kind != .off,
              let first = store.data.times[day.kind.rawValue] else { return [] }
        let step = store.data.interval
        let last = step == 0 ? first : min(first + 120, 24 * 60 - 1)
        var out: [Date] = []
        var m = first
        while m <= last {
            if let at = Store.calendar.date(bySettingHour: m / 60, minute: m % 60, second: 0, of: date) {
                out.append(at)
            }
            m += max(step, 1)
        }
        return out
    }

    var remainingToday: Int {
        times(Date()).filter { $0 > Date() }.count
    }

    var awakeToday: Bool { store.data.awake == Store.key(Date()) }

    func awake() async {
        store.data.awake = Store.key(Date())
        await reschedule()
    }

    func undoAwake() async {
        store.data.awake = nil
        await reschedule()
    }

    /// Runs one rescheduling at a time.
    func reschedule() async {
        let previous = running
        let task = Task {
            await previous?.value
            await self.run()
        }
        running = task
        await task.value
    }

    private func authorized() async -> Bool {
        let manager = AlarmManager.shared
        if manager.authorizationState == .notDetermined {
            _ = try? await manager.requestAuthorization()
        }
        return manager.authorizationState == .authorized
    }

    private func run() async {
        blocked = !(await authorized())
        if blocked { return }
        let test = UserDefaults.standard.string(forKey: "testAlarm")
        for alarm in (try? AlarmManager.shared.alarms) ?? [] {
            // Leave a ringing alarm and a pending test alone.
            if alarm.state == .alerting || alarm.id.uuidString == test { continue }
            try? AlarmManager.shared.cancel(id: alarm.id)
        }

        let now = Date()
        var series: [Date] = [], firsts: [Date] = []
        var shiftDays = 0
        for key in store.data.days.keys.sorted() where key != store.data.awake {
            guard let date = Store.date(key) else { continue }
            let upcoming = times(date).filter { $0 > now }
            if upcoming.isEmpty { continue }
            if shiftDays < fullDays {
                series += upcoming
            } else {
                firsts.append(upcoming[0])
            }
            shiftDays += 1
        }

        var last: Date? = nil
        for at in (series + firsts).prefix(limit) {
            do {
                try await schedule(UUID(), at)
                last = at
            } catch {
                break
            }
        }
        coveredUntil = last
        await remind(last)
    }

    private func schedule(_ id: UUID, _ date: Date) async throws {
        let title = LocalizedStringResource(stringLiteral: store.t("Time for your shift", "Пора на смену"))
        let stop = AlarmButton(
            text: LocalizedStringResource(stringLiteral: store.t("Stop", "Выключить")),
            textColor: .white, systemImageName: "stop.fill")
        let awake = AlarmButton(
            text: LocalizedStringResource(stringLiteral: store.t("I'm awake", "Я проснулся")),
            textColor: .black, systemImageName: "sun.max.fill")
        let alert = AlarmPresentation.Alert(
            title: title, stopButton: stop,
            secondaryButton: awake, secondaryButtonBehavior: .custom)
        let attributes = AlarmAttributes<ShiftMetadata>(
            presentation: AlarmPresentation(alert: alert), tintColor: Color.accentBlue)
        var sound = AlertConfiguration.AlertSound.default
        if let file = store.data.soundFile { sound = .named(file) }
        let configuration = AlarmManager.AlarmConfiguration.alarm(
            schedule: .fixed(date), attributes: attributes,
            stopIntent: StopShiftIntent(), secondaryIntent: AwakeIntent(alarmID: id),
            sound: sound)
        _ = try await AlarmManager.shared.schedule(id: id, configuration: configuration)
    }

    func test() async {
        if !(await authorized()) {
            blocked = true
            return
        }
        let id = UUID()
        UserDefaults.standard.set(id.uuidString, forKey: "testAlarm")
        try? await schedule(id, Date().addingTimeInterval(15))
    }

    /// A notification a day before the last alarm, so they never run out unnoticed.
    private func remind(_ last: Date?) async {
        let center = UNUserNotificationCenter.current()
        center.removePendingNotificationRequests(withIdentifiers: ["refill"])
        guard let last = last else { return }
        let wait = last.timeIntervalSinceNow - 24 * 3600
        if wait < 60 { return }
        _ = try? await center.requestAuthorization(options: [.alert, .sound])
        let content = UNMutableNotificationContent()
        content.title = "Shift Alarm"
        content.body = store.t("Open the app so that the next alarms get set.",
                               "Откройте приложение, чтобы установить следующие будильники.")
        content.sound = .default
        let trigger = UNTimeIntervalNotificationTrigger(timeInterval: wait, repeats: false)
        try? await center.add(UNNotificationRequest(identifier: "refill", content: content, trigger: trigger))
    }
}
