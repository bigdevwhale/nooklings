package app.nooklings.ui.sheets

import android.content.Context
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.nooklings.R
import app.nooklings.data.Files
import app.nooklings.data.Jar
import app.nooklings.ui.Home
import app.nooklings.ui.art.Art
import app.nooklings.ui.art.PetPic
import app.nooklings.ui.art.Pics
import app.nooklings.ui.components.Kind
import app.nooklings.ui.components.NookButton
import app.nooklings.ui.components.planks
import app.nooklings.ui.components.plate
import app.nooklings.ui.theme.C
import app.nooklings.ui.theme.T

/** A video out of its jar (#4): on a paper card, with the lodgers sitting in front of it. */
@Composable
fun WatchPage(h: Home, j: Jar, close: () -> Unit) {
    val ctx = LocalContext.current
    BackHandler(onBack = close)
    val file = remember(j.video) { j.video?.let { Files.video(ctx, it) }?.takeIf { it.isFile } }
    val frame = remember(j.photo) { j.photo?.let { Files.preview(ctx, it, 700)?.asImageBitmap() } }
    val ratio = frame?.let { it.width.toFloat() / it.height } ?: (16f / 9)
    var ended by remember { mutableStateOf(false) }
    var broken by remember { mutableStateOf(false) }
    var view by remember { mutableStateOf<Screen?>(null) }
    Column(Modifier.fillMaxSize().planks(.6f).clickable(remember { MutableInteractionSource() }, null) {}.statusBarsPadding().navigationBarsPadding().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(j.label, style = T.Label.copy(color = C.brass), textAlign = TextAlign.Center)
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(Modifier.aspectRatio(ratio, matchHeightConstraintsFirst = maxWidth / maxHeight > ratio).plate(C.paper, radius = 6.dp).padding(8.dp), contentAlignment = Alignment.Center) {
                if (file == null || broken || Art.still) frame?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
                else AndroidView({ x -> Screen(x, file.path, { ended = true }, { broken = true }).also { view = it } }, Modifier.fillMaxSize(), onRelease = { it.close() })
            }
        }
        if (file == null || broken) Text(stringResource(R.string.w_lost), style = T.Body.copy(color = C.paperD), textAlign = TextAlign.Center)
        else Text(stringResource(R.string.w_who), style = T.Small.copy(color = C.paperD))
        Row(Modifier.fillMaxWidth().widthIn(max = 420.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.Bottom) {
            for (p in h.lodgers.keys) PetPic(p, Modifier.weight(1f, fill = false).widthIn(max = 72.dp).padding(horizontal = 2.dp), frame = if (h.lodgers.getValue(p).cold) Pics.COLD else Pics.LOOK)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (ended && !broken) NookButton(stringResource(R.string.j_again_video), { ended = false; view?.again() }, Modifier.weight(1f), Kind.PALE)
            NookButton(stringResource(R.string.w_done), close, Modifier.weight(1f), Kind.CRIM)
        }
    }
}

/** Plays a file from start to end. A texture and not a VideoView: that one cuts a hole through everything drawn around it. */
private class Screen(c: Context, private val path: String, private val onEnd: () -> Unit, private val onBroken: () -> Unit) : TextureView(c), TextureView.SurfaceTextureListener {
    private var player: MediaPlayer? = null
    private var at = 0
    private var done = false

    init { surfaceTextureListener = this }

    override fun onSurfaceTextureAvailable(s: SurfaceTexture, w: Int, h: Int) {
        runCatching {
            player = MediaPlayer().apply {
                setSurface(Surface(s))
                setDataSource(path)
                setOnPreparedListener { it.seekTo(at); if (!done) it.start() }
                setOnCompletionListener { done = true; onEnd() }
                setOnErrorListener { _, _, _ -> onBroken(); true }
                prepareAsync()
            }
        }.onFailure { close(); onBroken() }
    }

    /** Once more from the start. */
    fun again() { done = false; at = 0; runCatching { player?.seekTo(0); player?.start() } }

    fun close() { runCatching { player?.release() }; player = null }

    override fun onSurfaceTextureDestroyed(s: SurfaceTexture): Boolean { close(); return true }
    override fun onSurfaceTextureSizeChanged(s: SurfaceTexture, w: Int, h: Int) = Unit
    override fun onSurfaceTextureUpdated(s: SurfaceTexture) = Unit

    /** Out of the app the sound stops; back in it, the video goes on from the same place. */
    override fun onWindowVisibilityChanged(v: Int) {
        super.onWindowVisibilityChanged(v)
        val p = player ?: return
        runCatching { if (v == VISIBLE) { if (!done) p.start() } else { at = p.currentPosition; p.pause() } }
    }
}
