package dev.buildbuddy.pet

/**
 * A colour as packed ARGB. core-pet cannot use `java.awt.Color`, and the prototype's palettes
 * are hex strings, so this is the smallest thing that serves both.
 */
@JvmInline
value class PetColor(val argb: Int) {

    val alpha: Int get() = (argb ushr 24) and 0xFF
    val red: Int get() = (argb ushr 16) and 0xFF
    val green: Int get() = (argb ushr 8) and 0xFF
    val blue: Int get() = argb and 0xFF

    fun withAlpha(a: Double): PetColor =
        PetColor((argb and 0x00FFFFFF) or ((a.coerceIn(0.0, 1.0) * 255).toInt() shl 24))

    /** Linear blend toward [other]; `t` of 0 keeps this colour. */
    fun mix(other: PetColor, t: Double): PetColor {
        val k = t.coerceIn(0.0, 1.0)
        fun channel(a: Int, b: Int) = (a + (b - a) * k).toInt().coerceIn(0, 255)
        return of(
            channel(red, other.red),
            channel(green, other.green),
            channel(blue, other.blue),
            channel(alpha, other.alpha),
        )
    }

    override fun toString(): String = "#%08x".format(argb)

    companion object {
        val TRANSPARENT = PetColor(0)

        fun of(r: Int, g: Int, b: Int, a: Int = 255): PetColor =
            PetColor((a shl 24) or (r shl 16) or (g shl 8) or b)

        /** Parses `#RGB`, `#RRGGBB` and `#AARRGGBB`, the way the prototype writes colours. */
        fun hex(value: String): PetColor {
            val text = value.removePrefix("#")
            return when (text.length) {
                3 -> {
                    val r = text[0].digitToInt(16) * 17
                    val g = text[1].digitToInt(16) * 17
                    val b = text[2].digitToInt(16) * 17
                    of(r, g, b)
                }
                6 -> PetColor(0xFF000000.toInt() or text.toInt(16))
                8 -> PetColor(text.toLong(16).toInt())
                else -> throw IllegalArgumentException("not a colour: $value")
            }
        }

        /** The prototype's `rgba(r,g,b,a)` literals. */
        fun rgba(r: Int, g: Int, b: Int, a: Double): PetColor =
            of(r, g, b, (a.coerceIn(0.0, 1.0) * 255).toInt())
    }
}

/** One stop of a gradient: offset in 0..1 and the colour there. */
data class ColorStop(val offset: Double, val color: PetColor)

/** What a fill or stroke is painted with. */
sealed interface PetPaint {
    data class Solid(val color: PetColor) : PetPaint

    data class Linear(
        val x0: Double,
        val y0: Double,
        val x1: Double,
        val y1: Double,
        val stops: List<ColorStop>,
    ) : PetPaint

    data class Radial(
        val x0: Double,
        val y0: Double,
        val r0: Double,
        val x1: Double,
        val y1: Double,
        val r1: Double,
        val stops: List<ColorStop>,
    ) : PetPaint
}

enum class LineCap { BUTT, ROUND, SQUARE }
enum class LineJoin { MITER, ROUND, BEVEL }

/**
 * A path under construction. Mirrors the subset of Canvas2D the prototype actually uses, so the
 * port can stay shape-for-shape faithful.
 *
 * Angles are radians and y grows downward, exactly as in the browser.
 */
interface PetPath {
    fun moveTo(x: Double, y: Double)
    fun lineTo(x: Double, y: Double)
    fun quadTo(cx: Double, cy: Double, x: Double, y: Double)
    fun cubicTo(c1x: Double, c1y: Double, c2x: Double, c2y: Double, x: Double, y: Double)

    /** Canvas2D `arc`: appends a line to the start point if the path is not empty. */
    fun arc(
        x: Double,
        y: Double,
        radius: Double,
        startAngle: Double,
        endAngle: Double,
        counterClockwise: Boolean = false,
    )

    fun ellipse(
        x: Double,
        y: Double,
        radiusX: Double,
        radiusY: Double,
        rotation: Double,
        startAngle: Double,
        endAngle: Double,
        counterClockwise: Boolean = false,
    )

    fun close()

    /** Appends [other], optionally translated and rotated, the way `Path2D.addPath` does. */
    fun addPath(other: PetPath, translateX: Double = 0.0, translateY: Double = 0.0, rotate: Double = 0.0)

    fun isEmpty(): Boolean
}

/**
 * Everything core-pet needs in order to draw. One adapter per host: `Java2DPetCanvas` in the IDE
 * plugin, `SkiaPetCanvas` in the desktop companion. Adding a host means writing one of these and
 * touching no pet code at all.
 */
interface PetCanvas {

    /** Logical size of the area the pet lives in. */
    val width: Double
    val height: Double

    fun newPath(): PetPath

    fun save()
    fun restore()

    fun translate(x: Double, y: Double)
    fun rotate(radians: Double)
    fun scale(x: Double, y: Double)

    /**
     * The alpha every fill and stroke is composited with, exactly as Canvas2D's `globalAlpha`:
     * assigning replaces the value rather than multiplying it, and `save`/`restore` carry it.
     */
    var globalAlpha: Double

    var lineWidth: Double
    var lineCap: LineCap
    var lineJoin: LineJoin

    /** Dash pattern for strokes, as Canvas2D's `setLineDash`. Null or empty means solid. */
    var lineDash: DoubleArray?

    fun fillPaint(paint: PetPaint)
    fun strokePaint(paint: PetPaint)

    fun fill(path: PetPath)
    fun stroke(path: PetPath)
    fun clip(path: PetPath)

    /**
     * A soft glow behind the next fill, as Canvas2D's `shadowColor` + `shadowBlur`. Hosts that
     * cannot blur cheaply may approximate it; passing null turns it off.
     */
    fun shadow(color: PetColor?, blur: Double)

    /** Used only for the `z` of a sleeping pet and for speech bubbles. */
    fun fillText(text: String, x: Double, y: Double, sizePx: Double, bold: Boolean = false)

    fun measureText(text: String, sizePx: Double, bold: Boolean = false): Double
}

// ---- small conveniences shared by every drawing file ----

fun PetCanvas.fillColor(color: PetColor) = fillPaint(PetPaint.Solid(color))
fun PetCanvas.strokeColor(color: PetColor) = strokePaint(PetPaint.Solid(color))

/** `save()`, run [block], `restore()` — even if [block] throws. */
inline fun <T> PetCanvas.layer(block: () -> T): T {
    save()
    try {
        return block()
    } finally {
        restore()
    }
}

fun PetCanvas.path(build: PetPath.() -> Unit): PetPath = newPath().apply(build)

fun PetCanvas.fillPath(paint: PetPaint, build: PetPath.() -> Unit) {
    fillPaint(paint)
    fill(path(build))
}

fun PetCanvas.strokePath(color: PetColor, width: Double, build: PetPath.() -> Unit) {
    strokeColor(color)
    lineWidth = width
    stroke(path(build))
}

fun linear(
    x0: Double,
    y0: Double,
    x1: Double,
    y1: Double,
    vararg stops: Pair<Double, PetColor>,
): PetPaint.Linear = PetPaint.Linear(x0, y0, x1, y1, stops.map { ColorStop(it.first, it.second) })

fun radial(
    x: Double,
    y: Double,
    radius: Double,
    vararg stops: Pair<Double, PetColor>,
): PetPaint.Radial =
    PetPaint.Radial(x, y, 0.0, x, y, radius, stops.map { ColorStop(it.first, it.second) })
