package dev.buildbuddy.pet

import java.security.MessageDigest
import kotlin.math.cos
import kotlin.math.sin

/**
 * A [PetCanvas] that writes down what it was asked to draw instead of drawing it.
 *
 * core-pet may not touch AWT or Skia, so the golden tests record the drawing calls and compare a
 * summary of them. That catches a changed constant or a dropped shape without a pixel buffer, and
 * it keeps working on any machine and any JDK.
 */
class RecordingCanvas(
    override val width: Double = 400.0,
    override val height: Double = 300.0,
) : PetCanvas {

    /** A 2x3 affine matrix, column-major like Canvas2D's `setTransform`. */
    private class Matrix(
        var a: Double = 1.0,
        var b: Double = 0.0,
        var c: Double = 0.0,
        var d: Double = 1.0,
        var e: Double = 0.0,
        var f: Double = 0.0,
    ) {
        fun copy() = Matrix(a, b, c, d, e, f)

        fun multiply(na: Double, nb: Double, nc: Double, nd: Double, ne: Double, nf: Double) {
            val ra = a * na + c * nb
            val rb = b * na + d * nb
            val rc = a * nc + c * nd
            val rd = b * nc + d * nd
            val re = a * ne + c * nf + e
            val rf = b * ne + d * nf + f
            a = ra; b = rb; c = rc; d = rd; e = re; f = rf
        }

        fun x(px: Double, py: Double) = a * px + c * py + e
        fun y(px: Double, py: Double) = b * px + d * py + f
    }

    private class State(
        val matrix: Matrix,
        val alpha: Double,
        val lineWidth: Double,
        val lineCap: LineCap,
        val lineJoin: LineJoin,
        val lineDash: DoubleArray?,
        val fill: PetPaint,
        val stroke: PetPaint,
    )

    /** A path that remembers its commands and the points they touch. */
    inner class RecordPath : PetPath {
        val commands = StringBuilder()
        val points = ArrayList<DoubleArray>()

        private fun at(x: Double, y: Double) {
            points.add(doubleArrayOf(x, y))
        }

        override fun moveTo(x: Double, y: Double) {
            commands.append("M").append(n(x)).append(",").append(n(y)).append(" ")
            at(x, y)
        }

        override fun lineTo(x: Double, y: Double) {
            commands.append("L").append(n(x)).append(",").append(n(y)).append(" ")
            at(x, y)
        }

        override fun quadTo(cx: Double, cy: Double, x: Double, y: Double) {
            commands.append("Q").append(n(cx)).append(",").append(n(cy)).append(",")
                .append(n(x)).append(",").append(n(y)).append(" ")
            at(cx, cy)
            at(x, y)
        }

        override fun cubicTo(
            c1x: Double,
            c1y: Double,
            c2x: Double,
            c2y: Double,
            x: Double,
            y: Double,
        ) {
            commands.append("C").append(n(c1x)).append(",").append(n(c1y)).append(",")
                .append(n(c2x)).append(",").append(n(c2y)).append(",")
                .append(n(x)).append(",").append(n(y)).append(" ")
            at(c1x, c1y)
            at(c2x, c2y)
            at(x, y)
        }

        override fun arc(
            x: Double,
            y: Double,
            radius: Double,
            startAngle: Double,
            endAngle: Double,
            counterClockwise: Boolean,
        ) = ellipse(x, y, radius, radius, 0.0, startAngle, endAngle, counterClockwise)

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
            commands.append("E").append(n(x)).append(",").append(n(y)).append(",")
                .append(n(radiusX)).append(",").append(n(radiusY)).append(",")
                .append(n(rotation)).append(",").append(n(startAngle)).append(",")
                .append(n(endAngle)).append(",").append(counterClockwise).append(" ")
            // Sample the arc so the bounds are honest.
            val steps = 8
            for (i in 0..steps) {
                val t = startAngle + (endAngle - startAngle) * i / steps
                val lx = cos(t) * radiusX
                val ly = sin(t) * radiusY
                at(
                    x + lx * cos(rotation) - ly * sin(rotation),
                    y + lx * sin(rotation) + ly * cos(rotation),
                )
            }
        }

        override fun close() {
            commands.append("Z ")
        }

        override fun addPath(
            other: PetPath,
            translateX: Double,
            translateY: Double,
            rotate: Double,
        ) {
            val o = other as RecordPath
            commands.append("+[").append(o.commands).append("]@")
                .append(n(translateX)).append(",").append(n(translateY)).append(",")
                .append(n(rotate)).append(" ")
            o.points.forEach { p ->
                val lx = p[0] * cos(rotate) - p[1] * sin(rotate)
                val ly = p[0] * sin(rotate) + p[1] * cos(rotate)
                at(translateX + lx, translateY + ly)
            }
        }

        override fun isEmpty(): Boolean = points.isEmpty()
    }

    private var matrix = Matrix()
    private val stack = ArrayDeque<State>()

    private var fillValue: PetPaint = PetPaint.Solid(PetColor.TRANSPARENT)
    private var strokeValue: PetPaint = PetPaint.Solid(PetColor.TRANSPARENT)

    /** The paint the next fill or stroke would use, for tests of canvas decorators. */
    val currentFill: PetPaint get() = fillValue
    val currentStroke: PetPaint get() = strokeValue

    override var globalAlpha: Double = 1.0
    override var lineWidth: Double = 1.0
    override var lineCap: LineCap = LineCap.BUTT
    override var lineJoin: LineJoin = LineJoin.MITER
    override var lineDash: DoubleArray? = null

    /** Every operation, in order. */
    val ops = ArrayList<String>()

    var fills: Int = 0
        private set
    var strokes: Int = 0
        private set
    var clips: Int = 0
        private set
    var texts: Int = 0
        private set

    private var minX = Double.MAX_VALUE
    private var minY = Double.MAX_VALUE
    private var maxX = -Double.MAX_VALUE
    private var maxY = -Double.MAX_VALUE

    /** The box every drawn point fell inside, in device space. Empty when nothing was drawn. */
    fun bounds(): DoubleArray =
        if (minX > maxX) doubleArrayOf(0.0, 0.0, 0.0, 0.0) else doubleArrayOf(minX, minY, maxX, maxY)

    override fun newPath(): PetPath = RecordPath()

    override fun save() {
        stack.addLast(
            State(
                matrix.copy(),
                globalAlpha,
                lineWidth,
                lineCap,
                lineJoin,
                lineDash,
                fillValue,
                strokeValue,
            ),
        )
        ops.add("save")
    }

    override fun restore() {
        val s = stack.removeLastOrNull() ?: return
        matrix = s.matrix
        globalAlpha = s.alpha
        lineWidth = s.lineWidth
        lineCap = s.lineCap
        lineJoin = s.lineJoin
        lineDash = s.lineDash
        fillValue = s.fill
        strokeValue = s.stroke
        ops.add("restore")
    }

    override fun translate(x: Double, y: Double) {
        matrix.multiply(1.0, 0.0, 0.0, 1.0, x, y)
        ops.add("translate ${n(x)},${n(y)}")
    }

    override fun rotate(radians: Double) {
        matrix.multiply(cos(radians), sin(radians), -sin(radians), cos(radians), 0.0, 0.0)
        ops.add("rotate ${n(radians)}")
    }

    override fun scale(x: Double, y: Double) {
        matrix.multiply(x, 0.0, 0.0, y, 0.0, 0.0)
        ops.add("scale ${n(x)},${n(y)}")
    }

    override fun fillPaint(paint: PetPaint) {
        fillValue = paint
    }

    override fun strokePaint(paint: PetPaint) {
        strokeValue = paint
    }

    override fun fill(path: PetPath) {
        fills++
        record("fill", path, fillValue)
    }

    override fun stroke(path: PetPath) {
        strokes++
        record("stroke w=${n(lineWidth)} cap=$lineCap", path, strokeValue)
    }

    override fun clip(path: PetPath) {
        clips++
        record("clip", path, null)
    }

    override fun shadow(color: PetColor?, blur: Double) {
        ops.add("shadow ${color?.toString() ?: "none"} ${n(blur)}")
    }

    override fun fillText(text: String, x: Double, y: Double, sizePx: Double, bold: Boolean) {
        texts++
        ops.add("text \"$text\" ${n(matrix.x(x, y))},${n(matrix.y(x, y))} ${n(sizePx)} $bold")
        extend(matrix.x(x, y), matrix.y(x, y))
    }

    override fun measureText(text: String, sizePx: Double, bold: Boolean): Double =
        text.length * sizePx * 0.6

    private fun record(kind: String, path: PetPath, paint: PetPaint?) {
        val p = path as RecordPath
        p.points.forEach { extend(matrix.x(it[0], it[1]), matrix.y(it[0], it[1])) }
        ops.add("$kind a=${n(globalAlpha)} ${describe(paint)} [${p.commands.toString().trim()}]")
    }

    private fun extend(x: Double, y: Double) {
        if (!x.isFinite() || !y.isFinite()) return
        if (x < minX) minX = x
        if (y < minY) minY = y
        if (x > maxX) maxX = x
        if (y > maxY) maxY = y
    }

    private fun describe(paint: PetPaint?): String = when (paint) {
        null -> "-"
        is PetPaint.Solid -> paint.color.toString()
        is PetPaint.Linear -> "lin(${n(paint.x0)},${n(paint.y0)}->${n(paint.x1)},${n(paint.y1)}" +
            paint.stops.joinToString("") { ";${n(it.offset)}${it.color}" } + ")"

        is PetPaint.Radial -> "rad(${n(paint.x0)},${n(paint.y0)},${n(paint.r0)}->" +
            "${n(paint.x1)},${n(paint.y1)},${n(paint.r1)}" +
            paint.stops.joinToString("") { ";${n(it.offset)}${it.color}" } + ")"
    }

    /** A one-line fingerprint of everything that was drawn. */
    fun summary(): String {
        val b = bounds()
        val digest = MessageDigest.getInstance("SHA-256")
        ops.forEach { digest.update(it.toByteArray(Charsets.UTF_8)) }
        val hex = digest.digest().take(8).joinToString("") { "%02x".format(it) }
        return "ops=${ops.size} fills=$fills strokes=$strokes clips=$clips texts=$texts " +
            "bounds=[${n(b[0])},${n(b[1])},${n(b[2])},${n(b[3])}] digest=$hex"
    }

    private companion object {
        /** Rounds to 3 decimals so the golden files do not move with floating-point noise. */
        fun n(v: Double): String {
            if (!v.isFinite()) return "nan"
            val r = Math.round(v * 1000.0) / 1000.0
            return if (r == 0.0) "0" else r.toString()
        }
    }
}
