package app.nooklings.ui.pantry

import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.nooklings.R
import app.nooklings.container
import app.nooklings.data.Jar
import app.nooklings.ui.Home
import app.nooklings.ui.Nav
import app.nooklings.ui.Plural
import app.nooklings.ui.art.JarPic
import app.nooklings.ui.art.Pics
import app.nooklings.ui.art.look
import app.nooklings.ui.components.NookButton
import app.nooklings.ui.theme.C
import app.nooklings.ui.theme.T
import java.text.DateFormat
import java.util.Date

/** Every jar ever caught, newest first; two of them can be cooked into jam. */
@Composable
fun PantryScreen(h: Home, nav: Nav) {
    val ctx = LocalContext.current
    val c = ctx.container
    var picking by remember { mutableStateOf<List<Long>?>(null) }
    val jars = remember(h.jars) { h.jars.sortedByDescending { it.at } }

    fun brew(a: Jar, b: Jar) {
        val l = ctx.getString(R.string.label_jam, if (h.ru) a.label.lowercase() else a.label, if (h.ru) b.label.lowercase() else b.label)
        c.write { brew(a, b, l) }
        nav.tab(app.nooklings.ui.Tab.ROOM)
    }

    fun tap(j: Jar) {
        val p = picking
        if (p == null) nav.jar(j.id)
        else {
            val next = if (j.id in p) p - j.id else p + j.id
            if (next.size == 2) { picking = null; brew(jars.first { it.id == next[0] }, jars.first { it.id == next[1] }) } else picking = next
        }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 6.dp)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(stringResource(R.string.tab_pantry), style = T.Title.copy(color = C.brass))
                    Text("  " + Plural.jars(jars.size, h.ru), style = T.Small.copy(color = C.paperD))
                }
                if (jars.size >= 2) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    NookButton(stringResource(if (picking != null) R.string.cancel else R.string.p_brew), { picking = if (picking != null) null else emptyList() },
                        small = true, icon = if (picking == null) Pics.IC_BREW else null)
                    Text(if (picking != null) stringResource(R.string.p_pick, picking!!.size) else stringResource(R.string.p_brew_hint), style = T.Small.copy(color = C.paperD))
                }
                if (jars.isEmpty()) Text(stringResource(R.string.p_empty), style = T.Body.copy(color = C.paperD))
            }
        }
        items(jars.chunked(3), key = { r -> r.first().id }) { row ->
            Column {
                // the jars stand on a painted shelf
                Box(Modifier.fillMaxWidth().height(124.dp)) {
                    Row(Modifier.fillMaxWidth().align(Alignment.BottomCenter).padding(bottom = 22.dp)) {
                        for (j in row) Box(Modifier.weight(1f), contentAlignment = Alignment.BottomCenter) {
                            val sel = picking?.contains(j.id) == true
                            JarPic(j.look(), Modifier.width(70.dp)
                                .drawBehind { if (sel) drawCircle(Brush.radialGradient(listOf(C.brassL.copy(alpha = .8f), Color.Transparent)), size.width * .95f) }
                                .clickable { tap(j) })
                        }
                        repeat(3 - row.size) { Box(Modifier.weight(1f)) }
                    }
                    Image(painterResource(R.drawable.plank), null, Modifier.fillMaxWidth().height(34.dp).align(Alignment.BottomCenter), contentScale = ContentScale.FillBounds)
                }
                Row(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 8.dp)) {
                    for (j in row) Column(Modifier.weight(1f).clickable { tap(j) }.padding(horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(j.label, style = T.LabelSmall, textAlign = TextAlign.Center, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(j.at)), style = T.Small.copy(color = C.paperD.copy(alpha = .75f)), maxLines = 1)
                    }
                    repeat(3 - row.size) { Box(Modifier.weight(1f)) }
                }
            }
        }
    }
}
