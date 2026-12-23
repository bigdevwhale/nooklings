package app.nooklings.data

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.roundToInt

/**
 * Sounds and videos brought in from outside (#4). They're copied into the app's own folders, so a jar keeps its moment
 * when the chat it came from is cleared.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
object Media {
    /** The longest video a jar holds, and its short side. */
    const val VIDEO_MS = 60_000L
    private const val SIDE = 720
    /** About 25 MB a minute. */
    private const val BITRATE = 3_500_000
    private const val MAX_SOUND = 100L * 1024 * 1024
    private const val MAX_RAW = 150L * 1024 * 1024

    /** A video in its jar: the file, a frame of it for the label, and whether only the first minute went in. */
    data class Clip(val video: String, val frame: String?, val cut: Boolean)

    private class Info(val ms: Long, val w: Int, val h: Int, val picture: Boolean, val sound: Boolean)

    private fun info(open: (MediaMetadataRetriever) -> Unit): Info? = runCatching {
        val r = MediaMetadataRetriever()
        try {
            open(r)
            fun n(k: Int) = r.extractMetadata(k)?.toLongOrNull() ?: 0L
            val turned = n(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) % 180 != 0L
            val w = n(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH).toInt(); val h = n(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT).toInt()
            Info(n(MediaMetadataRetriever.METADATA_KEY_DURATION), if (turned) h else w, if (turned) w else h,
                r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) != null, r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) != null)
        } finally { r.release() }
    }.onFailure { android.util.Log.w("Nooklings", "media", it) }.getOrNull()

    /** How long a kept sound or video is, in seconds. */
    fun seconds(f: File): Long = if (!f.isFile) 0 else info { it.setDataSource(f.path) }?.ms?.let { (it + 500) / 1000 } ?: 0

    /** An extension for the copy, from the file's own name; only letters and digits. */
    fun extension(name: String?): String =
        name?.substringAfterLast('.', "")?.lowercase()?.takeIf { it.length in 1..5 && it.all { c -> c in 'a'..'z' || c in '0'..'9' } } ?: "audio"

    private fun nameOf(c: Context, uri: Uri): String? = runCatching {
        c.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull() ?: uri.lastPathSegment

    private fun copy(c: Context, uri: Uri, to: File, max: Long): Boolean {
        val ins = c.contentResolver.openInputStream(uri) ?: return false
        ins.use { i ->
            to.outputStream().use { o ->
                val buf = ByteArray(64 * 1024); var all = 0L
                while (true) { val n = i.read(buf); if (n < 0) break; all += n; if (all > max) return false; o.write(buf, 0, n) }
                return all > 0
            }
        }
    }

    /** Copies a sound file into a jar; null when it can't be read, is too big, or isn't a sound. */
    suspend fun sound(c: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        val f = File(Files.sounds(c), UUID.randomUUID().toString() + "." + extension(nameOf(c, uri)))
        val ok = runCatching { copy(c, uri, f, MAX_SOUND) }.getOrDefault(false) && info { it.setDataSource(f.path) }?.let { it.ms > 0 && it.sound } == true
        if (ok) f.name else { f.delete(); null }
    }

    /**
     * Fits a video into a jar: its first minute, no bigger than 720p, so a hundred jars don't fill the phone. When the
     * phone can't rewrite it, a short enough one is kept as it is. Null when there's no way.
     */
    suspend fun video(c: Context, uri: Uri, progress: (Int) -> Unit): Clip? {
        val i = withContext(Dispatchers.IO) { info { it.setDataSource(c, uri) } } ?: return null
        if (i.ms <= 0 || !i.picture) return null
        val f = File(Files.videos(c), UUID.randomUUID().toString() + ".mp4")
        var kept = false
        try {
            val cut = i.ms > VIDEO_MS + 500
            val ok = try { fit(c, uri, i, cut, f, progress); true } catch (e: ExportException) { android.util.Log.w("Nooklings", "video", e); false }
            if (!ok) {
                f.delete()
                if (cut || !withContext(Dispatchers.IO) { runCatching { copy(c, uri, f, MAX_RAW) }.getOrDefault(false) }) return null
            }
            val frame = withContext(Dispatchers.IO) { frame(c, f) }
            kept = true
            return Clip(f.name, frame, cut)
        } finally { if (!kept) f.delete() }
    }

    private suspend fun fit(c: Context, uri: Uri, i: Info, cut: Boolean, to: File, progress: (Int) -> Unit) = withContext(Dispatchers.Main) {
        val item = MediaItem.Builder().setUri(uri)
        if (cut) item.setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setEndPositionMs(VIDEO_MS).build())
        val short = minOf(i.w, i.h)
        val big = short > SIDE
        val edited = EditedMediaItem.Builder(item.build())
        if (big) edited.setEffects(Effects(emptyList(), listOf(Presentation.createForHeight((i.h * SIDE.toFloat() / short / 2).roundToInt() * 2))))
        val work = Composition.Builder(EditedMediaItemSequence.Builder(edited.build()).build())
        if (big && Build.VERSION.SDK_INT >= 29) work.setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
        coroutineScope {
            var t: Transformer? = null
            val watch = launch { val p = ProgressHolder(); while (true) { delay(200); if (t?.getProgress(p) == Transformer.PROGRESS_STATE_AVAILABLE) progress(p.progress) } }
            try {
                suspendCancellableCoroutine { k ->
                    val b = Transformer.Builder(c).addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) { if (k.isActive) k.resume(Unit) }
                        override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) { if (k.isActive) k.resumeWithException(exportException) }
                    })
                    if (big) b.setVideoMimeType(MimeTypes.VIDEO_H264).setEncoderFactory(DefaultEncoderFactory.Builder(c)
                        .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(BITRATE).build()).build())
                    val tr = b.build(); t = tr
                    k.invokeOnCancellation { android.os.Handler(android.os.Looper.getMainLooper()).post { tr.cancel(); to.delete() } }
                    tr.start(work.build(), to.path)
                }
            } finally { watch.cancel() }
        }
    }

    /** A frame from near the start, past the first dark moment. */
    private fun frame(c: Context, f: File): String? = try {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(f.path)
            val ms = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
            r.getFrameAtTime(minOf(1000L, ms / 2) * 1000, MediaMetadataRetriever.OPTION_CLOSEST)?.let { b ->
                val name = UUID.randomUUID().toString() + ".jpg"
                Files.photo(c, name).outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 86, it) }
                name
            }
        } finally { r.release() }
    } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
}
