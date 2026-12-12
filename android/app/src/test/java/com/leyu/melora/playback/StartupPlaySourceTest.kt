package com.leyu.melora.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class StartupPlaySourceTest {
    @Test fun defaultIsLastPlayback() {
        val source = StartupPlaySource()
        assertEquals(StartupPlaySource.Kind.Last, source.kind)
        assertFalse(source.isConfigured)
        assertNull(source.queueId)
        assertEquals("上次播放", source.displayName)
    }

    @Test fun fixedSourcesRoundTrip() {
        for (kind in listOf(
            StartupPlaySource.Kind.Last,
            StartupPlaySource.Kind.Favorites,
            StartupPlaySource.Kind.Daily,
            StartupPlaySource.Kind.Guess,
        )) {
            val source = StartupPlaySource(kind)
            assertEquals(source, StartupPlaySource.restore(source.storageValue))
        }
    }

    @Test fun playlistAndBoardRoundTripWithSpecialCharactersInName() {
        val playlist = StartupPlaySource(
            kind = StartupPlaySource.Kind.FavoritePlaylist,
            id = "123:456",
            source = "kw",
            name = "深夜|驾驶:精选 v1",
            img = "https://example.com/a:b.jpg",
        )
        assertEquals(playlist, StartupPlaySource.restore(playlist.storageValue))
        assertEquals("playlist.kw.123:456", playlist.queueId)

        val board = StartupPlaySource(
            kind = StartupPlaySource.Kind.Board,
            id = "16",
            source = "kw",
            name = "酷我飙升榜",
        )
        assertEquals(board, StartupPlaySource.restore(board.storageValue))
        assertEquals("board.kw.16", board.queueId)
        assertTrue(board.isConfigured)
    }

    @Test fun queueIdsMatchExistingPlaybackConventions() {
        assertEquals(
            "library.favorites",
            StartupPlaySource(StartupPlaySource.Kind.Favorites).queueId,
        )
        assertEquals("discover.daily", StartupPlaySource(StartupPlaySource.Kind.Daily).queueId)
        assertEquals("discover.guess", StartupPlaySource(StartupPlaySource.Kind.Guess).queueId)
        assertEquals(
            "user_playlist.abc",
            StartupPlaySource(StartupPlaySource.Kind.UserPlaylist, id = "abc").queueId,
        )
    }

    @Test fun corruptedValuesFallBackToLastPlayback() {
        val invalid = listOf(
            null,
            "",
            "daily",
            "v2" + StartupPlaySource(StartupPlaySource.Kind.Daily).storageValue.drop(2),
            "v1",
            "v15:daily",
            "v15:daily0:0:0:0:extra",
            "v17:unknown0:0:0:0:",
            "v1x:daily0:0:0:0:",
            "v1-1:daily0:0:0:0:",
            "v199:daily0:0:0:0:",
        )
        for (raw in invalid) {
            assertEquals("raw=$raw", StartupPlaySource(), StartupPlaySource.restore(raw))
        }
    }

    @Test fun cacheFromTodayWithinTtlIsFresh() {
        val zone = ZoneId.of("Asia/Shanghai")
        val written = LocalDateTime.of(2026, 12, 12, 23, 50).atZone(zone).toInstant().toEpochMilli()
        val now = LocalDateTime.of(2026, 12, 12, 23, 59).atZone(zone).toInstant().toEpochMilli()
        assertTrue(isStartupCacheFresh(written, now, ttlMs = 15 * 60 * 1000L, zoneId = zone))
    }

    @Test fun cacheFromYesterdayIsStaleEvenWithinTtl() {
        val zone = ZoneId.of("Asia/Shanghai")
        // 昨晚 23:55 写入、今早 00:05 启动：只隔 10 分钟也必须刷新，不能播隔夜榜单。
        val written = LocalDateTime.of(2026, 12, 12, 23, 55).atZone(zone).toInstant().toEpochMilli()
        val now = LocalDateTime.of(2026, 12, 13, 0, 5).atZone(zone).toInstant().toEpochMilli()
        assertFalse(isStartupCacheFresh(written, now, ttlMs = 15 * 60 * 1000L, zoneId = zone))
    }

    @Test fun cacheOlderThanTtlIsStaleEvenOnTheSameDay() {
        val zone = ZoneId.of("Asia/Shanghai")
        val written = LocalDateTime.of(2026, 12, 12, 8, 0).atZone(zone).toInstant().toEpochMilli()
        val now = LocalDateTime.of(2026, 12, 12, 8, 16).atZone(zone).toInstant().toEpochMilli()
        assertFalse(isStartupCacheFresh(written, now, ttlMs = 15 * 60 * 1000L, zoneId = zone))
    }

    @Test fun missingOrFutureCacheTimestampIsStale() {
        val now = 1_800_000_000_000L
        assertFalse(isStartupCacheFresh(null, now, ttlMs = 900_000L))
        assertFalse(isStartupCacheFresh(0L, now, ttlMs = 900_000L))
        assertFalse(isStartupCacheFresh(now + 60_000L, now, ttlMs = 900_000L))
    }

    @Test fun configuredSourceMissingLocatorFallsBackToLastPlayback() {
        val noPlaylistId = StartupPlaySource(StartupPlaySource.Kind.UserPlaylist)
        assertEquals(StartupPlaySource(), StartupPlaySource.restore(noPlaylistId.storageValue))

        val noBoardPlatform = StartupPlaySource(StartupPlaySource.Kind.Board, id = "16")
        assertEquals(StartupPlaySource(), StartupPlaySource.restore(noBoardPlatform.storageValue))
    }
}
