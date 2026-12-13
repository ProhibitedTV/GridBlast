package tv.prohibited.gridblast.ui

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.heading
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import tv.prohibited.gridblast.game.Cell
import tv.prohibited.gridblast.game.DragPlacement
import tv.prohibited.gridblast.game.GameEngine
import tv.prohibited.gridblast.game.GameHistory
import tv.prohibited.gridblast.game.GameHistoryCodec
import tv.prohibited.gridblast.game.GameState
import tv.prohibited.gridblast.game.GameStateCodec
import tv.prohibited.gridblast.game.MoveHint
import tv.prohibited.gridblast.game.Piece
import tv.prohibited.gridblast.game.spokenGeometry

private val backgroundColor = Color(0xFF10172A)
private val panelColor = Color(0xFF202A44)
private val emptyCellColor = Color(0xFF303D5A)
private val highlightColor = Color(0xFF7CE0E2)
private val scoringAnchorColor = Color(0xFFFFD56B)
private val invalidColor = Color(0xFFED687A)
private val shapeColors = listOf(
    Color(0xFF000000),
    Color(0xFF64B5F6),
    Color(0xFFFFBE6B),
    Color(0xFFAFA1FF),
    Color(0xFFFF7F9D),
    Color(0xFF74E0B9),
    Color(0xFFFFDA74),
)

private fun pieceColor(id: Int): Color = shapeColors.getOrElse(id) { highlightColor }
private data class ActiveDrag(val slot: Int, val point: Offset)

// The 88dp floating ghost is drawn 100dp above the finger, so its center
// (the placement reference) sits 56dp above the touch point.
private val liftOffset = 56.dp
private val boardPadding = 4.dp

@Composable
fun GridBlastApp() {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    // Reclaim decorative space on short phones without shrinking text, tile
    // previews, or toolbar touch targets. Leave larger displays unchanged.
    val shortPhone = configuration.screenHeightDp < 680 && configuration.screenWidthDp < 600
    val preferences = remember(context) {
        context.getSharedPreferences("gridblast", Context.MODE_PRIVATE)
    }
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val liftPx = with(density) { liftOffset.toPx() }
    val insetPx = with(density) { boardPadding.toPx() }
    val sounds = remember(context) { GameSounds(context.applicationContext) }
    DisposableEffect(sounds) {
        onDispose { sounds.release() }
    }
    // History and the current board are saved as one atomic preference value.
    // Legacy alpha installs continue to load their existing session_v1 snapshot.
    val savedHistory = remember(preferences) {
        GameHistoryCodec.decode(preferences.getString("history_v1", null))
            ?: GameStateCodec.decode(preferences.getString("session_v1", null))?.let { GameHistory(it) }
    }
    var history by remember(preferences) { mutableStateOf(savedHistory ?: GameHistory.newGame()) }
    var hasSavedGame by remember(preferences) { mutableStateOf(savedHistory != null) }
    var playing by rememberSaveable { mutableStateOf(false) }
    val game = history.current
    var bestScore by remember(preferences) {
        mutableIntStateOf(maxOf(game.score, preferences.getInt("best_score", 0)))
    }
    var selectedSlot by remember { mutableIntStateOf(-1) }
    var suggestedMove by remember { mutableStateOf<MoveHint?>(null) }
    var activeDrag by remember { mutableStateOf<ActiveDrag?>(null) }
    var boardBounds by remember { mutableStateOf(Rect.Zero) }
    var rootPosition by remember { mutableStateOf(Offset.Zero) }
    var confirmRestart by remember { mutableStateOf(false) }
    var menuEntry by remember { mutableStateOf<GridBlastMenuEntry?>(null) }
    var hapticsEnabled by remember(preferences) {
        mutableStateOf(preferences.getBoolean("haptics_enabled", true))
    }
    var soundEnabled by remember(preferences) {
        mutableStateOf(preferences.getBoolean("sound_enabled", false))
    }
    var motionEnabled by remember(preferences) {
        mutableStateOf(preferences.getBoolean("motion_enabled", true))
    }
    var flashCells by remember { mutableStateOf<Set<Int>>(emptySet()) }
    // Transient turn feedback is never saved to game progress.
    var placementMessage by remember { mutableStateOf("") }
    var placementSequence by remember { mutableIntStateOf(0) }
    var invalidDropMessage by remember { mutableStateOf("") }
    var invalidDropSequence by remember { mutableIntStateOf(0) }
    val clearFlash = remember { Animatable(0f) }

    LaunchedEffect(placementSequence, motionEnabled) {
        if (placementSequence > 0 && motionEnabled && flashCells.isNotEmpty()) {
            clearFlash.snapTo(0.90f)
            clearFlash.animateTo(0f, animationSpec = tween(durationMillis = 380))
            flashCells = emptySet()
        } else {
            clearFlash.snapTo(0f)
            flashCells = emptySet()
        }
    }
    // Quick successive actions restart the timer: earlier feedback cannot
    // dismiss the newest announcement. Works with animations disabled.
    LaunchedEffect(placementSequence) {
        if (placementSequence > 0) {
            delay(1800)
            placementMessage = ""
        }
    }

    // Invalid drops never consume pieces, but players should know why a drag failed.
    // A new failure restarts this brief announcement instead of persisting it.
    LaunchedEffect(invalidDropSequence) {
        if (invalidDropSequence > 0) {
            // Give TalkBack time to announce the full message on slower devices.
            delay(3200)
            invalidDropMessage = ""
        }
    }

    fun showHome() {
        selectedSlot = -1
        suggestedMove = null
        activeDrag = null
        flashCells = emptySet()
        placementMessage = ""
        invalidDropMessage = ""
        playing = false
    }

    BackHandler(enabled = playing && menuEntry == null && !confirmRestart && !game.gameOver) {
        showHome()
    }

    fun persist(updated: GameHistory) {
        hasSavedGame = true
        val updatedBest = maxOf(bestScore, updated.current.score)
        bestScore = updatedBest
        preferences.edit()
            .putString("history_v1", GameHistoryCodec.encode(updated))
            // Mirror the current game for compatibility with earlier alphas.
            .putString("session_v1", GameStateCodec.encode(updated.current))
            .putInt("best_score", updatedBest)
            .apply()
    }

    fun resetGame() {
        history = GameHistory.newGame()
        selectedSlot = -1
        suggestedMove = null
        activeDrag = null
        confirmRestart = false
        playing = true
        flashCells = emptySet()
        placementMessage = "New game started. Best score kept."
        placementSequence++
        invalidDropMessage = ""
        persist(history)
    }

    fun undoLast() {
        if (history.previous == null) return
        history = history.undoLast()
        selectedSlot = -1
        suggestedMove = null
        activeDrag = null
        flashCells = emptySet()
        placementMessage = "Move undone. Board and tray restored."
        placementSequence++
        invalidDropMessage = ""
        persist(history)
    }

    fun place(slot: Int, row: Int, col: Int) {
        val analysis = GameEngine.analyze(game, slot, row, col) ?: return
        val updated = history.place(slot, row, col)
        if (updated != history) {
            history = updated
            selectedSlot = -1
            suggestedMove = null
            activeDrag = null
            invalidDropMessage = ""
            persist(updated)
            // Show a reward for every move; a new tray is explicitly announced.
            // This changes UI feedback, not scoring or fair-refill game logic.
            val refilled = game.tray.count { it != null } == 1 && !updated.current.gameOver
            // Saturation at Int.MAX_VALUE means a legal move may earn zero
            // additional score; report the actual displayed score change.
            val awardedPoints = updated.current.score - game.score
            placementMessage = when {
                analysis.linesCleared > 0 ->
                    "${analysis.linesCleared} ${if (analysis.linesCleared == 1) "LINE" else "LINES"} CLEARED  •  +${awardedPoints}"
                refilled -> "NEW SHAPES READY  •  +${awardedPoints}"
                else -> "SHAPE PLACED  •  +${awardedPoints}"
            }
            // Cancel stale clear glows after the next move, even if it
            // doesn't clear a line. Each placement resets the feedback timer.
            flashCells = if (motionEnabled && analysis.linesCleared > 0) {
                analysis.clearedIndices
            } else emptySet()
            placementSequence++
            if (hapticsEnabled) {
                haptics.performHapticFeedback(
                    if (analysis.linesCleared > 0) HapticFeedbackType.Confirm
                    else HapticFeedbackType.SegmentTick,
                )
            }
            if (soundEnabled) sounds.play(analysis.linesCleared > 0)
        }
    }

    fun dragTarget(slot: Int, point: Offset): Cell? {
        val piece = game.tray.getOrNull(slot) ?: return null
        return DragPlacement.target(
            fingerX = point.x, fingerY = point.y,
            boardLeft = boardBounds.left, boardTop = boardBounds.top,
            boardWidth = boardBounds.width, boardHeight = boardBounds.height,
            pieceRows = piece.cells.maxOf { it.row } + 1,
            pieceCols = piece.cells.maxOf { it.col } + 1,
            liftPx = liftPx, insetPx = insetPx,
        )
    }

    val draggedPiece = activeDrag?.slot?.let { game.tray.getOrNull(it) }
    val dragAnchor = activeDrag?.let { dragTarget(it.slot, it.point) }
    val previewPiece = draggedPiece ?: suggestedMove?.let { game.tray.getOrNull(it.slot) }
    val previewAnchor = dragAnchor ?: suggestedMove?.let { Cell(it.row, it.col) }
    val validPreview = previewAnchor != null && previewPiece != null &&
        GameEngine.canPlace(game.board, previewPiece, previewAnchor.row, previewAnchor.col)
    // Preview completed lines before a drag is released or a hinted move is confirmed.
    // Use the same placement analysis that the game uses to award points.
    val previewSlot = activeDrag?.slot ?: suggestedMove?.slot
    val previewAnalysis = if (validPreview && previewSlot != null && previewAnchor != null) {
        GameEngine.analyze(game, previewSlot, previewAnchor.row, previewAnchor.col)
    } else null
    val selectedPieceHasMove = game.tray.getOrNull(selectedSlot)?.let { piece ->
        GameEngine.hasLegalPlacement(game.board, piece)
    } ?: true

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = highlightColor,
            background = backgroundColor,
            surface = panelColor,
        ),
    ) {
        if (!playing) {
            GridBlastHome(
                savedScore = game.score.takeIf { hasSavedGame },
                bestScore = bestScore,
                compact = shortPhone || configuration.fontScale >= 1.5f,
                onContinue = { playing = true },
                onClassic = {
                    if (hasSavedGame) confirmRestart = true else playing = true
                },
                onOptions = { menuEntry = GridBlastMenuEntry.OPTIONS },
                onHelp = { menuEntry = GridBlastMenuEntry.HELP },
            )
        } else Surface(modifier = Modifier.fillMaxSize(), color = backgroundColor) {
            Box(
                modifier = Modifier.fillMaxSize().onGloballyPositioned {
                    rootPosition = it.positionInWindow()
                },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .systemBarsPadding()
                        .padding(horizontal = 16.dp, vertical = if (shortPhone) 8.dp else 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        val compact = maxWidth < 340.dp
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "GRIDBLAST",
                                modifier = Modifier.weight(1f).testTag("game-title"),
                                style = MaterialTheme.typography.headlineMedium,
                                fontSize = if (compact) 20.sp else 26.sp,
                                fontWeight = FontWeight.Black,
                                color = highlightColor,
                                maxLines = 1,
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(
                                    onClick = { menuEntry = GridBlastMenuEntry.OPTIONS },
                                    modifier = Modifier.toolbarTouchTarget().testTag("options-button"),
                                ) {
                                    Text(if (compact) "SET" else "OPTIONS", fontSize = 12.sp)
                                }
                                TextButton(
                                    onClick = {
                                        if (game.score > 0) confirmRestart = true else resetGame()
                                    },
                                    modifier = Modifier.toolbarTouchTarget().testTag("new-game-button"),
                                ) { Text("NEW", fontSize = 12.sp) }
                            }
                        }
                    }

                    Spacer(Modifier.height(if (shortPhone) 6.dp else 12.dp))
                    Scoreboard(score = game.score, bestScore = bestScore, compact = shortPhone)

                    BoxWithConstraints(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        // Reserve breathing room above and below the board on
                        // height-constrained tablet/large-text layouts.
                        val boardSize = minOf(maxWidth, (maxHeight - 16.dp).coerceAtLeast(0.dp))
                        Board(
                            game = game,
                            previewPiece = previewPiece,
                            previewClears = previewAnalysis?.clearedIndices ?: emptySet(),
                            selectedSlot = selectedSlot,
                            // Outlines are tap affordances, not drag/hint overlays.
                            showLegalAnchors = selectedSlot >= 0 && activeDrag == null &&
                                suggestedMove == null && !game.gameOver,
                            previewCell = previewAnchor,
                            validPreview = validPreview,
                            flashCells = flashCells,
                            flashAlpha = clearFlash.value,
                            modifier = Modifier
                                .size(boardSize)
                                .testTag("game-board")
                                .onGloballyPositioned { boardBounds = it.boundsInWindow() },
                            onCellTapped = { row, col ->
                                if (selectedSlot >= 0 && !game.gameOver) place(selectedSlot, row, col)
                            },
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = when {
                                suggestedMove != null ->
                                    "HINT: row ${suggestedMove!!.row + 1}, column ${suggestedMove!!.col + 1} (+${suggestedMove!!.points})"
                                placementMessage.isNotEmpty() -> placementMessage
                                invalidDropMessage.isNotEmpty() -> invalidDropMessage
                                activeDrag != null && previewAnalysis != null &&
                                    previewAnalysis.linesCleared > 0 ->
                                    "Release to clear ${previewAnalysis.linesCleared} " +
                                        (if (previewAnalysis.linesCleared == 1) "line" else "lines") +
                                        " (+${previewAnalysis.points})"
                                activeDrag != null -> "Drop your shape onto the board"
                                selectedSlot >= 0 && !selectedPieceHasMove ->
                                    "That shape has no open space. Choose another or press HINT"
                                selectedSlot >= 0 -> "Tap an outlined square to place"
                                else -> "Tap a shape or drag it onto the board"
                            },
                            color = Color(0xFFCAD5E8),
                            textAlign = TextAlign.Start,
                            fontSize = 13.sp,
                            maxLines = 2,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("status-message")
                                .semantics { liveRegion = LiveRegionMode.Polite },
                        )
                        TextButton(
                            onClick = ::undoLast,
                            enabled = history.previous != null,
                            modifier = Modifier.toolbarTouchTarget().testTag("undo-button"),
                        ) { Text("UNDO", fontSize = 12.sp) }
                        // Two deliberate actions make hints useful without
                        // requiring screen-reader users to inspect 64 cells.
                        // HINT never changes game state; PLACE confirms the
                        // suggested move using the same rules as a board tap.
                        val currentSuggestion = suggestedMove
                        TextButton(
                            onClick = {
                                if (currentSuggestion != null) {
                                    place(
                                        currentSuggestion.slot,
                                        currentSuggestion.row,
                                        currentSuggestion.col,
                                    )
                                } else {
                                    val next = GameEngine.suggestMove(game)
                                    if (next != null) {
                                        selectedSlot = next.slot
                                        suggestedMove = next
                                        activeDrag = null
                                        placementMessage = ""
                                    }
                                }
                            },
                            enabled = !game.gameOver,
                            modifier = Modifier.toolbarTouchTarget()
                                .testTag(
                                    if (currentSuggestion == null) "hint-button"
                                    else "place-hint-button",
                                )
                                .semantics {
                                    contentDescription = if (currentSuggestion == null) {
                                        "Suggest a free legal move"
                                    } else {
                                        "Place suggested shape ${currentSuggestion.slot + 1} at " +
                                            "row ${currentSuggestion.row + 1}, " +
                                            "column ${currentSuggestion.col + 1} for " +
                                            "${currentSuggestion.points} points"
                                    }
                                },
                        ) {
                            Text(if (currentSuggestion == null) "HINT" else "PLACE", fontSize = 12.sp)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        repeat(GameEngine.TRAY_SIZE) { slot ->
                            val piece = game.tray.getOrNull(slot)
                            TrayPiece(
                                piece = piece,
                                slot = slot,
                                selected = selectedSlot == slot,
                                enabled = !game.gameOver,
                                modifier = Modifier.weight(1f),
                                compact = shortPhone,
                                onSelect = {
                                    suggestedMove = null
                                    invalidDropMessage = ""
                                    selectedSlot = if (selectedSlot == slot) -1 else slot
                                },
                                onDragPoint = { point ->
                                    suggestedMove = null
                                    invalidDropMessage = ""
                                    selectedSlot = slot
                                    activeDrag = ActiveDrag(slot, point)
                                },
                                onDrop = { point ->
                                    val target = dragTarget(slot, point)
                                    if (target != null && piece != null &&
                                        GameEngine.canPlace(game.board, piece, target.row, target.col)
                                    ) {
                                        place(slot, target.row, target.col)
                                    } else {
                                        // Keep the selected piece for immediate retry.
                                        placementMessage = ""
                                        invalidDropMessage = "That shape won't fit there. Try another spot."
                                        invalidDropSequence++
                                    }
                                    activeDrag = null
                                },
                                onCancel = { activeDrag = null },
                            )
                        }
                    }
                    Spacer(Modifier.height(if (shortPhone) 4.dp else 12.dp))
                }

                // A lifted visual follows the finger; the board also previews occupied cells.
                val drag = activeDrag
                if (drag != null && draggedPiece != null) {
                    Box(
                        modifier = Modifier
                            .offset {
                                IntOffset(
                                    (drag.point.x - rootPosition.x - 44.dp.toPx()).roundToInt(),
                                    (drag.point.y - rootPosition.y - 100.dp.toPx()).roundToInt(),
                                )
                            }
                            .size(88.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(panelColor.copy(alpha = 0.94f))
                            .border(2.dp, if (validPreview) highlightColor else invalidColor, RoundedCornerShape(14.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        PiecePreview(draggedPiece, 19.dp)
                    }
                }
            }
        }

        menuEntry?.let { entry ->
            GridBlastSettingsDialog(
                entry = entry,
                hapticsEnabled = hapticsEnabled,
                motionEnabled = motionEnabled,
                soundEnabled = soundEnabled,
                onSoundChanged = { enabled ->
                    soundEnabled = enabled
                    preferences.edit().putBoolean("sound_enabled", enabled).apply()
                },
                onHapticsChanged = { enabled ->
                    hapticsEnabled = enabled
                    preferences.edit().putBoolean("haptics_enabled", enabled).apply()
                },
                onMotionChanged = { enabled ->
                    motionEnabled = enabled
                    preferences.edit().putBoolean("motion_enabled", enabled).apply()
                },
                onDismiss = { menuEntry = null },
                onMainMenu = if (playing && !game.gameOver) ({
                    menuEntry = null
                    showHome()
                }) else null,
            )
        }

        if (confirmRestart) {
            AlertDialog(
                onDismissRequest = { confirmRestart = false },
                title = { Text("Start a new game?") },
                text = { Text("This clears your board, current score, and Undo. Your best score stays.") },
                confirmButton = { TextButton(onClick = ::resetGame, modifier = Modifier.testTag("confirm-restart")) { Text("RESTART") } },
                dismissButton = { TextButton(onClick = { confirmRestart = false }, modifier = Modifier.testTag("cancel-restart")) { Text("CANCEL") } },
            )
        }
        if (playing && game.gameOver && !confirmRestart) {
            AlertDialog(
                onDismissRequest = ::showHome,
                title = { Text("No more moves") },
                text = { Text("Final score: ${game.score}. Ready for another round?") },
                confirmButton = { TextButton(onClick = ::resetGame) { Text("PLAY AGAIN") } },
                dismissButton = {
                    // Give the safe exit a visible action even without a usable system Back gesture.
                    // Stack secondary actions so large fonts do not squeeze their labels.
                    Column(horizontalAlignment = Alignment.End) {
                        if (history.previous != null) {
                            TextButton(
                                onClick = ::undoLast,
                                modifier = Modifier.testTag("undo-gameover-button"),
                            ) { Text("UNDO MOVE") }
                        }
                        TextButton(onClick = ::showHome) { Text("MAIN MENU") }
                    }
                },
            )
        }
    }
}

@Composable
private fun GridBlastHome(
    savedScore: Int?,
    bestScore: Int,
    compact: Boolean,
    onContinue: () -> Unit,
    onClassic: () -> Unit,
    onOptions: () -> Unit,
    onHelp: () -> Unit,
) {
    val cardShape = RoundedCornerShape(22.dp)
    val buttonShape = RoundedCornerShape(14.dp)
    val muted = Color(0xFFBAC8E0)
    Surface(modifier = Modifier.fillMaxSize(), color = backgroundColor) {
        Box(
            modifier = Modifier.fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF233653), backgroundColor, Color(0xFF0B1121)),
                    ),
                )
                .systemBarsPadding(),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = if (compact) 12.dp else 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 16.dp),
            ) {
                GridBlastMark(compact)
                Text(
                    "GridBlast",
                    modifier = Modifier.testTag("home-title").semantics { heading() },
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Black,
                    color = highlightColor,
                    textAlign = TextAlign.Center,
                )
                Text(
                    "Place shapes. Clear lines.",
                    color = muted,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyLarge,
                )
                Column(
                    modifier = Modifier.fillMaxWidth()
                        .clip(cardShape)
                        .background(panelColor)
                        .border(1.dp, Color(0xFF435675), cardShape)
                        .padding(if (compact) 12.dp else 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        "CLASSIC",
                        color = highlightColor,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        "Fit blocks into the grid. Chase your best score.",
                        color = muted,
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    val action = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    if (savedScore != null) {
                        Text(
                            "Saved score: ${savedScore}",
                            modifier = Modifier.testTag("home-saved-score"),
                            textAlign = TextAlign.Center,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Button(
                            onClick = onContinue,
                            modifier = action.testTag("home-continue"),
                            shape = buttonShape,
                        ) {
                            Text("Continue Classic", textAlign = TextAlign.Center)
                        }
                        OutlinedButton(
                            onClick = onClassic,
                            modifier = action.testTag("home-classic"),
                            shape = buttonShape,
                        ) {
                            Text("New Classic Game", textAlign = TextAlign.Center)
                        }
                    } else {
                        Button(
                            onClick = onClassic,
                            modifier = action.testTag("home-classic"),
                            shape = buttonShape,
                        ) {
                            Text("Play Classic", textAlign = TextAlign.Center)
                        }
                    }
                    Text(
                        "Best score: ${bestScore}",
                        modifier = Modifier.testTag("home-best-score"),
                        textAlign = TextAlign.Center,
                        color = scoringAnchorColor,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    TextButton(
                        onClick = onHelp,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .testTag("home-help"),
                    ) {
                        Text("How to Play", textAlign = TextAlign.Center)
                    }
                    TextButton(
                        onClick = onOptions,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .testTag("home-options"),
                    ) {
                        Text("Options", textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}

/** A decorative, static block mosaic using the same palette as the game board. */
@Composable
private fun GridBlastMark(compact: Boolean) {
    val tile = if (compact) 12.dp else 20.dp
    val tileShape = RoundedCornerShape(4.dp)
    val pattern = remember {
        listOf(
            listOf(0, 1, 1, 0, 3),
            listOf(2, 1, 5, 5, 3),
            listOf(2, 2, 0, 5, 3),
        )
    }
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF111B30))
            .border(1.dp, Color(0xFF435675), RoundedCornerShape(16.dp))
            .padding(if (compact) 6.dp else 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        pattern.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEach { id ->
                    Box(
                        Modifier.size(tile)
                            .background(if (id == 0) emptyCellColor else pieceColor(id), tileShape),
                    )
                }
            }
        }
    }
}

// Allocate the full tappable layout bounds, not only Material's outer spacing.
private fun Modifier.toolbarTouchTarget(): Modifier = sizeIn(minWidth = 48.dp, minHeight = 48.dp)

private val minimumScoreTextSize = 10.sp

@Composable
private fun Scoreboard(score: Int, bestScore: Int, compact: Boolean) {
    val gap = 12.dp
    val horizontalPadding = if (compact) 6.dp else 12.dp
    val textMeasurer = rememberTextMeasurer()
    val textStyle = LocalTextStyle.current.copy(fontSize = minimumScoreTextSize, fontWeight = FontWeight.Bold)
    // Size against the maximum supported score rather than the current score.
    // That keeps the board from shifting as the player earns points.
    val minimumScoreWidth = with(LocalDensity.current) {
        textMeasurer.measure(
            text = Int.MAX_VALUE.toString(),
            style = textStyle,
            softWrap = false,
            maxLines = 1,
        ).size.width.toDp() + 2.dp
    }
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val sideBySideWidth = (maxWidth - gap) / 2f - horizontalPadding * 2
        if (sideBySideWidth >= minimumScoreWidth) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                ScorePanel("SCORE", score, Modifier.weight(1f), compact)
                ScorePanel("BEST", bestScore, Modifier.weight(1f), compact)
            }
        } else {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ScorePanel("SCORE", score, Modifier.fillMaxWidth(), compact = true, inline = true)
                ScorePanel("BEST", bestScore, Modifier.fillMaxWidth(), compact = true, inline = true)
            }
        }
    }
}

@Composable
private fun ScorePanel(
    label: String,
    value: Int,
    modifier: Modifier,
    compact: Boolean,
    inline: Boolean = false,
) {
    val panel = modifier
        .testTag(if (label == "SCORE") "score-panel" else "best-panel")
        .clip(RoundedCornerShape(14.dp))
        .background(panelColor)
        .padding(horizontal = if (compact) 6.dp else 12.dp, vertical = if (inline) 4.dp else if (compact) 8.dp else 12.dp)
    val title: @Composable () -> Unit = {
        Text(label, fontSize = 12.sp, color = Color(0xFFA9B9D4), fontWeight = FontWeight.SemiBold)
    }
    val valueText: @Composable (Modifier) -> Unit = { textModifier ->
        val maxSize = if (inline) 18.sp else 28.sp
        Text(
            text = value.toString(),
            fontSize = maxSize,
            autoSize = TextAutoSize.StepBased(
                minFontSize = minimumScoreTextSize,
                maxFontSize = maxSize,
                stepSize = 1.sp,
            ),
            maxLines = 1,
            softWrap = false,
            textAlign = if (inline) TextAlign.End else TextAlign.Center,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            modifier = textModifier.testTag(if (label == "SCORE") "score-value" else "best-score-value"),
        )
    }
    if (inline) {
        Row(panel, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            title()
            valueText(Modifier.weight(1f))
        }
    } else {
        Column(panel, horizontalAlignment = Alignment.CenterHorizontally) {
            title()
            valueText(Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun Board(
    game: GameState,
    previewPiece: Piece?,
    previewClears: Set<Int>,
    selectedSlot: Int,
    showLegalAnchors: Boolean,
    previewCell: Cell?,
    validPreview: Boolean,
    flashCells: Set<Int>,
    flashAlpha: Float,
    modifier: Modifier,
    onCellTapped: (Int, Int) -> Unit,
) {
    val board = game.board
    val selectedPiece = game.tray.getOrNull(selectedSlot)
    val previewCells = if (previewPiece != null && previewCell != null) {
        previewPiece.cells.map { Cell(it.row + previewCell.row, it.col + previewCell.col) }.toSet()
    } else emptySet()

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(panelColor)
            .padding(4.dp),
    ) {
        repeat(GameEngine.SIZE) { row ->
            Row(Modifier.weight(1f)) {
                repeat(GameEngine.SIZE) { col ->
                    val id = board[row * GameEngine.SIZE + col]
                    val isPreview = Cell(row, col) in previewCells
                    val willClear = row * GameEngine.SIZE + col in previewClears
                    val isPreviewAnchor = previewCell != null && previewCell.row == row && previewCell.col == col
                    val placeable = selectedPiece != null &&
                        GameEngine.canPlace(board, selectedPiece, row, col)
                    // Only calculate scoring targets for a manually selected
                    // shape. A drag or HINT keeps its own exact preview.
                    val tapAnalysis = if (showLegalAnchors && placeable) {
                        GameEngine.analyze(game, selectedSlot, row, col)
                    } else null
                    val clearLines = tapAnalysis?.linesCleared ?: 0
                    val clearPoints = tapAnalysis?.points ?: 0
                    val scoringAnchor = clearLines > 0
                    val outlinedAnchor = showLegalAnchors && placeable
                    val fill = when {
                        isPreview && !validPreview -> invalidColor.copy(alpha = 0.78f)
                        willClear -> highlightColor.copy(alpha = 0.92f)
                        isPreview && validPreview -> pieceColor(previewPiece!!.colorId).copy(alpha = 0.72f)
                        row * GameEngine.SIZE + col in flashCells ->
                            lerp(emptyCellColor, highlightColor, flashAlpha)
                        id != 0 -> pieceColor(id)
                        scoringAnchor -> lerp(emptyCellColor, scoringAnchorColor, 0.24f)
                        outlinedAnchor -> lerp(emptyCellColor, highlightColor, 0.14f)
                        else -> emptyCellColor
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            // The full allocated grid square is tappable, including
                            // the 2dp visual gutter around its painted tile.
                            // On short phones the board can be ~200dp across;
                            // applying padding BEFORE clickable would make its
                            // already-small tap targets 4dp narrower per axis.
                            .testTag("board-cell-$row-$col")
                            .clickable(enabled = placeable) { onCellTapped(row, col) }
                            .semantics {
                                if (scoringAnchor) {
                                    stateDescription = "Gold outlined line-clear target"
                                } else if (outlinedAnchor) {
                                    stateDescription = "Outlined legal placement target"
                                }
                                contentDescription = when {
                                    scoringAnchor ->
                                        "Row ${row + 1}, column ${col + 1}: place selected shape and clear " +
                                            "$clearLines " +
                                            (if (clearLines == 1) "line" else "lines") +
                                            " for $clearPoints points"
                                    placeable && isPreviewAnchor && previewClears.isNotEmpty() ->
                                        "Row ${row + 1}, column ${col + 1}: place selected shape and clear completed lines"
                                    placeable ->
                                        // This action uses its OWN row/column, not the preview
                                        // anchor. A highlight elsewhere must not promise a clear.
                                        "Row ${row + 1}, column ${col + 1}: place selected shape"
                                    willClear ->
                                        "Row ${row + 1}, column ${col + 1}: will clear if preview is confirmed"
                                    selectedPiece != null ->
                                        "Row ${row + 1}, column ${col + 1}: shape does not fit"
                                    id == 0 -> "Row ${row + 1}, column ${col + 1}: empty"
                                    else -> "Row ${row + 1}, column ${col + 1}: occupied"
                                }
                            }
                            // Keep the same rounded visual tiles and gutter, but
                            // move inset/drawing modifiers INSIDE the hit target.
                            .padding(2.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .tileFace(fill, raised = id != 0 && !isPreview && !willClear)
                            .border(
                                1.dp,
                                when {
                                    scoringAnchor -> scoringAnchorColor
                                    isPreview && validPreview -> Color.White.copy(alpha = 0.55f)
                                    outlinedAnchor -> highlightColor.copy(alpha = 0.70f)
                                    else -> Color.Transparent
                                },
                                RoundedCornerShape(5.dp),
                            ),
                    )
                }
            }
        }
    }
}

@Composable
private fun TrayPiece(
    piece: Piece?,
    slot: Int,
    selected: Boolean,
    enabled: Boolean,
    modifier: Modifier,
    compact: Boolean,
    onSelect: () -> Unit,
    onDragPoint: (Offset) -> Unit,
    onDrop: (Offset) -> Unit,
    onCancel: () -> Unit,
) {
    var windowOrigin by remember { mutableStateOf(Offset.Zero) }
    val currentDrag by rememberUpdatedState(onDragPoint)
    val currentDrop by rememberUpdatedState(onDrop)
    val currentCancel by rememberUpdatedState(onCancel)
    Box(
        modifier = modifier
            // Five-block previews are 85dp tall; keep them at full size.
            .height(if (compact) 96.dp else 104.dp)
            .testTag("tray-slot-$slot")
            .onGloballyPositioned { windowOrigin = it.positionInWindow() }
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) Color(0xFF345C69) else panelColor)
            .border(
                2.dp,
                if (selected) highlightColor else Color.Transparent,
                RoundedCornerShape(14.dp),
            )
            .clickable(enabled = enabled && piece != null, onClick = onSelect)
            .pointerInput(piece, enabled) {
                if (enabled && piece != null) {
                    var finger = Offset.Zero
                    detectDragGestures(
                        onDragStart = { start ->
                            finger = windowOrigin + start
                            currentDrag(finger)
                        },
                        onDrag = { change, amount ->
                            change.consume()
                            finger += amount
                            currentDrag(finger)
                        },
                        onDragEnd = { currentDrop(finger) },
                        onDragCancel = { currentCancel() },
                    )
                }
            }
            .semantics {
                contentDescription = when {
                    piece == null -> "Empty shape slot"
                    selected -> "Selected shape ${slot + 1}, ${piece.cells.size} blocks. " +
                        "Shape: ${piece.spokenGeometry()}. Tap an available board cell to place."
                    else -> "Select shape ${slot + 1}, ${piece.cells.size} blocks. " +
                        "Shape: ${piece.spokenGeometry()}. Tap to select or drag onto the board"
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        PiecePreview(piece)
    }
}

@Composable
private fun PiecePreview(piece: Piece?, blockSize: Dp = 17.dp) {
    if (piece == null) {
        Text("USED", fontSize = 12.sp, color = Color(0xFF8A99B0))
        return
    }
    val rows = piece.cells.maxOf { it.row } + 1
    val cols = piece.cells.maxOf { it.col } + 1
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        repeat(rows) { row ->
            Row {
                repeat(cols) { col ->
                    val filled = piece.cells.any { it.row == row && it.col == col }
                    Box(
                        modifier = Modifier
                            .size(blockSize)
                            .padding(1.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .tileFace(if (filled) pieceColor(piece.colorId) else Color.Transparent, raised = filled),
                    )
                }
            }
        }
    }
}

// Cache the brush until the tile changes size or color; never decorate ghost or clear overlays.
private fun Modifier.tileFace(color: Color, raised: Boolean): Modifier =
    if (!raised) background(color) else drawWithCache {
        val face = Brush.verticalGradient(
            0.00f to lerp(color, Color.White, 0.23f),
            0.12f to lerp(color, Color.White, 0.08f),
            0.82f to color,
            1.00f to lerp(color, Color.Black, 0.25f),
        )
        onDrawBehind { drawRect(face) }
    }
