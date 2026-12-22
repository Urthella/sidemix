@file:JvmName("MixerMain")

package io.github.urthella.sidemix

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import java.util.concurrent.Callable
import java.util.concurrent.FutureTask
import kotlin.system.exitProcess

/**
 * Runs as the shell user, started by [Mixer] through Shizuku. Reads one command per line and puts everything back at
 * the end of the input, which comes when the app or Shizuku dies.
 */
fun main() {
    @Suppress("DEPRECATION")
    Looper.prepareMainLooper()
    val thread = Class.forName("android.app.ActivityThread")
    val context = thread.getMethod("getSystemContext").invoke(thread.getMethod("systemMain").invoke(null)) as Context
    val service = MixerService(context)
    for (line in generateSequence(::readLine)) service.command(line.split(' '))
    service.stop()
    exitProcess(0)
}

/** All work happens on one thread. */
class MixerService(context: Context) {
    private val thread = HandlerThread("mixer").apply { start() }
    private val handler = Handler(thread.looper)
    private val audio = context.getSystemService(AudioManager::class.java)
    private val hidden = HiddenAudio()
    private val mix = Mix()
    private val touched = mutableSetOf<Int>()
    private var applied = Output.SYSTEM
    private val apply = Runnable { applyOutput() }

    init {
        run {
            hidden.clearMediaDevice()
            audio.registerAudioDeviceCallback(object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = devicesChanged()
                override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = devicesChanged()
            }, handler)
            audio.registerAudioPlaybackCallback(object : AudioManager.AudioPlaybackCallback() {
                override fun onPlaybackConfigChanged(configs: List<AudioPlaybackConfiguration>) = playersChanged(configs)
            }, handler)
            devicesChanged()
            playersChanged(audio.activePlaybackConfigurations)
        }
    }

    fun command(words: List<String>) = run {
        when (words[0]) {
            "output" -> {
                mix.setOutput(Output.valueOf(words[1]))
                applyOutput()
            }
            "app" -> {
                mix.setAppOutput(words[1].toInt(), Output.valueOf(words[2]))
                applyOutput()
            }
            "volume" -> {
                mix.setVolume(words[1].toInt(), words[2].toInt())
                applyVolumes(audio.activePlaybackConfigurations)
            }
            "state" -> println(State(mix.playing, headset()?.productName?.toString(), mix.output == Output.PHONE).encode())
        }
    }

    fun stop() = run {
        touched.forEach { mix.setVolume(it, 100) }
        applyVolumes(audio.activePlaybackConfigurations)
        hidden.clearMediaDevice()
    }

    private fun devicesChanged() {
        mix.setHeadsetConnected(headset() != null)
        applyOutput()
    }

    private fun playersChanged(configs: List<AudioPlaybackConfiguration>) {
        val before = mix.playing
        mix.setPlaying(configs.filter { it.audioAttributes.usage in MEDIA && hidden.isActive(it) }.map(hidden::uid).toSet(), SystemClock.elapsedRealtime())
        applyVolumes(configs)
        // Apps stop for a moment between two videos; wait so the sound does not jump back and forth.
        handler.removeCallbacks(apply)
        handler.postDelayed(apply, if (mix.playing.any { it !in before }) 0 else 2000)
    }

    private fun applyVolumes(configs: List<AudioPlaybackConfiguration>) {
        for (config in configs) {
            val uid = hidden.uid(config)
            val gain = mix.gain(uid)
            if (gain == 1f && uid !in touched) continue
            touched += uid
            attempt("volume") { hidden.setVolume(config, gain) }
        }
    }

    private fun applyOutput() {
        handler.removeCallbacks(apply)
        val wanted = mix.output
        if (wanted == applied) return
        attempt("output") {
            val device = when (wanted) {
                Output.SYSTEM -> null
                Output.PHONE -> outputs().first { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                Output.HEADSET -> headset()
            }
            if (device == null) hidden.clearMediaDevice() else hidden.setMediaDevice(device)
            applied = wanted
        }
    }

    private fun outputs() = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)

    private fun headset() = outputs().filter { it.type in HEADSETS }.minByOrNull { HEADSETS.indexOf(it.type) }

    private fun attempt(what: String, block: () -> Unit) {
        try {
            block()
        } catch (e: Exception) {
            Log.e("sidemix", "$what failed", e)
        }
    }

    private fun <T> run(block: () -> T): T {
        val task = FutureTask(Callable(block))
        handler.post(task)
        return task.get()
    }

    private companion object {
        val MEDIA = setOf(AudioAttributes.USAGE_MEDIA, AudioAttributes.USAGE_GAME, AudioAttributes.USAGE_UNKNOWN)
        val HEADSETS = listOf(
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLE_SPEAKER,
            AudioDeviceInfo.TYPE_HEARING_AID,
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        )
    }
}
