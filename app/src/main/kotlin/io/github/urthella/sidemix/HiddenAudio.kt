package io.github.urthella.sidemix

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration

/** Android's audio calls that only the system and the shell user may make. */
@SuppressLint("PrivateApi", "DiscouragedPrivateApi", "BlockedPrivateApi", "SoonBlockedPrivateApi")
class HiddenAudio {
    private val service: Any = AudioManager::class.java.getDeclaredMethod("getService").apply { isAccessible = true }.invoke(null)!!

    private val mediaStrategy: Int by lazy {
        val media = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()
        val strategies = service.javaClass.getMethod("getAudioProductStrategies").invoke(service) as List<*>
        strategies.filterNotNull().first {
            it.javaClass.getMethod("supportsAudioAttributes", AudioAttributes::class.java).invoke(it, media) as Boolean
        }.let { it.javaClass.getMethod("getId").invoke(it) as Int }
    }

    /** Android keeps this until [clearMediaDevice], even when the caller dies. */
    fun setMediaDevice(device: AudioDeviceInfo) {
        val target = Class.forName("android.media.AudioDeviceAttributes").getConstructor(AudioDeviceInfo::class.java).newInstance(device)
        val status = service.javaClass.getMethod("setPreferredDevicesForStrategy", Int::class.java, List::class.java)
            .invoke(service, mediaStrategy, listOf(target))
        check(status == 0) { "setPreferredDevicesForStrategy returned $status" }
    }

    fun clearMediaDevice() {
        service.javaClass.getMethod("removePreferredDevicesForStrategy", Int::class.java).invoke(service, mediaStrategy)
    }

    fun uid(config: AudioPlaybackConfiguration) = config.javaClass.getMethod("getClientUid").invoke(config) as Int

    fun isActive(config: AudioPlaybackConfiguration) = config.javaClass.getMethod("isActive").invoke(config) as Boolean

    /** Also true for a player that is silenced, unlike [isActive]. */
    fun isStarted(config: AudioPlaybackConfiguration) = config.javaClass.getMethod("getPlayerState").invoke(config) == STARTED

    fun setVolume(config: AudioPlaybackConfiguration, gain: Float) {
        val player = config.javaClass.getMethod("getPlayerProxy").invoke(config)!!
        player.javaClass.getMethod("setVolume", Float::class.java).invoke(player, gain)
    }

    private companion object {
        /** AudioPlaybackConfiguration.PLAYER_STATE_STARTED */
        const val STARTED = 2
    }
}
