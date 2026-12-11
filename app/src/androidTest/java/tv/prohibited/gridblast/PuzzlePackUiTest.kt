package tv.prohibited.gridblast

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import tv.prohibited.gridblast.game.GameEngine
import tv.prohibited.gridblast.game.GameState
import tv.prohibited.gridblast.game.GameStateCodec

@RunWith(AndroidJUnit4::class)
class PuzzlePackUiTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun crossroadsTracksCompletionWithoutOverwritingClassic() {
        val initial = GameStateCodec.encode(
            GameState(tray = listOf(0, 1, 2).map(GameEngine::pieceFromId), score = 42)
        )
        compose.activityRule.scenario.onActivity {
            assertTrue(it.getSharedPreferences("gridblast", Context.MODE_PRIVATE).edit()
                .clear().putString("session_v1", initial).putInt("best_score", 42).commit())
        }
        compose.activityRule.scenario.recreate()
        compose.onNodeWithTag("home-continue").performScrollTo().assertIsDisplayed()
        openPuzzle("crossroads")
        compose.onNodeWithTag("puzzle-goal").performScrollTo().assertIsDisplayed()
        place(2, 4, 4)
        compose.onNodeWithTag("puzzle-status").performScrollTo().assertTextEquals("Puzzle solved!")
        compose.onNodeWithTag("puzzle-back").performScrollTo().performClick()
        compose.onNodeWithTag("puzzle-pack-progress").performScrollTo()
            .assertTextEquals("1 of 5 solved")
        compose.onNodeWithTag("puzzles-home").performScrollTo().performClick()
        compose.onNodeWithTag("home-continue").performScrollTo().performClick()
        compose.onNodeWithTag("game-board").assertIsDisplayed()
        compose.activityRule.scenario.onActivity {
            val prefs = it.getSharedPreferences("gridblast", Context.MODE_PRIVATE)
            assertEquals(initial, prefs.getString("session_v1", null))
            assertEquals(42, prefs.getInt("best_score", 0))
            assertEquals(setOf("crossroads"), prefs.getStringSet("puzzle_completions_v1", null))
        }
    }

    @Test
    fun bridgeSupportsUndoAndRetryBeforeSolving() {
        openPuzzle("bridge")
        place(0, 7, 2)
        compose.onNodeWithTag("puzzle-undo").performScrollTo().assertIsEnabled().performClick()
        compose.onNodeWithTag("tray-slot-0").performScrollTo().assertIsEnabled()
        place(0, 7, 2)
        compose.onNodeWithTag("puzzle-retry").performScrollTo().performClick()
        place(0, 7, 2)
        place(1, 7, 4)
        compose.onNodeWithTag("puzzle-status").performScrollTo().assertTextEquals("Puzzle solved!")
    }

    private fun openPuzzle(id: String) {
        compose.onNodeWithTag("home-puzzles").performScrollTo().performClick()
        compose.onNodeWithTag("puzzle-$id").performScrollTo().performClick()
    }

    private fun place(slot: Int, row: Int, col: Int) {
        compose.onNodeWithTag("tray-slot-$slot").performScrollTo().performClick()
        compose.onNodeWithTag("board-cell-$row-$col").performScrollTo().performClick()
    }
}
