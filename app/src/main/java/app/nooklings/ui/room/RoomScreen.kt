package app.nooklings.ui.room

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.activity.compose.BackHandler
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nooklings.R
import app.nooklings.container
import app.nooklings.domain.At
import app.nooklings.domain.House
import app.nooklings.domain.Thing
import app.nooklings.domain.Pet
import app.nooklings.ui.Home
import app.nooklings.ui.LocalBus
import app.nooklings.ui.Names
import app.nooklings.ui.Nav
import app.nooklings.ui.Plural
import app.nooklings.ui.art.Art
import app.nooklings.ui.art.roomPics
import app.nooklings.ui.art.PetPic
import app.nooklings.ui.art.RoomFx
import app.nooklings.ui.art.RoomModel
import app.nooklings.ui.art.RoomScene
import app.nooklings.ui.art.ShelfJar
import app.nooklings.ui.art.Spot
import app.nooklings.ui.art.look
import app.nooklings.ui.art.rememberTick
import app.nooklings.ui.art.Pics
import app.nooklings.ui.components.Kind
import app.nooklings.ui.components.NookButton
import app.nooklings.ui.components.sayBox
import app.nooklings.ui.theme.C
import app.nooklings.ui.theme.T

private const val S_PER_TICK = Art.FRAME_MS / 1000.0
private const val GATHER_S = 14.0

/** The room, a line about how the lodgers are, and the one big button. */
@Composable
fun RoomScreen(h: Home, nav: Nav) {
    val ctx = LocalContext.current
    val c = ctx.container
    val bus = LocalBus.current
    val tick = rememberTick()

    // A new jar flies to its slot; hearts rise over who ate; newcomers fade in.
    val landed by c.landed.collectAsStateWithLifecycle()
    var landTick by remember { mutableIntStateOf(-10_000) }
    LaunchedEffect(landed?.stamp) { landed?.let { if (System.nanoTime() - it.stamp < 30_000_000_000L) landTick = tick } }
    val opened by c.opened.collectAsStateWithLifecycle()
    var openTick by remember { mutableIntStateOf(-10_000) }
    LaunchedEffect(opened) { if (opened != 0L && System.currentTimeMillis() - opened < 30_000) openTick = tick }

    // moving things around (#4): the places change at once and are written down as each thing is let go
    val moving = bus.moving
    var spots by remember(h.s.spots) { mutableStateOf(h.s.spots) }
    var held by remember { mutableStateOf<Thing?>(null) }
    var heldAt by remember { mutableStateOf(At(0f, 0f)) }
    val touch = LocalHapticFeedback.current
    BackHandler(moving) { bus.moving = false }
    DisposableEffect(Unit) { onDispose { bus.moving = false } }

    val model = remember(h.jars, h.lodgers, h.phase, h.wx, h.s.gifts, spots) {
        RoomModel(h.lodgers, h.jars.map { ShelfJar(it.id, it.look()) }, h.s.gifts, h.phase, h.wx, h.temp, h.s.outside?.wind ?: 8.0, h.autumn, spots)
    }
    val gathering = (tick - openTick) * S_PER_TICK in 0.0..GATHER_S
    val pile = !moving && (gathering || House.pile(h.lodgers, h.phase))

    Column(Modifier.fillMaxSize().padding(horizontal = 10.dp).padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            val pics = roomPics()
            val scene = remember(model, pics) { RoomScene(model, pics) }
            Canvas(
                Modifier.aspectRatio(RoomScene.ASPECT, matchHeightConstraintsFirst = maxWidth / maxHeight > RoomScene.ASPECT)
                    .clip(RoundedCornerShape(18.dp))
                    .testTag("room")
                    .pointerInput(scene, moving) {
                        if (moving) detectDragGestures(
                            onDragStart = { o ->
                                val u = o.x / size.width; val v = o.y / size.height
                                held = scene.thing(u, v)?.also { heldAt = scene.at(it); touch.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                            },
                            onDragCancel = { held = null },
                            onDragEnd = {
                                held?.let { p ->
                                    val a = p.settle(heldAt.u, heldAt.v)
                                    spots = spots + (p to a)
                                    c.write { settings.update { it.copy(spots = it.spots + (p to a)) } }
                                }
                                held = null
                            },
                        ) { e, d -> if (held != null) { e.consume(); heldAt = At((heldAt.u + d.x / size.width).coerceIn(0f, 1f), (heldAt.v + d.y / size.height).coerceIn(.05f, 1f)) } }
                        else detectTapGestures(onLongPress = { touch.performHapticFeedback(HapticFeedbackType.LongPress); bus.moving = true }) { o ->
                            when (val s = scene.hit(o.x / size.width, o.y / size.height)) {
                                is Spot.Lodger -> nav.lodger(s.pet)
                                is Spot.Jar -> nav.jar(s.id)
                                Spot.Pantry -> bus.say(ctx.getString(R.string.say_pantry, Plural.jars(h.jars.size, h.ru)))
                                is Spot.Item -> bus.say(ctx.getString(R.string.say_thing))
                                Spot.Stove -> bus.say(ctx.getString(R.string.say_stove))
                                null -> Unit
                            }
                        }
                    },
            ) {
                val tk = tick
                val t = tk * S_PER_TICK
                val la = (tk - landTick) * S_PER_TICK
                val out = landed?.takeIf { la in 0.0..6.0 }
                val fly = if (out != null) (la / .9).coerceAtMost(1.0) else 1.0
                val fed = if (out != null && la > .9) out.fed.map { it to la - .9 } else emptyList()
                val fade = if (out != null) out.arrived.associateWith { ((la - .9) / 1.5).coerceIn(0.0, 1.0).toFloat() } else emptyMap()
                scene.draw(this, t, RoomFx(
                    pile = pile, flare = (tk - openTick) * S_PER_TICK in 0.0..20.0,
                    flyId = out?.jar?.id, fly = fly, fade = fade, hearts = fed + fed.map { (p, a) -> p to a - .3 },
                    landedAge = if (out != null) la - .9 else null,
                    clock = h.now + (if (Art.still) 0L else tk * Art.FRAME_MS),
                    moving = moving, held = held, heldAt = heldAt,
                ))
            }
        }
        if (moving) {
            Row(Modifier.fillMaxWidth().sayBox().padding(horizontal = 14.dp, vertical = 9.dp)) { Text(stringResource(R.string.r_move), style = T.Say) }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NookButton(stringResource(R.string.r_move_home), { spots = emptyMap(); c.write { settings.update { it.copy(spots = emptyMap()) } } }, Modifier.weight(1f), Kind.PALE, enabled = spots.isNotEmpty())
                NookButton(stringResource(R.string.r_move_done), { bus.moving = false }, Modifier.weight(1f), Kind.CRIM)
            }
            return@Column
        }
        Bubble(h, pile, gathering) { p -> nav.lodger(p) }
        if (app.nooklings.data.Player.playing.value) NookButton(stringResource(R.string.r_stop_sound), { app.nooklings.data.Player.stop() }, Modifier.fillMaxWidth(), Kind.PALE, small = true)
        NookButton(stringResource(R.string.catch_cosy), nav::catch, Modifier.fillMaxWidth(), Kind.CRIM, icon = Pics.IC_PANTRY)
    }
}

/** One line under the room: what someone says, a dream, or how the hungriest lodger is. */
@Composable
private fun Bubble(h: Home, pile: Boolean, gathering: Boolean, onPet: (Pet) -> Unit) {
    val bus = LocalBus.current
    val tick = rememberTick()
    val (said, stamp) = bus.said
    var saidTick by remember { mutableIntStateOf(-10_000) }
    LaunchedEffect(stamp) { if (said.isNotEmpty()) saidTick = tick }
    val (who, text, pet) = when {
        said.isNotEmpty() && (tick - saidTick) * Art.FRAME_MS < 5_400 -> Triple(null, said, null)
        gathering -> Triple(null, stringResource(R.string.pile_listen), null)
        pile -> Triple(null, stringResource(R.string.pile_full), null)
        h.dream != null -> Triple(stringResource(R.string.dream_label), h.dream.text(h.ru), h.dream.pet)
        else -> {
            val l = h.lodgers.values.minBy { it.food }
            Triple(stringResource(Names.pet(l.pet)), stringResource(Names.say(l)), l.pet)
        }
    }
    Row(Modifier.fillMaxWidth().sayBox().clickable(enabled = pet != null) { pet?.let(onPet) }.padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (pet != null) { PetPic(pet, Modifier.height(44.dp)); Spacer(Modifier.width(10.dp)) }
        Column(Modifier.weight(1f)) {
            who?.let { Text(it, style = T.Small.copy(color = C.crim)) }
            Text(text, style = T.Say)
        }
    }
}
