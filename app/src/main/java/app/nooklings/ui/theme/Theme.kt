package app.nooklings.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.nooklings.R

/** An evening around the room: dusk indigo for the walls of the app, cream paper, brass, and lingonberry red. */
@Immutable
object C {
    val wood = Color(0xFF1E2240)
    val woodD = Color(0xFF151830)
    val woodL = Color(0xFF2E3560)
    val night = Color(0xFF0C0E1E)
    val ink = Color(0xFF1A1A30)
    val paper = Color(0xFFF4ECDA)
    val paperD = Color(0xFFE2D6BC)
    val note = Color(0xFFFFF6E0)
    val muted = Color(0xFF8A86A0)
    val brass = Color(0xFFF2C14E)
    val brassL = Color(0xFFFFF0A8)
    val brassD = Color(0xFFB07E1C)
    val crim = Color(0xFFE0605A)
    val crimD = Color(0xFF9A3036)
    val crimL = Color(0xFFF59088)

    fun of(rgb: Int) = Color(0xFF000000 or (rgb.toLong() and 0xFFFFFF))
}

/** Lora by Cyreal (SIL OFL): a calm book serif for everything but the jar labels. */
val Book = FontFamily(
    Font(R.font.lora_regular, FontWeight.Normal), Font(R.font.lora_medium, FontWeight.Medium),
    Font(R.font.lora_semibold, FontWeight.SemiBold), Font(R.font.lora_bold, FontWeight.Bold),
    Font(R.font.lora_italic, FontWeight.Normal, androidx.compose.ui.text.font.FontStyle.Italic),
)

/** Marck Script by Denis Masharov (SIL OFL): the handwriting on jar labels and notes. */
val Hand = FontFamily(Font(R.font.marck_script, FontWeight.Normal))

object T {
    val Display = TextStyle(fontFamily = Book, fontWeight = FontWeight.SemiBold, fontSize = 26.sp, lineHeight = 30.sp, color = C.ink)
    val Title = TextStyle(fontFamily = Book, fontWeight = FontWeight.SemiBold, fontSize = 21.sp, lineHeight = 26.sp, color = C.ink)
    val Heading = TextStyle(fontFamily = Book, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 23.sp, color = C.ink)
    val Body = TextStyle(fontFamily = Book, fontSize = 16.sp, lineHeight = 22.sp, color = C.ink)
    val Say = TextStyle(fontFamily = Book, fontSize = 16.sp, lineHeight = 22.sp, color = C.ink)
    val Small = TextStyle(fontFamily = Book, fontSize = 13.sp, lineHeight = 17.sp, color = C.muted)
    val Button = TextStyle(fontFamily = Book, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 20.sp)
    val Number = TextStyle(fontFamily = Book, fontWeight = FontWeight.Medium, fontSize = 44.sp, lineHeight = 48.sp, color = C.brass)
    val Label = TextStyle(fontFamily = Hand, fontSize = 26.sp, lineHeight = 29.sp, color = C.ink)
    val LabelSmall = TextStyle(fontFamily = Hand, fontSize = 18.sp, lineHeight = 20.sp, color = C.paper)
    val Note = TextStyle(fontFamily = Hand, fontSize = 22.sp, lineHeight = 27.sp, color = C.ink)
}

@Composable
fun NookTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = C.brass, onPrimary = C.ink, background = C.wood, surface = C.paper, onSurface = C.ink,
            onBackground = C.paper, surfaceContainer = C.paper, outline = C.ink, error = C.crim,
        ),
        typography = MaterialTheme.typography.copy(bodyLarge = T.Body, bodyMedium = T.Body, bodySmall = T.Small, labelLarge = T.Button, titleLarge = T.Title),
        content = content,
    )
}
