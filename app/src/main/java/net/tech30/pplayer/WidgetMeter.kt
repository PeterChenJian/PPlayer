// WidgetMeter.kt v1.9.25 | author: Peter | copyright (c) 2026 Peter
// created: 2026-12-23T15:49:57+08:00
// updated: 2026-12-23T15:55:18+08:00
// desc: 按音频进度分析九列频谱，保留暂停前画面并在后台释放解码器。

package net.tech30.pplayer

import android.app.KeyguardManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.graphics.*
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.*
import android.widget.RemoteViews
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors
import kotlin.math.*

/** Serialized decoder work, with only one outstanding frame and no access to the microphone. */
internal object WidgetMeter {
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var current: Meter? = null

    /** Reuse the last visible frame when a button state change replaces the entire widget.
     * @param track The track displayed by the new controls.
     * @return Last image for that track, or null if idle or locked. No exceptions. */
    fun snapshot(track: Track?): Bitmap? = current?.takeIf { it.track == track && it.awake() }?.image

    /** Bind only a playing track, or let its last peaks fall after a pause.
     * @param context Widget or service context.
     * @param engine Playback clock, null when paused.
     * @param track Installed widget's current track, null when removed.
     * @return Unit. No exceptions.
     */
    fun bind(context: Context, engine: PPlayer?, track: Track?) {
        val old = current
        if (old != null && old.track == track && (engine == null || engine === old.player)) {
            if (engine == null && old.paused == null) {
                old.paused = SystemClock.uptimeMillis()
                worker.execute { old.reader.close() }
            }
            if (engine == null || old.paused == null) return
        }
        old?.let {
            main.removeCallbacks(it)
            worker.execute { it.reader.close() }
        }
        current = if (engine != null && track != null)
            Meter(context.applicationContext, engine, track).also { main.post(it) } else null
    }

    private class Meter(val app: Context, val player: PPlayer, val track: Track) : Runnable {
        val reader = AudioFrames()
        var paused: Long? = null
        private val manager = AppWidgetManager.getInstance(app)
        private val component = ComponentName(app, PlaybackWidget::class.java)
        private val power = app.getSystemService(Context.POWER_SERVICE) as PowerManager
        private val lock = app.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        private val levels = FloatArray(9)
        private val peaks = FloatArray(9)
        private val until = LongArray(9)
        private var previous = 0L
        private var last = IntArray(18) { -1 }
        private var sleeping = false
        var image: Bitmap? = null
            private set

        /** Check whether the desktop can be viewed.
         * @return True when the screen is interactive and unlocked. No exceptions. */
        fun awake() = power.isInteractive && !lock.isKeyguardLocked

        /** Read the clock on the main thread and discard stale frames on source changes.
         * @return Unit. Decoder errors leave the idle icon in place. No exceptions. */
        override fun run() {
            if (current !== this) return
            val now = SystemClock.uptimeMillis()
            val stop = paused
            if (!awake()) {
                if (stop != null) return bind(app, null, null)
                if (!sleeping) {
                    worker.execute { reader.close() }
                    last.fill(-1)
                    image = null
                }
                sleeping = true
                main.postDelayed(this, 1000)
                return
            }
            sleeping = false
            if (stop != null) {
                val elapsed = (now - stop).coerceAtLeast(0L)
                publish(null, now, elapsed)
                if (elapsed >= 500 && last.all { it == 0 }) bind(app, null, null)
                else main.postDelayed(this, 100)
                return
            }
            val at = player.positionMs
            worker.execute {
                val frame = try { reader.read(app, track, at) } catch (_: Exception) {
                    reader.close()
                    null
                }
                main.post {
                    if (current !== this) return@post
                    if (paused == null && frame != null && awake()) publish(frame, SystemClock.uptimeMillis(), 0)
                    main.postDelayed(this, if (frame == null && paused == null) 1000L
                        else (100L - (SystemClock.uptimeMillis() - now)).coerceAtLeast(16L))
                }
            }
        }

        /** Keep levels in the same 63-row units as the large spectrum, quantize only for drawing.
         * @param sample Measured heights or null during the pause tail.
         * @param now Monotonic time in milliseconds.
         * @param elapsed Milliseconds since pause.
         * @return Unit. Launcher update failures are ignored and retried. */
        private fun publish(sample: FloatArray?, now: Long, elapsed: Long) {
            val rows = IntArray(18)
            for (i in levels.indices) {
                if (sample != null) {
                    levels[i] = max(sample[i], levels[i] - (now - previous) * .060f)
                    peaks[i] -= (now - max(previous, until[i])).coerceAtLeast(0) * PEAK_ROWS_PER_MS
                    if (levels[i] >= peaks[i]) {
                        peaks[i] = levels[i]
                        until[i] = now + 200
                    }
                }
                val level = levels[i] * (1f - elapsed / 500f).coerceAtLeast(0f)
                val peak = peaks[i] - (elapsed - 200L).coerceAtLeast(0L) * PEAK_ROWS_PER_MS
                rows[i] = (level * 16 / 63).roundToInt()
                rows[i+9] = (peak * 16 / 63).roundToInt().coerceAtLeast(0)
            }
            previous = now
            if (last.contentEquals(rows)) return
            val update = RemoteViews(app.packageName, R.layout.playback_widget)
            val next = if (rows.all { it == 0 }) null else draw(rows)
            if (next == null) update.setImageViewResource(R.id.widgetOpen, R.drawable.widget_idle)
            else update.setImageViewBitmap(R.id.widgetOpen, next)
            runCatching {
                manager.partiallyUpdateAppWidget(manager.getAppWidgetIds(component), update)
                image = next
                last = rows
            }
        }

        /** Paint segmented columns and a separate high-frequency marker on a small bitmap.
         * @param rows Nine heights followed by nine peaks.
         * @return A density-independent square for the launcher. No exceptions. */
        private fun draw(rows: IntArray): Bitmap {
            val bitmap = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.color = 0xff061d24.toInt()
            canvas.drawPath(Path().apply {
                addRoundRect(RectF(0f,0f,100f,100f), floatArrayOf(29f,29f,9f,9f,9f,9f,29f,29f), Path.Direction.CW)
            }, paint)
            for (i in 0..8) {
                val left = 11f + 9*i
                for (j in 0..16) {
                    val y = 80f - j*4
                    paint.color = when {
                        j > 0 && j == rows[9+i] -> if (i == 8) 0xfffff092.toInt() else Color.WHITE
                        j > 0 && j >= rows[i] -> 0xff10303a.toInt()
                        i == 8 -> 0xffffdc32.toInt()
                        else -> Color.rgb(j*15,232,250)
                    }
                    canvas.drawRect(left,y,left+6,y+3,paint)
                }
            }
            return bitmap
        }
    }
}

/** One local extractor per active track, owned exclusively by the meter worker. */
private class AudioFrames {
    private var extractor: MediaExtractor? = null
    private var decoder: MediaCodec? = null
    private var nextUs = -1L
    private var ended = false
    private var format = MediaFormat()
    private val raw = ByteBuffer.allocateDirect(256 * 1024)
    private val info = MediaCodec.BufferInfo()

    /** Release the sampling pipeline on pause, screen lock or track change.
     * @return Unit. No exceptions. */
    fun close() {
        runCatching { decoder?.release() }
        runCatching { extractor?.release() }
        decoder = null
        extractor = null
        nextUs = -1
        ended = false
    }

    /** Open the same local resource as the player without changing its playback position.
     * @param app Application context.
     * @param track Built-in or imported audio.
     * @return Selected audio extractor.
     * @throws Exception When the file or decoder cannot be opened. */
    private fun open(app: Context, track: Track): MediaExtractor {
        val source = MediaExtractor()
        extractor = source
        if (track.uri != null) source.setDataSource(app, track.uri, null)
        else app.resources.openRawResourceFd(track.resId).use {
            source.setDataSource(it.fileDescriptor, it.startOffset, it.length)
        }
        val index = (0 until source.trackCount).first {
            source.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        }
        source.selectTrack(index)
        format = source.getTrackFormat(index)
        val type = requireNotNull(format.getString(MediaFormat.KEY_MIME))
        if (type != "audio/raw") {
            val codec = MediaCodec.createDecoderByType(type)
            decoder = codec
            codec.configure(format, null, null, 0)
            codec.start()
        }
        return source
    }

    /** Advance an independent decoder to the requested position, seeking only on discontinuities.
     * @param app Application context.
     * @param track Current local audio.
     * @param at Player position in milliseconds.
     * @return Nine band levels, or null if no PCM became available within the bounded read.
     * @throws Exception When the platform extractor or codec fails. */
    fun read(app: Context, track: Track, at: Int): FloatArray? {
        val source = extractor ?: open(app, track)
        val target = at * 1000L
        val codec = decoder
        if (codec == null) {
            source.seekTo(target, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            raw.clear()
            val count = source.readSampleData(raw, 0)
            if (count < 2) return null
            raw.position(0)
            raw.limit(count)
            return analyze(raw)
        }
        if (nextUs < 0 || target < nextUs - 50000 || target - nextUs > 400000) {
            if (nextUs >= 0) codec.flush()
            source.seekTo((target - 60000).coerceAtLeast(0L), MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            ended = false
        }
        repeat(64) {
            val input = if (ended) -1 else codec.dequeueInputBuffer(1000)
            if (input >= 0) {
                val count = source.readSampleData(codec.getInputBuffer(input) ?: return null, 0)
                ended = count < 0
                codec.queueInputBuffer(input, 0, count.coerceAtLeast(0), source.sampleTime.coerceAtLeast(0L),
                    if (ended) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                if (!ended) source.advance()
            }
            val out = codec.dequeueOutputBuffer(info, 1500)
            if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) format = codec.outputFormat
            if (out >= 0) {
                try {
                    if (info.size > 1) {
                        nextUs = info.presentationTimeUs
                        if (nextUs >= target - 20000) return analyze(codec.getOutputBuffer(out) ?: return null)
                    }
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return null
                } finally {
                    codec.releaseOutputBuffer(out, false)
                }
            }
        }
        return null
    }

    private val bits = 10
    private val size = 1 shl bits
    private val real = DoubleArray(size)
    private val imag = DoubleArray(size)
    private val cosine = DoubleArray(size) { cos(2 * PI * it / size) }
    private val sine = DoubleArray(size) { sin(2 * PI * it / size) }
    private val cutoffs = intArrayOf(125, 250, 500, 1000, 2000, 4000, 6000, 8000)

    /** Apply a Hann window and a radix-2 FFT, keeping the final band for treble.
     * @param data Interleaved PCM from the current local decoder buffer.
     * @return Nine logarithmic peak amplitudes in the range 0 to 63.
     * @throws IllegalArgumentException If required audio format fields are absent. */
    private fun analyze(data: ByteBuffer): FloatArray {
        val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        val rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        val floating = format.containsKey("pcm-encoding") && format.getInteger("pcm-encoding") == android.media.AudioFormat.ENCODING_PCM_FLOAT
        data.order(ByteOrder.nativeOrder())
        val count = min(size, data.remaining() / channels / if (floating) 4 else 2)
        real.fill(0.0)
        imag.fill(0.0)
        if (count < 16) return FloatArray(9)
        for (i in 0 until count) {
            var value = 0.0
            repeat(channels) { value += if (floating) data.float.toDouble() else data.short / 32768.0 }
            real[Integer.reverse(i) ushr (32 - bits)] = value / channels * (.5 - .5 * cosine[i*size/count])
        }
        var half = 1
        while (half < size) {
            for (i in 0 until size step half*2) for (j in 0 until half) {
                val a = i+j
                val b = a+half
                val k = j*size/(2*half)
                val u = cosine[k]*real[b] + sine[k]*imag[b]
                val v = cosine[k]*imag[b] - sine[k]*real[b]
                real[b] = real[a]-u
                imag[b] = imag[a]-v
                real[a] += u
                imag[a] += v
            }
            half *= 2
        }
        val power = DoubleArray(9)
        var band = 0
        for (i in 1 until size/2) {
            val hz = i*rate/size
            while (band < 8 && hz >= min(cutoffs[band], (band+1)*rate/24)) band++
            power[band] = max(power[band], real[i]*real[i]+imag[i]*imag[i])
        }
        return FloatArray(9) { (63 + 20*log10(max(1e-6, 4*sqrt(power[it])/count))).toFloat().coerceIn(0f,63f) }
    }
}
