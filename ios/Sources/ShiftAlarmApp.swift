import SwiftUI

/// A picture waiting to be imported.
struct Picture: Identifiable {
    let id = UUID()
    let image: UIImage
}

@main
struct ShiftAlarmApp: App {
    @Environment(\.scenePhase) private var phase

    var body: some Scene {
        WindowGroup {
            MainView()
                .environmentObject(Store.shared)
                .environmentObject(Scheduler.shared)
                .preferredColorScheme(.dark)
                .tint(.accentBlue)
        }
        .onChange(of: phase) { _, new in
            if new == .active {
                Task { await Scheduler.shared.reschedule() }
            }
        }
    }
}
