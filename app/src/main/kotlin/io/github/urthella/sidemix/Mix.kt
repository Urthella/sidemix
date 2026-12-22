package io.github.urthella.sidemix

enum class Output { SYSTEM, PHONE, HEADSET }

/**
 * Decides where sound goes and how loud each app is. Apps are identified by uid. There is one output for the whole
 * phone, because with Bluetooth audio offload the 17T's audio driver plays every stream on the same device.
 */
class Mix {
    private var chosen = Output.SYSTEM
    private var headset = false
    private val outputs = mutableMapOf<Int, Output>()
    private val volumes = mutableMapOf<Int, Int>()
    private val stoppedAt = mutableMapOf<Int, Long>()

    /** Apps that were already playing when the output for all sound was chosen. */
    private var overruled = emptySet<Int>()

    /** Newest first. Apps stop for a moment between two videos, so they keep their place for [PAUSE]. */
    var playing = emptyList<Int>()
        private set

    fun setOutput(output: Output) {
        chosen = output
        overruled = playing.toSet()
    }

    fun setAppOutput(uid: Int, output: Output) {
        overruled -= uid
        if (output == Output.SYSTEM) outputs.remove(uid) else outputs[uid] = output
    }

    fun setVolume(uid: Int, percent: Int) {
        volumes[uid] = percent.coerceIn(0, 100)
    }

    fun setPlaying(uids: Set<Int>, now: Long) {
        stoppedAt.keys.removeAll(uids)
        for (uid in playing) if (uid !in uids) stoppedAt.putIfAbsent(uid, now)
        stoppedAt.values.removeAll { now - it >= PAUSE }
        playing = (uids - playing.toSet()).toList() + playing.filter { it in uids || it in stoppedAt }
        overruled = overruled intersect playing.toSet()
    }

    /** Taking the headset off ends the choice made for it, so it is used again when it comes back. */
    fun setHeadsetConnected(connected: Boolean) {
        headset = connected
        if (!connected) chosen = Output.SYSTEM
    }

    val output: Output
        get() = if (!headset) Output.SYSTEM else (playing - overruled).firstNotNullOfOrNull { outputs[it] } ?: chosen

    /** Squared, because loudness is not heard linearly. */
    fun gain(uid: Int): Float = ((volumes[uid] ?: 100) / 100f).let { it * it }

    companion object {
        const val PAUSE = 2000L
    }
}
