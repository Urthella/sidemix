package io.github.urthella.sidemix

import org.junit.Assert.assertEquals
import org.junit.Test

class MixTest {
    private val spotify = 10322
    private val tiktok = 10376
    private val mix = Mix().apply { setHeadsetConnected(true) }
    private var now = 0L

    private fun play(vararg uids: Int, after: Long = 10_000) {
        now += after
        mix.setPlaying(uids.toSet(), now)
    }

    /** The others stay stopped for good. */
    private fun playOnly(vararg uids: Int) {
        play(*uids)
        play(*uids, after = 2000)
    }

    @Test fun `without a choice the system decides`() {
        play(spotify)
        assertEquals(Output.SYSTEM, mix.output)
    }

    @Test fun `the chosen output applies to the whole phone`() {
        mix.setOutput(Output.PHONE)
        assertEquals(Output.PHONE, mix.output)
    }

    @Test fun `an app's output applies only while it plays`() {
        mix.setAppOutput(tiktok, Output.PHONE)
        play(spotify)
        assertEquals(Output.SYSTEM, mix.output)
        play(spotify, tiktok)
        assertEquals(Output.PHONE, mix.output)
        playOnly(spotify)
        assertEquals(Output.SYSTEM, mix.output)
    }

    @Test fun `an app's output beats the phone's while it plays`() {
        mix.setOutput(Output.PHONE)
        mix.setAppOutput(spotify, Output.HEADSET)
        play(spotify)
        assertEquals(Output.HEADSET, mix.output)
        playOnly()
        assertEquals(Output.PHONE, mix.output)
    }

    @Test fun `of two playing apps the last one started wins`() {
        mix.setAppOutput(spotify, Output.HEADSET)
        mix.setAppOutput(tiktok, Output.PHONE)
        play(tiktok)
        play(tiktok, spotify)
        assertEquals(Output.HEADSET, mix.output)
        playOnly(tiktok)
        assertEquals(Output.PHONE, mix.output)
    }

    @Test fun `a later app without a choice does not take over`() {
        mix.setAppOutput(tiktok, Output.PHONE)
        play(tiktok)
        play(tiktok, spotify)
        assertEquals(Output.PHONE, mix.output)
    }

    @Test fun `an app that pauses for a moment keeps its place`() {
        mix.setAppOutput(tiktok, Output.PHONE)
        mix.setAppOutput(spotify, Output.HEADSET)
        play(tiktok)
        play(tiktok, spotify)
        play(spotify)
        play(tiktok, spotify, after = 500)
        assertEquals(Output.HEADSET, mix.output)
    }

    @Test fun `the output goes back two seconds after the app stops`() {
        mix.setAppOutput(tiktok, Output.PHONE)
        play(tiktok)
        play()
        play(after = 1999)
        assertEquals(Output.PHONE, mix.output)
        play(after = 1)
        assertEquals(Output.SYSTEM, mix.output)
    }

    @Test fun `the switch for all sound wins over apps that already play`() {
        mix.setAppOutput(tiktok, Output.PHONE)
        play(tiktok)
        mix.setOutput(Output.HEADSET)
        assertEquals(Output.HEADSET, mix.output)
        playOnly()
        play(tiktok)
        assertEquals(Output.PHONE, mix.output)
    }

    @Test fun `an app's new choice counts again after the switch`() {
        play(tiktok)
        mix.setOutput(Output.HEADSET)
        mix.setAppOutput(tiktok, Output.PHONE)
        assertEquals(Output.PHONE, mix.output)
    }

    @Test fun `choosing the system output forgets the app's choice`() {
        mix.setAppOutput(tiktok, Output.PHONE)
        mix.setAppOutput(tiktok, Output.SYSTEM)
        play(tiktok)
        assertEquals(Output.SYSTEM, mix.output)
    }

    @Test fun `without a headset the system decides`() {
        mix.setAppOutput(spotify, Output.HEADSET)
        play(spotify)
        mix.setHeadsetConnected(false)
        assertEquals(Output.SYSTEM, mix.output)
    }

    @Test fun `a headset that comes back is used again`() {
        mix.setOutput(Output.PHONE)
        mix.setHeadsetConnected(false)
        mix.setHeadsetConnected(true)
        assertEquals(Output.SYSTEM, mix.output)
    }

    @Test fun `playing apps are listed newest first`() {
        play(spotify)
        play(spotify, tiktok)
        assertEquals(listOf(tiktok, spotify), mix.playing)
    }

    @Test fun `volume follows the slider and stays in range`() {
        assertEquals(1f, mix.gain(spotify), 0f)
        mix.setVolume(spotify, 50)
        assertEquals(0.25f, mix.gain(spotify), 0.001f)
        mix.setVolume(spotify, 0)
        assertEquals(0f, mix.gain(spotify), 0f)
        mix.setVolume(spotify, 140)
        assertEquals(1f, mix.gain(spotify), 0f)
    }
}
