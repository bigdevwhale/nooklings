package app.nooklings.ui.lodgers

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.nooklings.R
import app.nooklings.domain.Pet
import app.nooklings.ui.Home
import app.nooklings.ui.Names
import app.nooklings.ui.Nav
import app.nooklings.ui.art.PetPic
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import app.nooklings.ui.theme.C
import app.nooklings.ui.theme.T

/** Who lives here and who hasn't come yet: the latter are shadows with a hint of what they'd smell. */
@Composable
fun LodgersScreen(h: Home, nav: Nav) {
    val ctx = LocalContext.current
    LazyVerticalGrid(GridCells.Fixed(2), Modifier.fillMaxSize(), contentPadding = PaddingValues(10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(stringResource(R.string.tab_lodgers), style = T.Title.copy(color = C.brass))
                Text("  " + stringResource(R.string.l_count, h.lodgers.size, Pet.entries.size), style = T.Small.copy(color = C.paperD))
            }
        }
        items(Pet.entries) { p ->
            val l = h.lodgers[p]
            val tags = p.eats.joinToString(", ") { t -> ctx.getString(Names.tag(t)).lowercase() }
            Column(
                Modifier.fillMaxWidth().then(if (l != null) Modifier.clickable { nav.lodger(p) } else Modifier).padding(horizontal = 4.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Portrait(p, here = l != null, Modifier.fillMaxWidth(.82f))
                Text(if (l != null) stringResource(Names.pet(p)) else "???", style = T.Heading.copy(color = C.paper), maxLines = 1)
                Text(stringResource(if (l != null) R.string.l_eats else R.string.l_will, tags), style = T.Small.copy(color = C.paperD), textAlign = TextAlign.Center, minLines = 2, maxLines = 2)
                Bar(l?.food?.toFloat()?.div(100) ?: 0f, Modifier.fillMaxWidth(.7f).alpha(if (l != null) 1f else 0f))
            }
        }
    }
}

private val Oval = GenericShape { size, _ -> addOval(Rect(Offset.Zero, size)) }

/** A lodger in a gilt oval frame on the wall; one who hasn't come yet is a shadow. */
@Composable
fun Portrait(p: Pet, here: Boolean, modifier: Modifier = Modifier) {
    Box(modifier.aspectRatio(512f / 604f), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxWidth(.74f).fillMaxHeight(.8f).clip(Oval)
            .background(Brush.radialGradient(listOf(Color(0xFFF6EBD2), Color(0xFFD9C29A)))), contentAlignment = Alignment.BottomCenter) {
            PetPic(p, Modifier.fillMaxWidth(.82f).padding(bottom = 10.dp), dark = !here)
        }
        Image(painterResource(R.drawable.frame), null, Modifier.fillMaxSize())
    }
}

/** How full a lodger is: a thin line of honey. */
@Composable
fun Bar(v: Float, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(C.ink.copy(alpha = .55f))) {
        Box(Modifier.fillMaxWidth(v.coerceIn(0f, 1f)).fillMaxHeight().clip(RoundedCornerShape(4.dp))
            .background(Brush.horizontalGradient(listOf(C.brassD, C.brass, C.brassL))))
    }
}
