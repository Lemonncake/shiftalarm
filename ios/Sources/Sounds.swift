import AVFoundation

/// Alarm sounds must be short files in Library/Sounds, so the chosen audio is
/// converted and cut to 29 seconds.
enum Sounds {
    static func save(_ source: URL) -> String? {
        let scoped = source.startAccessingSecurityScopedResource()
        defer { if scoped { source.stopAccessingSecurityScopedResource() } }
        do {
            let library = try FileManager.default.url(
                for: .libraryDirectory, in: .userDomainMask, appropriateFor: nil, create: true)
            let folder = library.appendingPathComponent("Sounds")
            try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
            let input = try AVAudioFile(forReading: source)
            let format = input.processingFormat
            // A new name each time, because the system may cache sounds by name.
            let name = "alarm-\(Int(Date().timeIntervalSince1970)).caf"
            let settings: [String: Any] = [
                AVFormatIDKey: kAudioFormatLinearPCM,
                AVSampleRateKey: format.sampleRate,
                AVNumberOfChannelsKey: format.channelCount,
                AVLinearPCMBitDepthKey: 16,
                AVLinearPCMIsFloatKey: false,
                AVLinearPCMIsBigEndianKey: false,
            ]
            let output = try AVAudioFile(
                forWriting: folder.appendingPathComponent(name), settings: settings,
                commonFormat: format.commonFormat, interleaved: format.isInterleaved)
            guard let buffer = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: 32768)
            else { return nil }
            var left = AVAudioFramePosition(format.sampleRate * 29)
            while left > 0 && input.framePosition < input.length {
                try input.read(into: buffer)
                if buffer.frameLength == 0 { break }
                if AVAudioFramePosition(buffer.frameLength) > left {
                    buffer.frameLength = AVAudioFrameCount(left)
                }
                try output.write(from: buffer)
                left -= AVAudioFramePosition(buffer.frameLength)
            }
            return name
        } catch {
            return nil
        }
    }
}
