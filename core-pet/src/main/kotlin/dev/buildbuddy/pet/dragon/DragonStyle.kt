package dev.buildbuddy.pet.dragon

import dev.buildbuddy.pet.PetColor

/** What the dragon leaves behind it as it flies. */
enum class TrailKind { SPARKLE, PETAL, SPARK, EMBER }

/**
 * One of the four dragon colourways, ported from the prototype's `STYLES`.
 *
 * [name] is the dragon's default name in that style; `Lei` is BuildBuddy's shipping dragon.
 */
data class DragonStyle(
    val id: String,
    val label: String,
    val name: String,
    val body: PetColor,
    val dark: PetColor,
    val light: PetColor,
    val belly: PetColor,
    val bellyDark: PetColor,
    val crest: PetColor,
    val crestTip: PetColor,
    val mane: PetColor,
    val horn: PetColor,
    val hornDark: PetColor,
    val whisker: PetColor,
    val eye: PetColor,
    val eyeGlow: PetColor,
    val glow: PetColor,
    val trail: TrailKind,
) {
    companion object {
        val AZURE = DragonStyle(
            id = "azure",
            label = "Azure",
            name = "Qing",
            body = PetColor.hex("#2F6FD6"),
            dark = PetColor.hex("#0B2560"),
            light = PetColor.hex("#9FE0FF"),
            belly = PetColor.hex("#EAF4FF"),
            bellyDark = PetColor.hex("#8FB0D8"),
            crest = PetColor.hex("#2F86E8"),
            crestTip = PetColor.hex("#C8F6FF"),
            mane = PetColor.hex("#D6F8FF"),
            horn = PetColor.hex("#E8C77A"),
            hornDark = PetColor.hex("#9C7A36"),
            whisker = PetColor.hex("#EAFBFF"),
            eye = PetColor.hex("#F4FBFF"),
            eyeGlow = PetColor.hex("#7FE6FF"),
            glow = PetColor.rgba(110, 205, 255, 0.6),
            trail = TrailKind.SPARKLE,
        )

        val SILVER = DragonStyle(
            id = "silver",
            label = "Silver",
            name = "Yin",
            body = PetColor.hex("#C3D0E2"),
            dark = PetColor.hex("#34415A"),
            light = PetColor.hex("#FFFFFF"),
            belly = PetColor.hex("#F7F2E4"),
            bellyDark = PetColor.hex("#B9AE98"),
            crest = PetColor.hex("#56698A"),
            crestTip = PetColor.hex("#EEF4FF"),
            mane = PetColor.hex("#F3F7FF"),
            horn = PetColor.hex("#2C3850"),
            hornDark = PetColor.hex("#18202F"),
            whisker = PetColor.hex("#26314A"),
            eye = PetColor.hex("#FFD84A"),
            eyeGlow = PetColor.hex("#FFE27A"),
            glow = PetColor.rgba(255, 255, 255, 0.55),
            trail = TrailKind.PETAL,
        )

        val STORM = DragonStyle(
            id = "storm",
            label = "Storm",
            name = "Lei",
            body = PetColor.hex("#1D4CB5"),
            dark = PetColor.hex("#06184A"),
            light = PetColor.hex("#6FD2FF"),
            belly = PetColor.hex("#A6DCFF"),
            bellyDark = PetColor.hex("#3C77C4"),
            crest = PetColor.hex("#0D2E82"),
            crestTip = PetColor.hex("#86EEFF"),
            mane = PetColor.hex("#8AEFFF"),
            horn = PetColor.hex("#CDD6E6"),
            hornDark = PetColor.hex("#6A778C"),
            whisker = PetColor.hex("#C4F2FF"),
            eye = PetColor.hex("#FFD23F"),
            eyeGlow = PetColor.hex("#FFE27A"),
            glow = PetColor.rgba(70, 200, 255, 0.8),
            trail = TrailKind.SPARK,
        )

        val CRIMSON = DragonStyle(
            id = "crimson",
            label = "Crimson",
            name = "Hong",
            body = PetColor.hex("#C8262B"),
            dark = PetColor.hex("#560A10"),
            light = PetColor.hex("#FF9A7A"),
            belly = PetColor.hex("#F8D97C"),
            bellyDark = PetColor.hex("#B98A2E"),
            crest = PetColor.hex("#E39A2E"),
            crestTip = PetColor.hex("#FFE9A8"),
            mane = PetColor.hex("#FFD47E"),
            horn = PetColor.hex("#F2DDA6"),
            hornDark = PetColor.hex("#9C7A36"),
            whisker = PetColor.hex("#FFE9A8"),
            eye = PetColor.hex("#FFE066"),
            eyeGlow = PetColor.hex("#FFB13B"),
            glow = PetColor.rgba(255, 160, 70, 0.45),
            trail = TrailKind.EMBER,
        )

        val ALL = listOf(AZURE, SILVER, STORM, CRIMSON)

        /** The one BuildBuddy ships. */
        val DEFAULT = STORM

        fun byId(id: String): DragonStyle = ALL.firstOrNull { it.id == id } ?: DEFAULT
    }
}

/** A style resolved for the dragon's current mood, with the three derived body shades added. */
class DragonPalette(style: DragonStyle, val sick: Boolean) {

    private fun m(c: PetColor) = if (sick) c.mix(SICK_TINT, 0.45) else c

    val body: PetColor = m(style.body)
    val dark: PetColor = m(style.dark)
    val light: PetColor = m(style.light)
    val belly: PetColor = m(style.belly)
    val bellyDark: PetColor = m(style.bellyDark)
    val crest: PetColor = m(style.crest)
    val crestTip: PetColor = m(style.crestTip)
    val mane: PetColor = m(style.mane)
    val horn: PetColor = m(style.horn)
    val hornDark: PetColor = m(style.hornDark)
    val whisker: PetColor = m(style.whisker)
    val eye: PetColor = m(style.eye)
    val eyeGlow: PetColor = m(style.eyeGlow)

    /** `glow` is an rgba literal in the prototype, which `sickPal` leaves alone. */
    val glow: PetColor = style.glow
    val trail: TrailKind = style.trail

    val far: PetColor = body.mix(dark, 0.35)
    val mid: PetColor = body.mix(light, 0.16)
    val hi: PetColor = body.mix(light, 0.34)

    companion object {
        val SICK_TINT: PetColor = PetColor.hex("#8FAE6A")
    }
}

/** The dragon's five life stages and the segment count each one draws with. */
object DragonStages {
    val NAMES = listOf("Egg", "Hatchling", "Junior", "Senior", "Legend")
    val MIN_BUILDS = listOf(0, 10, 60, 150, 400)

    /** `SEGS` in the prototype: how many body segments each stage has. */
    val SEGMENTS = listOf(0, 16, 24, 32, 42)

    fun segmentsFor(stageIndex: Int): Int = SEGMENTS[stageIndex.coerceIn(0, SEGMENTS.lastIndex)]
}
