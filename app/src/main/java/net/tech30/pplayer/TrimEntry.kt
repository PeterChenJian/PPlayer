// TrimEntry.kt v1.9.18 | author: Peter | copyright (c) 2026 Peter
// created: 2026-12-23T14:26:32+08:00
// updated: 2026-12-23T14:26:32+08:00
// desc: 在当前音频上标记正文起止位置，预览和微调后应用到所属列表。

package net.tech30.pplayer

import android.app.Activity
import android.app.Dialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.Window
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import java.util.Locale

/** Keep draft offsets in the editor until the user applies them to this playlist. */
internal class TrimEntry(private val host: Activity, title: TextView, album: TextView?) {
    private val tablet = album != null
    private var phoneName: TextView? = null
    private val accent = if (tablet) 0xff62ead5.toInt() else 0xffff7175.toInt()
    private val muted = 0xffb8b6c1.toInt()
    private val tint = (accent and 0xffffff) or 0x1a000000
    private var dialog: Dialog? = null
    private var owner: Track? = null
    private val entry = text("", 12f, accent).apply {
        background = tile(tint, 20)
        gravity = Gravity.CENTER
        setPadding(dp(12),0,dp(12),0)
        visibility = View.GONE
        maxLines = 1
    }

    init {
        if (album != null) {
            val row = album.parent as LinearLayout
            album.maxWidth = dp(host.resources.configuration.screenWidthDp / 4)
            album.ellipsize = android.text.TextUtils.TruncateAt.END
            album.setPadding(0,0,dp(12),0)
            row.put(entry,-2,dp(40))
        } else {
            val parent = title.parent as LinearLayout
            val index = parent.indexOfChild(title)
            val row = row()
            if (host.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE) {
                parent.removeView(title)
                row.put(title, 0, -2, 1f)
            } else {
                val name = text("", 12f, muted).apply {
                    setSingleLine()
                    ellipsize = android.text.TextUtils.TruncateAt.END
                }
                phoneName = name
                row.put(name, 0, -2, 1f)
            }
            row.put(entry, -2, dp(40))
            parent.addView(row, index, LinearLayout.LayoutParams(-1,-2))
        }
    }

    /** Scale layout values. @param value Density independent pixels. @return Pixels. No exceptions. */
    private fun dp(value: Int) = (value * host.resources.displayMetrics.density + .5f).toInt()

    /** Format an offset. @param seconds Nonnegative seconds. @return Minutes and seconds. No exceptions. */
    private fun time(seconds: Int) = String.format(Locale.ROOT,"%02d:%02d",seconds / 60,seconds % 60)

    /** Create a rounded surface. @param color ARGB fill. @param radius Corner dp. @return Background. No exceptions. */
    private fun tile(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    /** Create a label. @param value Caption. @param size Text sp. @param color ARGB. @return Label. No exceptions. */
    private fun text(value: String, size: Float, color: Int = Color.WHITE) = TextView(host).apply {
        text = value
        textSize = size
        setTextColor(color)
        gravity = Gravity.CENTER_VERTICAL
    }

    /** Build a horizontal group. @return Centered row. No exceptions. */
    private fun row() = LinearLayout(host).apply { gravity = Gravity.CENTER_VERTICAL }

    /** Add a view. @param child New view. @param w Width. @param h Height. @param weight Flexible share. @return Unit. No exceptions. */
    private fun LinearLayout.put(child: View, w: Int, h: Int, weight: Float = 0f) {
        addView(child, LinearLayout.LayoutParams(w,h,weight))
    }

    /** Create a touch target. @param value Label. @param action Click handler. @return Button. No exceptions. */
    private fun action(value: String, action: () -> Unit) = text(value,14f,accent).apply {
        gravity = Gravity.CENTER
        background = tile(tint,12)
        isFocusable = true
        setOnClickListener { action() }
    }

    /** Bind only a prepared track, dismissing stale previews. @param service Current session. @return Unit. No exceptions. */
    fun update(service: PlaybackService?) {
        val model = service?.let { Library.get(host).playlist(it.listId) }
        val visible = model != null && service.player.isPrepared && service.durationMs > 0
        if (!visible || service?.currentTrack !== owner) close()
        entry.visibility = if (visible) View.VISIBLE else View.GONE
        phoneName?.text = model?.displayName(host)
        phoneName?.visibility = entry.visibility
        if (!visible || model == null || service == null) return
        entry.text = if (model.introSec + model.outroSec == 0) host.getString(R.string.trim)
            else host.getString(R.string.trim_badge,time(model.introSec),time(model.outroSec))
        entry.setOnClickListener { open(service,model) }
    }

    /** Stop auditioning on navigation. @return Unit. No exceptions. */
    fun close() { dialog?.dismiss() }

    /** Edit the current file while preserving the original offsets until apply.
     * @param service Playback owner. @param model Originating playlist. @return Unit. No exceptions. */
    private fun open(service: PlaybackService, model: PlaylistModel) {
        val track = service.currentTrack ?: return
        val length = service.durationMs
        if (dialog != null || length <= 0 || !service.player.isPrepared) return
        val offsets = intArrayOf(model.introSec,model.outroSec)
        val sheet = Dialog(host)
        sheet.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val column = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16),dp(18),dp(16),dp(20))
            background = tile(if (tablet) 0xff191b22.toInt() else 0xff211f25.toInt(),20)
        }
        val heading = row()
        heading.put(text(host.getString(R.string.trim_title),21f),0,-2,1f)
        heading.put(action("×") { sheet.dismiss() }.apply {
            textSize = 23f
            contentDescription = host.getString(R.string.cancel)
            background = tile(0x10ffffff,22)
            setTextColor(Color.WHITE)
        },dp(44),dp(44))
        column.put(heading,-1,-2)
        column.put(text(model.displayName(host)+" · "+track.displayTitle(host),13f,muted).apply {
            setSingleLine()
            ellipsize = android.text.TextUtils.TruncateAt.END
        },-1,dp(28))
        val controls = row()
        val play = ImageButton(host).apply {
            background = tile(0x13ffffff,22)
            imageTintList = ColorStateList.valueOf(Color.WHITE)
            setOnClickListener { service.toggle() }
        }
        controls.put(play,dp(44),dp(44))
        val now = text("",15f)
        controls.put(now,0,-2,1f)
        for (delta in listOf(-5000,5000)) {
            controls.put(ImageButton(host).apply {
                setImageResource(if (delta < 0) R.drawable.ic_replay_5 else R.drawable.ic_forward_5)
                contentDescription = host.getString(if (delta < 0) R.string.rewind_five else R.string.forward_five)
                imageTintList = ColorStateList.valueOf(Color.WHITE)
                setBackgroundColor(Color.TRANSPARENT)
                setOnClickListener { service.seek(service.positionMs + delta) }
            },dp(46),dp(46))
        }
        column.put(controls,-1,dp(64))
        val seek = TrimSeek(host,accent,offsets).apply {
            max = length
            contentDescription = host.getString(R.string.trim_seek)
        }
        column.put(seek,-1,dp(54))
        val times = row()
        times.put(text("00:00",12f,muted),-2,-2)
        times.put(text(host.getString(R.string.trim_seek),12f,muted).apply { gravity=Gravity.CENTER },0,-2,1f)
        times.put(text(time(length/1000),12f,muted),-2,-2)
        column.put(times,-1,dp(28))
        val cards = row()
        cards.setPadding(0,dp(12),0,dp(16))
        val values = Array(2) { text("",18f).apply { gravity = Gravity.CENTER } }
        val interval = text("",15f)
        val summary = text("",13f,muted)
        val applyButton = action(host.getString(R.string.trim_apply,model.tracks.size)) {
            if (service.currentTrack === track && service.listId == model.id) {
                model.introSec = offsets[0]
                model.outroSec = offsets[1]
                Library.get(host).save()
            }
            sheet.dismiss()
        }.apply {
            background = tile(accent,14)
            setTextColor(0xff15151b.toInt())
            textSize = 15f
        }
        /** Validate and display the draft. @return Unit. No exceptions. */
        fun render() {
            values.forEachIndexed { i,label -> label.text = time(offsets[i]) }
            val valid = (offsets[0].toLong()+offsets[1])*1000 < length
            applyButton.isEnabled = valid
            applyButton.alpha = if (valid) 1f else .4f
            interval.text = if (valid) time(offsets[0])+" – "+time(length/1000-offsets[1]) else "—"
            summary.text = if (valid) host.getString(R.string.trim_scope,time(offsets[0]),time(offsets[1]),model.displayName(host))
                else host.getString(R.string.trim_invalid)
            seek.invalidate()
        }
        for (i in 0..1) {
            val part = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(8),dp(10),dp(8),dp(10))
                background = tile(0x09ffffff,15).apply { setStroke(dp(1),0x14ffffff) }
            }
            val label = host.getString(if (i==0) R.string.trim_intro else R.string.trim_outro)
            part.put(text(label,14f),-1,dp(28))
            val adjust = row()
            for (delta in listOf(-1,1)) {
                if (delta==1) adjust.put(values[i],0,-2,1f)
                adjust.put(action(if (delta<0) "−" else "+") {
                    offsets[i] = (offsets[i]+delta).coerceIn(0,length/1000)
                    render()
                }.apply {
                    contentDescription = label + " " + host.getString(if (delta<0) R.string.trim_less else R.string.trim_more)
                    textSize = 19f
                    background = tile(0x0dffffff,10)
                    setTextColor(Color.WHITE)
                },dp(34),dp(42))
            }
            part.put(adjust,-1,dp(62))
            part.put(action(host.getString(if (i==0) R.string.trim_start else R.string.trim_end)) {
                val point = if (i==0) service.positionMs else length-service.positionMs
                offsets[i] = ((point.toLong()+500)/1000).toInt()
                render()
            },-1,dp(46))
            if (i==1) cards.put(View(host),dp(10),1)
            cards.put(part,0,-2,1f)
        }
        column.put(cards,-1,-2)
        val range = row()
        range.put(interval,0,-2,1f)
        range.put(text(host.getString(R.string.trim_range),13f,muted),-2,-2)
        column.put(range,-1,dp(32))
        summary.setPadding(0,0,0,dp(20))
        column.put(summary,-1,-2)
        val actions = row()
        actions.put(action(host.getString(R.string.trim_reset)) {
            offsets.fill(0)
            render()
        }.apply { setTextColor(muted); setBackgroundColor(Color.TRANSPARENT) },dp(88),dp(50))
        actions.put(applyButton,0,dp(52),1f)
        column.put(actions,-1,-2)
        var dragging = false
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            /** Preview cursor text. @param bar Source. @param progress Milliseconds. @param fromUser Manual. @return Unit. No exceptions. */
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                now.text = "  "+time(progress/1000)+" / "+time(length/1000)
                if (fromUser && !dragging) service.seek(progress)
            }
            /** Suspend tick updates. @param bar Timeline. @return Unit. No exceptions. */
            override fun onStartTrackingTouch(bar: SeekBar) { dragging = true }
            /** Seek once after dragging. @param bar Timeline. @return Unit. No exceptions. */
            override fun onStopTrackingTouch(bar: SeekBar) { dragging = false; service.seek(bar.progress) }
        })
        val tick = object : Runnable {
            /** Follow the service only while visible. @return Unit. No exceptions. */
            override fun run() {
                if (!sheet.isShowing) return
                if (!dragging) seek.progress = service.positionMs
                val playing = service.player.isPlaying
                play.setImageResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play)
                play.contentDescription = host.getString(if (playing) R.string.pause else R.string.play)
                column.postDelayed(this,150L)
            }
        }
        now.text = "  00:00 / "+time(length/1000)
        val waveReader = Thread {
            val samples = TrimWaveform.read(host.applicationContext,track,length)
            if (samples != null) seek.post {
                if (sheet.isShowing) {
                    seek.peaks = samples
                    seek.invalidate()
                }
            }
        }
        sheet.setContentView(ScrollView(host).apply {
            isFillViewport = tablet
            addView(column)
        })
        sheet.setOnDismissListener {
            waveReader.interrupt()
            column.removeCallbacks(tick)
            dialog = null
            owner = null
            if (service.previewing) service.preview(false)
        }
        dialog = sheet
        owner = track
        service.preview(true)
        render()
        sheet.show()
        sheet.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setGravity(if (tablet) Gravity.END else Gravity.BOTTOM)
            setDimAmount(if (tablet) .12f else .36f)
            setLayout(if (tablet) dp((host.resources.configuration.screenWidthDp * 100 / 243).coerceIn(344,520)) else -1,-2)
        }
        waveReader.start()
        tick.run()
    }
}

/** Draw the playable portion over a touch and keyboard accessible seek bar. */
private class TrimSeek(host: Activity, private val accent: Int, private val offsets: IntArray) : SeekBar(host) {
    var peaks: FloatArray? = null
    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    init {
        progressDrawable = ColorDrawable(Color.TRANSPARENT)
        thumb = ColorDrawable(Color.TRANSPARENT)
    }
    /** Draw time ticks and cursor. @param canvas Current frame. @return Unit. No exceptions. */
    override fun onDraw(canvas: android.graphics.Canvas) {
        super.onDraw(canvas)
        val w = width-paddingLeft-paddingRight
        val h = height.toFloat()
        paint.strokeWidth = w / 160f
        val peak = peaks?.maxOrNull()?.coerceAtLeast(1f) ?: 1f
        for (i in 0..90) {
            val at = max.toLong()*i/90
            paint.color = if (at < offsets[0]*1000L || at > max-offsets[1]*1000L) 0x35ffffff else accent
            val x = paddingLeft+w*i/90f
            val size = peaks?.let { .035f + .4f * kotlin.math.sqrt(it[i] / peak) }
                ?: if (i%10==0) .42f else if (i%5==0) .315f else .2f
            val half = h * size
            canvas.drawLine(x,h/2-half,x,h/2+half,paint)
        }
        paint.color = Color.WHITE
        val x = paddingLeft+w*(progress.toFloat()/max.coerceAtLeast(1))
        canvas.drawLine(x,0f,x,h,paint)
        canvas.drawCircle(x,h*.08f,h*.08f,paint)
    }
}
