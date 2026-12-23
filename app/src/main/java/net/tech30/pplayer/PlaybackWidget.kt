// PlaybackWidget.kt v1.9.25 | author: Peter | copyright (c) 2026 Peter
// created: 2026-12-15T15:03:55+08:00
// updated: 2026-12-23T15:55:18+08:00
// desc: 跟踪已安装组件与播放器，刷新按钮时保留同一音轨的频谱画面。

package net.tech30.pplayer

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.RemoteViews

/** 由应用和桌面共同读取的本地续播信息。 */
internal data class PlaybackResume(
    val tracks: List<Track>, val index: Int, val position: Int, val duration: Int,
    val list: String, val playing: Boolean = false, val mode: RepeatMode = RepeatMode.OFF, val speed: Float = 1f,
) {
    companion object {
        /**
         * 将旧全局记录归入最后的本地列表，按曲目标识重新匹配排序后的队列。
         * @param context 应用上下文
         * @param requested 指定列表，默认读取当前列表
         * @param source 已有队列，组件冷启动时从库中重建
         * @return 列表记录，曲目失效时停在首项，无额外异常
         */
        fun read(context: Context, requested: String? = null, source: List<Track>? = null): PlaybackResume {
            val prefs = context.getSharedPreferences("playback_resume", Context.MODE_PRIVATE)
            val local = Library.get(context).current
            val id = requested ?: local.id
            val tracks = source ?: local.sortedTracks()
            val record = runCatching { org.json.JSONObject(prefs.getString("record:$id", "{}") ?: "{}") }
                .getOrElse { org.json.JSONObject() }
            val migrate = !prefs.contains("active") && prefs.getInt("book", 0) == 0 && id == local.id
            val key = if (migrate) prefs.getString("key", null) else record.optString("key")
            val index = tracks.indexOfFirst {
                it.key == key || (it.isBuiltIn && key == "res:${it.originalResId}")
            }
            val mode = RepeatMode.values().firstOrNull { it.name == record.optString("mode") } ?: RepeatMode.OFF
            val speed = record.optDouble("speed", 1.0).toFloat().coerceIn(0.5f, 2f)
            if (index < 0) return PlaybackResume(tracks, 0, 0, 0, id, mode = mode, speed = speed)
            return PlaybackResume(tracks, index,
                if (migrate) prefs.getInt("position", 0) else record.optInt("position"),
                if (migrate) prefs.getInt("duration", 0) else record.optInt("duration"),
                id, record.optBoolean("playing"), mode, speed)
        }
    }
}

class PlaybackWidget : AppWidgetProvider() {
    /**
     * 新增或重建组件时，恢复曲名并接入当前音轨的实时采样。
     * @param context 接收广播的上下文
     * @param appWidgetManager 系统组件管理器
     * @param appWidgetIds 本次需要更新的实例
     * @return Unit，无额外异常
     */
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val state = latest ?: PlaybackResume.read(context).let {
            State(it.tracks.getOrNull(it.index), false)
        }
        latest = state
        appWidgetManager.updateAppWidget(appWidgetIds, render(context, state))
        WidgetMeter.bind(context, engine, state.track)
    }

    /** 最后一个桌面组件移除时终止采样。
     * @param context 广播上下文
     * @return Unit，无异常
     */
    override fun onDisabled(context: Context) {
        WidgetMeter.bind(context, null, null)
    }

    private data class State(val track: Track?, val playing: Boolean, val loading: Boolean = false)

    companion object {
        private var latest: State? = null
        private var engine: PPlayer? = null

        /**
         * 保留标题与播控状态，仅在组件存在时绑定实际播放的音轨。
         * @param service 当前播放服务
         * @param playing 是否处于播放或缓冲状态
         * @return Unit，无额外异常
         */
        fun sync(service: PlaybackService, playing: Boolean) {
            val state = State(service.currentTrack, playing, playing && service.isLoading)
            latest = state
            val manager = AppWidgetManager.getInstance(service)
            val ids = manager.getAppWidgetIds(ComponentName(service, PlaybackWidget::class.java))
            engine = service.player.takeIf { playing && !state.loading }
            if (ids.isNotEmpty()) manager.updateAppWidget(ids, render(service, state))
            WidgetMeter.bind(service, engine, state.track.takeIf { ids.isNotEmpty() })
        }

        /**
         * 生成桌面播控的显式不可变意图，支持从后台唤起播放。
         * @param context 创建意图的应用上下文
         * @param action 播放服务支持的操作
         * @return 对应操作的 PendingIntent，无额外异常
         */
        private fun control(context: Context, action: String): PendingIntent {
            val intent = Intent(context, PlaybackService::class.java).setAction(action)
            return if (Build.VERSION.SDK_INT >= 26)
                PendingIntent.getForegroundService(context, 1, intent, PendingIntent.FLAG_IMMUTABLE)
            else PendingIntent.getService(context, 1, intent, PendingIntent.FLAG_IMMUTABLE)
        }

        /**
         * 绑定同曲最后一帧以避免暂停时闪烁，同步播放器语言、标题和五键播控，空列表引导用户打开应用。
         * @param context 组件或播放服务上下文
         * @param state 当前播放快照
         * @return 可供桌面启动器展示的 RemoteViews，无额外异常
         */
        private fun render(context: Context, state: State): RemoteViews {
            val ui = if (Build.VERSION.SDK_INT >= 33) {
                val locales = context.getSystemService(android.app.LocaleManager::class.java).applicationLocales
                if (locales.isEmpty) context else context.createConfigurationContext(
                    android.content.res.Configuration().apply { setLocales(locales) }
                )
            } else AppLanguage.wrap(context)
            val open = PendingIntent.getActivity(context, 0,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE)
            return RemoteViews(context.packageName, R.layout.playback_widget).apply {
                setContentDescription(R.id.widgetRewind, ui.getString(R.string.rewind_five))
                setContentDescription(R.id.widgetForward, ui.getString(R.string.forward_five))
                setContentDescription(R.id.widgetPrevious, ui.getString(R.string.previous))
                setContentDescription(R.id.widgetNext, ui.getString(R.string.next))
                setTextViewText(R.id.widgetTitle, state.track?.displayTitle(ui) ?: ui.getString(R.string.empty_list_cannot_play))
                val frame = WidgetMeter.snapshot(state.track)
                if (frame == null) setImageViewResource(R.id.widgetOpen, R.drawable.widget_idle)
                else setImageViewBitmap(R.id.widgetOpen, frame)
                setViewVisibility(R.id.widgetLoading, if (state.loading) android.view.View.VISIBLE else android.view.View.GONE)
                setImageViewResource(R.id.widgetToggle, when {
                    state.loading -> android.R.color.transparent
                    state.playing -> R.drawable.widget_pause
                    else -> R.drawable.widget_play
                })
                setOnClickPendingIntent(R.id.widgetTitle, open)
                setContentDescription(R.id.widgetToggle, ui.getString(if (state.loading) R.string.play_loading else if (state.playing) R.string.pause else R.string.play))
                setOnClickPendingIntent(R.id.widgetOpen, open)
                for ((view, action) in listOf(
                    R.id.widgetPrevious to PlaybackService.ACTION_PREVIOUS,
                    R.id.widgetRewind to PlaybackService.ACTION_REWIND,
                    R.id.widgetForward to PlaybackService.ACTION_FORWARD,
                    R.id.widgetToggle to PlaybackService.ACTION_TOGGLE,
                    R.id.widgetNext to PlaybackService.ACTION_NEXT,
                )) setOnClickPendingIntent(view, if (state.track == null) open else control(context, action))
            }
        }
    }
}
