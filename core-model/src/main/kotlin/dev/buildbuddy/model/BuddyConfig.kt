package dev.buildbuddy.model

/** Where the pet is drawn. */
enum class PetHost(val id: String) {
    IDE("ide"),
    DESKTOP("desktop");

    companion object {
        fun fromId(id: String?): PetHost =
            values().firstOrNull { it.id.equals(id, ignoreCase = true) } ?: IDE
    }
}

/**
 * User settings, owned by the IDE plugin (single writer) and read by every host.
 * The shape matches `config.json` in the plan exactly.
 */
data class BuddyConfig(
    val enabled: Boolean = true,
    val species: PetSpecies = PetSpecies.DRAGON,
    val petName: String = PetSpecies.DRAGON.defaultName,
    val home: String = "bottom-right",
    val napAfterSeconds: Int = 300,
    val napDuringSlowBuilds: Boolean = true,
    val petLives: PetHost = PetHost.IDE,
    val reducedMotion: Boolean = false,
    val consoleOutput: Boolean = true,
    val achievements: Boolean = true,
    val wrappedNudge: Boolean = true,
) {
    companion object {
        val DEFAULT = BuddyConfig()
    }
}
