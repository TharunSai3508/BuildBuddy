package dev.buildbuddy.store

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path

class CompanionLockTest {

    @TempDir
    lateinit var root: Path

    @Test
    fun `one holder at a time, and free again once released`() {
        val file = root.resolve("buddy/companion.lock")
        assertFalse(CompanionLock.isHeld(file))

        val first = CompanionLock.acquire(file)
        assertNotNull(first)
        assertTrue(CompanionLock.isHeld(file))
        assertNull(CompanionLock.acquire(file), "a second companion must not start")

        first!!.release()
        assertFalse(CompanionLock.isHeld(file))
        CompanionLock.acquire(file)!!.release()
    }
}
