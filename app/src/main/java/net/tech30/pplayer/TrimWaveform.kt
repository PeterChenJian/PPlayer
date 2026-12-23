// TrimWaveform.kt v1.9.18 | author: Peter | copyright (c) 2026 Peter
// created: 2026-12-23T14:26:32+08:00
// updated: 2026-12-23T14:26:32+08:00
// desc: 使用独立解码器按需采样本地音频，避免定位波形打断播放。

package net.tech30.pplayer

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.SystemClock
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/** Short independent PCM reads keep the playback cursor and memory use independent of file length. */
internal object TrimWaveform {
    /** Read waveform peaks without moving the playback source.
     * @param context Application context. @param track Local audio. @param length Duration in milliseconds.
     * @return Linear peaks or null if decoding is unavailable or cancelled. No exceptions. */
    fun read(context: Context, track: Track, length: Int): FloatArray? {
        val source = MediaExtractor()
        var decoder: MediaCodec? = null
        try {
            if (track.uri != null) source.setDataSource(context,track.uri,null)
            else context.resources.openRawResourceFd(track.resId).use {
                source.setDataSource(it.fileDescriptor,it.startOffset,it.length)
            }
            val index = (0 until source.trackCount).firstOrNull {
                source.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return null
            source.selectTrack(index)
            val format = source.getTrackFormat(index)
            val type = format.getString(MediaFormat.KEY_MIME) ?: return null
            if (type != "audio/raw") {
                decoder = MediaCodec.createDecoderByType(type)
                decoder.configure(format,null,null,0)
                decoder.start()
            }
            val raw = ByteBuffer.allocateDirect(256 * 1024)
            val peaks = FloatArray(91)
            val deadline = SystemClock.elapsedRealtime() + 5000
            for (i in peaks.indices) {
                if (Thread.currentThread().isInterrupted || SystemClock.elapsedRealtime() > deadline) return null
                source.seekTo(length*1000L*i/peaks.size, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                peaks[i] = if (decoder == null) {
                    raw.clear()
                    val count = source.readSampleData(raw,0)
                    if (count < 2) return null
                    raw.position(0)
                    raw.limit(count)
                    peak(raw)
                } else {
                    if (i > 0) decoder.flush()
                    decode(source,decoder) ?: return null
                }
            }
            return peaks
        } catch (_: Exception) {
            return null
        } finally {
            decoder?.release()
            source.release()
        }
    }

    /** Decode one short packet window. @param source Positioned extractor. @param codec Flushed decoder.
     * @return Peak or null after a bounded wait. @throws IllegalStateException If the decoder fails. */
    private fun decode(source: MediaExtractor, codec: MediaCodec): Float? {
        val info = MediaCodec.BufferInfo()
        var ended = false
        repeat(24) {
            if (Thread.currentThread().isInterrupted) return null
            val input = if (ended) -1 else codec.dequeueInputBuffer(1500)
            if (input >= 0) {
                val count = source.readSampleData(codec.getInputBuffer(input) ?: return null,0)
                ended = count < 0
                codec.queueInputBuffer(input,0,count.coerceAtLeast(0),source.sampleTime.coerceAtLeast(0),
                    if (ended) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                if (!ended) source.advance()
            }
            val out = codec.dequeueOutputBuffer(info,2000)
            if (out >= 0) {
                try {
                    if (info.size > 1) return peak(codec.getOutputBuffer(out) ?: return null)
                } finally {
                    codec.releaseOutputBuffer(out,false)
                }
            }
        }
        return null
    }

    /** Measure a PCM window. @param data Signed 16-bit native PCM. @return Peak magnitude. No exceptions. */
    private fun peak(data: ByteBuffer): Float {
        val pcm = data.order(ByteOrder.nativeOrder()).asShortBuffer()
        var amplitude = 0
        repeat(minOf(4096,pcm.remaining())) { amplitude = maxOf(amplitude,abs(pcm.get().toInt())) }
        return amplitude.toFloat()
    }
}
