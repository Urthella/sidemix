package io.github.urthella.sidemix

/** What the panel shows. Sent by the service as one line. */
data class State(val playing: List<Int>, val headset: String?, val phone: Boolean) {
    fun encode() = "state\t$phone\t${playing.joinToString(",")}\t${headset.orEmpty().replace(Regex("\\s"), " ")}"

    companion object {
        /** Null for any other output of the process. */
        fun decode(line: String): State? {
            val parts = line.split('\t')
            if (parts.size != 4 || parts[0] != "state") return null
            return State(parts[2].split(',').mapNotNull(String::toIntOrNull), parts[3].ifEmpty { null }, parts[1].toBoolean())
        }
    }
}
