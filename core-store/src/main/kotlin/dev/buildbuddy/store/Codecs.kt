package dev.buildbuddy.store

import dev.buildbuddy.model.Achievement
import dev.buildbuddy.model.BuddyConfig
import dev.buildbuddy.model.BuddyState
import dev.buildbuddy.model.BuildOutcome
import dev.buildbuddy.model.BuildRecord
import dev.buildbuddy.model.HistorySummary
import dev.buildbuddy.model.InvokedFrom
import dev.buildbuddy.model.LiveBuild
import dev.buildbuddy.model.PetHost
import dev.buildbuddy.model.PetSpecies
import dev.buildbuddy.model.PetState
import dev.buildbuddy.model.ProjectStats
import dev.buildbuddy.model.SlowestTask
import dev.buildbuddy.model.UiState
import dev.buildbuddy.model.UnlockedAchievement

/**
 * Reading and writing the model types as JSON.
 *
 * Decoders never throw on a missing or oddly-typed field: they fall back to a default. That is
 * what lets an older plugin read a newer file, and a half-written file not break a build.
 */
object Codecs {

    // ---- BuildRecord ----

    fun encodeRecord(record: BuildRecord): String = JsonWriter().obj {
        put("v", record.v)
        put("id", record.id)
        put("startedAt", record.startedAt)
        put("finishedAt", record.finishedAt)
        put("durationMs", record.durationMs)
        put("zone", record.zone)
        put("outcome", record.outcome.name)
        put("projectKey", record.projectKey)
        put("projectName", record.projectName)
        putStrings("requestedTasks", record.requestedTasks)
        put("tasksExecuted", record.tasksExecuted)
        put("tasksUpToDate", record.tasksUpToDate)
        put("tasksFromCache", record.tasksFromCache)
        record.slowestTask?.let { slow ->
            putObject("slowestTask") {
                put("path", slow.path)
                put("durationMs", slow.durationMs)
            }
        }
        put("failedTaskPath", record.failedTaskPath)
        put("failureType", record.failureType)
        put("invokedFrom", record.invokedFrom.name)
        put("gradleVersion", record.gradleVersion)
        put("agpVersion", record.agpVersion)
    }

    fun decodeRecord(json: JsonValue): BuildRecord? {
        val id = json.str("id") ?: return null
        val slow = json.obj("slowestTask")?.let { s ->
            val path = s.str("path")
            if (path == null) null else SlowestTask(path, s.num("durationMs"))
        }
        return BuildRecord(
            v = json.int("v", BuildRecord.SCHEMA_VERSION),
            id = id,
            startedAt = json.num("startedAt"),
            finishedAt = json.num("finishedAt"),
            durationMs = json.num("durationMs"),
            zone = json.str("zone", "") ?: "",
            outcome = enumOr(json.str("outcome"), BuildOutcome.SUCCESS),
            projectKey = json.str("projectKey", "") ?: "",
            projectName = json.str("projectName", "") ?: "",
            requestedTasks = json.strings("requestedTasks"),
            tasksExecuted = json.int("tasksExecuted"),
            tasksUpToDate = json.int("tasksUpToDate"),
            tasksFromCache = json.int("tasksFromCache"),
            slowestTask = slow,
            failedTaskPath = json.str("failedTaskPath"),
            failureType = json.str("failureType"),
            invokedFrom = enumOr(json.str("invokedFrom"), InvokedFrom.CLI),
            gradleVersion = json.str("gradleVersion", "") ?: "",
            agpVersion = json.str("agpVersion"),
        )
    }

    fun decodeRecordLine(line: String): BuildRecord? =
        JsonParser.parseOrNull(line)?.let { decodeRecord(it) }

    // ---- BuddyState ----

    fun encodeState(state: BuddyState): String = JsonWriter(pretty = true).obj {
        put("v", state.v)
        putObject("pet") {
            put("species", state.pet.species.id)
            put("name", state.pet.name)
            put("mood", state.pet.mood)
            put("xp", state.pet.xp)
            put("failStreak", state.pet.failStreak)
            put("lastBuildAt", state.pet.lastBuildAt)
            put("lastStageIndex", state.pet.lastStageIndex)
        }
        putObjects("unlocked", state.unlocked) { unlock ->
            put("id", unlock.id)
            put("at", unlock.unlockedAt)
        }
        putObject("history") {
            put("totalBuilds", state.history.totalBuilds)
            put("totalFailures", state.history.totalFailures)
            put("cleanTaskRuns", state.history.cleanTaskRuns)
            put("weekendBuilds", state.history.weekendBuilds)
            put("bestGreenStreak", state.history.bestGreenStreak)
            put("currentGreenStreak", state.history.currentGreenStreak)
            putObjects("days", state.history.projectsByDay.entries.toList()) { entry ->
                put("day", entry.key)
                putStrings("projects", entry.value.toList())
            }
            putObjects("projects", state.history.projects.values.toList()) { project ->
                put("key", project.projectKey)
                put("name", project.projectName)
                put("lastBuiltAt", project.lastBuiltAt)
                put("buildCount", project.buildCount)
                putStrings("durations", project.recentDurationsMs.map { it.toString() })
            }
        }
    }

    fun decodeState(json: JsonValue): BuddyState {
        val pet = json.obj("pet")
        val petState = if (pet == null) PetState() else PetState(
            species = PetSpecies.fromId(pet.str("species")),
            name = pet.str("name"),
            mood = pet.int("mood", PetState.MOOD_BASELINE),
            xp = pet.int("xp"),
            failStreak = pet.int("failStreak"),
            lastBuildAt = pet.num("lastBuildAt"),
            lastStageIndex = pet.int("lastStageIndex"),
        )
        val unlocked = json.array("unlocked").mapNotNull { item ->
            val id = item.str("id") ?: return@mapNotNull null
            UnlockedAchievement(id, item.num("at"))
        }
        val historyJson = json.obj("history")
        val history = if (historyJson == null) HistorySummary() else HistorySummary(
            totalBuilds = historyJson.int("totalBuilds"),
            totalFailures = historyJson.int("totalFailures"),
            cleanTaskRuns = historyJson.int("cleanTaskRuns"),
            weekendBuilds = historyJson.int("weekendBuilds"),
            bestGreenStreak = historyJson.int("bestGreenStreak"),
            currentGreenStreak = historyJson.int("currentGreenStreak"),
            projectsByDay = historyJson.array("days").mapNotNull { item ->
                val day = item.get("day")?.long() ?: return@mapNotNull null
                day to item.strings("projects").toSet()
            }.toMap(),
            projects = historyJson.array("projects").mapNotNull { item ->
                val key = item.str("key") ?: return@mapNotNull null
                key to ProjectStats(
                    projectKey = key,
                    projectName = item.str("name", "") ?: "",
                    lastBuiltAt = item.num("lastBuiltAt"),
                    buildCount = item.int("buildCount"),
                    recentDurationsMs = item.strings("durations").mapNotNull { it.toLongOrNull() },
                )
            }.toMap(),
        )
        return BuddyState(
            v = json.int("v", BuddyState.SCHEMA_VERSION),
            pet = petState,
            unlocked = unlocked,
            history = history,
        )
    }

    // ---- BuddyConfig ----

    fun encodeConfig(config: BuddyConfig): String = JsonWriter(pretty = true).obj {
        put("enabled", config.enabled)
        putObject("pet") {
            put("type", config.species.id)
            put("name", config.petName)
        }
        put("home", config.home)
        put("napAfterSeconds", config.napAfterSeconds)
        put("napDuringSlowBuilds", config.napDuringSlowBuilds)
        put("petLives", config.petLives.id)
        put("reducedMotion", config.reducedMotion)
        put("consoleOutput", config.consoleOutput)
        put("achievements", config.achievements)
        put("wrappedNudge", config.wrappedNudge)
    }

    fun decodeConfig(json: JsonValue): BuddyConfig {
        val d = BuddyConfig.DEFAULT
        val pet = json.obj("pet")
        val species = PetSpecies.fromId(pet?.str("type"))
        return BuddyConfig(
            enabled = json.bool("enabled", d.enabled),
            species = species,
            petName = pet?.str("name")?.takeIf { it.isNotBlank() } ?: species.defaultName,
            home = json.str("home", d.home) ?: d.home,
            napAfterSeconds = json.int("napAfterSeconds", d.napAfterSeconds).coerceAtLeast(5),
            napDuringSlowBuilds = json.bool("napDuringSlowBuilds", d.napDuringSlowBuilds),
            petLives = PetHost.fromId(json.str("petLives")),
            reducedMotion = json.bool("reducedMotion", d.reducedMotion),
            consoleOutput = json.bool("consoleOutput", d.consoleOutput),
            achievements = json.bool("achievements", d.achievements),
            wrappedNudge = json.bool("wrappedNudge", d.wrappedNudge),
        )
    }

    // ---- live.json ----

    fun encodeLive(builds: List<LiveBuild>): String = JsonWriter(pretty = true).obj {
        put("v", 1)
        putObjects("builds", builds) { build ->
            put("id", build.id)
            put("projectKey", build.projectKey)
            put("projectName", build.projectName)
            put("startedAt", build.startedAt)
            put("expectedMs", build.expectedMs)
        }
    }

    fun decodeLive(json: JsonValue): List<LiveBuild> = json.array("builds").mapNotNull { item ->
        val id = item.str("id") ?: return@mapNotNull null
        LiveBuild(
            id = id,
            projectKey = item.str("projectKey", "") ?: "",
            projectName = item.str("projectName", "") ?: "",
            startedAt = item.num("startedAt"),
            expectedMs = item.num("expectedMs", LiveBuild.DEFAULT_EXPECTED_MS)
                .takeIf { it > 0 } ?: LiveBuild.DEFAULT_EXPECTED_MS,
        )
    }

    // ---- ui-state.json ----

    fun encodeUiState(state: UiState): String = JsonWriter(pretty = true).obj {
        put("v", state.v)
        put("petX", state.petX)
        put("petY", state.petY)
        put("atHome", state.atHome)
        putObjects("unlocked", state.unlocked) { unlock ->
            put("id", unlock.id)
            put("at", unlock.unlockedAt)
        }
    }

    fun decodeUiState(json: JsonValue): UiState = UiState(
        v = json.int("v", 1),
        petX = json.get("petX")?.double() ?: 0.0,
        petY = json.get("petY")?.double() ?: 0.0,
        atHome = json.bool("atHome", false),
        unlocked = json.array("unlocked").mapNotNull { item ->
            val id = item.str("id") ?: return@mapNotNull null
            UnlockedAchievement(id, item.num("at"))
        },
    )

    // ---- helpers ----

    private inline fun <reified E : Enum<E>> enumOr(name: String?, fallback: E): E =
        enumValues<E>().firstOrNull { it.name.equals(name, ignoreCase = true) } ?: fallback

    /** Only used by the IDE gallery, which ships the catalogue separately. */
    fun describe(achievement: Achievement): String =
        "${achievement.icon} ${achievement.title} - ${achievement.description}"
}
