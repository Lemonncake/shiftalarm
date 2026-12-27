import Foundation

/// The shape of a word: its ink stretched to a fixed grid, and its proportions.
struct Glyph {
    let aspect: Double
    let grid: [Float]

    /// For storing: "aspect:hex".
    func encode() -> String {
        var s = "\(aspect):"
        for v in grid {
            let b = Int((v * 255).rounded())
            s += String(format: "%02x", b)
        }
        return s
    }

    init(aspect: Double, grid: [Float]) {
        self.aspect = aspect
        self.grid = grid
    }

    init?(_ text: String) {
        let parts = text.split(separator: ":")
        guard parts.count == 2, let aspect = Double(parts[0]) else { return nil }
        let hex = Array(parts[1].utf8)
        guard hex.count == Recognizer.cols * Recognizer.rows * 2 else { return nil }
        func value(_ c: UInt8) -> Int { c >= 97 ? Int(c) - 87 : Int(c) - 48 }
        var grid: [Float] = []
        for i in stride(from: 0, to: hex.count, by: 2) {
            grid.append(Float(value(hex[i]) * 16 + value(hex[i + 1])) / 255)
        }
        self.aspect = aspect
        self.grid = grid
    }
}

/// Reads the duty code in a cell by comparing its shape with known words.
struct Recognizer {
    static let codes = ["Почта", "Д", "П", "зв", "CW", "ЕРП Телега", "Неот", "Окна", "зв/П"]
    static let cols = 32
    static let rows = 12

    private var known: [(String, Glyph)] = []

    init(learned: [String: String]) {
        for (label, shape) in shapeTemplates {
            if let g = Glyph(shape) { known.append((label, g)) }
        }
        for (shape, label) in learned {
            if let g = Glyph(shape) { known.append((label, g)) }
        }
    }

    /// The best matching word, or "?" if nothing is close.
    func read(_ g: Glyph) -> String {
        var best = "?"
        var bestScore = 0.35
        for (label, t) in known {
            let score = correlation(g.grid, t.grid) - 0.5 * abs(log(g.aspect / t.aspect))
            if score >= bestScore { // later (learned) shapes win ties
                bestScore = score
                best = label
            }
        }
        return best
    }

    private func correlation(_ a: [Float], _ b: [Float]) -> Double {
        var ma = 0.0, mb = 0.0
        for i in 0..<a.count {
            ma += Double(a[i])
            mb += Double(b[i])
        }
        ma /= Double(a.count)
        mb /= Double(b.count)
        var ab = 0.0, aa = 0.0, bb = 0.0
        for i in 0..<a.count {
            let x = Double(a[i]) - ma, y = Double(b[i]) - mb
            ab += x * y
            aa += x * x
            bb += y * y
        }
        return aa == 0 || bb == 0 ? 0 : ab / (aa * bb).squareRoot()
    }

    private static func brightness(_ c: UInt32) -> Int {
        let r = Int((c >> 16) & 255), g = Int((c >> 8) & 255), b = Int(c & 255)
        return (r * 3 + g * 6 + b) / 10
    }

    /// How much darker than the cell's fill each pixel is, from 0 to 1.
    static func ink(_ px: Pixels, _ box: Box) -> [[Float]] {
        // Step in from the borders, further when the picture is large.
        let inset = max(1, (box.y1 - box.y0) / 10)
        let x0 = box.x0 + inset, y0 = box.y0 + inset
        let width = max(0, box.x1 - inset - x0), height = max(0, box.y1 - inset - y0)
        var fill = 1
        for y in 0..<height {
            for x in 0..<width { fill = max(fill, brightness(px.at(x0 + x, y0 + y))) }
        }
        var out: [[Float]] = []
        for y in 0..<height {
            var line: [Float] = []
            for x in 0..<width {
                let v = 1 - Float(brightness(px.at(x0 + x, y0 + y))) / Float(fill)
                line.append(v < 0.14 ? 0 : v)
            }
            out.append(line)
        }
        return out
    }

    /// The shape of the writing in a cell, or nil if the cell is empty.
    static func glyph(_ px: Pixels, _ box: Box) -> Glyph? {
        let ink = Recognizer.ink(px, box)
        var peak: Float = 0
        for line in ink {
            for v in line { peak = max(peak, v) }
        }
        if peak < 0.28 { return nil }
        var left = Int.max, right = -1, top = Int.max, bottom = -1, n = 0
        for y in 0..<ink.count {
            for x in 0..<ink[y].count where ink[y][x] >= peak * 0.4 {
                n += 1
                left = min(left, x)
                right = max(right, x)
                top = min(top, y)
                bottom = max(bottom, y)
            }
        }
        if n < 4 { return nil }
        let width = right - left + 1, height = bottom - top + 1
        var grid: [Float] = []
        for r in 0..<rows {
            for c in 0..<cols {
                var sum: Float = 0 // average over 4x4 sample points of the source area
                for i in 0..<4 {
                    for j in 0..<4 {
                        let fy = (Double(r) + (Double(i) + 0.5) / 4) * Double(height) / Double(rows)
                        let fx = (Double(c) + (Double(j) + 0.5) / 4) * Double(width) / Double(cols)
                        sum += ink[top + Int(fy)][left + Int(fx)]
                    }
                }
                grid.append(min(1, sum / 16 / peak))
            }
        }
        return Glyph(aspect: Double(width) / Double(height), grid: grid)
    }
}
