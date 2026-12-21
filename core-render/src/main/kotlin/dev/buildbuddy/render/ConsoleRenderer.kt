package dev.buildbuddy.render

import dev.buildbuddy.engine.BuildProcessResult
import dev.buildbuddy.engine.PetReaction
import dev.buildbuddy.model.PetSpecies
import dev.buildbuddy.model.PetStage

/**
 * The glyphs the console lines are built from.
 *
 * A Windows console on a legacy code page turns the pretty ones into question marks, so the
 * host passes [ascii] when the default charset cannot encode them.
 */
data class ConsoleGlyphs(
    val mood: String,
    val growth: String,
    val badge: String,
    val dash: String,
) {
    companion object {
        val UNICODE = ConsoleGlyphs(
            mood = "◆",
            growth = "✦",
            badge = "🏆",
            dash = "—",
        )
        val ASCII = ConsoleGlyphs(mood = "*", growth = "+", badge = "[*]", dash = "-")

        /** Picks the richer set only when the terminal can actually print it. */
        fun forCharset(charset: java.nio.charset.Charset): ConsoleGlyphs =
            if (charset.newEncoder().canEncode(UNICODE.mood + UNICODE.growth + UNICODE.dash)) {
                UNICODE
            } else {
                ASCII
            }
    }
}

/**
 * What a terminal build prints: one line for the pet, one when it grows, one per new badge.
 *
 * Deliberately short. BuildBuddy is a guest in someone else's build output.
 */
object ConsoleRenderer {

    fun render(
        result: BuildProcessResult,
        glyphs: ConsoleGlyphs = ConsoleGlyphs.UNICODE,
    ): List<String> = buildList {
        add(moodLine(result, glyphs))
        growthLine(result, glyphs)?.let { add(it) }
        result.unlocks.forEach { unlock ->
            add(
                "${glyphs.badge} Achievement unlocked: ${unlock.achievement.title} " +
                    "${glyphs.dash} ${unlock.achievement.description}"
            )
        }
    }

    fun moodLine(
        result: BuildProcessResult,
        glyphs: ConsoleGlyphs = ConsoleGlyphs.UNICODE,
    ): String {
        val name = result.state.pet.displayName
        val mood = when (result.pet.reaction) {
            PetReaction.FIXED_IT -> "is thrilled"
            PetReaction.HOP -> if (result.pet.fasterThanUsual) "is impressed" else "is happy"
            PetReaction.TEARS -> "is sad"
            PetReaction.SICK -> "doesn't feel so good"
        }
        val suffix = when {
            result.pet.xpGained > 0 && result.pet.fasterThanUsual ->
                "  (+${result.pet.xpGained} xp, faster than usual)"
            result.pet.xpGained > 0 -> "  (+${result.pet.xpGained} xp)"
            result.state.pet.failStreak > 1 -> "  (${result.state.pet.failStreak} in a row)"
            else -> ""
        }
        return "${glyphs.mood} $name $mood$suffix"
    }

    fun growthLine(
        result: BuildProcessResult,
        glyphs: ConsoleGlyphs = ConsoleGlyphs.UNICODE,
    ): String? {
        val stage = result.pet.grewTo ?: return null
        val name = result.state.pet.displayName
        val species = result.state.pet.species
        return if (species == PetSpecies.DRAGON && stage == PetStage.BABY) {
            "${glyphs.growth} $name hatched from the dragon egg!"
        } else {
            "${glyphs.growth} $name grew into a ${stage.displayName(species)}!"
        }
    }

    /** The optional once-a-month nudge that last month's Wrapped is ready. */
    fun wrappedNudge(
        periodLabel: String,
        glyphs: ConsoleGlyphs = ConsoleGlyphs.UNICODE,
    ): String = "${glyphs.mood} Your $periodLabel Wrapped is ready ${glyphs.dash} " +
        "run ./gradlew buildbuddyWrapped"
}
