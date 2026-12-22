package io.github.urthella.sidemix

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StateTest {
    @Test fun `a state survives the trip`() {
        val state = State(listOf(10376, 10322), "CMF Buds Pro 2", true)
        assertEquals("state\ttrue\t10376,10322\tCMF Buds Pro 2", state.encode())
        assertEquals(state, State.decode(state.encode()))
    }

    @Test fun `nothing playing and no headset`() {
        val state = State(emptyList(), null, false)
        assertEquals(state, State.decode(state.encode()))
    }

    @Test fun `a headset name cannot break the line`() {
        assertEquals("a b c", State.decode(State(emptyList(), "a\tb\nc", false).encode())!!.headset)
    }

    @Test fun `other output is ignored`() {
        assertNull(State.decode("WARNING: linker: something"))
    }
}
