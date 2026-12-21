package dev.buildbuddy.pet.quadruped

import dev.buildbuddy.pet.PetColor
import dev.buildbuddy.pet.PetPaint
import dev.buildbuddy.pet.shapes.verticalGradient

/** Which torso point list a species uses. */
enum class BodyKind { SLIM, DOG, PANDA }

/** Nub (panda), curl (dog) or the long swaying cat tail. */
enum class TailKind { CAT, CURL, NUB }

enum class EarKind { CAT, DOG, ROUND }

/**
 * One species' colours and proportions, ported from the prototype's `SPECIES` table.
 *
 * Every number here is load-bearing for the look, so they are copied as they are rather than
 * derived. [mark] is nullable because only the cat has tabby stripes.
 */
data class SpeciesPalette(
    val fur: PetColor,
    val hi: PetColor,
    val shade: PetColor,
    val line: PetColor,
    val white: PetColor,
    val mark: PetColor?,
    val nose: PetColor,
    val iris: PetColor,
    val earIn: PetColor,
    val black: PetColor = PetColor.hex("#26262E"),
    val blackHi: PetColor = PetColor.hex("#454552"),
    val body: BodyKind,
    val tail: TailKind,
    val ear: EarKind,
    val legR: Double,
    val headR: Double,
    val snout: Double,
    val socks: Boolean = false,
    val chestWhite: Boolean = false,
    val cheeks: Boolean = false,
    val patches: Boolean = false,
) {

    /** The washed-out green of a sick pet: every hex colour mixed 40% toward `#9AB56E`. */
    fun sick(): SpeciesPalette {
        fun m(c: PetColor) = c.mix(SICK_TINT, 0.4)
        // `mark` is an rgba() literal in the prototype, and sickPal() only touches `#` colours,
        // so it is deliberately left alone here too.
        return copy(
            fur = m(fur),
            hi = m(hi),
            shade = m(shade),
            line = m(line),
            white = m(white),
            nose = m(nose),
            iris = m(iris),
            earIn = m(earIn),
            black = m(black),
            blackHi = m(blackHi),
        )
    }

    companion object {
        val SICK_TINT: PetColor = PetColor.hex("#9AB56E")

        val CAT = SpeciesPalette(
            fur = PetColor.hex("#F0973F"),
            hi = PetColor.hex("#FFC27A"),
            shade = PetColor.hex("#C2601D"),
            line = PetColor.hex("#5A2A0C"),
            white = PetColor.hex("#FFF6EA"),
            mark = PetColor.rgba(176, 78, 16, 0.8),
            nose = PetColor.hex("#F28AA0"),
            iris = PetColor.hex("#A6D44E"),
            earIn = PetColor.hex("#F7A9B8"),
            body = BodyKind.SLIM,
            tail = TailKind.CAT,
            ear = EarKind.CAT,
            legR = 0.085,
            headR = 0.27,
            snout = 0.0,
            socks = true,
            chestWhite = true,
        )

        val DOG = SpeciesPalette(
            fur = PetColor.hex("#E07F2E"),
            hi = PetColor.hex("#F8B46E"),
            shade = PetColor.hex("#A9531A"),
            line = PetColor.hex("#4E260C"),
            white = PetColor.hex("#FFF3DF"),
            mark = null,
            nose = PetColor.hex("#1F1A1A"),
            iris = PetColor.hex("#3A2414"),
            earIn = PetColor.hex("#F6CDA8"),
            body = BodyKind.DOG,
            tail = TailKind.CURL,
            ear = EarKind.DOG,
            legR = 0.09,
            headR = 0.27,
            snout = 0.16,
            socks = true,
            chestWhite = true,
            cheeks = true,
        )

        val PANDA = SpeciesPalette(
            fur = PetColor.hex("#FBFAF6"),
            hi = PetColor.hex("#FFFFFF"),
            shade = PetColor.hex("#CFCBC0"),
            line = PetColor.hex("#17171C"),
            white = PetColor.hex("#FBFAF6"),
            mark = null,
            nose = PetColor.hex("#1B1B20"),
            iris = PetColor.hex("#141418"),
            earIn = PetColor.hex("#26262E"),
            black = PetColor.hex("#26262E"),
            blackHi = PetColor.hex("#454552"),
            body = BodyKind.PANDA,
            tail = TailKind.NUB,
            ear = EarKind.ROUND,
            legR = 0.125,
            headR = 0.32,
            snout = 0.02,
            patches = true,
        )
    }
}

/** The vertical fur gradient every body part is filled with. `dark` is the far-side variant. */
fun furGradient(
    p: SpeciesPalette,
    u: Double,
    top: Double,
    bottom: Double,
    dark: Boolean = false,
): PetPaint.Linear {
    val f = if (dark) p.fur.mix(p.shade, 0.55) else p.fur
    return verticalGradient(
        top * u,
        bottom * u,
        0.0 to if (dark) p.hi.mix(p.shade, 0.5) else p.hi,
        0.45 to f,
        1.0 to if (dark) p.shade.mix(p.line, 0.25) else p.shade,
    )
}

/** The same thing for the panda's black limbs and ears. */
fun blackGradient(
    p: SpeciesPalette,
    u: Double,
    top: Double,
    bottom: Double,
    dark: Boolean = false,
): PetPaint.Linear = verticalGradient(
    top * u,
    bottom * u,
    0.0 to if (dark) PetColor.hex("#2A2A33") else p.blackHi,
    1.0 to if (dark) PetColor.hex("#101014") else p.black,
)
