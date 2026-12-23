package app.nooklings

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.core.content.IntentCompat
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nooklings.data.Player
import app.nooklings.data.Settings
import app.nooklings.ui.NookRoot
import app.nooklings.ui.theme.NookTheme

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val t = android.graphics.Color.TRANSPARENT
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(t), navigationBarStyle = SystemBarStyle.dark(t))
        if (savedInstanceState == null) take(intent)
        setContent {
            val settings: Settings? by container.settings.settings.collectAsStateWithLifecycle(initialValue = null)
            val seeding by container.seeding.collectAsStateWithLifecycle()
            // Wait for settings (and the demo pantry) so the welcome doesn't flash for someone already here.
            if (!seeding) settings?.let { s -> NookTheme { NookRoot(s) } }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        take(intent)
    }

    /** A voice message or a video shared from another app (#4). Only its own words are trusted: a link to a file, never a path. */
    private fun take(i: Intent?) {
        if (i?.action != Intent.ACTION_SEND || i.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        val uri = IntentCompat.getParcelableExtra(i, Intent.EXTRA_STREAM, Uri::class.java)?.takeIf { it.scheme == "content" && it.authority?.startsWith(packageName) != true } ?: return
        container.shared.value = Shared(uri, i.type?.startsWith("video/") == true)
    }

    override fun onStop() {
        super.onStop()
        if (isFinishing) Player.stop()
    }
}
