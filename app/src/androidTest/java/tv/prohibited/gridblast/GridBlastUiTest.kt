package tv.prohibited.gridblast

import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import tv.prohibited.gridblast.game.GameEngine
import tv.prohibited.gridblast.game.GameState
import tv.prohibited.gridblast.game.GameStateCodec

/**
 * Real Android UI smoke tests. The app is exercised through its actual
 * Compose semantics and touches: no mocked engine and no network calls.
 */
@RunWith(AndroidJUnit4::class)
class GridBlastUiTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Before
    fun freshGame() {
        compose.activityRule.scenario.onActivity {
            it.getSharedPreferences("gridblast", Context.MODE_PRIVATE).edit().clear().commit()
        }
        compose.activityRule.scenario.recreate()
        compose.waitForIdle()
        compose.onNodeWithTag("home-title").assertIsDisplayed().assertTextEquals("GridBlast")
        compose.onNodeWithTag("home-continue").assertDoesNotExist()
        compose.onNodeWithTag("home-classic").performScrollTo().performClick()
        // Wait for the gameplay composition (including its BackHandler) to be installed.
        compose.onNodeWithTag("game-board").assertIsDisplayed()
    }

    @Test
    fun homeOptionsAndBestScoreAreAvailableWithoutStartingASave() {
        // freshGame enters Classic without writing a session; return to the menu.
        compose.waitForIdle()
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithTag("home-title").assertIsDisplayed()
        compose.onNodeWithTag("home-continue").assertDoesNotExist()
        compose.onNodeWithTag("home-best-score").performScrollTo().assertTextEquals("Best score: 0")
        compose.onNodeWithTag("home-options").performScrollTo().performClick()
        compose.onNodeWithTag("sound-switch").assertIsOff()
        compose.onNodeWithTag("options-done-button").performClick()
        compose.onNodeWithTag("home-continue").assertDoesNotExist()
        compose.onNodeWithTag("home-classic").performScrollTo().assertIsDisplayed().assertIsEnabled()
    }

    @Test
    fun titleInstructionsReturnToTitleWithoutCreatingASavedGame() {
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithTag("home-help").performScrollTo().performClick()
        compose.onNodeWithText("Fill rows or columns").assertIsDisplayed()
        compose.onNodeWithTag("sound-switch").assertDoesNotExist()
        compose.onNodeWithTag("how-to-play-close-button").performClick()
        compose.onNodeWithTag("home-continue").assertDoesNotExist()
        compose.onNodeWithTag("home-classic").performScrollTo().assertIsEnabled()
    }

    @Test
    fun optionsMainMenuPreservesTheBoardAndUndo() {
        loadFixture(listOf(0, 9, 1))
        compose.onNodeWithTag("tray-slot-0").performClick()
        compose.onNodeWithTag("board-cell-0-0").performClick()
        compose.onNodeWithTag("options-button").performClick()
        compose.onNodeWithTag("options-main-menu").performScrollTo().performClick()
        compose.onNodeWithTag("home-saved-score").performScrollTo().assertTextEquals("Saved score: 1")
        compose.onNodeWithTag("home-continue").performScrollTo().performClick()
        compose.onNodeWithTag("score-value").assertTextEquals("1")
        compose.onNodeWithTag("tray-slot-0").assertContentDescriptionEquals("Empty shape slot")
        compose.onNodeWithTag("undo-button").assertIsEnabled()
    }

    @Test
    fun homeKeepsSavedGameUnlessPlayerConfirmsReplacement() {
        loadFixture(listOf(0, 9, 1))
        compose.onNodeWithTag("tray-slot-0").performClick()
        compose.onNodeWithTag("board-cell-0-0").performClick()
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithTag("home-title").assertIsDisplayed()
        compose.onNodeWithTag("home-saved-score").performScrollTo().assertTextEquals("Saved score: 1")
        compose.onNodeWithTag("home-best-score").performScrollTo().assertTextEquals("Best score: 1")
        compose.onNodeWithTag("home-classic").performScrollTo().performClick()
        compose.onNodeWithTag("cancel-restart").performClick()
        compose.onNodeWithTag("home-continue").performScrollTo().performClick()
        compose.onNodeWithTag("score-value").assertTextEquals("1")
        compose.onNodeWithTag("tray-slot-0").assertContentDescriptionEquals("Empty shape slot")
        compose.onNodeWithTag("undo-button").assertIsEnabled()
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithTag("home-classic").performScrollTo().performClick()
        compose.onNodeWithTag("confirm-restart").performClick()
        compose.onNodeWithTag("score-value").assertTextEquals("0")
        compose.onNodeWithTag("best-score-value").assertTextEquals("1")
        compose.onNodeWithTag("undo-button").assertIsNotEnabled()
    }

    @Test
    fun settingsLabelsAreAccessibleAndToggleFromTheLabelSide() {
        compose.onNodeWithTag("options-button").performClick()
        val sound = compose.onNodeWithTag("sound-switch")
        sound.assertTextEquals("Sound effects").assert(
            SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch),
        ).assertIsOff()
        sound.performTouchInput { click(Offset(center.x * 0.2f, center.y)) }
        sound.assertIsOn()
        compose.onNodeWithTag("haptics-switch").assertTextEquals("Vibration").assertIsOn()
        compose.onNodeWithTag("motion-switch").assertTextEquals("Clear animations").assertIsOn()

        compose.onNodeWithTag("options-done-button").performClick()
        compose.activityRule.scenario.recreate()
        compose.onNodeWithTag("options-button").performClick()
        compose.onNodeWithTag("sound-switch").assertIsOn()
    }

    /** Load a known legal board to test edges without relying on random pieces. */
    private fun loadFixture(
        shapeIds: List<Int>,
        occupied: Set<Int> = emptySet(),
        score: Int = 0,
    ) {
        val state = GameState(
            board = List(64) { if (it in occupied) 3 else 0 },
            tray = shapeIds.map { GameEngine.pieceFromId(it) },
            score = score,
        )
        compose.activityRule.scenario.onActivity {
            it.getSharedPreferences("gridblast", Context.MODE_PRIVATE)
                .edit().putString("session_v1", GameStateCodec.encode(state)).commit()
        }
        compose.activityRule.scenario.recreate()
        compose.waitForIdle()
    }

    @Test
    fun undoRestoresBoardAndTrayWithoutErasingBestScore() {
        loadFixture(listOf(0, 9, 1))
        compose.onNodeWithTag("undo-button").assertIsNotEnabled()
        compose.onNodeWithTag("tray-slot-0").performClick()
        compose.onNodeWithTag("board-cell-0-0").performClick()
        compose.onNodeWithTag("score-value").assertTextEquals("1")
        compose.onNodeWithTag("undo-button").assertIsEnabled().performClick()
        compose.onNodeWithTag("score-value").assertTextEquals("0")
        compose.onNodeWithTag("best-score-value").assertTextEquals("1")
        compose.onNodeWithTag("undo-button").assertIsNotEnabled()
        compose.onNodeWithTag("tray-slot-0")
            .assertContentDescriptionEquals("Select shape 1, 1 blocks. Shape: 1 row by 1 column; row 1: column 1. Tap to select or drag onto the board")
        compose.onNodeWithTag("tray-slot-0").performClick()
        compose.onNodeWithTag("board-cell-1-1").assertIsEnabled().performClick()
        compose.onNodeWithTag("score-value").assertTextEquals("1")
        compose.onNodeWithTag("undo-button").assertIsEnabled()
    }

    @Test
    fun savedUndoSurvivesActivityRecreation() {
        loadFixture(listOf(0, 9, 1))
        compose.onNodeWithTag("tray-slot-0").performClick()
        compose.onNodeWithTag("board-cell-0-0").performClick()
        compose.onNodeWithTag("undo-button").assertIsEnabled()
        compose.activityRule.scenario.recreate()
        compose.waitForIdle()
        compose.onNodeWithTag("score-value").assertTextEquals("1")
        compose.onNodeWithTag("undo-button").assertIsEnabled().performClick()
        compose.onNodeWithTag("score-value").assertTextEquals("0")
        compose.activityRule.scenario.recreate()
        compose.waitForIdle()
        compose.onNodeWithTag("undo-button").assertIsNotEnabled()
        compose.onNodeWithTag("score-value").assertTextEquals("0")
    }

    @Test
    fun movingAppToBackgroundAndForegroundPreservesSavedTurn() {
        // Explicit lifecycle transitions mimic an Android user switching apps,
        // without claiming to simulate a killed OS process or physical device.
        loadFixture(listOf(0, 9, 1))
        compose.onNodeWithTag("tray-slot-0").performClick()
        compose.onNodeWithTag("board-cell-0-0").performClick()
        compose.onNodeWithTag("score-value").assertTextEquals("1")
        compose.onNodeWithTag("undo-button").assertIsEnabled()

        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitForIdle()

        compose.onNodeWithTag("score-value").assertTextEquals("1")
        compose.onNodeWithTag("tray-slot-0")
            .assertContentDescriptionEquals("Empty shape slot")
        compose.onNodeWithTag("undo-button").assertIsEnabled().performClick()
        compose.onNodeWithTag("score-value").assertTextEquals("0")
    }

    @Test
    fun undoIsAvailableFromGameOverDialog() {
        val blocked = (0 until 64).filter { (it / 8 + it % 8) % 2 != 0 }.toSet()
        // Square 2x2 cannot fit; after the final single-cell move, game ends.
        val state = GameState(
            board = List(64) { if (it in blocked) 3 else 0 },
            tray = listOf(
                GameEngine.pieceFromId(0), GameEngine.pieceFromId(9), null,
            ),
        )
        compose.activityRule.scenario.onActivity {
            it.getSharedPreferences("gridblast", Context.MODE_PRIVATE)
                .edit().putString("session_v1", GameStateCodec.encode(state))
                .remove("history_v1").commit()
        }
        compose.activityRule.scenario.recreate()
        compose.waitForIdle()
        compose.onNodeWithTag("tray-slot-0").performClick()
        compose.onNodeWithTag("board-cell-0-0").performClick()
        compose.onNodeWithText("No more moves").assertExists()
        compose.onNodeWithTag("undo-gameover-button").performClick()
        compose.onNodeWithTag("score-value").assertTextEquals("0")
        compose.onNodeWithTag("undo-button").assertIsNotEnabled()
        compose.onNodeWithTag("tray-slot-0")
            .assertContentDescriptionEquals("Select shape 1, 1 blocks. Shape: 1 row by 1 column; row 1: column 1. Tap to select or drag onto the board")
    }

    @Test
    fun headerAndBoardControlsStayOnScreen() {
        val root = compose.onRoot().getUnclippedBoundsInRoot()
        val title = compose.onNodeWithTag("game-title").getUnclippedBoundsInRoot()
        val options = compose.onNodeWithTag("options-button").getUnclippedBoundsInRoot()
        val newGame = compose.onNodeWithTag("new-game-button").getUnclippedBoundsInRoot()
        val hint = compose.onNodeWithTag("hint-button").getUnclippedBoundsInRoot()
        val undo = compose.onNodeWithTag("undo-button").getUnclippedBoundsInRoot()
        val status = compose.onNodeWithTag("status-message").getUnclippedBoundsInRoot()
        val board = compose.onNodeWithTag("game-board").getUnclippedBoundsInRoot()
        val scorePanel = compose.onNodeWithTag("score-panel").getUnclippedBoundsInRoot()
        val bestPanel = compose.onNodeWithTag("best-panel").getUnclippedBoundsInRoot()
        val tray = compose.onNodeWithTag("tray-slot-2").getUnclippedBoundsInRoot()
        assertTrue("title and options cannot overlap", title.right <= options.left)
        assertTrue("options and new game cannot overlap", options.right <= newGame.left)
        assertTrue("toolbar must fit on screen", newGame.right <= root.right)
        assertTrue("status and undo cannot overlap", status.right <= undo.left)
        assertTrue("undo and hint cannot overlap", undo.right <= hint.left)
        assertTrue("hint must fit on screen", hint.right <= root.right)
        assertTrue("board must fit in viewport", board.left >= root.left && board.right <= root.right)
        assertTrue("score panel and board need at least 8dp separation", board.top - scorePanel.bottom >= 8.dp)
        assertTrue("best panel and board need at least 8dp separation", board.top - bestPanel.bottom >= 8.dp)
        assertTrue("board must remain usable with enlarged text", board.bottom - board.top >= 160.dp)
        assertTrue("tray must fit in viewport", tray.right <= root.right && tray.bottom <= root.bottom)
    }

    @Test
    fun shortPhoneLayoutKeepsFullSizeTrayAndAccessibleControls() {
        loadFixture(listOf(8, 4, 0)) // five-block vertical and horizontal shapes
        val config = compose.activity.resources.configuration
        val shortPhone = config.screenHeightDp < 680 && config.screenWidthDp < 600
        val tray = compose.onNodeWithTag("tray-slot-0").getUnclippedBoundsInRoot()
        val expectedHeight = if (shortPhone) 96.dp else 104.dp
        assertTrue("tray must retain full piece preview and touch area",
            tray.bottom - tray.top >= expectedHeight - 1.dp)
        for (tag in listOf("options-button", "new-game-button", "undo-button", "hint-button")) {
            val bounds = compose.onNodeWithTag(tag).getUnclippedBoundsInRoot()
            assertTrue("$tag must retain a 48dp touch height", bounds.bottom - bounds.top >= 47.dp)
        }
        val board = compose.onNodeWithTag("game-board").getUnclippedBoundsInRoot()
        val score = compose.onNodeWithTag("score-panel").getUnclippedBoundsInRoot()
        assertTrue("score and board must retain breathing room", board.top - score.bottom >= 8.dp)
        compose.onNodeWithTag("tray-slot-0").performClick()
        compose.onNodeWithTag("board-cell-3-7").performClick()
        compose.onNodeWithTag("score-value").assertTextEquals("5")
        compose.onNodeWithTag("undo-button").performClick()
        compose.onNodeWithTag("score-value").assertTextEquals("0")
    }

    @Test
    fun paintedCellGuttersStillAcceptTapsOnSmallScreens() {
        // The short 360x640 / 1.3x-font emulator can render a ~200dp board.
        // Visual tile spacing must NOT shrink the actual row/column hitboxes.
        loadFixture(listOf(0, 9, 1))
        compose.onNodeWithTag("tray-slot-0").performClick()

        val first = compose.onNodeWithTag("board-cell-0-0").getUnclippedBoundsInRoot()
        val next = compose.onNodeWithTag("board-cell-0-1").getUnclippedBoundsInRoot()
        val below = compose.onNodeWithTag("board-cell-1-0").getUnclippedBoundsInRoot()
        assertTrue("horizontal tap targets must meet across tile gutters",
            first.right >= next.left - 1.dp && first.right <= next.left + 1.dp)
        assertTrue("vertical tap targets must meet across tile gutters",
            first.bottom >= below.top - 1.dp && first.bottom <= below.top + 1.dp)

        // Touch right inside an outer corner, outside the painted tile.
        // Before the fix, padding was outside clickable and this missed.
        compose.onNodeWithTag("board-cell-0-0").performTouchInput {
            click(Offset(1f, 1f))
        }
        compose.onNodeWithTag("score-value").assertTextEquals("1")
        compose.onNodeWithTag("board-cell-0-0")
            .assertContentDescriptionEquals("Row 1, column 1: occupied")

        compose.onNodeWithTag("undo-button").assertIsEnabled().performClick()
        compose.onNodeWithTag("tray-slot-0").performClick()
        // A different row/column must also respond in its visual gutter.
        compose.onNodeWithTag("board-cell-1-1").performTouchInput {
            click(Offset(1f, 1f))
        }
        compose.onNodeWithTag("score-value").assertTextEquals("1")
        compose.onNodeWithTag("board-cell-1-1")
            .assertContentDescriptionEquals("Row 2, column 2: occupied")
    }

    @Test
    fun optionsAndHelpRemainUsableWithEnlargedSystemText() {
        // The full emulator matrix runs this, including the 1.4x font profile.
        compose.onNodeWithTag("options-button").assertIsDisplayed().performClick()
        compose.onNodeWithTag("how-to-play-button").assertIsDisplayed().performClick()
        compose.onNodeWithText("How to play").assertIsDisplayed()
        compose.onNodeWithTag("how-to-play-back-button").assertIsDisplayed().performClick()
        compose.onNodeWithTag("options-done-button").assertIsDisplayed().performClick()
        compose.onNodeWithTag("game-board").assertIsDisplayed()
        compose.onNodeWithTag("tray-slot-2").assertIsDisplayed()
    }

    @Test
    fun maximumScoreIsFullyShownOnNarrowScreensAndRemainsPlayable() {
        loadFixture(listOf(0, 9, 1), score = Int.MAX_VALUE)
        val fullScore = Int.MAX_VALUE.toString()
        compose.onNodeWithTag("score-value").assertTextEquals(fullScore)
        compose.onNodeWithTag("best-score-value").assertTextEquals(fullScore)

        val scoreBox = compose.onNodeWithTag("score-value").getUnclippedBoundsInRoot()
        val bestBox = compose.onNodeWithTag("best-score-value").getUnclippedBoundsInRoot()
        val root = compose.onRoot().getUnclippedBoundsInRoot()
        assertTrue("score must stay inside the viewport", scoreBox.left >= root.left)
        assertTrue("best must stay inside the viewport", bestBox.right <= root.right)
        assertTrue("score and best cannot overlap", scoreBox.right <= bestBox.left)
        // A single line can be taller than 40dp at 200% Android font scale.
        // Verify the actual rendering, including clipping, rather than its height.
        for (tag in listOf("score-value", "best-score-value")) {
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNodeWithTag(tag)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.single()
            assertEquals("$tag must render exactly one line", 1, layout.lineCount)
            assertTrue("$tag must display every digit without overflow", !layout.hasVisualOverflow)
        }

        // The scoreboard saturates without blocking new placements or Undo.
        compose.onNodeWithTag("tray-slot-0").performClick()
        compose.onNodeWithTag("board-cell-0-0").performClick()
        compose.onNodeWithTag("score-value").assertTextEquals(fullScore)
        // The status must report actual earned points, not an impossible +1.
        compose.onNodeWithTag("status-message").assertTextEquals(
            "SHAPE PLACED  •  +0",
        )
        compose.onNodeWithTag("undo-button").assertIsEnabled().performClick()
        compose.onNodeWithTag("score-value").assertTextEquals(fullScore)
    }

    @Test
    fun regularPlacementsShowActualPointsAndUndoAnnouncesRestoration() {
        loadFixture(listOf(0, 9, 1))
        compose.onNodeWithTag("tray-slot-0").performClick()
        compose.onNodeWithTag("board-cell-0-0").performClick()
        compose.onNodeWithTag("score-value").assertTextEquals("1")
        compose.onNodeWithTag("status-message").assertTextEquals(
            "SHAPE PLACED  •  +1",
        )

        // A second successful move must replace, not retain, the earlier score.
        compose.onNodeWithTag("tray-slot-1").performClick()
        compose.onNodeWithTag("board-cell-2-2").performClick()
        compose.onNodeWithTag("score-value").assertTextEquals("5")
        compose.onNodeWithTag("status-message").assertTextEquals(
            "SHAPE PLACED  •  +4",
        )

        compose.onNodeWithTag("undo-button").performClick()
        compose.onNodeWithTag("score-value").assertTextEquals("1")
        compose.onNodeWithTag("status-message").assertTextEquals(
            "Move undone. Board and tray restored.",
        )
    }

    @Test
    fun selectingNextShapeImmediatelyReplacesPreviousMoveFeedback() {
        loadFixture(listOf(0, 9, 1))
        compose.onNodeWithTag("tray-slot-0").performClick()
        compose.onNodeWithTag("board-cell-0-0").performClick()
        compose.onNodeWithTag("status-message").assertTextEquals("SHAPE PLACED  •  +1")
        // Select a new piece without waiting for the placement timer.
        compose.onNodeWithTag("tray-slot-1").performClick()
        compose.onNodeWithTag("status-message").assertTextEquals(
            "Tap an outlined cell to place, or drag your shape",
        )
        compose.onNodeWithTag("board-cell-0-0").assertIsNotEnabled()
        compose.onNodeWithTag("board-cell-2-2").assertIsEnabled().performClick()
        compose.onNodeWithTag("score-value").assertTextEquals("5")
        compose.onNodeWithTag("status-message").assertTextEquals("SHAPE PLACED  •  +4")
        compose.onNodeWithTag("undo-button").performClick()
        compose.onNodeWithTag("score-value").assertTextEquals("1")
    }

    @Test
    fun lastTrayPieceAnnouncesRefillWithoutGrantingBonusPoints() {
        // The remaining single-cell piece is the last piece in the tray.
        // -1 maps to null; the save codec maintains three tray slots.
        loadFixture(listOf(0, -1, -1))
        compose.onNodeWithTag("tray-slot-0").performClick()
        compose.onNodeWithTag("board-cell-0-0").performClick()
        compose.onNodeWithTag("score-value").assertTextEquals("1")
        compose.onNodeWithTag("status-message").assertTextEquals(
            "NEW SHAPES READY  •  +1",
        )
        for (slot in 0..2) {
            assertTrue(
                "Refill must provide a new piece in tray slot $slot",
                compose.onNodeWithTag("tray-slot-$slot")
                    .fetchSemanticsNode().config[SemanticsProperties.ContentDescription]
                    .none { it == "Empty shape slot" },
            )
        }
        compose.onNodeWithTag("undo-button").performClick()
        compose.onNodeWithTag("score-value").assertTextEquals("0")
        compose.onNodeWithTag("status-message").assertTextEquals(
            "Move undone. Board and tray restored.",
        )
    }

    @Test
    fun lineClearFeedbackKeepsActualScoreAndUndoResetsAnnouncement() {
        loadFixture(listOf(0, 9, 1), occupied = (0..6).toSet())
        compose.onNodeWithTag("tray-slot-0").performClick()
        compose.onNodeWithTag("board-cell-0-7").performClick()
        compose.onNodeWithTag("score-value").assertTextEquals("81")
        compose.onNodeWithTag("status-message").assertTextEquals(
            "1 LINE CLEARED  •  +81",
        )
        compose.onNodeWithTag("undo-button").performClick()
        compose.onNodeWithTag("score-value").assertTextEquals("0")
        compose.onNodeWithTag("status-message").assertTextEquals(
            "Move undone. Board and tray restored.",
        )
    }

    @Test
    fun selectedPieceOutlinesOnlyLegalTapAnchorsAndClearsAfterPlacement() {
        // The square fits at (0,0), but not at (1,1), which overlaps a block.
        loadFixture(listOf(9, 0, 1), occupied = setOf(2 * 8 + 2))
        val legal = compose.onNodeWithTag("board-cell-0-0")
        val blocked = compose.onNodeWithTag("board-cell-1-1")
        assertNull(legal.fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription))
        compose.onNodeWithTag("tray-slot-0").performClick()
        compose.onNodeWithTag("status-message").assertTextEquals(
            "Tap an outlined square to place",
        )
        legal.assertIsEnabled().assertContentDescriptionEquals(
            "Row 1, column 1: place selected shape",
        )
        assertEquals(
            "Outlined legal placement target",
            legal.fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription),
        )
        blocked.assertIsNotEnabled().assertContentDescriptionEquals(
            "Row 2, column 2: shape does not fit",
        )
        assertNull(blocked.fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription))
        // Deselecting must remove all tap-placement outlines without moving.
        compose.onNodeWithTag("tray-slot-0").performClick()
        legal.assertIsNotEnabled()
        assertNull(legal.fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription))
        compose.onNodeWithTag("tray-slot-0").performClick()
        legal.performClick()
        compose.onNodeWithTag("score-value").assertTextEquals("4")
        assertNull(legal.fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription))
    }

    @Test
    fun selectingPieceHighlightsLineClearingTargetsWithoutPreviewingOtherCells() {
        // One gap in the first row: this tap clears a full row; a legal
        // tap elsewhere scores just one point.
        loadFixture(listOf(0, 9, 1), occupied = (0..6).toSet())
        compose.onNodeWithTag("tray-slot-0").performClick()
        val clearing = compose.onNodeWithTag("board-cell-0-7")
        val ordinary = compose.onNodeWithTag("board-cell-1-0")
        clearing.assertIsEnabled().assertContentDescriptionEquals(
            "Row 1, column 8: place selected shape and clear 1 line for 81 points",
        )
        assertEquals(
            "Gold outlined line-clear target",
            clearing.fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription),
        )
        ordinary.assertIsEnabled().assertContentDescriptionEquals(
            "Row 2, column 1: place selected shape",
        )
        assertEquals(
            "Outlined legal placement target",
            ordinary.fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription),
        )
        // Choosing the ordinary anchor must never score the predicted row clear.
        ordinary.performClick()
        compose.onNodeWithTag("score-value").assertTextEquals("1")
        compose.onNodeWithTag("board-cell-0-0").assertContentDescriptionEquals(
            "Row 1, column 1: occupied",
        )
    }

    @Test
    fun selectedUnplayableShapeShowsGuidanceAndAllowsSwitchingPieces() {
        // Checkerboard has gaps for a 1-cell piece, but nowhere for a 2x2.
        val occupied = (0 until 64).filter { index ->
            ((index / 8) + (index % 8)) % 2 == 1
        }.toSet()
        loadFixture(listOf(9, 0, 0), occupied = occupied)
        compose.onNodeWithTag("tray-slot-0").performClick()
        compose.onNodeWithTag("status-message").assertTextEquals(
            "That shape has no open space. Choose another or press HINT",
        )
        compose.onNodeWithTag("board-cell-0-0").assertIsNotEnabled()
        compose.onNodeWithTag("tray-slot-1").performClick()
        compose.onNodeWithTag("status-message").assertTextEquals(
            "Tap an outlined square to place",
        )
        compose.onNodeWithTag("board-cell-0-0").assertIsEnabled().performClick()
        compose.onNodeWithTag("score-value").assertTextEquals("1")
    }

    @Test
    fun suggestedMoveRequiresSeparatePlaceConfirmation() {
        loadFixture(listOf(0, 11, 1), occupied = (0..6).toSet())
        compose.onNodeWithTag("hint-button").performClick()
        compose.onNodeWithTag("place-hint-button")
            .assertContentDescriptionEquals(
                "Place suggested shape 1 at row 1, column 8 for 81 points",
            )
        compose.onNodeWithTag("score-value").assertTextEquals("0")
        compose.onNodeWithTag("undo-button").assertIsNotEnabled()
        compose.onNodeWithTag("place-hint-button").performClick()
        compose.onNodeWithTag("score-value").assertTextEquals("81")
        compose.onNodeWithTag("undo-button").assertIsEnabled()
        compose.onNodeWithTag("hint-button").assertExists()
        compose.onNodeWithTag("tray-slot-0")
            .assertContentDescriptionEquals("Empty shape slot")
    }

    @Test
    fun manuallySelectingPieceCancelsSuggestedPlaceAction() {
        loadFixture(listOf(0, 11, 1), occupied = (0..6).toSet())
        compose.onNodeWithTag("hint-button").performClick()
        compose.onNodeWithTag("place-hint-button").assertExists()
        compose.onNodeWithTag("tray-slot-1").performClick()
        compose.onNodeWithTag("hint-button").assertExists()
        compose.onNodeWithTag("place-hint-button").assertDoesNotExist()
        compose.onNodeWithTag("score-value").assertTextEquals("0")
    }

    @Test
    fun suggestedPlacementDoesNotPersistAcrossRestart() {
        loadFixture(listOf(0, 11, 1), occupied = (0..6).toSet())
        compose.onNodeWithTag("hint-button").performClick()
        compose.onNodeWithTag("place-hint-button").assertExists()
        compose.activityRule.scenario.recreate()
        compose.waitForIdle()
        compose.onNodeWithTag("place-hint-button").assertDoesNotExist()
        compose.onNodeWithTag("hint-button").assertContentDescriptionEquals(
            "Suggest a free legal move",
        )
        compose.onNodeWithTag("score-value").assertTextEquals("0")
    }

    @Test
    fun hintSuggestsRowClearWithoutSpendingPointsOrMovingPiece() {
        loadFixture(listOf(0, 11, 1), occupied = (0..6).toSet())
        compose.onNodeWithTag("hint-button").performClick()
        compose.onNodeWithTag("status-message")
            .assertTextEquals("HINT: row 1, column 8 (+81)")
        compose.onNodeWithTag("score-value").assertTextEquals("0")
        compose.onNodeWithTag("board-cell-0-7").assertIsEnabled().performClick()
        compose.onNodeWithTag("score-value").assertTextEquals("81")
        compose.onNodeWithTag("tray-slot-0")
            .assertContentDescriptionEquals("Empty shape slot")
    }

    @Test
    fun hintedLineClearPreviewsTheCellsAndAccessiblePlacement() {
        loadFixture(listOf(0, 11, 1), occupied = (0..6).toSet())
        compose.onNodeWithTag("hint-button").performClick()
        // A hinted row clear highlights both the existing cells and the final
        // placement. The descriptions help screen-reader players anticipate it.
        compose.onNodeWithTag("board-cell-0-0").assertContentDescriptionEquals(
            "Row 1, column 1: will clear if preview is confirmed",
        )
        compose.onNodeWithTag("board-cell-0-7").assertContentDescriptionEquals(
            "Row 1, column 8: place selected shape and clear completed lines",
        )
        compose.onNodeWithTag("score-value").assertTextEquals("0")
        compose.onNodeWithTag("place-hint-button").performClick()
        compose.onNodeWithTag("score-value").assertTextEquals("81")
        compose.onNodeWithTag("board-cell-0-0").assertContentDescriptionEquals(
            "Row 1, column 1: empty",
        )
    }

    @Test
    fun previewNeverPromisesClearWhenDifferentLegalAnchorIsTapped() {
        // The elbow at (0,0) completes row 2, while the same piece at
        // (1,1) is legal but does NOT clear that row. The cell at (1,1)
        // is highlighted by the hint and must not promise a clear on tap.
        loadFixture(
            listOf(12, 11, 8),
            occupied = (2..7).map { 8 + it }.toSet(),
        )
        compose.onNodeWithTag("hint-button").performClick()
        compose.onNodeWithTag("status-message")
            .assertTextEquals("HINT: row 1, column 1 (+83)")
        compose.onNodeWithTag("board-cell-1-1").assertIsEnabled()
            .assertContentDescriptionEquals(
                "Row 2, column 2: place selected shape",
            )
        compose.onNodeWithTag("score-value").assertTextEquals("0")
        compose.onNodeWithTag("board-cell-1-1").performClick()
        compose.onNodeWithTag("score-value").assertTextEquals("3")
        // Confirm that the mistaken previewed line was NOT cleared.
        compose.onNodeWithTag("board-cell-1-2").assertContentDescriptionEquals(
            "Row 2, column 3: occupied",
        )
    }

    @Test
    fun hintDoesNotPersistOrAlterBoardWhenActivityRestarts() {
        loadFixture(listOf(0, 11, 1), occupied = (0..6).toSet())
        compose.onNodeWithTag("hint-button").performClick()
        compose.onNodeWithTag("status-message")
            .assertTextEquals("HINT: row 1, column 8 (+81)")
        compose.activityRule.scenario.recreate()
        compose.waitForIdle()
        compose.onNodeWithTag("score-value").assertTextEquals("0")
        compose.onNodeWithTag("board-cell-0-7").assertIsNotEnabled()
        compose.onNodeWithTag("tray-slot-0").performClick()
        compose.onNodeWithTag("board-cell-0-7").assertIsEnabled().performClick()
        compose.onNodeWithTag("score-value").assertTextEquals("81")
    }

    @Test
    fun oversizedPieceRejectsBottomRightButFitsAtFiveFive() {
        loadFixture(listOf(11, 0, 1)) // Shape 11 is a full 3x3 square.
        compose.onNodeWithTag("tray-slot-0").performClick()
        compose.onNodeWithTag("board-cell-7-7").assertIsNotEnabled()
        compose.onNodeWithTag("score-value").assertTextEquals("0")
        compose.onNodeWithTag("board-cell-5-5").assertIsEnabled().performClick()
        compose.onNodeWithTag("tray-slot-0")
            .assertContentDescriptionEquals("Empty shape slot")
        compose.onNodeWithTag("score-value").assertTextEquals("9")
    }

    @Test
    fun occupiedCellRejectsPlacementWithoutConsumingThePiece() {
        loadFixture(listOf(0, 1, 11), occupied = setOf(0))
        compose.onNodeWithTag("tray-slot-0").performClick()
        compose.onNodeWithTag("board-cell-0-0").assertIsNotEnabled()
        compose.onNodeWithTag("score-value").assertTextEquals("0")
        compose.onNodeWithTag("board-cell-0-1").assertIsEnabled().performClick()
        compose.onNodeWithTag("tray-slot-0")
            .assertContentDescriptionEquals("Empty shape slot")
        compose.onNodeWithTag("score-value").assertTextEquals("1")
    }

    @Test
    fun tappingPieceAndBoardPersistsAfterActivityRecreation() {
        compose.onNodeWithTag("score-value").assertTextEquals("0")
        compose.onNodeWithTag("tray-slot-0").performClick()
        compose.onNodeWithTag("board-cell-0-0").performClick()
        compose.onNodeWithTag("tray-slot-0")
            .assertContentDescriptionEquals("Empty shape slot")

        val score = compose.activity.getSharedPreferences("gridblast", Context.MODE_PRIVATE)
            .getInt("best_score", 0)
        assertTrue(score > 0)
        compose.onNodeWithTag("score-value").assertTextEquals(score.toString())

        compose.activityRule.scenario.recreate()
        compose.waitForIdle()
        compose.onNodeWithTag("score-value").assertTextEquals(score.toString())
        compose.onNodeWithTag("tray-slot-0")
            .assertContentDescriptionEquals("Empty shape slot")
    }

    @Test
    fun gameplayNeedsNoInternetPermission() {
        val permission = compose.activity.packageManager.checkPermission(
            android.Manifest.permission.INTERNET,
            compose.activity.packageName,
        )
        assertEquals(PackageManager.PERMISSION_DENIED, permission)
        loadFixture(listOf(0, 9, 1))
        compose.onNodeWithTag("tray-slot-0").performClick()
        compose.onNodeWithTag("board-cell-0-0").performClick()
        compose.onNodeWithTag("score-value").assertTextEquals("1")
        compose.onNodeWithTag("undo-button").assertIsEnabled()
    }

    @Test
    fun offlineHowToPlayGuideKeepsCurrentRoundAndUndo() {
        loadFixture(listOf(0, 9, 1))
        compose.onNodeWithTag("tray-slot-0").performClick()
        compose.onNodeWithTag("board-cell-0-0").performClick()
        compose.onNodeWithTag("score-value").assertTextEquals("1")
        compose.onNodeWithTag("undo-button").assertIsEnabled()

        compose.onNodeWithTag("options-button").performClick()
        compose.onNodeWithTag("how-to-play-button").performClick()
        compose.onNodeWithText("How to play").assertExists()
        compose.onNodeWithText("Fill rows or columns").assertExists()
        compose.onNodeWithText("Hint and Undo").assertExists()
        compose.onNodeWithTag("how-to-play-back-button").performClick()
        compose.onNodeWithTag("sound-switch").assertExists()
        compose.onNodeWithTag("privacy-button").performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithText("Privacy policy").assertExists()
        compose.onNodeWithTag("privacy-back-button").performClick()
        compose.onNodeWithTag("options-done-button").performClick()

        compose.onNodeWithTag("score-value").assertTextEquals("1")
        compose.onNodeWithTag("undo-button").assertIsEnabled().performClick()
        compose.onNodeWithTag("score-value").assertTextEquals("0")
    }

    @Test
    fun privacyPolicyIsReadableOfflineFromOptions() {
        compose.onNodeWithTag("options-button").performClick()
        compose.onNodeWithTag("privacy-button").performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithText("GridBlast privacy policy — ProhibitedTV").assertExists()
        compose.onNodeWithText(
            "GridBlast does not collect, transmit, share or sell personal information. There are no ads, analytics, trackers, accounts or network access.",
        ).assertExists()
        compose.onNodeWithTag("privacy-back-button").performClick()
        compose.onNodeWithTag("sound-switch").assertExists()
        compose.onNodeWithTag("options-done-button").performClick()
        compose.onNodeWithTag("options-button").assertExists()
    }

    @Test
    fun soundPreferenceDefaultsOffAndSurvivesRecreation() {
        compose.onNodeWithTag("options-button").performClick()
        compose.onNodeWithTag("sound-switch").assertIsOff().performClick()
        compose.onNodeWithTag("sound-switch").assertIsOn()
        compose.onNodeWithTag("motion-switch").assertIsOn().performClick()
        compose.onNodeWithTag("motion-switch").assertIsOff()
        compose.activityRule.scenario.recreate()
        compose.waitForIdle()
        compose.onNodeWithTag("options-button").performClick()
        compose.onNodeWithTag("sound-switch").assertIsOn()
        compose.onNodeWithTag("motion-switch").assertIsOff()
    }

    @Test
    fun restartRequiresConfirmationAfterScoring() {
        compose.onNodeWithTag("tray-slot-0").performClick()
        compose.onNodeWithTag("board-cell-0-0").performClick()
        compose.onNodeWithTag("new-game-button").performClick()
        compose.onNodeWithText("This clears your board, current score, and Undo. Your best score stays.").assertIsDisplayed()
        compose.onNodeWithTag("cancel-restart").performClick()
        compose.onNodeWithTag("undo-button").assertIsEnabled()
        val score = compose.activity.getSharedPreferences("gridblast", Context.MODE_PRIVATE)
            .getInt("best_score", 0)
        compose.onNodeWithTag("score-value").assertTextEquals(score.toString())
        compose.onNodeWithTag("new-game-button").performClick()
        compose.onNodeWithTag("confirm-restart").performClick()
        compose.onNodeWithTag("score-value").assertTextEquals("0")
        compose.onNodeWithTag("best-score-value").assertTextEquals(score.toString())
        compose.onNodeWithTag("status-message").assertTextEquals("New game started. Best score kept.")
    }

    @Test
    fun invalidDropKeepsShapeAndExplainsWhatHappened() {
        loadFixture(listOf(0, 9, 1))
        // Swipe within the tray itself: the lifted preview never reaches the board.
        compose.onNodeWithTag("tray-slot-0").performTouchInput {
            swipe(
                start = center,
                end = Offset(center.x, center.y * 1.9f),
                durationMillis = 700,
            )
        }
        compose.waitForIdle()
        compose.onNodeWithTag("status-message").assertTextEquals(
            "That shape won't fit there. Try another spot.",
        )
        compose.onNodeWithTag("score-value").assertTextEquals("0")
        compose.onNodeWithTag("undo-button").assertIsNotEnabled()
        compose.onNodeWithTag("tray-slot-0").assertContentDescriptionEquals(
            "Selected shape 1, 1 blocks. Shape: 1 row by 1 column; row 1: column 1. Tap an available board cell to place.",
        )
        compose.onNodeWithTag("board-cell-0-0").performClick()
        compose.onNodeWithTag("score-value").assertTextEquals("1")
        compose.onNodeWithTag("tray-slot-0").assertContentDescriptionEquals(
            "Empty shape slot",
        )
    }

    @Test
    fun trayAnnouncesMirroredShapesDifferentlyForTalkBack() {
        loadFixture(listOf(12, 13, 11))
        compose.onNodeWithTag("tray-slot-0").assertContentDescriptionEquals(
            "Select shape 1, 3 blocks. Shape: 2 rows by 2 columns; " +
                "row 1: column 1; row 2: columns 1, 2. Tap to select or drag onto the board",
        )
        compose.onNodeWithTag("tray-slot-1").assertContentDescriptionEquals(
            "Select shape 2, 3 blocks. Shape: 2 rows by 2 columns; " +
                "row 1: column 2; row 2: columns 1, 2. Tap to select or drag onto the board",
        )
        compose.onNodeWithTag("tray-slot-0").performClick()
        compose.onNodeWithTag("tray-slot-0").assertContentDescriptionEquals(
            "Selected shape 1, 3 blocks. Shape: 2 rows by 2 columns; " +
                "row 1: column 1; row 2: columns 1, 2. Tap an available board cell to place.",
        )
    }

    @Test
    fun draggingCenteredPiecePlacesItOnBoard() {
        val trayBounds = compose.onNodeWithTag("tray-slot-0").getUnclippedBoundsInRoot()
        val boardBounds = compose.onNodeWithTag("game-board").getUnclippedBoundsInRoot()
        val targetX = with(compose.density) {
            ((boardBounds.left + boardBounds.right) / 2 - trayBounds.left).toPx()
        }
        val targetY = with(compose.density) {
            ((boardBounds.top + boardBounds.bottom) / 2 + 56.dp - trayBounds.top).toPx()
        }
        compose.onNodeWithTag("tray-slot-0").performTouchInput {
            swipe(start = center, end = Offset(targetX, targetY), durationMillis = 900)
        }
        compose.waitForIdle()
        compose.onNodeWithTag("tray-slot-0")
            .assertContentDescriptionEquals("Empty shape slot")
        val score = compose.activity.getSharedPreferences("gridblast", Context.MODE_PRIVATE)
            .getInt("best_score", 0)
        assertTrue(score > 0)
    }
}
