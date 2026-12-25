package app.twogether.photo

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Test

class NewPhotosTest {
    private val onServer = mutableSetOf<Int>()
    private val onPhone = mutableSetOf<Int>()
    private val asked = mutableListOf<Int>()

    private suspend fun sync(slowFrom: Int = 99) = fetchNewSlots(
        slots = 1..8,
        alreadyHave = { it in onPhone },
        fetch = { slot ->
            asked += slot
            if (slot >= slowFrom) delay(10_000)
            slot.takeIf { it in onServer }
        },
        store = { onPhone += it },
    )

    @Test
    fun `fetches only the new photo, not the whole day again`() = runBlocking {
        onServer += 1..4
        onPhone += 1..3
        sync()
        assertEquals(setOf(1, 2, 3, 4), onPhone)
        assertEquals(listOf(4, 5), asked) // the new one, then "nothing more"
    }

    @Test
    fun `a full day asks for nothing`() = runBlocking {
        onServer += 1..8
        onPhone += 1..8
        sync()
        assertEquals(emptyList<Int>(), asked)
    }

    @Test
    fun `cut off halfway keeps what arrived and continues next time`() = runBlocking {
        onServer += 1..3
        withTimeoutOrNull(200) { sync(slowFrom = 3) }
        assertEquals(setOf(1, 2), onPhone)
        asked.clear()
        sync()
        assertEquals(setOf(1, 2, 3), onPhone)
        assertEquals(listOf(3, 4), asked)
    }
}
