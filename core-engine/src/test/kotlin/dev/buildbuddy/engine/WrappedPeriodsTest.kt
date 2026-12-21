package dev.buildbuddy.engine

import dev.buildbuddy.model.WrappedPeriod
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.LocalDate

class WrappedPeriodsTest {

    @Test
    fun `twelve months back from this one, then this year and last`() {
        val choices = WrappedPeriods.choices(LocalDate.of(2026, 2, 14))
        assertEquals(WrappedPeriod(2026, 2), choices.first())
        assertEquals(WrappedPeriod(2026, 1), choices[1])
        assertEquals(WrappedPeriod(2025, 12), choices[2])
        assertEquals(WrappedPeriod(2025, 3), choices[11])
        assertEquals(listOf(WrappedPeriod(2026, null), WrappedPeriod(2025, null)), choices.takeLast(2))
        assertEquals(14, choices.size)
    }

    @Test
    fun `last month is the one a monthly card is usually wanted for`() {
        assertEquals(WrappedPeriod(2025, 12), WrappedPeriods.lastMonth(LocalDate.of(2026, 1, 3)))
    }
}
