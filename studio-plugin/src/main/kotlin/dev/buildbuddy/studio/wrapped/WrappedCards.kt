package dev.buildbuddy.studio.wrapped

import dev.buildbuddy.engine.WrappedAggregator
import dev.buildbuddy.model.WrappedPeriod
import dev.buildbuddy.model.WrappedReport
import dev.buildbuddy.render.WrappedHtmlRenderer
import dev.buildbuddy.store.BuddyPaths
import dev.buildbuddy.store.BuildLogStore
import java.time.ZoneId

/**
 * Builds a Wrapped card in the IDE with the same aggregator and renderer as the Gradle task, so
 * the two can never disagree. Reads the build log, so call it off the EDT.
 *
 * Nothing is written to `~/.buildbuddy/wrapped`: that folder belongs to the Gradle task.
 */
class WrappedCards(private val paths: BuddyPaths, private val zone: ZoneId = ZoneId.systemDefault()) {

    data class Card(val report: WrappedReport, val html: String)

    fun card(period: WrappedPeriod): Card {
        val records = BuildLogStore(paths).readForYear(period.year, zone)
        val report = WrappedAggregator.aggregate(records, period, zone)
        return Card(report, WrappedHtmlRenderer.render(report))
    }
}
