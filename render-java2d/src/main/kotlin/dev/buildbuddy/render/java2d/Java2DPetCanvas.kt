package dev.buildbuddy.render.java2d

import dev.buildbuddy.pet.ColorStop
import dev.buildbuddy.pet.LineCap
import dev.buildbuddy.pet.LineJoin
import dev.buildbuddy.pet.PetCanvas
import dev.buildbuddy.pet.PetColor
import dev.buildbuddy.pet.PetPaint
import dev.buildbuddy.pet.PetPath
import java.awt.AlphaComposite
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.Graphics2D
import java.awt.LinearGradientPaint
import java.awt.MultipleGradientPaint
import java.awt.Paint
import java.awt.RadialGradientPaint
import java.awt.RenderingHints
import java.awt.Shape
import java.awt.geom.AffineTransform
import java.awt.geom.Arc2D
import java.awt.geom.Path2D
import java.awt.geom.Point2D
import java.awt.geom.Rectangle2D
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/** A [PetPath] backed by `java.awt.geom.Path2D`. */
class Java2DPetPath : PetPath {

    val awt: Path2D.Double = Path2D.Double()

    override fun moveTo(x: Double, y: Double) = awt.moveTo(x, y)

    override fun lineTo(x: Double, y: Double) {
        if (awt.currentPoint == null) awt.moveTo(x, y) else awt.lineTo(x, y)
    }

    override fun quadTo(cx: Double, cy: Double, x: Double, y: Double) {
        if (awt.currentPoint == null) awt.moveTo(cx, cy)
        awt.quadTo(cx, cy, x, y)
    }

    override fun cubicTo(c1x: Double, c1y: Double, c2x: Double, c2y: Double, x: Double, y: Double) {
        if (awt.currentPoint == null) awt.moveTo(c1x, c1y)
        awt.curveTo(c1x, c1y, c2x, c2y, x, y)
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
        var extent = endAngle - startAngle
        if (!counterClockwise) {
            while (extent < 0) extent += TWO_PI
            if (extent > TWO_PI) extent = TWO_PI
        } else {
            while (extent > 0) extent -= TWO_PI
            if (extent < -TWO_PI) extent = -TWO_PI
        }
        // Canvas2D angles run clockwise on a y-down surface; Java2D's run counter-clockwise on a
        // y-up one, so both the start and the sweep are negated.
        val arc = Arc2D.Double(
            x - radiusX,
            y - radiusY,
            radiusX * 2,
            radiusY * 2,
            Math.toDegrees(-startAngle),
            Math.toDegrees(-extent),
            Arc2D.OPEN,
        )
        val shape: Shape = if (rotation != 0.0) {
            AffineTransform.getRotateInstance(rotation, x, y).createTransformedShape(arc)
        } else {
            arc
        }
        awt.append(shape, awt.currentPoint != null)
    }

    override fun close() {
        if (awt.currentPoint != null) awt.closePath()
    }

    override fun addPath(other: PetPath, translateX: Double, translateY: Double, rotate: Double) {
        val source = (other as Java2DPetPath).awt
        val at = AffineTransform.getTranslateInstance(translateX, translateY)
        if (rotate != 0.0) at.rotate(rotate)
        awt.append(at.createTransformedShape(source), false)
    }

    override fun isEmpty(): Boolean = awt.currentPoint == null

    private companion object {
        const val TWO_PI = PI * 2
    }
}

/**
 * Draws the pets onto a `Graphics2D`: the IDE overlay's host adapter, and the one the pet lab
 * uses so what you see in the lab is what the IDE draws.
 *
 * The canvas owns the `Graphics2D` it is given for the length of one paint: it changes transform,
 * clip, paint and composite freely, so hand it a `create()`d copy.
 */
class Java2DPetCanvas(
    private val g: Graphics2D,
    override val width: Double,
    override val height: Double,
    private val fontFamily: String = Font.SANS_SERIF,
) : PetCanvas {

    private class State(
        val transform: AffineTransform,
        val clip: Shape?,
        val alpha: Double,
        val lineWidth: Double,
        val lineCap: LineCap,
        val lineJoin: LineJoin,
        val lineDash: DoubleArray?,
        val fill: PetPaint,
        val stroke: PetPaint,
        val shadowColor: PetColor?,
        val shadowBlur: Double,
    )

    private val stack = ArrayDeque<State>()

    private var fillPaintValue: PetPaint = PetPaint.Solid(PetColor.of(0, 0, 0))
    private var strokePaintValue: PetPaint = PetPaint.Solid(PetColor.of(0, 0, 0))
    private var shadowColor: PetColor? = null
    private var shadowBlur: Double = 0.0

    override var globalAlpha: Double = 1.0
    override var lineWidth: Double = 1.0
    override var lineCap: LineCap = LineCap.BUTT
    override var lineJoin: LineJoin = LineJoin.MITER
    override var lineDash: DoubleArray? = null

    init {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
        g.setRenderingHint(
            RenderingHints.KEY_RENDERING,
            RenderingHints.VALUE_RENDER_QUALITY,
        )
        g.setRenderingHint(
            RenderingHints.KEY_TEXT_ANTIALIASING,
            RenderingHints.VALUE_TEXT_ANTIALIAS_ON,
        )
    }

    override fun newPath(): PetPath = Java2DPetPath()

    override fun save() {
        stack.addLast(
            State(
                AffineTransform(g.transform),
                g.clip,
                globalAlpha,
                lineWidth,
                lineCap,
                lineJoin,
                lineDash,
                fillPaintValue,
                strokePaintValue,
                shadowColor,
                shadowBlur,
            ),
        )
    }

    override fun restore() {
        val s = stack.removeLastOrNull() ?: return
        g.transform = s.transform
        g.clip = s.clip
        globalAlpha = s.alpha
        lineWidth = s.lineWidth
        lineCap = s.lineCap
        lineJoin = s.lineJoin
        lineDash = s.lineDash
        fillPaintValue = s.fill
        strokePaintValue = s.stroke
        shadowColor = s.shadowColor
        shadowBlur = s.shadowBlur
    }

    override fun translate(x: Double, y: Double) = g.translate(x, y)

    override fun rotate(radians: Double) = g.rotate(radians)

    override fun scale(x: Double, y: Double) = g.scale(x, y)

    override fun fillPaint(paint: PetPaint) {
        fillPaintValue = paint
    }

    override fun strokePaint(paint: PetPaint) {
        strokePaintValue = paint
    }

    override fun fill(path: PetPath) {
        val shape = (path as Java2DPetPath).awt
        drawShadow(shape)
        applyAlpha()
        g.paint = toAwt(fillPaintValue, shape)
        g.fill(shape)
    }

    override fun stroke(path: PetPath) {
        val shape = (path as Java2DPetPath).awt
        applyAlpha()
        g.paint = toAwt(strokePaintValue, shape)
        g.stroke = awtStroke()
        g.draw(shape)
    }

    override fun clip(path: PetPath) {
        g.clip((path as Java2DPetPath).awt)
    }

    override fun shadow(color: PetColor?, blur: Double) {
        shadowColor = color
        shadowBlur = blur
    }

    override fun fillText(text: String, x: Double, y: Double, sizePx: Double, bold: Boolean) {
        applyAlpha()
        g.paint = toAwt(fillPaintValue, null)
        g.font = font(sizePx, bold)
        g.drawString(text, x.toFloat(), y.toFloat())
    }

    override fun measureText(text: String, sizePx: Double, bold: Boolean): Double =
        g.getFontMetrics(font(sizePx, bold)).stringWidth(text).toDouble()

    // ---- internals ----

    private fun font(sizePx: Double, bold: Boolean): Font =
        Font(fontFamily, if (bold) Font.BOLD else Font.PLAIN, max(1.0, sizePx).toInt())

    private fun applyAlpha() {
        val a = globalAlpha.coerceIn(0.0, 1.0)
        g.composite = AlphaComposite.getInstance(AlphaComposite.SRC_OVER, a.toFloat())
    }

    private fun awtStroke(): BasicStroke {
        val cap = when (lineCap) {
            LineCap.BUTT -> BasicStroke.CAP_BUTT
            LineCap.ROUND -> BasicStroke.CAP_ROUND
            LineCap.SQUARE -> BasicStroke.CAP_SQUARE
        }
        val join = when (lineJoin) {
            LineJoin.MITER -> BasicStroke.JOIN_MITER
            LineJoin.ROUND -> BasicStroke.JOIN_ROUND
            LineJoin.BEVEL -> BasicStroke.JOIN_BEVEL
        }
        val w = max(0.01, lineWidth).toFloat()
        val dash = lineDash
            ?.map { max(0.01, it).toFloat() }
            ?.toFloatArray()
            ?.takeIf { it.isNotEmpty() }
        return if (dash == null) {
            BasicStroke(w, cap, join, 10f)
        } else {
            BasicStroke(w, cap, join, 10f, dash, 0f)
        }
    }

    /**
     * A stand-in for Canvas2D's blurred shadow: a stack of progressively wider, fainter outlines
     * under the shape, fading out roughly as a blur does. It reads as a glow at the sizes the pets
     * are drawn at and costs no offscreen buffer, which matters for an overlay repainting at 60 Hz.
     *
     * Canvas2D measures `shadowBlur` in device pixels and leaves the shadow untransformed, so the
     * blur is divided back out by the current scale before it becomes a stroke width in user space.
     * Without that the glow grows with the pet and swallows it.
     */
    private fun drawShadow(shape: Shape) {
        val color = shadowColor ?: return
        if (shadowBlur <= 0 || globalAlpha <= 0) return
        val scale = sqrt(abs(g.transform.determinant)).coerceAtLeast(1e-6)
        val reach = shadowBlur / scale
        val rings = 6
        val base = (color.alpha / 255.0) * globalAlpha * 0.18
        val paint = awtColor(color.withAlpha(1.0))
        for (i in rings downTo 1) {
            val falloff = 1.0 - (i - 1.0) / rings
            val a = base * falloff * falloff
            if (a < 0.004) continue
            g.composite = AlphaComposite.getInstance(
                AlphaComposite.SRC_OVER,
                a.coerceIn(0.0, 1.0).toFloat(),
            )
            g.paint = paint
            g.stroke = BasicStroke(
                max(0.01, reach * 2 * i / rings).toFloat(),
                BasicStroke.CAP_ROUND,
                BasicStroke.JOIN_ROUND,
            )
            g.draw(shape)
        }
    }

    private fun toAwt(paint: PetPaint, shape: Shape?): Paint = when (paint) {
        is PetPaint.Solid -> awtColor(paint.color)
        is PetPaint.Linear -> linear(paint, shape)
        is PetPaint.Radial -> radial(paint, shape)
    }

    private fun linear(paint: PetPaint.Linear, shape: Shape?): Paint {
        val stops = normalise(paint.stops) ?: return fallback(paint.stops, shape)
        if (abs(paint.x1 - paint.x0) < 1e-6 && abs(paint.y1 - paint.y0) < 1e-6) {
            return fallback(paint.stops, shape)
        }
        return LinearGradientPaint(
            Point2D.Double(paint.x0, paint.y0),
            Point2D.Double(paint.x1, paint.y1),
            stops.first,
            stops.second,
            MultipleGradientPaint.CycleMethod.NO_CYCLE,
        )
    }

    private fun radial(paint: PetPaint.Radial, shape: Shape?): Paint {
        val stops = normalise(paint.stops) ?: return fallback(paint.stops, shape)
        if (paint.r1 <= 0) return fallback(paint.stops, shape)
        // Canvas2D's inner circle becomes the focus point, which is the closest Java2D equivalent.
        var fx = paint.x0
        var fy = paint.y0
        val dx = fx - paint.x1
        val dy = fy - paint.y1
        val d = kotlin.math.hypot(dx, dy)
        if (d > paint.r1 * 0.99) {
            val k = paint.r1 * 0.99 / d
            fx = paint.x1 + dx * k
            fy = paint.y1 + dy * k
        }
        return RadialGradientPaint(
            Point2D.Double(paint.x1, paint.y1),
            paint.r1.toFloat(),
            Point2D.Double(fx, fy),
            stops.first,
            stops.second,
            MultipleGradientPaint.CycleMethod.NO_CYCLE,
        )
    }

    private fun fallback(stops: List<ColorStop>, shape: Shape?): Paint {
        @Suppress("UNUSED_EXPRESSION")
        shape
        return awtColor(stops.firstOrNull()?.color ?: PetColor.TRANSPARENT)
    }

    /** Java2D needs at least two strictly increasing fractions. */
    private fun normalise(stops: List<ColorStop>): Pair<FloatArray, Array<Color>>? {
        if (stops.size < 2) return null
        val fractions = FloatArray(stops.size)
        val colors = Array(stops.size) { awtColor(stops[it].color) }
        var previous = -1f
        for (i in stops.indices) {
            var f = stops[i].offset.coerceIn(0.0, 1.0).toFloat()
            if (f <= previous) f = previous + 1e-5f
            if (f > 1f) f = 1f
            if (f <= previous) return null
            fractions[i] = f
            previous = f
        }
        return fractions to colors
    }

    private fun awtColor(c: PetColor): Color = Color(c.red, c.green, c.blue, c.alpha)

    companion object {
        /** The bounds of one path, handy for tests and hit-testing. */
        fun boundsOf(path: PetPath): Rectangle2D = (path as Java2DPetPath).awt.bounds2D
    }
}
