package dev.buildbuddy.render

import dev.buildbuddy.model.PetCondition
import dev.buildbuddy.model.PetMood
import dev.buildbuddy.model.PetState

/**
 * How a UI host describes the pet between builds: the prototype's `moodLine()`, plus the plan's
 * Lonely condition, which the prototype has no week to show.
 */
object PetStatusText {

    fun moodLine(pet: PetState, name: String, now: Long): String = when {
        pet.condition(now) == PetCondition.LONELY -> "$name misses you"
        else -> when (pet.mood(now)) {
            PetMood.SICK -> "$name doesn’t feel so good"
            PetMood.SAD -> "$name is a bit down"
            PetMood.HAPPY -> "$name is very happy"
            PetMood.CONTENT, PetMood.SLEEPY -> "$name is happy"
        }
    }

    /** "Mochi · Junior · Mochi is happy", for the status bar. */
    fun tooltip(pet: PetState, name: String, now: Long): String =
        "$name · ${pet.stage.displayName(pet.species)} · ${moodLine(pet, name, now)}"
}
