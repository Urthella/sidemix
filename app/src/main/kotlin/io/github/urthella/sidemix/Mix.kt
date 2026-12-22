package io.github.urthella.sidemix

enum class Output { SYSTEM, PHONE, HEADSET }

/** Decides where sound goes and how loud each app is. Apps are identified by uid. */
class Mix {
    private var chosen = Output.SYSTEM
    private var headset = false
    private val outputs = mutableMapOf<Int, Output>()
    private val volumes = mutableMapOf<Int, Int>()

    /** Newest first. */
    var playing = emptyList<Int>()
        private set

    fun setOutput(output: Output) {
        chosen = output
    }

    fun setAppOutput(uid: Int, output: Output) {
        if (output == Output.SYSTEM) outputs.remove(uid) else outputs[uid] = output
    }

    fun setVolume(uid: Int, percent: Int) {
        volumes[uid] = percent.coerceIn(0, 100)
    }

    fun setPlaying(uids: Set<Int>, now: Long) {
        playing = (uids - playing.toSet()).toList() + playing.filter { it in uids }
    }

    /** Taking the headset off ends the choice made for it, so it is used again when it comes back. */
    fun setHeadsetConnected(connected: Boolean) {
        headset = connected
        if (!connected) chosen = Output.SYSTEM
    }

    val output: Output
        get() = if (!headset) Output.SYSTEM else playing.firstNotNullOfOrNull { outputs[it] } ?: chosen

    /** Squared, because loudness is not heard linearly. */
    fun gain(uid: Int): Float = ((volumes[uid] ?: 100) / 100f).let { it * it }
}
