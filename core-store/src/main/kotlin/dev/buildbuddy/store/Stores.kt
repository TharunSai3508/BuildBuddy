package dev.buildbuddy.store

import dev.buildbuddy.model.BuddyConfig
import dev.buildbuddy.model.BuddyState
import dev.buildbuddy.model.BuildRecord
import dev.buildbuddy.model.LiveBuild
import dev.buildbuddy.model.UiState
import java.io.IOException
import java.nio.file.Files
import java.time.ZoneId

/**
 * The append-only build log, one JSON object per line, one file per year.
 *
 * Only the Gradle plugin writes it. A line that will not parse is skipped rather than being
 * treated as an error, so one bad write never costs you the rest of your history.
 */
class BuildLogStore(private val paths: BuddyPaths) {

    /** Appends one record under the shared lock. */
    fun append(record: BuildRecord, zone: ZoneId = ZoneId.of(record.zone.ifEmpty { "UTC" })) {
        val file = paths.buildLogFor(record.finishedAt, zone)
        BuddyLock.exclusive(paths) {
            AtomicFiles.appendLine(file, Codecs.encodeRecord(record))
        }
    }

    /** Every record in one year's file, oldest first. Corrupt lines are skipped. */
    fun readYear(year: Int): List<BuildRecord> = readFile(paths.buildLog(year))

    /** Every record we have, oldest first. */
    fun readAll(): List<BuildRecord> = paths.allBuildLogs().flatMap { readFile(it) }

    /**
     * Records whose local start time falls in [year], reading only the files that can contain
     * them. A build that starts on 31 December and ends in January still lands in the right
     * bucket because both years are consulted.
     */
    fun readForYear(year: Int, zone: ZoneId): List<BuildRecord> =
        (readFile(paths.buildLog(year)) + readFile(paths.buildLog(year + 1)))
            .filter { record ->
                val recordZone = runCatching { ZoneId.of(record.zone) }.getOrDefault(zone)
                java.time.Instant.ofEpochMilli(record.startedAt).atZone(recordZone).year == year
            }

    private fun readFile(file: java.nio.file.Path): List<BuildRecord> = try {
        if (!Files.isRegularFile(file)) {
            emptyList()
        } else {
            Files.readAllLines(file, Charsets.UTF_8)
                .asSequence()
                .filter { it.isNotBlank() }
                .mapNotNull { Codecs.decodeRecordLine(it) }
                .toList()
        }
    } catch (_: IOException) {
        emptyList()
    }

    /** How many lines on disk could not be parsed. Used by tests and diagnostics. */
    fun corruptLineCount(): Int = paths.allBuildLogs().sumOf { file ->
        try {
            Files.readAllLines(file, Charsets.UTF_8)
                .count { it.isNotBlank() && Codecs.decodeRecordLine(it) == null }
        } catch (_: IOException) {
            0
        }
    }
}

/**
 * `state.json`: the pet, the unlocked achievements and the rolling history summary.
 * Written only by the Gradle plugin, read by every host.
 */
class StateStore(private val paths: BuddyPaths) {

    fun read(): BuddyState {
        val text = AtomicFiles.readOrNull(paths.stateFile) ?: return BuddyState()
        val json = JsonParser.parseOrNull(text) ?: return BuddyState()
        return Codecs.decodeState(json)
    }

    fun write(state: BuddyState) {
        BuddyLock.exclusive(paths) { AtomicFiles.write(paths.stateFile, Codecs.encodeState(state)) }
    }

    /**
     * Read-modify-write under the shared lock. This is the only safe way to change state when
     * several builds may finish at once.
     */
    fun update(transform: (BuddyState) -> BuddyState): BuddyState = BuddyLock.exclusive(paths) {
        val next = transform(read())
        AtomicFiles.write(paths.stateFile, Codecs.encodeState(next))
        next
    }
}

/**
 * `config.json`: user settings. The IDE plugin is the single writer; the Gradle plugin and the
 * companion only read it.
 */
class ConfigStore(private val paths: BuddyPaths) {

    fun read(): BuddyConfig {
        val text = AtomicFiles.readOrNull(paths.configFile) ?: return BuddyConfig.DEFAULT
        val json = JsonParser.parseOrNull(text) ?: return BuddyConfig.DEFAULT
        return Codecs.decodeConfig(json)
    }

    fun write(config: BuddyConfig) {
        AtomicFiles.write(paths.configFile, Codecs.encodeConfig(config))
    }

    /** Writes defaults only if there is no config yet, so we never clobber user choices. */
    fun writeDefaultsIfMissing(): BuddyConfig {
        if (Files.isRegularFile(paths.configFile)) return read()
        val config = BuddyConfig.DEFAULT
        write(config)
        return config
    }
}

/**
 * `live.json`: builds in progress. An entry appears when a build starts and is removed when it
 * ends; entries older than six hours are treated as stale and dropped on the next write.
 */
class LiveStore(private val paths: BuddyPaths) {

    fun read(now: Long = System.currentTimeMillis()): List<LiveBuild> {
        val text = AtomicFiles.readOrNull(paths.liveFile) ?: return emptyList()
        val json = JsonParser.parseOrNull(text) ?: return emptyList()
        return Codecs.decodeLive(json).filterNot { it.isStale(now) }
    }

    fun add(build: LiveBuild, now: Long = System.currentTimeMillis()) = mutate(now) { builds ->
        builds.filterNot { it.id == build.id } + build
    }

    fun remove(id: String, now: Long = System.currentTimeMillis()) = mutate(now) { builds ->
        builds.filterNot { it.id == id }
    }

    private fun mutate(now: Long, transform: (List<LiveBuild>) -> List<LiveBuild>) {
        BuddyLock.exclusive(paths) {
            val current = read(now)
            val next = transform(current).filterNot { it.isStale(now) }
            if (next.isEmpty()) {
                // An empty file is clearer than a missing one for file watchers.
                AtomicFiles.write(paths.liveFile, Codecs.encodeLive(emptyList()))
            } else {
                AtomicFiles.write(paths.liveFile, Codecs.encodeLive(next))
            }
        }
    }
}

/**
 * `ui-state.json`: owned by whichever host draws the pet. Gradle never touches it.
 */
class UiStateStore(private val paths: BuddyPaths) {

    fun read(): UiState {
        val text = AtomicFiles.readOrNull(paths.uiStateFile) ?: return UiState()
        val json = JsonParser.parseOrNull(text) ?: return UiState()
        return Codecs.decodeUiState(json)
    }

    fun write(state: UiState) {
        AtomicFiles.write(paths.uiStateFile, Codecs.encodeUiState(state))
    }

    fun update(transform: (UiState) -> UiState): UiState {
        val next = transform(read())
        write(next)
        return next
    }
}
