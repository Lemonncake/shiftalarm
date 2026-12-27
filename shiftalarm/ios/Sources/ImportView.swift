import SwiftUI
import UIKit

/// The rows read from the picture, waiting for the user to confirm.
struct Reading {
    let kinds: [Kind]
    let codes: [String?]
    let shapes: [String?]
    var month: Date
    let detected: Bool
}

/// Draws the picture at pixel size and turns it into raw values.
func pixels(of image: UIImage) -> (UIImage, Pixels)? {
    var size = CGSize(width: image.size.width * image.scale, height: image.size.height * image.scale)
    let largest = max(size.width, size.height)
    if largest > 4000 {
        size = CGSize(width: size.width * 4000 / largest, height: size.height * 4000 / largest)
    }
    let format = UIGraphicsImageRendererFormat()
    format.scale = 1
    format.opaque = true
    let upright = UIGraphicsImageRenderer(size: size, format: format).image { _ in
        image.draw(in: CGRect(origin: .zero, size: size))
    }
    guard let cg = upright.cgImage else { return nil }
    let width = cg.width, height = cg.height
    var bytes = [UInt8](repeating: 0, count: width * height * 4)
    let drawn = bytes.withUnsafeMutableBytes { raw -> Bool in
        guard let space = CGColorSpace(name: CGColorSpace.sRGB),
              let context = CGContext(
                data: raw.baseAddress, width: width, height: height, bitsPerComponent: 8,
                bytesPerRow: width * 4, space: space,
                bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)
        else { return false }
        context.draw(cg, in: CGRect(x: 0, y: 0, width: width, height: height))
        return true
    }
    if !drawn { return nil }
    var values = [UInt32](repeating: 0, count: width * height)
    for i in 0..<values.count {
        let r = UInt32(bytes[i * 4]), g = UInt32(bytes[i * 4 + 1]), b = UInt32(bytes[i * 4 + 2])
        values[i] = (r << 16) | (g << 8) | b
    }
    return (upright, Pixels(data: values, width: width, height: height))
}

struct ImportView: View {
    @EnvironmentObject var store: Store
    let image: UIImage
    /// Called with the saved month, or nil if cancelled.
    let done: (Date?) -> Void

    @State private var shown: UIImage?
    @State private var px: Pixels?
    @State private var parser: ScheduleParser?
    @State private var reading: Reading?
    @State private var message: String?

    init(image: UIImage, done: @escaping (Date?) -> Void) {
        self.image = image
        self.done = done
    }

    var body: some View {
        VStack(spacing: 8) {
            HStack {
                Button(store.t("Cancel", "Отмена")) { done(nil) }
                Spacer()
            }
            .padding(.horizontal, 16)
            Text(message ?? store.t("Tap your name. Drag to move, pinch to zoom.",
                                    "Нажмите на своё имя. Двигайте пальцем, увеличивайте двумя."))
                .font(.callout)
                .padding(12)
                .background(Color.surface, in: RoundedRectangle(cornerRadius: 16))
            if let shown = shown {
                ZoomableImage(image: shown) { y in read(y) }
            } else {
                Spacer()
                ProgressView()
                Spacer()
            }
        }
        .background(Color.appBackground)
        .foregroundStyle(.white)
        .task {
            if let result = pixels(of: image) {
                px = result.1
                parser = ScheduleParser(result.1)
                shown = result.0
            } else {
                message = store.t("Could not open that picture", "Не удалось открыть картинку")
            }
        }
        .sheet(isPresented: Binding(get: { reading != nil }, set: { if !$0 { reading = nil } })) {
            confirm
        }
    }

    private func read(_ y: Int) {
        guard let parser = parser, let px = px else { return }
        guard let tapped = parser.row(at: y) else {
            message = store.t("No schedule row found there. Tap your name.",
                              "Здесь не найдена строка графика. Нажмите на своё имя.")
            return
        }
        let row = parser.person(tapped)
        let recognizer = Recognizer(learned: store.data.learned)
        var codes: [String?] = [], shapes: [String?] = []
        for (i, kind) in row.kinds.enumerated() {
            // The Д/Н schedule has no duty codes.
            let glyph = kind == .off || row.type != nil ? nil : Recognizer.glyph(px, row.boxes[i])
            codes.append(glyph.map { recognizer.read($0) })
            shapes.append(glyph?.encode())
        }
        let month = ScheduleParser.detectMonth(row.greyDays, now: Date())
        reading = Reading(kinds: row.kinds, codes: codes, shapes: shapes,
                          month: month ?? Store.monthStart(Date()), detected: month != nil)
    }

    @ViewBuilder private var confirm: some View {
        if let r = reading {
            NavigationStack {
                List {
                    Section {
                        Picker(store.t("Month", "Месяц"), selection: Binding(
                            get: { reading?.month ?? r.month },
                            set: { reading?.month = $0 })) {
                            ForEach(months(), id: \.self) { m in
                                Text(store.format(m, "LLLL yyyy")).tag(m)
                            }
                        }
                        if !r.detected {
                            Text(store.t("The month was not recognised. Please check it.",
                                         "Месяц не распознан. Проверьте его."))
                        }
                        if Store.monthLength(r.month) != r.kinds.count {
                            Text(store.t("The picture has a different number of days than this month.",
                                         "Число дней на картинке не совпадает с этим месяцем."))
                        }
                    }
                    Section {
                        ForEach(Array(r.kinds.enumerated()), id: \.offset) { i, kind in
                            if kind != .off {
                                HStack {
                                    Text("\(i + 1)").frame(width: 32, alignment: .leading)
                                    Circle().fill(kind.color).frame(width: 16, height: 16)
                                    Text(store.label(kind))
                                    Spacer()
                                    Text(r.codes[i] ?? "")
                                }
                            }
                        }
                    } footer: {
                        if r.codes.contains("?") {
                            Text(store.t("A \"?\" is a code that could not be read. After saving, tap that day to set it.",
                                     "«?» — пометка не распознана. После сохранения нажмите на этот день."))
                        }
                    }
                }
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) {
                        Button(store.t("Back", "Назад")) { reading = nil }
                    }
                    ToolbarItem(placement: .confirmationAction) {
                        Button(store.t("Save", "Сохранить")) { save() }
                    }
                }
            }
        }
    }

    private func months() -> [Date] {
        let start = Store.monthStart(Date())
        return (-6...6).compactMap { Store.calendar.date(byAdding: .month, value: $0, to: start) }
    }

    private func save() {
        guard let r = reading else { return }
        var days = store.data.days
        for i in 0..<Store.monthLength(r.month) {
            guard let date = Store.calendar.date(byAdding: .day, value: i, to: r.month) else { continue }
            let read = i < r.kinds.count
            days[Store.key(date)] = Day(kind: read ? r.kinds[i] : .off,
                                        code: read ? r.codes[i] : nil,
                                        shape: read ? r.shapes[i] : nil)
        }
        store.data.days = days
        let month = r.month
        reading = nil
        done(month)
    }
}

/// Picture that can be dragged and pinched; reports the tapped pixel row.
struct ZoomableImage: UIViewRepresentable {
    let image: UIImage
    let tap: (Int) -> Void

    func makeCoordinator() -> Coordinator { Coordinator() }

    func makeUIView(context: Context) -> UIScrollView {
        let scroll = UIScrollView()
        let view = UIImageView(image: image)
        view.isUserInteractionEnabled = true
        view.addGestureRecognizer(UITapGestureRecognizer(
            target: context.coordinator, action: #selector(Coordinator.tapped(_:))))
        scroll.addSubview(view)
        scroll.contentSize = image.size
        scroll.delegate = context.coordinator
        context.coordinator.view = view
        context.coordinator.tap = tap
        // Start zoomed in on the names, so that rows are big enough to tap.
        let scale = UIScreen.main.bounds.width * 2.5 / max(image.size.width, 1)
        scroll.minimumZoomScale = scale / 4
        scroll.maximumZoomScale = scale * 4
        scroll.zoomScale = scale
        return scroll
    }

    func updateUIView(_ scroll: UIScrollView, context: Context) {
        context.coordinator.tap = tap
    }

    final class Coordinator: NSObject, UIScrollViewDelegate {
        var view: UIImageView?
        var tap: ((Int) -> Void)?

        func viewForZooming(in scrollView: UIScrollView) -> UIView? { view }

        @objc func tapped(_ recognizer: UITapGestureRecognizer) {
            guard let view = view else { return }
            tap?(Int(recognizer.location(in: view).y))
        }
    }
}
