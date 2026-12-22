package io.github.urthella.sidemix

enum class Output { SYSTEM, PHONE, HEADSET }

/** Decides where sound goes and how loud each app is. Apps are identified by uid. */
class Mix {
    fun setOutput(output: Output) {}
    fun setAppOutput(uid: Int, output: Output) {}
    fun setVolume(uid: Int, percent: Int) {}
    fun setPlaying(uids: Set<Int>) {}
    fun setHeadsetConnected(connected: Boolean) {}

    val output: Output get() = TODO()
    val playing: List<Int> get() = TODO()
    fun gain(uid: Int): Float = TODO()
}
