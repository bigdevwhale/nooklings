package app.nooklings.ui.sheets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.nooklings.R
import app.nooklings.container
import app.nooklings.data.Files
import app.nooklings.data.Jar
import app.nooklings.data.Media
import app.nooklings.data.Player
import app.nooklings.domain.Catch
import app.nooklings.domain.Lodger
import app.nooklings.ui.Home
import app.nooklings.ui.LocalBus
import app.nooklings.ui.Names
import app.nooklings.ui.Nav
import app.nooklings.ui.Plural
import app.nooklings.ui.art.JarPic
import app.nooklings.ui.art.look
import app.nooklings.ui.components.plate
import app.nooklings.ui.lodgers.Portrait
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import app.nooklings.ui.components.Kind
import app.nooklings.ui.components.NookButton
import app.nooklings.ui.components.Says
import app.nooklings.ui.components.Sheet
import app.nooklings.ui.daysSince
import app.nooklings.ui.lodgers.Bar
import app.nooklings.ui.theme.C
import app.nooklings.ui.theme.T
import java.text.DateFormat
import java.util.Date

/** A jar up close: its label, when and in what weather, what's inside; open it to listen, or throw it away. */
@Composable
fun JarSheet(h: Home, j: Jar, nav: Nav, toRoom: () -> Unit) {
    val ctx = LocalContext.current
    val c = ctx.container
    val bus = LocalBus.current
    var sure by remember { mutableStateOf(false) }
    // the label can be written anew after sealing (#4)
    var naming by remember { mutableStateOf<String?>(null) }
    // a story told aloud says how long it is (#4)
    val secs = remember(j.sound, j.video) { (j.video?.let { Files.video(ctx, it) } ?: j.sound?.let { Files.sound(ctx, it) })?.let { Media.seconds(it) } ?: 0L }
    val photo = remember(j.photo) { j.photo?.let { Files.preview(ctx, it)?.asImageBitmap() } }
    Sheet(nav::close) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            JarPic(j.look(), Modifier.width(78.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val n = naming
                if (n == null) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { naming = j.label }) {
                    Text(j.label, style = T.Label, modifier = Modifier.weight(1f, fill = false))
                    Text("  ✎", style = T.Small.copy(color = C.crim))
                } else app.nooklings.ui.components.Field(n, { naming = it.take(40) }, j.label, style = T.Label, onDone = {
                    c.write { rename(j, n) }; naming = null
                })
                if (naming != null) Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text(stringResource(R.string.j_rename_save), style = T.Small.copy(color = C.crim), modifier = Modifier.clickable { val l = naming ?: ""; c.write { rename(j, l) }; naming = null }.padding(vertical = 4.dp))
                    Text(stringResource(R.string.cancel), style = T.Small, modifier = Modifier.clickable { naming = null }.padding(vertical = 4.dp))
                }
                Text(meta(h, j), style = T.Small)
                val who = j.tags.map { it.pet }.distinct().joinToString(", ") { p ->
                    if (p in h.lodgers) ctx.getString(Names.acc(p)) else ctx.getString(R.string.j_someone_new)
                }
                Text(stringResource(R.string.j_feeds, who) + if (j.rare) " · " + stringResource(R.string.j_rare) else "", style = T.Small.copy(color = C.crim))
            }
        }
        if (j.note.isNotBlank()) Text(j.note, style = T.Note, modifier = Modifier.fillMaxWidth().plate(C.note, radius = 6.dp).padding(horizontal = 16.dp, vertical = 12.dp))
        photo?.let { Image(it, null, Modifier.fillMaxWidth().heightIn(max = 320.dp).clip(RoundedCornerShape(14.dp)), contentScale = ContentScale.Fit) }
        if (j.kind != Catch.MEMO) Text(when {
            j.kind == Catch.VIDEO -> stringResource(R.string.j_inside_video, "%d:%02d".format(secs / 60, secs % 60))
            j.kind == Catch.BREW -> stringResource(R.string.j_inside_jam)
            j.sound != null && secs > 12 -> stringResource(R.string.j_inside_story, "%d:%02d".format(secs / 60, secs % 60))
            j.sound != null -> stringResource(R.string.j_inside_sound)
            j.kind == Catch.LIGHT -> stringResource(R.string.j_inside_light)
            j.kind == Catch.QUIET -> stringResource(R.string.j_inside_quiet)
            j.kind == Catch.WALK && j.steps > 0 -> stringResource(R.string.j_inside_walk, j.steps)
            else -> stringResource(R.string.j_inside_other)
        }, style = T.Body)
        // the lodgers are fed by a jar once a day, but a dear voice can be heard as often as you like
        if (h.openedToday(j) && j.video != null) NookButton(stringResource(R.string.j_again_video), { nav.watch(j.id) }, Modifier.fillMaxWidth(), Kind.CRIM)
        else if (h.openedToday(j) && j.sound != null) NookButton(stringResource(R.string.j_again_sound), { Player.play(ctx, j); nav.close(); toRoom() }, Modifier.fillMaxWidth(), Kind.CRIM)
        else if (h.openedToday(j)) NookButton(stringResource(R.string.j_opened_today), {}, Modifier.fillMaxWidth(), enabled = false)
        else NookButton(stringResource(R.string.j_open), {
            c.write { open(j) }
            if (j.video != null) { nav.watch(j.id); return@NookButton }
            Player.play(ctx, j)
            bus.note(ctx.getString(R.string.t_opened), ctx.getString(R.string.t_opened_b, j.label))
            nav.close(); toRoom()
        }, Modifier.fillMaxWidth(), Kind.CRIM)
        NookButton(stringResource(if (sure) R.string.j_delete_sure else R.string.j_delete), {
            if (!sure) sure = true else { c.write { delete(j) }; nav.close() }
        }, Modifier.fillMaxWidth(), Kind.PALE, small = true)
    }
}

private fun meta(h: Home, j: Jar): String = buildList {
    add(DateFormat.getDateInstance(DateFormat.LONG).format(Date(j.at)))
    if (j.place.isNotBlank()) add(j.place)
    j.temp?.let { add((if (it > 0) "+" else "") + it + "°") }
}.joinToString(" · ")

/** A lodger up close: where they live, what they eat, how full, what they dream of, what they brought. */
@Composable
fun PetSheet(h: Home, l: Lodger, nav: Nav) {
    val ctx = LocalContext.current
    val p = l.pet
    Sheet(nav::close) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Portrait(p, true, Modifier.width(104.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(Names.pet(p)), style = T.Title)
                Text(stringResource(R.string.ps_lives, stringResource(Names.home(p))), style = T.Small)
                Text(stringResource(R.string.l_eats, p.eats.joinToString(", ") { ctx.getString(Names.tag(it)).lowercase() }), style = T.Small)
            }
        }
        Bar(l.food.toFloat() / 100)
        val d = h.dream?.takeIf { it.pet == p }
        Says(d?.text(h.ru) ?: stringResource(Names.say(l)), who = stringResource(if (d != null) R.string.dream_label else Names.pet(p)))
        val n = h.jars.count { j -> j.tags.any { it.pet == p } }
        Text(stringResource(R.string.ps_days, Plural.days(maxOf(1, daysSince(l.since, h.now)), h.ru)) + "\n" + stringResource(R.string.ps_jars, n), style = T.Small)
        Text(if (p.gift in h.s.gifts) stringResource(R.string.ps_gift, stringResource(Names.gift(p.gift))) else stringResource(R.string.ps_gift_none), style = T.Small)
    }
}
