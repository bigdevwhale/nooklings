package app.nooklings.domain

import kotlin.math.abs
import kotlin.math.hypot

/** What a thing of the room rests on: the floor, the wall, or a top (the table, the windowsill, the stove). */
enum class Rest { FLOOR, WALL, TOP }

/** Where a thing is: its middle and its bottom, as parts of the room's width and height. */
data class At(val u: Float, val v: Float)

/**
 * The things in the room that can be moved (#4): the gifts and the small furniture. [w] is the thing's width as a part
 * of the room's; [home] is where it stands until it's moved. Lodgers move with what they live in.
 */
enum class Thing(val rest: Rest, val w: Float, val home: At, val gift: Gift? = null, val pet: Pet? = null) {
    RUG(Rest.FLOOR, .74f, At(.54f, .955f), Gift.RUG),
    GARLAND(Rest.WALL, .27f, At(.21f, .173f), Gift.GARLAND),
    POSTCARD(Rest.WALL, .1f, At(.43f, .425f), Gift.POSTCARD),
    LEAF(Rest.WALL, .075f, At(.672f, .44f), Gift.LEAF),
    ROWAN(Rest.TOP, .075f, At(.075f, SILL), Gift.ROWAN),
    CANDLE(Rest.TOP, .07f, At(.42f, TABLE), Gift.CANDLE),
    APPLE(Rest.TOP, .045f, At(.47f, TABLE)),
    CUP(Rest.TOP, .13f, At(.34f, TABLE), pet = Pet.DORMOUSE),
    BOOT(Rest.FLOOR, .132f, At(.14f, .79f), pet = Pet.HEDGEHOG),
    BASKET(Rest.FLOOR, .27f, At(.64f, .87f), pet = Pet.RACCOON),
    YARN(Rest.FLOOR, .075f, At(.86f, .9f));

    /** The nearest place this thing can really be at: on the floor, on the wall, or on one of the tops (or the floor). */
    fun settle(u: Float, v: Float): At {
        val h = w / 2
        val floor = At(u.coerceIn(h, 1 - h), v.coerceIn(FLOOR, .985f))
        return when (rest) {
            Rest.FLOOR -> floor
            Rest.WALL -> At(u.coerceIn(h, 1 - h), v.coerceIn(.15f, WALL_END))
            Rest.TOP -> (TOPS.map { (l, r, y) -> At(u.coerceIn(l + h, r - h), y) } + floor).minBy { hypot(it.u - u, abs(it.v - v) * 1.5f) }
        }
    }

    companion object {
        /** Where the wall ends and the floor can be stood on. */
        const val WALL_END = .56f
        const val FLOOR = .64f
        /** Left edge, right edge and height of the windowsill, the table and the top of the stove. */
        val TOPS = listOf(Triple(.03f, .39f, SILL), Triple(.03f, .5f, TABLE), Triple(.74f, .99f, .2f))

        /** The moved things as text and back: "RUG:0.5:0.9,CUP:0.1:0.327"; anything unreadable is left at home. */
        fun write(m: Map<Thing, At>) = m.entries.sortedBy { it.key }.joinToString(",") { (t, a) -> "${t.name}:${a.u}:${a.v}" }

        fun read(s: String?): Map<Thing, At> = s.orEmpty().split(',').mapNotNull { p ->
            val (n, u, v) = p.split(':').takeIf { it.size == 3 } ?: return@mapNotNull null
            val t = entries.firstOrNull { it.name == n } ?: return@mapNotNull null
            val x = u.toFloatOrNull()?.takeIf { it.isFinite() } ?: return@mapNotNull null
            val y = v.toFloatOrNull()?.takeIf { it.isFinite() } ?: return@mapNotNull null
            t to t.settle(x, y)
        }.toMap()
    }
}

private const val SILL = .327f
private const val TABLE = .4547f
