package dev.buildbuddy.pet

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** An axis-aligned rectangle in canvas coordinates. */
data class PetBox(val left: Double, val top: Double, val right: Double, val bottom: Double) {
    val width: Double get() = right - left
    val height: Double get() = bottom - top

    fun union(other: PetBox?): PetBox = if (other == null) this else PetBox(
        min(left, other.left), min(top, other.top), max(right, other.right), max(bottom, other.bottom),
    )

    fun intersect(other: PetBox): PetBox? {
        val l = max(left, other.left)
        val t = max(top, other.top)
        val r = min(right, other.right)
        val b = min(bottom, other.bottom)
        return if (l < r && t < b) PetBox(l, t, r, b) else null
    }

    fun inflate(by: Double): PetBox = PetBox(left - by, top - by, right + by, bottom + by)
}

/**
 * A [PetCanvas] that paints nothing and only remembers where paint would have gone.
 *
 * A host that shows the pet in a small window of its own (the desktop companion) draws each
 * frame through this first to learn how big the window must be. The answer is conservative:
 * curves count their control points, arcs their whole circle, strokes half their width and
 * shadows their blur, so the real drawing always fits inside it.
 *
 * It also keeps a [fingerprint] of every call and argument in order. Two frames with the same
 * fingerprint paint the same pixels, so a host can skip repainting a layer that has not changed
 * (a home with its pet out, say) and lose nothing at all.
 */
class BoundsCanvas(
    override val width: Double,
    override val height: Double,
    /** The host's real text measure, so bubbles are sized as they will be painted. */
    private val measure: (text: String, sizePx: Double, bold: Boolean) -> Double,
) : PetCanvas {

    private class State(
        var m: DoubleArray,
        var alpha: Double,
        var lineWidth: Double,
        var cap: LineCap,
        var join: LineJoin,
        var dash: DoubleArray?,
        var shadowBlur: Double,
        var clip: PetBox?,
    ) {
        fun copy() = State(m.copyOf(), alpha, lineWidth, cap, join, dash, shadowBlur, clip)
    }

    private var s = State(doubleArrayOf(1.0, 0.0, 0.0, 1.0, 0.0, 0.0), 1.0, 1.0, LineCap.BUTT, LineJoin.MITER, null, 0.0, null)
    private val stack = ArrayDeque<State>()
    private var drawn: PetBox? = null
    private var print = SEED

    /** Everything painted so far, or null when nothing visible was. */
    fun bounds(): PetBox? = drawn

    /** A 64-bit summary of every call since [reset], arguments and order included. */
    fun fingerprint(): Long = Fingerprint.finish(print)

    /** Starts a new frame. */
    fun reset() {
        drawn = null
        print = SEED
        stack.clear()
        s = State(doubleArrayOf(1.0, 0.0, 0.0, 1.0, 0.0, 0.0), 1.0, 1.0, LineCap.BUTT, LineJoin.MITER, null, 0.0, null)
    }

    // ---- paths ----

    private class BoundsPath : PetPath {
        /** Points in the path's own space, x and y interleaved. Primitive, so a frame allocates little. */
        var points = DoubleArray(32)
        var size = 0
        var print = SEED

        private fun op(code: Long, vararg args: Double) {
            print = Fingerprint.mix(print, code)
            for (a in args) print = Fingerprint.mix(print, a)
        }

        private fun add(x: Double, y: Double) {
            if (size + 2 > points.size) points = points.copyOf(points.size * 2)
            points[size++] = x
            points[size++] = y
        }

        override fun moveTo(x: Double, y: Double) {
            op(1, x, y)
            add(x, y)
        }

        override fun lineTo(x: Double, y: Double) {
            op(2, x, y)
            add(x, y)
        }

        override fun quadTo(cx: Double, cy: Double, x: Double, y: Double) {
            op(3, cx, cy, x, y)
            add(cx, cy)
            add(x, y)
        }

        override fun cubicTo(c1x: Double, c1y: Double, c2x: Double, c2y: Double, x: Double, y: Double) {
            op(4, c1x, c1y, c2x, c2y, x, y)
            add(c1x, c1y)
            add(c2x, c2y)
            add(x, y)
        }

        override fun arc(x: Double, y: Double, radius: Double, startAngle: Double, endAngle: Double, counterClockwise: Boolean) {
            op(5, x, y, radius, startAngle, endAngle, if (counterClockwise) 1.0 else 0.0)
            ellipseBox(x, y, radius, radius, 0.0)
        }

        override fun ellipse(
            x: Double,
            y: Double,
            radiusX: Double,
            radiusY: Double,
            rotation: Double,
            startAngle: Double,
            endAngle: Double,
            counterClockwise: Boolean,
        ) {
            op(6, x, y, radiusX, radiusY, rotation, startAngle, endAngle, if (counterClockwise) 1.0 else 0.0)
            ellipseBox(x, y, radiusX, radiusY, rotation)
        }

        /** The corners of the box around the whole (rotated) ellipse: its hull. */
        private fun ellipseBox(x: Double, y: Double, rx: Double, ry: Double, rotation: Double) {
            val c = cos(rotation)
            val sn = sin(rotation)
            corner(x, y, -rx, -ry, c, sn)
            corner(x, y, rx, -ry, c, sn)
            corner(x, y, rx, ry, c, sn)
            corner(x, y, -rx, ry, c, sn)
        }

        private fun corner(x: Double, y: Double, dx: Double, dy: Double, c: Double, sn: Double) =
            add(x + dx * c - dy * sn, y + dx * sn + dy * c)

        override fun close() = op(7)

        override fun addPath(other: PetPath, translateX: Double, translateY: Double, rotate: Double) {
            val o = other as BoundsPath
            op(8, translateX, translateY, rotate)
            print = Fingerprint.mix(print, o.print)
            val c = cos(rotate)
            val sn = sin(rotate)
            var i = 0
            while (i < o.size) {
                val px = o.points[i]
                val py = o.points[i + 1]
                add(px * c - py * sn + translateX, px * sn + py * c + translateY)
                i += 2
            }
        }

        override fun isEmpty(): Boolean = size == 0
    }

    override fun newPath(): PetPath = BoundsPath()

    // ---- state ----

    private fun op(code: Long, vararg args: Double) {
        print = Fingerprint.mix(print, code)
        for (a in args) print = Fingerprint.mix(print, a)
    }

    override fun save() {
        op(20)
        stack.addLast(s.copy())
    }

    override fun restore() {
        op(21)
        stack.removeLastOrNull()?.let { s = it }
    }

    override fun translate(x: Double, y: Double) {
        op(22, x, y)
        concat(1.0, 0.0, 0.0, 1.0, x, y)
    }

    override fun rotate(radians: Double) {
        op(23, radians)
        concat(cos(radians), sin(radians), -sin(radians), cos(radians), 0.0, 0.0)
    }

    override fun scale(x: Double, y: Double) {
        op(24, x, y)
        concat(x, 0.0, 0.0, y, 0.0, 0.0)
    }

    /** current = current × (a b c d e f), as Canvas2D composes transforms. */
    private fun concat(a: Double, b: Double, c: Double, d: Double, e: Double, f: Double) {
        val m = s.m
        s.m = doubleArrayOf(
            m[0] * a + m[2] * b,
            m[1] * a + m[3] * b,
            m[0] * c + m[2] * d,
            m[1] * c + m[3] * d,
            m[0] * e + m[2] * f + m[4],
            m[1] * e + m[3] * f + m[5],
        )
    }

    override var globalAlpha: Double
        get() = s.alpha
        set(value) { op(25, value); s.alpha = value }

    override var lineWidth: Double
        get() = s.lineWidth
        set(value) { op(26, value); s.lineWidth = value }

    override var lineCap: LineCap
        get() = s.cap
        set(value) { op(27, value.ordinal.toDouble()); s.cap = value }

    override var lineJoin: LineJoin
        get() = s.join
        set(value) { op(28, value.ordinal.toDouble()); s.join = value }

    override var lineDash: DoubleArray?
        get() = s.dash
        set(value) {
            op(29, value?.size?.toDouble() ?: -1.0)
            value?.forEach { op(30, it) }
            s.dash = value
        }

    override fun fillPaint(paint: PetPaint) = paint(31, paint)
    override fun strokePaint(paint: PetPaint) = paint(32, paint)

    private fun paint(code: Long, paint: PetPaint) {
        when (paint) {
            is PetPaint.Solid -> op(code, 0.0, paint.color.argb.toDouble())
            is PetPaint.Linear -> op(code, 1.0, paint.x0, paint.y0, paint.x1, paint.y1)
            is PetPaint.Radial -> op(code, 2.0, paint.x0, paint.y0, paint.r0, paint.x1, paint.y1, paint.r1)
        }
        val stops = when (paint) {
            is PetPaint.Solid -> emptyList()
            is PetPaint.Linear -> paint.stops
            is PetPaint.Radial -> paint.stops
        }
        for (stop in stops) op(33, stop.offset, stop.color.argb.toDouble())
    }

    override fun shadow(color: PetColor?, blur: Double) {
        op(34, color?.argb?.toDouble() ?: Double.NaN, blur)
        s.shadowBlur = if (color == null || color.alpha == 0) 0.0 else max(0.0, blur)
    }

    // ---- drawing ----

    override fun fill(path: PetPath) {
        op(40)
        print = Fingerprint.mix(print, (path as BoundsPath).print)
        mark(path, 0.0)
    }

    override fun stroke(path: PetPath) {
        op(41)
        print = Fingerprint.mix(print, (path as BoundsPath).print)
        val m = s.m
        val scale = max(hypot(m[0], m[1]), hypot(m[2], m[3]))
        mark(path as BoundsPath, s.lineWidth / 2 * scale)
    }

    override fun clip(path: PetPath) {
        val p = path as BoundsPath
        op(42)
        print = Fingerprint.mix(print, p.print)
        val box = transformed(p.points, p.size) ?: return
        val current = s.clip
        // Clips that do not overlap leave nothing visible: an empty box, never "no clip".
        s.clip = if (current == null) box else current.intersect(box) ?: EMPTY
    }

    override fun fillText(text: String, x: Double, y: Double, sizePx: Double, bold: Boolean) {
        op(43, x, y, sizePx, if (bold) 1.0 else 0.0, text.length.toDouble())
        for (ch in text) op(44, ch.code.toDouble())
        val w = measure(text, sizePx, bold)
        val corners = doubleArrayOf(x, y - sizePx, x + w, y - sizePx, x + w, y + sizePx * 0.35, x, y + sizePx * 0.35)
        transformed(corners, corners.size)?.let { add(it) }
    }

    override fun measureText(text: String, sizePx: Double, bold: Boolean): Double = measure(text, sizePx, bold)

    private fun mark(path: BoundsPath, grow: Double) {
        val box = transformed(path.points, path.size) ?: return
        add(if (grow > 0) box.inflate(grow) else box)
    }

    private fun add(box: PetBox) {
        if (s.alpha <= 0.0) return
        var b = if (s.shadowBlur > 0) box.inflate(s.shadowBlur) else box
        s.clip?.let { clip -> b = b.intersect(clip) ?: return }
        drawn = b.union(drawn)
    }

    private fun transformed(points: DoubleArray, size: Int): PetBox? {
        if (size == 0) return null
        val m = s.m
        var l = Double.POSITIVE_INFINITY
        var t = Double.POSITIVE_INFINITY
        var r = Double.NEGATIVE_INFINITY
        var b = Double.NEGATIVE_INFINITY
        var i = 0
        while (i < size) {
            val x = points[i]
            val y = points[i + 1]
            val tx = m[0] * x + m[2] * y + m[4]
            val ty = m[1] * x + m[3] * y + m[5]
            l = min(l, tx); t = min(t, ty); r = max(r, tx); b = max(b, ty)
            i += 2
        }
        if (!l.isFinite() || !t.isFinite() || !r.isFinite() || !b.isFinite()) return null
        return PetBox(l, t, r, b)
    }

    private companion object {
        val EMPTY = PetBox(0.0, 0.0, 0.0, 0.0)
        const val SEED = -0x340d631b7bdddcdbL // FNV-1a's 64-bit offset basis
    }
}

/** A plain 64-bit mixing hash: FNV-1a over whole words, finished with a SplitMix64 avalanche. */
internal object Fingerprint {
    private const val PRIME = 0x100000001b3L

    fun mix(h: Long, v: Long): Long = (h xor v) * PRIME

    fun mix(h: Long, v: Double): Long = mix(h, v.toRawBits())

    fun finish(h: Long): Long {
        var z = h
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
        return z xor (z ushr 31)
    }
}
