// ports/ios/LocalSpectrum.swift v1.9.18 | author: Peter | copyright (c) 2026 Peter
// created: 2026-12-15T19:20:51+08:00
// updated: 2026-12-23T14:26:32+08:00
// desc: 在独立文件句柄上为片头片尾编辑器采样波形。

import AVFoundation

/// Read short, independent PCM windows without interfering with the playback cursor.
final class LocalSpectrum {
    private let file: AVAudioFile
    private let buffer: AVAudioPCMBuffer
    private let window: [Float] = (0..<1024).map { 0.5 - 0.5 * cos(Float($0) * 2 * .pi / 1023) }

    /// Prepare a read-only PCM window for local playback.
    /// - Parameter url: Imported file or built-in demo.
    /// - Returns: Nil for unavailable decoders. Does not throw.
    init?(url: URL) {
        guard let input = try? AVAudioFile(forReading: url),
              let samples = AVAudioPCMBuffer(pcmFormat: input.processingFormat, frameCapacity: 1024) else { return nil }
        file = input
        buffer = samples
    }

    /// Sample 91 short windows on an independent reader without moving the player.
    /// - Parameter url: Active local file.
    /// - Returns: Linear peak levels or an empty array when unavailable. Does not throw.
    static func peaks(_ url: URL) -> [Float] {
        guard let input = try? AVAudioFile(forReading: url), input.length > 0,
              let samples = AVAudioPCMBuffer(pcmFormat: input.processingFormat, frameCapacity: 2048) else { return [] }
        var result = [Float]()
        for index in 0..<91 {
            input.framePosition = input.length * Int64(index) / 91
            do { try input.read(into: samples, frameCount: 2048) } catch { return [] }
            guard let channel = samples.floatChannelData?[0] else { return [] }
            var peak: Float = 0
            for i in 0..<Int(samples.frameLength) { peak = max(peak, abs(channel[i])) }
            result.append(peak)
        }
        return result
    }

    /// Analyze 18 logarithmic bands using Goertzel filters with a Hann window.
    /// - Parameter seconds: Position in the playing item.
    /// - Returns: Normalized energy levels, or nil if no PCM data is available. Does not throw.
    func bands(at seconds: Double) -> [Float]? {
        let start = AVAudioFramePosition(seconds * file.processingFormat.sampleRate)
        guard start >= 0, start < file.length else { return nil }
        file.framePosition = start
        do { try file.read(into: buffer, frameCount: 1024) } catch { return nil }
        guard let samples = buffer.floatChannelData?[0] else { return nil }
        return (0..<18).map { band in
            let bin = pow(Float(440), Float(band) / 17)
            let coefficient = 2 * cos(2 * Float.pi * bin / 1024)
            var one: Float = 0
            var two: Float = 0
            for i in 0..<Int(buffer.frameLength) {
                let v = samples[i] * window[i] + coefficient * one - two
                two = one
                one = v
            }
            let energy = max(0, one * one + two * two - coefficient * one * two)
            return min(1, log10(1 + energy * 100) / 6)
        }
    }
}
