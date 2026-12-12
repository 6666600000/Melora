package com.leyu.melora.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class StartupRandomPoolTest {
    private val daily = StartupPlaySource(StartupPlaySource.Kind.Daily)
    private val guess = StartupPlaySource(StartupPlaySource.Kind.Guess)
    private val favorites = StartupPlaySource(StartupPlaySource.Kind.Favorites)
    private val playlist = StartupPlaySource(
        kind = StartupPlaySource.Kind.UserPlaylist,
        id = "p1",
        name = "深夜|驾驶:精选",
    )
    private val board = StartupPlaySource(
        kind = StartupPlaySource.Kind.Board,
        id = "16",
        source = "kw",
        name = "酷我飙升榜",
    )

    @Test fun poolRoundTripsAndDedupesByIdentity() {
        val pool = listOf(daily, playlist, board, daily)
        val restored = StartupSourcePool.restore(StartupSourcePool.encode(pool))
        assertEquals(listOf(daily, playlist, board), restored)
        // 同身份但名称快照不同（歌单改名）仍视为同一条目。
        val renamed = playlist.copy(name = "新名字")
        assertEquals(
            listOf(playlist),
            StartupSourcePool.restore(StartupSourcePool.encode(listOf(playlist, renamed))),
        )
    }

    @Test fun poolRestoreDropsCorruptedEntries() {
        assertEquals(emptyList<StartupPlaySource>(), StartupSourcePool.restore(null))
        assertEquals(emptyList<StartupPlaySource>(), StartupSourcePool.restore(""))
        assertEquals(emptyList<StartupPlaySource>(), StartupSourcePool.restore("daily"))
        assertEquals(emptyList<StartupPlaySource>(), StartupSourcePool.restore("p2" + "0:"))
        // 一条损坏、一条完好：只保留完好的，不把坏数据误读成「上次播放」。
        val good = daily.storageValue
        val raw = "p1" + "3:bad" + "${good.length}:$good" + "99:truncated"
        assertEquals(listOf(daily), StartupSourcePool.restore(raw))
    }

    @Test fun toggleAddsRemovesAndRefusesRemovingLast() {
        val one = toggleStartupPoolSource(emptyList(), daily)
        assertEquals(listOf(daily), one)
        val two = toggleStartupPoolSource(one!!, guess)
        assertEquals(listOf(daily, guess), two)
        assertEquals(listOf(guess), toggleStartupPoolSource(two!!, daily))
        // 池子至少保留 1 个。
        assertNull(toggleStartupPoolSource(listOf(daily), daily))
        // 同身份条目按身份取消，与名称快照无关。
        assertEquals(
            listOf(daily),
            toggleStartupPoolSource(listOf(daily, playlist), playlist.copy(name = "改名后")),
        )
    }

    @Test fun pickNeverRepeatsLastPickedWhenPoolHasAlternatives() {
        val pool = listOf(daily, guess, favorites)
        val random = Random(42)
        repeat(200) {
            val picked = pickStartupRandomSource(pool, lastPicked = daily, isValid = { true }, random)
            assertTrue(picked == guess || picked == favorites)
        }
    }

    @Test fun pickWithSingleEntryAlwaysReturnsIt() {
        repeat(20) {
            assertEquals(
                daily,
                pickStartupRandomSource(listOf(daily), lastPicked = daily, isValid = { true }, Random(it)),
            )
        }
    }

    @Test fun pickSkipsInvalidEntries() {
        val pool = listOf(playlist, daily)
        repeat(20) {
            assertEquals(
                daily,
                pickStartupRandomSource(
                    pool,
                    lastPicked = null,
                    isValid = { it.kind != StartupPlaySource.Kind.UserPlaylist },
                    random = Random(it),
                ),
            )
        }
        // 上次抽到的已失效且只剩一个有效项时，固定抽有效项。
        assertEquals(
            daily,
            pickStartupRandomSource(
                pool,
                lastPicked = daily,
                isValid = { it.kind != StartupPlaySource.Kind.UserPlaylist },
                random = Random(1),
            ),
        )
    }

    @Test fun pickReturnsNullWhenPoolEmptyOrAllInvalid() {
        assertNull(pickStartupRandomSource(emptyList(), null, { true }, Random(1)))
        assertNull(pickStartupRandomSource(listOf(playlist), null, { false }, Random(1)))
    }

    @Test fun resolveUsesFixedSourceWhenRandomOff() {
        val decision = resolveStartupSource(
            randomEnabled = false,
            fixedSource = board,
            pool = listOf(daily, guess),
            lastPicked = null,
            isValid = { true },
            random = Random(1),
        )
        assertEquals(board, decision.source)
        assertFalse(decision.fromRandomPool)
    }

    @Test fun resolveDrawsFromPoolWhenRandomOn() {
        val decision = resolveStartupSource(
            randomEnabled = true,
            fixedSource = board,
            pool = listOf(daily),
            lastPicked = null,
            isValid = { true },
            random = Random(1),
        )
        assertEquals(daily, decision.source)
        assertTrue(decision.fromRandomPool)
    }

    @Test fun resolveFallsBackToLastWhenPoolAllInvalid() {
        val decision = resolveStartupSource(
            randomEnabled = true,
            fixedSource = board,
            pool = listOf(playlist),
            lastPicked = null,
            isValid = { false },
            random = Random(1),
        )
        assertEquals(StartupPlaySource(), decision.source)
        assertFalse(decision.fromRandomPool)
    }
}
