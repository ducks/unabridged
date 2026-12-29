package dev.getmoist.unabridged

import dev.getmoist.unabridged.library.*
import dev.getmoist.unabridged.transfers.canResume
import org.junit.Assert.*
import org.junit.Test

class ConsentTest {
    private val shown = Attempt("wildwood", 1, State.Waiting, 296000000L, 800000000L)

    private fun accepts(
        current: Attempt = shown,
        actual: Long = shown.bytes,
        remote: Boolean = true,
    ) = current.canResume(shown, actual, remote, true, 100L)

    @Test
    fun consentRequiresTheSameJobAndBytes() {
        assertTrue(accepts())
        assertFalse(accepts(shown.copy(generation = uuid())))
        assertFalse(accepts(shown.copy(total = null)))
        assertFalse(accepts(shown.copy(bytes = 0)))
        assertFalse(accepts(actual = shown.bytes + 1))
        assertFalse(accepts(shown.copy(state = State.Verifying)))
        assertFalse(accepts(shown.copy(unmetered = false)))
        assertFalse(accepts(shown.copy(retryAt = 101)))
        assertFalse(accepts(remote = false))
    }

    @Test
    fun retryDoesNotChangePolicyOrSkipBackoff() {
        val paused = shown.copy(state = State.Paused, retryAt = 150)
        assertTrue(paused.canResume(paused, paused.bytes, true, false, 150))
        assertFalse(paused.canResume(paused, paused.bytes, true, false, 149))
        assertFalse(paused.canResume(paused, paused.bytes, true, true, 150))
        assertTrue(paused.unmetered)
    }
}
