package app.nooklings.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nooklings.Outcome
import app.nooklings.R
import app.nooklings.container
import app.nooklings.data.Settings
import app.nooklings.domain.Pet
import app.nooklings.ru
import app.nooklings.ui.catching.CatchFlow
import app.nooklings.ui.components.plate
import app.nooklings.ui.components.planks
import app.nooklings.ui.components.Icon
import app.nooklings.ui.art.Pics
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontWeight
import app.nooklings.ui.lodgers.LodgersScreen
import app.nooklings.ui.onboarding.Onboarding
import app.nooklings.ui.pantry.PantryScreen
import app.nooklings.ui.room.RoomScreen
import app.nooklings.ui.settings.SettingsPage
import app.nooklings.ui.sheets.JarSheet
import app.nooklings.ui.sheets.PetSheet
import app.nooklings.ui.sheets.WatchPage
import app.nooklings.ui.copy.CopySheet
import app.nooklings.ui.theme.C
import app.nooklings.ui.theme.T
import kotlinx.coroutines.delay

enum class Tab { ROOM, PANTRY, LODGERS }

/** What is open over the tabs. */
sealed class Overlay {
    data object Catch : Overlay()
    data class Jar(val id: Long) : Overlay()
    data class Lodger(val pet: Pet) : Overlay()
    data object Settings : Overlay()
    /** A video out of its jar. */
    data class Watch(val id: Long) : Overlay()
}

class Nav(val go: (Overlay?) -> Unit, val tab: (Tab) -> Unit) {
    fun jar(id: Long) = go(Overlay.Jar(id))
    fun lodger(p: Pet) = go(Overlay.Lodger(p))
    fun watch(id: Long) = go(Overlay.Watch(id))
    fun catch() = go(Overlay.Catch)
    fun close() = go(null)
}

/** [clock], [tab0], [overlay0] and [bus0] let renders open a fixed moment on a given screen; the app passes none. */
@Composable
fun NookRoot(s: Settings, clock: Long? = null, tab0: Tab = Tab.ROOM, overlay0: Overlay? = null, bus0: Bus? = null) {
    val ctx = LocalContext.current
    val c = ctx.container
    if (!s.onboarded) { Box(Modifier.fillMaxSize()) { Onboarding(); CopySheet() }; return }
    // The flows are made once: a new flow on every recomposition would restart the collection,
    // drop back to null for a frame and rebuild every screen under it.
    val jarsFlow = remember { c.jars.all() }
    val openingsFlow = remember { c.jars.openings() }
    val jars by jarsFlow.collectAsStateWithLifecycle(initialValue = null)
    val openings by openingsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    var now by remember { mutableLongStateOf(clock ?: System.currentTimeMillis()) }
    LaunchedEffect(Unit) { if (clock == null) { c.dreamIfIdle(); while (true) { c.refreshWeather(); delay(60_000); now = System.currentTimeMillis() } } }
    val list = jars ?: return
    // A jar just rolled must count at once, not at the next minute's tick.
    val h = remember(list, openings, s, now) { Home(list, openings, s, if (clock == null) maxOf(now, System.currentTimeMillis()) else now, ctx.ru) }
    val bus = remember { bus0 ?: Bus() }
    var tab by rememberSaveable { mutableStateOf(tab0) }
    var overlay by remember { mutableStateOf(overlay0) }
    val nav = remember { Nav({ overlay = it }, { tab = it; overlay = null }) }

    // A sound or a video shared from another app opens the net; the flow itself takes it in.
    val shared by c.shared.collectAsStateWithLifecycle()
    LaunchedEffect(shared) { if (shared != null) overlay = Overlay.Catch }

    // A jar on the shelf: say who came, whose dream came true, what they brought.
    val landed by c.landed.collectAsStateWithLifecycle()
    LaunchedEffect(landed?.stamp) { landed?.let { if (System.nanoTime() - it.stamp < 60_000_000_000L) { delay(1000); announce(ctx, bus, it) } } }

    CompositionLocalProvider(LocalBus provides bus) {
        Box(Modifier.fillMaxSize().planks()) {
            Column(Modifier.fillMaxSize()) {
                Header(h) { overlay = Overlay.Settings }
                Box(Modifier.weight(1f)) {
                    when (tab) {
                        Tab.ROOM -> RoomScreen(h, nav)
                        Tab.PANTRY -> PantryScreen(h, nav)
                        Tab.LODGERS -> LodgersScreen(h, nav)
                    }
                }
                TabBar(tab) { tab = it }
            }
            when (val o = overlay) {
                Overlay.Catch -> CatchFlow(h, nav) { tab = Tab.ROOM }
                is Overlay.Jar -> h.jar(o.id)?.let { JarSheet(h, it, nav) { tab = Tab.ROOM } }
                is Overlay.Lodger -> h.lodgers[o.pet]?.let { PetSheet(h, it, nav) }
                Overlay.Settings -> SettingsPage(s, nav)
                is Overlay.Watch -> h.jar(o.id)?.let { j -> WatchPage(h, j) { c.opened.value = System.currentTimeMillis(); overlay = null; tab = Tab.ROOM } }
                null -> Unit
            }
            CopySheet()
            Notes(Modifier.align(Alignment.TopCenter))
        }
    }
}

private fun announce(ctx: android.content.Context, bus: Bus, o: Outcome) {
    for (p in o.arrived) bus.note(ctx.getString(R.string.t_knock), ctx.getString(Names.arrive(p)))
    o.dream?.let { bus.note(ctx.getString(R.string.t_dream), ctx.getString(R.string.t_dream_b, it.text(ctx.ru), o.jar.label)) }
    o.gift?.let { g -> o.dream?.let { bus.note(ctx.getString(R.string.t_gift), ctx.getString(R.string.t_gift_b, ctx.getString(Names.gen(it.pet)), ctx.getString(Names.gift(g)))) } }
    if (o.jar.rare) bus.note(ctx.getString(R.string.t_rare), ctx.getString(R.string.t_rare_b))
}

@Composable
private fun Header(h: Home, onSettings: () -> Unit) {
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.app_title), style = T.Display.copy(color = C.brass), maxLines = 1)
        val parts = buildList {
            h.s.place?.name?.takeIf { it.isNotBlank() }?.let { add(it) }
            h.temp?.let { add((if (it > 0) "+" else "") + it + "°") }
            add(stringResource(Names.wx(h.wx)))
        }
        Text(parts.joinToString(" · "), style = T.Small.copy(color = C.paperD), modifier = Modifier.weight(1f), maxLines = 2)
        val label = stringResource(R.string.settings)
        Box(Modifier.size(44.dp).clickable(onClick = onSettings).semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
            Icon(Pics.IC_SETTINGS, 32.dp)
        }
    }
}

@Composable
private fun TabBar(tab: Tab, onTab: (Tab) -> Unit) {
    Row(Modifier.fillMaxWidth().background(C.woodD.copy(alpha = .92f)).navigationBarsPadding().padding(vertical = 4.dp)) {
        for ((t, l, ic) in listOf(Triple(Tab.ROOM, R.string.tab_room, Pics.IC_ROOM), Triple(Tab.PANTRY, R.string.tab_pantry, Pics.IC_PANTRY), Triple(Tab.LODGERS, R.string.tab_lodgers, Pics.IC_LODGERS))) {
            val on = t == tab
            Column(Modifier.weight(1f).clickable { onTab(t) }.padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(ic, 34.dp, Modifier.alpha(if (on) 1f else .55f))
                Text(stringResource(l), style = T.Small.copy(color = if (on) C.brass else C.muted, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal), maxLines = 1)
            }
        }
    }
}

/** Notes come one after another at the top, each for a few seconds; a tap hides one. */
@Composable
private fun Notes(modifier: Modifier) {
    val bus = LocalBus.current
    val n = bus.notes.firstOrNull() ?: return
    LaunchedEffect(n) { delay(3600); bus.notes.remove(n) }
    Column(modifier.statusBarsPadding().padding(top = 60.dp, start = 14.dp, end = 14.dp).fillMaxWidth().plate(C.paper)
        .clickable { bus.notes.remove(n) }.padding(horizontal = 12.dp, vertical = 10.dp)) {
        Text(n.title, style = T.Body.copy(color = C.crim))
        Text(n.body, style = T.Say)
    }
}
