package com.leyu.melora.playback

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CarMediaKeyTest {

    @Test
    fun standardMediaKeyCodesMapToActions() {
        assertEquals(CarMediaAction.Next, carMediaActionForKeyCode(KeyEvent.KEYCODE_MEDIA_NEXT))
        assertEquals(CarMediaAction.Previous, carMediaActionForKeyCode(KeyEvent.KEYCODE_MEDIA_PREVIOUS))
        assertEquals(CarMediaAction.Play, carMediaActionForKeyCode(KeyEvent.KEYCODE_MEDIA_PLAY))
        assertEquals(CarMediaAction.Pause, carMediaActionForKeyCode(KeyEvent.KEYCODE_MEDIA_PAUSE))
        assertEquals(CarMediaAction.TogglePlay, carMediaActionForKeyCode(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
        assertEquals(CarMediaAction.TogglePlay, carMediaActionForKeyCode(KeyEvent.KEYCODE_HEADSETHOOK))
        assertEquals(CarMediaAction.Stop, carMediaActionForKeyCode(KeyEvent.KEYCODE_MEDIA_STOP))
    }

    @Test
    fun nonMediaKeyCodesAreUnmapped() {
        assertNull(carMediaActionForKeyCode(KeyEvent.KEYCODE_A))
        assertNull(carMediaActionForKeyCode(KeyEvent.KEYCODE_VOLUME_UP))
        assertNull(carMediaActionForKeyCode(KeyEvent.KEYCODE_BACK))
        assertNull(carMediaActionForKeyCode(KeyEvent.KEYCODE_DPAD_CENTER))
    }

    @Test
    fun serviceCommandActionSuffixVariantsMapToActions() {
        val base = ACTION_MUSIC_SERVICE_COMMAND
        assertEquals(CarMediaAction.Next, carMediaActionForServiceCommand("$base.next", null))
        assertEquals(CarMediaAction.Previous, carMediaActionForServiceCommand("$base.previous", null))
        assertEquals(CarMediaAction.TogglePlay, carMediaActionForServiceCommand("$base.togglepause", null))
        assertEquals(CarMediaAction.Pause, carMediaActionForServiceCommand("$base.pause", null))
        assertEquals(CarMediaAction.Play, carMediaActionForServiceCommand("$base.play", null))
    }

    @Test
    fun serviceCommandExtraIsFallbackAndSuffixWins() {
        val base = ACTION_MUSIC_SERVICE_COMMAND
        assertEquals(CarMediaAction.Next, carMediaActionForServiceCommand(base, "next"))
        assertEquals(CarMediaAction.Previous, carMediaActionForServiceCommand(base, "previous"))
        assertEquals(CarMediaAction.TogglePlay, carMediaActionForServiceCommand(base, "togglepause"))
        assertEquals(CarMediaAction.Stop, carMediaActionForServiceCommand(base, "stop"))
        // 动作后缀优先于 command extra（部分固件两个都带且不一致时以整条 action 为准）。
        assertEquals(CarMediaAction.Next, carMediaActionForServiceCommand("$base.next", "pause"))
    }

    @Test
    fun unknownServiceCommandsAreUnmapped() {
        assertNull(carMediaActionForServiceCommand(ACTION_MUSIC_SERVICE_COMMAND, null))
        assertNull(carMediaActionForServiceCommand(ACTION_MUSIC_SERVICE_COMMAND, "shuffle"))
        assertNull(carMediaActionForServiceCommand("com.example.other", null))
        assertNull(carMediaActionForServiceCommand(null, null))
    }

    @Test
    fun gateDeduplicatesSameActionWithinWindowOnly() {
        var now = 1_000L
        val gate = CarMediaControlGate(windowMs = 300L, nowMillis = { now })

        assertTrue(gate.shouldRun(CarMediaAction.Next))
        now = 1_100L
        // 同一动作 100ms 后再到（双通道转发）应被折叠，不同动作不受影响。
        assertFalse(gate.shouldRun(CarMediaAction.Next))
        assertTrue(gate.shouldRun(CarMediaAction.Previous))
        // 窗口过后的人类连按正常放行。
        now = 1_301L
        assertTrue(gate.shouldRun(CarMediaAction.Next))
    }
}
