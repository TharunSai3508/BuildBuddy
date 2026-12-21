package dev.buildbuddy.pet

import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * A chain of 3x3 colour matrices over sRGB channels, the form the CSS Filter Effects spec gives
 * for `saturate()`, `sepia()` and `hue-rotate()`. Alpha is never touched, as in the spec.
 *
 * The prototype's sick panda is drawn under `filter: saturate(0.6) sepia(0.35) hue-rotate(40deg)`.
 * Those three are colour matrices applied per pixel, so applying them to every colour the panda
 * paints with gives the same picture without a per-pixel filter pass that no host canvas can
 * afford at 60 Hz.
 *
 * The stages are kept separate rather than multiplied into one matrix because browsers clamp
 * between filter functions: near-white overshoots 255 after `sepia`, is clamped, and only then
 * hue-rotated. One combined matrix would skip that clamp and tint the panda's white fur wrongly.
 */
class ColorMatrix private constructor(private val stages: List<DoubleArray>) {

    private val cache = ConcurrentHashMap<Int, Int>()

    /** This filter followed by [next], as in a CSS filter list. */
    fun then(next: ColorMatrix): ColorMatrix = ColorMatrix(stages + next.stages)

    fun apply(color: PetColor): PetColor {
        cache[color.argb]?.let { return PetColor(it) }
        var r = color.red.toDouble()
        var g = color.green.toDouble()
        var b = color.blue.toDouble()
        for (m in stages) {
            val nr = (m[0] * r + m[1] * g + m[2] * b).coerceIn(0.0, 255.0)
            val ng = (m[3] * r + m[4] * g + m[5] * b).coerceIn(0.0, 255.0)
            val nb = (m[6] * r + m[7] * g + m[8] * b).coerceIn(0.0, 255.0)
            r = nr
            g = ng
            b = nb
        }
        val mapped = PetColor.of(r.roundToInt(), g.roundToInt(), b.roundToInt(), color.alpha)
        // A drawing uses a few dozen colours; the bound only guards against a caller that
        // animates a colour continuously.
        if (cache.size > CACHE_LIMIT) cache.clear()
        cache[color.argb] = mapped.argb
        return mapped
    }

    fun apply(paint: PetPaint): PetPaint = when (paint) {
        is PetPaint.Solid -> PetPaint.Solid(apply(paint.color))
        is PetPaint.Linear -> paint.copy(stops = paint.stops.map { it.copy(color = apply(it.color)) })
        is PetPaint.Radial -> paint.copy(stops = paint.stops.map { it.copy(color = apply(it.color)) })
    }

    companion object {
        private const val CACHE_LIMIT = 512

        private const val LR = 0.213
        private const val LG = 0.715
        private const val LB = 0.072

        /** `saturate(s)`: 1 leaves colour alone, 0 is greyscale. */
        fun saturate(s: Double) = ColorMatrix(
            listOf(doubleArrayOf(
                LR + (1 - LR) * s, LG - LG * s, LB - LB * s,
                LR - LR * s, LG + (1 - LG) * s, LB - LB * s,
                LR - LR * s, LG - LG * s, LB + (1 - LB) * s,
            )),
        )

        /** `sepia(a)`: 0 leaves colour alone, 1 is full sepia. */
        fun sepia(amount: Double): ColorMatrix {
            val k = 1 - amount.coerceIn(0.0, 1.0)
            return ColorMatrix(
                listOf(doubleArrayOf(
                    0.393 + 0.607 * k, 0.769 - 0.769 * k, 0.189 - 0.189 * k,
                    0.349 - 0.349 * k, 0.686 + 0.314 * k, 0.168 - 0.168 * k,
                    0.272 - 0.272 * k, 0.534 - 0.534 * k, 0.131 + 0.869 * k,
                )),
            )
        }

        /** `hue-rotate(deg)`. */
        fun hueRotate(degrees: Double): ColorMatrix {
            val a = degrees * PI / 180
            val c = cos(a)
            val s = sin(a)
            return ColorMatrix(
                listOf(doubleArrayOf(
                    LR + c * (1 - LR) - s * LR, LG - c * LG - s * LG, LB - c * LB + s * (1 - LB),
                    LR - c * LR + s * 0.143, LG + c * (1 - LG) + s * 0.140, LB - c * LB - s * 0.283,
                    LR - c * LR - s * (1 - LR), LG - c * LG + s * LG, LB + c * (1 - LB) + s * LB,
                )),
            )
        }

        /** The prototype's sick panda: `saturate(0.6) sepia(0.35) hue-rotate(40deg)`, in that order. */
        val SICK_PANDA: ColorMatrix = saturate(0.6).then(sepia(0.35)).then(hueRotate(40.0))
    }
}

/**
 * A canvas that paints every colour through [matrix]: Canvas2D's `ctx.filter` for colour-matrix
 * filters. Everything except paints passes straight through, so paths built on it belong to
 * [inner] and the decorator costs one cached lookup per colour.
 */
class FilteredCanvas(
    private val inner: PetCanvas,
    private val matrix: ColorMatrix,
) : PetCanvas by inner {

    override fun fillPaint(paint: PetPaint) = inner.fillPaint(matrix.apply(paint))

    override fun strokePaint(paint: PetPaint) = inner.strokePaint(matrix.apply(paint))

    override fun shadow(color: PetColor?, blur: Double) =
        inner.shadow(color?.let(matrix::apply), blur)
}
