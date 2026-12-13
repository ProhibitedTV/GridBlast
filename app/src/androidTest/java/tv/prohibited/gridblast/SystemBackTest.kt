package tv.prohibited.gridblast

import android.content.Context
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.inspector.WindowInspector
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
        waitForInputWindow(dialog = true)
        pressBackKey()
        waitForDeviceTransition("first Back dismisses Options") {
            compose.onAllNodesWithTag("options-done-button").fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithTag("game-board").assertIsDisplayed()

        waitForInputWindow(dialog = false)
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

    private fun waitForInputWindow(dialog: Boolean) {
        // Compose can expose dialog semantics while WindowManager still has no input target.
        // On API 29+ require positive focus on a dialog window before injecting Back.
        waitForDeviceTransition(if (dialog) "Options window receives focus" else "activity receives focus") {
            compose.runOnIdle {
                val activityDecor = compose.activity.window.decorView
                if (!dialog) {
                    activityDecor.hasWindowFocus()
                } else if (Build.VERSION.SDK_INT >= 29) {
                    !activityDecor.hasWindowFocus() && WindowInspector.getGlobalWindowViews().any {
                        it !== activityDecor &&
                            it.hasWindowFocus()
                    }
                } else {
                    !activityDecor.hasWindowFocus()
                }
            }
        }
    }

    private fun waitForDeviceTransition(description: String, ready: () -> Boolean) {
        try {
            compose.waitUntil(timeoutMillis = 5_000, condition = ready)
        } catch (failure: ComposeTimeoutException) {
            val focus = runCatching {
                runDeviceCommand("dumpsys -t 3 window")
                    .lineSequence()
                    .filter { "mCurrentFocus=" in it || "mFocusedApp=" in it }
                    .take(4)
                    .joinToString("; ") { it.trim() }
                    .ifBlank { "no focus fields reported" }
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
        // Inject an actual Android key, and fail at dispatch if either event is refused.
        val downTime = SystemClock.uptimeMillis()
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            val event = KeyEvent(
                downTime, SystemClock.uptimeMillis(), action, KeyEvent.KEYCODE_BACK,
                0, 0, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, InputDevice.SOURCE_KEYBOARD,
            )
            check(instrumentation.uiAutomation.injectInputEvent(event, true)) {
                "Android rejected Back key action $action"
            }
        }
    }
}
