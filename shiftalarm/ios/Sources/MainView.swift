import PhotosUI
import SwiftUI
import UniformTypeIdentifiers

struct DayChoice: Identifiable {
    let id: String
}

struct MainView: View {
    @EnvironmentObject var store: Store
    @EnvironmentObject var scheduler: Scheduler

    @State private var month = Store.monthStart(Date())
    @State private var menuOpen = false
    @State private var picture: Picture?
    @State private var photo: PhotosPickerItem?
    @State private var pickingPhoto = false
    @State private var pickingFile = false
    @State private var pickingSound = false
    @State private var editedKind: Kind?
    @State private var editedDay: DayChoice?
    @State private var message: String?

    var body: some View {
        ZStack(alignment: .leading) {
            Color.appBackground.ignoresSafeArea()
            page
            if menuOpen {
                Color.black.opacity(0.6).ignoresSafeArea()
                    .onTapGesture { menuOpen = false }
                menu.transition(.move(edge: .leading))
            }
        }
        .animation(.easeOut(duration: 0.2), value: menuOpen)
        .gesture(DragGesture(minimumDistance: 40).onEnded { drag in
            if abs(drag.translation.width) > abs(drag.translation.height) * 2 {
                menuOpen = drag.translation.width > 0
            }
        })
        .photosPicker(isPresented: $pickingPhoto, selection: $photo, matching: .images)
        .onChange(of: photo) { _, item in
            guard let item = item else { return }
            photo = nil
            Task {
                if let data = try? await item.loadTransferable(type: Data.self),
                   let image = UIImage(data: data) {
                    picture = Picture(image: image)
                } else {
                    message = store.t("Could not open that picture", "Не удалось открыть картинку")
                }
            }
        }
        // A view can hold only one file importer, so each gets its own view.
        .background(Color.clear.fileImporter(isPresented: $pickingFile, allowedContentTypes: [.image]) { result in
            if case .success(let url) = result { open(url) }
        })
        .background(Color.clear.fileImporter(isPresented: $pickingSound, allowedContentTypes: [.audio]) { result in
            guard case .success(let url) = result else { return }
            if let file = Sounds.save(url) {
                store.data.soundFile = file
                store.data.soundName = url.lastPathComponent
                message = store.t("Alarm sound saved", "Мелодия сохранена")
                reschedule()
            } else {
                message = store.t("This file cannot be used", "Этот файл не подходит")
            }
        })
        .onOpenURL { open($0) }
        .fullScreenCover(item: $picture) { item in
            ImportView(image: item.image) { saved in
                picture = nil
                if let saved = saved {
                    month = saved
                    reschedule()
                }
            }
            .environmentObject(store)
        }
        .sheet(item: $editedKind) { kind in
            TimeSheet(kind: kind).environmentObject(store)
                .onDisappear { reschedule() }
        }
        .sheet(item: $editedDay) { day in
            DaySheet(key: day.id).environmentObject(store)
                .onDisappear { reschedule() }
        }
        .alert(message ?? "", isPresented: Binding(
            get: { message != nil }, set: { if !$0 { message = nil } })) {
            Button("OK") {}
        }
    }

    private func reschedule() {
        Task { await scheduler.reschedule() }
    }

    private func open(_ url: URL) {
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        if let data = try? Data(contentsOf: url), let image = UIImage(data: data) {
            menuOpen = false
            picture = Picture(image: image)
        } else {
            message = store.t("Could not open that picture", "Не удалось открыть картинку")
        }
    }

    // MARK: calendar

    private var page: some View {
        ScrollView {
            VStack(spacing: 10) {
                HStack {
                    Button { menuOpen = true } label: {
                        Image(systemName: "line.3.horizontal").font(.title2).frame(width: 44, height: 44)
                    }
                    Spacer()
                    Text(store.format(month, "LLLL yyyy").capitalized(with: store.locale))
                        .font(.title3)
                    Spacer()
                    Button { move(-1) } label: {
                        Image(systemName: "chevron.left").frame(width: 44, height: 44)
                    }
                    Button { move(1) } label: {
                        Image(systemName: "chevron.right").frame(width: 44, height: 44)
                    }
                }
                .foregroundStyle(.white)
                banners
                grid
            }
            .padding(12)
        }
    }

    private func move(_ by: Int) {
        month = Store.calendar.date(byAdding: .month, value: by, to: month) ?? month
    }

    @ViewBuilder private var banners: some View {
        if scheduler.blocked {
            Button(store.t("Alarms are not allowed. Tap to open Settings",
                           "Будильники запрещены. Открыть настройки")) {
                if let url = URL(string: UIApplication.openSettingsURLString) {
                    UIApplication.shared.open(url)
                }
            }
            .buttonStyle(Pill(color: Color(hex: 0x5C1F1F), text: .white))
        }
        let missing = Kind.allCases.filter { kind in
            kind != .off && store.data.times[kind.rawValue] == nil
                && store.data.days.contains { $0.value.kind == kind && $0.key >= Store.key(Date()) }
        }
        if !missing.isEmpty {
            Button(store.t("Set a time, or no alarm will ring for: ", "Задайте время, иначе не будет будильника: ")
                   + missing.map { store.label($0) }.joined(separator: ", ")) { menuOpen = true }
                .buttonStyle(Pill(color: Color(hex: 0x5C1F1F), text: .white))
        }
        if scheduler.remainingToday > 0 {
            if scheduler.awakeToday {
                Button(store.t("Today's alarms are off. Turn back on",
                               "Будильники на сегодня выключены. Включить снова")) {
                    Task { await scheduler.undoAwake() }
                }
                .buttonStyle(Pill(color: .raised, text: .white))
            } else {
                Button(store.t("I'm awake: turn off today's alarms",
                               "Я проснулся: выключить будильники на сегодня")
                       + " (\(scheduler.remainingToday))") {
                    Task { await scheduler.awake() }
                }
                .buttonStyle(Pill(color: .accentBlue, text: .onAccent))
            }
        }
        if let until = scheduler.coveredUntil {
            Text(store.t("Alarms are set up to ", "Будильники установлены до ")
                 + store.format(until, "d MMMM"))
                .font(.footnote).foregroundStyle(.secondary)
        }
    }

    private var grid: some View {
        let columns = Array(repeating: GridItem(.flexible(), spacing: 4, alignment: .top), count: 7)
        let names = store.russian ? ["пн", "вт", "ср", "чт", "пт", "сб", "вс"]
            : ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"]
        // Weeks start on Monday.
        let blanks = (Store.calendar.component(.weekday, from: month) + 5) % 7
        return LazyVGrid(columns: columns, spacing: 4) {
            ForEach(names, id: \.self) { Text($0).font(.caption).foregroundStyle(.secondary) }
            ForEach(0..<blanks, id: \.self) { i in Color.clear.frame(height: 1).id("blank\(i)") }
            ForEach(0..<Store.monthLength(month), id: \.self) { offset in
                cell(offset)
            }
        }
    }

    private func cell(_ offset: Int) -> some View {
        let date = Store.calendar.date(byAdding: .day, value: offset, to: month) ?? month
        let key = Store.key(date)
        let day = store.data.days[key]
        let kind = day?.kind ?? .off
        let today = key == Store.key(Date())
        return Button { editedDay = DayChoice(id: key) } label: {
            VStack(spacing: 2) {
                Text("\(offset + 1)").fontWeight(today ? .bold : .regular)
                if kind != .off {
                    if let minutes = store.data.times[kind.rawValue] {
                        Text(Store.clock(minutes))
                    }
                    if let code = kind.letter ?? day?.code {
                        Text(code.replacingOccurrences(of: " ", with: "\n"))
                            .multilineTextAlignment(.center)
                    }
                }
            }
            .font(.caption)
            .minimumScaleFactor(0.7)
            .foregroundStyle(kind == .off ? Color.white : Color(hex: 0x111111))
            .frame(maxWidth: .infinity, minHeight: 76)
            .background(kind.color, in: RoundedRectangle(cornerRadius: 12))
            .overlay(RoundedRectangle(cornerRadius: 12)
                .stroke(today ? Color.accentBlue : .clear, lineWidth: 2))
        }
        .buttonStyle(.plain)
        .id(key)
    }

    // MARK: menu

    /// Only the shifts in the calendar, or all of them while it is empty.
    private var shownKinds: [Kind] {
        let used = Set(store.data.days.values.map { $0.kind })
        let all = Kind.allCases.filter { $0 != .off }
        let shown = all.filter { used.contains($0) }
        return shown.isEmpty ? all : shown
    }

    private var menu: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 8) {
                Text("Shift Alarm").font(.title2).padding(8)
                item(store.t("Picture from Photos", "Картинка из Фото"), nil) {
                    menuOpen = false
                    pickingPhoto = true
                }
                item(store.t("Picture from Files", "Картинка из Файлов"), nil) {
                    menuOpen = false
                    pickingFile = true
                }
                section(store.t("First alarm", "Первый будильник"))
                ForEach(shownKinds, id: \.self) { kind in
                    item(store.label(kind),
                         store.data.times[kind.rawValue].map(Store.clock)
                            ?? store.t("No alarm", "Без будильника"),
                         dot: kind.color) { editedKind = kind }
                }
                section(store.t("Settings", "Настройки"))
                Menu {
                    ForEach([0, 5, 10, 15, 20, 30], id: \.self) { step in
                        Button(repeatName(step)) {
                            store.data.interval = step
                            reschedule()
                        }
                    }
                } label: {
                    row(store.t("Repeat for 2 hours", "Повтор 2 часа"), repeatName(store.data.interval))
                }
                Menu {
                    Button(store.t("Phone default", "Стандартная")) {
                        store.data.soundFile = nil
                        store.data.soundName = nil
                        reschedule()
                    }
                    Button(store.t("Choose an audio file", "Выбрать аудиофайл")) { pickingSound = true }
                } label: {
                    row(store.t("Alarm sound", "Мелодия будильника"),
                        store.data.soundName ?? store.t("Phone default", "Стандартная"))
                }
                Menu {
                    Button(store.t("Phone language", "Язык телефона")) { setLanguage(nil) }
                    Button("English") { setLanguage("en") }
                    Button("Русский") { setLanguage("ru") }
                } label: {
                    row(store.t("Language", "Язык"),
                        store.data.language == nil ? store.t("Phone language", "Язык телефона")
                            : (store.russian ? "Русский" : "English"))
                }
                item(store.t("Test alarm in 15 seconds", "Проверить будильник через 15 секунд"), nil) {
                    menuOpen = false
                    Task { await scheduler.test() }
                }
            }
            .padding(16)
        }
        .frame(width: 300)
        .background(Color.surface, in: RoundedRectangle(cornerRadius: 28))
        .foregroundStyle(.white)
    }

    private func setLanguage(_ language: String?) {
        store.data.language = language
        reschedule()
    }

    private func repeatName(_ step: Int) -> String {
        step == 0 ? store.t("Single alarm", "Один будильник")
            : store.t("Every \(step) min", "Каждые \(step) мин")
    }

    private func section(_ title: String) -> some View {
        Text(title).font(.footnote).foregroundStyle(Color.accentBlue).padding(.top, 12).padding(.leading, 8)
    }

    private func row(_ title: String, _ value: String?, dot: Color? = nil) -> some View {
        HStack(spacing: 14) {
            if let dot = dot { Circle().fill(dot).frame(width: 18, height: 18) }
            VStack(alignment: .leading) {
                Text(title).foregroundStyle(.white)
                if let value = value { Text(value).font(.footnote).foregroundStyle(.secondary) }
            }
            Spacer()
        }
        .padding(14)
        .background(Color.raised, in: RoundedRectangle(cornerRadius: 16))
    }

    private func item(_ title: String, _ value: String?, dot: Color? = nil,
                      action: @escaping () -> Void) -> some View {
        Button(action: action) { row(title, value, dot: dot) }.buttonStyle(.plain)
    }
}

struct Pill: ButtonStyle {
    let color: Color
    let text: Color

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .multilineTextAlignment(.center)
            .foregroundStyle(text)
            .padding(14)
            .frame(maxWidth: .infinity)
            .background(color.opacity(configuration.isPressed ? 0.7 : 1),
                        in: RoundedRectangle(cornerRadius: 24))
    }
}

extension Kind: Identifiable {
    var id: Int { rawValue }
}

struct TimeSheet: View {
    @EnvironmentObject var store: Store
    @Environment(\.dismiss) private var dismiss
    let kind: Kind
    @State private var time = Date()

    var body: some View {
        VStack(spacing: 16) {
            Text(store.label(kind)).font(.title3)
            DatePicker("", selection: $time, displayedComponents: .hourAndMinute)
                .datePickerStyle(.wheel)
                .labelsHidden()
                .environment(\.locale, Locale(identifier: "ru_RU")) // 24-hour clock
            Button(store.t("Save", "Сохранить")) {
                let c = Store.calendar.dateComponents([.hour, .minute], from: time)
                store.data.times[kind.rawValue] = (c.hour ?? 0) * 60 + (c.minute ?? 0)
                dismiss()
            }
            .buttonStyle(Pill(color: .accentBlue, text: .onAccent))
            Button(store.t("No alarm", "Без будильника")) {
                store.data.times[kind.rawValue] = nil
                dismiss()
            }
            .buttonStyle(Pill(color: .raised, text: .white))
        }
        .padding(24)
        .presentationDetents([.medium])
        .onAppear {
            let minutes = store.data.times[kind.rawValue] ?? 7 * 60
            time = Store.calendar.date(bySettingHour: minutes / 60, minute: minutes % 60,
                                       second: 0, of: Date()) ?? Date()
        }
    }
}

struct DaySheet: View {
    @EnvironmentObject var store: Store
    let key: String

    var body: some View {
        List {
            Section(Store.date(key).map { store.format($0, "d MMMM") } ?? key) {
                ForEach(Kind.allCases, id: \.self) { kind in
                    choice(store.label(kind), (store.data.days[key]?.kind ?? .off) == kind) {
                        var day = store.data.days[key] ?? Day(kind: .off)
                        day.kind = kind
                        store.data.days[key] = day
                    }
                }
            }
            Section(store.t("Code", "Пометка")) {
                choice(store.t("No code", "Без пометки"), store.data.days[key]?.code == nil) { set(nil) }
                ForEach(Recognizer.codes, id: \.self) { code in
                    choice(code, store.data.days[key]?.code == code) { set(code) }
                }
            }
        }
    }

    /// Also remembers what the cell looked like, for later imports.
    private func set(_ code: String?) {
        var day = store.data.days[key] ?? Day(kind: .off)
        day.code = code
        store.data.days[key] = day
        if let shape = day.shape, let code = code { store.data.learned[shape] = code }
    }

    private func choice(_ title: String, _ selected: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack {
                Text(title).foregroundStyle(.white)
                Spacer()
                if selected { Image(systemName: "checkmark") }
            }
        }
    }
}
