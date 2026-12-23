package app.nooklings

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.test.core.app.ApplicationProvider
import app.nooklings.data.Jar
import app.nooklings.domain.Catch
import app.nooklings.domain.Tag
import app.nooklings.domain.Thing
import app.nooklings.ui.NookRoot
import app.nooklings.ui.Overlay
import app.nooklings.ui.Tab
import app.nooklings.ui.art.Art
import app.nooklings.ui.copy.CopyStep
import app.nooklings.ui.theme.NookTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The room under a finger (#4) and the copy in the settings (#5). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ru-w411dp-h891dp-xhdpi")
class RoomTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val app = ApplicationProvider.getApplicationContext<NooklingsApp>()

    @Before fun still() { Art.still = true }

    private fun open(overlay: Overlay? = null, tab: Tab = Tab.ROOM) {
        runBlocking {
            // the demo build fills its pantry at the start
            app.container.seeding.first { !it }
            app.container.jars.clearJars()
            app.container.jars.insert(Jar(1, Tag.TEA, kind = Catch.SOUND, label = "Чайник", at = System.currentTimeMillis() - 1000))
            app.container.settings.update { it.copy(onboarded = true, started = 1, spots = emptyMap(), gifts = emptySet()) }
        }
        rule.setContent {
            val s by app.container.settings.settings.collectAsState(null)
            s?.let { NookTheme { NookRoot(it, tab0 = tab, overlay0 = overlay) } }
        }
        rule.waitUntil(10_000) { rule.onAllNodesWithText("Ютята").fetchSemanticsNodes().isNotEmpty() }
    }

    /** The room knows where its things are once it's drawn, and nothing is drawn here unless asked. */
    private fun draw() = rule.runOnIdle { val v = rule.activity.window.decorView; v.draw(android.graphics.Canvas(android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888))) }

    private fun spots() = runBlocking { app.container.settings.now().spots }

    @Test fun aThingIsDraggedAndPutBack() {
        open()
        val room = rule.onNodeWithTag("room")
        room.performTouchInput { longClick(Offset(width * .5f, height * .68f), 700) }
        rule.onNodeWithText("Готово").assertIsDisplayed()
        draw()
        // the cup goes from the table to the windowsill
        room.performTouchInput { swipe(Offset(width * .34f, height * .44f), Offset(width * .15f, height * .31f), 400) }
        rule.waitUntil(5_000) { spots().isNotEmpty() }
        val a = spots().getValue(Thing.CUP)
        assertEquals(1, spots().size); assertEquals(.327f, a.v, .001f); assertTrue("$a", a.u > .1f && a.u < .22f)
        rule.onNodeWithText("Как было").performClick()
        rule.waitUntil(5_000) { spots().isEmpty() }
        rule.onNodeWithText("Готово").performClick()
        rule.onNodeWithText("Поймать уют").assertIsDisplayed()
    }

    @Test fun theSettingsLeadToMoving() {
        open(Overlay.Settings, Tab.PANTRY)
        rule.onNodeWithText("Сохранить копию").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Переставить вещи").performScrollTo().performClick()
        rule.onNodeWithText("Как было").assertIsDisplayed()
    }

    @Test fun aBadCopySaysSo() {
        open()
        rule.runOnIdle { app.container.copying.value = CopyStep.Failed(R.string.copy_bad) }
        rule.onNodeWithText("Закрыть").performClick()
        rule.runOnIdle { assertEquals(null, app.container.copying.value) }
    }

    @Test fun aVideoJarAsksToWatch() {
        open()
        runBlocking { app.container.jars.insert(Jar(2, Tag.WARM, kind = Catch.VIDEO, label = "Окно", at = System.currentTimeMillis() - 500, video = "gone.mp4")) }
        rule.onNodeWithText("Кладовка").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Окно").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Окно").performClick()
        rule.onNodeWithText("Открыть банку").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Самого видео в банке уже нет. Но момент остался.").assertIsDisplayed()
        rule.onNodeWithText("В комнату").performClick()
        rule.onNodeWithText("Поймать уют").assertIsDisplayed()
        assertEquals(1, runBlocking { app.container.jars.openingList().count { it.jar == 2L } })
    }
}
