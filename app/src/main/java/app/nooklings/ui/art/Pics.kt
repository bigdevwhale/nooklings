package app.nooklings.ui.art

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import app.nooklings.R
import app.nooklings.domain.Pet

/**
 * The painted pictures (tools/gen_art.py + tools/cut.py), by name; decoded once and kept.
 * Explicit R references, so resource shrinking keeps them.
 */
object Pics {
    /** A lodger's frames: awake, looking up, asleep, cold in a scarf, delighted, listening (facing left). */
    const val AWAKE = 0
    const val LOOK = 1
    const val SLEEP = 2
    const val COLD = 3
    const val HAPPY = 4
    const val LISTEN = 5

    private val PET = mapOf(
        Pet.CAT to intArrayOf(R.drawable.pet_cat_0, R.drawable.pet_cat_1, R.drawable.pet_cat_2, R.drawable.pet_cat_3, R.drawable.pet_cat_4, R.drawable.pet_cat_5),
        Pet.DORMOUSE to intArrayOf(R.drawable.pet_dormouse_0, R.drawable.pet_dormouse_1, R.drawable.pet_dormouse_2, R.drawable.pet_dormouse_3, R.drawable.pet_dormouse_4, R.drawable.pet_dormouse_5),
        Pet.MOTH to intArrayOf(R.drawable.pet_moth_0, R.drawable.pet_moth_1, R.drawable.pet_moth_2, R.drawable.pet_moth_3, R.drawable.pet_moth_4, R.drawable.pet_moth_5),
        Pet.BULLFINCH to intArrayOf(R.drawable.pet_bullfinch_0, R.drawable.pet_bullfinch_1, R.drawable.pet_bullfinch_2, R.drawable.pet_bullfinch_3, R.drawable.pet_bullfinch_4, R.drawable.pet_bullfinch_5),
        Pet.HEDGEHOG to intArrayOf(R.drawable.pet_hedgehog_0, R.drawable.pet_hedgehog_1, R.drawable.pet_hedgehog_2, R.drawable.pet_hedgehog_3, R.drawable.pet_hedgehog_4, R.drawable.pet_hedgehog_5),
        Pet.RACCOON to intArrayOf(R.drawable.pet_raccoon_0, R.drawable.pet_raccoon_1, R.drawable.pet_raccoon_2, R.drawable.pet_raccoon_3, R.drawable.pet_raccoon_4, R.drawable.pet_raccoon_5),
    )

    fun pet(p: Pet, frame: Int): Int = PET.getValue(p)[frame]

    /** Things in the room: rug, candle, postcard, rowan, leaf, garland, felt boot, basket, teacup, yarn, cushion, apple. */
    val ITEM = intArrayOf(R.drawable.item_0, R.drawable.item_1, R.drawable.item_2, R.drawable.item_3, R.drawable.item_4, R.drawable.item_5, R.drawable.item_6, R.drawable.item_7, R.drawable.item_8, R.drawable.item_9, R.drawable.item_10, R.drawable.item_11)
    const val RUG = 0; const val CANDLE = 1; const val POSTCARD = 2; const val ROWAN = 3; const val LEAF = 4; const val GARLAND = 5
    const val BOOT = 6; const val BASKET = 7; const val CUP = 8; const val YARN = 9; const val CUSHION = 10; const val APPLE = 11

    /** A capped jar, an open one, the cap alone, a rolled note. */
    val JAR = intArrayOf(R.drawable.jar_0, R.drawable.jar_1, R.drawable.jar_2, R.drawable.jar_3)

    val IC_SETTINGS = R.drawable.ic_settings
    val IC_ROOM = R.drawable.ic_room
    val IC_PANTRY = R.drawable.ic_pantry
    val IC_LODGERS = R.drawable.ic_lodgers
    val IC_SOUND = R.drawable.ic_sound
    val IC_LIGHT = R.drawable.ic_light
    val IC_QUIET = R.drawable.ic_quiet
    val IC_VIDEO = R.drawable.ic_video
    val IC_WALK = R.drawable.ic_walk
    val IC_MEMO = R.drawable.ic_memo
    val IC_BREW = R.drawable.ic_brew
    val IC_GALLERY = R.drawable.ic_gallery
    val IC_BIN = R.drawable.ic_bin

    private val cache = HashMap<Int, ImageBitmap>()

    fun get(ctx: Context, id: Int): ImageBitmap = synchronized(cache) {
        cache.getOrPut(id) { BitmapFactory.decodeResource(ctx.resources, id, BitmapFactory.Options().apply { inScaled = false }).asImageBitmap() }
    }
}

/** A picture by its id, decoded once. */
@Composable
fun pic(id: Int): ImageBitmap {
    val ctx = LocalContext.current
    return remember(id) { Pics.get(ctx, id) }
}
