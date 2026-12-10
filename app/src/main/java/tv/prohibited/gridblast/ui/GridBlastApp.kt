package tv.prohibited.gridblast.ui

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import tv.prohibited.gridblast.game.Cell
import tv.prohibited.gridblast.game.GameBackup
import tv.prohibited.gridblast.game.GameBackupCodec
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

// Android's Storage Access Framework lets the player select a local/cloud
// document provider without granting this app broad storage or network access.
private fun writeBackupDocument(context: Context, uri: Uri, backup: GameBackup) {
    val payload = GameBackupCodec.encode(backup).toByteArray(Charsets.UTF_8)
    val stream = context.contentResolver.openOutputStream(uri, "wt")
        ?: throw java.io.IOException("Cannot open selected destination")
    stream.use { it.write(payload) }
}

private fun readBackupDocument(context: Context, uri: Uri): GameBackup {
    val stream = context.contentResolver.openInputStream(uri)
        ?: throw java.io.IOException("Cannot open selected backup")
    val payload = stream.use { input ->
        // Read at most 8193 bytes; never allocate proportional to an untrusted
        // file size. The codec additionally validates format and checksum.
        val bytes = ByteArray(GameBackupCodec.MAX_BYTES + 1)
        var count = 0
        while (count < bytes.size) {
            val read = input.read(bytes, count, bytes.size - count)
            if (read < 0) break
            if (read == 0) throw java.io.IOException("Backup stream returned no data")
            count += read
        }
        if (count > GameBackupCodec.MAX_BYTES) {
            throw java.io.IOException("Backup exceeds supported size")
        }
        String(bytes, 0, count, Charsets.UTF_8)
    }
    return GameBackupCodec.decode(payload)
        ?: throw java.io.IOException("Invalid or damaged GridBlast backup")
}

@Composable
fun GridBlastApp() {
    val context = LocalContext.current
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
    var history by remember(preferences) {
        mutableStateOf(
            GameHistoryCodec.decode(preferences.getString("history_v1", null))
                ?: GameHistory(
                    GameStateCodec.decode(preferences.getString("session_v1", null))
                        ?: GameEngine.newGame(),
                ),
        )
    }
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
    var showSettings by remember { mutableStateOf(false) }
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
    // Transient points feedback is never saved to game progress.
    var placementMessage by remember { mutableStateOf("") }
    var placementSequence by remember { mutableIntStateOf(0) }
    var invalidDropMessage by remember { mutableStateOf("") }
    var invalidDropSequence by remember { mutableIntStateOf(0) }
    val clearFlash = remember { Animatable(0f) }
    val backupScope = rememberCoroutineScope()
    var pendingRestore by remember { mutableStateOf<GameBackup?>(null) }
    var backupNotice by remember { mutableStateOf<String?>(null) }

    val exportBackup = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri ->
        if (uri != null) {
            // Capture all fields together at the moment of export.
            val snapshot = GameBackup(
                history = history,
                bestScore = bestScore,
                soundEnabled = soundEnabled,
                hapticsEnabled = hapticsEnabled,
                motionEnabled = motionEnabled,
            )
            backupScope.launch {
                val saved = withContext(Dispatchers.IO) {
                    runCatching { writeBackupDocument(context, uri, snapshot) }.isSuccess
                }
                backupNotice = if (saved) "Game backup saved to your chosen document." else
                    "Couldn't save the backup. Your game is unchanged; try another destination."
            }
        }
    }

    val importBackup = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            backupScope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching { readBackupDocument(context, uri) }
                }
                result.onSuccess { pendingRestore = it }
                    .onFailure {
                        backupNotice = "That file isn't a valid GridBlast backup. Your game is unchanged."
                    }
            }
        }
    }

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
    // Quick successive moves restart the timer: earlier feedback cannot
    // dismiss the newest score announcement. Works with animations disabled.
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

    fun persist(updated: GameHistory) {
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
        flashCells = emptySet()
        placementMessage = ""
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
        placementMessage = ""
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
            if (hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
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
        Surface(modifier = Modifier.fillMaxSize(), color = backgroundColor) {
            Box(
                modifier = Modifier.fillMaxSize().onGloballyPositioned {
                    rootPosition = it.positionInWindow()
                },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .systemBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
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
                                    onClick = { showSettings = true },
                                    modifier = Modifier.testTag("options-button"),
                                ) {
                                    Text(if (compact) "SET" else "OPTIONS", fontSize = 12.sp)
                                }
                                TextButton(
                                    onClick = {
                                        if (game.score > 0) confirmRestart = true else resetGame()
                                    },
                                    modifier = Modifier.testTag("new-game-button"),
                                ) { Text("NEW", fontSize = 12.sp) }
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        ScorePanel(label = "SCORE", value = game.score, modifier = Modifier.weight(1f))
                        ScorePanel(label = "BEST", value = bestScore, modifier = Modifier.weight(1f))
                    }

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
                                selectedSlot >= 0 -> "Tap an outlined cell to place, or drag your shape"
                                else -> "Drag a shape to the board, or tap to select"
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
                            modifier = Modifier.testTag("undo-button"),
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
                            modifier = Modifier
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
                    Spacer(Modifier.height(12.dp))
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

        if (showSettings) {
            GridBlastSettingsDialog(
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
                onBackupRequested = {
                    showSettings = false
                    exportBackup.launch("GridBlast-backup.txt")
                },
                onRestoreRequested = {
                    showSettings = false
                    importBackup.launch(arrayOf("text/plain", "application/octet-stream"))
                },
                onDismiss = { showSettings = false },
            )
        }

        val candidate = pendingRestore
        if (candidate != null) {
            AlertDialog(
                onDismissRequest = { pendingRestore = null },
                title = { Text("Restore saved game?") },
                text = {
                    Text(
                        "Import score ${candidate.history.current.score}, your last Undo, and all " +
                            "three settings? This replaces the current round. " +
                            "Your higher local or imported best score will be kept."
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val newBest = maxOf(bestScore, candidate.bestScore, candidate.history.current.score)
                            // Commit the complete restored snapshot first. If storage fails,
                            // keep the running game unchanged rather than half-restored.
                            val committed = preferences.edit()
                                .putString("history_v1", GameHistoryCodec.encode(candidate.history))
                                .putString("session_v1", GameStateCodec.encode(candidate.history.current))
                                .putInt("best_score", newBest)
                                .putBoolean("sound_enabled", candidate.soundEnabled)
                                .putBoolean("haptics_enabled", candidate.hapticsEnabled)
                                .putBoolean("motion_enabled", candidate.motionEnabled)
                                .commit()
                            pendingRestore = null
                            if (committed) {
                                history = candidate.history
                                bestScore = newBest
                                soundEnabled = candidate.soundEnabled
                                hapticsEnabled = candidate.hapticsEnabled
                                motionEnabled = candidate.motionEnabled
                                selectedSlot = -1
                                suggestedMove = null
                                activeDrag = null
                                confirmRestart = false
                                flashCells = emptySet()
                                placementMessage = ""
                                invalidDropMessage = ""
                                backupNotice = "Saved game restored. Your current round and Undo are ready."
                            } else {
                                backupNotice = "Couldn't restore the game. Existing progress is unchanged."
                            }
                        },
                        modifier = Modifier.testTag("confirm-restore-backup"),
                    ) { Text("RESTORE") }
                },
                dismissButton = {
                    TextButton(
                        onClick = { pendingRestore = null },
                        modifier = Modifier.testTag("cancel-restore-backup"),
                    ) { Text("CANCEL") }
                },
            )
        }
        val notice = backupNotice
        if (notice != null && pendingRestore == null) {
            AlertDialog(
                onDismissRequest = { backupNotice = null },
                title = { Text("Game backup") },
                text = { Text(notice) },
                confirmButton = {
                    TextButton(
                        onClick = { backupNotice = null },
                        modifier = Modifier.testTag("backup-message-dismiss"),
                    ) { Text("OK") }
                },
            )
        }

        if (confirmRestart) {
            AlertDialog(
                onDismissRequest = { confirmRestart = false },
                title = { Text("Start a new game?") },
                text = { Text("Your current score will be reset. Your best score will be kept.") },
                confirmButton = { TextButton(onClick = ::resetGame, modifier = Modifier.testTag("confirm-restart")) { Text("RESTART") } },
                dismissButton = { TextButton(onClick = { confirmRestart = false }, modifier = Modifier.testTag("cancel-restart")) { Text("CANCEL") } },
            )
        }
        if (game.gameOver && !confirmRestart && pendingRestore == null && backupNotice == null) {
            AlertDialog(
                onDismissRequest = {},
                title = { Text("No more moves") },
                text = { Text("Final score: ${game.score}. Ready for another round?") },
                confirmButton = { TextButton(onClick = ::resetGame) { Text("PLAY AGAIN") } },
                dismissButton = {
                    if (history.previous != null) {
                        TextButton(
                            onClick = ::undoLast,
                            modifier = Modifier.testTag("undo-gameover-button"),
                        ) { Text("UNDO MOVE") }
                    }
                },
            )
        }
    }
}

@Composable
private fun ScorePanel(label: String, value: Int, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .testTag(if (label == "SCORE") "score-panel" else "best-panel")
            .clip(RoundedCornerShape(14.dp))
            .background(panelColor)
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(label, fontSize = 12.sp, color = Color(0xFFA9B9D4), fontWeight = FontWeight.SemiBold)
        // Keep the exact score legible on narrow screens and at Int.MAX_VALUE.
        // Auto-size only this number; a fixed 28sp value may wrap or overlap BEST.
        Text(
            text = value.toString(),
            fontSize = 28.sp,
            autoSize = TextAutoSize.StepBased(
                minFontSize = 12.sp,
                maxFontSize = 28.sp,
                stepSize = 1.sp,
            ),
            maxLines = 1,
            softWrap = false,
            textAlign = TextAlign.Center,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(if (label == "SCORE") "score-value" else "best-score-value"),
        )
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
                            .background(fill)
                            .border(
                                1.dp,
                                when {
                                    scoringAnchor -> scoringAnchorColor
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
            .height(104.dp)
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
                            .background(if (filled) pieceColor(piece.colorId) else Color.Transparent),
                    )
                }
            }
        }
    }
}
