package com.leyu.melora.playback

import java.time.Instant
import java.time.ZoneId

/**
 * 启动后自动播放的内容来源。
 *
 * 持久化格式为长度前缀字段串：`v1` 后依次跟 kind/id/source/name/img 五个
 * `长度:内容` 字段。歌单名、榜单名可能包含任意分隔符，长度前缀避免转义问题；
 * 解析对损坏、截断、未知 kind 一律容错为 [Last]，旧版本没有该设置时也是 [Last]。
 *
 * name/img 是选择当时的快照，仅用于设置页展示；实际播放时按 id/source 重新
 * 核对用户库/在线数据，歌单被删或取消收藏时视为失效并回退上次播放，
 * 不自动清除设置（恢复备份后仍可继续生效）。
 */
internal data class StartupPlaySource(
    val kind: Kind = Kind.Last,
    val id: String = "",
    val source: String = "",
    val name: String = "",
    val img: String? = null,
) {
    enum class Kind(val storageValue: String) {
        Last("last"),
        Favorites("favorites"),
        Daily("daily"),
        Guess("guess"),
        UserPlaylist("userPlaylist"),
        FavoritePlaylist("favoritePlaylist"),
        Board("board"),
    }

    /** 是否需要按指定来源加载（false 时走原有恢复上次队列逻辑）。 */
    val isConfigured: Boolean get() = kind != Kind.Last

    /** 与各页面现有播放约定一致的队列标识；[Kind.Last] 无队列。 */
    val queueId: String?
        get() = when (kind) {
            Kind.Last -> null
            Kind.Favorites -> "library.favorites"
            Kind.Daily -> "discover.daily"
            Kind.Guess -> "discover.guess"
            Kind.UserPlaylist -> "user_playlist.$id"
            Kind.FavoritePlaylist -> "playlist.$source.$id"
            Kind.Board -> "board.$source.$id"
        }

    /** 设置页展示名；指定歌单/榜单优先用选择时保存的名称快照。 */
    val displayName: String
        get() = when (kind) {
            Kind.Last -> "上次播放"
            Kind.Favorites -> "我的喜欢"
            Kind.Daily -> "每日推荐"
            Kind.Guess -> "猜你喜欢"
            Kind.UserPlaylist, Kind.FavoritePlaylist, Kind.Board -> name.ifBlank { "已失效的来源" }
        }

    val storageValue: String
        get() = buildString {
            append(VERSION)
            for (field in listOf(kind.storageValue, id, source, name, img.orEmpty())) {
                append(field.length).append(':').append(field)
            }
        }

    companion object {
        private const val VERSION = "v1"
        private const val FIELD_COUNT = 5

        fun restore(raw: String?): StartupPlaySource {
            if (raw.isNullOrBlank() || !raw.startsWith(VERSION)) return StartupPlaySource()
            var index = VERSION.length
            val fields = ArrayList<String>(FIELD_COUNT)
            repeat(FIELD_COUNT) {
                val colon = raw.indexOf(':', index)
                if (colon < 0) return StartupPlaySource()
                val length = raw.substring(index, colon).toIntOrNull() ?: return StartupPlaySource()
                val start = colon + 1
                if (length < 0 || start + length > raw.length) return StartupPlaySource()
                fields += raw.substring(start, start + length)
                index = start + length
            }
            if (index != raw.length) return StartupPlaySource()
            val kind = Kind.entries.firstOrNull { it.storageValue == fields[0] }
                ?: return StartupPlaySource()
            val parsed = StartupPlaySource(
                kind = kind,
                id = fields[1],
                source = fields[2],
                name = fields[3],
                img = fields[4].takeIf { it.isNotBlank() },
            )
            // 指定来源缺少定位字段时无法播放，按损坏设置处理。
            val valid = when (kind) {
                Kind.Last, Kind.Favorites, Kind.Daily, Kind.Guess -> true
                Kind.UserPlaylist -> parsed.id.isNotBlank()
                Kind.FavoritePlaylist, Kind.Board ->
                    parsed.id.isNotBlank() && parsed.source.isNotBlank()
            }
            return if (valid) parsed else StartupPlaySource()
        }
    }
}

/**
 * 启动播放的缓存新鲜度判定：只有与今天同一本地日期、且未超过 TTL 的缓存
 * 才可直接播放；跨天（哪怕只隔几分钟）或过期缓存必须联网刷新，
 * 刷新失败时才允许用旧缓存兜底，且不更新其写入时间，下次启动仍会重试刷新。
 */
internal fun isStartupCacheFresh(
    writtenAtMs: Long?,
    nowMs: Long,
    ttlMs: Long,
    zoneId: ZoneId = ZoneId.systemDefault(),
): Boolean {
    if (writtenAtMs == null || writtenAtMs <= 0L) return false
    val ageMs = nowMs - writtenAtMs
    if (ageMs < 0L || ageMs > ttlMs) return false
    val writtenDay = Instant.ofEpochMilli(writtenAtMs).atZone(zoneId).toLocalDate()
    val today = Instant.ofEpochMilli(nowMs).atZone(zoneId).toLocalDate()
    return writtenDay == today
}
