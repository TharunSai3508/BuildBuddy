package dev.buildbuddy.host

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class DebouncerTest {

    private val executor = Executors.newSingleThreadScheduledExecutor()

    @AfterEach
    fun stop() {
        executor.shutdownNow()
    }

    @Test
    fun `a burst of requests runs the action once`() {
        val runs = AtomicInteger()
        val done = CountDownLatch(1)
        val debouncer = Debouncer(executor, 50) {
            runs.incrementAndGet()
            done.countDown()
        }
        repeat(20) { debouncer.request() }
        done.await(2, TimeUnit.SECONDS)
        Thread.sleep(150)
        assertEquals(1, runs.get())
    }

    @Test
    fun `requests far apart each run`() {
        val runs = AtomicInteger()
        val debouncer = Debouncer(executor, 20) { runs.incrementAndGet() }
        debouncer.request()
        Thread.sleep(150)
        debouncer.request()
        Thread.sleep(150)
        assertEquals(2, runs.get())
    }

    @Test
    fun `an action that throws does not stop later runs`() {
        val runs = AtomicInteger()
        val debouncer = Debouncer(executor, 10) {
            runs.incrementAndGet()
            error("boom")
        }
        debouncer.request()
        Thread.sleep(100)
        debouncer.request()
        Thread.sleep(100)
        assertEquals(2, runs.get())
    }
}
