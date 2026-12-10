package tv.prohibited.gridblast

import android.content.Context
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.Test
import org.junit.runner.RunWith
import tv.prohibited.gridblast.game.GameEngine
import tv.prohibited.gridblast.game.GameState
import tv.prohibited.gridblast.game.GameStateCodec

@RunWith(AndroidJUnit4::class)
class SystemBackTest {
    private val compose = createAndroidComposeRule<MainActivity>()

    // Start the real Activity with the fixture already present. Recreating it after
    // launch can leave window focus with the old test Activity on some CI emulators.
    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(object : ExternalResource() {
        override fun before() {
            val state = GameState(
                board = List(64) { 0 },
                tray = listOf(0, 9, 1).map { GameEngine.pieceFromId(it) },
                score = 0,
            )
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            check(
                context.getSharedPreferences("gridblast", Context.MODE_PRIVATE)
                    .edit().clear().putString("session_v1", GameStateCodec.encode(state)).commit(),
            ) { "Could not seed GridBlast's saved game before launching MainActivity" }
        }
    }).around(compose)

    @Test
    fun backClosesOptionsBeforeReturningHomeAndKeepsSavedMove() {
        compose.onNodeWithTag("home-continue").performScrollTo().performClick()
        compose.onNodeWithTag("tray-slot-0").performClick()
        compose.onNodeWithTag("board-cell-0-0").performClick()
        compose.onNodeWithTag("score-value").assertTextEquals("1")

        // Tap the actual control. A semantics click can invoke Options even while
        // the application is not receiving device input.
        compose.onNodeWithTag("options-button").assertIsDisplayed().performTouchInput { click() }
        compose.onNodeWithTag("options-done-button").assertIsDisplayed()
        waitForActivityWindowFocus(focused = false)
        pressBackKey()
        waitForDeviceTransition("first Back dismisses Options") {
            compose.onAllNodesWithTag("options-done-button").fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithTag("game-board").assertIsDisplayed()

        waitForActivityWindowFocus(focused = true)
        pressBackKey()
        waitForDeviceTransition("second Back returns home") {
            compose.onAllNodesWithTag("home-continue").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("game-board").assertDoesNotExist()
        compose.onNodeWithTag("home-continue").performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithTag("score-value").assertTextEquals("1")
        compose.onNodeWithTag("tray-slot-0").assertContentDescriptionEquals("Empty shape slot")
        compose.onNodeWithTag("undo-button").assertIsEnabled().performClick()
        compose.onNodeWithTag("score-value").assertTextEquals("0")
        compose.onNodeWithTag("best-score-value").assertTextEquals("1")
    }

    private fun waitForActivityWindowFocus(focused: Boolean) {
        // A Compose dialog can expose semantics before Android transfers window focus.
        waitForDeviceTransition("activity window focus = $focused") {
            compose.runOnIdle { compose.activity.window.decorView.hasWindowFocus() == focused }
        }
    }

    private fun waitForDeviceTransition(description: String, ready: () -> Boolean) {
        try {
            compose.waitUntil(timeoutMillis = 5_000, condition = ready)
        } catch (failure: ComposeTimeoutException) {
            val focus = runCatching {
                runDeviceCommand("dumpsys -t 2 window windows")
                    .lineSequence()
                    .filter { "mCurrentFocus=" in it || "mFocusedApp=" in it }
                    .take(4)
                    .joinToString("; ") { it.trim() }
            }.getOrDefault("unavailable")
            throw AssertionError("Timed out: $description. Android window focus: $focus", failure)
        }
    }

    private fun runDeviceCommand(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(
            InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command),
        ).bufferedReader().use { it.readText() }

    private fun pressBackKey() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.waitForIdleSync()
        // Drive the platform input path, not the activity's Back dispatcher.
        runDeviceCommand("input keyevent KEYCODE_BACK")
    }
}
