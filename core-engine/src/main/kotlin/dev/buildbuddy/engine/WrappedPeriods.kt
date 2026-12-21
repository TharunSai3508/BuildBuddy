package dev.buildbuddy.engine

import dev.buildbuddy.model.WrappedPeriod
import java.time.LocalDate

/** The periods a Wrapped picker offers: the last twelve months, then this year and last. */
object WrappedPeriods {

    fun choices(today: LocalDate, months: Int = 12): List<WrappedPeriod> = buildList {
        var month = today.withDayOfMonth(1)
        repeat(months) {
            add(WrappedPeriod(month.year, month.monthValue))
            month = month.minusMonths(1)
        }
        add(WrappedPeriod(today.year, null))
        add(WrappedPeriod(today.year - 1, null))
    }

    fun lastMonth(today: LocalDate): WrappedPeriod {
        val m = today.withDayOfMonth(1).minusMonths(1)
        return WrappedPeriod(m.year, m.monthValue)
    }
}
