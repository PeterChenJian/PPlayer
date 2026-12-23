// ports/ios/LocalSpectrum.swift v1.9.20 | author: Peter | copyright (c) 2026 Peter
// created: 2026-12-15T19:20:51+08:00
// updated: 2026-12-23T15:03:36+08:00
// desc: 按实际采样率测量标注频段与 HIGH 高频总览并保留片头片尾波形。

import AVFoundation
import Accelerate

/// Read short, independent PCM windows without interfering with the playback cursor.
final class LocalSpectrum {
    private let file: AVAudioFile
    private let buffer: AVAudioPCMBuffer
    private let transform: vDSP_DFT_Setup
    private let ranges: [Range<Int>]
    private let window: [Float]

    /// Release the reusable Fourier transform. Does not throw.
    deinit {
        vDSP_DFT_DestroySetup(transform)
    }

    /// Prepare the PCM window and frequency boundaries for this recording.
    /// - Parameter url: Imported file or built-in demo.
    /// - Returns: Nil for unavailable decoders. Does not throw.
    init?(url: URL) {
        guard let input = try? AVAudioFile(forReading: url) else { return nil }
        let rate = input.processingFormat.sampleRate
        let size = rate > 96000 ? 8192 : rate > 48000 ? 4096 : 2048
        guard let samples = AVAudioPCMBuffer(pcmFormat: input.processingFormat, frameCapacity: AVAudioFrameCount(size)),
              let setup = vDSP_DFT_zop_CreateSetup(nil, vDSP_Length(size), .FORWARD) else { return nil }
        transform = setup
        let angle = Float.pi * 2 / Float(size - 1)
        window = (0..<size).map { 0.5 - 0.5 * cos(Float($0) * angle) }
        file = input
        buffer = samples
        let centers: [Double] = [50,100,160,250,315,400,500,750,1000,1500,2000,3000,4000,6000,8000,12000,16000,24000]
        let step = rate / Double(size)
        var low = 1
        var bands = [Range<Int>]()
        for index in 0..<17 {
            let boundary = sqrt(centers[index] * centers[index+1])
            let high = min(size / 2, Int(ceil(boundary / step)))
            bands.append(low..<high)
            low = high
        }
        bands.append(Int(ceil(min(8000 / step, Double(size) / 3)))..<(size / 2))
        ranges = bands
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

    /// Measure 17 labeled bands and a separate high-frequency peak from the windowed FFT.
    /// - Parameter seconds: Position in the playing item.
    /// - Returns: Normalized energy levels, or nil if no PCM data is available. Does not throw.
    func bands(at seconds: Double) -> [Float]? {
        let start = AVAudioFramePosition(seconds * file.processingFormat.sampleRate)
        guard start >= 0, start < file.length else { return nil }
        file.framePosition = start
        do { try file.read(into: buffer, frameCount: buffer.frameCapacity) } catch { return nil }
        guard let samples = buffer.floatChannelData?[0] else { return nil }
        var real = [Float](repeating: 0, count: window.count)
        let imaginary = real
        var x = real
        var y = real
        for i in 0..<Int(buffer.frameLength) { real[i] = samples[i] * window[i] }
        vDSP_DFT_Execute(transform, real, imaginary, &x, &y)
        let gain = 1024 / Float(window.count)
        return ranges.map { bins in
            var peak: Float = 0
            for k in bins { peak = max(peak, x[k] * x[k] + y[k] * y[k]) }
            return min(1, log10(1 + peak * gain * gain * 100) / 6)
        }
    }
}
