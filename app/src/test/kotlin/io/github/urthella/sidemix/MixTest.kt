package io.github.urthella.sidemix

import org.junit.Assert.assertEquals
import org.junit.Test

class MixTest {
    private val spotify = 10322
    private val tiktok = 10376
    private val mix = Mix().apply { setHeadsetConnected(true) }

    @Test fun `without a choice the system decides`() {
        mix.setPlaying(setOf(spotify))
        assertEquals(Output.SYSTEM, mix.output)
    }

    @Test fun `the chosen output applies to the whole phone`() {
        mix.setOutput(Output.PHONE)
        assertEquals(Output.PHONE, mix.output)
    }

    @Test fun `an app's output applies only while it plays`() {
        mix.setAppOutput(tiktok, Output.PHONE)
        mix.setPlaying(setOf(spotify))
        assertEquals(Output.SYSTEM, mix.output)
        mix.setPlaying(setOf(spotify, tiktok))
        assertEquals(Output.PHONE, mix.output)
        mix.setPlaying(setOf(spotify))
        assertEquals(Output.SYSTEM, mix.output)
    }

    @Test fun `an app's output beats the phone's while it plays`() {
        mix.setOutput(Output.PHONE)
        mix.setAppOutput(spotify, Output.HEADSET)
        mix.setPlaying(setOf(spotify))
        assertEquals(Output.HEADSET, mix.output)
        mix.setPlaying(emptySet())
        assertEquals(Output.PHONE, mix.output)
    }

    @Test fun `of two playing apps the last one started wins`() {
        mix.setAppOutput(spotify, Output.HEADSET)
        mix.setAppOutput(tiktok, Output.PHONE)
        mix.setPlaying(setOf(tiktok))
        mix.setPlaying(setOf(tiktok, spotify))
        assertEquals(Output.HEADSET, mix.output)
        mix.setPlaying(setOf(tiktok))
        assertEquals(Output.PHONE, mix.output)
    }

    @Test fun `a later app without a choice does not take over`() {
        mix.setAppOutput(tiktok, Output.PHONE)
        mix.setPlaying(setOf(tiktok))
        mix.setPlaying(setOf(tiktok, spotify))
        assertEquals(Output.PHONE, mix.output)
    }

    @Test fun `choosing the system output forgets the app's choice`() {
        mix.setAppOutput(tiktok, Output.PHONE)
        mix.setAppOutput(tiktok, Output.SYSTEM)
        mix.setPlaying(setOf(tiktok))
        assertEquals(Output.SYSTEM, mix.output)
    }

    @Test fun `without a headset the system decides`() {
        mix.setAppOutput(spotify, Output.HEADSET)
        mix.setPlaying(setOf(spotify))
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
        mix.setPlaying(setOf(spotify))
        mix.setPlaying(setOf(spotify, tiktok))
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
