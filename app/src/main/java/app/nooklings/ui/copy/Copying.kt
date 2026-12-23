package app.nooklings.ui.copy

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nooklings.AppContainer
import app.nooklings.R
import app.nooklings.container
import app.nooklings.data.Backup
import app.nooklings.ru
import app.nooklings.ui.Plural
import app.nooklings.ui.components.Kind
import app.nooklings.ui.components.NookButton
import app.nooklings.ui.components.Sheet
import app.nooklings.ui.theme.T
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.time.LocalDate
import java.util.Date

/** Where the saving or the restoring of a copy has got to (#5). */
sealed class CopyStep {
    data class Busy(val saving: Boolean) : CopyStep()
    data class Ask(val copy: Backup.Copy, val here: Int) : CopyStep()
    data class Saved(val jars: Int) : CopyStep()
    data class Loaded(val jars: Int) : CopyStep()
    data class Failed(val text: Int) : CopyStep()
}

fun AppContainer.saveCopy(uri: android.net.Uri) = write {
    copying.value = CopyStep.Busy(true)
    copying.value = runCatching {
        withContext(Dispatchers.IO) {
            val n = app.contentResolver.openOutputStream(uri, "wt")!!.use { Backup.write(app, this@saveCopy, it) }
            // it's called saved only when it can be read back
            app.contentResolver.openInputStream(uri)!!.use { Backup.check(it, n) }
            CopyStep.Saved(n)
        }
    }.getOrElse {
        android.util.Log.w("Nooklings", "copy", it)
        // half a copy is worse than none
        runCatching { android.provider.DocumentsContract.deleteDocument(app.contentResolver, uri) }
        CopyStep.Failed(R.string.copy_save_bad)
    }
}

fun AppContainer.readCopy(uri: android.net.Uri) = write {
    copying.value = CopyStep.Busy(false)
    copying.value = try {
        CopyStep.Ask(withContext(Dispatchers.IO) { Backup.read(app, app.contentResolver.openInputStream(uri)!!) }, jars.count())
    } catch (e: Backup.NotACopy) {
        CopyStep.Failed(if (e.newer) R.string.copy_newer else R.string.copy_bad)
    } catch (e: Exception) {
        android.util.Log.w("Nooklings", "copy", e)
        CopyStep.Failed(R.string.copy_load_bad)
    }
}

fun AppContainer.applyCopy(copy: Backup.Copy) = write {
    copying.value = CopyStep.Busy(false)
    copying.value = runCatching { withContext(Dispatchers.IO) { Backup.apply(app, this@applyCopy, copy) }; CopyStep.Loaded(copy.pantry.jars.size) }
        .getOrElse { android.util.Log.w("Nooklings", "copy", it); CopyStep.Failed(R.string.copy_load_bad) }
}

/** Asks where to save the copy, then saves it. */
@Composable
fun rememberSaveCopy(): () -> Unit {
    val c = LocalContext.current.container
    val to = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { if (it != null) c.saveCopy(it) }
    return { runCatching { to.launch("nooklings-${LocalDate.now()}.zip") }.onFailure { c.copying.value = CopyStep.Failed(R.string.copy_save_bad) } }
}

/** Asks which copy to restore, then unpacks it and asks once more. */
@Composable
fun rememberLoadCopy(): () -> Unit {
    val c = LocalContext.current.container
    val from = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) c.readCopy(it) }
    return { runCatching { from.launch(arrayOf("*/*")) }.onFailure { c.copying.value = CopyStep.Failed(R.string.copy_load_bad) } }
}

/** What is going on with a copy, over any screen. */
@Composable
fun CopySheet() {
    val ctx = LocalContext.current
    val c = ctx.container
    val step by c.copying.collectAsStateWithLifecycle()
    val s = step ?: return
    val close = { if (s is CopyStep.Ask) s.copy.drop(); if (s !is CopyStep.Busy) c.copying.value = null }
    Sheet(close) {
        when (s) {
            is CopyStep.Busy -> { BackHandler {}; Text(stringResource(if (s.saving) R.string.copy_busy_save else R.string.copy_busy_load), style = T.Title) }
            is CopyStep.Ask -> {
                val p = s.copy.pantry
                Text(stringResource(R.string.copy_ask), style = T.Title)
                if (p.savedAt > 0) Text(stringResource(R.string.copy_ask_at, DateFormat.getDateInstance(DateFormat.LONG).format(Date(p.savedAt))), style = T.Body)
                Text(stringResource(R.string.copy_ask_b, Plural.jars(p.jars.size, ctx.ru), Plural.jars(s.here, ctx.ru)), style = T.Body)
                if (s.here > 0) Text(stringResource(R.string.copy_ask_c), style = T.Body)
                NookButton(stringResource(if (s.here > 0) R.string.copy_ask_yes else R.string.copy_load), { c.applyCopy(s.copy) }, Modifier.fillMaxWidth(), Kind.CRIM)
                NookButton(stringResource(R.string.cancel), close, Modifier.fillMaxWidth(), Kind.PALE, small = true)
            }
            else -> {
                Text(when (s) {
                    is CopyStep.Saved -> stringResource(R.string.copy_saved, Plural.jars(s.jars, ctx.ru))
                    is CopyStep.Loaded -> stringResource(R.string.copy_loaded, Plural.jars(s.jars, ctx.ru))
                    is CopyStep.Failed -> stringResource(s.text)
                    else -> ""
                }, style = T.Body)
                NookButton(stringResource(R.string.close), close, Modifier.fillMaxWidth())
            }
        }
    }
}
