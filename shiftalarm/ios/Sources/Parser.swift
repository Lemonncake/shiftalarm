import Foundation

/// Red, purple and yellow cells are leave and count as off.
enum Kind: Int, Codable, CaseIterable {
    case off, green, orange, blue, day, night
}

/// An image as 0xRRGGBB values, row by row from the top.
struct Pixels {
    let data: [UInt32]
    let width: Int
    let height: Int

    func at(_ x: Int, _ y: Int) -> UInt32 { data[y * width + x] }
}

/// A cell: x0, y0, x1, y1 with the far edge excluded.
struct Box {
    let x0: Int, y0: Int, x1: Int, y1: Int
}

struct Row {
    let kinds: [Kind]
    let boxes: [Box]
    /// Which header cells are shaded grey (weekends and holidays).
    var greyDays: [Bool]
    let name: Box?
    /// .day or .night for the department whose rows are marked Д or Н,
    /// nil for the coloured schedule.
    var type: Kind? = nil
    var top = 0
    var bottom = 0
}

private func brightest(_ c: UInt32) -> Int {
    max(Int((c >> 16) & 255), max(Int((c >> 8) & 255), Int(c & 255)))
}

private func darkest(_ c: UInt32) -> Int {
    min(Int((c >> 16) & 255), min(Int((c >> 8) & 255), Int(c & 255)))
}

/// Reads employee rows from a screenshot of shift tables.
struct ScheduleParser {
    private static let dark = 110
    /// Looser limit for grid lines that resizing has blurred to grey.
    private static let faint = 150
    /// For the thinnest lines of the Д/Н table in a shrunken copy.
    private static let faintest = 175

    private let px: Pixels
    private let strongLines: [Int]
    private let faintLines: [Int]
    private let faintestLines: [Int]

    init(_ pixels: Pixels) {
        px = pixels
        strongLines = ScheduleParser.horizontalLines(pixels, ScheduleParser.dark)
        faintLines = ScheduleParser.horizontalLines(pixels, ScheduleParser.faint)
        faintestLines = ScheduleParser.horizontalLines(pixels, ScheduleParser.faintest)
    }

    /// The row containing this y coordinate.
    func row(at tapY: Int) -> Row? {
        // The Д/Н table has thin lines between a person's two rows. Resizing
        // fades them, and a missed one joins the rows, so look for faint ones first.
        let typed = row(tapY, faintLines, ScheduleParser.faint)
        if let fainter = row(tapY, faintestLines, ScheduleParser.faintest), fainter.type != nil,
           typed?.type == nil || fainter.kinds.count > (typed?.kinds.count ?? 0) {
            return fainter
        }
        if let typed = typed, typed.type != nil { return typed }
        let out = row(tapY, strongLines, ScheduleParser.dark)
        if let out = out, out.greyDays.contains(true) { return out }
        // A missed line can hide the header: try again with fainter lines.
        let other = row(tapY, faintLines, ScheduleParser.faint)
        guard var found = out else { return other }
        if let other = other, other.greyDays.contains(true),
           other.greyDays.count == found.greyDays.count {
            found.greyDays = other.greyDays
        }
        return found
    }

    /// All the shifts of the person in the tapped row. The Д/Н schedule gives
    /// each person a night row with a day row under it; the coloured one
    /// repeats the name in a lower table.
    func person(_ tapped: Row) -> Row {
        guard let type = tapped.type else { return lowest(tapped) }
        let half = (tapped.bottom - tapped.top) / 2
        let night = type == .night
        guard let other = row(at: night ? tapped.bottom + half : tapped.top - half),
              other.type == (night ? Kind.day : Kind.night),
              other.kinds.count == tapped.kinds.count
        else { return tapped }
        let both = zip(tapped.kinds, other.kinds).map { a, b -> Kind in
            if b != .off && (a == .off || b == .day) { return b }
            return a
        }
        var merged = Row(kinds: both, boxes: tapped.boxes, greyDays: tapped.greyDays, name: tapped.name)
        merged.type = type
        return merged
    }

    /// The lowest row with the same name. The lower tables carry the duty codes,
    /// so this lets the user tap either table.
    func lowest(_ tapped: Row) -> Row {
        guard let name = tapped.name, strongLines.count >= 2 else { return tapped }
        var i = strongLines.count - 2
        while i >= 0 {
            let middle = (strongLines[i] + strongLines[i + 1]) / 2
            if middle <= name.y1 { break }
            if let r = row(at: middle), let other = r.name, sameText(name, other) { return r }
            i -= 1
        }
        return tapped
    }

    private func row(_ tapY: Int, _ lines: [Int], _ limit: Int) -> Row? {
        var found = -1
        for i in 0..<max(0, lines.count - 1) where lines[i] < tapY && tapY < lines[i + 1] {
            found = i
        }
        if found < 0 { return nil }
        let top = lines[found], bottom = lines[found + 1], height = bottom - top
        if height < 6 { return nil }

        // Borders between filled cells can be too faint to see, so take the column
        // positions from this row or a clean row above it. The highest such row
        // of the table is its header.
        var edges: [Int]? = nil
        var headerTop = top, headerBottom = bottom
        var bands: [(Int, Int)] = []
        var i = found
        while i >= 0 {
            let a = lines[i], b = lines[i + 1]
            if Double(b - a) > Double(height) * 1.5 { break } // gap between two tables
            if let e = dayEdges(a, b, limit) {
                bands.append((a, b))
                // A row with a faint border gives a shorter run, so keep the longest.
                if edges == nil || e.count > edges!.count { edges = e }
                headerTop = a
                headerBottom = b
            }
            i -= 1
        }
        guard let e = edges else { return nil }

        let days = e.count - 2 // e[0] is the line left of the name cell
        var kinds: [Kind] = [], boxes: [Box] = [], grey: [Bool] = []
        let type = rowType(e, top, bottom)
        for d in 0..<days {
            let box = Box(x0: e[d + 1] + 1, y0: top + 1, x1: e[d + 2], y1: bottom)
            boxes.append(box)
            if let type = type {
                // Weekends are tinted in every row, so count the tinted rows.
                kinds.append(marked(box) ? type : .off)
                let tinted = bands.filter { a, b in
                    isTinted(Box(x0: e[d + 1] + 1, y0: a + 1, x1: e[d + 2], y1: b))
                }.count
                grey.append(tinted >= 2)
                continue
            }
            kinds.append(classify(box))
            grey.append(isGrey(Box(x0: e[d + 1] + 1, y0: headerTop + 1, x1: e[d + 2], y1: headerBottom)))
        }
        let name = e[0] < 0 ? nil : Box(x0: e[0] + 1, y0: top + 1, x1: e[1], y1: bottom)
        var out = Row(kinds: kinds, boxes: boxes, greyDays: grey, name: name)
        out.type = type
        out.top = top
        out.bottom = bottom
        return out
    }

    /// .day or .night if the cell before the first day is a narrow one holding
    /// the single letter Д or Н, else nil.
    private func rowType(_ edges: [Int], _ top: Int, _ bottom: Int) -> Kind? {
        if edges[0] < 0 { return nil }
        let days = edges.count - 2
        let cell = Double(edges[days + 1] - edges[1]) / Double(days)
        if Double(edges[1] - edges[0]) > cell * 2.5 { return nil } // a name, not a letter
        let box = Box(x0: edges[0] + 1, y0: top + 1, x1: edges[1], y1: bottom)
        guard let g = Recognizer.glyph(px, box), g.aspect >= 0.5, g.aspect <= 1.6 else { return nil }
        // Н has a bar across the middle, Д only one near its foot.
        if bar(g, 3, 8) > 0.5 { return .night }
        return bar(g, 7, Recognizer.rows) > 0.45 ? .day : nil
    }

    /// The strongest horizontal stroke across the middle of rows from..<to.
    private func bar(_ g: Glyph, _ from: Int, _ to: Int) -> Float {
        var best: Float = 0
        for r in from..<to {
            var sum: Float = 0
            for c in 11..<21 { sum += g.grid[r * Recognizer.cols + c] }
            best = max(best, sum / 10)
        }
        return best
    }

    /// True if the cell holds writing that is not red (red letters are leave).
    private func marked(_ box: Box) -> Bool {
        let ink = Recognizer.ink(px, box)
        let inset = max(1, (box.y1 - box.y0) / 10)
        var dark = 0, red = 0
        for y in 0..<ink.count {
            for x in 0..<ink[y].count where ink[y][x] >= 0.3 {
                let c = px.at(box.x0 + inset + x, box.y0 + inset + y)
                let r = Int((c >> 16) & 255)
                let other = max(Int((c >> 8) & 255), Int(c & 255))
                dark += 1
                // Small red text looks brownish.
                if r - other > 18 && Double(r) > Double(other) * 1.15 { red += 1 }
            }
        }
        return dark >= 4 && red * 2 < dark
    }

    /// A pale colour fill, as used for weekends in the Д/Н schedule.
    private func isTinted(_ box: Box) -> Bool {
        var tinted = 0, all = 0
        for y in stride(from: box.y0 + 1, to: box.y1 - 1, by: 1) {
            for x in stride(from: box.x0 + 1, to: box.x1 - 1, by: 1) {
                let c = px.at(x, y)
                let high = brightest(c)
                if high < ScheduleParser.dark { continue }
                all += 1
                let spread = high - darkest(c)
                if high >= 215 && spread >= 12 && spread <= 70 { tinted += 1 }
            }
        }
        return tinted > all / 2
    }

    /// The x of the line before the first day cell (or -1), then the days+1 lines
    /// bounding the day cells. Nil if there is no run of 28 to 32 equal cells.
    private func dayEdges(_ top: Int, _ bottom: Int, _ limit: Int) -> [Int]? {
        var columns: [Int] = []
        let needed = Double(bottom - top - 1) * 0.9
        for x in 0..<px.width {
            var n = 0
            for y in (top + 1)..<max(top + 1, bottom) where brightest(px.at(x, y)) < limit { n += 1 }
            if Double(n) >= needed { columns.append(x) }
        }
        let vl = ScheduleParser.merge(columns)

        var start = 0
        while start + 1 < vl.count {
            var sum = Double(vl[start + 1] - vl[start])
            var count = 1
            while start + count + 1 < vl.count {
                let width = Double(vl[start + count + 1] - vl[start + count])
                let mean = sum / Double(count)
                if abs(width - mean) > mean * 0.25 { break }
                sum += width
                count += 1
            }
            if count >= 28 && count <= 32 {
                let days = min(count, 31) // a 32nd cell is a total column
                var edges = [start > 0 ? vl[start - 1] : -1]
                for d in 0...days { edges.append(vl[start + d]) }
                return edges
            }
            start += count
        }
        return nil
    }

    private static func horizontalLines(_ px: Pixels, _ limit: Int) -> [Int] {
        var lines: [Int] = []
        let needed = Double(px.width) * 0.4
        for y in 0..<px.height {
            var n = 0
            for x in 0..<px.width where brightest(px.at(x, y)) < limit { n += 1 }
            if Double(n) > needed { lines.append(y) }
        }
        return merge(lines)
    }

    /// Merges adjacent positions (thick lines) into their centre.
    private static func merge(_ input: [Int]) -> [Int] {
        var out: [Int] = []
        var i = 0
        while i < input.count {
            var j = i
            while j + 1 < input.count && input[j + 1] - input[j] <= 1 { j += 1 }
            out.append((input[i] + input[j]) / 2)
            i = j + 1
        }
        return out
    }

    /// The most common colour inside a cell, ignoring text and borders.
    private func classify(_ box: Box) -> Kind {
        var votes = [0, 0, 0, 0]
        for y in stride(from: box.y0 + 1, to: box.y1 - 1, by: 1) {
            for x in stride(from: box.x0 + 1, to: box.x1 - 1, by: 1) {
                let c = px.at(x, y)
                if brightest(c) >= ScheduleParser.dark { votes[kind(of: c).rawValue] += 1 }
            }
        }
        var best = 0
        for i in 1..<votes.count where votes[i] > votes[best] { best = i }
        return Kind(rawValue: best) ?? .off
    }

    private func kind(of c: UInt32) -> Kind {
        let r = Double((c >> 16) & 255), g = Double((c >> 8) & 255), b = Double(c & 255)
        let high = Double(brightest(c)), low = Double(darkest(c))
        if high == 0 || (high - low) / high < 0.2 { return .off } // white or grey
        let d = high - low
        var hue: Double
        if high == r {
            hue = (g - b) / d
            if hue < 0 { hue += 6 }
        } else if high == g {
            hue = (b - r) / d + 2
        } else {
            hue = (r - g) / d + 4
        }
        hue *= 60
        if hue < 18 { return .off }    // red
        if hue < 53 { return .orange }
        if hue < 70 { return .off }    // yellow
        if hue < 170 { return .green }
        if hue < 250 { return .blue }
        return .off                    // purple or red
    }

    private func isGrey(_ box: Box) -> Bool {
        var grey = 0, all = 0
        for y in stride(from: box.y0 + 1, to: box.y1 - 1, by: 1) {
            for x in stride(from: box.x0 + 1, to: box.x1 - 1, by: 1) {
                let c = px.at(x, y)
                let high = brightest(c)
                if high < ScheduleParser.dark { continue }
                all += 1
                if high < 220 && Double(high - darkest(c)) < Double(high) * 0.12 { grey += 1 }
            }
        }
        return grey > all / 2
    }

    /// Whether two name cells show the same writing, allowing a small shift.
    private func sameText(_ a: Box, _ b: Box) -> Bool {
        if abs((a.x1 - a.x0) - (b.x1 - b.x0)) > 3 { return false }
        let one = Recognizer.ink(px, a), two = Recognizer.ink(px, b)
        if one.isEmpty || two.isEmpty { return false }
        for dy in -2...2 {
            for dx in -2...2 {
                var differ: Float = 0, total: Float = 0
                for y in 0..<one.count {
                    for x in 0..<one[y].count {
                        let p = one[y][x]
                        let yy = y + dy, xx = x + dx
                        let q: Float = yy >= 0 && yy < two.count && xx >= 0 && xx < two[yy].count
                            ? two[yy][xx] : 0
                        differ += abs(p - q)
                        total += p + q
                    }
                }
                if total > 10 && differ / total < 0.2 { return true }
            }
        }
        return false
    }

    /// The month near now whose weekends best match the grey days.
    static func detectMonth(_ grey: [Bool], now: Date) -> Date? {
        let calendar = Calendar(identifier: .gregorian)
        guard let thisMonth = calendar.date(from: calendar.dateComponents([.year, .month], from: now))
        else { return nil }
        var best: Date? = nil
        var bestScore = Int.max
        for offset in [1, 0, 2, -1, 3, -2, -3, -4, -5, -6] { // next month wins ties
            guard let month = calendar.date(byAdding: .month, value: offset, to: thisMonth),
                  calendar.range(of: .day, in: .month, for: month)?.count == grey.count
            else { continue }
            var wrong = 0
            for d in 0..<grey.count {
                guard let day = calendar.date(byAdding: .day, value: d, to: month) else { continue }
                let weekday = calendar.component(.weekday, from: day)
                if (weekday == 1 || weekday == 7) != grey[d] { wrong += 1 }
            }
            if wrong < bestScore {
                bestScore = wrong
                best = month
            }
        }
        return bestScore <= 7 ? best : nil // holidays add a few grey days
    }
}
