package com.leyu.melora.playback

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import android.view.KeyEvent

/**
 * 车机私有媒体广播兜底（移植自 shiyin-music issue #15 的同名接收器）。
 *
 * 背景：前台 KeyEvent 兜底对部分车机无效（方控根本不派 KeyEvent）；而不少国产
 * 车机/方向盘 CAN 桥接固件用的是 AOSP 原生音乐（com.android.music）遗留的
 * 「服务命令广播」事实标准——很多改装车机、方控盒子的切歌指令至今仍以它下发。
 * 另外 Manifest 静态注册的 ACTION_MEDIA_BUTTON receiver 在 targetSdk 26+ 收不到
 * 隐式广播（不在 Android 8+ 隐式广播豁免清单），部分固件直接广播 MEDIA_BUTTON
 * 给所有应用，这里用运行时注册补上。
 *
 * 接收两类广播（由 MeloraApplication 进程级运行时注册，App 存活期间一直有效，
 * 前台/后台都能收到）：
 * 1. `com.android.music.musicservicecommand` 及其带动作后缀的变体
 *    （.next/.previous/.togglepause/.pause/.play）：命令经 extra `"command"`
 *    或动作后缀携带；
 * 2. `android.intent.action.MEDIA_BUTTON`：KeyEvent 经 [Intent.EXTRA_KEY_EVENT]
 *    携带，只响应首次 ACTION_DOWN。
 *
 * 两条路都汇入 [CarMediaKeyDispatcher]，与前台 KeyEvent 兜底共用同一份映射与
 * 300ms 去重闸门，同一次按键双通道到达时只执行一次。
 */
internal class CarMediaBroadcastReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_MEDIA_BUTTON -> handleMediaButton(intent)
            else -> handleServiceCommand(intent)
        }
    }

    /** MEDIA_BUTTON 广播：KeyEvent 在 extra 里，映射逻辑与前台兜底共用。 */
    private fun handleMediaButton(intent: Intent) {
        val event = intent.getParcelableExtraCompat(KeyEvent::class.java, Intent.EXTRA_KEY_EVENT)
        if (event == null) {
            Log.i(CAR_MEDIA_KEY_TAG, "[广播] MEDIA_BUTTON 无 KeyEvent extra，忽略")
            return
        }
        val action = carMediaActionForKeyCode(event.keyCode)
        if (action == null) {
            CarMediaKeyDispatcher.logUnmappedKeyCodeOnce(event.keyCode, "广播MEDIA_BUTTON")
            return
        }
        val firstDown = event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0
        Log.i(
            CAR_MEDIA_KEY_TAG,
            "[广播] MEDIA_BUTTON keyCode=${event.keyCode} action=${event.action} " +
                "repeat=${event.repeatCount} ${if (firstDown) "→ $action" else "→ 忽略（非首次按下）"}",
        )
        if (firstDown) {
            CarMediaKeyDispatcher.dispatch(action, "广播MEDIA_BUTTON")
        }
    }

    /** musicservicecommand 及其变体：动作后缀优先，其次 command extra。 */
    private fun handleServiceCommand(intent: Intent) {
        val actionName = intent.action.orEmpty()
        val command = serviceCommandExtra(intent)
        val action = carMediaActionForServiceCommand(actionName, command)
        if (action == null) {
            // 命令取不到也留一行日志：车机固件若用了别的 extra 名，靠它发现。
            Log.i(
                CAR_MEDIA_KEY_TAG,
                "[广播] musicservicecommand 无法识别 action=$actionName command=$command（忽略）",
            )
            return
        }
        Log.i(CAR_MEDIA_KEY_TAG, "[广播] musicservicecommand action=$actionName → $action")
        CarMediaKeyDispatcher.dispatch(action, "广播musicservicecommand")
    }

    /** [getParcelableExtra] 的 API 33 前后兼容封装。 */
    private fun <T : android.os.Parcelable> Intent.getParcelableExtraCompat(
        clazz: Class<T>,
        name: String,
    ): T? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            getParcelableExtra(name, clazz)
        } else {
            @Suppress("DEPRECATION")
            getParcelableExtra(name)
        }
}
