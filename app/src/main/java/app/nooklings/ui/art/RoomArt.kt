package app.nooklings.ui.art

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import app.nooklings.R
import app.nooklings.domain.At
import app.nooklings.domain.Gift
import app.nooklings.domain.Lodger
import app.nooklings.domain.Pet
import app.nooklings.domain.Phase
import app.nooklings.domain.Rest
import app.nooklings.domain.Thing
import app.nooklings.domain.Wx
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** A jar on the pantry shelf. */
class ShelfJar(val id: Long, val look: JarLook)

/** What the room shows: who lives here and how they are, the jars, the gifts, and outside. */
class RoomModel(
    val lodgers: Map<Pet, Lodger>,
    /** The newest jars, oldest first; the shelves hold [RoomScene.SLOTS]. */
    val jars: List<ShelfJar>,
    val gifts: Set<Gift>,
    val phase: Phase,
    val wx: Wx,
    val temp: Int? = null,
    val wind: Double = 8.0,
    val autumn: Boolean = false,
    /** Things moved from their usual places. */
    val spots: Map<Thing, At> = emptyMap(),
)

/** What moves this frame beyond the idle loop. */
class RoomFx(
    /** Everyone by the stove: full in the evening, or listening to an opened jar. */
    val pile: Boolean = false,
    /** The stove flares while a jar is open, and those who came to listen are awake. */
    val flare: Boolean = false,
    /** A jar flying to its slot: which, how far along (0..1). */
    val flyId: Long? = null,
    val fly: Double = 0.0,
    /** Lodgers fading in as they arrive (0..1). */
    val fade: Map<Pet, Float> = emptyMap(),
    /** Hearts over lodgers who just ate: pet and age in seconds. */
    val hearts: List<Pair<Pet, Double>> = emptyList(),
    /** Seconds since the jar landed, for the sparks. */
    val landedAge: Double? = null,
    /** Wall-clock time for the clock on the wall. */
    val clock: Long = System.currentTimeMillis(),
    /** Things are being moved: each has an outline; [held] is under the finger at [heldAt]. */
    val moving: Boolean = false,
    val held: Thing? = null,
    val heldAt: At? = null,
)

sealed class Spot {
    data class Lodger(val pet: Pet) : Spot()
    data class Jar(val id: Long) : Spot()
    data object Pantry : Spot()
    data object Stove : Spot()
    data class Item(val thing: Thing) : Spot()
}

/** Every picture the room needs. */
class RoomPics(val day: ImageBitmap, val night: ImageBitmap, val pets: Map<Pet, List<ImageBitmap>>, val items: List<ImageBitmap>, val jar: JarPics)

/** Made once: a new set on every frame would make a new room too, and drop whatever is being dragged in it. */
@Composable
fun roomPics(): RoomPics {
    val ctx = LocalContext.current
    val jar = jarPics()
    return remember {
        fun pic(id: Int) = Pics.get(ctx, id)
        RoomPics(pic(R.drawable.room_day), pic(R.drawable.room_night), Pet.entries.associateWith { p -> (0 until 6).map { pic(Pics.pet(p, it)) } }, Pics.ITEM.map { pic(it) }, jar)
    }
}

/**
 * The room, painted (tools/gen_art.py): the window with the real sky behind its panes, the pantry of glowing jars,
 * the tiled stove with the cat on top and a fire inside, the table with the lamp and the dormouse's cup, the
 * hedgehog's felt boot and the raccoon's basket on the floor. Places are parts of the picture's width ([u]) and
 * height ([v]); sizes are parts of its width. Day and evening are two paintings of the same room, blended by the phase.
 */
class RoomScene(val m: RoomModel, private val pics: RoomPics) {
    companion object {
        /** Width by height of the painting. */
        const val ASPECT = 2f / 3f
        const val SLOTS = 18
        private val WINDOW = floatArrayOf(.0937f, .1283f, .3281f, .3027f)
        private val SHELVES = floatArrayOf(.161f, .227f, .288f)
        private const val SHELF_L = .436f
        private const val SHELF_R = .684f
        private const val JAR_W = .036f
        private val FIRE = floatArrayOf(.858f, .566f)
        private val LAMP = floatArrayOf(.08f, .384f)
        private val CLOCK = floatArrayOf(.590f, .363f, .031f)
        private const val TABLE = .452f

        /** Each lodger's own spot: centre, bottom, height of the awake picture. */
        val POS = mapOf(
            Pet.CAT to floatArrayOf(.865f, .2f, .15f), Pet.DORMOUSE to floatArrayOf(.34f, .0f, .075f), Pet.MOTH to floatArrayOf(.205f, TABLE + .002f, .085f),
            Pet.BULLFINCH to floatArrayOf(.30f, .327f, .095f), Pet.HEDGEHOG to floatArrayOf(.29f, .80f, .12f), Pet.RACCOON to floatArrayOf(.64f, .0f, .16f),
        )

        /** Everyone by the stove, back to front, facing the fire. */
        val PILE = listOf(
            Pet.BULLFINCH to floatArrayOf(.63f, .655f), Pet.MOTH to floatArrayOf(.40f, .665f), Pet.RACCOON to floatArrayOf(.51f, .725f),
            Pet.CAT to floatArrayOf(.75f, .73f), Pet.HEDGEHOG to floatArrayOf(.30f, .76f), Pet.DORMOUSE to floatArrayOf(.43f, .795f),
        )

        private val ITEM = mapOf(
            Thing.RUG to Pics.RUG, Thing.CANDLE to Pics.CANDLE, Thing.POSTCARD to Pics.POSTCARD, Thing.ROWAN to Pics.ROWAN, Thing.LEAF to Pics.LEAF,
            Thing.GARLAND to Pics.GARLAND, Thing.BOOT to Pics.BOOT, Thing.BASKET to Pics.BASKET, Thing.CUP to Pics.CUP, Thing.YARN to Pics.YARN, Thing.APPLE to Pics.APPLE,
        )

        fun slot(k: Int): FloatArray {
            val step = (SHELF_R - SHELF_L) / 6
            return floatArrayOf(SHELF_L + step * (k % 6 + .5f), SHELVES[k / 6])
        }
    }

    private val has = m.gifts
    private val shelf = m.jars.takeLast(SLOTS)
    private val hits = ArrayList<Pair<Rect, Spot>>()
    private val things = ArrayList<Pair<Rect, Thing>>()
    private var W = 1f
    private var H = 1f

    private fun x(u: Float) = u * W
    private fun y(v: Float) = v * H

    private val night: Float get() = when (m.phase) { Phase.DAY -> 0f; Phase.DAWN -> .55f; Phase.EVENING -> .72f; Phase.NIGHT -> 1f }
    private val dim: Float get() = when (m.wx) { Wx.CLEAR -> 0f; Wx.CLOUDY -> .04f; Wx.OVERCAST -> .12f; Wx.DRIZZLE -> .12f; Wx.RAIN -> .16f; Wx.SNOW -> .06f; Wx.FOG -> .12f; Wx.STORM -> .22f }

    private fun heat(fx: RoomFx) = min(1.5, .35 + .65 * ((m.lodgers[Pet.CAT]?.food ?: 50.0) / 100) + if (fx.flare) .5 else 0.0).toFloat()

    fun pose(p: Pet, t: Double, listening: Boolean = false, happy: Boolean = false): Int {
        val l = m.lodgers.getValue(p)
        val sleep = l.cold || (!listening && ((m.phase == Phase.NIGHT && p != Pet.MOTH) || (p == Pet.DORMOUSE && l.fed)))
        return when {
            l.cold -> Pics.COLD
            sleep -> Pics.SLEEP
            listening -> Pics.LISTEN
            happy -> Pics.HAPPY
            else -> {
                // now and then they look up; the fed ones smile
                val ph = (t + (p.ordinal * 2.9)) % 9.0
                when { ph < 1.6 -> Pics.LOOK; l.fed && ph in 4.5..5.8 -> Pics.HAPPY; else -> Pics.AWAKE }
            }
        }
    }

    /** Lodgers in the dark take the room's evening colour, warmer near the lamp and the fire. */
    private fun shade(u: Float, v: Float, fx: RoomFx): ColorFilter? {
        val n = night
        if (n <= 0f && dim <= 0f) return null
        val warm = max(max(0f, 1 - hypot(u - LAMP[0], (v - LAMP[1]) * 1.4f) / .42f), max(0f, 1 - hypot(u - FIRE[0], (v - FIRE[1]) * 1.2f) / .5f) * heat(fx))
        val cool = lerp(Color.White, Color(0xFF6E72A8), n * .75f + dim)
        val mul = lerp(cool, Color(0xFFFFE2B8), (warm * n).coerceIn(0f, 1f))
        return ColorFilter.lighting(mul, Color.Black)
    }

    fun draw(d: DrawScope, t: Double, fx: RoomFx) = with(d) {
        W = size.width; H = size.height
        hits.clear(); things.clear()
        sky(t)
        // the room: the evening painting laid over the day one as the light goes
        val dst = IntSize(W.roundToInt(), H.roundToInt())
        drawImage(pics.day, IntOffset.Zero, IntSize(pics.day.width, pics.day.height), IntOffset.Zero, dst, filterQuality = FilterQuality.High)
        if (night > 0f) drawImage(pics.night, IntOffset.Zero, IntSize(pics.night.width, pics.night.height), IntOffset.Zero, dst, alpha = night, filterQuality = FilterQuality.High)
        if (dim > 0f) drawRect(Color(0xFF1A1E38), alpha = dim)
        fire(t, fx)
        clock(fx.clock)

        val happy = fx.hearts.filter { it.second in 0.0..2.6 }.map { it.first }.toSet()
        val placed = ArrayList<Triple<Pet, Rect, Int>>()
        fun putPet(p: Pet, cx: Float, bottom: Float, hgt: Float, listening: Boolean, flip: Boolean) {
            val f = pose(p, t, listening, p in happy)
            val frames = pics.pets.getValue(p)
            val s = x(hgt) / frames[Pics.AWAKE].height
            val img = frames[f]
            val breathe = 1f + .012f * sin((t * (if (f == Pics.SLEEP || f == Pics.COLD) 1.6 else 2.4) + p.ordinal).toFloat())
            put(img, cx, bottom, s, fx.fade[p] ?: 1f, flip, shade(cx / W, bottom / H, fx), breathe = breathe)
            val r = Rect(cx - img.width * s / 2, bottom - img.height * s, cx + img.width * s / 2, bottom)
            hits += r.inflate(x(.01f)) to Spot.Lodger(p)
            placed += Triple(p, r, f)
        }

        /** A thing at its place, with the lodger who lives in it. */
        fun putThing(p: Thing) {
            val a = at(p, fx)
            val img = pics.items[ITEM.getValue(p)]
            val s = x(p.w) / img.width
            val cx = x(a.u); val bottom = y(a.v)
            val lit = if (p.rest == Rest.WALL || p == Thing.CANDLE || p == Thing.ROWAN) null else shade(a.u, a.v, fx)
            put(img, cx, bottom, s, filter = lit)
            things += Rect(cx - img.width * s / 2, bottom - img.height * s, cx + img.width * s / 2, bottom) to p
            if (p == Thing.GARLAND) lanterns(a, img.height * s, t)
            if (p == Thing.CANDLE) flame(a, img.width * s, img.height * s, t)
            val pet = p.pet?.takeIf { it in m.lodgers && !fx.pile } ?: return
            val hgt = POS.getValue(pet)[2]
            when (p) {
                // sitting inside: the front of the cup or the basket goes over again
                Thing.CUP -> { putPet(pet, cx, bottom - img.height * s * .38f, hgt, false, false); put(img, cx, bottom, s, filter = lit, from = .42f) }
                Thing.BASKET -> { putPet(pet, cx, bottom - img.height * s * .3f, hgt, false, false); put(img, cx, bottom, s, filter = lit, from = .45f) }
                // beside the boot, on the side where there's room
                else -> putPet(pet, cx + x(if (a.u > .74f) -.15f else .15f), bottom + y(.01f), hgt, false, false)
            }
        }

        // back to front: the wall, those who live high up, the tops, the rug, then the floor by depth; what is held goes last
        val here = Thing.entries.filter { (it.gift == null || it.gift in has) && it != fx.held }
        val floor = here.filter { at(it, fx).v >= Thing.FLOOR - .001f && it.rest != Rest.WALL }
        for (p in here) if (p.rest == Rest.WALL) putThing(p)
        if (!fx.pile) for (p in listOf(Pet.CAT, Pet.MOTH, Pet.BULLFINCH)) if (p in m.lodgers) POS.getValue(p).let { putPet(p, x(it[0]), y(it[1]), it[2], false, false) }
        for (p in here) if (p.rest == Rest.TOP && p !in floor) putThing(p)
        if (Thing.RUG in floor) putThing(Thing.RUG)
        for (p in floor.filter { it != Thing.RUG }.sortedBy { at(it, fx).v }) putThing(p)
        if (fx.pile) for ((p, at) in PILE) if (p in m.lodgers) putPet(p, x(at[0]), y(at[1]), POS.getValue(p)[2] * 1.05f, fx.flare, true)
        fx.held?.let { if (it.gift == null || it.gift in has) putThing(it) }

        jars(t, fx)

        for ((p, r, f) in placed) {
            if (f == Pics.SLEEP || f == Pics.COLD) {
                val ph = ((t * .45 + (p.ordinal * .23)) % 1.0).toFloat()
                zed(Offset(r.right - r.width * .15f + x(.02f) * ph, r.top + r.height * .25f - x(.07f) * ph), x(.022f) * (.7f + ph * .5f),
                    if (f == Pics.COLD) Color(0xFFB4C0F0) else Color(0xFFF4ECDA), (sin(ph * PI).toFloat()) * .9f)
            }
        }
        // while things are being moved, each can be seen to be movable
        if (fx.moving) for ((r, p) in things) {
            val on = p == fx.held
            val b = r.inflate(x(.008f))
            drawRoundRect(Color(0xFFFFE2A0), b.topLeft, b.size, androidx.compose.ui.geometry.CornerRadius(x(.02f)), alpha = if (on) 1f else .75f,
                style = Stroke(x(if (on) .007f else .004f), pathEffect = if (on) null else androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(x(.016f), x(.012f)))))
        }
        for ((p, age) in fx.hearts) {
            if (age !in 0.0..2.2) continue
            val r = placed.firstOrNull { it.first == p }?.second ?: continue
            val k = (age / 2.2).toFloat()
            heart(Offset(r.center.x + x(.015f) * sin(age.toFloat() * 4), r.top - x(.13f) * k), x(.04f), Color(0xFFE0605A), 1 - k)
        }
    }

    // ---------- outside ----------

    private fun skyCol(k: Float): Color {
        fun c(a: Long, b: Long, t: Float) = lerp(Color(a), Color(b), t.coerceIn(0f, 1f))
        val base = when (m.phase) {
            Phase.EVENING -> if (k < .5f) c(0xFF6A4A8A, 0xFFE87A6A, k * 2) else c(0xFFE87A6A, 0xFFF8C888, (k - .5f) * 2)
            Phase.DAWN -> if (k < .5f) c(0xFF4A5A98, 0xFFC890B0, k * 2) else c(0xFFC890B0, 0xFFF8D0A0, (k - .5f) * 2)
            Phase.DAY -> c(0xFF7AAEE0, 0xFFD2E8F4, k)
            Phase.NIGHT -> c(0xFF0C1230, 0xFF2A3468, k)
        }
        val grey = when (m.wx) { Wx.CLEAR -> 0f; Wx.CLOUDY -> .12f; Wx.OVERCAST -> .55f; Wx.DRIZZLE -> .5f; Wx.RAIN -> .6f; Wx.SNOW -> .5f; Wx.FOG -> .7f; Wx.STORM -> .75f }
        return lerp(base, when (m.phase) { Phase.NIGHT -> Color(0xFF161A26); Phase.DAY -> Color(0xFFA8B0B8); else -> Color(0xFF8A8090) }, grey)
    }

    private fun DrawScope.sky(t: Double) {
        val l = x(WINDOW[0]) - 4; val tp = y(WINDOW[1]) - 4; val r = x(WINDOW[2]) + 4; val b = y(WINDOW[3]) + 4
        val w = r - l; val h = b - tp
        clipRect(l, tp, r, b) {
            drawRect(Brush.verticalGradient((0..4).map { skyCol(it / 4f) }, tp, b), Offset(l, tp), Size(w, h))
            val p = m.phase; val wx = m.wx
            val open = wx == Wx.CLEAR || wx == Wx.CLOUDY
            fun glow(c: Offset, rad: Float, col: Color, a: Float = 1f) = drawCircle(Brush.radialGradient(listOf(col.copy(alpha = a), col.copy(alpha = 0f)), c, rad), rad, c)
            if (open) when (p) {
                Phase.NIGHT -> {
                    for (i in 0 until 22) {
                        val sx = l + w * ((i * 0.6180339f) % 1f); val sy = tp + h * .62f * ((i * 0.381966f + .07f) % 1f)
                        val tw = (.55 + .45 * sin(t * 1.7 + i * 2.1)).toFloat()
                        drawCircle(Color(0xFFE8ECFF), w * (.006f + .004f * (i % 3)), Offset(sx, sy), alpha = tw)
                    }
                    val mc = Offset(l + w * .78f, tp + h * .22f)
                    glow(mc, w * .16f, Color(0xFFF0ECD0), .35f)
                    drawCircle(Color(0xFFF0ECD0), w * .055f, mc)
                    drawCircle(skyCol(.2f), w * .05f, mc + Offset(w * .028f, -w * .012f))
                }
                Phase.DAY -> { val c = Offset(l + w * .78f, tp + h * .22f); glow(c, w * .2f, Color(0xFFFFF4C8), .7f); drawCircle(Color(0xFFFFFAE0), w * .055f, c) }
                Phase.EVENING -> { val c = Offset(l + w * .66f, tp + h * .86f); glow(c, w * .3f, Color(0xFFFFD090), .8f); drawCircle(Color(0xFFFFEAC0), w * .07f, c) }
                Phase.DAWN -> { val c = Offset(l + w * .28f, tp + h * .88f); glow(c, w * .3f, Color(0xFFFFD0B0), .8f); drawCircle(Color(0xFFFFF0D8), w * .07f, c) }
            }
            // clouds: soft heaps of light drifting with the wind
            val nC = when (wx) { Wx.CLEAR -> 1; Wx.CLOUDY -> 3; Wx.OVERCAST -> 6; Wx.DRIZZLE -> 5; Wx.RAIN -> 6; Wx.SNOW -> 5; Wx.FOG -> 3; Wx.STORM -> 7 }
            val heavy = nC > 4
            val cc = when (p) {
                Phase.NIGHT -> if (heavy) Color(0xFF2A3044) else Color(0xFF3A4260)
                Phase.DAY -> if (heavy) Color(0xFFC4C8D0) else Color.White
                Phase.EVENING -> if (heavy) Color(0xFF9A8090) else Color(0xFFF0A8A0)
                Phase.DAWN -> if (heavy) Color(0xFFA89AA8) else Color(0xFFF8C8C0)
            }.let { if (wx == Wx.STORM) lerp(it, Color.Black, .3f) else it }
            for (i in 0 until nC) {
                val sp = (.012 + (i % 4) * .004) * (1 + m.wind / 20)
                val cx = l - w * .3f + (((i * .37 + t * sp) % 1.6) * w).toFloat()
                val cy = tp + h * (.12f + ((i * .29f) % (if (heavy) .4f else .55f)))
                val cw = w * (.22f + (i % 3) * .06f)
                for ((dx, dy, rr) in listOf(Triple(0f, 0f, .5f), Triple(-.35f, .12f, .36f), Triple(.35f, .1f, .4f), Triple(.05f, -.15f, .38f))) {
                    val c = Offset(cx + cw * dx, cy + cw * dy * .6f)
                    drawCircle(Brush.radialGradient(listOf(cc.copy(alpha = .95f), cc.copy(alpha = .75f), cc.copy(alpha = 0f)), c, cw * rr), cw * rr, c)
                }
            }
            // far away: a soft line of treetops, and a few lit windows when it's dark
            val far = when (p) { Phase.DAY -> if (heavy) Color(0xFF8E9AA8) else Color(0xFF8FA4B4); Phase.NIGHT -> Color(0xFF0E1326); else -> Color(0xFF6A4E6E) }
            for (i in 0 until 9) {
                val c = Offset(l + w * (i / 8f) + w * .03f * sin(i * 1.7f), b + h * (.02f + .05f * ((i * 7) % 3)))
                val rad = w * (.13f + .04f * ((i * 5) % 3))
                drawCircle(far, rad, c)
            }
            if (p != Phase.DAY || heavy) for ((fx0, fy0) in listOf(.18f to .9f, .46f to .93f, .71f to .88f, .88f to .94f)) {
                val c = Offset(l + w * fx0, tp + h * fy0)
                drawCircle(Brush.radialGradient(listOf(Color(0xFFFFD070), Color(0x00FFD070)), c, w * .03f), w * .03f, c, alpha = if (p == Phase.NIGHT) 1f else .7f)
            }
            if (wx == Wx.RAIN || wx == Wx.STORM || wx == Wx.DRIZZLE) {
                val n = if (wx == Wx.DRIZZLE) 18 else if (wx == Wx.STORM) 50 else 36
                val len = h * (if (wx == Wx.DRIZZLE) .04f else .08f)
                val col = if (p == Phase.NIGHT) Color(0xFF7A8AB8) else Color(0xFFC8D8EC)
                for (i in 0 until n) {
                    val y0 = tp + (((i * .618 + t * (if (wx == Wx.DRIZZLE) .5 else 1.3)) % 1.0) * h).toFloat()
                    val x0 = l + w * ((i * .3819f) % 1f) + (y0 - tp) * .25f
                    drawLine(col, Offset(x0, y0), Offset(x0 + len * .25f, y0 + len), w * .008f, StrokeCap.Round, alpha = .7f)
                }
            }
            if (wx == Wx.SNOW) for (i in 0 until 40) {
                val y0 = tp + (((i * .618 + t * (.08 + (i % 5) * .02)) % 1.0) * h).toFloat()
                val x0 = l + w * (((i * .3819f) + .03f * sin((t * 1.3 + i).toFloat())) % 1f + 1f) % 1f
                drawCircle(Color.White, w * (.011f + .005f * (i % 3)), Offset(x0, y0), alpha = .9f)
            }
            if (open && m.autumn) for (i in 0 until 3) {
                val ph = ((t * .1 + i * .33) % 1.0).toFloat()
                val c = Offset(l + w * ((i * .3f + ph * .5f + .04f * sin((t + i * 2).toFloat())) % 1f), tp + h * ph)
                drawOval(if (i % 2 == 1) Color(0xFFD9622B) else Color(0xFFE8A22E), c, Size(w * .03f, w * .016f))
            }
            if (wx == Wx.FOG) drawRect(Brush.verticalGradient(listOf(Color.Transparent, (if (p == Phase.NIGHT) Color(0xFF4A5068) else Color(0xFFDCE0E4)).copy(alpha = .85f)), tp, b), Offset(l, tp), Size(w, h))
            if ((m.temp != null && m.temp <= 0) || wx == Wx.SNOW) {
                val fr = Color(0xFFEAF2FF); val e = w * .12f
                drawRect(Brush.verticalGradient(listOf(fr.copy(alpha = 0f), fr.copy(alpha = .75f)), b - e * 1.4f, b), Offset(l, b - e * 1.4f), Size(w, e * 1.4f))
                drawRect(Brush.horizontalGradient(listOf(fr.copy(alpha = .6f), fr.copy(alpha = 0f)), l, l + e), Offset(l, tp), Size(e, h))
                drawRect(Brush.horizontalGradient(listOf(fr.copy(alpha = 0f), fr.copy(alpha = .6f)), r - e, r), Offset(r - e, tp), Size(e, h))
            }
            if (wx == Wx.STORM && t % 6.3 < .14 && (t / 6.3).toInt() % 2 == 0) drawRect(Color(0xFFF4F4FF), Offset(l, tp), Size(w, h), alpha = .85f)
        }
    }

    // ---------- the room's own light ----------

    private fun DrawScope.fire(t: Double, fx: RoomFx) {
        val h0 = heat(fx)
        val cx = x(FIRE[0]); val base = y(FIRE[1])
        val fw = x(.11f)
        val flick = (.85 + .1 * sin(t * 9) + .05 * sin(t * 23)).toFloat()
        // glow on the room
        val n = .35f + .65f * night
        drawCircle(Brush.radialGradient(listOf(Color(0xFFFF9A40).copy(alpha = .30f * n * h0 * flick), Color.Transparent), Offset(cx, base), x(.55f)), x(.55f), Offset(cx, base), blendMode = BlendMode.Plus)
        // two logs and the embers
        drawRoundRect(Color(0xFF4A2A18), Offset(cx - fw * .55f, base - fw * .16f), Size(fw * 1.1f, fw * .16f), androidx.compose.ui.geometry.CornerRadius(fw * .08f))
        drawRoundRect(Color(0xFF5A3420), Offset(cx - fw * .45f, base - fw * .3f), Size(fw * .9f, fw * .15f), androidx.compose.ui.geometry.CornerRadius(fw * .075f))
        drawOval(Brush.radialGradient(listOf(Color(0xFFFFB050), Color(0xFFE2542A).copy(alpha = .6f), Color.Transparent), Offset(cx, base - fw * .12f), fw * .7f),
            Offset(cx - fw * .7f, base - fw * .35f), Size(fw * 1.4f, fw * .45f))
        // flames: tongues that sway and breathe
        drawOval(Brush.radialGradient(listOf(Color(0xAAFFC060), Color(0x00FF8030)), Offset(cx, base - fw * .35f), fw * .6f),
            Offset(cx - fw * .6f, base - fw * .95f), Size(fw * 1.2f, fw * .9f), blendMode = BlendMode.Plus)
        for (i in 0 until 9) {
            val k = (i - 4) / 4f
            val ht = fw * (.32f + .38f * (1 - abs(k))) * min(h0, 1.2f) * (.7f + .3f * sin((t * (4 + i * .7) + i * 1.7)).toFloat())
            val bw = fw * .13f
            val x0 = cx + k * fw * .4f
            val sway = (sin(t * 6 + i * 2.3) * bw * .5).toFloat()
            val y0 = base - fw * .18f
            val path = Path().apply {
                moveTo(x0 - bw, y0)
                cubicTo(x0 - bw, y0 - ht * .5f, x0 + sway - bw * .2f, y0 - ht * .7f, x0 + sway, y0 - ht)
                cubicTo(x0 + sway + bw * .2f, y0 - ht * .7f, x0 + bw, y0 - ht * .5f, x0 + bw, y0)
                close()
            }
            drawPath(path, Brush.verticalGradient(listOf(Color(0x00FFF2B0), Color(0x55FFD76A), Color(0x88F29A33), Color(0xA0E2542A)), y0 - ht, y0), blendMode = BlendMode.Plus)
        }
    }

    private fun DrawScope.clock(now: Long) {
        val c = Offset(x(CLOCK[0]), y(CLOCK[1])); val r = x(CLOCK[2])
        val cal = Calendar.getInstance().apply { timeInMillis = now }
        val mins = cal.get(Calendar.MINUTE)
        val ha = ((cal.get(Calendar.HOUR) + mins / 60.0) / 12 * 2 * PI) - PI / 2
        val ma = mins / 60.0 * 2 * PI - PI / 2
        val ink = Color(0xFF3A2416)
        drawLine(ink, c, c + Offset((cos(ma) * r * .8).toFloat(), (sin(ma) * r * .8).toFloat()), r * .09f, StrokeCap.Round)
        drawLine(ink, c, c + Offset((cos(ha) * r * .5).toFloat(), (sin(ha) * r * .5).toFloat()), r * .13f, StrokeCap.Round)
        drawCircle(Color(0xFFB8862E), r * .1f, c)
    }

    /** The garland's lanterns glow one after another when it's dark. */
    private fun DrawScope.lanterns(a: At, h: Float, t: Double) {
        if (night <= 0f) return
        for (i in 0 until 6) {
            val c = Offset(x(a.u + (i - 2.5f) * .048f), y(a.v) - h * (.35f - .1f * sin(i / 5f * PI.toFloat())))
            val g = (.5f + .5f * sin((t * 1.5 + i).toFloat())) * night
            drawCircle(Brush.radialGradient(listOf(Color(0xFFFFD890).copy(alpha = .45f * g), Color.Transparent), c, x(.03f)), x(.03f), c, blendMode = BlendMode.Plus)
        }
    }

    private fun DrawScope.flame(a: At, w: Float, h: Float, t: Double) {
        val tip = Offset(x(a.u) - w * .08f, y(a.v) - h * .92f - x(.004f))
        val fl = (.85 + .15 * sin(t * 11)).toFloat()
        drawCircle(Brush.radialGradient(listOf(Color(0xFFFFC870).copy(alpha = (.2f + .45f * night) * fl), Color.Transparent), tip, x(.12f)), x(.12f), tip, blendMode = BlendMode.Plus)
        drawOval(Brush.verticalGradient(listOf(Color(0xFFFFF2B0), Color(0xFFFFB040)), tip.y - x(.022f) * fl, tip.y + x(.004f)),
            Offset(tip.x - x(.006f), tip.y - x(.022f) * fl), Size(x(.012f), x(.026f) * fl))
    }

    private fun DrawScope.jars(t: Double, fx: RoomFx) {
        val glowing = night > .3f
        val jw = x(JAR_W)
        val jh = pics.jar.height(jw)
        shelf.forEachIndexed { k, j ->
            val (u, v) = slot(k)
            val left = x(u) - jw / 2; val top = y(v) - jh
            hits += Rect(left - 4, top - 4, left + jw + 4, top + jh + 4) to Spot.Jar(j.id)
            if (j.id == fx.flyId && fx.fly < 1) return@forEachIndexed
            if (glowing) {
                val c = Offset(x(u), top + jh * .65f)
                val br = (.75 + .25 * sin(t * (if (j.look.rare) 1.6 else .8) + (j.id % 17) * .7)).toFloat()
                drawCircle(Brush.radialGradient(listOf(color(j.look.tint).copy(alpha = .45f * night * br), Color.Transparent), c, jw * 1.1f), jw * 1.1f, c, blendMode = BlendMode.Plus)
            }
            drawJar(pics.jar, j.look, left, top, jw, t = t)
        }
        // a new jar flies up to its slot
        val k = shelf.indexOfFirst { it.id == fx.flyId }
        if (k >= 0 && fx.fly < 1) {
            val e = fx.fly.coerceIn(0.0, 1.0).toFloat()
            val (u1, v1) = slot(k)
            val bw = jw * (1 + (1 - e) * 1.4f)
            val cx = x(.5f) + (x(u1) - x(.5f)) * e
            val by = y(.72f) + (y(v1) - y(.72f)) * e - (sin(e * PI) * y(.12f)).toFloat()
            val c = Offset(cx, by - bw * .6f)
            drawCircle(Brush.radialGradient(listOf(color(shelf[k].look.tint).copy(alpha = .6f), Color.Transparent), c, bw * 1.5f), bw * 1.5f, c, blendMode = BlendMode.Plus)
            drawJar(pics.jar, shelf[k].look, cx - bw / 2, by - pics.jar.height(bw), bw, t = t)
        }
        fx.landedAge?.let { a ->
            if (k >= 0 && a in 0.0..1.0) {
                val (u1, v1) = slot(k)
                val af = a.toFloat()
                for (i in 0 until 9) {
                    val ang = i / 9f * 2 * PI.toFloat()
                    val c = Offset(x(u1) + cos(ang) * jw * 1.6f * af, y(v1) - jh * .5f + sin(ang) * jw * 1.6f * af + jw * 2f * af * af)
                    drawCircle(Color(0xFFFFF0A0), jw * .07f, c, alpha = 1 - af)
                }
            }
        }
    }

    /** The thing under a finger, the topmost; a small one can be missed by a little. */
    fun thing(u: Float, v: Float): Thing? {
        val o = Offset(u * W, v * H)
        return (things.asReversed().firstOrNull { it.first.contains(o) } ?: things.asReversed().firstOrNull { it.second != Thing.RUG && it.first.inflate(W * .035f).contains(o) })?.second
    }

    fun at(p: Thing, fx: RoomFx? = null): At = fx?.heldAt?.takeIf { fx.held == p } ?: m.spots[p] ?: p.home

    /** What lies under a point ([u], [v] as parts of the room): a lodger first, then a jar, a thing, then the pantry or the stove. */
    fun hit(u: Float, v: Float): Spot? {
        val px = u * W; val py = v * H
        for ((r, s) in hits.asReversed()) if (r.contains(Offset(px, py))) return s
        thing(u, v)?.let { if (it != Thing.RUG) return Spot.Item(it) }
        if (u in .41f..0.71f && v in .07f..0.31f) return Spot.Pantry
        if (u in .72f..1f && v in .19f..0.6f) return Spot.Stove
        return null
    }
}
