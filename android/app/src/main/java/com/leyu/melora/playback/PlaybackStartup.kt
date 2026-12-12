package com.leyu.melora.playback

import kotlinx.coroutines.CancellationException

/** 没有保存内容与快照不可读必须区分；后者不能被最近播放覆盖。 */
internal enum class QueueRestoreResult { Empty, Restored, Unavailable }

/** 自动播放属于本次连接；用户点歌、清空或退出后不能再恢复这个自动意图。主线程使用。 */
internal class PlaybackStartup {
    private var cancelled = false

    fun beginConnection(allowAutoPlay: Boolean = true) { cancelled = !allowAutoPlay }

    fun cancelAutoPlay() { cancelled = true }

    fun restore(
        autoPlay: Boolean,
        hasPendingPlayback: () -> Boolean,
        restoreQueue: (autoPlay: Boolean) -> QueueRestoreResult,
        playRecents: () -> Unit,
    ): QueueRestoreResult {
        fun mayAutoPlay() = autoPlay && !cancelled && !hasPendingPlayback()
        val result = restoreQueue(mayAutoPlay())
        // 只由真实恢复结果决定兜底；连接耗时和界面暂时显示的空队列不构成依据。
        if (result == QueueRestoreResult.Empty && mayAutoPlay()) playRecents()
        return result
    }

    /**
     * 冷启动按指定来源自动播放：加载成功且非空时从第一首播；
     * 加载失败或为空时回退 [fallback]（上次播放），不静默无声。
     *
     * 开关关闭、用户已取消（手动点歌/清空/退出）或已有待播请求时不加载、不抢播；
     * 加载期间用户介入同样放弃结果，连回退也不执行。返回是否已处理本次自动播放
     * （播了指定来源或已回退），false 表示调用方应走原有恢复逻辑。
     */
    suspend fun <T> playConfiguredSource(
        autoPlay: Boolean,
        hasPendingPlayback: () -> Boolean,
        load: suspend () -> List<T>,
        play: (List<T>) -> Unit,
        fallback: () -> Unit,
    ): Boolean {
        fun mayAutoPlay() = autoPlay && !cancelled && !hasPendingPlayback()
        if (!mayAutoPlay()) return false
        val songs = try {
            load()
        } catch (cancelledLoad: CancellationException) {
            throw cancelledLoad
        } catch (_: Exception) {
            emptyList()
        }
        // 加载耗时期间用户可能已点歌或清空，旧结果不能抢播，回退也不能覆盖用户意图。
        if (!mayAutoPlay()) return true
        if (songs.isEmpty()) fallback() else play(songs)
        return true
    }
}
