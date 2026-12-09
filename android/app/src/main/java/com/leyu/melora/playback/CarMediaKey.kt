package com.leyu.melora.playback

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent

/** 车机媒体键统一日志 TAG：`adb logcat -s CarMediaKey` 即可看到车机到底派发了什么。 */
internal const val CAR_MEDIA_KEY_TAG = "CarMediaKey"

/** 外部播控动作：方向盘/扶手箱按键、车机私有广播最终都收敛到这六个动作。 */
internal enum class CarMediaAction {
    TogglePlay,
    Play,
    Pause,
    Next,
    Previous,
    Stop,
}

/**
 * 外部播控指令去重闸门（移植自 shiyin-music issue #15 的 CarMediaControlGate）。
 *
 * 同一次物理按键可能经两条兜底路径先后到达（例如车机固件既给前台 Activity 派
 * KeyEvent、又广播 MEDIA_BUTTON），不去重就会一次跳两首。同一动作在 [windowMs]
 * 内只放行第一次；双通道转发通常在几十毫秒内先后到达，人类连按的间隔远大于此。
 */
internal class CarMediaControlGate(
    private val windowMs: Long = DEFAULT_WINDOW_MS,
    private val nowMillis: () -> Long = SystemClock::elapsedRealtime,
) {
    private val lastRunAt = mutableMapOf<CarMediaAction, Long>()

    @Synchronized
    fun shouldRun(action: CarMediaAction): Boolean {
        val now = nowMillis()
        val last = lastRunAt[action]
        if (last != null && now - last in 0 until windowMs) return false
        lastRunAt[action] = now
        return true
    }

    companion object {
        const val DEFAULT_WINDOW_MS = 300L
    }
}

/** 标准媒体键码 → 播控动作；厂商私有键码不在表内（返回 null，调用方留痕）。 */
internal fun carMediaActionForKeyCode(keyCode: Int): CarMediaAction? = when (keyCode) {
    KeyEvent.KEYCODE_MEDIA_NEXT -> CarMediaAction.Next
    KeyEvent.KEYCODE_MEDIA_PREVIOUS -> CarMediaAction.Previous
    KeyEvent.KEYCODE_MEDIA_PLAY -> CarMediaAction.Play
    KeyEvent.KEYCODE_MEDIA_PAUSE -> CarMediaAction.Pause
    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK -> CarMediaAction.TogglePlay
    KeyEvent.KEYCODE_MEDIA_STOP -> CarMediaAction.Stop
    else -> null
}

/** AOSP 原生音乐（com.android.music）服务命令广播的 action。 */
internal const val ACTION_MUSIC_SERVICE_COMMAND = "com.android.music.musicservicecommand"

private const val EXTRA_COMMAND = "command"

/**
 * musicservicecommand 及其带动作后缀的变体 → 播控动作：动作后缀优先，其次
 * extra `"command"`（next/previous/togglepause/pause/play/stop）。
 * 两者都取不到返回 null（车机固件可能用了别的 extra 名，调用方据此留痕排查）。
 */
internal fun carMediaActionForServiceCommand(action: String?, command: String?): CarMediaAction? =
    when (action) {
        "$ACTION_MUSIC_SERVICE_COMMAND.next" -> CarMediaAction.Next
        "$ACTION_MUSIC_SERVICE_COMMAND.previous" -> CarMediaAction.Previous
        "$ACTION_MUSIC_SERVICE_COMMAND.togglepause" -> CarMediaAction.TogglePlay
        "$ACTION_MUSIC_SERVICE_COMMAND.pause" -> CarMediaAction.Pause
        "$ACTION_MUSIC_SERVICE_COMMAND.play" -> CarMediaAction.Play
        else -> when (command) {
            "next" -> CarMediaAction.Next
            "previous" -> CarMediaAction.Previous
            "togglepause" -> CarMediaAction.TogglePlay
            "pause" -> CarMediaAction.Pause
            "play" -> CarMediaAction.Play
            "stop" -> CarMediaAction.Stop
            else -> null
        }
    }

internal fun serviceCommandExtra(intent: android.content.Intent): String? =
    intent.getStringExtra(EXTRA_COMMAND)

/**
 * 车机方向盘媒体键的进程级分发点。
 *
 * Melora 的标准路径是 Media3 MediaSession（PlaybackService）：通知栏、锁屏、蓝牙
 * AVRCP、Android Auto 都经它到达 ExoPlayer，本来就能切歌。但不少国产车机的方向盘
 * 按键不走媒体会话路由，只会以以下两种方式之一到达应用，MediaSession 收不到，
 * 表现为方控完全无效（shiyin-music issue #15 在 Flyme Auto / Android 11 实测）：
 * 1. 前台 Activity 的 KeyEvent（[handleKeyEvent]，由 MainActivity 现有的
 *    Window.Callback.dispatchKeyEvent 接入）；
 * 2. 车机私有广播（[CarMediaBroadcastReceiver]：com.android.music 服务命令广播与
 *    ACTION_MEDIA_BUTTON 广播，进程级运行时注册，前台/后台都能收到）。
 *
 * 两条兜底路径共用本分发点与 [CarMediaControlGate]，最终直接调用进程内的
 * [PlaybackController]（Melora 是原生应用，无需 shiyin 的 Flutter MethodChannel
 * 中转）。PlaybackController 的 MediaController 操作必须在主线程执行，广播回调
 * 线程不保证是主线程，统一经主线程 Handler 派发。
 */
internal object CarMediaKeyDispatcher {
    private val gate = CarMediaControlGate()
    private val mainHandler = Handler(Looper.getMainLooper())

    /** 未映射按键的诊断日志去重：每个 keyCode 只打一行，避免长按刷屏。 */
    private val loggedUnmappedKeyCodes = mutableSetOf<Int>()

    /**
     * 前台 KeyEvent 兜底。
     *
     * @return true 表示已消费（调用方应直接返回 true，避免事件继续走系统默认
     * 路径被二次处理）；false 表示不是媒体键、或不是首次按下（ACTION_UP、长按
     * 重复），交回原有派发链。
     */
    fun handleKeyEvent(event: KeyEvent): Boolean {
        val action = carMediaActionForKeyCode(event.keyCode)
        if (action == null) {
            // 部分车机用厂商私有键码派发方控：映射表不认识也要留痕（每个
            // keyCode 只记一次），否则真机排查时完全没日志，无从补映射。
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                logUnmappedKeyCodeOnce(event.keyCode, "前台KeyEvent")
            }
            return false
        }
        val firstDown = event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0
        // 所有被识别的媒体键都记日志（含 ACTION_UP / 长按重复），真机排查时
        // 即可区分：有日志但不响应 = 非首次按下；完全没日志 = 车机根本没把
        // 方控派发到前台 Activity（走私有广播/媒体中心，见广播兜底）。
        Log.i(
            CAR_MEDIA_KEY_TAG,
            "keyCode=${event.keyCode} action=${event.action} repeat=${event.repeatCount} " +
                (if (firstDown) "→ $action" else "→ 忽略（非首次按下）"),
        )
        if (!firstDown) return false
        dispatch(action, "前台KeyEvent")
        return true
    }

    /** 记录一次「到达但未映射」的按键（每个 keyCode 只记一次）。 */
    fun logUnmappedKeyCodeOnce(keyCode: Int, source: String) {
        synchronized(loggedUnmappedKeyCodes) {
            if (!loggedUnmappedKeyCodes.add(keyCode)) return
        }
        Log.i(CAR_MEDIA_KEY_TAG, "[$source] 未映射按键 keyCode=$keyCode（首次出现，已记录）")
    }

    /** 经去重闸门向 PlaybackController 派发一次播控指令（保证主线程执行）。 */
    fun dispatch(action: CarMediaAction, source: String) {
        if (!gate.shouldRun(action)) {
            Log.i(CAR_MEDIA_KEY_TAG, "[$source] $action 与上一次同动作间隔过短，去重丢弃")
            return
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            execute(action, source)
        } else {
            mainHandler.post { execute(action, source) }
        }
    }

    private fun execute(action: CarMediaAction, source: String) {
        Log.i(CAR_MEDIA_KEY_TAG, "[$source] 执行 $action")
        // 媒体键是外部输入：控制器未连接/队列为空时各播控方法自身即为空操作，
        // 任何异常也不能冒泡影响 Activity 派发或广播接收。
        runCatching {
            when (action) {
                CarMediaAction.Next -> PlaybackController.next()
                CarMediaAction.Previous -> PlaybackController.previous()
                CarMediaAction.TogglePlay -> PlaybackController.toggle()
                CarMediaAction.Play -> PlaybackController.play()
                CarMediaAction.Pause -> PlaybackController.pause()
                // STOP 在 Melora 没有「释放控制器」的对应语义（那是通知退出做的事），
                // 落到暂停：可恢复、不丢队列，与桌面歌词/系统媒体键的常见实现一致。
                CarMediaAction.Stop -> PlaybackController.pause()
            }
        }.onFailure {
            Log.w(CAR_MEDIA_KEY_TAG, "[$source] 执行 $action 失败: ${it.message}")
        }
    }
}
