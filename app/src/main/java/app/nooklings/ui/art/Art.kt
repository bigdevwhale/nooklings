package app.nooklings.ui.art

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import app.nooklings.data.Jar
import app.nooklings.domain.Catch
import app.nooklings.domain.Pet
import app.nooklings.domain.Tag
import kotlin.math.roundToInt
import kotlin.math.sin

/** Global switches for the art. */
object Art {
    /** Screenshots and renders want a still frame: no loop, a fixed moment. */
    @Volatile var still = false

    /** The scene is drawn again about this often. */
    const val FRAME_MS = 40L
}

/** A frame counter that ticks while on screen (or sits at a fixed frame for renders). */
@Composable
fun rememberTick(): Int {
    var tick by remember { mutableIntStateOf(if (Art.still) 40 else 0) }
    if (!Art.still) {
        LaunchedEffect(Unit) {
            var last = 0L
            while (true) withFrameMillis { ms -> if (ms - last >= Art.FRAME_MS) { last = ms; tick++ } }
        }
    }
    return tick
}

fun rgb(r: Int, g: Int, b: Int): Int = (0xFF shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)

/** Two colours mixed, [t] of the way from [a] to [b]. */
fun mix(a: Int, b: Int, t: Float): Int {
    fun one(sh: Int) = (((a shr sh) and 255) + (((b shr sh) and 255) - ((a shr sh) and 255)) * t).roundToInt()
    return rgb(one(16), one(8), one(0))
}

fun color(rgb: Int) = Color(0xFF000000 or (rgb.toLong() and 0xFFFFFF))

/** Draws [img] with its bottom centre at ([cx], [bottom]), [scale] screen pixels per picture pixel. */
fun DrawScope.put(img: ImageBitmap, cx: Float, bottom: Float, scale: Float, alpha: Float = 1f, flip: Boolean = false,
                  filter: ColorFilter? = null, from: Float = 0f, breathe: Float = 1f) {
    val w = img.width * scale
    val h = img.height * scale * breathe
    val top = bottom - h
    val sy = (img.height * from).roundToInt()
    fun go() = drawImage(img, IntOffset(0, sy), IntSize(img.width, img.height - sy),
        IntOffset((cx - w / 2).roundToInt(), (top + h * from).roundToInt()), IntSize(w.roundToInt(), (h * (1 - from)).roundToInt()),
        alpha = alpha.coerceIn(0f, 1f), colorFilter = filter, filterQuality = FilterQuality.High)
    if (flip) {
        drawContext.transform.scale(-1f, 1f, Offset(cx, bottom)); go(); drawContext.transform.scale(-1f, 1f, Offset(cx, bottom))
    } else go()
}

/** What a jar looks like: its colour, its kind (and the second kind of jam), whether it's rare, and whether a note is inside. */
data class JarLook(val tint: Int, val tag: Tag, val tag2: Tag? = null, val rare: Boolean = false, val memo: Boolean = false)

fun Jar.look() = JarLook(tint, tag, tag2, rare, kind == Catch.MEMO)

/** The jar pictures: capped, open, and the rolled note. */
class JarPics(val capped: ImageBitmap, val open: ImageBitmap, val note: ImageBitmap)

@Composable
fun jarPics() = JarPics(pic(Pics.JAR[0]), pic(Pics.JAR[1]), pic(Pics.JAR[3]))

/** The jar's height for a [width]. */
fun JarPics.height(width: Float, lid: Boolean = true) = (if (lid) capped else open).let { width * it.height / it.width }

/**
 * A jar at ([x], [y]) top left, [width] wide: the caught moment fills the glass in its colour (jam in two layers, a note
 * rolled up inside), then the painted glass and the gingham cap over it.
 */
fun DrawScope.drawJar(p: JarPics, j: JarLook, x: Float, y: Float, width: Float, fill: Float = 1f, lid: Boolean = true, alpha: Float = 1f, t: Double = 0.0) {
    val img = if (lid) p.capped else p.open
    val h = width * img.height / img.width
    // the inside of the glass, as parts of the picture
    val (l, top, r, b) = if (lid) listOf(.10f, .45f, .90f, .935f) else listOf(.08f, .22f, .92f, .935f)
    val il = x + width * l; val ir = x + width * r; val ib = y + h * b; val it = y + h * top
    if (fill > 0f) {
        val level = ib - (ib - it) * (fill.coerceIn(0f, 1f) * .9f)
        val c = color(j.tint)
        val rad = CornerRadius(width * .12f)
        val inside = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(il, level, ir, ib, rad, rad, rad, rad)) }
        clipPath(inside) {
            drawRect(Brush.verticalGradient(listOf(lerp(c, Color.White, .35f), c, lerp(c, Color.Black, .22f)), level, ib), Offset(il, level), Size(ir - il, ib - level), alpha = .9f * alpha)
            j.tag2?.let { t2 ->
                val c2 = color(t2.color); val m = level + (ib - level) * .5f
                drawRect(Brush.verticalGradient(listOf(lerp(c2, Color.White, .25f), lerp(c2, Color.Black, .2f)), m, ib), Offset(il, m), Size(ir - il, ib - m), alpha = .9f * alpha)
            }
            // a light surface line, and for rare jars a few slow sparks
            drawRect(lerp(c, Color.White, .6f), Offset(il, level), Size(ir - il, width * .02f), alpha = .8f * alpha)
            if (j.rare) for (i in 0 until 5) {
                val ph = ((t * .25 + i * .37) % 1.0).toFloat()
                drawCircle(Color.White, width * .025f, Offset(il + (ir - il) * ((i * .29f + .13f) % 1f), ib - (ib - level) * ph), alpha = (sin(ph * Math.PI).toFloat() * .9f) * alpha)
            }
        }
        if (j.memo && fill >= .5f) {
            val nw = (ir - il) * .86f; val nh = nw * p.note.height / p.note.width
            drawImage(p.note, IntOffset.Zero, IntSize(p.note.width, p.note.height), IntOffset((il + (ir - il - nw) / 2).roundToInt(), (ib - nh - (ib - it) * .12f).roundToInt()),
                IntSize(nw.roundToInt(), nh.roundToInt()), alpha = alpha, filterQuality = FilterQuality.High)
        }
    }
    drawImage(img, IntOffset.Zero, IntSize(img.width, img.height), IntOffset(x.roundToInt(), y.roundToInt()), IntSize(width.roundToInt(), h.roundToInt()),
        alpha = alpha, filterQuality = FilterQuality.High)
}

/** A jar on its own, filling its width. */
@Composable
fun JarPic(j: JarLook, modifier: Modifier = Modifier, fill: Float = 1f, lid: Boolean = true) {
    val p = jarPics()
    val img = if (lid) p.capped else p.open
    Canvas(modifier.aspectRatio(img.width.toFloat() / img.height)) { drawJar(p, j, 0f, 0f, size.width, fill, lid) }
}

/** A lodger's painted frame; [dark] shows only the shape of someone who hasn't come yet. */
@Composable
fun PetPic(p: Pet, modifier: Modifier = Modifier, frame: Int = Pics.AWAKE, dark: Boolean = false, flip: Boolean = false) {
    Image(pic(Pics.pet(p, frame)), null, modifier.then(if (flip) Modifier.scale(-1f, 1f) else Modifier),
        colorFilter = if (dark) ColorFilter.tint(Color(0xFF2A2D4E), BlendMode.SrcIn) else null, filterQuality = FilterQuality.High)
}

/** A small heart, centre at [c], [s] across. */
fun DrawScope.heart(c: Offset, s: Float, col: Color, alpha: Float) {
    val p = Path().apply {
        moveTo(c.x, c.y + s * .42f)
        cubicTo(c.x - s * .7f, c.y - s * .05f, c.x - s * .32f, c.y - s * .62f, c.x, c.y - s * .22f)
        cubicTo(c.x + s * .32f, c.y - s * .62f, c.x + s * .7f, c.y - s * .05f, c.x, c.y + s * .42f)
        close()
    }
    drawPath(p, col, alpha = alpha)
}

/** A sleepy «z», [s] high. */
fun DrawScope.zed(c: Offset, s: Float, col: Color, alpha: Float) {
    val p = Path().apply { moveTo(c.x - s * .4f, c.y - s * .5f); lineTo(c.x + s * .4f, c.y - s * .5f); lineTo(c.x - s * .4f, c.y + s * .5f); lineTo(c.x + s * .4f, c.y + s * .5f) }
    drawPath(p, col, alpha = alpha, style = Stroke(width = s * .16f, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
}
