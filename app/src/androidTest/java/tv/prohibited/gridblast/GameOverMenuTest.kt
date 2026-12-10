package tv.prohibited.gridblast

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import tv.prohibited.gridblast.game.GameEngine
import tv.prohibited.gridblast.game.GameState
import tv.prohibited.gridblast.game.GameStateCodec

@RunWith(AndroidJUnit4::class)
class GameOverMenuTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun gameOverShowsMenuAndKeepsUndoWhenContinuing() {
        // The last single tile fits into this checkerboard; the remaining square does not.
        val board = List(64) { if ((it / 8 + it % 8) % 2 != 0) 3 else 0 }
        val state = GameState(
            board = board,
            tray = listOf(GameEngine.pieceFromId(0), GameEngine.pieceFromId(9), null),
        )
        compose.activityRule.scenario.onActivity {
            it.getSharedPreferences("gridblast", Context.MODE_PRIVATE)
                .edit().clear().putString("session_v1", GameStateCodec.encode(state)).commit()
        }
        compose.activityRule.scenario.recreate()
        compose.onNodeWithTag("home-continue").performScrollTo().performClick()
        compose.onNodeWithTag("tray-slot-0").performClick()
        compose.onNodeWithTag("board-cell-0-0").performClick()
        compose.onNodeWithText("No more moves").assertIsDisplayed()
        compose.onNodeWithText("PLAY AGAIN").assertIsDisplayed()
        compose.onNodeWithTag("undo-gameover-button").assertIsDisplayed()
        compose.onNodeWithText("MAIN MENU").assertIsDisplayed().performClick()

        compose.onNodeWithText("No more moves").assertDoesNotExist()
        compose.onNodeWithTag("home-continue").performScrollTo().performClick()
        compose.onNodeWithText("No more moves").assertIsDisplayed()
        compose.onNodeWithTag("undo-gameover-button").performClick()
        compose.onNodeWithTag("score-value").assertTextEquals("0")
        compose.onNodeWithTag("best-score-value").assertTextEquals("1")
    }
}
